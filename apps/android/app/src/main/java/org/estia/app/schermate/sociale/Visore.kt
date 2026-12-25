// Le foto di un post a tutto schermo: si sfogliano, si ingrandiscono con due
// dita o due tocchi, si chiudono tirando giù, col gesto indietro o con la
// croce. Sotto, come in Threads, solo cuore, commento e condividi, al centro
// (chiesto da Mattia il 25/12/2026).

package org.estia.app.schermate.sociale

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import kotlin.math.abs
import kotlinx.coroutines.launch
import org.estia.app.Casa
import org.estia.app.Frasi
import org.estia.app.Post
import org.estia.app.Variante
import org.estia.app.aspetto.Segni
import org.estia.app.percorsoImmagine

@Composable
internal fun Visore(
    casa: Casa,
    post: Post,
    iniziale: Int,
    errore: String?,
    onCuore: () -> Unit,
    /** Si vuole rispondere: chi l'ha aperto chiude la foto e porta al post. */
    onCommenta: () -> Unit,
    onChiudi: () -> Unit,
) {
    Dialog(
        onDismissRequest = onChiudi,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // Sul nero l'ora e la batteria sono chiare, anche di giorno; il velo
        // della finestra non serve, il nero lo mette la foto.
        val finestra = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            finestra?.let {
                it.setDimAmount(0f)
                WindowCompat.getInsetsController(it, it.decorView).apply {
                    isAppearanceLightStatusBars = false
                    isAppearanceLightNavigationBars = false
                }
            }
        }
        FotoAperta(casa, post, iniziale, errore, onCuore, onCommenta, onChiudi)
    }
}

@Composable
internal fun FotoAperta(
    casa: Casa,
    post: Post,
    iniziale: Int,
    errore: String?,
    onCuore: () -> Unit,
    onCommenta: () -> Unit,
    onChiudi: () -> Unit,
) {
    val sociale = LocalSociale.current
    val ambito = rememberCoroutineScope()
    val stato = rememberPagerState(initialPage = iniziale.coerceIn(0, post.images.lastIndex)) { post.images.size }
    val configurazione = LocalConfiguration.current
    val densita = LocalDensity.current
    val lato = with(densita) { maxOf(configurazione.screenWidthDp, configurazione.screenHeightDp).dp.roundToPx() }
    val soglia = with(densita) { 110.dp.toPx() }
    val discesa = remember { Animatable(0f) }
    var ingrandita by remember { mutableStateOf(false) }
    var condiviso by remember { mutableStateOf<DaCondividere?>(null) }
    LaunchedEffect(stato.settledPage) { ingrandita = false }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 1f - (abs(discesa.value) / (soglia * 4)).coerceAtMost(0.6f)))
            .draggable(
                rememberDraggableState { delta -> ambito.launch { discesa.snapTo(discesa.value + delta) } },
                Orientation.Vertical,
                enabled = !ingrandita,
                onDragStopped = { velocita ->
                    if (abs(discesa.value) > soglia || abs(velocita) > 2_500f) onChiudi() else ambito.launch { discesa.animateTo(0f) }
                },
            ),
    ) {
        HorizontalPager(
            stato,
            modifier = Modifier.fillMaxSize().graphicsLayer { translationY = discesa.value },
            userScrollEnabled = !ingrandita,
            key = { post.images[it].id },
        ) { pagina ->
            val immagine = post.images[pagina]
            fun percorso(quale: Variante) = percorsoImmagine(immagine.id, quale, post.remoto, post.author.username)
            Zoomabile(attiva = pagina == stato.settledPage, onIngrandita = { ingrandita = it }) {
                // Sotto l'originale resta la miniatura già arrivata.
                ImmagineCasa(
                    casa, percorso(Variante.Miniatura), latoMiniatura(), descrizioneDi(immagine, post),
                    Modifier.fillMaxSize(), contentScale = ContentScale.Fit, fondo = Color.Black,
                )
                ImmagineCasa(
                    casa, percorso(Variante.Originale), lato, null,
                    Modifier.fillMaxSize(), contentScale = ContentScale.Fit, discreta = true,
                )
            }
        }
        AnimatedVisibility(
            abs(discesa.value) < 10f,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(Modifier.fillMaxSize()) {
                IconButton(
                    onClick = onChiudi,
                    colors = IconButtonDefaults.iconButtonColors(
                        containerColor = Color.Black.copy(alpha = 0.35f),
                        contentColor = Color.White,
                    ),
                    modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(8.dp).size(48.dp),
                ) { Icon(Segni.Chiudi, contentDescription = Frasi.t("comune.chiudi")) }
                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        // Su una foto alta i segni restano leggibili.
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.5f))))
                        .navigationBarsPadding()
                        .padding(top = 24.dp, bottom = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    errore?.let {
                        Text(it, style = Filo.conto, color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 16.dp))
                    }
                    AzioniFilo(
                        cuore = if (cuoreDisponibile(post)) post.liked else null,
                        cuori = post.likeCount,
                        risposte = post.commentCount,
                        onCuore = onCuore,
                        onRispondi = onCommenta,
                        onCondividi = { condiviso = DaCondividere(post) },
                        colore = Color.White,
                        lato = 25.dp,
                        fra = 12.dp,
                    )
                }
            }
        }
        // «Mandato a…» si vede anche da qui; «Vedi» lascia la foto.
        MostraAvvisi(sociale, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 56.dp)) {
            sociale.scriviA = it
            onChiudi()
        }
    }
    condiviso?.let { FoglioCondividi(casa, it) { condiviso = null } }
}

/**
 * Allargare con due dita e spostare quando è allargata; con un dito solo e
 * l'immagine alla sua misura il gesto resta della fila, che scorre.
 */
@Composable
private fun Zoomabile(attiva: Boolean, onIngrandita: (Boolean) -> Unit, contenuto: @Composable () -> Unit) {
    var scala by remember { mutableFloatStateOf(1f) }
    var spostamento by remember { mutableStateOf(Offset.Zero) }
    var misura by remember { mutableStateOf(IntSize.Zero) }
    // Passando alla foto dopo, questa torna intera.
    LaunchedEffect(attiva) {
        if (!attiva) {
            scala = 1f
            spostamento = Offset.Zero
        }
    }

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
                        onIngrandita(scala > 1f)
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
                    onIngrandita(scala > 1f)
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
