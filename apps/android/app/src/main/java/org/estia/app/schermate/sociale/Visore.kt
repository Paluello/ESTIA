// Le fotografie di un post a schermo intero, all'originale: si scorrono di
// lato, si allargano con due dita o con due tocchi, e si chiudono col tasto
// indietro o con la croce.

package org.estia.app.schermate.sociale

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.estia.app.Casa
import org.estia.app.Frasi
import org.estia.app.Post
import org.estia.app.Variante
import org.estia.app.percorsoImmagine

@Composable
internal fun Visore(casa: Casa, post: Post, iniziale: Int, onChiudi: () -> Unit) {
    Dialog(onDismissRequest = onChiudi, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val stato = rememberPagerState(initialPage = iniziale.coerceIn(0, post.images.lastIndex)) { post.images.size }
        val configurazione = LocalConfiguration.current
        val lato = with(LocalDensity.current) {
            maxOf(configurazione.screenWidthDp, configurazione.screenHeightDp).dp.roundToPx()
        }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(stato, modifier = Modifier.fillMaxSize(), key = { post.images[it].id }) { pagina ->
                val immagine = post.images[pagina]
                Zoomabile {
                    ImmagineCasa(
                        casa,
                        percorsoImmagine(immagine.id, Variante.Originale, post.remoto, post.author.username),
                        lato,
                        immagine.altText.ifBlank { Frasi.t("post.immagine_di", mapOf("nome" to post.author.displayName)) },
                        Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                    )
                }
            }
            Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                IconButton(onClick = onChiudi, modifier = Modifier.align(Alignment.TopStart).padding(4.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = Frasi.t("comune.chiudi"), tint = Color.White)
                }
                if (post.images.size > 1) {
                    Text(
                        "${stato.currentPage + 1}/${post.images.size}",
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 16.dp),
                    )
                }
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                    val testo = post.images.getOrNull(stato.currentPage)?.altText.orEmpty()
                    if (testo.isNotBlank()) {
                        Text(
                            testo,
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color.Black.copy(alpha = 0.5f))
                                .padding(16.dp),
                        )
                    }
                    if (post.images.size > 1) {
                        Puntini(post.images.size, stato.currentPage, Modifier.align(Alignment.CenterHorizontally).padding(16.dp))
                    }
                }
            }
        }
    }
}

/**
 * Allargare con due dita e spostare quando è allargata; con un dito solo e
 * l'immagine alla sua misura il gesto resta della fila, che scorre.
 */
@Composable
private fun Zoomabile(contenuto: @Composable () -> Unit) {
    var scala by remember { mutableFloatStateOf(1f) }
    var spostamento by remember { mutableStateOf(Offset.Zero) }
    var misura by remember { mutableStateOf(IntSize.Zero) }

    fun limita(o: Offset): Offset {
        val maxX = misura.width * (scala - 1f) / 2f
        val maxY = misura.height * (scala - 1f) / 2f
        return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
    }

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { misura = it }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { punto ->
                        if (scala > 1f) {
                            scala = 1f
                            spostamento = Offset.Zero
                        } else {
                            scala = 2.5f
                            val centro = Offset(misura.width / 2f, misura.height / 2f)
                            spostamento = limita((centro - punto) * 1.5f)
                        }
                    },
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val evento = awaitPointerEvent()
                        val dita = evento.changes.count { it.pressed }
                        if (dita >= 2 || scala > 1f) {
                            scala = (scala * evento.calculateZoom()).coerceIn(1f, 5f)
                            spostamento = if (scala <= 1f) Offset.Zero else limita(spostamento + evento.calculatePan())
                            evento.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (evento.changes.any { it.pressed })
                }
            }
            .graphicsLayer {
                scaleX = scala
                scaleY = scala
                translationX = spostamento.x
                translationY = spostamento.y
            },
        contentAlignment = Alignment.Center,
    ) { contenuto() }
}
