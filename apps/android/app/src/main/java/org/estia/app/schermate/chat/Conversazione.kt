// Una conversazione aperta: la cronologia dal basso (l'ultimo messaggio in
// fondo, i più vecchi caricati salendo), le nuvolette raggruppate per chi
// scrive, i giorni, i non letti, e sotto il campo per scrivere.
//
// Non si rilegge a orologio: la rilegge l'attesa lunga di `Casa.ascolto`
// quando questa conversazione cambia, con un giro di riserva al minuto.

package org.estia.app.schermate.chat

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.estia.app.Casa
import org.estia.app.Frasi
import org.estia.app.InUscita
import org.estia.app.schermate.InfoGruppo
import org.estia.app.schermate.sociale.CartolinaPost
import org.estia.app.schermate.sociale.Chi
import org.estia.app.schermate.sociale.PostAperto
import org.estia.nucleo.Apertura
import org.estia.nucleo.Conversazione
import org.estia.nucleo.ErroreNucleo
import org.estia.nucleo.Io
import org.estia.nucleo.Messaggio
import org.estia.nucleo.StatoMessaggio

/** Una riga della cronologia, come la si disegna. */
private sealed interface Riga {
    val chiave: String
}

private data class RigaMessaggio(
    override val chiave: String,
    val m: Messaggio,
    val consegna: Consegna?,
    val primo: Boolean,
    val ultimo: Boolean,
    /** Il messaggio scritto qui e non ancora preso dalla Casa, se lo è. */
    val locale: InUscita?,
) : Riga

private data class RigaGiorno(override val chiave: String, val giorno: LocalDate) : Riga

private data object RigaDeiNonLetti : Riga {
    override val chiave = "non-letti"
}

/** Le voci, dal più vecchio al più recente, uniti per `id`, senza i ritirati. */
private fun unisci(vecchi: List<Messaggio>, arrivati: Collection<Messaggio>, via: Set<String> = emptySet()): List<Messaggio> {
    val perId = LinkedHashMap<String, Messaggio>()
    vecchi.filter { it.id !in via }.forEach { perId[it.id] = it }
    arrivati.forEach { perId[it.id] = it }
    return perId.values.sortedWith(compareBy({ it.creatoIl }, { it.id }))
}

/** Il messaggio che si mostra al posto di uno che sta ancora partendo. */
private fun comeMessaggio(v: InUscita, io: Io?): Messaggio = v.mandato ?: Messaggio(
    id = v.id,
    creatoIl = v.creatoIl,
    mittente = io?.let { "${it.username}@${it.casa}" },
    mio = true,
    stato = StatoMessaggio.LETTO,
    testo = v.testo,
    attestato = true,
    risponde = v.risponde,
    evento = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SchermataConversazione(
    casa: Casa,
    conversazione: Conversazione,
    io: Io?,
    onIndietro: () -> Unit,
    onCambiata: () -> Unit,
    onUscita: () -> Unit,
    modifier: Modifier = Modifier,
    // Il primo messaggio, scritto nella bozza prima che la conversazione
    // esistesse: parte appena è aperta, o resta nel campo se non si può.
    primo: String? = null,
    onPrimoMandato: () -> Unit = {},
    // I nomi delle Case collegate, per dire di quale Casa è chi abita altrove.
    nomiCase: Map<String, String> = emptyMap(),
    // Nelle conversazioni a due, il titolo porta al profilo dell'altra persona.
    onApriPersona: (Chi) -> Unit = {},
    onApriPost: (PostAperto) -> Unit = {},
) {
    var messaggi by remember { mutableStateOf<List<Messaggio>>(emptyList()) }
    var ultimaPagina by remember { mutableStateOf<Set<String>>(emptySet()) }
    var apertura by remember { mutableStateOf<Apertura?>(null) }
    var senzaCronologia by remember { mutableStateOf(false) }
    var estranei by remember { mutableStateOf<List<String>>(emptyList()) }
    // Gli id di chi va fatto rientrare: l'account gli è stato riaperto (ADR 0054 §4).
    var daRiaccogliere by remember { mutableStateOf<List<String>>(emptyList()) }
    // Questo dispositivo aspetta ancora il sì: non crea e non rientra.
    var aspettaIlSi by remember { mutableStateOf(false) }
    var lettaFinoA by remember { mutableStateOf(conversazione.lettaFinoA) }
    // Il cursore della pagina più vecchia caricata, e se si è già saliti.
    var prima by remember { mutableStateOf<String?>(null) }
    var sfogliato by remember { mutableStateOf(false) }
    var caricoPrima by remember { mutableStateOf(false) }
    var caricata by remember { mutableStateOf(false) }
    var testo by rememberSaveable { mutableStateOf("") }
    var errore by remember { mutableStateOf<String?>(null) }
    var risponde by remember { mutableStateOf<Messaggio?>(null) }
    var daRitirare by remember { mutableStateOf<Messaggio?>(null) }
    var nonPartito by remember { mutableStateOf<InUscita?>(null) }
    var evidenziato by remember { mutableStateOf<String?>(null) }
    var info by rememberSaveable { mutableStateOf(false) }
    // I non letti di quando si è aperta, per la riga «non letti».
    val nonLettiAllApertura = remember { conversazione.nonLetti.toInt() }
    var primoNonLetto by remember { mutableStateOf<String?>(null) }
    var nuoviSotto by remember { mutableIntStateOf(0) }
    // Fin dove si è già detto alla Casa di aver letto.
    val segnata = remember { arrayOfNulls<String>(1) }
    // La chiave di riga di un messaggio mandato da qui resta quella di quando partiva.
    val chiaviLocali = remember { mutableStateMapOf<String, String>() }

    val collegato by casa.ascolto.collegato.collectAsState()
    val primoPiano by casa.primoPiano.collectAsState()
    val tuttaLaPosta by casa.posta.inUscita.collectAsState()
    val inUscita = tuttaLaPosta.filter { it.conversazione == conversazione.id }

    // Non si salva: una cronologia che si ricarica non deve ritrovarsi a metà.
    val elenco = remember { LazyListState() }
    val fuoco = remember { FocusRequester() }
    val ambito = rememberCoroutineScope()
    val vista = LocalView.current
    val densita = LocalDensity.current
    val orologio = ricordaOrologio()
    // Un giro richiesto mentre un altro gira ne lascia esattamente uno dopo.
    val richieste = remember { Channel<Unit>(Channel.CONFLATED) }

    LaunchedEffect(conversazione.lettaFinoA) { lettaFinoA = piuAvanti(lettaFinoA, conversazione.lettaFinoA) }

    val altro = conversazione.membri.firstOrNull { it.id != io?.id }?.nome ?: Frasi.t("messaggi.questa_persona")
    val nome = mapOf("nome" to altro)
    /** Il titolo, e sotto che cosa succede e che cosa fare. */
    fun spiegato(titolo: String, testo: String, cosaFare: String): Pair<String, String> = titolo to "$testo\n\n$cosaFare"
    val blocco: Pair<String, String>? = if (aspettaIlSi) {
        spiegato(
            Frasi.t("chat.dispositivo_in_attesa.titolo"),
            Frasi.t("chat.dispositivo_in_attesa.testo"),
            Frasi.t("chat.dispositivo_in_attesa.cosa_fare"),
        )
    } else when (apertura) {
        null -> null
        Apertura.TOLTO -> spiegato(
            Frasi.t("chat.tolto.titolo"),
            Frasi.t("chat.tolto.testo"),
            Frasi.t("chat.tolto.cosa_fare"),
        )
        Apertura.IN_ATTESA -> if (conversazione.gruppo) {
            spiegato(
                Frasi.t("chat.gruppo_in_attesa.titolo"),
                Frasi.t("chat.gruppo_in_attesa.testo", nome),
                Frasi.t("chat.gruppo_in_attesa.cosa_fare", nome),
            )
        } else {
            spiegato(
                Frasi.t("chat.in_attesa.titolo"),
                Frasi.t("chat.in_attesa.testo", nome),
                Frasi.t("chat.in_attesa.cosa_fare", nome),
            )
        }
        Apertura.PRONTA -> when {
            conversazione.congelata -> spiegato(
                Frasi.t("chat.congelato.titolo"),
                Frasi.t("chat.congelato.testo"),
                Frasi.t("chat.congelato.cosa_fare"),
            )
            senzaCronologia -> spiegato(
                Frasi.t("chat.cronologia.titolo"),
                Frasi.t("chat.cronologia.testo", nome),
                Frasi.t("chat.cronologia.cosa_fare", nome),
            )
            estranei.isNotEmpty() -> {
                val nomi = mapOf("nomi" to estranei.joinToString(", "))
                spiegato(
                    Frasi.t("chat.estranei.titolo"),
                    Frasi.t("chat.estranei.testo", nomi),
                    Frasi.t("chat.estranei.cosa_fare"),
                )
            }
            else -> null
        }
    }
    val segnaposto = when {
        aspettaIlSi -> Frasi.t("chat.dispositivo_in_attesa.segnaposto")
        apertura == null -> Frasi.t("messaggi.apro")
        apertura == Apertura.TOLTO -> Frasi.t("chat.tolto.segnaposto")
        apertura == Apertura.IN_ATTESA && conversazione.gruppo -> Frasi.t("chat.gruppo_in_attesa.segnaposto", nome)
        apertura == Apertura.IN_ATTESA -> Frasi.t("chat.in_attesa.segnaposto", nome)
        conversazione.congelata -> Frasi.t("chat.congelato.segnaposto")
        senzaCronologia -> Frasi.t("chat.cronologia.segnaposto", nome)
        estranei.isNotEmpty() -> Frasi.t("chat.estranei.segnaposto")
        else -> Frasi.t("app_chat.scrivi")
    }
    // Mentre si apre si può già scrivere; si manda quando è pronta.
    val scrivibile = blocco == null && apertura != Apertura.TOLTO
    val inviabile = blocco == null && apertura == Apertura.PRONTA

    fun autoreDi(m: Messaggio): String =
        if (m.mio) Frasi.t("messaggi.tu") else nomeNellaConversazione(conversazione, m.mittente)

    fun chiaveDi(m: Messaggio): String = "m:" + (chiaviLocali[m.id] ?: m.id)

    fun citazioneDi(m: Messaggio): Citazione? {
        val id = m.risponde ?: return null
        val citato = messaggi.firstOrNull { it.id == id }
            ?: return Citazione(id, null, Frasi.t("app_messaggi.citato_assente"))
        return Citazione(id, autoreDi(citato), anteprima(citato))
    }

    fun stessoGruppo(a: Messaggio?, b: Messaggio?): Boolean =
        a != null && b != null && a.evento == null && b.evento == null && a.mio == b.mio &&
            a.mittente == b.mittente && b.id != primoNonLetto &&
            orologio.giornoDi(a.creatoIl) == orologio.giornoDi(b.creatoIl) && orologio.vicini(a.creatoIl, b.creatoIl)

    // Le righe dal basso: l'indice 0 è l'ultima, perché l'elenco è rovesciato.
    val righe: List<Riga> = run {
        val giaQui = messaggi.mapTo(HashSet()) { it.id }
        val voci: List<Pair<Messaggio, InUscita?>> = messaggi.map { it to null } +
            inUscita.filter { it.mandato?.id !in giaQui }.map { comeMessaggio(it, io) to it }
        val fuori = ArrayList<Riga>(voci.size + 8)
        var giornoPrima: LocalDate? = null
        // Un orologio avanti su un altro telefono non deve ripetere un giorno (né una chiave).
        val giorni = HashSet<LocalDate>()
        voci.forEachIndexed { i, (m, locale) ->
            val giorno = orologio.giornoDi(m.creatoIl)
            if (giorno != null && giorno != giornoPrima && giorni.add(giorno)) {
                fuori += RigaGiorno("g:$giorno", giorno)
            }
            if (giorno != null) giornoPrima = giorno
            if (m.id == primoNonLetto) fuori += RigaDeiNonLetti
            val consegna = when {
                locale != null && locale.mandato == null -> if (locale.fallito) Consegna.NON_INVIATO else Consegna.IN_INVIO
                m.mio && m.evento == null -> consegnaDi(m, lettaFinoA)
                else -> null
            }
            fuori += RigaMessaggio(
                chiave = if (locale != null) "m:${locale.id}" else chiaveDi(m),
                m = m,
                consegna = consegna,
                primo = !stessoGruppo(voci.getOrNull(i - 1)?.first, m),
                ultimo = !stessoGruppo(m, voci.getOrNull(i + 1)?.first),
                locale = locale,
            )
        }
        fuori.asReversed()
    }

    // Il riquadro che spiega perché non si scrive sta in fondo, prima delle righe.
    val riaccogliere = conversazione.membri.filter { it.id in daRiaccogliere }
    val primaDelleRighe = (if (blocco != null) 1 else 0) + riaccogliere.size

    fun inFondo(): Boolean = elenco.firstVisibleItemIndex == 0 && elenco.firstVisibleItemScrollOffset < 48

    /** Un giro: ciò che è cambiato, i ritirati via, la lettura degli altri. */
    suspend fun giro() {
        val a = try {
            casa.sessioniPronte().aggiorna(conversazione.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ErroreNucleo.DispositivoInAttesa) {
            aspettaIlSi = true
            return
        } catch (e: Exception) {
            return
        }
        aspettaIlSi = false
        apertura = a.apertura
        senzaCronologia = a.senzaCronologia
        estranei = a.estranei
        daRiaccogliere = a.daRiaccogliere
        lettaFinoA = piuAvanti(lettaFinoA, a.lettaFinoA)
        if (!sfogliato) prima = a.prima
        val eraInFondo = inFondo()
        // Ciò che era nell'ultima pagina e non c'è più l'ha ritirato chi l'aveva scritto.
        val ritirati = ultimaPagina - a.pagina.toSet()
        val conosciuti = messaggi.mapTo(HashSet()) { it.id }
        messaggi = unisci(messaggi, a.nuovi, ritirati)
        ultimaPagina = a.pagina.toSet()
        if (risponde?.id in ritirati) risponde = null
        val arrivati = a.nuovi.count { it.id !in conosciuti && !it.mio }
        if (arrivati > 0 && caricata) {
            if (eraInFondo) elenco.animateScrollToItem(0) else nuoviSotto += arrivati
        }
    }

    // L'apertura, la prima pagina, poi un giro a ogni novità (e uno al minuto).
    LaunchedEffect(conversazione.id) {
        try {
            val sessioni = casa.sessioniPronte()
            apertura = sessioni.apriConversazione(conversazione.id)
            aspettaIlSi = false
            if (apertura == Apertura.PRONTA) {
                val pagina = sessioni.cronologia(conversazione.id, null)
                messaggi = unisci(messaggi, pagina.messaggi)
                prima = pagina.prima
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ErroreNucleo.DispositivoInAttesa) {
            // Non è un guasto: la mossa è su un altro dispositivo, e si dice.
            aspettaIlSi = true
        } catch (e: Exception) {
            errore = Frasi.t("messaggi.errore_avvio")
        }
        // Dove cominciano i non letti, e fin dove si sa già di aver letto.
        val altrui = messaggi.filter { !it.mio }
        if (nonLettiAllApertura > 0) {
            primoNonLetto = altrui.takeLast(nonLettiAllApertura).firstOrNull()?.id
        } else {
            segnata[0] = altrui.lastOrNull()?.creatoIl
        }
        caricata = true
        if (!primo.isNullOrBlank()) {
            val pronta = apertura == Apertura.PRONTA && !aspettaIlSi && !senzaCronologia &&
                estranei.isEmpty() && !conversazione.congelata
            if (pronta) casa.posta.invia(conversazione.id, primo.trim(), null) else testo = primo
            onPrimoMandato()
        }
        while (isActive) {
            giro()
            val attesa = if (aspettaIlSi || apertura != Apertura.PRONTA) 15_000L else 60_000L
            withTimeoutOrNull(attesa) { richieste.receive() }
        }
    }

    // L'attesa lunga dice che questa conversazione è cambiata.
    LaunchedEffect(conversazione.id) {
        casa.ascolto.cambiamenti.collect { c ->
            if (c.tutte || conversazione.id in c.conversazioni) richieste.trySend(Unit)
        }
    }

    // Ciò che è partito entra nella cronologia, con la stessa riga di quando partiva.
    LaunchedEffect(inUscita) {
        val mandati = inUscita.filter { it.mandato != null }
        if (mandati.isEmpty()) return@LaunchedEffect
        mandati.forEach { v -> chiaviLocali[v.mandato!!.id] = v.id }
        messaggi = unisci(messaggi, mandati.map { it.mandato!! })
        casa.posta.dimentica(mandati.map { it.id })
    }

    // Un invio non riuscito: forse la conversazione è cambiata, si rilegge.
    val falliti = inUscita.count { it.fallito }
    LaunchedEffect(falliti) { if (falliti > 0) richieste.trySend(Unit) }

    // All'apertura con dei non letti: la riga «non letti» in alto, se non ci stanno tutti.
    LaunchedEffect(caricata) {
        if (!caricata || primoNonLetto == null) return@LaunchedEffect
        val posto = righe.indexOfFirst { it is RigaDeiNonLetti }
        if (posto < 0) return@LaunchedEffect
        val indice = posto + primaDelleRighe
        snapshotFlow { elenco.layoutInfo.totalItemsCount }.first { it > indice }
        elenco.scrollToItem(indice)
        val alto = elenco.layoutInfo.viewportEndOffset - elenco.layoutInfo.viewportStartOffset
        val riga = elenco.layoutInfo.visibleItemsInfo.firstOrNull { it.index == indice }?.size ?: 0
        val margine = with(densita) { 56.dp.roundToPx() }
        // Indietro verso il fondo: la riga sale fin quasi in cima.
        elenco.scrollBy(-(alto - riga - margine).coerceAtLeast(0).toFloat())
    }

    // In fondo, i nuovi sono visti.
    LaunchedEffect(elenco) {
        snapshotFlow { elenco.firstVisibleItemIndex == 0 }.filter { it }.collect { nuoviSotto = 0 }
    }

    // Salendo verso la cima si carica la pagina prima, senza perdere il punto.
    LaunchedEffect(conversazione.id) {
        snapshotFlow {
            val disposizione = elenco.layoutInfo
            val ultimaVista = disposizione.visibleItemsInfo.lastOrNull()?.index ?: -1
            val puo = caricata && prima != null && apertura == Apertura.PRONTA
            if (puo && disposizione.totalItemsCount > 0 && ultimaVista >= disposizione.totalItemsCount - 5) {
                disposizione.totalItemsCount
            } else {
                -1
            }
        }.distinctUntilChanged().filter { it >= 0 }.collect {
            val cursore = prima
            if (cursore == null || caricoPrima || !caricata || apertura != Apertura.PRONTA) return@collect
            caricoPrima = true
            try {
                val pagina = casa.sessioniPronte().cronologia(conversazione.id, cursore)
                messaggi = unisci(messaggi, pagina.messaggi)
                prima = pagina.prima
                sfogliato = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Si riprova alla prossima salita.
            } finally {
                caricoPrima = false
            }
        }
    }

    // Il segno di lettura: quando l'ultimo messaggio degli altri è sullo schermo.
    LaunchedEffect(conversazione.id) {
        snapshotFlow {
            val bersaglio = messaggi.lastOrNull { !it.mio }
            if (bersaglio == null || !primoPiano || info || !caricata) {
                null
            } else {
                val chiave = chiaveDi(bersaglio)
                bersaglio.creatoIl.takeIf { elenco.layoutInfo.visibleItemsInfo.any { it.key == chiave } }
            }
        }.filterNotNull().distinctUntilChanged().collectLatest { finoA ->
            delay(400)
            val gia = segnata[0]
            if (gia != null && finoA <= gia) return@collectLatest
            try {
                casa.sessioniPronte().segnaLetta(conversazione.id, finoA)
                segnata[0] = finoA
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Il segno si ridà alla prossima occasione.
            }
        }
    }

    fun invia() {
        val daMandare = testo.trim()
        if (daMandare.isEmpty() || !inviabile) return
        casa.posta.invia(conversazione.id, daMandare, risponde?.id)
        testo = ""
        risponde = null
        errore = null
        vibra(vista, soglia = false)
        ambito.launch { elenco.scrollToItem(0) }
    }

    // Il ritiro: la voce esce dall'archivio della propria casa, e da qui.
    fun ritira(m: Messaggio) {
        errore = null
        ambito.launch {
            try {
                casa.sessioniPronte().ritira(conversazione.id, m.id)
                messaggi = messaggi.filter { it.id != m.id }
                ultimaPagina = ultimaPagina - m.id
                if (risponde?.id == m.id) risponde = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errore = Frasi.t("app_messaggi.ritira.errore")
            }
        }
    }

    fun vaiA(id: String) {
        val chiave = messaggi.firstOrNull { it.id == id }?.let { chiaveDi(it) } ?: return
        val posto = righe.indexOfFirst { it.chiave == chiave }
        if (posto < 0) return
        val indice = posto + primaDelleRighe
        ambito.launch {
            elenco.animateScrollToItem(indice)
            val alto = elenco.layoutInfo.viewportEndOffset - elenco.layoutInfo.viewportStartOffset
            elenco.animateScrollBy(-(alto / 3f))
            evidenziato = id
            delay(1_200)
            if (evidenziato == id) evidenziato = null
        }
    }

    // Le informazioni del gruppo stanno sopra la conversazione, che intanto resta viva.
    if (info) {
        BackHandler { info = false }
        InfoGruppo(
            casa,
            conversazione,
            io,
            onIndietro = { info = false },
            onCambiata = onCambiata,
            onUscita = {
                info = false
                onUscita()
            },
            modifier = modifier,
        )
        return
    }

    val nomeMostrato = nomeConversazione(conversazione, io)
    val apreInfo = conversazione.gruppo && apertura != Apertura.TOLTO
    val altroDiretto = altroMembro(conversazione, io)
    val sottotitolo = when {
        !collegato -> Frasi.t("app_chat.collegamento")
        conversazione.gruppo -> Frasi.t("app_chat.membri", mapOf("n" to "${conversazione.membri.size}"))
        else -> altroMembro(conversazione, io)?.let { a ->
            if (a.casa != io?.casa) "@${a.username} · ${nomeCasa(nomiCase, a.casa)}" else "@${a.username}"
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onIndietro) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = Frasi.t("messaggi.torna_elenco"))
                    }
                },
                title = {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(
                                enabled = apreInfo || altroDiretto != null,
                                onClickLabel = Frasi.t(if (apreInfo) "gruppi.membri.voce" else "messaggi.vedi_profilo"),
                                role = Role.Button,
                            ) {
                                if (apreInfo) {
                                    info = true
                                } else if (altroDiretto != null) {
                                    onApriPersona(Chi(altroDiretto.username, altroDiretto.casa.takeIf { it != io?.casa }))
                                }
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val altro = altroMembro(conversazione, io)
                        Avatar(nomeMostrato, altro?.let { chiaveColore(it.username, it.casa, io) } ?: conversazione.id, 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                nomeMostrato,
                                style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            sottotitolo?.let {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (collegato) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.tertiary
                                    },
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                },
            )
        },
        bottomBar = {
            Compositore(
                testo = testo,
                onTesto = { testo = it },
                segnaposto = segnaposto,
                scrivibile = scrivibile,
                inviabile = inviabile,
                risposta = risponde?.let {
                    Risposta(Frasi.t("messaggi.risposta_a", mapOf("nome" to autoreDi(it))), anteprima(it))
                },
                onAnnullaRisposta = { risponde = null },
                errore = errore,
                fuoco = fuoco,
                onInvia = { invia() },
            )
        },
    ) { margini ->
        Box(Modifier.padding(margini).fillMaxSize()) {
            LazyColumn(
                state = elenco,
                reverseLayout = true,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 8.dp),
            ) {
                blocco?.let { (titolo, spiegazione) ->
                    item(key = "blocco") { Riquadro(titolo, spiegazione) }
                }
                items(riaccogliere, key = { "riaccogli:" + it.id }) { persona ->
                    val chi = mapOf("nome" to persona.nome)
                    Riquadro(persona.nome, Frasi.t("messaggi.riaccogli.avviso", chi)) {
                        TextButton(onClick = {
                            ambito.launch {
                                try {
                                    casa.sessioniPronte().faiEntrare(conversazione.id, persona.id)
                                    daRiaccogliere = daRiaccogliere - persona.id
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    errore = Frasi.t("gruppi.entra.errore", chi)
                                }
                                richieste.trySend(Unit)
                            }
                        }) { Text(Frasi.t("messaggi.riaccogli.fai_rientrare")) }
                    }
                }
                items(righe, key = { it.chiave }, contentType = { it::class }) { riga ->
                    when (riga) {
                        is RigaGiorno -> SeparatoreGiorno(riga.giorno, orologio)
                        RigaDeiNonLetti -> RigaNonLetti()
                        is RigaMessaggio -> {
                            val m = riga.m
                            val evento = fraseEvento(m, conversazione)
                            if (evento != null) {
                                RigaEvento(evento)
                            } else {
                                Nuvoletta(
                                    m = m,
                                    consegna = riga.consegna,
                                    primo = riga.primo,
                                    ultimo = riga.ultimo,
                                    gruppo = conversazione.gruppo,
                                    autore = autoreDi(m),
                                    chiaveAutore = m.mittente?.let { chiaveColore(it, io) } ?: "",
                                    ora = orologio.ora(m.creatoIl),
                                    citazione = citazioneDi(m),
                                    evidenziata = evidenziato == m.id,
                                    puoRispondere = inviabile,
                                    puoRitirare = m.mio && apertura == Apertura.PRONTA,
                                    onRispondi = {
                                        risponde = m
                                        runCatching { fuoco.requestFocus() }
                                    },
                                    onRitira = { daRitirare = m },
                                    onCitazione = { vaiA(it) },
                                    onNonInviato = { nonPartito = riga.locale },
                                    cartolina = { CartolinaPost(casa, it, io?.casa, onApriPost) },
                                )
                            }
                        }
                    }
                }
                // In cima alla conversazione, quando non c'è niente di più vecchio:
                // chi può leggere questi messaggi.
                if (prima == null && apertura == Apertura.PRONTA && righe.isNotEmpty()) {
                    item(key = "cifrata") { RigaCifrata() }
                }
                if (caricoPrima) {
                    item(key = "carico-prima") {
                        Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                        }
                    }
                }
            }

            when {
                apertura == null && !aspettaIlSi && errore == null && messaggi.isEmpty() ->
                    Column(
                        Modifier.align(Alignment.Center).padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator()
                        Text(
                            Frasi.t("messaggi.apro"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                blocco == null && apertura == Apertura.PRONTA && righe.isEmpty() ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.align(Alignment.Center).padding(32.dp),
                    ) {
                        Text(
                            Frasi.t("messaggi.nessun_messaggio"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                        )
                    }
            }

            // Il tasto per tornare in fondo, con quanti messaggi nuovi ci sono sotto.
            val lontano by remember { derivedStateOf { elenco.firstVisibleItemIndex > 2 } }
            AnimatedVisibility(
                visible = lontano || nuoviSotto > 0,
                enter = scaleIn() + fadeIn(),
                exit = scaleOut() + fadeOut(),
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            ) {
                BadgedBox(
                    badge = {
                        if (nuoviSotto > 0) {
                            Badge(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ) { Text(if (nuoviSotto > 99) "99+" else "$nuoviSotto", fontWeight = FontWeight.Bold) }
                        }
                    },
                ) {
                    SmallFloatingActionButton(
                        onClick = {
                            ambito.launch {
                                if (elenco.firstVisibleItemIndex > 30) elenco.scrollToItem(0) else elenco.animateScrollToItem(0)
                            }
                        },
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ) {
                        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = Frasi.t("app_chat.in_fondo"))
                    }
                }
            }
        }
    }

    daRitirare?.let { m ->
        AlertDialog(
            onDismissRequest = { daRitirare = null },
            title = { Text(Frasi.t("app_messaggi.ritira.titolo")) },
            text = { Text(Frasi.t("app_messaggi.ritira.testo")) },
            confirmButton = {
                TextButton(
                    onClick = {
                        daRitirare = null
                        ritira(m)
                    },
                ) {
                    Text(Frasi.t("app_messaggi.ritira"), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { daRitirare = null }) { Text(Frasi.t("comune.annulla")) } },
        )
    }

    nonPartito?.let { v ->
        AlertDialog(
            onDismissRequest = { nonPartito = null },
            title = { Text(Frasi.t("app_chat.non_inviato")) },
            text = { Text(Frasi.t("messaggi.errore_invio")) },
            confirmButton = {
                TextButton(
                    onClick = {
                        nonPartito = null
                        casa.posta.riprova(v.id)
                    },
                ) { Text(Frasi.t("app_chat.riprova")) }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        nonPartito = null
                        casa.posta.scarta(v.id)
                    },
                ) { Text(Frasi.t("app_chat.scarta"), color = MaterialTheme.colorScheme.error) }
            },
        )
    }
}

@Composable
private fun Riquadro(titolo: String, testo: String?, azione: (@Composable () -> Unit)? = null) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(titolo, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            if (testo != null) {
                Text(testo, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            azione?.invoke()
        }
    }
}
