// I pezzi che tornano in ogni pagina, dal design approvato il 22/12/2026: il
// pavimento di piastrelle della Casa, la targa col suo nome, i pulsanti larghi,
// i titoli. Gli stessi di `Aspetto/Segni.swift`.

package org.estia.app.aspetto

import android.app.Activity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/** Il pavimento della Casa: la sua piastrella, ripetuta. */
@Composable
fun Pavimento(chiave: String, modifier: Modifier = Modifier, lato: Dp = 65.dp, spento: Boolean = false) {
    val g = remember(chiave) { Graniglia(chiave) }
    val senzaColore = remember { Paint().apply { colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) } }
    Canvas(modifier.clipToBounds().clearAndSetSemantics {}) {
        // Un numero intero di piastrelle in larghezza, così ai bordi non resta
        // mezza. Lati e metà cadono su pixel interi, o fra una piastrella e
        // l'altra si vede un filo; l'ultima a destra sborda di poco.
        val colonne = max(1, (size.width / lato.toPx()).roundToInt())
        val passo = ceil(size.width / colonne / 2) * 2
        if (passo <= 0f) return@Canvas
        fun stendi() {
            drawRect(g.fondo)
            repeat(ceil(size.height / passo).toInt()) { riga ->
                repeat(colonne) { colonna ->
                    withTransform({
                        translate(colonna * passo, riga * passo)
                        scale(passo / 100f, passo / 100f, pivot = Offset.Zero)
                    }) { with(g) { dipingi() } }
                }
            }
        }
        if (spento) {
            drawIntoCanvas { tela ->
                tela.saveLayer(androidx.compose.ui.geometry.Rect(Offset.Zero, size), senzaColore)
                stendi()
                tela.restore()
            }
        } else {
            stendi()
        }
    }
}

private val blu = Color(0xFF2F4F6E)

/**
 * La targa smaltata col nome della Casa. I colori sono fissi: è un oggetto,
 * non segue il tema.
 */
@Composable
fun Targa(nome: String, modifier: Modifier = Modifier) {
    val forma = RoundedCornerShape(10.dp)
    Box(
        modifier
            .padding(horizontal = 32.dp)
            .shadow(10.dp, forma)
            .background(Color(0xFFFDFDFB), forma)
            .padding(6.dp)
            .border(2.5.dp, blu, RoundedCornerShape(6.dp))
            .padding(start = 22.dp, end = 22.dp, top = 12.dp, bottom = 13.dp),
    ) {
        Text(
            nome,
            style = TextStyle(fontFamily = Besley, fontWeight = FontWeight.SemiBold, fontSize = 27.sp, lineHeight = 33.sp),
            color = blu,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { heading() },
        )
    }
}

/** In cima alle pagine di una Casa: il suo pavimento, con la targa sopra. */
@Composable
fun TestataCasa(nome: String, chiave: String?, modifier: Modifier = Modifier, altezza: Dp = 300.dp, spenta: Boolean = false) {
    Box(modifier.fillMaxWidth().height(altezza).background(MaterialTheme.colorScheme.surfaceContainer), Alignment.Center) {
        if (chiave != null) Pavimento(chiave, Modifier.fillMaxSize().alpha(if (spenta) 0.45f else 1f), spento = spenta)
        Targa(nome, Modifier.padding(top = 48.dp))
    }
}

/** La freccetta: c'è solo dove toccando si apre qualcosa. */
@Composable
fun Freccetta(modifier: Modifier = Modifier) {
    Icon(Segni.Avanti, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier.size(16.dp))
}

/** Un titolo dentro una pagina («14 persone», «Case vicine»). */
@Composable
fun TitoloSezione(testo: String, modifier: Modifier = Modifier) {
    Text(
        testo,
        style = MaterialTheme.typography.titleLarge.copy(fontSize = 21.sp, fontWeight = FontWeight.Bold),
        modifier = modifier.fillMaxWidth().semantics { heading() },
    )
}

/** Il pulsante largo e scuro: l'azione principale di una pagina. */
@Composable
fun PulsanteLargo(
    testo: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    acceso: Boolean = true,
    icona: ImageVector? = null,
    /** La seconda azione: stessa forma, più quieta. */
    tenue: Boolean = false,
) {
    val colori = MaterialTheme.colorScheme
    Button(
        onClick = onClick,
        enabled = acceso,
        shape = RoundedCornerShape(28.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (tenue) colori.surfaceContainer else colori.primary,
            contentColor = if (tenue) colori.onSurface else colori.onPrimary,
            // Spento resta leggibile: cambia fondo, non sbiadisce la scritta.
            disabledContainerColor = colori.surfaceContainer,
            disabledContentColor = colori.onSurfaceVariant,
        ),
        modifier = modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp),
    ) {
        if (icona != null) {
            Icon(icona, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(testo, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}

/** Il titolo grande e due righe, dove una pagina è vuota. */
@Composable
fun Parole(titolo: String, testo: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            titolo,
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.semantics { heading() },
        )
        if (testo.isNotEmpty()) {
            Text(
                testo,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, lineHeight = 25.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Un gruppo di righe: il titolo piccolo, e le righe nel loro riquadro. */
@Composable
fun Gruppo(titolo: String?, modifier: Modifier = Modifier, nota: String? = null, righe: List<@Composable () -> Unit>) {
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 20.dp)) {
        if (titolo != null) {
            Text(
                titolo,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 7.dp).semantics { heading() },
            )
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer)) {
            righe.forEachIndexed { i, contenuto ->
                if (i > 0) HorizontalDivider(Modifier.padding(start = 16.dp, end = 16.dp), color = MaterialTheme.colorScheme.outline)
                contenuto()
            }
        }
        if (nota != null) {
            Text(
                nota,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 7.dp),
            )
        }
    }
}

/**
 * Ora, batteria e gesti stanno sopra la pagina: dove il fondo non è quello del
 * tema seguono il suo colore, e poi tornano com'erano.
 */
@Composable
fun BarreDiSistema(scritteChiare: Boolean) {
    val vista = LocalView.current
    DisposableEffect(scritteChiare) {
        val barre = (vista.context as? Activity)?.window?.let { WindowCompat.getInsetsController(it, vista) }
        val ora = barre?.isAppearanceLightStatusBars
        val gesti = barre?.isAppearanceLightNavigationBars
        barre?.isAppearanceLightStatusBars = !scritteChiare
        barre?.isAppearanceLightNavigationBars = !scritteChiare
        onDispose {
            if (ora != null) barre.isAppearanceLightStatusBars = ora
            if (gesti != null) barre.isAppearanceLightNavigationBars = gesti
        }
    }
}
