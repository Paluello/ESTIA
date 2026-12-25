// La bacheca: i post della Casa (`feed=locale`) o della Rete, cioè di chi
// segui qui e sulle altre Case (`feed=seguiti`, ADR 0018). Le due lenti non si
// sovrappongono: un post sta in una o nell'altra. Stanno una accanto all'altra
// e si sfogliano col dito; tornando si è dove si era.
//
// In Rete ogni Casa risponde per conto suo, come fa il web: i post arrivano man
// mano, e chi non risponde si dice per nome invece di sparire.

package org.estia.app.schermate

import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import org.estia.app.Casa
import org.estia.app.CasaMancante
import org.estia.app.Frasi
import org.estia.app.Modo
import org.estia.app.PaginaBacheca
import org.estia.app.Post
import org.estia.app.aspetto.Freccetta
import org.estia.app.aspetto.Parole
import org.estia.app.aspetto.Pavimento
import org.estia.app.aspetto.Piastrella
import org.estia.app.aspetto.PulsanteLargo
import org.estia.app.aspetto.Segni
import org.estia.app.aspetto.TitoloSezione
import org.estia.app.bacheca
import org.estia.app.fontiBacheca
import org.estia.app.mioProfilo
import org.estia.app.schermate.sociale.Chi
import org.estia.app.schermate.sociale.Filo
import org.estia.app.schermate.sociale.NovitaPost
import org.estia.app.schermate.sociale.PostAperto
import org.estia.app.schermate.sociale.SchedaPost
import org.estia.app.schermate.sociale.Volto
import org.estia.app.schermate.sociale.nomeDiCasa
import org.estia.app.schermate.sociale.nomeDiQuesta
import org.estia.app.schermate.struttura.InterruttoreLente
import org.estia.app.schermate.struttura.Pagine

internal enum class StatoCarico { Carico, Pronto, Errore }

/** Dopo quanto, tornando sulla scheda, la bacheca si rilegge da sé. */
private const val RILETTURA_MS = 60_000L

/**
 * Oltre questo la bacheca smette di girare e lo dice: meglio «non riesco a
 * leggere, riprova» di una rotella che non finisce mai.
 */
private const val TETTO_LETTURA_MS = 45_000L

/**
 * I post di una lente, tenuti da `Dentro` perché restino quando si cambia
 * scheda: solo in memoria, mai su disco (ADR 0018, decisione 2).
 */
internal class StatoBacheca(val lente: Modo) {
    var post by mutableStateOf<List<Post>>(emptyList())
        private set
    var stato by mutableStateOf(StatoCarico.Carico)
        private set
    var mancanti by mutableStateOf<List<CasaMancante>>(emptyList())
        private set
    var cursore by mutableStateOf<String?>(null)
        private set
    var altriInArrivo by mutableStateOf(false)
        private set
    val elenco = LazyListState()
    private var corsa: Deferred<Unit>? = null
    private var letta = 0L

    /** Tornando sulla bacheca si rilegge solo se è passato un po'. */
    suspend fun caricaSeServe(casa: Casa) {
        if (stato == StatoCarico.Pronto && System.currentTimeMillis() - letta < RILETTURA_MS) return
        carica(casa)
    }

    /**
     * La lettura non dipende da chi l'ha chiesta: cambiando scheda o lente a
     * metà va avanti, e chi la chiede di nuovo aspetta quella.
     */
    suspend fun carica(casa: Casa) {
        val gia = corsa?.takeIf { it.isActive }
        (gia ?: casa.viewModelScope.async { leggi(casa) }.also { corsa = it }).await()
    }

    private suspend fun leggi(casa: Casa) {
        // Con dei post già a schermo si rilegge senza svuotare la pagina.
        if (post.isEmpty()) stato = StatoCarico.Carico
        // Se all'avvio la Casa non aveva risposto, il suo nome si richiede ora.
        if (casa.istanza.value == null) casa.aggiornaIstanza()
        stato = try {
            withTimeout(TETTO_LETTURA_MS) { if (lente == Modo.Casa) leggiCasa(casa) else leggiRete(casa) }
            letta = System.currentTimeMillis()
            StatoCarico.Pronto
        } catch (e: TimeoutCancellationException) {
            casa.annota("bacheca", IllegalStateException("la Casa non ha risposto in ${TETTO_LETTURA_MS / 1000} s"))
            StatoCarico.Errore
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            casa.annota("bacheca", e)
            StatoCarico.Errore
        }
    }

    private suspend fun leggiCasa(casa: Casa) {
        val pagina = casa.bacheca(lente.feed)
        post = pagina.posts
        cursore = pagina.nextCursor
        mancanti = emptyList()
    }

    /**
     * La propria Casa e ogni Casa collegata, insieme; la prima volta ciascuna
     * aggiunge i suoi post appena li ha. Rileggendo, invece, l'elenco si cambia
     * una volta sola alla fine: altrimenti i post sparirebbero e tornerebbero
     * uno a uno.
     */
    private suspend fun leggiRete(casa: Casa) = coroutineScope {
        val raccolti = HashMap<String, Post>()
        val mancano = ArrayList<CasaMancante>()
        val serratura = Mutex()
        val primaVolta = post.isEmpty()
        var localeRiuscito = false
        var errori = 0
        var dopo: String? = null

        suspend fun arrivata(da: CasaMancante?, leggi: suspend () -> PaginaBacheca) {
            val esito = try {
                Result.success(leggi())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            serratura.withLock {
                esito.onSuccess { pagina ->
                    pagina.posts.associateByTo(raccolti) { it.id }
                    if (da == null) {
                        localeRiuscito = true
                        dopo = pagina.nextCursor
                    }
                    pagina.mancanti.filterTo(mancano) { m -> mancano.none { it.instanceKey == m.instanceKey } }
                }.onFailure {
                    errori++
                    if (da != null && mancano.none { it.instanceKey == da.instanceKey }) mancano += da
                }
                if (primaVolta) {
                    post = ordina(raccolti.values)
                    mancanti = mancano.toList()
                }
            }
        }

        val qui = launch { arrivata(null) { casa.bacheca(lente.feed, source = "local") } }
        val fonti = try {
            casa.fontiBacheca(lente.feed).remotes
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
        fonti.map { f ->
            launch { arrivata(CasaMancante(f.instanceKey, f.istanza)) { casa.bacheca(lente.feed, instanceKey = f.instanceKey) } }
        }.forEach { it.join() }
        qui.join()
        if (!localeRiuscito && raccolti.isEmpty() && errori > 0) throw IllegalStateException("la Rete non risponde")
        post = ordina(raccolti.values)
        cursore = dopo
        mancanti = mancano.toList()
    }

    private fun ordina(tutti: Collection<Post>) = tutti.sortedByDescending { it.createdAt }

    /** La pagina dopo. Se non arriva, si riprova scorrendo di nuovo. */
    suspend fun ancora(casa: Casa) {
        val da = cursore ?: return
        if (altriInArrivo) return
        altriInArrivo = true
        try {
            val pagina = casa.bacheca(lente.feed, cursor = da)
            post = ordina((post + pagina.posts).associateBy { it.id }.values)
            cursore = pagina.nextCursor
            mancanti = (mancanti + pagina.mancanti).distinctBy { it.instanceKey }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            casa.annota("bacheca, altri post", e)
        } finally {
            altriInArrivo = false
        }
    }

    /** Il cuore messo o la risposta scritta nel post aperto si ritrovano qui. */
    fun ascolta(novita: NovitaPost) {
        when (novita) {
            is NovitaPost.Cambiato -> post = post.map { if (it.id == novita.post.id) novita.post else it }
            is NovitaPost.Eliminato -> post = post.filter { it.id != novita.id }
            is NovitaPost.Commenti -> {}
        }
    }

    /** Un post appena scritto da qui va in cima, e la pagina ci torna. */
    fun accogli(nuovo: Post, ambito: CoroutineScope) {
        post = listOf(nuovo) + post.filter { it.id != nuovo.id }
        ambito.launch { elenco.scrollToItem(0) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Bacheca(
    casa: Casa,
    inCasa: StatoBacheca,
    inRete: StatoBacheca,
    onScrivi: () -> Unit,
    onApriPersona: (Chi) -> Unit,
    onApriPost: (PostAperto) -> Unit,
    onPagina: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val modo by casa.modo.collectAsState()
    val pagine = rememberPagerState(initialPage = modo.ordinal) { Modo.entries.size }
    // Comanda la lente, che possono cambiare anche il profilo o un post
    // pubblicato altrove; solo mentre si sfoglia è il dito a comandare lei.
    var colDito by remember { mutableStateOf(false) }

    // Prima quella che si guarda, poi l'altra: passando di là è già pronta.
    LaunchedEffect(modo) {
        val (questa, altra) = if (modo == Modo.Casa) inCasa to inRete else inRete to inCasa
        questa.caricaSeServe(casa)
        altra.caricaSeServe(casa)
    }
    LaunchedEffect(modo) {
        if (!colDito) pagine.animateScrollToPage(modo.ordinal, animationSpec = tween(300))
    }
    LaunchedEffect(pagine) {
        pagine.interactionSource.interactions.collect { if (it is DragInteraction.Start) colDito = true }
    }
    LaunchedEffect(pagine) {
        snapshotFlow { pagine.currentPage to pagine.isScrollInProgress }.collect { (pagina, simuove) ->
            if (!colDito) return@collect
            casa.scegliModo(Modo.entries[pagina])
            if (!simuove) colDito = false
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    InterruttoreLente(
                        modo,
                        onScegli = {
                            colDito = false
                            casa.scegliModo(it)
                        },
                        modifier = Modifier.width(196.dp),
                    )
                },
                actions = {
                    IconButton(onClick = { onPagina(Pagine.CERCA) }) {
                        Icon(Segni.Cerca, contentDescription = Frasi.t("nav.cerca"))
                    }
                },
            )
        },
    ) { margini ->
        HorizontalPager(
            state = pagine,
            modifier = Modifier.padding(margini).fillMaxSize(),
            // Restano vive tutte e due.
            beyondViewportPageCount = 1,
            key = { it },
        ) { i ->
            ColonnaBacheca(casa, if (Modo.entries[i] == Modo.Casa) inCasa else inRete, onScrivi, onApriPersona, onApriPost, onPagina)
        }
    }
}

/** I post di una lente, dall'ultimo arrivato fino alla fine. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ColonnaBacheca(
    casa: Casa,
    s: StatoBacheca,
    onScrivi: () -> Unit,
    onApriPersona: (Chi) -> Unit,
    onApriPost: (PostAperto) -> Unit,
    onPagina: (String) -> Unit,
) {
    val ambito = rememberCoroutineScope()
    var aggiorno by remember { mutableStateOf(false) }
    val istanza by casa.istanza.collectAsState()
    // La pagina dopo, quando mancano pochi post alla fine.
    LaunchedEffect(s) {
        snapshotFlow {
            val info = s.elenco.layoutInfo
            s.post.isNotEmpty() && s.cursore != null && (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 4
        }.distinctUntilChanged().filter { it }.collect { s.ancora(casa) }
    }
    PullToRefreshBox(
        isRefreshing = aggiorno,
        onRefresh = {
            ambito.launch {
                aggiorno = true
                s.carica(casa)
                aggiorno = false
            }
        },
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(state = s.elenco, modifier = Modifier.fillMaxSize()) {
            item(key = "casa") { RigaCasa(casa, s.lente) { onPagina(if (s.lente == Modo.Casa) Pagine.CASA else Pagine.CASE_VICINE) } }
            item(key = "scrivi") { RigaScrivi(casa, s.lente, onScrivi) }
            if (s.post.isEmpty()) {
                item(key = "vuoto") { SenzaPost(casa, s, onScrivi, onPagina) }
            } else {
                if (s.stato == StatoCarico.Errore) {
                    item(key = "errore") {
                        Text(
                            Frasi.t("feed.errore_lettura"),
                            style = Filo.carattere,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                }
                items(s.post, key = { it.id }, contentType = { "post" }) { p ->
                    SchedaPost(casa, p, onApriPost = onApriPost, onApriPersona = onApriPersona)
                    Riga()
                }
                if (s.altriInArrivo || s.cursore != null) {
                    item(key = "altri") {
                        Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp)) }
                    }
                } else if (s.stato == StatoCarico.Pronto) {
                    item(key = "fine") { Fine(casa, s) }
                }
            }
            val chiave = istanza?.publicKey
            if (s.lente == Modo.Casa && chiave != null && s.stato == StatoCarico.Pronto && s.cursore == null) {
                item(key = "pavimento") { Pavimento(chiave, Modifier.fillMaxWidth().height(if (s.post.isEmpty()) 260.dp else 195.dp)) }
            }
        }
    }
}

@Composable
private fun Riga() = HorizontalDivider(color = MaterialTheme.colorScheme.outline)

/** In fondo la bacheca finisce, e lo dice: in Rete anche chi non ha risposto, per nome. */
@Composable
private fun Fine(casa: Casa, s: StatoBacheca) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 34.dp, bottom = 30.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        TitoloSezione(Frasi.t("feed.fine.titolo"))
        Text(testoFine(casa, s), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun testoFine(casa: Casa, s: StatoBacheca): String {
    if (s.lente == Modo.Casa) return Frasi.t("feed.fine.casa", mapOf("casa" to nomeDiQuesta(casa)))
    val nomi = s.mancanti.map { nomeDiCasa(it.istanza, it.instanceKey) }
    return when (nomi.size) {
        0 -> Frasi.t("feed.fine.rete")
        1 -> Frasi.t("feed.fine.manca", mapOf("casa" to nomi[0]))
        else -> Frasi.t("feed.fine.mancano", mapOf("case" to nomi.joinToString(", ")))
    }
}

/** Quando non ci sono post: si carica, non si è riusciti, o non c'è davvero niente. */
@Composable
private fun SenzaPost(casa: Casa, s: StatoBacheca, onScrivi: () -> Unit, onPagina: (String) -> Unit) {
    val ambito = rememberCoroutineScope()
    if (s.stato == StatoCarico.Carico) {
        Box(Modifier.fillMaxWidth().padding(top = 120.dp), Alignment.Center) { CircularProgressIndicator() }
        return
    }
    // Chi si fa trovare solo dalla sua Casa non vede le altre: la Rete vuota lo spiega.
    var fuoriDallaRete by remember { mutableStateOf(false) }
    if (s.lente == Modo.Rete) {
        LaunchedEffect(Unit) {
            runCatching { casa.mioProfilo() }.onSuccess { fuoriDallaRete = it.presence == "non_presente" }
        }
    }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 34.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        when {
            s.stato == StatoCarico.Errore -> {
                Parole(Frasi.t("feed.errore_lettura"), Frasi.t("comune.non_ha_funzionato"))
                PulsanteLargo(Frasi.t("app_chat.riprova"), { ambito.launch { s.carica(casa) } }, tenue = true)
            }
            s.lente == Modo.Casa -> {
                Parole(Frasi.t("feed.vuoto.istanza.titolo"), Frasi.t("feed.vuoto.casa.testo"))
                PulsanteLargo(Frasi.t("feed.vuoto.istanza.crea"), onScrivi)
            }
            fuoriDallaRete -> {
                Parole(Frasi.t("app_ui.rete.spenta.titolo"), Frasi.t("app_ui.rete.spenta.testo"))
                PulsanteLargo(Frasi.t("app_ui.chi_ti_trova"), { onPagina(Pagine.PRESENZA) })
            }
            else -> {
                Parole(
                    Frasi.t("feed.vuoto.rete.titolo"),
                    if (s.mancanti.isEmpty()) Frasi.t("feed.vuoto.rete_app.testo") else testoFine(casa, s),
                )
                PulsanteLargo(Frasi.t("nav.cerca"), { onPagina(Pagine.CERCA) })
            }
        }
    }
}

/**
 * La prima riga della bacheca: di chi è, e dove si va toccandola. In Casa il
 * suo nome e quante persone ci abitano, in Rete le Case vicine.
 */
@Composable
private fun RigaCasa(casa: Casa, lente: Modo, onClick: () -> Unit) {
    val istanza by casa.istanza.collectAsState()
    val tenue = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = 48.dp)
            .padding(horizontal = Filo.margine),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (lente == Modo.Rete) {
            Icon(Segni.Globo, contentDescription = null, tint = tenue, modifier = Modifier.size(24.dp).padding(2.dp))
            Text(Frasi.t("app_ui.rete.persone"), style = Filo.nome, color = tenue, modifier = Modifier.weight(1f, fill = false))
        } else {
            val chiave = istanza?.publicKey
            if (chiave != null) {
                Piastrella(chiave, lato = 24.dp)
            } else {
                Icon(Segni.Casa, contentDescription = null, tint = tenue, modifier = Modifier.size(24.dp))
            }
            Text(
                nomeDiQuesta(casa),
                style = Filo.nome,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            istanza?.memberCount?.takeIf { it > 0 }?.let {
                Text(Frasi.n("app_ui.persone", it), style = Filo.nome, color = tenue, maxLines = 1)
            }
        }
        Freccetta()
    }
    Riga()
}

/**
 * La riga per scrivere in cima ai post, come in Threads: apre il foglio di
 * Scrivi, già sulla bacheca che si sta guardando.
 */
@Composable
private fun RigaScrivi(casa: Casa, lente: Modo, onScrivi: () -> Unit) {
    val io by casa.utente.collectAsState()
    val chi = io ?: return
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onScrivi)
            .padding(horizontal = Filo.margine, vertical = Filo.sopra),
        horizontalArrangement = Arrangement.spacedBy(Filo.spazio),
    ) {
        Volto(chi.displayName, chi.username, Filo.avatar, foto = chi.avatarId)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(chi.displayName, style = Filo.nome, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (lente == Modo.Casa) Frasi.t("insegna.scrivi") else Frasi.t("app_ui.invito_a_scrivere.rete"),
                style = Filo.carattere,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Riga()
}
