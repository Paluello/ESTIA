// Le immagini dei post, scese dal filo (ADR 0012): mai da un indirizzo che
// funzioni da solo, sempre con la chiave del dispositivo. Si tengono in
// memoria finché si è dentro — mai su disco, come il web le tiene in blob che
// muoiono con la sessione — e si decodificano già alla misura dello schermo.
//
// Le altre metà: preparare una foto scelta dal telefono prima di caricarla
// (lato lungo 1600, ricompressa, senza metadati) come `media.ts` del web.

package org.estia.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Quale delle due misure che la Casa tiene: la miniatura (640) per il feed, l'originale per guardarla. */
enum class Variante { Miniatura, Originale }

/** Il percorso di un'immagine: in casa, o in proxy da un'altra Casa (ADR 0023 §4). */
fun percorsoImmagine(id: String, variante: Variante, remoto: OrigineRemota?, autore: String): String {
    val coda = if (variante == Variante.Miniatura) "/thumb" else ""
    return if (remoto == null) {
        "/api/v1/media/${Uri.encode(id)}$coda"
    } else {
        "/api/v1/remote/${Uri.encode(remoto.instanceKey)}/${Uri.encode(autore)}/media/${Uri.encode(id)}$coda"
    }
}

/** La Casa per i pezzi piccoli che caricano un'immagine da sé, come il volto (ADR 0055). */
val LocalCasa = staticCompositionLocalOf<Casa?> { null }

class Immagini(private val casa: Casa) {
    /** Un ottavo della memoria dell'app, contato in KiB. */
    private val cache = object : LruCache<String, ImageBitmap>(
        (Runtime.getRuntime().maxMemory() / 1024 / 8).toInt().coerceAtLeast(16 * 1024),
    ) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = (value.width * value.height * 4 / 1024).coerceAtLeast(1)
    }

    /** La stessa immagine chiesta da due righe insieme scende una volta. */
    private val inArrivo = HashMap<String, CompletableDeferred<ImageBitmap>>()
    private val serratura = Mutex()

    /** Il filo porta otto stream per connessione: le immagini ne prendono al più quattro. */
    private val posti = Semaphore(4)

    fun giaPronta(percorso: String, lato: Int): ImageBitmap? = cache.get("$percorso@$lato")

    /** L'immagine di `percorso`, decodificata in modo che il lato lungo non superi di molto `lato`. */
    suspend fun prendi(percorso: String, lato: Int): ImageBitmap {
        val chiave = "$percorso@$lato"
        cache.get(chiave)?.let { return it }
        var mia = false
        val attesa = serratura.withLock {
            inArrivo[chiave] ?: CompletableDeferred<ImageBitmap>().also {
                inArrivo[chiave] = it
                mia = true
            }
        }
        if (!mia) return attesa.await()
        try {
            val byte = posti.withPermit { casa.scarica(percorso) }
            val immagine = withContext(Dispatchers.Default) { decodifica(byte, lato) }
                ?: throw IllegalStateException("immagine illeggibile")
            cache.put(chiave, immagine)
            attesa.complete(immagine)
            return immagine
        } catch (e: Throwable) {
            // Un fallimento non si ricorda: la prossima volta si riprova.
            attesa.completeExceptionally(e)
            throw e
        } finally {
            serratura.withLock { inArrivo.remove(chiave) }
        }
    }

    fun dimentica() {
        cache.evictAll()
    }

    private fun decodifica(byte: ByteArray, lato: Int): ImageBitmap? {
        val misure = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(byte, 0, byte.size, misure)
        if (misure.outWidth <= 0 || misure.outHeight <= 0) return null
        var campione = 1
        val lungo = maxOf(misure.outWidth, misure.outHeight)
        while (lungo / (campione * 2) >= lato) campione *= 2
        val opzioni = BitmapFactory.Options().apply { inSampleSize = campione }
        return BitmapFactory.decodeByteArray(byte, 0, byte.size, opzioni)?.asImageBitmap()
    }
}

/** Una foto scelta, pronta da caricare: i byte ricompressi e le misure vere. */
class FotoPronta(val byte: ByteArray, val tipo: String, val larghezza: Int, val altezza: Int, val anteprima: ImageBitmap)

/** Lato lungo dopo la compressione, come il web: più di quanto un feed mostri mai. */
private const val LATO_MASSIMO = 1600

/**
 * Apre la foto scelta, la gira secondo l'orientamento registrato dal telefono,
 * la riduce e la ricomprime. Ridisegnata così perde ogni metadato — il luogo
 * dello scatto per primo — come `prepareImage` del web.
 */
suspend fun preparaFoto(context: Context, uri: Uri): FotoPronta = withContext(Dispatchers.IO) {
    val sorgente = ImageDecoder.createSource(context.contentResolver, uri)
    val bitmap = ImageDecoder.decodeBitmap(sorgente) { decoder, info, _ ->
        val l = info.size.width
        val a = info.size.height
        val lungo = maxOf(l, a)
        if (lungo > LATO_MASSIMO) {
            val r = LATO_MASSIMO.toFloat() / lungo
            decoder.setTargetSize(maxOf(1, (l * r).toInt()), maxOf(1, (a * r).toInt()))
        }
        // Un bitmap software: si deve poter comprimere.
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
    val uscita = ByteArrayOutputStream()
    val (formato, tipo) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Bitmap.CompressFormat.WEBP_LOSSY to "image/webp"
    } else {
        Bitmap.CompressFormat.JPEG to "image/jpeg"
    }
    bitmap.compress(formato, 82, uscita)
    FotoPronta(uscita.toByteArray(), tipo, bitmap.width, bitmap.height, bitmap.asImageBitmap())
}

/** Lato della foto del profilo: quadrata, abbastanza per la misura più grande in cui si mostra. */
private const val LATO_AVATAR = 512

/**
 * La foto del profilo (ADR 0055): il quadrato centrale della foto scelta, a
 * 512 punti, ricompressa come ogni altra (niente metadati).
 */
suspend fun preparaAvatar(context: Context, uri: Uri): FotoPronta = withContext(Dispatchers.IO) {
    val sorgente = ImageDecoder.createSource(context.contentResolver, uri)
    val intera = ImageDecoder.decodeBitmap(sorgente) { decoder, info, _ ->
        val l = info.size.width
        val a = info.size.height
        val corto = minOf(l, a)
        if (corto > LATO_AVATAR) {
            val r = LATO_AVATAR.toFloat() / corto
            decoder.setTargetSize(maxOf(1, (l * r).toInt()), maxOf(1, (a * r).toInt()))
        }
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
    val lato = minOf(intera.width, intera.height)
    val quadrata = Bitmap.createBitmap(intera, (intera.width - lato) / 2, (intera.height - lato) / 2, lato, lato)
    val uscita = ByteArrayOutputStream()
    quadrata.compress(Bitmap.CompressFormat.JPEG, 85, uscita)
    FotoPronta(uscita.toByteArray(), "image/jpeg", lato, lato, quadrata.asImageBitmap())
}
