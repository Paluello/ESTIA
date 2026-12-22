// «Ho già un account» (ADR 0054), dalle due parti, come su iPhone.
//
// Sul dispositivo vecchio: «Nuovo accesso al tuo account» con tre numeri, uno
// dei quali è quello che mostra il nuovo. Scegliere il numero, non premere
// «sì»: chi ha rubato la password non strappa una conferma a forza di
// richieste. Sul dispositivo nuovo senza nessun altro: il codice di recupero.
// In Impostazioni → Dispositivi il codice si crea e si ricorda finché manca.

package org.estia.app.schermate

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.launch
import org.estia.app.AccessoInAttesa
import org.estia.app.Casa
import org.estia.app.ErroreCasa
import org.estia.app.Fase
import org.estia.app.Frasi
import org.estia.app.QrDellaCasa
import org.estia.app.RischioDiUscire
import org.estia.app.StatoPassword
import org.estia.app.StatoRecupero
import org.estia.app.aspetto.CodiceQR
import org.estia.nucleo.ErroreNucleo

/** La richiesta «Nuovo accesso» sopra qualunque scheda, finché c'è. */
@Composable
fun RichiesteDiAccesso(casa: Casa) {
    val accessi by casa.accessiInAttesa.collectAsState()
    var chiuse by remember { mutableStateOf(setOf<String>()) }
    LaunchedEffect(Unit) { casa.tieniDOcchioGliAccessi() }
    val aperta = accessi.firstOrNull { it.id !in chiuse } ?: return
    DialogoNuovoAccesso(casa, aperta) { chiuse = chiuse + aperta.id }
}

@Composable
private fun DialogoNuovoAccesso(casa: Casa, accesso: AccessoInAttesa, chiudi: () -> Unit) {
    var inCorso by remember { mutableStateOf(false) }
    var errore by remember { mutableStateOf<String?>(null) }
    val ambito = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = chiudi,
        title = { Text(Frasi.t("accesso_nuovo.titolo")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${Frasi.t("accesso_nuovo.dispositivo")}: ${accesso.etichetta}")
                Text(Frasi.t("accesso_nuovo.scegli"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    accesso.scelte.forEach { numero ->
                        OutlinedButton(
                            onClick = {
                                inCorso = true
                                errore = null
                                ambito.launch {
                                    try {
                                        casa.confermaAccesso(accesso, numero)
                                        chiudi()
                                    } catch (e: ErroreCasa) {
                                        errore = Frasi.t(
                                            if (e.codice == "numero_sbagliato") "errori.numero_sbagliato" else "errori.accesso_non_trovato",
                                        )
                                    } finally {
                                        inCorso = false
                                    }
                                }
                            },
                            enabled = !inCorso,
                            modifier = Modifier.weight(1f).heightIn(min = 64.dp),
                        ) {
                            Text(numero.toString(), style = MaterialTheme.typography.headlineSmall)
                        }
                    }
                }
                errore?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Text(
                    Frasi.t("accesso_nuovo.non_sono_io.nota"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = {
                    ambito.launch {
                        casa.rifiutaAccesso(accesso)
                        chiudi()
                    }
                },
                enabled = !inCorso,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text(Frasi.t("accesso_nuovo.non_sono_io")) }
        },
    )
}

/** Sul dispositivo nuovo: il codice di recupero, e nome e password se l'app li ha dimenticati. */
@Composable
fun DialogoUsaCodice(casa: Casa, chiudi: () -> Unit) {
    var codice by remember { mutableStateOf("") }
    var collegamento by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var inCorso by remember { mutableStateOf(false) }
    var errore by remember { mutableStateOf<String?>(null) }
    val ambito = rememberCoroutineScope()
    val chiede = !casa.haCredenziali

    // Da dentro la Casa e il nome si sanno già: resta la password.
    LaunchedEffect(Unit) {
        if (!chiede || casa.fase.value != Fase.Dentro) return@LaunchedEffect
        username = casa.utente.value?.username.orEmpty()
        collegamento = runCatching {
            casa.chiedi(QrDellaCasa.serializer(), "GET", "/api/v1/dispositivi/casa").qr
        }.getOrDefault("")
    }

    AlertDialog(
        onDismissRequest = chiudi,
        title = { Text(Frasi.t("recupero_chat.titolo")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(Frasi.t("recupero_chat.usa.spiegazione"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = codice,
                    onValueChange = { codice = it },
                    placeholder = { Text("K7QM · 3XRT · W9PA · HC2N · 5LDV · 8YEB") },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (chiede) {
                    OutlinedTextField(
                        value = collegamento,
                        onValueChange = { collegamento = it },
                        placeholder = { Text("estia://casa?…") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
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
                }
                errore?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    inCorso = true
                    errore = null
                    ambito.launch {
                        try {
                            if (chiede) casa.recupera(codice, username, password, collegamento) else casa.recupera(codice)
                            chiudi()
                        } catch (e: ErroreNucleo.Formato) {
                            errore = Frasi.t("recupero_chat.usa.scritto_male")
                        } catch (e: ErroreNucleo.Casa) {
                            errore = when (codiceDellaCasa(e)) {
                                "invalid_credentials" -> Frasi.t("errori.invalid_credentials")
                                else -> Frasi.t("recupero_chat.usa.non_accettato")
                            }
                        } catch (e: Exception) {
                            errore = Frasi.t("ingresso_app.non_raggiungibile")
                        } finally {
                            inCorso = false
                        }
                    }
                },
                enabled = !inCorso && codice.isNotBlank(),
            ) { Text(Frasi.t("recupero_chat.usa.recupera")) }
        },
        dismissButton = { TextButton(onClick = chiudi) { Text(Frasi.t("comune.annulla")) } },
    )
}

/** Il codice appena creato: si mostra una volta sola. */
@Composable
fun DialogoCodiceNuovo(codice: String, chiudi: () -> Unit) {
    val contesto = LocalContext.current
    var copiato by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        title = { Text(Frasi.t("recupero_chat.nuovo.titolo")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(Frasi.t("recupero_chat.nuovo.testo"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        codice.replace(" · ", "  "),
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(16.dp),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = {
                        val appunti = contesto.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        appunti.setPrimaryClip(ClipData.newPlainText("ESTIA", codice))
                        copiato = true
                    }) { Text(Frasi.t(if (copiato) "recupero_chat.nuovo.copiato" else "recupero_chat.nuovo.copia")) }
                    OutlinedButton(onClick = {
                        val invio = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, codice)
                        contesto.startActivity(Intent.createChooser(invio, null))
                    }) { Text(Frasi.t("recupero_chat.nuovo.condividi")) }
                }
            }
        },
        confirmButton = { Button(onClick = chiudi) { Text(Frasi.t("recupero_chat.nuovo.salvato")) } },
    )
}

/** Il codice di recupero in Impostazioni → Dispositivi: c'è, manca, rifallo. */
@Composable
fun SezioneRecupero(casa: Casa) {
    var stato by remember { mutableStateOf<StatoRecupero?>(null) }
    var nuovo by remember { mutableStateOf<String?>(null) }
    var errore by remember { mutableStateOf(false) }
    val ambito = rememberCoroutineScope()
    LaunchedEffect(Unit) { stato = casa.statoRecupero() }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Text(Frasi.t("recupero_chat.titolo"), style = MaterialTheme.typography.titleMedium)
        stato?.let {
            Text(
                Frasi.t(if (it.impostata) "recupero_chat.impostato" else "recupero_chat.mancante"),
                color = if (it.impostata) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
            )
        }
        stato?.creataIl?.let {
            Text(
                Frasi.t("recupero_chat.creato_il", mapOf("quando" to dataMedia(it))),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            Frasi.t("recupero_chat.spiegazione"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (stato?.impostata == true) {
            Text(
                Frasi.t("recupero_chat.non_si_rivede"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedButton(onClick = {
            errore = false
            ambito.launch {
                runCatching { casa.creaCodiceDiRecupero() }
                    .onSuccess {
                        nuovo = it
                        stato = casa.statoRecupero()
                    }
                    .onFailure { errore = true }
            }
        }) { Text(Frasi.t(if (stato?.impostata == true) "recupero_chat.rifai" else "recupero_chat.crea")) }
        if (errore) Text(Frasi.t("recupero_chat.errore"), color = MaterialTheme.colorScheme.error)
    }
    nuovo?.let { DialogoCodiceNuovo(it) { nuovo = null } }
}

/** Il QR della Casa senza codice, per chi ha già un account e un telefono nuovo. */
@Composable
fun SezioneQrDellaCasa(casa: Casa) {
    var qr by remember { mutableStateOf<String?>(null) }
    val ambito = rememberCoroutineScope()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = {
            ambito.launch { qr = runCatching { casa.chiedi(QrDellaCasa.serializer(), "GET", "/api/v1/dispositivi/casa").qr }.getOrNull() }
        }) { Text(Frasi.t("dispositivi_app.qr_casa")) }
        Text(
            Frasi.t("dispositivi_app.qr_casa.testo"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    qr?.let { testo ->
        AlertDialog(
            onDismissRequest = { qr = null },
            title = { Text(Frasi.t("dispositivi_app.qr_casa")) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    CodiceQR(testo, Frasi.t("dispositivi_app.qr_casa"), Modifier.size(240.dp))
                }
            },
            confirmButton = { TextButton(onClick = { qr = null }) { Text(Frasi.t("app_ui.ho_capito")) } },
        )
    }
}

/**
 * Quando richiedere del codice di recupero, come su iPhone. Senza codice: al
 * primo ingresso, e di nuovo due settimane dopo un «Più tardi». Con il codice:
 * «ce l'hai ancora?» quattro settimane dopo averlo creato, poi ogni sei mesi.
 */
internal object PromemoriaCodice {
    val RIMANDA: Duration = Duration.ofDays(14)
    val CONFERMATO: Duration = Duration.ofDays(180)
    private val PRIMA_VOLTA: Duration = Duration.ofDays(28)

    fun daChiedere(creatoIl: Instant?, nonPrimaDi: Instant, adesso: Instant = Instant.now()): Boolean =
        !adesso.isBefore(nonPrimaDi) && (creatoIl == null || !adesso.isBefore(creatoIl.plus(PRIMA_VOLTA)))
}

/**
 * Le due cose da ricordare a chi entra: la password provvisoria da cambiare
 * (ADR 0058), e il codice di recupero da salvare o da ritrovare. Una alla
 * volta, e la password per prima.
 */
@Composable
fun InvitoAlCodice(casa: Casa) {
    val contesto = LocalContext.current
    val preferenze = remember { contesto.getSharedPreferences("estia", Context.MODE_PRIVATE) }
    val utente by casa.utente.collectAsState()
    // Per account: su questo telefono ne può entrare un altro.
    val chiave = "recupero_non_prima_di.${utente?.id}"
    var mostra by remember { mutableStateOf(false) }
    var esiste by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf(false) }
    var nuovo by remember { mutableStateOf<String?>(null) }
    val ambito = rememberCoroutineScope()

    LaunchedEffect(utente?.id) {
        if (utente == null) return@LaunchedEffect
        val sua = runCatching {
            casa.chiedi(StatoPassword.serializer(), "GET", "/api/v1/account/password")
        }.getOrNull()
        if (sua?.provvisoria == true) {
            password = true
            return@LaunchedEffect
        }
        val stato = casa.statoRecupero() ?: return@LaunchedEffect
        val creato = stato.creataIl?.let { runCatching { Instant.parse(it) }.getOrNull() }
        // Un codice senza data non si sa quanto è vecchio: non si chiede.
        if (stato.impostata && creato == null) return@LaunchedEffect
        esiste = stato.impostata
        mostra = PromemoriaCodice.daChiedere(creato, Instant.ofEpochMilli(preferenze.getLong(chiave, 0)))
    }

    fun aspetta(quanto: Duration) {
        mostra = false
        preferenze.edit().putLong(chiave, Instant.now().plus(quanto).toEpochMilli()).apply()
    }
    fun crea() {
        mostra = false
        ambito.launch { nuovo = runCatching { casa.creaCodiceDiRecupero() }.getOrNull() }
    }

    if (password) CambiaPassword(casa) { password = false }
    if (mostra) {
        AlertDialog(
            onDismissRequest = { mostra = false },
            title = { Text(Frasi.t(if (esiste) "recupero_chat.ancora.titolo" else "recupero_chat.invito.titolo")) },
            text = { Text(Frasi.t(if (esiste) "recupero_chat.ancora.testo" else "recupero_chat.invito.testo")) },
            confirmButton = {
                if (esiste) {
                    Button(onClick = { aspetta(PromemoriaCodice.CONFERMATO) }) {
                        Text(Frasi.t("recupero_chat.ancora.si"))
                    }
                } else {
                    Button(onClick = { crea() }) { Text(Frasi.t("recupero_chat.crea")) }
                }
            },
            dismissButton = {
                if (esiste) {
                    TextButton(onClick = { crea() }) { Text(Frasi.t("recupero_chat.ancora.no")) }
                }
                TextButton(onClick = { aspetta(PromemoriaCodice.RIMANDA) }) {
                    Text(Frasi.t("recupero_chat.invito.dopo"))
                }
            },
        )
    }
    nuovo?.let { DialogoCodiceNuovo(it) { nuovo = null } }
}

/** «Esci» dall'unico dispositivo: l'avviso, e il codice prima di uscire se manca. */
@Composable
fun ConfermaUscita(casa: Casa, rischio: RischioDiUscire, chiudi: () -> Unit) {
    var nuovo by remember { mutableStateOf<String?>(null) }
    val ambito = rememberCoroutineScope()
    nuovo?.let {
        DialogoCodiceNuovo(it) {
            nuovo = null
            chiudi()
        }
        return
    }
    AlertDialog(
        onDismissRequest = chiudi,
        title = {
            Text(Frasi.t(if (rischio == RischioDiUscire.Nessuno) "dispositivi.esci_da_questo" else "uscita.unico.titolo"))
        },
        text = when (rischio) {
            RischioDiUscire.Nessuno -> null
            RischioDiUscire.UnicoConCodice -> ({ Text(Frasi.t("uscita.unico.con_codice")) })
            RischioDiUscire.UnicoSenzaCodice -> ({ Text(Frasi.t("uscita.unico.senza_codice")) })
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                if (rischio == RischioDiUscire.UnicoSenzaCodice) {
                    TextButton(onClick = {
                        ambito.launch { nuovo = runCatching { casa.creaCodiceDiRecupero() }.getOrNull() }
                    }) { Text(Frasi.t("uscita.prima_il_codice")) }
                }
                TextButton(
                    onClick = {
                        chiudi()
                        casa.esci()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(Frasi.t(if (rischio == RischioDiUscire.UnicoSenzaCodice) "uscita.esci_lo_stesso" else "menu.esci"))
                }
            }
        },
        dismissButton = { TextButton(onClick = chiudi) { Text(Frasi.t("comune.annulla")) } },
    )
}
