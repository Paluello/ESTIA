// Dentro la Casa: la barra di navigazione di Material 3 con cinque icone
// senza testo, dallo studio dell'interfaccia del 28/11/2026 — Home, Messaggi
// (l'aereo di carta), + per scrivere, Notifiche, Profilo. Il nome di ogni
// voce lo legge TalkBack. Se in Impostazioni → Navigazione le Notifiche vanno
// in alto a destra, la quarta voce diventa Cerca. «Scrivi» non è una scheda:
// apre il foglio per un post nuovo sopra quella in cui si è. Ogni scheda
// tiene la sua pila (un profilo, un post aperto, le impostazioni dal ≡):
// toccare di nuovo la scheda in cui si è torna alla sua radice.

package org.estia.app.schermate

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.launch
import org.estia.app.Post
import org.estia.app.notificheNuove
import org.estia.app.aspetto.Lenti
import org.estia.app.schermate.sociale.PaginaPost
import org.estia.app.schermate.sociale.Vuoto
import androidx.compose.material3.TextButton
import org.estia.app.schermate.sociale.SchermataNotifiche
import org.estia.app.schermate.struttura.BarraEstia
import org.estia.app.schermate.struttura.Pagine
import org.estia.app.schermate.struttura.PaginaDalPannello
import org.estia.app.schermate.struttura.PersoneDellaCasa
import org.estia.app.schermate.struttura.SchermataCasa
import org.estia.app.schermate.struttura.SchermataInvito
import org.estia.app.schermate.struttura.SchermataRichieste
import org.estia.app.schermate.struttura.SchermataNavigazione
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import org.estia.app.Casa
import org.estia.app.Frasi
import org.estia.app.schermate.sociale.Bozza
import org.estia.app.schermate.sociale.Cerca
import org.estia.app.schermate.sociale.Chi
import org.estia.app.schermate.sociale.Crea
import org.estia.app.schermate.sociale.ModificaProfilo
import org.estia.app.schermate.sociale.SchermataPersona

/** Le quattro schede vere; «Scrivi» sta in mezzo ma non è una di loro. */
private enum class Voce { Home, Messaggi, Quarta, Profilo }

private data class Scheda(val frase: String, val piena: ImageVector, val vuota: ImageVector, val voce: Voce?)

private val notificheScheda = Scheda("nav.notifiche", Icons.Filled.Notifications, Icons.Outlined.Notifications, Voce.Quarta)
private val cercaScheda = Scheda("nav.cerca", Icons.Filled.Search, Icons.Outlined.Search, Voce.Quarta)

private fun schede(inAlto: String) = listOf(
    Scheda("nav.home", Icons.Filled.Home, Icons.Outlined.Home, Voce.Home),
    Scheda("nav.messaggi", Icons.AutoMirrored.Filled.Send, Icons.AutoMirrored.Outlined.Send, Voce.Messaggi),
    Scheda("nav.crea", Icons.Filled.Add, Icons.Filled.Add, null),
    if (inAlto == "cerca") notificheScheda else cercaScheda,
    Scheda("nav.profilo", Icons.Filled.Person, Icons.Outlined.Person, Voce.Profilo),
)

/*
 * Una tappa nella pila di una scheda, scritta come testo perché si salvi con
 * lo stato dell'attività: «p|chiave|nome» un profilo («-» per la chiave di
 * casa), «impostazioni», «modifica».
 */
private fun tappaPersona(chi: Chi) = "p|${chi.instanceKey ?: "-"}|${chi.username}"

private fun personaDi(tappa: String): Chi? {
    val parti = tappa.split("|", limit = 3)
    if (parti.size != 3 || parti[0] != "p") return null
    return Chi(parti[2], parti[1].takeIf { it != "-" })
}


@OptIn(ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun Dentro(casa: Casa) {
    var scelta by rememberSaveable { mutableStateOf(Voce.Home) }
    var pile by rememberSaveable { mutableStateOf(mapOf<Voce, List<String>>()) }
    var scrivo by rememberSaveable { mutableStateOf(false) }
    // Dentro una conversazione la barra si toglie: sotto c'è il campo per scrivere.
    var inConversazione by remember { mutableStateOf(false) }
    var nonLetti by remember { mutableIntStateOf(0) }
    var versioneProfilo by remember { mutableIntStateOf(0) }
    val io by casa.utente.collectAsState()
    val ambito = rememberCoroutineScope()
    val bozza = remember { Bozza(ambito) }
    val bacheca = remember { StatoBacheca() }
    val custodia = rememberSaveableStateHolder()
    val inAlto by casa.inAlto.collectAsState()
    val modo by casa.modo.collectAsState()
    val persone = remember { PersoneDellaCasa() }
    var nuove by remember { mutableIntStateOf(0) }
    // I post aperti, come li conosce chi li ha aperti: un post di un'altra
    // Casa non si può rileggere con il solo id.
    val postAperti = remember { mutableStateMapOf<String, Post>() }

    val pila = pile[scelta].orEmpty()
    fun apri(tappa: String) {
        pile = pile + (scelta to (pila + tappa))
    }
    fun indietro() {
        pile = pile + (scelta to pila.dropLast(1))
    }
    val apriPost: (Post) -> Unit = { post ->
        postAperti[post.id] = post
        apri(Pagine.post(post.id))
    }
    val rileggiNotifiche: () -> Unit = {
        ambito.launch { runCatching { casa.notificheNuove() }.onSuccess { nuove = it.nuove } }
    }
    val apriPersona: (Chi) -> Unit = { chi ->
        // Il proprio nome porta al proprio profilo, non a una copia nella pila.
        if (chi.instanceKey == null && chi.username == io?.username) {
            scelta = Voce.Profilo
            pile = pile + (Voce.Profilo to emptyList())
        } else {
            apri(tappaPersona(chi))
        }
    }

    // I non letti per il segno sulla voce Messaggi: all'inizio, a ogni novità
    // e quando si esce da una conversazione (che li ha appena letti).
    val contaNonLetti: suspend () -> Unit = remember {
        {
            try {
                val sessioni = casa.sessioniPronte()
                if (sessioni.io().approvato) nonLetti = sessioni.conversazioni().sumOf { it.nonLetti.toInt() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Il segno resta com'era: lo correggerà la prossima novità.
            }
        }
    }
    LaunchedEffect(Unit) {
        contaNonLetti()
        casa.ascolto.cambiamenti.collectLatest {
            delay(500)
            contaNonLetti()
        }
    }
    LaunchedEffect(Unit) { persone.carica(casa) }
    // Le novità dell'attività per il segno sulla campanella: ogni minuto.
    LaunchedEffect(Unit) {
        while (true) {
            runCatching { casa.notificheNuove() }.onSuccess { nuove = it.nuove }
            delay(60_000)
        }
    }
    LaunchedEffect(scelta, inConversazione) {
        if (!inConversazione) contaNonLetti()
    }

    if (pila.isNotEmpty()) BackHandler { indietro() }
    // Da un'altra scheda, il tasto indietro riporta alla bacheca prima di uscire.
    if (pila.isEmpty() && scelta != Voce.Home && !(scelta == Voce.Messaggi && inConversazione)) {
        BackHandler { scelta = Voce.Home }
    }

    val modificaAperta = pila.lastOrNull().let { it == Pagine.MODIFICA || (it != null && Pagine.postDi(it) != null) }
    Scaffold(
        // I margini di sistema li prendono le barre in alto di ogni scheda.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            AnimatedVisibility(
                visible = !(scelta == Voce.Messaggi && inConversazione) && !modificaAperta,
                enter = expandVertically(expandFrom = Alignment.Top),
                exit = shrinkVertically(shrinkTowards = Alignment.Top),
            ) {
                NavigationBar {
                    schede(inAlto).forEach { scheda ->
                        val etichetta = Frasi.t(scheda.frase)
                        val voce = scheda.voce
                        if (voce == null) {
                            NavigationBarItem(
                                selected = false,
                                onClick = { scrivo = true },
                                icon = { TastoScrivi(etichetta) },
                            )
                        } else {
                            val attiva = scelta == voce
                            NavigationBarItem(
                                selected = attiva,
                                onClick = {
                                    if (attiva) pile = pile + (voce to emptyList()) else scelta = voce
                                },
                                icon = {
                                    val numero = when {
                                        voce == Voce.Messaggi -> nonLetti
                                        scheda === notificheScheda -> nuove
                                        else -> 0
                                    }
                                    if (numero > 0) {
                                        BadgedBox(badge = { Badge { Text(if (numero > 99) "99+" else "$numero") } }) {
                                            Icon(if (attiva) scheda.piena else scheda.vuota, contentDescription = etichetta)
                                        }
                                    } else {
                                        Icon(if (attiva) scheda.piena else scheda.vuota, contentDescription = etichetta)
                                    }
                                },
                                // Solo icone: il nome lo legge TalkBack.
                                label = null,
                                alwaysShowLabel = false,
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = Lenti.segno(modo),
                                    indicatorColor = Lenti.tenue(modo),
                                ),
                            )
                        }
                    }
                }
            }
        },
    ) { margini ->
        val modificatore = Modifier.padding(margini).consumeWindowInsets(margini)
        AnimatedContent(
            targetState = scelta to pila.lastOrNull(),
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "scheda",
            modifier = modificatore,
        ) { (voce, tappa) ->
            // Lo stato salvabile di ogni schermata resta quando ci si torna.
            custodia.SaveableStateProvider("${voce.name}/${tappa ?: ""}") {
                val pieno = Modifier.fillMaxSize()
                val chi = tappa?.let(::personaDi)
                when {
                    chi != null -> SchermataPersona(
                        casa,
                        chi,
                        onIndietro = ::indietro,
                        onModifica = { apri(Pagine.MODIFICA) },
                        onApriPersona = apriPersona,
                        onApriPost = apriPost,
                        modifier = pieno,
                        onApriCasa = { apri(Pagine.CASA) },
                    )
                    tappa != null && Pagine.postDi(tappa) != null -> {
                        val id = Pagine.postDi(tappa)!!
                        PaginaPost(
                            casa,
                            id,
                            postAperti[id],
                            onIndietro = ::indietro,
                            onCambiato = {
                                postAperti[it.id] = it
                                bacheca.sostituisci(it)
                            },
                            onEliminato = { bacheca.togli(it) },
                            onApriPersona = apriPersona,
                            modifier = pieno,
                        )
                    }
                    tappa == Pagine.IMPOSTAZIONI -> Impostazioni(casa, persone, onIndietro = ::indietro, onPagina = ::apri, modifier = pieno)
                    tappa == Pagine.MODIFICA -> ModificaProfilo(
                        casa,
                        onChiudi = ::indietro,
                        onSalvato = {
                            versioneProfilo++
                            indietro()
                        },
                        modifier = pieno,
                    )
                    tappa == Pagine.CERCA -> Cerca(casa, onApriPersona = apriPersona, modifier = pieno, onIndietro = ::indietro)
                    tappa == Pagine.NOTIFICHE -> SchermataNotifiche(
                        casa,
                        onApriPostId = { apri(Pagine.post(it)) },
                        onApriPersona = apriPersona,
                        onViste = rileggiNotifiche,
                        modifier = pieno,
                        onIndietro = ::indietro,
                    )
                    tappa == Pagine.CASA -> SchermataCasa(casa, persone, onIndietro = ::indietro, onPagina = ::apri, modifier = pieno)
                    tappa == Pagine.RICHIESTE -> SchermataRichieste(casa, persone, onIndietro = ::indietro, modifier = pieno)
                    tappa == Pagine.INVITO -> SchermataInvito(casa, onIndietro = ::indietro, modifier = pieno)
                    tappa == Pagine.NAVIGAZIONE -> SchermataNavigazione(casa, onIndietro = ::indietro, modifier = pieno)
                    tappa == Pagine.DIAGNOSTICA -> SchermataDiagnostica(casa, onIndietro = ::indietro, modifier = pieno)
                    tappa == Pagine.DISPOSITIVI -> ElencoDispositivi(casa, onIndietro = ::indietro, onCambiato = {}, modifier = pieno)
                    tappa == Pagine.DAL_PANNELLO_RETE -> PaginaDalPannello(Frasi.t("app_ui.rete_estia"), ::indietro, pieno)
                    tappa == Pagine.DAL_PANNELLO_BACKUP -> PaginaDalPannello(Frasi.t("app_ui.backup"), ::indietro, pieno)
                    voce == Voce.Home -> Bacheca(
                        casa,
                        bacheca,
                        onCrea = { scrivo = true },
                        onApriPersona = apriPersona,
                        onApriPost = apriPost,
                        onPagina = ::apri,
                        nuove = nuove,
                        modifier = pieno,
                    )
                    voce == Voce.Messaggi -> Messaggi(casa, pieno, onAperta = { inConversazione = it }, onApriPersona = apriPersona)
                    voce == Voce.Quarta && inAlto == "cerca" -> SchermataNotifiche(
                        casa,
                        onApriPostId = { apri(Pagine.post(it)) },
                        onApriPersona = apriPersona,
                        onViste = rileggiNotifiche,
                        modifier = pieno,
                    )
                    voce == Voce.Quarta -> Cerca(casa, onApriPersona = apriPersona, modifier = pieno)
                    else -> {
                        val mio = io
                        if (mio == null) {
                            // La Casa non ha ancora detto chi sei: il ≡ resta, per
                            // le impostazioni e l'uscita, anche con la Casa spenta.
                            Scaffold(
                                modifier = pieno,
                                topBar = { BarraEstia(casa, Frasi.t("nav.profilo"), ::apri, nuove) },
                            ) { dentro ->
                                Vuoto(
                                    Frasi.t("comune.istanza_irraggiungibile"),
                                    modifier = Modifier.padding(dentro),
                                    azione = {
                                        TextButton(onClick = casa::riprovaUtente) { Text(Frasi.t("app_chat.riprova")) }
                                    },
                                )
                            }
                        } else {
                            SchermataPersona(
                                casa,
                                Chi(mio.username),
                                onIndietro = null,
                                onModifica = { apri(Pagine.MODIFICA) },
                                onApriPersona = apriPersona,
                                onApriPost = apriPost,
                                modifier = pieno,
                                versione = versioneProfilo,
                                barra = { BarraEstia(casa, "@${mio.username}", ::apri, nuove) },
                                onApriCasa = { apri(Pagine.CASA) },
                            )
                        }
                    }
                }
            }
        }
    }

    if (scrivo) {
        Crea(
            casa,
            bozza,
            onChiudi = { scrivo = false },
            onPubblicato = { post, destinazione ->
                scrivo = false
                // Si vede subito dove è andato: la bacheca, nella lente del post.
                bacheca.inCima(post, destinazione)
                casa.scegliModo(destinazione)
                scelta = Voce.Home
                pile = pile + (Voce.Home to emptyList())
                versioneProfilo++
            },
        )
    }
    // «Ho già un account» da un altro dispositivo (ADR 0054), e il codice di
    // recupero da salvare dopo il primo ingresso.
    RichiesteDiAccesso(casa)
    InvitoAlCodice(casa)
}

/** «Scrivi», al centro: basta un +, come le altre voci senza testo. */
@Composable
private fun TastoScrivi(etichetta: String) {
    Icon(Icons.Filled.Add, contentDescription = etichetta, modifier = Modifier.size(30.dp))
}
