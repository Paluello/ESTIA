// Lo scanner del QR dentro l'app: chi la apre per la prima volta cerca un
// pulsante per inquadrare, non sa che deve uscire e usare la fotocamera.
//
// L'immagine resta sul telefono: CameraX dà i fotogrammi, ZXing ci cerca un
// QR, e si tiene solo quello che comincia con `estia://`. Un QR qualsiasi
// inquadrato per sbaglio non fa niente.

package org.estia.app.schermate

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.util.concurrent.Executors
import kotlinx.coroutines.launch
import org.estia.app.Frasi
import org.estia.app.aspetto.BarreDiSistema
import org.estia.app.aspetto.Segni
import org.estia.app.schermate.sociale.tocco

@Composable
internal fun Scanner(onChiudi: () -> Unit, onTrovato: (String) -> Unit) {
    val contesto = LocalContext.current
    val haFotocamera = remember { contesto.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
    fun permesso() = ContextCompat.checkSelfPermission(contesto, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var concesso by remember { mutableStateOf(permesso()) }
    var negato by remember { mutableStateOf(false) }
    var guasta by remember { mutableStateOf(false) }
    val chiedi = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        concesso = it
        negato = !it
    }
    LaunchedEffect(Unit) { if (haFotocamera && !concesso) chiedi.launch(Manifest.permission.CAMERA) }
    // Tornando dalle impostazioni del telefono il permesso può esserci.
    LifecycleResumeEffect(Unit) {
        if (permesso()) {
            concesso = true
            negato = false
        }
        onPauseOrDispose { }
    }
    BackHandler(onBack = onChiudi)
    BarreDiSistema(scritteChiare = true)

    Box(Modifier.fillMaxSize().background(Color.Black).semantics { paneTitle = Frasi.t("ingresso_app.scanner.titolo") }) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            when {
                !haFotocamera -> Avviso("ingresso_app.scanner.non_supportato")
                guasta -> Avviso("ingresso_app.scanner.non_disponibile")
                concesso -> {
                    Fotocamera(onGuasta = { guasta = true }, onTrovato = onTrovato)
                    Mirino()
                    Text(
                        Frasi.t("ingresso_app.scanner.aiuto"),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .safeDrawingPadding()
                            .padding(24.dp)
                            .widthIn(max = 420.dp)
                            .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                    )
                }
                negato -> Avviso("ingresso_app.scanner.negato") {
                    Button(
                        onClick = {
                            contesto.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", contesto.packageName, null)),
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                    ) { Text(Frasi.t("ingresso_app.scanner.impostazioni"), fontWeight = FontWeight.Bold) }
                }
            }
            IconButton(
                onClick = onChiudi,
                modifier = Modifier.safeDrawingPadding().padding(8.dp).background(Color.Black.copy(alpha = 0.35f), CircleShape),
            ) { Icon(Segni.Chiudi, contentDescription = Frasi.t("ingresso_app.scanner.annulla")) }
        }
    }
}

@Composable
private fun Avviso(chiave: String, azione: (@Composable () -> Unit)? = null) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
    ) {
        Text(Frasi.t(chiave), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 420.dp))
        azione?.invoke()
    }
}

/** Dove tenere il QR: un quadrato chiaro in mezzo, il resto più scuro. */
@Composable
private fun Mirino() {
    Canvas(Modifier.fillMaxSize()) {
        val lato = minOf(size.minDimension * 0.7f, 320.dp.toPx())
        val angolo = CornerRadius(28.dp.toPx())
        val dove = Rect(center, lato / 2)
        val foro = Path().apply { addRoundRect(RoundRect(dove, angolo)) }
        clipPath(foro, ClipOp.Difference) { drawRect(Color.Black.copy(alpha = 0.45f)) }
        drawPath(foro, Color.White, style = Stroke(3.dp.toPx()))
    }
}

@Composable
private fun Fotocamera(onGuasta: () -> Unit, onTrovato: (String) -> Unit) {
    val contesto = LocalContext.current
    val vita = LocalLifecycleOwner.current
    val vista = LocalView.current
    val trovato by rememberUpdatedState(onTrovato)
    val guasta by rememberUpdatedState(onGuasta)
    val anteprima = remember {
        PreviewView(contesto).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            // Sta dentro le animazioni della pagina, e si chiude con lei.
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    DisposableEffect(vita) {
        val filo = Executors.newSingleThreadExecutor()
        val principale = ContextCompat.getMainExecutor(contesto)
        var fotocamera: ProcessCameraProvider? = null
        var chiusa = false
        val futura = ProcessCameraProvider.getInstance(contesto)
        futura.addListener({
            if (chiusa) return@addListener
            try {
                val pronta = futura.get().also { fotocamera = it }
                val vede = Preview.Builder().build().also { it.surfaceProvider = anteprima.surfaceProvider }
                val legge = ImageAnalysis.Builder()
                    .setResolutionSelector(
                        ResolutionSelector.Builder().setResolutionStrategy(
                            ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER),
                        ).build(),
                    )
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                legge.setAnalyzer(
                    filo,
                    LettoreQr { testo ->
                        principale.execute {
                            if (chiusa) return@execute
                            chiusa = true
                            vista.tocco(acceso = true)
                            trovato(testo)
                        }
                    },
                )
                val quale = if (pronta.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                    CameraSelector.DEFAULT_BACK_CAMERA
                } else {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                }
                pronta.unbindAll()
                pronta.bindToLifecycle(vita, quale, vede, legge)
            } catch (e: Exception) {
                guasta()
            }
        }, principale)
        onDispose {
            chiusa = true
            fotocamera?.unbindAll()
            filo.shutdown()
        }
    }
    AndroidView({ anteprima }, Modifier.fillMaxSize().clearAndSetSemantics {})
}

/** Cerca in ogni fotogramma il primo QR di ESTIA. Di suo non salva niente. */
private class LettoreQr(private val trovato: (String) -> Unit) : ImageAnalysis.Analyzer {
    private var fatto = false
    private var byte = ByteArray(0)

    override fun analyze(immagine: ImageProxy) {
        immagine.use {
            if (fatto) return
            // Il primo piano è la luminosità: per un QR basta quella.
            val piano = it.planes[0]
            val memoria = piano.buffer
            memoria.rewind()
            // L'ultima riga può essere più corta del passo.
            val serve = piano.rowStride * it.height
            if (byte.size != serve) byte = ByteArray(serve)
            memoria.get(byte, 0, minOf(memoria.remaining(), serve))
            val testo = leggiQr(byte, piano.rowStride, it.width, it.height) ?: return
            if (!testo.startsWith("estia://")) return
            fatto = true
            trovato(testo)
        }
    }
}

/** Il testo del QR in un'immagine di sola luminosità, anche chiaro su scuro. */
internal fun leggiQr(luce: ByteArray, passo: Int, larghezza: Int, altezza: Int): String? {
    val fonte = PlanarYUVLuminanceSource(luce, passo, altezza, 0, 0, larghezza, altezza, false)
    for (f in listOf(fonte, fonte.invert())) {
        try {
            return QRCodeReader().decode(BinaryBitmap(HybridBinarizer(f)), mapOf(DecodeHintType.TRY_HARDER to true)).text
        } catch (e: ReaderException) {
            // In questo fotogramma non c'è, o non si legge ancora.
        }
    }
    return null
}
