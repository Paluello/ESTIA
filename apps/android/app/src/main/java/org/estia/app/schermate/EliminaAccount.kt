package org.estia.app.schermate

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.estia.app.Casa
import org.estia.app.ErroreCasa
import org.estia.app.Frasi

/**
 * Eliminare il proprio account (ADR 0056). Un passo solo, perché la password
 * è già la conferma: il testo dice che cosa sparisce, e il pulsante rosso è
 * spento finché la password non c'è. Dopo, si esce come da «Esci».
 */
@Composable
fun EliminaAccount(casa: Casa, onChiudi: () -> Unit) {
    var password by remember { mutableStateOf("") }
    var lavoro by remember { mutableStateOf(false) }
    var errore by remember { mutableStateOf<String?>(null) }
    val ambito = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = { if (!lavoro) onChiudi() },
        title = { Text(Frasi.t("account.elimina.conferma.titolo")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(Frasi.t("account.elimina.testo"))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(Frasi.t("account.elimina.password")) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    enabled = !lavoro,
                )
                errore?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = password.isNotEmpty() && !lavoro,
                onClick = {
                    lavoro = true
                    errore = null
                    ambito.launch {
                        try {
                            casa.fai("POST", "/api/v1/account/elimina", buildJsonObject { put("password", password) })
                            onChiudi()
                            casa.esci()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            // Il codice della Casa si dice con la sua frase, se la tabella la ha.
                            val chiave = (e as? ErroreCasa)?.codice?.let { "errori.$it" }
                            val frase = chiave?.let { Frasi.t(it) }
                            errore = if (frase != null && frase != chiave) frase else Frasi.t("account.elimina.errore")
                        } finally {
                            lavoro = false
                        }
                    }
                },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text(Frasi.t(if (lavoro) "account.elimina.in_corso" else "account.elimina.conferma.si")) }
        },
        dismissButton = {
            TextButton(enabled = !lavoro, onClick = onChiudi) { Text(Frasi.t("comune.annulla")) }
        },
    )
}
