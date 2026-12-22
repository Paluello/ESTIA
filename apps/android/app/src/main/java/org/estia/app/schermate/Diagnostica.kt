// Diagnostica: che cosa sa questo telefono della sua Casa e che cosa è
// andato storto ultimamente. Si copia e si manda a chi aiuta: da lontano è
// l'unico modo di sapere perché qualcosa resta a caricare.

package org.estia.app.schermate

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.estia.app.BuildConfig
import org.estia.app.Casa
import org.estia.app.Frasi
import org.estia.nucleo.StatoCollegamento

/** Per che strada si arriva alla Casa, e quanto ci si mette. */
private fun descrivi(s: StatoCollegamento): String {
    val strada = if (s.diretto) "diretto" else "relay ${s.relay ?: "-"}"
    return "$strada, ritardo ${s.ritardoMs} ms, ultima risposta ${s.rispostaMs} ms, apertura ${s.collegamentoMs} ms"
}

/** Il testo della Diagnostica, lo stesso che si vede e che si copia. */
fun testoDiagnostica(casa: Casa): String {
    val (io, laCasa) = casa.chiavi()
    val ora = SimpleDateFormat("dd/MM HH:mm:ss", Locale.ROOT)
    return buildString {
        appendLine("ESTIA Android ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("Fase: ${casa.fase.value}")
        appendLine("Utente: ${casa.utente.value?.username ?: "-"}")
        appendLine("Questo telefono: ${io ?: "-"}")
        appendLine("Casa: ${laCasa ?: "-"}")
        appendLine("Collegamento: ${casa.statoCollegamento()?.let(::descrivi) ?: "nessuno aperto"}")
        appendLine("Adesso: ${ora.format(Date())}")
        appendLine()
        val inciampi = casa.inciampi.value
        if (inciampi.isEmpty()) appendLine("Nessun errore.")
        for (i in inciampi) appendLine("${ora.format(Date(i.quando))}  ${i.dove}: ${i.motivo}")
    }.trimEnd()
}

@Composable
fun ContenutoDiagnostica(casa: Casa, modifier: Modifier = Modifier) {
    // Si rilegge a ogni errore nuovo.
    val inciampi by casa.inciampi.collectAsState()
    val testo = remember(inciampi) { testoDiagnostica(casa) }
    val appunti = LocalClipboardManager.current
    var copiato by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(Frasi.t("app_ui.diagnostica.spiega"), style = MaterialTheme.typography.bodyMedium)
        Button(
            onClick = {
                appunti.setText(AnnotatedString(testo))
                copiato = true
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(Frasi.t(if (copiato) "comune.copiato_breve" else "comune.copia")) }
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            SelectionContainer {
                Text(
                    testo,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.padding(12.dp),
                )
            }
        }
    }
}

@Composable
fun SchermataDiagnostica(casa: Casa, onIndietro: () -> Unit, modifier: Modifier = Modifier) {
    PaginaSemplice(Frasi.t("app_ui.diagnostica"), onIndietro, modifier) {
        ContenutoDiagnostica(casa)
    }
}
