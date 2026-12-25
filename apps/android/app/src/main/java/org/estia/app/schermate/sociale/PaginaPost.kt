// Il post aperto, come in Threads: in alto il post a tutta larghezza, poi le
// risposte, ognuna con sotto le prime che le rispondono, rientrate e legate da
// una linea; in fondo il campo «Rispondi a…» sempre pronto.
//
// Un tocco su una risposta apre la stessa pagina su quella risposta: sopra, in
// fila, ciò a cui risponde; sotto, le sue. Così una discussione lunga si segue
// un passo alla volta, e tornando indietro si è dove si era.

package org.estia.app.schermate.sociale

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.estia.app.Casa
import org.estia.app.Commento
import org.estia.app.Frasi
import org.estia.app.Modo
import org.estia.app.Post
import org.estia.app.aspetto.Segni
import org.estia.app.commenta
import org.estia.app.commentiDi
import org.estia.app.cuore
import org.estia.app.eliminaCommento
import org.estia.app.postDaId
import org.estia.app.schermate.struttura.Bollino
import org.estia.app.schermate.struttura.TastoIndietro

/** Il limite di un commento, come `COMMENT_MAX_LENGTH`. */
private const val COMMENTO_MASSIMO = 2000

/** Quante risposte a una risposta si vedono prima di «Vedi altre». */
private const val PRIME_SOTTO = 2

/** Chi risponde a chi: si calcola una volta ogni volta che le risposte cambiano. */
internal class Albero(commenti: List<Commento>) {
    val perId: Map<String, Commento> = commenti.associateBy { it.id }

    // Le risposte il cui padre non è arrivato contano come prime.
    private val figli: Map<String?, List<Commento>> = commenti
        .groupBy { c -> c.parentId?.takeIf { it in perId } }
        .mapValues { (_, f) -> f.sortedBy { it.createdAt } }

    fun sotto(id: String?): List<Commento> = figli[id].orEmpty()

    fun discendenti(id: String): List<Commento> {
        val tutti = ArrayList<Commento>()
        val visti = hashSetOf(id)
        val daVedere = ArrayDeque(sotto(id))
        while (daVedere.isNotEmpty()) {
            val c = daVedere.removeFirst()
            if (!visti.add(c.id)) continue
            tutti += c
            daVedere += sotto(c.id)
        }
        return tutti
    }

    /** Dal più lontano al più vicino: ciò a cui `id` risponde. */
    fun antenati(id: String): List<Commento> {
        val fila = ArrayDeque<Commento>()
        val visti = hashSetOf(id)
        var padre = perId[id]?.parentId
        while (padre != null && visti.add(padre)) {
            val c = perId[padre] ?: break
            fila.addFirst(c)
            padre = c.parentId
        }
        return fila
    }
}

private enum class Ordine(val frase: String) {
    Evidenza("app_ui.risposte.evidenza"),
    Recenti("app_ui.risposte.recenti");

    // A parità di cuori resta la più vecchia davanti: si legge in fila.
    fun metti(prime: List<Commento>): List<Commento> =
        if (this == Evidenza) prime.sortedByDescending { it.likeCount } else prime.reversed()
}

/** Una riga della pagina, con la chiave che la ritrova quando ci si deve scorrere. */
private sealed interface Voce {
    val chiave: String

    data class Testa(val linea: Boolean) : Voce {
        override val chiave get() = "post"
    }

    data class Risposta(val c: Commento, val forma: Forma, val linea: Boolean) : Voce {
        override val chiave get() = c.id
    }

    data class Altre(val c: Commento, val quante: Int) : Voce {
        override val chiave get() = "altre/${c.id}"
    }

    data class Riga(override val chiave: String) : Voce
    data object Scelta : Voce {
        override val chiave get() = "ordine"
    }

    data object Stato : Voce {
        override val chiave get() = "stato"
    }
}

/** Piena sotto il post, rientrata sotto un'altra risposta, aperta quando la pagina è sua. */
private sealed interface Forma {
    data object Piena : Forma
    data class Rientrata(val continua: Boolean) : Forma
    data object Aperta : Forma
}

private fun voci(albero: Albero, fuoco: String?, ordine: Ordine, mie: Set<String>): List<Voce> = buildList {
    val questa = fuoco?.let { albero.perId[it] }
    add(Voce.Testa(linea = questa != null))
    if (questa != null) {
        albero.antenati(questa.id).forEach { add(Voce.Risposta(it, Forma.Piena, linea = true)) }
        add(Voce.Risposta(questa, Forma.Aperta, linea = false))
    }
    add(Voce.Riga("riga/testa"))
    val prime = ordine.metti(albero.sotto(questa?.id))
    if (prime.size > 1) {
        add(Voce.Scelta)
        add(Voce.Riga("riga/ordine"))
    }
    add(Voce.Stato)
    for (c in prime) {
        // Una risposta, le prime che le rispondono, e quante ne restano. Quelle
        // scritte da qui si vedono sempre.
        val tutte = albero.discendenti(c.id)
        val davanti = albero.sotto(c.id).take(PRIME_SOTTO)
        val inVista = davanti + tutte.filter { d -> d.id in mie && davanti.none { it.id == d.id } }
        val altre = tutte.size - inVista.size
        add(Voce.Risposta(c, Forma.Piena, linea = tutte.isNotEmpty()))
        inVista.forEachIndexed { i, r ->
            add(Voce.Risposta(r, Forma.Rientrata(continua = altre > 0 || i < inVista.lastIndex), linea = false))
        }
        if (altre > 0) add(Voce.Altre(c, altre))
        add(Voce.Riga("riga/${c.id}"))
    }
}

/**
 * La pagina di un post. `iniziale` è il post come lo conosce chi l'ha aperto;
 * senza, si legge dalla Casa con il suo id. Con `fuoco` si apre su quella
 * risposta.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PaginaPost(
    casa: Casa,
    id: String,
    fuoco: String?,
    scriviSubito: Boolean,
    onIndietro: () -> Unit,
    onApriPost: (PostAperto) -> Unit,
    onApriPersona: (Chi) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sociale = LocalSociale.current
    val ambito = rememberCoroutineScope()
    val vista = LocalView.current
    val messaFuoco = LocalFocusManager.current
    val io by casa.utente.collectAsState()
    val post = sociale.post[id]
    val commenti = sociale.commenti[id]
    var nonTrovato by remember(id) { mutableStateOf(false) }
    var carico by remember { mutableStateOf(true) }
    var aggiorno by remember { mutableStateOf(false) }
    var errore by remember { mutableStateOf<String?>(null) }
    var testo by rememberSaveable { mutableStateOf("") }
    var rispondiA by rememberSaveable { mutableStateOf<String?>(null) }
    var invio by remember { mutableStateOf(false) }
    var ordine by rememberSaveable { mutableStateOf(Ordine.Evidenza) }
    var mie by remember { mutableStateOf(emptySet<String>()) }
    // Quella appena scritta: la pagina ci scorre, e per un attimo si vede qual è.
    var appena by remember { mutableStateOf<String?>(null) }
    // Ciò a cui si comincia a rispondere: salita la tastiera, deve restare
    // intero sopra il campo.
    var sopraIlCampo by remember { mutableStateOf<String?>(null) }
    var daEliminare by remember { mutableStateOf<Commento?>(null) }
    var condiviso by remember { mutableStateOf<DaCondividere?>(null) }
    var scritto by rememberSaveable { mutableStateOf(false) }
    val campo = remember { FocusRequester() }
    val indietro by rememberUpdatedState(onIndietro)

    val albero = remember(commenti) { Albero(commenti.orEmpty()) }
    val righe = remember(albero, ordine, mie, fuoco) { voci(albero, fuoco, ordine, mie) }
    // Aperta su una risposta, parte da lei: ciò a cui risponde sta appena sopra.
    val elenco = rememberLazyListState(
        remember { if (fuoco == null) 0 else righe.indexOfFirst { it.chiave == fuoco }.coerceAtLeast(0) },
    )

    fun annuncia(p: Post, nuovi: List<Commento>) {
        NovitaPost.manda(NovitaPost.Commenti(p.id, nuovi))
        val vive = nuovi.count { !it.deleted }
        if (p.commentCount != vive) NovitaPost.manda(NovitaPost.Cambiato(p.copy(commentCount = vive)))
    }

    suspend fun carica() {
        carico = true
        try {
            val p = sociale.post[id] ?: casa.postDaId(id).also { sociale.post[id] = it }
            val nuovi = casa.commentiDi(p)
            errore = null
            annuncia(sociale.post[id] ?: p, nuovi)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (sociale.post[id] == null) nonTrovato = true else errore = Frasi.t("post.errore_commenti")
        } finally {
            carico = false
        }
    }

    fun rispondi(a: Commento?) {
        rispondiA = a?.id?.takeIf { it != fuoco }
        sopraIlCampo = a?.id ?: "post"
        campo.requestFocus()
    }

    LaunchedEffect(id) { carica() }
    // Da una notifica le risposte arrivano dopo: ci si va appena ci sono.
    val giaLette = remember { commenti != null }
    LaunchedEffect(commenti != null) {
        if (giaLette || fuoco == null || commenti == null || elenco.firstVisibleItemIndex > 0) return@LaunchedEffect
        righe.indexOfFirst { it.chiave == fuoco }.takeIf { it > 0 }?.let { elenco.scrollToItem(it) }
    }
    LaunchedEffect(Unit) {
        if (!scriviSubito || scritto) return@LaunchedEffect
        scritto = true
        // La tastiera sale quando la pagina è arrivata, non mentre entra.
        delay(350)
        sopraIlCampo = fuoco ?: "post"
        runCatching { campo.requestFocus() }
    }
    LaunchedEffect(id) {
        NovitaPost.canale.collect { if (it is NovitaPost.Eliminato && it.id == id) indietro() }
    }
    LaunchedEffect(sopraIlCampo) {
        val quale = sopraIlCampo ?: return@LaunchedEffect
        delay(350)
        elenco.finoA(righe.indexOfFirst { it.chiave == quale }, inFondo = true)
        sopraIlCampo = null
    }
    LaunchedEffect(appena) {
        val quale = appena ?: return@LaunchedEffect
        delay(120)
        elenco.finoA(righe.indexOfFirst { it.chiave == quale }, inFondo = false)
        delay(1_600)
        appena = null
    }

    fun cuore(p: Post, c: Commento) {
        val si = !c.liked
        vista.tocco(si)
        fun metti(acceso: Boolean, quanti: Int) {
            val ora = sociale.commenti[p.id].orEmpty()
            NovitaPost.manda(
                NovitaPost.Commenti(p.id, ora.map { if (it.id == c.id) it.copy(liked = acceso, likeCount = quanti) else it }),
            )
        }
        metti(si, (c.likeCount + if (si) 1 else -1).coerceAtLeast(0))
        casa.viewModelScope.launch {
            try {
                val esito = casa.cuore(c, si)
                metti(esito.liked, esito.likeCount)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                metti(c.liked, c.likeCount)
            }
        }
    }

    fun invia(p: Post) {
        val corpo = testo.trim()
        if (corpo.isEmpty() || invio) return
        invio = true
        errore = null
        ambito.launch {
            try {
                val nuovo = casa.commenta(p, corpo, rispondiA ?: fuoco?.takeIf { it in albero.perId })
                mie = mie + nuovo.id
                testo = ""
                rispondiA = null
                messaFuoco.clearFocus()
                annuncia(sociale.post[id] ?: p, sociale.commenti[id].orEmpty() + nuovo)
                appena = nuovo.id
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Il testo resta nel campo: si riprova senza riscriverlo.
                errore = Frasi.t("comune.non_ha_funzionato")
            } finally {
                invio = false
            }
        }
    }

    fun elimina(c: Commento) {
        ambito.launch {
            try {
                casa.eliminaCommento(c.id)
                carica()
                if (c.id == fuoco) indietro()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errore = Frasi.t("comune.non_ha_funzionato")
            }
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                navigationIcon = { TastoIndietro(onIndietro) },
                title = { if (post != null) ChiLegge(casa, post) else Text(Frasi.t("app_ui.post")) },
            )
        },
        bottomBar = {
            if (post != null) {
                val padre = albero.perId[rispondiA ?: fuoco]
                CampoRisposta(
                    testo = testo,
                    onTesto = { if (it.length <= COMMENTO_MASSIMO) testo = it },
                    segnaposto = (padre?.author ?: post.author).let { chi ->
                        if (chi.username == io?.username && post.remoto == null) {
                            Frasi.t("commento.rispondi_a_te")
                        } else {
                            Frasi.t("commento.rispondi_a", mapOf("nome" to chi.displayName))
                        }
                    },
                    rispostaA = rispondiA?.let { albero.perId[it]?.author?.displayName },
                    onAnnulla = { rispondiA = null },
                    invio = invio,
                    errore = errore.takeIf { testo.isNotEmpty() },
                    campo = campo,
                    volto = { io?.let { Volto(it.displayName, it.username, 28.dp, foto = it.avatarId) } },
                    onInvia = { invia(post) },
                )
            }
        },
    ) { margini ->
        if (post == null) {
            Box(Modifier.padding(margini).fillMaxSize(), Alignment.Center) {
                if (nonTrovato) Vuoto(Frasi.t("app_ui.post.non_trovato")) else CircularProgressIndicator()
            }
            return@Scaffold
        }
        PullToRefreshBox(
            isRefreshing = aggiorno,
            onRefresh = {
                ambito.launch {
                    aggiorno = true
                    carica()
                    aggiorno = false
                }
            },
            modifier = Modifier.padding(margini).fillMaxSize(),
        ) {
            LazyColumn(state = elenco, modifier = Modifier.fillMaxSize()) {
                items(righe.size, key = { righe[it].chiave }, contentType = { righe[it]::class }) { i ->
                    when (val voce = righe[i]) {
                        is Voce.Testa -> SchedaPost(
                            casa,
                            post,
                            onApriPost = onApriPost,
                            onApriPersona = onApriPersona,
                            aperto = !voce.linea,
                            onRispondi = { rispondi(null) },
                            linea = voce.linea,
                        )
                        is Voce.Risposta -> RigaRisposta(
                            voce.c,
                            voce.forma,
                            voce.linea,
                            evidenziata = voce.c.id == appena,
                            // L'ha scritta chi ha scritto il post.
                            autore = voce.c.author.username == post.author.username,
                            // Il post è di questa Casa: chi risponde ci abita, e i cuori arrivano.
                            diCasa = post.remoto == null,
                            quante = albero.sotto(voce.c.id).count { !it.deleted },
                            onApri = { onApriPost(PostAperto(post, voce.c.id, commenti)) },
                            onPersona = { onApriPersona(Chi(voce.c.author.username)) },
                            onRispondi = { rispondi(voce.c) },
                            onCuore = { cuore(post, voce.c) },
                            onCondividi = { condiviso = DaCondividere(post, voce.c) },
                            onElimina = { daEliminare = voce.c },
                        )
                        is Voce.Altre -> VediAltre(voce.quante) { onApriPost(PostAperto(post, voce.c.id, commenti)) }
                        is Voce.Riga -> HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        Voce.Scelta -> SceltaOrdine(ordine) { ordine = it }
                        Voce.Stato -> StatoRisposte(
                            vuoto = albero.sotto(fuoco?.takeIf { it in albero.perId }).isEmpty(),
                            carico = carico && commenti == null && post.commentCount > 0,
                            errore = errore.takeIf { testo.isEmpty() },
                            onRiprova = { ambito.launch { carica() } },
                        )
                    }
                }
            }
        }
    }

    condiviso?.let { FoglioCondividi(casa, it) { condiviso = null } }
    daEliminare?.let { c ->
        ChiediElimina(Frasi.t("commento.elimina.titolo"), Frasi.t("commento.elimina.testo"), onNo = { daEliminare = null }) {
            daEliminare = null
            elimina(c)
        }
    }
}

/**
 * Porta in vista la riga `indice` muovendosi il meno possibile: con `inFondo`
 * la appoggia sopra il campo, altrimenti la mette verso il centro.
 */
private suspend fun LazyListState.finoA(indice: Int, inFondo: Boolean) {
    if (indice < 0) return
    if (layoutInfo.visibleItemsInfo.none { it.index == indice }) scrollToItem(indice)
    val riga = layoutInfo.visibleItemsInfo.firstOrNull { it.index == indice } ?: return
    val alto = layoutInfo.viewportSize.height
    val dove = if (inFondo) alto - riga.size else (alto - riga.size) / 2
    // Un post più alto dello schermo si vede dal fondo, dove si risponde.
    val passo = (riga.offset - dove).toFloat()
    if (inFondo && passo < 0 && riga.offset >= 0) return
    animateScrollBy(passo)
}

private suspend fun LazyListState.animateScrollBy(passo: Float) {
    scroll {
        var fatto = 0f
        androidx.compose.animation.core.animate(0f, passo, animationSpec = tween(260)) { v, _ -> fatto += scrollBy(v - fatto) }
    }
}

/** Sotto «Post», chi lo può leggere. */
@Composable
private fun ChiLegge(casa: Casa, post: Post) {
    val inCasa = post.remoto == null && post.scope == "local"
    Column(Modifier.semantics(mergeDescendants = true) {}) {
        Text(Frasi.t("app_ui.post"), style = MaterialTheme.typography.titleLarge, maxLines = 1)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Bollino(if (inCasa) Modo.Casa else Modo.Rete, 14.dp)
            Text(
                if (inCasa) Frasi.t("app_ui.solo_casa", mapOf("casa" to nomeDiQuesta(casa))) else Frasi.t("app_ui.in_rete"),
                style = Filo.conto,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun StatoRisposte(vuoto: Boolean, carico: Boolean, errore: String?, onRiprova: () -> Unit) {
    when {
        errore != null -> Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(errore, style = Filo.carattere, color = MaterialTheme.colorScheme.error)
            TextButton(onClick = onRiprova) { Text(Frasi.t("app_chat.riprova")) }
        }
        vuoto && carico -> Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp)) }
        vuoto -> Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) {
            Text(Frasi.t("app_ui.risposte.nessuna"), style = Filo.carattere, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SceltaOrdine(ordine: Ordine, onScegli: (Ordine) -> Unit) {
    var aperto by remember { mutableStateOf(false) }
    Box(Modifier.padding(start = Filo.margine - 8.dp)) {
        Row(
            Modifier
                .clip(CircleShape)
                .clickable(role = Role.DropdownList, onClickLabel = Frasi.t("app_ui.risposte.ordine")) { aperto = true }
                .semantics { stateDescription = Frasi.t("app_ui.risposte.ordine") }
                .defaultMinSize(minHeight = 48.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(Frasi.t(ordine.frase), style = Filo.nome)
            Icon(Segni.Giu, contentDescription = null, modifier = Modifier.size(14.dp))
        }
        DropdownMenu(expanded = aperto, onDismissRequest = { aperto = false }, shape = RoundedCornerShape(16.dp)) {
            Ordine.entries.forEach { o ->
                DropdownMenuItem(
                    text = { Text(Frasi.t(o.frase), style = MaterialTheme.typography.bodyLarge) },
                    trailingIcon = { if (o == ordine) Icon(Segni.Fatto, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = {
                        aperto = false
                        onScegli(o)
                    },
                )
            }
        }
    }
}

@Composable
private fun VediAltre(quante: Int, onClick: () -> Unit) {
    val bordo = MaterialTheme.colorScheme.outline
    Box(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .gomitoFilo(bordo, 22.dp, continua = false)
            .defaultMinSize(minHeight = 44.dp)
            .padding(start = Filo.testo),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(Frasi.n("app_ui.risposte.altre", quante), style = Filo.carattere, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Una risposta. È la stessa riga del post, nelle sue tre forme. */
@Composable
private fun RigaRisposta(
    c: Commento,
    forma: Forma,
    linea: Boolean,
    evidenziata: Boolean,
    autore: Boolean,
    diCasa: Boolean,
    quante: Int,
    onApri: () -> Unit,
    onPersona: () -> Unit,
    onRispondi: () -> Unit,
    onCuore: () -> Unit,
    onCondividi: () -> Unit,
    onElimina: () -> Unit,
) {
    val rientrata = forma is Forma.Rientrata
    val aperta = forma == Forma.Aperta
    val bordo = MaterialTheme.colorScheme.outline
    val luce by animateColorAsState(
        if (evidenziata) MaterialTheme.colorScheme.surfaceContainer else Color.Transparent,
        tween(500),
        label = "appena scritta",
    )
    val segno = when {
        forma is Forma.Rientrata -> Modifier.gomitoFilo(bordo, 8.dp + Filo.avatarPiccolo / 2, forma.continua)
        linea -> Modifier.lineaFilo(bordo)
        else -> Modifier
    }
    // Dove cominciano il testo e i pulsanti.
    val rientro = when {
        aperta -> Filo.margine
        rientrata -> Filo.testoPiccolo
        else -> Filo.testo
    }
    Column(
        Modifier
            .fillMaxWidth()
            .background(luce)
            .then(segno)
            .then(if (aperta) Modifier else Modifier.clickable(onClick = onApri))
            .padding(top = if (rientrata) 8.dp else Filo.sopra, bottom = if (rientrata) 0.dp else 4.dp),
    ) {
        Row(
            Modifier.padding(start = if (rientrata) Filo.testo else Filo.margine, end = Filo.margine),
            horizontalArrangement = Arrangement.spacedBy(if (rientrata) 10.dp else Filo.spazio),
            verticalAlignment = if (aperta) Alignment.CenterVertically else Alignment.Top,
        ) {
            Volto(
                c.author.displayName,
                c.author.username,
                if (rientrata) Filo.avatarPiccolo else Filo.avatar,
                Modifier
                    .padding(top = if (forma == Forma.Piena) Filo.scarto else 0.dp)
                    .clip(CircleShape)
                    .then(if (diCasa) Modifier.clickable(onClick = onPersona) else Modifier)
                    .clearAndSetSemantics {},
                foto = c.author.avatarId,
            )
            Column(Modifier.weight(1f)) {
                IntestazioneFilo(
                    c.author.displayName,
                    c.createdAt,
                    onPersona = if (diCasa) onPersona else null,
                    autore = autore,
                    menu = if (c.deleted) null else ({ MenuRisposta(c, diCasa, onElimina) }),
                )
                if (!aperta) TestoRisposta(c, aperta = false, Modifier.padding(top = 2.dp))
            }
        }
        if (aperta) TestoRisposta(c, aperta = true, Modifier.padding(horizontal = Filo.margine).padding(top = 10.dp))
        if (c.deleted) {
            Vuotino(8.dp)
        } else {
            AzioniFilo(
                cuore = if (diCasa) c.liked else null,
                cuori = c.likeCount,
                risposte = quante,
                onCuore = onCuore,
                onRispondi = onRispondi,
                onCondividi = onCondividi,
                modifier = Modifier.padding(start = rientro - 8.dp),
            )
        }
    }
}

@Composable
private fun TestoRisposta(c: Commento, aperta: Boolean, modifier: Modifier) {
    val tenue = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (c.deleted) {
            Text(Frasi.t("commento.eliminato"), style = Filo.carattere, fontStyle = FontStyle.Italic, color = tenue)
            return@Column
        }
        if (c.hidden) {
            Text(Frasi.t(if (c.body.isEmpty()) "commento.nascosto.vuoto" else "commento.nascosto.visibile"), style = Filo.conto, color = tenue)
        }
        if (c.body.isNotEmpty()) {
            if (aperta) SelectionContainer { Text(collegamentiVivi(c.body), style = Filo.carattere) } else Text(c.body, style = Filo.carattere)
        }
    }
}

@Composable
private fun MenuRisposta(c: Commento, diCasa: Boolean, onElimina: () -> Unit) {
    val appunti = LocalClipboardManager.current
    PuntiniFilo(Frasi.t("commento.altre_azioni.etichetta", mapOf("nome" to c.author.displayName))) { chiudi ->
        DataMenu(c.createdAt)
        if (c.body.isNotEmpty()) {
            VoceMenu(Frasi.t("app_ui.copia"), Segni.Copia) {
                chiudi()
                appunti.setText(AnnotatedString(c.body))
            }
        }
        if (c.canDelete && diCasa) {
            VoceMenu(Frasi.t("comune.elimina"), Segni.Cestino, pericolo = true) {
                chiudi()
                onElimina()
            }
        }
    }
}

/** «Rispondi a…» in fondo alla pagina, sopra la tastiera. */
@Composable
private fun CampoRisposta(
    testo: String,
    onTesto: (String) -> Unit,
    segnaposto: String,
    rispostaA: String?,
    onAnnulla: () -> Unit,
    invio: Boolean,
    errore: String?,
    campo: FocusRequester,
    volto: @Composable () -> Unit,
    onInvia: () -> Unit,
) {
    val tenue = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).navigationBarsPadding().imePadding()) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        errore?.let {
            Text(it, style = Filo.conto, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        }
        Column(
            Modifier
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(24.dp)),
        ) {
            AnimatedVisibility(rispostaA != null) {
                Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        Frasi.t("commento.risposta_a", mapOf("nome" to rispostaA.orEmpty())),
                        style = Filo.conto,
                        color = tenue,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onAnnulla, modifier = Modifier.size(44.dp, 36.dp)) {
                        Icon(Segni.Chiudi, contentDescription = Frasi.t("comune.annulla"), tint = tenue, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Row(Modifier.padding(start = 10.dp, end = 6.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.padding(bottom = 10.dp)) { volto() }
                Box(Modifier.weight(1f).defaultMinSize(minHeight = 48.dp), Alignment.CenterStart) {
                    if (testo.isEmpty()) {
                        Text(segnaposto, style = MaterialTheme.typography.bodyLarge, color = tenue, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    BasicTextField(
                        value = testo,
                        onValueChange = onTesto,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        maxLines = 6,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp)
                            .focusRequester(campo)
                            .semantics { contentDescription = segnaposto },
                    )
                }
                // Il pulsante c'è quando c'è qualcosa da mandare.
                AnimatedVisibility(testo.isNotBlank(), enter = fadeIn() + scaleIn(initialScale = 0.6f), exit = fadeOut() + scaleOut(targetScale = 0.6f)) {
                    IconButton(onClick = onInvia, enabled = !invio, modifier = Modifier.size(48.dp)) {
                        Box(Modifier.size(36.dp).background(MaterialTheme.colorScheme.primary, CircleShape), Alignment.Center) {
                            if (invio) {
                                CircularProgressIndicator(Modifier.size(18.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                            } else {
                                Icon(
                                    Segni.Su,
                                    contentDescription = Frasi.t("comune.invia"),
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
