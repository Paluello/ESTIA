package org.estia.app.schermate

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import org.estia.app.StatoPassword

/** Lo stesso minimo della Casa (`PASSWORD_MIN_LENGTH`). */
private const val MINIMO = 12

/**
 * Cambiare la propria password (ADR 0058). Da un dispositivo approvato di un
 * membro quella attuale non si chiede: è il caso di chi l'ha dimenticata ma ha
 * ancora il telefono dentro.
 */
@Composable
fun CambiaPassword(casa: Casa, onChiudi: () -> Unit) {
    var stato by remember { mutableStateOf<StatoPassword?>(null) }
    var attuale by remember { mutableStateOf("") }
    var nuova by remember { mutableStateOf("") }
    var ripeti by remember { mutableStateOf("") }
    var lavoro by remember { mutableStateOf(false) }
    var fatto by remember { mutableStateOf(false) }
    var errore by remember { mutableStateOf<String?>(null) }
    val ambito = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        stato = runCatching {
            casa.chiedi(StatoPassword.serializer(), "GET", "/api/v1/account/password")
        }.getOrNull()
    }
    // Se lo stato non si legge si chiede quella attuale: vale sempre.
    val serve = stato?.serveAttuale ?: true

    if (fatto) {
        AlertDialog(
            onDismissRequest = onChiudi,
            title = { Text(Frasi.t("account.password.fatto")) },
            confirmButton = { TextButton(onClick = onChiudi) { Text(Frasi.t("app_ui.ho_capito")) } },
        )
        return
    }

    AlertDialog(
        onDismissRequest = { if (!lavoro) onChiudi() },
        title = {
            Text(
                Frasi.t(
                    if (stato?.provvisoria == true) "account.password.provvisoria.titolo" else "account.password.titolo",
                ),
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                if (stato?.provvisoria == true) Text(Frasi.t("account.password.provvisoria.testo"))
                Text(Frasi.t(if (serve) "account.password.testo" else "account.password.senza_attuale"))
                if (serve) Campo("account.password.attuale", attuale, !lavoro) { attuale = it }
                Campo("account.password.nuova", nuova, !lavoro) { nuova = it }
                Campo("account.password.ripeti", ripeti, !lavoro) { ripeti = it }
                if (ripeti.isNotEmpty() && ripeti != nuova) {
                    Text(Frasi.t("account.password.diverse"), color = MaterialTheme.colorScheme.error)
                } else {
                    Text(
                        Frasi.t("comune.password_minimo", mapOf("n" to "$MINIMO")),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                errore?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !lavoro && nuova.length >= MINIMO && ripeti == nuova && !(serve && attuale.isEmpty()),
                onClick = {
                    lavoro = true
                    errore = null
                    ambito.launch {
                        try {
                            casa.fai(
                                "POST",
                                "/api/v1/account/password",
                                buildJsonObject {
                                    put("nuova", nuova)
                                    if (serve) put("attuale", attuale)
                                },
                            )
                            fatto = true
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            // Il codice della Casa si dice con la sua frase, se la tabella la ha.
                            val chiave = (e as? ErroreCasa)?.codice?.let { "errori.$it" }
                            val frase = chiave?.let { Frasi.t(it) }
                            errore = if (frase != null && frase != chiave) frase else Frasi.t("account.password.errore")
                        } finally {
                            lavoro = false
                        }
                    }
                },
            ) { Text(Frasi.t("account.password.titolo")) }
        },
        dismissButton = {
            TextButton(enabled = !lavoro, onClick = onChiudi) { Text(Frasi.t("comune.annulla")) }
        },
    )
}

@Composable
private fun Campo(etichetta: String, valore: String, attivo: Boolean, cambia: (String) -> Unit) {
    OutlinedTextField(
        value = valore,
        onValueChange = cambia,
        label = { Text(Frasi.t(etichetta)) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        enabled = attivo,
    )
}
