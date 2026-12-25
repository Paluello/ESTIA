// I pezzi con cui si disegnano i post e le risposte, nella forma di Threads:
// l'avatar nella sua colonna, a destra nome, ora e testo, la linea che lega
// una risposta a ciò a cui risponde. Li usano la bacheca, i profili e il post
// aperto, così una misura cambia in un posto solo. Come `Filo.swift`.

package org.estia.app.schermate.sociale

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.icu.util.ULocale
import android.util.Patterns
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import org.estia.app.Commento
import org.estia.app.Frasi
import org.estia.app.Post
import org.estia.app.aspetto.Atkinson
import org.estia.app.aspetto.Lenti
import org.estia.app.aspetto.Segni

/**
 * Le misure del filo, prese da Threads (threads.com, il 24/12/2026): testo 15
 * su righe di 21, numeri 13, foto a 6 punti l'una dall'altra con gli angoli
 * di 8. La colonna dell'avatar è di 48 punti: 36 di avatar e 12 di vuoto. Il
 * testo comincia lì, e lì ricominciano foto e pulsanti.
 */
internal object Filo {
    val margine = 12.dp
    val avatar = 36.dp
    val spazio = 12.dp
    val sopra = 12.dp

    /** L'avatar sta un filo più in basso del nome, e così pare allineato. */
    val scarto = 4.dp

    /** Dove comincia il testo. */
    val testo = margine + avatar + spazio

    /** Il centro della colonna dell'avatar, dove scende la linea. */
    val asse = margine + avatar / 2

    /** Le risposte dentro una risposta: un passo più a destra, avatar piccolo. */
    val avatarPiccolo = 28.dp
    val testoPiccolo = testo + avatarPiccolo + 10.dp

    val carattere = TextStyle(fontFamily = Atkinson, fontSize = 15.sp, lineHeight = 21.sp)
    val nome = carattere.copy(fontWeight = FontWeight.SemiBold, lineHeight = 20.sp)
    val conto = TextStyle(fontFamily = Atkinson, fontSize = 13.sp, lineHeight = 18.sp)
}

/**
 * Un post o una risposta è cambiato in una pagina: le altre che lo mostrano si
 * aggiornano senza rileggere. Il cuore messo nel post aperto si ritrova già
 * acceso tornando alla bacheca.
 */
internal sealed interface NovitaPost {
    data class Cambiato(val post: Post) : NovitaPost
    data class Eliminato(val id: String) : NovitaPost
    data class Commenti(val post: String, val commenti: List<Commento>) : NovitaPost

    companion object {
        private val _canale = MutableSharedFlow<NovitaPost>(extraBufferCapacity = 64)
        val canale: SharedFlow<NovitaPost> = _canale.asSharedFlow()
        fun manda(novita: NovitaPost) {
            _canale.tryEmit(novita)
        }
    }
}

/**
 * Dove porta un tocco su un post o su una risposta. Con `fuoco` la pagina si
 * apre su quella risposta: sopra ciò a cui risponde, sotto le sue risposte.
 */
internal data class PostAperto(
    val post: Post,
    val fuoco: String? = null,
    /** Le risposte già lette: la pagina si disegna subito. */
    val commenti: List<Commento>? = null,
    /** Si è toccato il fumetto: la tastiera è già pronta. */
    val scrivi: Boolean = false,
)

/** Quanto tempo fa, in una parola: «2 h». Oltre la settimana, la data. */
internal object QuandoPost {
    private val lingua: Locale get() = Locale.forLanguageTag(Frasi.lingua)

    fun breve(iso: String): String {
        val quando = runCatching { Instant.parse(iso) }.getOrNull() ?: return ""
        val passati = Duration.between(quando, Instant.now())
        val (quanti, unita) = when {
            passati.toMinutes() < 60 -> passati.toMinutes().coerceAtLeast(1) to MeasureUnit.MINUTE
            passati.toHours() < 24 -> passati.toHours() to MeasureUnit.HOUR
            passati.toDays() < 7 -> passati.toDays() to MeasureUnit.DAY
            else -> return quando.atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(lingua))
        }
        return MeasureFormat.getInstance(ULocale.forLocale(lingua), MeasureFormat.FormatWidth.SHORT)
            .formatMeasures(Measure(quanti, unita))
    }

    fun intera(iso: String): String = runCatching {
        Instant.parse(iso).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.LONG, FormatStyle.SHORT).withLocale(lingua))
    }.getOrDefault(iso)
}

/** Nome, eventuale Casa, ora: una riga sola, com'è «nome › argomento 2 h». */
@Composable
internal fun IntestazioneFilo(
    nome: String,
    quando: String,
    /** Dove porta il nome, se chi scrive ha un profilo che si apre da qui. */
    onPersona: (() -> Unit)?,
    modifier: Modifier = Modifier,
    /** Il nome dell'altra Casa, se viene da fuori. */
    casa: String? = null,
    autore: Boolean = false,
    menu: (@Composable () -> Unit)? = null,
) {
    val tenue = MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                nome,
                style = Filo.nome,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .then(if (onPersona != null) Modifier.clickable(onClick = onPersona) else Modifier),
            )
            if (casa != null) {
                Icon(Segni.Avanti, contentDescription = null, tint = tenue, modifier = Modifier.size(11.dp))
                Text(
                    casa,
                    style = Filo.carattere,
                    color = tenue,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            val intera = QuandoPost.intera(quando)
            Text(
                QuandoPost.breve(quando),
                style = Filo.carattere,
                color = tenue,
                maxLines = 1,
                modifier = Modifier.semantics { contentDescription = intera },
            )
            if (autore) Text("· ${Frasi.t("commento.autore")}", style = Filo.carattere, color = tenue, maxLines = 1)
        }
        menu?.invoke()
    }
}

/**
 * I tre puntini. Il segno è piccolo e sta in linea col nome, ma si tocca largo
 * quanto un dito.
 */
@Composable
internal fun PuntiniFilo(etichetta: String, voci: @Composable ColumnScope.(chiudi: () -> Unit) -> Unit) {
    var aperto by remember { mutableStateOf(false) }
    Box {
        // Alto come la riga del nome: l'area da toccare esce sopra e sotto.
        Box(Modifier.size(width = 40.dp, height = 20.dp), contentAlignment = Alignment.CenterEnd) {
            Box(
                Modifier
                    .offset(x = 12.dp)
                    .semantics { contentDescription = etichetta }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(bounded = false, radius = 20.dp),
                        role = Role.Button,
                    ) { aperto = true }
                    .size(44.dp, 20.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Segni.Puntini, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
        }
        DropdownMenu(
            expanded = aperto,
            onDismissRequest = { aperto = false },
            shape = RoundedCornerShape(16.dp),
            offset = DpOffset(0.dp, 8.dp),
            modifier = Modifier.widthIn(min = 200.dp),
        ) { voci { aperto = false } }
    }
}

/** Un pulsante sotto il post: il segno, e il numero solo se c'è. */
@Composable
internal fun SegnoAzione(
    icona: ImageVector,
    etichetta: String,
    conto: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    acceso: Boolean = false,
    colore: Color = LocalContentColor.current,
    lato: Dp = 21.dp,
) {
    val scala = remember { Animatable(1f) }
    var prima by remember { mutableStateOf(acceso) }
    LaunchedEffect(acceso) {
        // Un piccolo salto quando si accende, non quando la riga compare già accesa.
        if (acceso && !prima) {
            scala.snapTo(0.7f)
            scala.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
        }
        prima = acceso
    }
    val tinta by animateColorAsState(if (acceso) Lenti.cuore() else colore, label = "segno")
    Row(
        modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = 24.dp),
                role = Role.Button,
                onClick = onClick,
            )
            .semantics(mergeDescendants = true) {
                contentDescription = etichetta
                if (conto > 0) stateDescription = "$conto"
            }
            .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icona, contentDescription = null, tint = tinta, modifier = Modifier.size(lato).scale(scala.value))
        if (conto > 0) {
            Text("$conto", style = Filo.conto, color = tinta, modifier = Modifier.clearAndSetSemantics {})
        }
    }
}

/** I tre segni sotto un post o una risposta. Il cuore manca dove non arriverebbe. */
@Composable
internal fun AzioniFilo(
    cuore: Boolean?,
    cuori: Int,
    risposte: Int,
    onCuore: () -> Unit,
    onRispondi: () -> Unit,
    onCondividi: () -> Unit,
    modifier: Modifier = Modifier,
    colore: Color = LocalContentColor.current,
    lato: Dp = 21.dp,
    fra: Dp = 4.dp,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(fra), verticalAlignment = Alignment.CenterVertically) {
        if (cuore != null) {
            SegnoAzione(
                if (cuore) Segni.CuorePieno else Segni.Cuore,
                Frasi.t(if (cuore) "post.togli_mi_piace" else "post.metti_mi_piace"),
                cuori,
                onCuore,
                acceso = cuore,
                colore = colore,
                lato = lato,
            )
        }
        SegnoAzione(Segni.Fumetto, Frasi.t("commento.rispondi"), risposte, onRispondi, colore = colore, lato = lato)
        SegnoAzione(Segni.Aereo, Frasi.t("app_condividi.titolo"), 0, onCondividi, colore = colore, lato = lato)
    }
}

/**
 * La linea che scende dall'avatar fino in fondo alla riga: ciò che viene dopo
 * risponde a questo.
 */
internal fun Modifier.lineaFilo(colore: Color): Modifier = drawBehind {
    val sopra = (Filo.sopra + Filo.scarto + Filo.avatar + 6.dp).toPx()
    if (size.height <= sopra) return@drawBehind
    val larga = 2.dp.toPx()
    drawRoundRect(
        colore,
        topLeft = Offset(Filo.asse.toPx() - larga / 2, sopra),
        size = Size(larga, size.height - sopra),
        cornerRadius = CornerRadius(larga / 2),
    )
}

/**
 * Il gomito che dalla linea entra in una risposta rientrata, e la linea che
 * prosegue se sotto ce n'è un'altra. `arrivo` è quanto è in basso il centro di
 * ciò a cui arriva.
 */
internal fun Modifier.gomitoFilo(colore: Color, arrivo: Dp, continua: Boolean): Modifier = drawBehind {
    val x = Filo.asse.toPx()
    val y = arrivo.toPx()
    val raggio = 12.dp.toPx()
    val linea = Path().apply {
        moveTo(x, 0f)
        lineTo(x, y - raggio)
        quadraticTo(x, y, x + raggio, y)
        lineTo(Filo.testo.toPx() - 5.dp.toPx(), y)
        if (continua) {
            moveTo(x, y - raggio)
            lineTo(x, size.height)
        }
    }
    drawPath(linea, colore, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
}

/**
 * I collegamenti scritti in un testo, che si possono toccare. Solo http e
 * https: un altro schema aprirebbe un'altra app senza dirlo.
 */
@Composable
internal fun collegamentiVivi(testo: String): AnnotatedString {
    val colore = Lenti.collegamento()
    return remember(testo, colore) {
        val stile = TextLinkStyles(SpanStyle(color = colore, textDecoration = TextDecoration.Underline))
        buildAnnotatedString {
            append(testo)
            val trova = Patterns.WEB_URL.matcher(testo)
            while (trova.find()) {
                val scritto = trova.group()
                // «nome@casa.it» non è un sito, e nemmeno «ciao.Come» senza spazio.
                if (trova.start() > 0 && testo[trova.start() - 1] == '@') continue
                val url = when {
                    scritto.startsWith("https://", true) || scritto.startsWith("http://", true) -> scritto
                    scritto.startsWith("www.", true) -> "https://$scritto"
                    else -> continue
                }
                addLink(LinkAnnotation.Url(url, stile), trova.start(), trova.end())
            }
        }
    }
}

/** Lo spazio bianco fra due cose, in piedi. */
@Composable
internal fun Vuotino(alto: Dp) = Spacer(Modifier.height(alto).width(1.dp))
