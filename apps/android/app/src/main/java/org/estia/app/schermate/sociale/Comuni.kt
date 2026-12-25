// Ciò che la parte sociale (bacheca, profili, ricerca, scrivere) ha in
// comune: il volto, gli orari, le immagini che scendono dal filo, gli stati
// vuoti e le poche icone che Material non porta nel pacchetto di base.

package org.estia.app.schermate.sociale

import android.net.Uri
import android.os.Build
import android.text.format.DateUtils
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import org.estia.app.Casa
import org.estia.app.Frasi
import org.estia.app.LocalCasa
import org.estia.app.schermate.chat.Avatar

/**
 * Il volto di una persona: la foto del profilo se c'è (ADR 0055), sopra le
 * iniziali nel cerchio col colore del suo nome (come il web). Se la foto non
 * arriva, restano le iniziali.
 */
@Composable
internal fun Volto(
    nome: String,
    username: String,
    grandezza: Dp,
    modifier: Modifier = Modifier,
    foto: String? = null,
    // La chiave del colore: di solito il nome utente; nelle chat `nome@casa`
    // per chi abita altrove.
    chiave: String = username,
) {
    val casa = LocalCasa.current
    Box(modifier.size(grandezza), contentAlignment = Alignment.Center) {
        Avatar(nome.ifBlank { username }, chiave, grandezza)
        if (foto != null && casa != null) {
            val lato = with(LocalDensity.current) { grandezza.roundToPx() }
            val percorso = "/api/v1/media/${Uri.encode(foto)}/thumb"
            val immagine by produceState<ImageBitmap?>(casa.immagini.giaPronta(percorso, lato), percorso, lato) {
                if (value == null) {
                    value = try {
                        casa.immagini.prendi(percorso, lato)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        null
                    }
                }
            }
            immagine?.let {
                Image(
                    bitmap = it,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(grandezza).clip(CircleShape),
                )
            }
        }
    }
}

/** Da quanto, nella lingua del telefono: «3 min fa». */
internal fun quando(iso: String): String? = runCatching {
    DateUtils.getRelativeTimeSpanString(
        Instant.parse(iso).toEpochMilli(),
        System.currentTimeMillis(),
        DateUtils.MINUTE_IN_MILLIS,
        DateUtils.FORMAT_ABBREV_RELATIVE,
    ).toString()
}.getOrNull()

/** «Novembre 2026», per «Su questa istanza da …». */
internal fun meseEAnno(iso: String): String? = runCatching {
    val lingua = Locale.forLanguageTag(Frasi.lingua)
    Instant.parse(iso).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("LLLL yyyy", lingua))
        .replaceFirstChar { it.titlecase(lingua) }
}.getOrNull()

/**
 * Come si chiama una Casa: il nome che si dà, o la chiave accorciata quando
 * non ne dichiara uno (ADR 0020 §5: meno leggibile, più vera).
 */
internal fun nomeDiCasa(istanza: String, chiave: String): String =
    istanza.ifBlank { Frasi.t("feed.casa.chiave", mapOf("chiave" to chiave.take(12))) }

/** Il nome di questa Casa per i testi che la nominano. */
internal fun nomeDiQuesta(casa: Casa): String =
    casa.istanza.value?.name?.takeIf { it.isNotBlank() } ?: Frasi.t("comune.questa_istanza")

/** Un tocco breve sotto il dito: conferma quando si accende, un clic quando si spegne. */
internal fun View.tocco(acceso: Boolean) {
    val tipo = when {
        acceso && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> HapticFeedbackConstants.CONFIRM
        acceso -> HapticFeedbackConstants.VIRTUAL_KEY
        else -> HapticFeedbackConstants.CLOCK_TICK
    }
    performHapticFeedback(tipo)
}

/** Fra un 4:5 alto e un 1,91:1 largo: un'immagine non si prende mai tutto lo schermo. */
internal fun proporzione(larghezza: Int, altezza: Int): Float {
    if (larghezza <= 0 || altezza <= 0) return 1f
    return (larghezza.toFloat() / altezza).coerceIn(0.8f, 1.91f)
}

/**
 * Un'immagine della Casa: scende dal filo la prima volta, poi resta in
 * memoria. Mentre arriva occupa già il suo spazio; se non arriva lo dice, e
 * un tocco riprova.
 */
@Composable
internal fun ImmagineCasa(
    casa: Casa,
    percorso: String,
    lato: Int,
    descrizione: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    fondo: Color = MaterialTheme.colorScheme.surfaceContainer,
    /** Finché non arriva non disegna niente: sotto c'è già qualcosa da guardare. */
    discreta: Boolean = false,
) {
    var tentativo by remember(percorso) { mutableIntStateOf(0) }
    val stato by produceState<Any?>(casa.immagini.giaPronta(percorso, lato), percorso, lato, tentativo) {
        // Lo stato non si rifà quando cambia il percorso: si guarda di nuovo la memoria.
        val pronta = casa.immagini.giaPronta(percorso, lato)
        if (pronta != null) {
            value = pronta
            return@produceState
        }
        value = null
        value = try {
            casa.immagini.prendi(percorso, lato)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            false
        }
    }
    when (val ora = stato) {
        is ImageBitmap -> Image(
            bitmap = ora,
            contentDescription = descrizione,
            contentScale = contentScale,
            modifier = modifier,
        )
        false -> if (!discreta) Box(
            modifier
                .background(fondo)
                .clickable { tentativo++ },
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Filled.Refresh, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    Frasi.t("media.non_disponibile"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        else -> if (!discreta) Box(
            modifier
                .background(fondo)
                .semantics { if (descrizione != null) contentDescription = descrizione },
        )
    }
}

/** Uno stato vuoto o d'errore, che dentro un PullToRefreshBox lascia partire il gesto. */
@Composable
internal fun Vuoto(
    titolo: String,
    testo: String = "",
    icona: ImageVector? = null,
    modifier: Modifier = Modifier,
    azione: (@Composable () -> Unit)? = null,
) {
    LazyColumn(modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
        item {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (icona != null) {
                    Box(
                        Modifier
                            .size(72.dp)
                            .background(MaterialTheme.colorScheme.primaryContainer, androidx.compose.foundation.shape.CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(icona, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(32.dp))
                    }
                }
                Text(titolo, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                if (testo.isNotEmpty()) {
                    Text(
                        testo,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
                azione?.invoke()
            }
        }
    }
}

/**
 * Le icone di Material che il pacchetto di base non porta (stessi tracciati,
 * Apache 2.0), come `IconeChat`.
 */
internal object IconeSociali {
    private fun icona(nome: String, tracciato: String, specchio: Boolean = false): ImageVector =
        ImageVector.Builder(
            name = nome,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
            autoMirror = specchio,
        ).addPath(pathData = addPathNodes(tracciato), fill = SolidColor(Color.Black)).build()

    val Commento: ImageVector by lazy {
        icona(
            "ChatBubbleOutline",
            "M20 2H4c-1.1 0-2 0.9-2 2v18l4-4h14c1.1 0 2-0.9 2-2V4c0-1.1-0.9-2-2-2zm0 14H6l-2 2V4h16v12z",
            specchio = true,
        )
    }

    val AggiungiFoto: ImageVector by lazy {
        icona(
            "AddPhotoAlternate",
            "M19 7v2.99s-1.99 0.01-2 0V7h-3s0.01-1.99 0-2h3V2h2v3h3v2h-3zm-3 4V8h-3V5H5c-1.1 0-2 0.9-2 2v12c0 1.1 0.9 2 2 2h12" +
                "c1.1 0 2-0.9 2-2v-8h-3zM5 19l3-4 2 3 3-4 4 5H5z",
        )
    }

    val Rete: ImageVector by lazy {
        icona(
            "Public",
            "M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm-1 17.93c-3.95-0.49-7-3.85-7-7.93 0-0.62 0.08-1.21" +
                " 0.21-1.79L9 15v1c0 1.1 0.9 2 2 2v1.93zm6.9-2.54c-0.26-0.81-1-1.39-1.9-1.39h-1v-3c0-0.55-0.45-1-1-1H8v-2h2c0.55 0" +
                " 1-0.45 1-1V7h2c1.1 0 2-0.9 2-2v-0.41c2.93 1.19 5 4.06 5 7.41 0 2.08-0.8 3.97-2.1 5.39z",
        )
    }

    /** La mano tesa della stretta di mano (ADR 0053). */
    val Mano: ImageVector by lazy {
        icona(
            "PanTool",
            "M23 5.5V20c0 2.2-1.8 4-4 4h-7.3c-1.08 0-2.1-0.43-2.85-1.19L1 14.83s1.26-1.23 1.3-1.25c0.22-0.19 0.49-0.29 0.79-0.29 0.22 0 0.42 0.06 0.6 0.16 0.04 0.01 4.31 2.46 4.31 2.46V4c0-0.83 0.67-1.5 1.5-1.5S11 3.17 11 4v7h1V1.5" +
                "c0-0.83 0.67-1.5 1.5-1.5S15 0.67 15 1.5V11h1V2.5c0-0.83 0.67-1.5 1.5-1.5s1.5 0.67 1.5 1.5V11h1V5.5c0-0.83 0.67-1.5 1.5-1.5s1.5 0.67 1.5 1.5z",
        )
    }

    val Persone: ImageVector by lazy {
        icona(
            "Group",
            "M16 11c1.66 0 2.99-1.34 2.99-3S17.66 5 16 5c-1.66 0-3 1.34-3 3s1.34 3 3 3zm-8 0c1.66 0 2.99-1.34 2.99-3S9.66 5 8 5" +
                "C6.34 5 5 6.34 5 8s1.34 3 3 3zm0 2c-2.33 0-7 1.17-7 3.5V19h14v-2.5c0-2.33-4.67-3.5-7-3.5zm8 0c-0.29 0-0.62 0.02-0.97" +
                " 0.05 1.16 0.84 1.97 1.97 1.97 3.45V19h6v-2.5c0-2.33-4.67-3.5-7-3.5z",
        )
    }

    val Griglia: ImageVector by lazy {
        icona(
            "Collections",
            "M22 16V4c0-1.1-0.9-2-2-2H8c-1.1 0-2 0.9-2 2v12c0 1.1 0.9 2 2 2h12c1.1 0 2-0.9 2-2zm-11-4l2.03 2.71L16 11l4 5H8l3-4z" +
                "M2 6v14c0 1.1 0.9 2 2 2h14v-2H4V6H2z",
        )
    }
}
