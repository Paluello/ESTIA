// «Sblocca le chat» (ADR 0054): per chi è già dentro la Casa ma non legge
// ancora i messaggi. Un pulsante solo, e poi il numero da toccare su un
// dispositivo che li legge già; sotto, le strade di chi non ne ha più.

package org.estia.app.schermate

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.estia.app.AttesaDelNumero
import org.estia.app.Casa
import org.estia.app.Frasi

/** `onRicontrolla` si chiama finché il numero è in vista: al sì, chi ospita il riquadro lo toglie. */
@Composable
internal fun SbloccaLeChat(casa: Casa, onRicontrolla: (suspend () -> Unit)?) {
    var attesa by remember { mutableStateOf<AttesaDelNumero?>(null) }
    var inCorso by remember { mutableStateOf(false) }
    var errore by remember { mutableStateOf<String?>(null) }
    var codice by remember { mutableStateOf(false) }
    val ricontrolla by rememberUpdatedState(onRicontrolla)
    val ambito = rememberCoroutineScope()

    // La Casa tiene il numero dieci minuti.
    LaunchedEffect(attesa) {
        if (attesa == null) return@LaunchedEffect
        repeat(150) {
            delay(4_000)
            ricontrolla?.invoke()
        }
        attesa = null
        errore = Frasi.t("sblocca_chat.scaduto")
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            Frasi.t("sblocca_chat.testo"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val ora = attesa
        if (ora == null) {
            Button(
                onClick = {
                    inCorso = true
                    errore = null
                    ambito.launch {
                        try {
                            attesa = casa.chiediIlSi()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            errore = Frasi.t("sblocca_chat.errore")
                            // Forse il sì è già arrivato da un'altra parte.
                            ricontrolla?.invoke()
                        } finally {
                            inCorso = false
                        }
                    }
                },
                enabled = !inCorso,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(Frasi.t("sblocca_chat.pulsante")) }
        } else {
            if (ora.dispositivi.isEmpty()) {
                Text(Frasi.t("ingresso_app.conferma.nessun_dispositivo"), style = MaterialTheme.typography.bodyMedium)
            } else {
                Text(
                    Frasi.t("ingresso_app.conferma.testo", mapOf("dispositivi" to ora.dispositivi.joinToString(", "))),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    ora.numero.toString(),
                    style = MaterialTheme.typography.displayLarge,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().semantics {
                        contentDescription = Frasi.t("ingresso_app.conferma.numero", mapOf("numero" to ora.numero.toString()))
                    },
                )
            }
            if (ora.recupero) {
                OutlinedButton(onClick = { codice = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(Frasi.t("ingresso_app.conferma.usa_codice"))
                }
            }
            Text(
                Frasi.t("ingresso_app.conferma.amministratore"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        errore?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
    if (codice) DialogoUsaCodice(casa) { codice = false }
}
