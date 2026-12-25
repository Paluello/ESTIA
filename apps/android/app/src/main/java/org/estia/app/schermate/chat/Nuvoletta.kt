// Le righe della conversazione aperta: la nuvoletta (con la citazione,
// l'ora, lo stato di consegna, il trascinamento per rispondere e il menu del
// tocco lungo), il separatore dei giorni, la riga dei non letti e gli eventi
// del gruppo.

package org.estia.app.schermate.chat

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import org.estia.app.Frasi
import org.estia.app.Modo
import org.estia.app.aspetto.Lenti
import org.estia.app.schermate.sociale.PostCondiviso
import org.estia.nucleo.Messaggio
import org.estia.nucleo.StatoMessaggio

/** Il messaggio a cui una nuvoletta risponde, come lo si mostra sopra il testo. */
internal data class Citazione(
    val id: String,
    /** `null` quando il messaggio citato non è fra quelli caricati. */
    val autore: String?,
    val testo: String,
)

/** Una vibrazione breve, quella giusta per il telefono che c'è. */
internal fun vibra(vista: View, soglia: Boolean) {
    val effetto = when {
        soglia && Build.VERSION.SDK_INT >= 34 -> HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE
        soglia -> HapticFeedbackConstants.CONTEXT_CLICK
        Build.VERSION.SDK_INT >= 30 -> HapticFeedbackConstants.CONFIRM
        else -> HapticFeedbackConstants.KEYBOARD_TAP
    }
    vista.performHapticFeedback(effetto)
}

/** Gli angoli: tondi, tranne quelli dalla parte di chi scrive dove le nuvolette si toccano. */
private fun formaDi(mio: Boolean, primo: Boolean, ultimo: Boolean): RoundedCornerShape {
    val grande = 18.dp
    val stretto = 6.dp
    val coda = 4.dp
    val sopra = if (primo) grande else stretto
    val sotto = if (ultimo) coda else stretto
    return if (mio) {
        RoundedCornerShape(topStart = grande, topEnd = sopra, bottomEnd = sotto, bottomStart = grande)
    } else {
        RoundedCornerShape(topStart = sopra, topEnd = grande, bottomEnd = grande, bottomStart = sotto)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Nuvoletta(
    m: Messaggio,
    consegna: Consegna?,
    primo: Boolean,
    ultimo: Boolean,
    gruppo: Boolean,
    autore: String,
    chiaveAutore: String,
    ora: String,
    citazione: Citazione?,
    evidenziata: Boolean,
    puoRispondere: Boolean,
    puoRitirare: Boolean,
    onRispondi: () -> Unit,
    onRitira: () -> Unit,
    onCitazione: (String) -> Unit,
    onNonInviato: () -> Unit,
    /** La cartolina, se il messaggio è un post condiviso. */
    cartolina: (@Composable (PostCondiviso) -> Unit)? = null,
) {
    val mio = m.mio
    val condiviso = if (cartolina != null && m.stato == StatoMessaggio.LETTO) remember(m.testo) { PostCondiviso.da(m.testo) } else null
    val testo = m.testo
    var menu by remember { mutableStateOf(false) }
    val appunti = LocalClipboardManager.current
    val vista = LocalView.current
    val densita = LocalDensity.current
    val ambito = rememberCoroutineScope()
    val siCopia = m.stato == StatoMessaggio.LETTO && !testo.isNullOrEmpty()
    val inUscita = consegna == Consegna.IN_INVIO || consegna == Consegna.NON_INVIATO
    val rispondibile = puoRispondere && !inUscita
    val ritirabile = puoRitirare && !inUscita
    val haAzioni = rispondibile || siCopia || ritirabile
    val rispondi by rememberUpdatedState(onRispondi)

    // Il trascinamento verso l'inizio della riga per rispondere, come si fa nelle chat.
    val soglia = with(densita) { 64.dp.toPx() }
    val verso = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1f else -1f
    var spostamento by remember { mutableFloatStateOf(0f) }
    val avanzamento = (abs(spostamento) / soglia).coerceIn(0f, 1f)

    val sfondo = if (mio) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    val tenue = MaterialTheme.colorScheme.onSurfaceVariant
    val luce by animateColorAsState(
        if (evidenziata) Lenti.pieno(Modo.Casa).copy(alpha = 0.25f) else Color.Transparent,
        label = "evidenziata",
    )
    val forma = formaDi(mio, primo, ultimo)

    val azioniAccessibili = buildList {
        if (rispondibile) add(CustomAccessibilityAction(Frasi.t("app_chat.rispondi")) { onRispondi(); true })
        if (siCopia) add(CustomAccessibilityAction(Frasi.t("app_chat.copia")) { appunti.setText(AnnotatedString(testo ?: "")); true })
        if (ritirabile) add(CustomAccessibilityAction(Frasi.t("app_messaggi.ritira")) { onRitira(); true })
    }

    Box(
        Modifier
            .fillMaxWidth()
            .background(luce)
            .padding(start = 8.dp, end = 8.dp, top = if (primo) 6.dp else 1.dp, bottom = 1.dp)
            .then(
                if (rispondibile) {
                    Modifier.pointerInput(m.id) {
                        var superata = false
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                if (abs(spostamento) >= soglia) rispondi()
                                superata = false
                                ambito.launch { animate(spostamento, 0f, animationSpec = spring()) { v, _ -> spostamento = v } }
                            },
                            onDragCancel = {
                                superata = false
                                ambito.launch { animate(spostamento, 0f, animationSpec = spring()) { v, _ -> spostamento = v } }
                            },
                        ) { cambio, delta ->
                            val nuovo = spostamento + delta
                            // Solo verso l'inizio, e con un tetto: oltre la soglia si frena.
                            val massimo = soglia * 1.4f
                            spostamento = if (verso < 0) nuovo.coerceIn(-massimo, 0f) else nuovo.coerceIn(0f, massimo)
                            cambio.consume()
                            val oltre = abs(spostamento) >= soglia
                            if (oltre && !superata) vibra(vista, soglia = true)
                            superata = oltre
                        }
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        if (spostamento != 0f) {
            Icon(
                IconeChat.Rispondi,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 12.dp)
                    .size(24.dp)
                    .graphicsLayer {
                        alpha = avanzamento
                        scaleX = 0.6f + 0.4f * avanzamento
                        scaleY = 0.6f + 0.4f * avanzamento
                    },
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .absoluteOffset { IntOffset(spostamento.roundToInt(), 0) },
            horizontalArrangement = if (mio) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.Bottom,
        ) {
            if (gruppo && !mio) {
                if (ultimo) Avatar(autore, chiaveAutore, 32.dp) else Spacer(Modifier.width(32.dp))
                Spacer(Modifier.width(6.dp))
            }
            Box(
                Modifier.fillMaxWidth(0.84f),
                contentAlignment = if (mio) Alignment.CenterEnd else Alignment.CenterStart,
            ) {
                Surface(
                    color = sfondo,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shape = forma,
                    modifier = Modifier
                        .clip(forma)
                        .combinedClickable(
                            onClickLabel = if (consegna == Consegna.NON_INVIATO) Frasi.t("app_chat.riprova") else null,
                            onClick = { if (consegna == Consegna.NON_INVIATO) onNonInviato() },
                            onLongClickLabel = if (haAzioni) Frasi.t("comune.altre_azioni") else null,
                            // Il tocco lungo vibra da sé.
                            onLongClick = if (haAzioni) ({ menu = true }) else null,
                        )
                        .semantics(mergeDescendants = true) { customActions = azioniAccessibili },
                ) {
                    Column(Modifier.padding(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 6.dp)) {
                        if (gruppo && !mio && primo) {
                            Text(
                                autore,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = coloriDi(chiaveAutore).second,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        citazione?.let {
                            Citato(it, onCitazione)
                            Spacer(Modifier.height(4.dp))
                        }
                        val (corpo, corsivo) = when (m.stato) {
                            StatoMessaggio.LETTO -> (testo ?: "") to false
                            StatoMessaggio.NON_SI_APRE -> Frasi.t("messaggi.non_si_apre.titolo") to true
                            StatoMessaggio.NON_DISPONIBILE -> Frasi.t("messaggi.non_disponibile.titolo") to true
                        }
                        val oraESpunta: @Composable () -> Unit = {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (!m.attestato) {
                                    Icon(
                                        Icons.Filled.Warning,
                                        contentDescription = Frasi.t("messaggi.non_attestato"),
                                        tint = tenue,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                                Text(ora, style = MaterialTheme.typography.labelSmall, color = tenue)
                                consegna?.let { SegnoConsegna(it, tenue) }
                            }
                        }
                        if (condiviso != null && cartolina != null) {
                            Spacer(Modifier.height(3.dp))
                            cartolina(condiviso)
                            Box(Modifier.align(Alignment.End).padding(top = 4.dp)) { oraESpunta() }
                        } else {
                            TestoConOra(corpo, corsivo, oraESpunta)
                        }
                    }
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (rispondibile) {
                        DropdownMenuItem(
                            text = { Text(Frasi.t("app_chat.rispondi")) },
                            leadingIcon = { Icon(IconeChat.Rispondi, contentDescription = null) },
                            onClick = {
                                menu = false
                                onRispondi()
                            },
                        )
                    }
                    if (siCopia) {
                        DropdownMenuItem(
                            text = { Text(Frasi.t("app_chat.copia")) },
                            leadingIcon = { Icon(IconeChat.Copia, contentDescription = null) },
                            onClick = {
                                menu = false
                                appunti.setText(AnnotatedString(testo ?: ""))
                            },
                        )
                    }
                    if (ritirabile) {
                        DropdownMenuItem(
                            text = { Text(Frasi.t("app_messaggi.ritira"), color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            },
                            onClick = {
                                menu = false
                                onRitira()
                            },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Il testo con l'ora e la spunta in fondo: sull'ultima riga se c'è posto,
 * altrimenti sotto, allineate alla fine, come nelle chat.
 */
@Composable
private fun TestoConOra(testo: String, corsivo: Boolean, ora: @Composable () -> Unit) {
    val misura = remember { arrayOfNulls<TextLayoutResult>(1) }
    val spazio = with(LocalDensity.current) { 8.dp.roundToPx() }
    Layout(
        content = {
            Text(
                testo,
                style = MaterialTheme.typography.bodyLarge,
                fontStyle = if (corsivo) FontStyle.Italic else FontStyle.Normal,
                onTextLayout = { misura[0] = it },
            )
            ora()
        },
    ) { misurabili, vincoli ->
        val scritto = misurabili[0].measure(vincoli.copy(minWidth = 0, minHeight = 0))
        val orario = misurabili[1].measure(Constraints())
        val risultato = misura[0]
        val ultimaRiga = if (risultato != null && risultato.lineCount > 0) {
            ceil(risultato.getLineRight(risultato.lineCount - 1)).toInt()
        } else {
            Int.MAX_VALUE / 2
        }
        val accanto = ultimaRiga + spazio + orario.width
        val sullaRiga = accanto <= vincoli.maxWidth
        val larghezza = (if (sullaRiga) maxOf(scritto.width, accanto) else maxOf(scritto.width, orario.width))
            .coerceIn(vincoli.minWidth, vincoli.maxWidth)
        val altezza = if (sullaRiga) maxOf(scritto.height, orario.height) else scritto.height + orario.height
        val sopra = if (sullaRiga) altezza - orario.height else scritto.height
        layout(larghezza, altezza) {
            scritto.placeRelative(0, 0)
            orario.placeRelative(larghezza - orario.width, sopra)
        }
    }
}

/** Il messaggio citato, dentro la nuvoletta che gli risponde: toccarlo porta lì. */
@Composable
private fun Citato(citazione: Citazione, onCitazione: (String) -> Unit) {
    val accento = MaterialTheme.colorScheme.tertiary
    Row(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
            .clickable(enabled = citazione.autore != null) { onCitazione(citazione.id) }
            .padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(3.dp)
                .height(36.dp)
                .background(accento),
        )
        Column(Modifier.padding(start = 8.dp, top = 4.dp, bottom = 4.dp)) {
            citazione.autore?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = accento,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                citazione.testo,
                style = MaterialTheme.typography.bodySmall,
                fontStyle = if (citazione.autore == null) FontStyle.Italic else FontStyle.Normal,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Una piccola pillola al centro: il giorno, o ciò che è successo al gruppo. */
@Composable
private fun Pillola(testo: String) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = RoundedCornerShape(50)) {
            Text(
                testo,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
internal fun SeparatoreGiorno(giorno: LocalDate, orologio: Orologio) {
    Pillola(orologio.separatore(giorno))
}

@Composable
internal fun RigaEvento(frase: String) {
    Pillola(frase)
}

/** Dove cominciano i messaggi che non erano ancora stati letti. */
@Composable
internal fun RigaNonLetti() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .background(MaterialTheme.colorScheme.surfaceContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            Frasi.t("app_chat.non_letti"),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.padding(vertical = 6.dp),
        )
    }
}
