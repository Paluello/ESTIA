// Scrivere a qualcuno di nuovo: si sceglie da un elenco (chi abita la tua
// Casa, chi segui altrove, le persone delle conversazioni recenti, chi la
// ricerca trova nella rete) invece di ricordarne il nome utente. Il nome
// scritto a mano, con `nome@chiave` per un'altra Casa, resta come ultima riga.
//
// Scegliere non crea niente: se con quella persona c'è già una conversazione
// si apre quella, altrimenti si apre una bozza, e la conversazione nasce sulla
// Casa solo quando parte il primo messaggio. Niente righe «Nessun messaggio».

package org.estia.app.schermate.chat

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.estia.app.Casa
import org.estia.app.Frasi
import org.estia.app.PersonaDiCasa
import org.estia.app.Relazioni
import org.estia.app.aspetto.Segni
import org.estia.app.cercaPersone
import org.estia.app.personeDiCasa
import org.estia.app.relazioni
import org.estia.app.schermate.codiceDellaCasa
import org.estia.app.schermate.personaDaInvitare
import org.estia.app.schermate.sociale.Volto
import org.estia.app.schermate.struttura.TastoIndietro
import org.estia.nucleo.Conversazione
import org.estia.nucleo.Io
import org.estia.nucleo.PersonaDaInvitare

/**
 * A chi si scrive: un vicino di casa (`casa` null) o una persona di
 * un'altra Casa, con il nome da mostrare mentre la conversazione non c'è.
 */
internal data class Destinatario(
    val username: String,
    val casa: String?,
    val nome: String,
    /** La foto del profilo, per chi abita la tua Casa. */
    val foto: String? = null,
) {
    val chiave: String get() = "${casa ?: ""}/$username"
    val persona: PersonaDaInvitare get() = PersonaDaInvitare(username, casa)

    /** La conversazione a due già aperta con questa persona, se c'è. */
    fun conversazione(fra: List<Conversazione>, io: Io?): Conversazione? {
        val suaCasa = casa ?: io?.casa
        return fra.firstOrNull { c ->
            !c.gruppo && c.membri.any { it.id != io?.id && it.username == username && (suaCasa == null || it.casa == suaCasa) }
        }
    }
}

private class Sezione(val titolo: String, val persone: List<Destinatario>)

/** La finestra «Nuovo messaggio», a tutto schermo. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NuovoMessaggio(
    casa: Casa,
    io: Io?,
    conversazioni: List<Conversazione>,
    nomiCase: Map<String, String>,
    onChiudi: () -> Unit,
    onScegli: (Destinatario) -> Unit,
    onNuovoGruppo: () -> Unit,
) {
    var cerca by rememberSaveable { mutableStateOf("") }
    var diCasa by remember { mutableStateOf<List<PersonaDiCasa>?>(null) }
    var relazioni by remember { mutableStateOf<Relazioni?>(null) }
    var trovati by remember { mutableStateOf<List<Destinatario>>(emptyList()) }
    var cercando by remember { mutableStateOf(false) }
    val cercato = cerca.trim()

    LaunchedEffect(Unit) {
        diCasa = runCatching { casa.personeDiCasa() }.getOrDefault(emptyList())
        relazioni = runCatching { casa.relazioni() }.getOrNull()
    }

    // La ricerca della Casa, nella rete: aspetta che si smetta di scrivere.
    LaunchedEffect(cercato) {
        if (cercato.length < 2 || cercato.contains("@")) {
            trovati = emptyList()
            cercando = false
            return@LaunchedEffect
        }
        delay(350)
        cercando = true
        try {
            val r = casa.cercaPersone(cercato, "rete")
            trovati = r.locali.filter { it.username != io?.username }.map { Destinatario(it.username, null, it.displayName, it.avatarId) } +
                r.remoti.map { Destinatario(it.username, it.instanceKey, it.displayName) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            trovati = emptyList()
        } finally {
            cercando = false
        }
    }

    val recenti = conversazioni
        .filter { !it.gruppo && it.ultimoMessaggioIl != null }
        .mapNotNull { c ->
            val altro = c.membri.firstOrNull { it.id != io?.id } ?: return@mapNotNull null
            Destinatario(altro.username, altro.casa.takeIf { it != io?.casa }, altro.nome.ifEmpty { altro.username })
        }
        .distinctBy { it.chiave }
        .take(5)
    val vicini = (diCasa ?: emptyList())
        .filter { it.username != io?.username }
        .map { Destinatario(it.username, null, it.displayName.ifEmpty { it.username }, it.avatarId) }
        .sortedBy { it.nome.lowercase() }
    val seguiti = (relazioni?.following ?: emptyList())
        .filter { it.state == "accettato" && it.instanceKey != "locale" }
        .map { Destinatario(it.username, it.instanceKey, it.username) }

    fun filtra(elenco: List<Destinatario>): List<Destinatario> =
        if (cercato.isEmpty()) {
            elenco
        } else {
            elenco.filter { it.nome.contains(cercato, ignoreCase = true) || it.username.contains(cercato, ignoreCase = true) }
        }

    // Le sezioni, senza ripetere chi è già comparso più su.
    val visti = HashSet<String>()
    fun nuovi(elenco: List<Destinatario>) = elenco.filter { visti.add(it.chiave) }
    val sezioni = listOf(
        Sezione(Frasi.t("app_nuovo.recenti"), nuovi(filtra(recenti))),
        Sezione(Frasi.t("app_nuovo.casa"), nuovi(filtra(vicini))),
        Sezione(Frasi.t("app_nuovo.seguiti"), nuovi(filtra(seguiti))),
        Sezione(Frasi.t("app_nuovo.trovati"), if (cercato.isEmpty()) emptyList() else nuovi(trovati)),
    ).filter { it.persone.isNotEmpty() }

    // Il nome scritto a mano, quando l'elenco non basta.
    val aMano = personaDaInvitare(cercato)
        ?.let { Destinatario(it.username, it.casa, it.username) }
        ?.takeIf { d -> sezioni.none { s -> s.persone.any { it.username == d.username && (d.casa == null || it.casa == d.casa) } } }

    Dialog(onDismissRequest = onChiudi, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(Frasi.t("app_nuovo.titolo")) },
                    navigationIcon = {
                        IconButton(onClick = onChiudi) {
                            Icon(Segni.Chiudi, contentDescription = Frasi.t("comune.annulla"))
                        }
                    },
                )
            },
            modifier = Modifier.fillMaxSize(),
        ) { margini ->
            Column(Modifier.padding(margini).fillMaxSize()) {
                TextField(
                    value = cerca,
                    onValueChange = { cerca = it },
                    placeholder = { Text(Frasi.t("app_nuovo.cerca")) },
                    leadingIcon = { Icon(Segni.Cerca, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
                LazyColumn(Modifier.fillMaxSize().imePadding()) {
                    if (cercato.isEmpty()) {
                        item(key = "gruppo") {
                            RigaAzione(Segni.Persone, Frasi.t("app_nuovo.gruppo"), null, onNuovoGruppo)
                        }
                    }
                    for (sezione in sezioni) {
                        item(key = "t:${sezione.titolo}") {
                            Text(
                                sezione.titolo,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                            )
                        }
                        items(sezione.persone, key = { "p:${sezione.titolo}:${it.chiave}" }) { d ->
                            RigaPersona(d, io, nomiCase) { onScegli(d) }
                        }
                    }
                    if (cercando) {
                        item(key = "cerco") {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(10.dp))
                                Text(Frasi.t("app_nuovo.cercando"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    if (aMano != null) {
                        item(key = "a-mano") {
                            RigaAzione(
                                Icons.Filled.Email,
                                Frasi.t("app_nuovo.a_mano", mapOf("chi" to cercato)),
                                Frasi.t("app_nuovo.a_mano.nota"),
                            ) { onScegli(aMano) }
                        }
                    }
                    if (sezioni.isEmpty() && !cercando && cercato.isEmpty() && diCasa != null) {
                        item(key = "vuoto") {
                            Text(
                                Frasi.t("app_nuovo.vuoto"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RigaAzione(icona: androidx.compose.ui.graphics.vector.ImageVector, titolo: String, nota: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(50), modifier = Modifier.size(40.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icona, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(titolo, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (nota != null) {
                Text(nota, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Una persona nell'elenco: iniziali, nome, `@nome` e, se abita altrove, «altra Casa». */
@Composable
private fun RigaPersona(d: Destinatario, io: Io?, nomiCase: Map<String, String>, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Volto(d.nome, d.username, 40.dp, foto = d.foto, chiave = chiaveColore(d.username, d.casa, io))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(d.nome, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (d.casa == null) "@${d.username}" else "@${d.username} · ${nomeCasa(nomiCase, d.casa)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * La conversazione che non c'è ancora: il nome in alto, una riga che dice che
 * comincia al primo messaggio, il campo per scrivere. Al primo invio la Casa
 * crea la conversazione, e il testo passa a quella vera.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BozzaConversazione(
    casa: Casa,
    destinatario: Destinatario,
    onIndietro: () -> Unit,
    onCreata: (Conversazione, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var testo by rememberSaveable { mutableStateOf("") }
    var inCorso by remember { mutableStateOf(false) }
    var errore by remember { mutableStateOf<String?>(null) }
    val fuoco = remember { FocusRequester() }
    val ambito = rememberCoroutineScope()

    BackHandler { onIndietro() }
    LaunchedEffect(Unit) { runCatching { fuoco.requestFocus() } }

    fun comincia() {
        val primo = testo.trim()
        if (primo.isEmpty() || inCorso) return
        inCorso = true
        errore = null
        ambito.launch {
            try {
                val creata = casa.sessioniPronte().creaDiretta(destinatario.persona)
                testo = ""
                onCreata(creata, primo)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errore = if (codiceDellaCasa(e) == "user_not_found") {
                    Frasi.t("messaggi.nessuno_trovato")
                } else {
                    Frasi.t("messaggi.errore_avvio")
                }
            } finally {
                inCorso = false
            }
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(destinatario.nome, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    TastoIndietro(onIndietro)
                },
            )
        },
        bottomBar = {
            Box(Modifier.imePadding()) {
                Compositore(
                    testo = testo,
                    onTesto = { testo = it },
                    segnaposto = Frasi.t("app_chat.scrivi"),
                    scrivibile = !inCorso,
                    inviabile = !inCorso,
                    risposta = null,
                    onAnnullaRisposta = {},
                    errore = errore,
                    fuoco = fuoco,
                    onInvia = { comincia() },
                )
            }
        },
    ) { margini ->
        Column(
            Modifier.padding(margini).fillMaxSize().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(Modifier.height(32.dp))
            Volto(
                destinatario.nome,
                destinatario.username,
                72.dp,
                foto = destinatario.foto,
                chiave = chiaveColore(destinatario.username, destinatario.casa, null),
            )
            Text(destinatario.nome, style = MaterialTheme.typography.headlineSmall)
            Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(16.dp)) {
                Text(
                    Frasi.t("app_nuovo.bozza", mapOf("nome" to destinatario.nome)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
            if (inCorso) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(Frasi.t("app_nuovo.creo"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
