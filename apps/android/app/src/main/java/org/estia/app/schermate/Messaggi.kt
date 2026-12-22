// Le conversazioni cifrate (ADR 0038, 0043, 0052), sopra le `Sessioni` del
// nucleo: l'app chiede e mostra, il nucleo fa MLS e l'archivio. Nessuna
// chiave passa di qui.
//
// Qui la radice: l'elenco o la conversazione aperta, e chi li tiene
// aggiornati. Le novità arrivano dall'attesa lunga di `Casa.ascolto`, non da
// un orologio: l'elenco si rilegge quando qualcosa cambia (con una lettura di
// riserva al minuto), e le conversazioni cambiate e non aperte fanno un giro
// in sottofondo, uno alla volta, perché anteprime e non letti siano giusti.
// L'elenco, la conversazione, le nuvolette e il campo per scrivere stanno in
// `chat/`; il gruppo (crearlo, chi c'è, aggiungere, togliere, uscire) in
// Gruppi.kt.

package org.estia.app.schermate

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.estia.app.Casa
import org.estia.app.Frasi
import org.estia.app.schermate.chat.ElencoConversazioni
import org.estia.app.schermate.chat.SchermataConversazione
import org.estia.app.schermate.chat.StatoElenco
import org.estia.nucleo.Conversazione
import org.estia.nucleo.ErroreNucleo
import org.estia.nucleo.Io
import org.estia.nucleo.PersonaDaInvitare

/** Che cosa si comincia: una conversazione a due, o un gruppo. */
private enum class Foglio { Diretta, Gruppo }

/** Quante conversazioni al più fanno un giro in sottofondo quando si rilegge tutto. */
private const val GIRI_IN_SOTTOFONDO = 10

/**
 * `nome` o `nome@chiave-della-casa`, com'è scritto, nella forma che la Casa
 * vuole. `null` se non c'è un nome.
 */
internal fun personaDaInvitare(testo: String): PersonaDaInvitare? {
    val parti = testo.trim().trim('@').split("@", limit = 2)
    val username = parti.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return PersonaDaInvitare(username, parti.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() })
}

/**
 * Il codice con cui la Casa ha detto di no (`no_device_available`, …), se è
 * stata lei: il nucleo lo passa come `casa <stato>: <codice>`.
 */
internal fun codiceDellaCasa(e: Throwable): String? {
    val messaggio = (e as? ErroreNucleo.Casa)?.message ?: return null
    return messaggio.substringAfter(": ", "").takeIf { it.isNotEmpty() }
}

/**
 * La scheda dei messaggi. `onAperta` dice se una conversazione è aperta: la
 * barra di navigazione allora si toglie, come nelle chat.
 */
@Composable
fun Messaggi(casa: Casa, modifier: Modifier = Modifier, onAperta: (Boolean) -> Unit = {}) {
    var conversazioni by remember { mutableStateOf<List<Conversazione>>(emptyList()) }
    var io by remember { mutableStateOf<Io?>(null) }
    var stato by remember { mutableStateOf(StatoElenco.Carico) }
    var aggiorno by remember { mutableStateOf(false) }
    var aperta by rememberSaveable { mutableStateOf<String?>(null) }
    var foglio by remember { mutableStateOf<Foglio?>(null) }
    val ambito = rememberCoroutineScope()
    val apertaOra by rememberUpdatedState(aperta)
    val avvisa by rememberUpdatedState(onAperta)
    // Lo stato salvabile di ciascuna schermata (la bozza di ogni
    // conversazione, il punto dell'elenco) resta quando si passa dall'una all'altra.
    val custodia = rememberSaveableStateHolder()

    suspend fun carica() {
        stato = try {
            val sessioni = casa.sessioniPronte()
            // Chi aspettava il sì lo scopre dall'elenco dei dispositivi, che
            // aggiorna `approvato`.
            if (!sessioni.io().approvato) runCatching { sessioni.dispositivi() }
            val chi = sessioni.io()
            io = chi
            if (chi.approvato) conversazioni = sessioni.conversazioni()
            StatoElenco.Pronto
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            casa.annota("elenco dei messaggi", e)
            StatoElenco.Errore
        }
    }

    fun apri(creata: Conversazione) {
        foglio = null
        if (conversazioni.none { it.id == creata.id }) conversazioni = listOf(creata) + conversazioni
        aperta = creata.id
    }

    LaunchedEffect(Unit) {
        carica()
        // Chi aspetta il sì ricontrolla da sé ogni dieci secondi: il sì arriva
        // da un altro dispositivo, e qui non lo annuncia nessuno.
        while (isActive && io?.approvato == false) {
            delay(10_000)
            carica()
        }
    }

    // Le novità: si raccolgono per un attimo, poi l'elenco si rilegge e le
    // conversazioni cambiate (non quella aperta, che fa da sé) fanno un giro.
    LaunchedEffect(Unit) {
        val segnale = Channel<Unit>(Channel.CONFLATED)
        val daRileggere = HashSet<String>()
        var tutte = false
        launch {
            casa.ascolto.cambiamenti.collect { c ->
                daRileggere += c.conversazioni
                if (c.tutte) tutte = true
                segnale.trySend(Unit)
            }
        }
        while (isActive) {
            val arrivato = withTimeoutOrNull(60_000) { segnale.receive() } != null
            if (arrivato) delay(300)
            val cambiate = daRileggere.toList()
            daRileggere.clear()
            val ancheTutte = tutte
            tutte = false
            carica()
            if (io?.approvato != true || !arrivato) continue
            val daGirare = if (ancheTutte) {
                conversazioni
                    .filter { it.nonLetti > 0u || (it.ultimo == null && it.ultimoMessaggioIl != null) }
                    .take(GIRI_IN_SOTTOFONDO)
                    .map { it.id }
            } else {
                cambiate.filter { id -> conversazioni.any { it.id == id } }
            }
            var fatti = 0
            for (id in daGirare) {
                if (id == apertaOra) continue
                try {
                    casa.sessioniPronte().aggiorna(id)
                    fatti++
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Il giro di questa si rifà alla prossima novità.
                }
            }
            if (fatti > 0) carica()
        }
    }

    // Una conversazione salvata che non c'è più (si è usciti, o è sparita): si torna all'elenco.
    LaunchedEffect(conversazioni, stato) {
        val id = aperta ?: return@LaunchedEffect
        if (stato == StatoElenco.Pronto && io?.approvato == true && conversazioni.none { it.id == id }) aperta = null
    }

    LaunchedEffect(aperta) { avvisa(aperta != null) }
    DisposableEffect(Unit) { onDispose { avvisa(false) } }

    if (aperta != null) BackHandler { aperta = null }

    val verso = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    AnimatedContent(
        targetState = aperta,
        transitionSpec = {
            if (targetState != null) {
                (slideInHorizontally { verso * it / 4 } + fadeIn()) togetherWith fadeOut()
            } else {
                fadeIn() togetherWith (slideOutHorizontally { verso * it / 4 } + fadeOut())
            }
        },
        label = "conversazione",
        modifier = modifier,
    ) { id ->
        if (id == null) {
            custodia.SaveableStateProvider("elenco") {
                ElencoConversazioni(
                    casa = casa,
                    conversazioni = conversazioni,
                    io = io,
                    stato = stato,
                    aggiorno = aggiorno,
                    onAggiorna = {
                        ambito.launch {
                            aggiorno = true
                            carica()
                            aggiorno = false
                        }
                    },
                    onRicontrolla = { carica() },
                    onApri = { aperta = it.id },
                    onNuova = { foglio = Foglio.Diretta },
                    onNuovoGruppo = { foglio = Foglio.Gruppo },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else {
            val scelta = conversazioni.firstOrNull { it.id == id }
            if (scelta == null) {
                Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            } else {
                custodia.SaveableStateProvider("conversazione:$id") {
                    SchermataConversazione(
                        casa,
                        scelta,
                        io,
                        onIndietro = { aperta = null },
                        onCambiata = { ambito.launch { carica() } },
                        onUscita = {
                            // Si è usciti dal gruppo: si torna all'elenco, dove non c'è più.
                            aperta = null
                            conversazioni = conversazioni.filter { it.id != scelta.id }
                            ambito.launch { carica() }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }

    when (foglio) {
        Foglio.Diretta -> NuovaConversazione(casa, onChiudi = { foglio = null }) { creata -> apri(creata) }
        Foglio.Gruppo -> NuovoGruppo(casa, io, onChiudi = { foglio = null }) { creato -> apri(creato) }
        null -> {}
    }
}

/** La finestra per cominciare una conversazione con qualcuno. */
@Composable
private fun NuovaConversazione(casa: Casa, onChiudi: () -> Unit, onCreata: (Conversazione) -> Unit) {
    var chi by rememberSaveable { mutableStateOf("") }
    var inCorso by remember { mutableStateOf(false) }
    var errore by remember { mutableStateOf<String?>(null) }
    val ambito = rememberCoroutineScope()

    fun comincia() {
        val persona = personaDaInvitare(chi) ?: return
        inCorso = true
        errore = null
        ambito.launch {
            try {
                onCreata(casa.sessioniPronte().creaDiretta(persona))
            } catch (e: Exception) {
                errore = Frasi.t("messaggi.errore_avvio")
            } finally {
                inCorso = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = onChiudi,
        title = { Text(Frasi.t("app_messaggi.nuova")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = chi,
                    onValueChange = { chi = it },
                    label = { Text(Frasi.t("app_messaggi.chi")) },
                    placeholder = { Text(Frasi.t("messaggi.cerca.segnaposto")) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    errore ?: Frasi.t("app_messaggi.chi.aiuto"),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (errore == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { comincia() }, enabled = !inCorso && personaDaInvitare(chi) != null) {
                Text(Frasi.t("app_messaggi.comincia"))
            }
        },
        dismissButton = { TextButton(onClick = onChiudi) { Text(Frasi.t("comune.annulla")) } },
    )
}
