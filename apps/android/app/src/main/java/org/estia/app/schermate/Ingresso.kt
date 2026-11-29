// La prima schermata: collegare il telefono alla propria Casa con il codice
// monouso del QR (ADR 0044, docs/ACCESSO_DEL_DISPOSITIVO.md). Il QR si
// inquadra con la fotocamera di sistema, che apre `estia://ingresso`; in
// alternativa il collegamento si incolla qui.
//
// Prima di tutto, due porte (ADR 0054): «Ho già un account», con la Casa, nome
// e password, e «Entro per la prima volta», con un invito o un QR d'ingresso.

package org.estia.app.schermate

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.TextButton
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.estia.app.Casa
import org.estia.app.Frasi
import org.estia.nucleo.ErroreNucleo
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import org.estia.nucleo.EsitoAccesso

@Composable
fun SchermataIngresso(casa: Casa) {
    var modo by rememberSaveable { mutableStateOf("scelta") }
    var casaDellAccount by rememberSaveable { mutableStateOf("") }
    val arrivato by casa.collegamentoArrivato.collectAsState()

    // Il QR della Casa è per chi ha già un account; il resto va alla porta di
    // chi entra la prima volta, che lo legge da sé.
    LaunchedEffect(arrivato) {
        val testo = arrivato?.trim() ?: return@LaunchedEffect
        if (testo.startsWith("estia://casa?") || (modo == "account" && testo.startsWith("estia://invito?"))) {
            casaDellAccount = testo
            casa.collegamentoArrivato.value = null
            modo = "account"
        } else {
            modo = "prima"
        }
    }

    when (modo) {
        "account" -> SchermataAccount(casa, casaDellAccount, { casaDellAccount = it }) { modo = "scelta" }
        "prima" -> SchermataPrimaVolta(casa) { modo = "scelta" }
        else -> Benvenuto(account = { modo = "account" }, primaVolta = { modo = "prima" })
    }
}

/** Le due porte. */
@Composable
private fun Benvenuto(account: () -> Unit, primaVolta: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.size(64.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Home, contentDescription = null, modifier = Modifier.size(34.dp))
                }
            }
            Text(
                Frasi.t("ingresso_app.benvenuto.titolo"),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                Frasi.t("ingresso_app.benvenuto.testo"),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Button(onClick = account, modifier = Modifier.fillMaxWidth()) {
                Text(Frasi.t("ingresso_app.benvenuto.ho_un_account"), modifier = Modifier.padding(vertical = 6.dp))
            }
            OutlinedButton(onClick = primaVolta, modifier = Modifier.fillMaxWidth()) {
                Text(Frasi.t("ingresso_app.benvenuto.prima_volta"), modifier = Modifier.padding(vertical = 6.dp))
            }
            Text(
                Frasi.t("ingresso_app.benvenuto.prima_volta_nota"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** «Ho già un account»: la Casa, poi nome e password. */
@Composable
private fun SchermataAccount(casa: Casa, collegamento: String, cambia: (String) -> Unit, indietro: () -> Unit) {
    var username by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var inCorso by remember { mutableStateOf(false) }
    var errore by remember { mutableStateOf<String?>(null) }
    val ambito = rememberCoroutineScope()

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            TextButton(onClick = indietro) { Text(Frasi.t("comune.indietro")) }
            Text(
                Frasi.t("ingresso_app.account.titolo"),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                Frasi.t("ingresso_app.account.spiegazione"),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = collegamento,
                onValueChange = cambia,
                label = { Text(Frasi.t("ingresso_app.collegamento_incolla")) },
                placeholder = { Text("estia://casa?…") },
                maxLines = 4,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Uri,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text(Frasi.t("ingresso_app.invito.username")) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text(Frasi.t("ingresso_app.account.password")) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            errore?.let { RiquadroErrore(it) }
            Button(
                onClick = {
                    if (inCorso) return@Button
                    inCorso = true
                    errore = null
                    ambito.launch {
                        try {
                            casa.accedi(collegamento, username, password)
                        } catch (e: ErroreNucleo.Formato) {
                            errore = Frasi.t("ingresso_app.account.casa_non_valida")
                        } catch (e: ErroreNucleo.Casa) {
                            errore = when (codiceDellaCasa(e)) {
                                "invalid_credentials" -> Frasi.t("errori.invalid_credentials")
                                else -> Frasi.t("ingresso_app.non_raggiungibile")
                            }
                        } catch (e: Exception) {
                            errore = Frasi.t("ingresso_app.non_raggiungibile")
                        } finally {
                            inCorso = false
                        }
                    }
                },
                enabled = !inCorso && collegamento.isNotBlank() && username.isNotBlank() && password.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    Frasi.t(if (inCorso) "ingresso_app.collego" else "ingresso_app.account.continua"),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun RiquadroErrore(testo: String) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(testo, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(12.dp))
    }
}

/** «Entro per la prima volta»: un invito, o il QR di un dispositivo già dentro. */
@Composable
private fun SchermataPrimaVolta(casa: Casa, indietro: () -> Unit) {
    var collegamento by rememberSaveable { mutableStateOf("") }
    var inCorso by remember { mutableStateOf(false) }
    var errore by remember { mutableStateOf<String?>(null) }
    var username by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var nome by rememberSaveable { mutableStateOf("") }
    var messaggio by rememberSaveable { mutableStateOf("") }
    // Un QR d'invito: chi non è ancora membro chiede di entrare.
    val conInvito = collegamento.trim().startsWith("estia://invito?")
    val ambito = rememberCoroutineScope()
    val arrivato by casa.collegamentoArrivato.collectAsState()

    fun collega() {
        if (inCorso) return
        inCorso = true
        errore = null
        ambito.launch {
            if (conInvito) {
                try {
                    casa.chiediDiEntrare(collegamento, username, password, nome, messaggio)
                } catch (e: ErroreNucleo.InvitoNonAccettato) {
                    errore = Frasi.t("ingresso_app.invito.non_accettato")
                } catch (e: ErroreNucleo.Formato) {
                    errore = Frasi.t("ingresso_app.invito.non_accettato")
                } catch (e: ErroreNucleo.Casa) {
                    errore = when (codiceDellaCasa(e)) {
                        "username_taken" -> Frasi.t("errori.username_taken")
                        "invite_requests_full" -> Frasi.t("errori.invite_requests_full")
                        else -> Frasi.t("ingresso_app.invito.non_accettato")
                    }
                } catch (e: Exception) {
                    errore = Frasi.t("ingresso_app.non_raggiungibile")
                } finally {
                    inCorso = false
                }
                return@launch
            }
            try {
                casa.entra(collegamento)
            } catch (e: ErroreNucleo.CodiceNonAccettato) {
                // La Casa non dice perché ha rifiutato, e nemmeno l'app lo inventa.
                errore = Frasi.t("ingresso_app.non_accettato")
            } catch (e: ErroreNucleo.Formato) {
                errore = Frasi.t("ingresso_app.non_accettato")
            } catch (e: Exception) {
                errore = Frasi.t("ingresso_app.non_raggiungibile")
            } finally {
                inCorso = false
            }
        }
    }

    LaunchedEffect(arrivato) {
        val testo = arrivato ?: return@LaunchedEffect
        collegamento = testo
        casa.collegamentoArrivato.value = null
        // Un QR d'invito aspetta il modulo; quello d'ingresso entra subito.
        if (!testo.trim().startsWith("estia://invito?")) collega()
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            TextButton(onClick = indietro) { Text(Frasi.t("comune.indietro")) }
            Surface(
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.size(64.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Home, contentDescription = null, modifier = Modifier.size(34.dp))
                }
            }

            Text(
                Frasi.t(if (conInvito) "ingresso_app.invito.titolo" else "ingresso_app.titolo"),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                Frasi.t(if (conInvito) "ingresso_app.invito.spiegazione" else "ingresso_app.spiegazione"),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            OutlinedTextField(
                value = collegamento,
                onValueChange = { collegamento = it },
                label = { Text(Frasi.t("ingresso_app.collegamento")) },
                placeholder = { Text("estia://ingresso?…") },
                maxLines = 4,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Go,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            if (conInvito) {
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(Frasi.t("ingresso_app.invito.username")) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(Frasi.t("ingresso_app.invito.password")) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = nome,
                    onValueChange = { nome = it },
                    label = { Text(Frasi.t("ingresso_app.invito.nome")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = messaggio,
                    onValueChange = { messaggio = it },
                    label = { Text(Frasi.t("ingresso_app.invito.messaggio")) },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            errore?.let {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(12.dp))
                }
            }

            Button(
                onClick = { collega() },
                enabled = !inCorso && collegamento.isNotBlank() &&
                    (!conInvito || (username.isNotBlank() && password.length >= 12)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    when {
                        conInvito && inCorso -> Frasi.t("ingresso_app.invito.invio")
                        conInvito -> Frasi.t("ingresso_app.invito.chiedi")
                        inCorso -> Frasi.t("ingresso_app.collego")
                        else -> Frasi.t("ingresso_app.collega")
                    },
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(vertical = 6.dp),
                )
            }
        }
    }
}

/**
 * Dopo la domanda con invito: l'amministratore deve ancora decidere. L'app
 * riprova da sola; da qui si può controllare subito o smettere di aspettare.
 */
@Composable
fun SchermataInAttesa(casa: Casa) {
    val accesso by casa.accesso.collectAsState()
    accesso?.let {
        SchermataConferma(casa, it)
        return
    }
    SchermataAttesaInvito(casa)
}

/**
 * «Ho già un account»: il numero da toccare sul dispositivo vecchio
 * (ADR 0054), o le altre due strade quando non ce n'è nessuno.
 */
@Composable
private fun SchermataConferma(casa: Casa, accesso: EsitoAccesso) {
    var codice by remember { mutableStateOf(false) }
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                Frasi.t("ingresso_app.conferma.titolo"),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            val numero = accesso.numero
            if (numero != null && accesso.dispositivi.isNotEmpty()) {
                Text(
                    Frasi.t("ingresso_app.conferma.testo", mapOf("dispositivi" to accesso.dispositivi.joinToString(", "))),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Text(
                    numero.toString(),
                    style = MaterialTheme.typography.displayLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.semantics {
                        contentDescription = Frasi.t("ingresso_app.conferma.numero", mapOf("numero" to numero.toString()))
                    },
                )
                CircularProgressIndicator()
            } else {
                Text(
                    Frasi.t("ingresso_app.conferma.nessun_dispositivo"),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            if (accesso.recupero) {
                OutlinedButton(onClick = { codice = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(Frasi.t("ingresso_app.conferma.usa_codice"), modifier = Modifier.padding(vertical = 6.dp))
                }
            }
            Text(
                Frasi.t("ingresso_app.conferma.amministratore"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            TextButton(onClick = { casa.smettiDiAspettare() }) {
                Text(Frasi.t("ingresso_app.attesa.annulla"))
            }
        }
    }
    if (codice) DialogoUsaCodice(casa) { codice = false }
}

@Composable
private fun SchermataAttesaInvito(casa: Casa) {
    var controllo by remember { mutableStateOf(false) }
    var dettagli by remember { mutableStateOf(false) }
    val ambito = rememberCoroutineScope()

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(
                Frasi.t("ingresso_app.attesa.titolo"),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                Frasi.t("ingresso_app.attesa.testo"),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = {
                    controllo = true
                    ambito.launch {
                        casa.controllaRichiesta()
                        controllo = false
                    }
                },
                enabled = !controllo,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    Frasi.t("ingresso_app.attesa.controlla"),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(vertical = 6.dp),
                )
            }
            TextButton(onClick = { casa.smettiDiAspettare() }, modifier = Modifier.fillMaxWidth()) {
                Text(Frasi.t("ingresso_app.attesa.annulla"))
            }
            TextButton(onClick = { dettagli = !dettagli }, modifier = Modifier.fillMaxWidth()) {
                Text(Frasi.t("app_ui.diagnostica"))
            }
            if (dettagli) ContenutoDiagnostica(casa)
        }
    }
}
