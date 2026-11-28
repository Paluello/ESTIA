// Il QR d'invito, disegnato in Compose con i moduli di ZXing: è il testo
// `estia://invito?...` che l'app di chi lo riceve inquadra o incolla.

package org.estia.app.aspetto

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

@Composable
fun CodiceQR(testo: String, descrizione: String, modifier: Modifier = Modifier) {
    val matrice = remember(testo) {
        runCatching {
            QRCodeWriter().encode(
                testo,
                BarcodeFormat.QR_CODE,
                0,
                0,
                mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 2),
            )
        }.getOrNull()
    } ?: return
    Canvas(modifier.aspectRatio(1f).semantics { contentDescription = descrizione }) {
        drawRect(Color.White)
        val lato = size.width / matrice.width
        for (y in 0 until matrice.height) {
            for (x in 0 until matrice.width) {
                if (matrice.get(x, y)) {
                    // Un filo più grande, perché fra due moduli non resti una riga chiara.
                    drawRect(Color.Black, Offset(x * lato, y * lato), Size(lato + 0.5f, lato + 0.5f))
                }
            }
        }
    }
}
