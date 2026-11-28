// La bacheca, nella lente in cui si sta (ADR 0018): la **Casa**, i post di chi
// vive qui (`feed=locale`), o la **Rete**, i post di chi segui qui e sulle
// altre Case (`feed=seguiti`), chiesti a ciascuna Casa e mostrati man mano che
// rispondono, come `Home.tsx` del web. Una Casa spenta rende il feed
// incompleto, non rotto: si dice quale parte manca.

package org.estia.app.schermate

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.estia.app.Casa
import org.estia.app.CasaMancante
import org.estia.app.Frasi
import org.estia.app.Modo
import org.estia.app.Post
import org.estia.app.bacheca
import org.estia.app.fontiBacheca
import org.estia.app.schermate.sociale.Chi
import org.estia.app.schermate.sociale.FoglioCommenti
import org.estia.app.schermate.sociale.IconeSociali
import org.estia.app.schermate.sociale.SchedaPost
import org.estia.app.schermate.sociale.Vuoto
import org.estia.app.schermate.sociale.nomeDiCasa

internal enum class StatoCarico { Carico, Pronto, Errore }

/** Dopo quanto, tornando sulla scheda, la bacheca si rilegge da sé. */
private const val RILETTURA_MS = 60_000L

/**
 * Ciò che la bacheca sa, tenuto da `Dentro` perché resti quando si cambia
 * scheda: i post visti per ogni lente (solo in memoria, mai su disco: ADR
 * 0018 decisione 2), dove si era arrivati a scorrere, la pagina dopo.
 */
class StatoBacheca {
    internal var post by mutableStateOf<List<Post>>(emptyList())
    internal var cursore by mutableStateOf<String?>(null)
    internal var mancanti by mutableStateOf<List<CasaMancante>>(emptyList())
    internal var stato by mutableStateOf(StatoCarico.Carico)
    internal var aggiorno by mutableStateOf(false)
    internal var altri by mutableStateOf(false)
    internal var lente: Modo? = null
    internal var lettaIl = 0L
    internal val memoria = HashMap<Modo, List<Post>>()
    val elenco = LazyListState()

    /** Un post appena scritto in questa lente va in cima senza aspettare. */
    fun inCima(nuovo: Post, modo: Modo) {
        val prima = memoria[modo].orEmpty().filter { it.id != nuovo.id }
        memoria[modo] = listOf(nuovo) + prima
        if (lente == modo) post = memoria[modo].orEmpty()
    }

    internal fun sostituisci(cambiato: Post) {
        post = post.map { if (it.id == cambiato.id) cambiato else it }
        lente?.let { memoria[it] = post }
    }

    internal fun togli(via: Post) {
        post = post.filter { it.id != via.id }
        lente?.let { memoria[it] = post }
    }
}

/** I più recenti in cima, ciascuno una volta sola. */
private fun unisci(a: Collection<Post>, b: Collection<Post>): List<Post> =
    (a + b).associateBy { it.id }.values.sortedByDescending { it.createdAt }

private suspend fun leggiCasa(casa: Casa, s: StatoBacheca) {
    val pagina = casa.bacheca(Modo.Casa.feed)
    s.memoria[Modo.Casa] = pagina.posts
    if (s.lente == Modo.Casa) {
        s.post = pagina.posts
        s.cursore = pagina.nextCursor
        s.mancanti = emptyList()
    }
}

/**
 * La rete: subito i post di rete di questa Casa, poi ciascuna Casa collegata
 * in parallelo. Ciò che arriva si mostra man mano; alla fine resta solo il
 * fresco, perché un post di una Casa che stavolta non ha risposto non si tiene
 * (`feed-memoria.ts` del web).
 */
private suspend fun leggiRete(casa: Casa, s: StatoBacheca) = coroutineScope {
    val raccolti = LinkedHashMap<String, Post>()
    val mancanti = ArrayList<CasaMancante>()
    val serratura = Mutex()
    var localeRiuscito = false
    val ricordati = s.memoria[Modo.Rete].orEmpty()

    suspend fun arrivati(posts: List<Post>, mancano: List<CasaMancante>) = serratura.withLock {
        for (p in posts) raccolti[p.id] = p
        for (m in mancano) if (mancanti.none { it.instanceKey == m.instanceKey }) mancanti += m
        if (s.lente == Modo.Rete) s.post = unisci(ricordati.filter { it.id !in raccolti }, raccolti.values)
    }

    val locale = async {
        runCatching { casa.bacheca(Modo.Rete.feed, source = "local") }
            .onSuccess {
                localeRiuscito = true
                if (s.lente == Modo.Rete) s.cursore = it.nextCursor
                arrivati(it.posts, it.mancanti)
            }
    }
    val fonti = runCatching { casa.fontiBacheca(Modo.Rete.feed) }.getOrNull()
    fonti?.remotes.orEmpty().map { remota ->
        async {
            try {
                val pagina = casa.bacheca(Modo.Rete.feed, instanceKey = remota.instanceKey)
                arrivati(pagina.posts, pagina.mancanti)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                arrivati(emptyList(), listOf(CasaMancante(remota.instanceKey, remota.istanza)))
            }
        }
    }.awaitAll()
    locale.await()
    if (!localeRiuscito && fonti == null) throw IllegalStateException("rete")
    val finali = raccolti.values.sortedByDescending { it.createdAt }
    s.memoria[Modo.Rete] = finali
    if (s.lente == Modo.Rete) {
        s.post = finali
        s.mancanti = mancanti
    }
}

private suspend fun leggi(casa: Casa, s: StatoBacheca, modo: Modo) {
    try {
        if (modo == Modo.Casa) leggiCasa(casa, s) else leggiRete(casa, s)
        if (s.lente == modo) {
            s.stato = StatoCarico.Pronto
            s.lettaIl = System.currentTimeMillis()
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (s.lente == modo) s.stato = StatoCarico.Errore
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Bacheca(
    casa: Casa,
    s: StatoBacheca,
    onCrea: () -> Unit,
    onApriPersona: (Chi) -> Unit,
    onCerca: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val modo by casa.modo.collectAsState()
    val istanza by casa.istanza.collectAsState()
    val ambito = rememberCoroutineScope()
    val barra = TopAppBarDefaults.enterAlwaysScrollBehavior()
    var commenti by remember { mutableStateOf<Post?>(null) }

    // Cambiare lente non svuota lo schermo: si vede ciò che si era visto, mentre arriva il nuovo.
    LaunchedEffect(modo) {
        val cambiata = s.lente != modo
        s.lente = modo
        if (cambiata) {
            s.post = s.memoria[modo].orEmpty()
            s.cursore = null
            s.mancanti = emptyList()
            s.stato = StatoCarico.Carico
            s.elenco.scrollToItem(0)
        }
        if (cambiata || System.currentTimeMillis() - s.lettaIl > RILETTURA_MS || s.stato == StatoCarico.Errore) {
            leggi(casa, s, modo)
        }
    }

    // La pagina dopo, quando mancano pochi post alla fine.
    LaunchedEffect(s) {
        snapshotFlow {
            val info = s.elenco.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 4
        }
            .distinctUntilChanged()
            .filter { it }
            .collect {
                val cursore = s.cursore ?: return@collect
                if (s.altri) return@collect
                val lente = s.lente ?: return@collect
                s.altri = true
                try {
                    val pagina = casa.bacheca(lente.feed, cursor = cursore)
                    if (s.lente == lente) {
                        s.post = unisci(s.post, pagina.posts)
                        s.memoria[lente] = s.post
                        s.cursore = pagina.nextCursor
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Si riprova scorrendo di nuovo.
                } finally {
                    s.altri = false
                }
            }
    }

    Scaffold(
        modifier = modifier.nestedScroll(barra.nestedScrollConnection),
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Text(
                            istanza?.name?.takeIf { it.isNotBlank() } ?: Frasi.t("nav.home"),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    scrollBehavior = barra,
                )
                SceltaLente(modo, casa::scegliModo, Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp))
            }
        },
    ) { margini ->
        PullToRefreshBox(
            isRefreshing = s.aggiorno,
            onRefresh = {
                ambito.launch {
                    s.aggiorno = true
                    leggi(casa, s, modo)
                    s.aggiorno = false
                }
            },
            modifier = Modifier.padding(margini).fillMaxSize(),
        ) {
            when {
                s.post.isEmpty() && s.stato == StatoCarico.Carico -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    CircularProgressIndicator()
                }
                s.post.isEmpty() && s.stato == StatoCarico.Errore -> Vuoto(
                    Frasi.t("feed.errore_lettura"),
                    Frasi.t("comune.istanza_irraggiungibile"),
                    azione = {
                        TextButton(onClick = { ambito.launch { s.stato = StatoCarico.Carico; leggi(casa, s, modo) } }) {
                            Text(Frasi.t("app_chat.riprova"))
                        }
                    },
                )
                s.post.isEmpty() && modo == Modo.Casa -> Vuoto(
                    Frasi.t("feed.vuoto.istanza.titolo"),
                    Frasi.t("feed.vuoto.istanza.testo", mapOf("crea" to Frasi.t("feed.vuoto.istanza.crea"))),
                    icona = Icons.Filled.Home,
                    azione = {
                        Button(onClick = onCrea, modifier = Modifier.padding(top = 8.dp)) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(Frasi.t("nav.crea"), modifier = Modifier.padding(start = 8.dp))
                        }
                    },
                )
                s.post.isEmpty() -> Vuoto(
                    Frasi.t("feed.vuoto.rete.titolo"),
                    Frasi.t("feed.vuoto.rete.testo", mapOf("qui" to Frasi.t("feed.vuoto.rete.qui"))),
                    icona = IconeSociali.Rete,
                    azione = {
                        Button(onClick = onCerca, modifier = Modifier.padding(top = 8.dp)) { Text(Frasi.t("nav.cerca")) }
                    },
                )
                else -> LazyColumn(state = s.elenco, modifier = Modifier.fillMaxSize()) {
                    if (s.mancanti.isNotEmpty()) {
                        item(key = "mancanti") { Mancanti(s.mancanti) }
                    }
                    items(s.post, key = { it.id }) { p ->
                        SchedaPost(
                            casa,
                            p,
                            onCambiato = s::sostituisci,
                            onEliminato = s::togli,
                            onCommenti = { commenti = it },
                            onApriPersona = onApriPersona,
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    }
                    if (s.cursore != null) {
                        item(key = "altri") {
                            Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) {
                                CircularProgressIndicator(Modifier.size(28.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    commenti?.let { aperto ->
        // Il post nel foglio segue quello nella lista, così il conto dei commenti resta giusto.
        val vivo = s.post.firstOrNull { it.id == aperto.id } ?: aperto
        FoglioCommenti(
            casa,
            vivo,
            onCambiato = s::sostituisci,
            onApriPersona = {
                commenti = null
                onApriPersona(it)
            },
            onChiudi = { commenti = null },
        )
    }
}

/** Casa o Rete: dentro questa Casa, o fuori verso chi segui. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SceltaLente(modo: Modo, onScegli: (Modo) -> Unit, modifier: Modifier = Modifier) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        Modo.entries.forEachIndexed { i, voce ->
            SegmentedButton(
                selected = modo == voce,
                onClick = { onScegli(voce) },
                shape = SegmentedButtonDefaults.itemShape(i, Modo.entries.size),
                icon = {
                    SegmentedButtonDefaults.Icon(active = modo == voce) {
                        Icon(
                            if (voce == Modo.Casa) Icons.Filled.Home else IconeSociali.Rete,
                            contentDescription = null,
                            modifier = Modifier.size(SegmentedButtonDefaults.IconSize),
                        )
                    }
                },
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            ) {
                Text(Frasi.t(if (voce == Modo.Casa) "modo.istanza" else "modo.rete"))
            }
        }
    }
}

@Composable
private fun Mancanti(mancanti: List<CasaMancante>) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Filled.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                if (mancanti.size == 1) {
                    Frasi.t("feed.mancanti.una", mapOf("casa" to nomeDiCasa(mancanti[0].istanza, mancanti[0].instanceKey)))
                } else {
                    Frasi.t("feed.mancanti.other", mapOf("n" to "${mancanti.size}"))
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
