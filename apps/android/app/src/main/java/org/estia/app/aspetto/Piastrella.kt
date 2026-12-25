// La piastrella della Casa, come `apps/web/src/ui/Piastrella.tsx`: un disegno
// di graniglia ricavato dalla chiave pubblica, così la stessa Casa ha lo
// stesso segno sul telefono, sul PC e nel pannello.
//
// Non è una verifica: le combinazioni sono qualche migliaio, e due Case
// possono averla uguale. Per questo TalkBack non la legge e il nome della
// Casa sta sempre scritto accanto. I colori sono fissi e non seguono il tema.

package org.estia.app.aspetto

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.security.MessageDigest
import kotlin.math.cos
import kotlin.math.sin

private val chiari = listOf(0xFFF3EAD8, 0xFFE9D3A6, 0xFFD9E4DC, 0xFFE8D2C6)
private val scuri = listOf(0xFF1F3A30, 0xFF7A3B2A, 0xFF2F4F6E, 0xFF8A6418)

internal data class Disegno(
    val fondo: Long,
    val grande: Long,
    val piccolo: Long,
    val motivoGrande: Int,
    val motivoPiccolo: Int,
)

/** I primi sei byte dello SHA-256 della chiave, come nel web. */
internal fun disegno(chiave: String): Disegno {
    val b = MessageDigest.getInstance("SHA-256").digest(chiave.toByteArray()).map { it.toInt() and 0xFF }
    val fondoChiaro = b[0] % 2 == 0
    val gruppoFondo = if (fondoChiaro) chiari else scuri
    val gruppoMotivo = if (fondoChiaro) scuri else chiari
    val grandeI = b[2] % 4
    val restanti = gruppoMotivo.filterIndexed { i, _ -> i != grandeI }
    return Disegno(
        fondo = gruppoFondo[b[1] % 4],
        grande = gruppoMotivo[grandeI],
        piccolo = restanti[b[3] % restanti.size],
        motivoGrande = b[4] % 6,
        motivoPiccolo = b[5] % 5,
    )
}

private fun poligono(vararg punti: Pair<Float, Float>) = Path().apply {
    moveTo(punti[0].first, punti[0].second)
    for (p in punti.drop(1)) lineTo(p.first, p.second)
    close()
}

private fun arco(raggio: Float, da: Double, a: Double, passi: Int = 16) = (0..passi).map { i ->
    val t = Math.toRadians(da + (a - da) * i / passi)
    (50 + raggio * cos(t)).toFloat() to (50 + raggio * sin(t)).toFloat()
}

private fun ovale(x: Float, y: Float, l: Float) = Path().apply {
    addOval(androidx.compose.ui.geometry.Rect(Offset(x, y), Size(l, l)))
}

private fun rettangolo(x: Float, y: Float, w: Float, h: Float) = Path().apply {
    addRect(androidx.compose.ui.geometry.Rect(Offset(x, y), Size(w, h)))
}

private fun grande(motivo: Int): Path = when (motivo) {
    1 -> poligono(50f to 14f, 86f to 50f, 50f to 86f, 14f to 50f)
    2 -> Path().apply {
        moveTo(0f, 0f)
        quadraticTo(50f, 0f, 50f, 50f)
        quadraticTo(0f, 50f, 0f, 0f)
        close()
    }
    3 -> poligono(
        50f to 18f, 58f to 42f, 82f to 50f, 58f to 58f,
        50f to 82f, 42f to 58f, 18f to 50f, 42f to 42f,
    )
    4 -> rettangolo(16f, 16f, 34f, 34f)
    5 -> poligono(*(arco(50f, 180.0, 270.0) + arco(32f, 270.0, 180.0)).toTypedArray())
    else -> ovale(20f, 20f, 60f)
}

private fun piccolo(motivo: Int): Path = when (motivo) {
    1 -> poligono(12f to 4.93f, 19.07f to 12f, 12f to 19.07f, 4.93f to 12f)
    2 -> poligono(0f to 0f, 22f to 0f, 0f to 22f)
    3 -> ovale(42f, 42f, 16f)
    4 -> rettangolo(0f, 46f, 50f, 4f)
    else -> ovale(5f, 5f, 14f)
}

/** Il disegno pronto da stendere: i due motivi si calcolano una volta sola. */
internal class Graniglia(chiave: String) {
    private val d = disegno(chiave)
    private val grande = grande(d.motivoGrande)
    private val piccolo = piccolo(d.motivoPiccolo)
    val fondo = Color(d.fondo)

    /** Un quarto, ripetuto quattro volte a specchio nel quadrato 100 × 100, senza il fondo. */
    fun DrawScope.dipingi() {
        for ((sx, sy) in specchi) {
            withTransform({ scale(sx, sy, pivot = Offset(50f, 50f)) }) {
                clipRect(0f, 0f, 50f, 50f) {
                    drawPath(grande, Color(d.grande))
                    drawPath(piccolo, Color(d.piccolo))
                }
            }
        }
    }

    private companion object {
        val specchi = listOf(1f to 1f, -1f to 1f, 1f to -1f, -1f to -1f)
    }
}

@Composable
fun Piastrella(chiave: String, lato: Dp = 40.dp, modifier: Modifier = Modifier) {
    val g = remember(chiave) { Graniglia(chiave) }
    Canvas(
        modifier
            .size(lato)
            .clip(RoundedCornerShape(lato * 0.24f))
            .clearAndSetSemantics {},
    ) {
        scale(size.width / 100f, size.height / 100f, pivot = Offset.Zero) {
            drawRect(g.fondo, size = Size(100f, 100f))
            with(g) { dipingi() }
        }
    }
}
