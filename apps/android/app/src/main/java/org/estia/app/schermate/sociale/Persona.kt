// Il profilo di una persona, come lo vede chi lo apre, nella forma dell'app
// iPhone: il nome grande e la foto, la sua Casa che si apre, e sotto due mucchi
// separati: ciò che sta in Casa e ciò che va in Rete, con una riga che dice chi
// lo legge. Le foto si guardano anche a griglia, tre per riga. Di chi abita
// un'altra Casa si vede solo la Rete (ADR 0023).
//
// Non c'è un conteggio dei post, ed è voluto: i post si dividono fra Casa e
// Rete, e un numero solo mentirebbe su tutte e due.

package org.estia.app.schermate.sociale

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.estia.app.Casa
import org.estia.app.Frasi
import org.estia.app.Modo
import org.estia.app.PaginaPersona
import org.estia.app.Post
import org.estia.app.Relazioni
import org.estia.app.Seguace
import org.estia.app.Variante
import org.estia.app.accettaSeguace
import org.estia.app.aspetto.Freccetta
import org.estia.app.aspetto.Lenti
import org.estia.app.aspetto.Piastrella
import org.estia.app.aspetto.PulsanteLargo
import org.estia.app.aspetto.Segni
import org.estia.app.aspetto.TitoloSezione
import org.estia.app.mioProfilo
import org.estia.app.percorsoImmagine
import org.estia.app.persona
import org.estia.app.postDi
import org.estia.app.relazioni
import org.estia.app.schermate.chat.Destinatario
import org.estia.app.schermate.struttura.Bollino
import org.estia.app.schermate.struttura.InterruttoreLente
import org.estia.app.schermate.struttura.Pagine
import org.estia.app.schermate.struttura.TastoIndietro
import org.estia.app.segui
import org.estia.app.smettiDiSeguire
import org.estia.app.togliSeguace

private fun follower(n: Int) = Frasi.n("profilo.follower", n)

private fun seguiti(n: Int) = Frasi.n("profilo.seguiti", n)

private enum class Vista(val frase: String) { Post("app_ios.profilo.post"), Foto("app_ios.profilo.foto") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SchermataPersona(
    casa: Casa,
    chi: Chi,
    /** Senza, è la radice della scheda Profilo: lì sta l'ingranaggio. */
    onIndietro: (() -> Unit)?,
    onPagina: (String) -> Unit,
    onApriPersona: (Chi) -> Unit,
    onApriPost: (PostAperto) -> Unit,
    onScrivi: () -> Unit,
    modifier: Modifier = Modifier,
    /** Cambia quando il proprio profilo è stato modificato, per rileggerlo. */
    versione: Int = 0,
) {
    val sociale = LocalSociale.current
    val lente by casa.modo.collectAsState()
    val istanza by casa.istanza.collectAsState()
    val remota = chi.instanceKey
    // Il mucchio che si guarda: di chi abita altrove c'è solo la Rete.
    val modo = if (remota != null) Modo.Rete else lente
    var persona by remember(chi) { mutableStateOf<PaginaPersona?>(null) }
    // I post dell'altro mucchio non restano sotto il titolo sbagliato.
    var post by remember(chi, modo) { mutableStateOf<List<Post>>(emptyList()) }
    var cursore by remember(chi, modo) { mutableStateOf<String?>(null) }
    var mancante by remember(chi) { mutableStateOf<String?>(null) }
    var carico by remember(chi, modo) { mutableStateOf(true) }
    var aggiorno by remember { mutableStateOf(false) }
    var lavoro by remember { mutableStateOf<String?>(null) }
    var elencoAperto by remember { mutableStateOf<Int?>(null) }
    var vista by rememberSaveable { mutableStateOf(Vista.Post) }
    /** Solo sul proprio: se chi chiede di seguirti entra subito. */
    var aperto by remember { mutableStateOf<Boolean?>(null) }
    val altri = remember { Mutex() }
    val ambito = rememberCoroutineScope()
    val lista = rememberLazyListState()
    val tu = persona?.relazione == "sei_tu"

    suspend fun carica() {
        carico = true
        try {
            coroutineScope {
                launch { sociale.caricaRelazioni(casa) }
                val p = async {
                    try {
                        casa.persona(chi.username, remota)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null
                    }
                }
                // I post possono mancare (profilo privato) anche se la persona c'è.
                val pagina = try {
                    casa.postDi(chi.username, remota, modo.feed)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
                persona = p.await() ?: persona
                post = pagina?.posts.orEmpty()
                cursore = pagina?.nextCursor
                mancante = pagina?.mancanti?.firstOrNull()?.let { nomeDiCasa(it.istanza, it.instanceKey) }
                if (persona?.relazione == "sei_tu") runCatching { casa.mioProfilo() }.onSuccess { aperto = it.openFollows }
            }
        } finally {
            carico = false
        }
    }

    suspend fun ancora() = altri.withLock {
        val da = cursore ?: return@withLock
        try {
            val pagina = casa.postDi(chi.username, remota, modo.feed, da)
            post = (post + pagina.posts).distinctBy { it.id }
            cursore = pagina.nextCursor
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            sociale.avvisa(Frasi.t("profilo.errore_altri"))
        }
    }

    LaunchedEffect(chi, modo, versione) { carica() }
    LaunchedEffect(Unit) {
        NovitaPost.canale.collect { n ->
            when (n) {
                is NovitaPost.Cambiato -> post = post.map { if (it.id == n.post.id) n.post else it }
                is NovitaPost.Eliminato -> post = post.filter { it.id != n.id }
                is NovitaPost.Commenti -> {}
            }
        }
    }
    LaunchedEffect(lista, modo) {
        snapshotFlow {
            val info = lista.layoutInfo
            cursore != null && post.isNotEmpty() && (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 3
        }.distinctUntilChanged().filter { it }.collect { ancora() }
    }
    // Nella griglia i post di solo testo non si vedono: si continua a leggere
    // finché le foto riempiono lo schermo, o finché i post finiscono.
    val foto = remember(post) { post.filter { it.images.isNotEmpty() } }
    LaunchedEffect(vista, post.size, cursore) {
        if (vista == Vista.Foto && foto.size < 18 && cursore != null) ancora()
    }

    fun agisci(nome: String, detto: String?, azione: suspend () -> Unit) {
        if (lavoro != null) return
        lavoro = nome
        ambito.launch {
            try {
                azione()
                carica()
                if (detto != null) sociale.avvisa(detto)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                sociale.avvisa(Frasi.t("comune.non_ha_funzionato"))
            } finally {
                lavoro = null
            }
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                navigationIcon = { if (onIndietro != null) TastoIndietro(onIndietro) },
                // Il nome sta già grande nella pagina.
                title = {},
                actions = {
                    if (onIndietro == null) {
                        IconButton(onClick = { onPagina(Pagine.IMPOSTAZIONI) }) {
                            Icon(Segni.Ingranaggio, contentDescription = Frasi.t("nav.impostazioni"))
                        }
                    }
                },
            )
        },
    ) { margini ->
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
            val p = persona
            if (p == null) {
                if (carico) {
                    Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                } else {
                    Vuoto(
                        Frasi.t("profilo.errore"),
                        if (remota != null) Frasi.t("profilo.errore.remoto") else "",
                        azione = { TextButton(onClick = { ambito.launch { carica() } }) { Text(Frasi.t("app_chat.riprova")) } },
                    )
                }
                return@PullToRefreshBox
            }
            LazyColumn(state = lista, modifier = Modifier.fillMaxSize()) {
                item(key = "testa") {
                    Testa(
                        casa,
                        chi,
                        p,
                        chiuso = tu && aperto == false,
                        lavoro = lavoro,
                        onPagina = onPagina,
                        onElenco = { elencoAperto = it },
                        onScriviLe = {
                            sociale.scriviA = Destinatario(chi.username, remota, p.displayName, p.avatarId.takeIf { remota == null })
                        },
                        onSegui = { agisci("segui", Frasi.t("profilo.richiesta_mandata")) { casa.segui(remota ?: "locale", chi.username) } },
                        onLettura = { agisci("lettura", Frasi.t("profilo.lettura_attivata")) { casa.segui(remota ?: "locale", chi.username) } },
                        onSmetti = {
                            agisci("smetti", Frasi.t("profilo.non_la_segui")) {
                                if (sociale.relazioni == null) sociale.caricaRelazioni(casa)
                                val riga = sociale.relazioni?.following
                                    ?.firstOrNull { it.username == chi.username && it.instanceKey == (remota ?: "locale") }
                                if (riga != null) casa.smettiDiSeguire(riga.id)
                            }
                        },
                        onStretta = { ambito.launch { carica() } },
                    )
                }
                // Chi chiede di seguirti: si decide da qui, come sul web.
                val inAttesa = if (tu) sociale.relazioni?.followers?.filter { it.state == "in_attesa" }.orEmpty() else emptyList()
                if (inAttesa.isNotEmpty()) {
                    item(key = "chiedono") {
                        Chiedono(inAttesa, lavoro) { r, si ->
                            if (si) {
                                agisci("accetta:${r.id}", Frasi.t("profilo.ora_ti_segue", mapOf("utente" to r.username))) { casa.accettaSeguace(r.id) }
                            } else {
                                agisci("rifiuta:${r.id}", Frasi.t("profilo.richiesta_rifiutata")) { casa.togliSeguace(r.id) }
                            }
                        }
                    }
                }
                mancante?.let { m ->
                    item(key = "mancante") {
                        Text(
                            Frasi.t("profilo.mancante", mapOf("casa" to m)),
                            style = Filo.carattere,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = Filo.margine, vertical = 10.dp),
                        )
                    }
                }
                item(key = "schede") {
                    Schede(
                        remota != null,
                        modo,
                        casa::scegliModo,
                        chiLegge(casa, istanza?.memberCount ?: 0, p, remota != null, modo, tu),
                        vista,
                    ) { vista = it }
                }
                when {
                    post.isEmpty() && carico -> item(key = "carico") {
                        Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { CircularProgressIndicator() }
                    }
                    post.isEmpty() -> if (mancante == null) item(key = "vuoto") { NienteDaLeggere(p, remota != null, modo, tu, onScrivi) }
                    vista == Vista.Post -> items(post, key = { it.id }, contentType = { "post" }) { x ->
                        SchedaPost(casa, x, onApriPost = onApriPost, onApriPersona = { if (it != chi) onApriPersona(it) })
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    }
                    else -> {
                        if (foto.isEmpty() && cursore == null) {
                            item(key = "nessuna foto") {
                                Text(
                                    Frasi.t("app_ui.nessuna_foto"),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = Filo.margine, vertical = 24.dp),
                                )
                            }
                        }
                        items(foto.chunked(3), key = { "foto/${it.first().id}" }, contentType = { "foto" }) { fila -> FilaFoto(casa, fila, onApriPost) }
                    }
                }
                if (post.isNotEmpty() && cursore != null) {
                    item(key = "altri") {
                        Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp)) }
                    }
                }
            }
        }
    }

    elencoAperto?.let { scheda ->
        Elenco(
            sociale.relazioni,
            scheda,
            onChiudi = { elencoAperto = null },
            onApri = {
                elencoAperto = null
                onApriPersona(it)
            },
        )
    }
}

/** Ci si può scrivere: la mano è stretta, o si abita la stessa Casa (ADR 0053). */
private fun siPuoScrivere(p: PaginaPersona) = p.relazione != "sei_tu" && p.stretta?.let { it.stato == "stretta" || it.base } == true

@Composable
private fun Testa(
    casa: Casa,
    chi: Chi,
    p: PaginaPersona,
    chiuso: Boolean,
    lavoro: String?,
    onPagina: (String) -> Unit,
    onElenco: (Int) -> Unit,
    onScriviLe: () -> Unit,
    onSegui: () -> Unit,
    onLettura: () -> Unit,
    onSmetti: () -> Unit,
    onStretta: () -> Unit,
) {
    val tu = p.relazione == "sei_tu"
    val tenue = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().padding(horizontal = Filo.margine), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    p.displayName,
                    style = MaterialTheme.typography.headlineLarge.copy(fontSize = 31.sp, lineHeight = 36.sp, letterSpacing = (-0.5).sp),
                    modifier = Modifier.semantics { heading() },
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("@${p.username}", style = MaterialTheme.typography.bodyLarge, color = tenue, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (chiuso) Icon(Icons.Filled.Lock, Frasi.t("app_ui.profilo.chiuso"), Modifier.size(14.dp), tint = tenue)
                }
            }
            Volto(p.displayName, p.username, 84.dp, foto = p.avatarId)
        }
        RigaCasa(casa, p, onPagina)
        if (p.bio.isNotBlank()) Text(p.bio, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, lineHeight = 25.sp))
        if (p.remoto == null) {
            // Gli elenchi si aprono solo sul proprio profilo.
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Conto(p.followerCount, Frasi.n(if (tu) "app_ui.ti_seguono" else "app_ui.la_seguono", p.followerCount), if (tu) ({ onElenco(0) }) else null)
                Conto(p.followingCount, Frasi.t(if (tu) "app_ui.ne_segui" else "app_ui.ne_segue"), if (tu) ({ onElenco(1) }) else null)
            }
        }
        if (!tu) p.stretta?.let { BloccoStretta(casa, chi, p, it, onStretta) }
        val libero = lavoro == null
        if (siPuoScrivere(p)) {
            // Uno solo dei due è scuro: finché non la si segue, è «Segui».
            PulsanteLargo(Frasi.t("profilo.invia_messaggio"), onScriviLe, icona = Segni.Aereo, tenue = p.relazione == "nessuna", acceso = libero)
        }
        when (p.relazione) {
            "sei_tu" -> PulsanteLargo(Frasi.t("profilo.modifica"), { onPagina(Pagine.MODIFICA) }, tenue = true)
            "seguito" -> {
                if (p.remoto != null && p.leggibile == false) {
                    PulsanteLargo(Frasi.t(if (lavoro == "lettura") "profilo.attivo_lettura" else "profilo.attiva_lettura"), onLettura, acceso = libero)
                }
                PulsanteLargo(Frasi.t(if (lavoro == "smetti") "profilo.smetto_breve" else "profilo.smetti"), onSmetti, tenue = true, acceso = libero)
            }
            "in_attesa" -> PulsanteLargo(Frasi.t("profilo.richiesta_in_attesa"), {}, acceso = false)
            else -> PulsanteLargo(Frasi.t(if (lavoro == "segui") "profilo.mando_richiesta" else "profilo.segui"), onSegui, acceso = libero)
        }
    }
}

/** La Casa da cui viene la persona: si apre, la propria come le altre. */
@Composable
private fun RigaCasa(casa: Casa, p: PaginaPersona, onPagina: (String) -> Unit) {
    val istanza by casa.istanza.collectAsState()
    val r = p.remoto
    val nome = if (r != null) nomeDiCasa(r.istanza, r.instanceKey) else nomeDiQuesta(casa)
    Row(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button) { onPagina(if (r != null) Pagine.vicina(r.instanceKey, nome) else Pagine.CASA) }
            .defaultMinSize(minHeight = 48.dp)
            .padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        (r?.instanceKey ?: istanza?.publicKey)?.let { Piastrella(it, lato = 26.dp) }
        Text(nome, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Freccetta()
    }
}

@Composable
private fun Conto(n: Int, etichetta: String, onClick: (() -> Unit)?) {
    Box(
        Modifier.then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier).defaultMinSize(minHeight = 44.dp),
        Alignment.CenterStart,
    ) {
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("$n ") }
                append(etichetta)
            },
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
        )
    }
}

/** Chi vuole seguirti, sul tuo profilo: si accetta o si rifiuta da qui. */
@Composable
private fun Chiedono(chi: List<Seguace>, lavoro: String?, onDecidi: (Seguace, Boolean) -> Unit) {
    Column(
        Modifier
            .padding(start = Filo.margine, end = Filo.margine, top = 14.dp)
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(Frasi.t("profilo.vogliono_seguirti"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        chi.forEach { r ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Volto(r.username, r.username, 36.dp)
                    Column {
                        Text("@${r.username}", style = Filo.nome)
                        Text(
                            if (r.instanceKey == "locale") {
                                Frasi.t("profilo.da_questa_istanza")
                            } else {
                                Frasi.t("profilo.da_altra_istanza", mapOf("chiave" to r.instanceKey.take(16)))
                            },
                            style = Filo.conto,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                        )
                    }
                }
                DueScelte(
                    si = Frasi.t(if (lavoro == "accetta:${r.id}") "profilo.accetto" else "profilo.accetta"),
                    no = Frasi.t(if (lavoro == "rifiuta:${r.id}") "profilo.rifiuto" else "profilo.rifiuta"),
                    accese = lavoro == null,
                ) { onDecidi(r, it) }
            }
        }
    }
}

/** Sì e no, piccoli e accanto: nelle notifiche e sul proprio profilo. */
@Composable
internal fun DueScelte(si: String, no: String, accese: Boolean, onScelta: (Boolean) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { onScelta(true) }, enabled = accese) { Text(si, fontWeight = FontWeight.Bold) }
        FilledTonalButton(onClick = { onScelta(false) }, enabled = accese) { Text(no, fontWeight = FontWeight.Bold) }
    }
}

/** Chi può leggere il mucchio che si sta guardando. */
private fun chiLegge(casa: Casa, quanti: Int, p: PaginaPersona, remota: Boolean, modo: Modo, tu: Boolean): String {
    val nome = mapOf("nome" to p.displayName)
    val qui = mapOf("casa" to nomeDiQuesta(casa))
    return when {
        remota -> Frasi.t("app_ui.legge.fuori", nome)
        modo == Modo.Casa && tu -> Frasi.n("app_ui.legge.casa_mia", quanti, qui)
        modo == Modo.Casa -> Frasi.t("app_ui.legge.casa", qui)
        tu -> Frasi.t("app_ui.legge.rete_mia")
        else -> Frasi.t("app_ui.legge.rete", nome)
    }
}

/**
 * L'interruttore Casa | Rete con sotto chi legge, e poi le due schede a tutta
 * larghezza, come in Threads: i post, o le sole foto. La riga sotto quella
 * accesa ha il colore del mucchio che si guarda.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Schede(remota: Boolean, modo: Modo, onModo: (Modo) -> Unit, chiLegge: String, vista: Vista, onVista: (Vista) -> Unit) {
    Column(Modifier.padding(top = 20.dp)) {
        Column(Modifier.padding(horizontal = Filo.margine), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (remota) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Bollino(Modo.Rete, 24.dp)
                    TitoloSezione(Frasi.t("app_ui.rete"))
                }
            } else {
                InterruttoreLente(modo, onModo, Modifier.fillMaxWidth())
            }
            Text(chiLegge, style = Filo.conto, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        PrimaryTabRow(
            selectedTabIndex = vista.ordinal,
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
            indicator = {
                TabRowDefaults.PrimaryIndicator(
                    Modifier.tabIndicatorOffset(vista.ordinal, matchContentSize = false),
                    width = Dp.Unspecified,
                    height = 2.dp,
                    color = Lenti.pieno(modo),
                )
            },
            divider = { HorizontalDivider(color = MaterialTheme.colorScheme.outline) },
            modifier = Modifier.padding(top = 8.dp),
        ) {
            Vista.entries.forEach { v ->
                Tab(
                    selected = vista == v,
                    onClick = { onVista(v) },
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    text = { Text(Frasi.t(v.frase), style = Filo.nome) },
                )
            }
        }
    }
}

/** Una fila della griglia: tre quadrati da bordo a bordo. Un tocco apre il post. */
@Composable
private fun FilaFoto(casa: Casa, fila: List<Post>, onApriPost: (PostAperto) -> Unit) {
    val lato = latoMiniatura()
    Row(Modifier.fillMaxWidth().padding(bottom = 2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        fila.forEach { p ->
            Box(Modifier.weight(1f).aspectRatio(1f).clickable(role = Role.Button) { onApriPost(PostAperto(p)) }) {
                ImmagineCasa(
                    casa,
                    percorsoImmagine(p.images[0].id, Variante.Miniatura, p.remoto, p.author.username),
                    lato,
                    descrizioneDi(p.images[0], p),
                    Modifier.fillMaxSize(),
                )
                if (p.images.size > 1) {
                    Icon(
                        IconeSociali.Griglia,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.align(Alignment.TopEnd).padding(7.dp).size(16.dp),
                    )
                }
            }
        }
        repeat(3 - fila.size) { Spacer(Modifier.weight(1f)) }
    }
}

/** Perché non ci sono post: non sempre vuol dire che non ne ha scritti. */
@Composable
private fun NienteDaLeggere(p: PaginaPersona, remota: Boolean, modo: Modo, tu: Boolean, onScrivi: () -> Unit) {
    val chiuso = p.relazione == "nessuna" && p.pubblico != true
    val titolo = when {
        tu && modo == Modo.Rete -> "profilo.vuoto.tu_rete"
        !tu && chiuso -> "profilo.vuoto.chiedi"
        remota && p.leggibile == false -> "profilo.vuoto.lettura_non_attiva"
        modo == Modo.Casa -> "profilo.vuoto.non_ha_scritto"
        else -> "profilo.vuoto.niente"
    }
    val testo = when {
        tu -> null
        remota && p.leggibile == false && !chiuso -> "profilo.vuoto.prova_mancante"
        chiuso -> if (remota) "profilo.vuoto.privato_remoto" else "profilo.vuoto.privato_locale"
        else -> null
    }
    Column(Modifier.padding(horizontal = Filo.margine, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TitoloSezione(Frasi.t(titolo))
        if (testo != null) Text(Frasi.t(testo), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (tu) PulsanteLargo(Frasi.t("nav.crea"), onScrivi, Modifier.padding(top = 8.dp))
    }
}

/** Chi ti segue e chi segui, in un foglio con due schede. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Elenco(relazioni: Relazioni?, iniziale: Int, onChiudi: () -> Unit, onApri: (Chi) -> Unit) {
    var scheda by remember { mutableIntStateOf(iniziale) }
    val seguaci = relazioni?.followers?.filter { it.state == "accettato" }.orEmpty()
    val seguo = relazioni?.following.orEmpty()
    ModalBottomSheet(onDismissRequest = onChiudi) {
        PrimaryTabRow(selectedTabIndex = scheda) {
            Tab(selected = scheda == 0, onClick = { scheda = 0 }, text = { Text(follower(seguaci.size)) })
            Tab(selected = scheda == 1, onClick = { scheda = 1 }, text = { Text(seguiti(seguo.size)) })
        }
        val righe = if (scheda == 0) seguaci.map { Triple(it.username, it.instanceKey, "") } else {
            seguo.map {
                Triple(
                    it.username,
                    it.instanceKey,
                    when {
                        it.state == "in_attesa" -> Frasi.t("presenza.richiesta_in_attesa")
                        !it.leggibile -> Frasi.t("presenza.manca_prova")
                        else -> ""
                    },
                )
            }
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(min = 200.dp)) {
            if (righe.isEmpty()) {
                item {
                    Text(
                        Frasi.t(if (scheda == 0) "profilo.nessuno_ti_segue" else "profilo.non_segui_nessuno"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            }
            items(righe, key = { "${it.second}/${it.first}" }) { (username, chiave, nota) ->
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    leadingContent = { Volto(username, username, 40.dp) },
                    headlineContent = { Text("@$username") },
                    supportingContent = {
                        Text(
                            Frasi.t(if (chiave == "locale") "presenza.su_questa" else "presenza.su_altra") + nota,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    modifier = Modifier.clickable { onApri(Chi(username, chiave.takeIf { it != "locale" })) },
                )
            }
        }
    }
}
