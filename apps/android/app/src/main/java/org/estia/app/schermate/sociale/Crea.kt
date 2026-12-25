// Scrivere un post: un foglio a schermo intero, aperto dal tasto al centro
// della barra in basso. Il testo, fino a quattro fotografie (come il web:
// `MEDIA_MAX_PER_POST`), e chi lo leggerà — la Casa o chi ti segue. Le foto
// salgono appena scelte, già ridotte e ricompresse; se qualcosa non va il
// testo resta lì.
//
// Il foglio è tutto del colore di dove va il post: ocra per la Casa, ardesia
// per la Rete. Cambiando destinazione cambia colore, e non ci si sbaglia.

package org.estia.app.schermate.sociale

import android.app.Activity
import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.estia.app.Casa
import org.estia.app.FotoPronta
import org.estia.app.Frasi
import org.estia.app.MediaCaricato
import org.estia.app.MediaDelPost
import org.estia.app.Modo
import org.estia.app.Post
import org.estia.app.aspetto.Atkinson
import org.estia.app.aspetto.Lenti
import org.estia.app.aspetto.Segni
import org.estia.app.preparaFoto
import org.estia.app.pubblica
import org.estia.app.schermate.struttura.InterruttoreLente
import org.estia.app.schermate.struttura.TinteLente

/** Quante fotografie porta un post: `MEDIA_MAX_PER_POST`. */
const val FOTO_MASSIME = 4

/** Quanto può essere lungo un post: `POST_MAX_LENGTH`. */
private const val POST_MASSIMO = 5000

/** Una foto della bozza: si prepara, sale, e resta pronta per il post. */
class FotoInBozza(val uri: Uri) {
    var pronta by mutableStateOf<FotoPronta?>(null)
    var media by mutableStateOf<MediaCaricato?>(null)
    var errore by mutableStateOf<String?>(null)
    var descrizione by mutableStateOf("")
    internal var lavoro: Job? = null
    val salendo: Boolean get() = media == null && errore == null
}

/**
 * La bozza, tenuta da `Dentro`: sopravvive al foglio chiuso, e le foto
 * continuano a salire anche mentre si guarda altrove.
 */
class Bozza(private val ambito: CoroutineScope) {
    var testo by mutableStateOf("")
    val foto = mutableStateListOf<FotoInBozza>()

    /** Dove va il post: `null` segue la lente in cui si sta. */
    var destinazione by mutableStateOf<Modo?>(null)
    var pubblico by mutableStateOf(false)
    var errore by mutableStateOf(false)

    val vuota: Boolean get() = testo.isBlank() && foto.isEmpty()

    fun aggiungi(context: Context, casa: Casa, scelte: List<Uri>) {
        // La stessa foto scelta due volte entra una volta sola.
        val nuove = scelte.distinct().filter { uri -> foto.none { it.uri == uri } }
        for (uri in nuove.take(FOTO_MASSIME - foto.size)) {
            val nuova = FotoInBozza(uri)
            foto += nuova
            sali(context, casa, nuova)
        }
    }

    fun riprova(context: Context, casa: Casa, f: FotoInBozza) {
        f.errore = null
        sali(context, casa, f)
    }

    private fun sali(context: Context, casa: Casa, f: FotoInBozza) {
        f.lavoro?.cancel()
        f.lavoro = ambito.launch {
            val pronta = f.pronta ?: try {
                preparaFoto(context, f.uri).also { f.pronta = it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                f.errore = Frasi.t("media.non_apre")
                return@launch
            }
            try {
                f.media = casa.caricaImmagine(pronta.byte, pronta.tipo)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                f.errore = Frasi.t("composer.errore_immagine")
            }
        }
    }

    fun togli(f: FotoInBozza) {
        f.lavoro?.cancel()
        foto.remove(f)
    }

    fun svuota() {
        testo = ""
        foto.forEach { it.lavoro?.cancel() }
        foto.clear()
        destinazione = null
        errore = false
    }
}

@Composable
fun Crea(casa: Casa, bozza: Bozza, onChiudi: () -> Unit, onPubblicato: (Post, Modo) -> Unit) {
    val context = LocalContext.current
    val istanza by casa.istanza.collectAsState()
    val lente by casa.modo.collectAsState()
    val destinazione = bozza.destinazione ?: lente
    val campo = remember { FocusRequester() }
    var descrivi by remember { mutableStateOf<FotoInBozza?>(null) }
    val ambito = rememberCoroutineScope()

    val piuFoto = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(FOTO_MASSIME)) {
        bozza.aggiungi(context, casa, it)
    }
    val unaFoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) bozza.aggiungi(context, casa, listOf(uri))
    }
    fun scegliFoto() {
        val richiesta = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        // La scelta multipla vuole almeno due posti.
        if (FOTO_MASSIME - bozza.foto.size >= 2) piuFoto.launch(richiesta) else unaFoto.launch(richiesta)
    }

    val salgono = bozza.foto.any { it.salendo }
    val guaste = bozza.foto.any { it.errore != null }
    val puo = !bozza.vuota && !salgono && !guaste && !bozza.pubblico

    fun pubblica() {
        if (!puo) return
        bozza.pubblico = true
        bozza.errore = false
        ambito.launch {
            try {
                val post = casa.pubblica(
                    bozza.testo.trim(),
                    destinazione.scope,
                    bozza.foto.mapNotNull { f -> f.media?.let { MediaDelPost(it.id, f.descrizione) } },
                )
                bozza.svuota()
                onPubblicato(post, destinazione)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                bozza.errore = true
            } finally {
                bozza.pubblico = false
            }
        }
    }

    val fondo by animateColorAsState(Lenti.pieno(destinazione), tween(200), label = "fondo")
    val sopra by animateColorAsState(Lenti.sopraPieno(destinazione), tween(200), label = "sopra")
    val scritteChiare = Lenti.sopraPieno(destinazione).luminance() > 0.5f
    var chiediScarta by remember { mutableStateOf(false) }

    fun chiudi() {
        if (bozza.pubblico) return
        if (bozza.vuota) onChiudi() else chiediScarta = true
    }
    BackHandler { chiudi() }

    // Ora e batteria stanno sopra il foglio: seguono il suo colore.
    val vista = LocalView.current
    DisposableEffect(scritteChiare) {
        val barre = (vista.context as? Activity)?.window?.let { WindowCompat.getInsetsController(it, vista) }
        val stato = barre?.isAppearanceLightStatusBars
        val gesti = barre?.isAppearanceLightNavigationBars
        barre?.isAppearanceLightStatusBars = !scritteChiare
        barre?.isAppearanceLightNavigationBars = !scritteChiare
        onDispose {
            if (stato != null) barre.isAppearanceLightStatusBars = stato
            if (gesti != null) barre.isAppearanceLightNavigationBars = gesti
        }
    }
    // La tastiera si apre da sé: si è toccato «+» per scrivere.
    LaunchedEffect(Unit) { runCatching { campo.requestFocus() } }

    CompositionLocalProvider(LocalContentColor provides sopra) {
        Column(
            Modifier
                .fillMaxSize()
                .background(fondo)
                // I tocchi si fermano qui: sotto c'è ancora la pagina di prima.
                .pointerInput(Unit) { detectTapGestures { } }
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .semantics { paneTitle = Frasi.t("composer.titolo") },
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = ::chiudi) { Icon(Segni.Chiudi, contentDescription = Frasi.t("comune.chiudi")) }
                Text(
                    Frasi.t("composer.titolo"),
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 8.dp).semantics { heading() },
                )
                // In Rete lo dice: è l'ultima cosa che si legge prima che il
                // post esca dalla Casa.
                Button(
                    onClick = ::pubblica,
                    enabled = puo,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = sopra,
                        contentColor = fondo,
                        disabledContainerColor = Color.Transparent,
                        disabledContentColor = sopra.copy(alpha = if (bozza.pubblico) 1f else 0.6f),
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                ) {
                    if (bozza.pubblico) {
                        CircularProgressIndicator(Modifier.size(20.dp), color = sopra, strokeWidth = 2.5.dp)
                    } else {
                        Text(
                            Frasi.t(if (destinazione == Modo.Casa) "composer.pubblica" else "composer.pubblica_in_rete"),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    // Toccando il vuoto sotto il testo si torna a scrivere.
                    .pointerInput(Unit) { detectTapGestures { runCatching { campo.requestFocus() } } }
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 16.dp),
            ) {
                InterruttoreLente(
                    destinazione,
                    { bozza.destinazione = it },
                    Modifier.fillMaxWidth(),
                    TinteLente(
                        fondo = sopra.copy(alpha = 0.13f),
                        testo = sopra,
                        fondoAcceso = sopra,
                        testoAcceso = fondo,
                    ),
                )
                Text(
                    if (destinazione == Modo.Casa) {
                        Frasi.n("app_ui.leggono.casa", istanza?.memberCount ?: 0, mapOf("casa" to nomeDiQuesta(casa)))
                    } else {
                        Frasi.t("app_ui.leggono.rete")
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(top = 8.dp, bottom = 20.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
                val stile = TextStyle(fontFamily = Atkinson, fontSize = 24.sp, lineHeight = 32.sp, color = sopra)
                val etichetta = if (destinazione == Modo.Casa) {
                    Frasi.t("composer.scrivi_a", mapOf("istanza" to nomeDiQuesta(casa)))
                } else {
                    Frasi.t("composer.scrivi_a_seguiti")
                }
                BasicTextField(
                    value = bozza.testo,
                    onValueChange = {
                        if (it.length <= POST_MASSIMO) bozza.testo = it
                        bozza.errore = false
                    },
                    enabled = !bozza.pubblico,
                    textStyle = stile,
                    cursorBrush = SolidColor(sopra),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 160.dp)
                        .focusRequester(campo)
                        .semantics { contentDescription = etichetta },
                    decorationBox = { dentro ->
                        Box {
                            if (bozza.testo.isEmpty()) {
                                Text(
                                    Frasi.t(if (destinazione == Modo.Casa) "insegna.scrivi" else "app_ui.invito_a_scrivere.rete"),
                                    style = stile,
                                    color = sopra.copy(alpha = 0.75f),
                                    modifier = Modifier.clearAndSetSemantics {},
                                )
                            }
                            dentro()
                        }
                    },
                )
                if (bozza.foto.isNotEmpty()) {
                    LazyRow(
                        Modifier.padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(bozza.foto, key = { it.uri.toString() }) { f ->
                            Anteprima(
                                f,
                                sola = bozza.foto.size == 1,
                                onTogli = { bozza.togli(f) },
                                onRiprova = { bozza.riprova(context, casa, f) },
                                onDescrivi = { descrivi = f },
                            )
                        }
                    }
                }
                if (bozza.errore) {
                    Text(
                        Frasi.t("composer.errore_pubblica"),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier
                            .padding(top = 14.dp)
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(16.dp))
                            .padding(16.dp)
                            .semantics { liveRegion = LiveRegionMode.Assertive },
                    )
                }
            }
            // In fondo, sopra la tastiera: le foto e quanto testo resta.
            val posto = bozza.foto.size < FOTO_MASSIME
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val dice = Frasi.t(if (posto) "composer.aggiungi_foto" else "composer.immagini_massimo")
                TextButton(
                    onClick = ::scegliFoto,
                    enabled = posto && !bozza.pubblico,
                    colors = ButtonDefaults.textButtonColors(contentColor = sopra, disabledContentColor = sopra.copy(alpha = 0.5f)),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).semantics { contentDescription = dice },
                ) {
                    Icon(Segni.Foto, contentDescription = null, modifier = Modifier.size(22.dp))
                    Text(
                        Frasi.t("app_ios.profilo.foto"),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 8.dp).clearAndSetSemantics {},
                    )
                }
                Spacer(Modifier.weight(1f))
                val restano = POST_MASSIMO - bozza.testo.length
                if (restano < 500) Text("$restano", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
            }
        }
    }

    if (chiediScarta) {
        AlertDialog(
            onDismissRequest = { chiediScarta = false },
            title = { Text(Frasi.t("app_ios.crea.scarta.titolo")) },
            confirmButton = {
                TextButton(onClick = { chiediScarta = false }) { Text(Frasi.t("app_ios.crea.continua")) }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        chiediScarta = false
                        bozza.svuota()
                        onChiudi()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(Frasi.t("app_ios.crea.scarta")) }
            },
        )
    }

    descrivi?.let { f ->
        var testo by remember(f) { mutableStateOf(f.descrizione) }
        AlertDialog(
            onDismissRequest = { descrivi = null },
            title = { Text(Frasi.t("composer.descrizione")) },
            text = {
                OutlinedTextField(
                    value = testo,
                    onValueChange = { if (it.length <= 300) testo = it },
                    placeholder = { Text(Frasi.t("composer.descrizione_esempio")) },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    f.descrizione = testo
                    descrivi = null
                }) { Text(Frasi.t("comune.salva")) }
            },
            dismissButton = { TextButton(onClick = { descrivi = null }) { Text(Frasi.t("comune.annulla")) } },
        )
    }
}

/** Una foto scelta: dice se sta salendo o se non ce l'ha fatta, si descrive e si toglie. */
@Composable
private fun Anteprima(f: FotoInBozza, sola: Boolean, onTogli: () -> Unit, onRiprova: () -> Unit, onDescrivi: () -> Unit) {
    val pronta = f.pronta
    val altezza = if (sola && pronta != null) (220f * pronta.altezza / maxOf(pronta.larghezza, 1)).coerceIn(120f, 300f).dp else 190.dp
    val vetro = MaterialTheme.colorScheme.background.copy(alpha = 0.85f)
    val inchiostro = MaterialTheme.colorScheme.onBackground
    Box(
        Modifier
            .size(if (sola) 220.dp else 150.dp, altezza)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.Black.copy(alpha = 0.15f)),
    ) {
        if (pronta != null) {
            Image(
                pronta.anteprima,
                contentDescription = f.descrizione.ifBlank { null },
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        when {
            f.errore != null -> Column(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.88f))
                    .clickable(onClick = onRiprova)
                    .padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
            ) {
                val rosso = MaterialTheme.colorScheme.onErrorContainer
                Icon(Icons.Filled.Refresh, contentDescription = null, tint = rosso)
                Text(Frasi.t("sicurezza.riprova"), color = rosso, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                Text(f.errore.orEmpty(), color = rosso, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            }
            f.salendo -> Column(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            ) {
                CircularProgressIndicator(color = Color.White, modifier = Modifier.size(28.dp))
                Text(Frasi.t("composer.carico"), color = Color.White, style = MaterialTheme.typography.bodySmall)
            }
            else -> Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .clickable(onClickLabel = Frasi.t("composer.descrizione"), onClick = onDescrivi)
                    .padding(6.dp)
                    .background(vetro, CircleShape)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                val dice = Frasi.t("composer.descrizione")
                Text(
                    if (f.descrizione.isBlank()) "ALT" else "ALT ✓",
                    color = inchiostro,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.semantics { contentDescription = dice },
                )
            }
        }
        IconButton(onClick = onTogli, modifier = Modifier.align(Alignment.TopEnd)) {
            Box(Modifier.size(30.dp).background(vetro, CircleShape), Alignment.Center) {
                Icon(Segni.Chiudi, contentDescription = Frasi.t("composer.togli_immagine"), tint = inchiostro, modifier = Modifier.size(16.dp))
            }
        }
    }
}
