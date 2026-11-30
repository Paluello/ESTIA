// La pagina di una persona (come `Profilo.tsx` del web): chi è, chi la segue
// e chi segue, e i suoi post nella lente in cui si sta — o la bacheca
// visitata, se abita un'altra Casa (ADR 0023). Sul proprio profilo: «Modifica
// profilo» e chi chiede di seguirti. Le impostazioni si aprono dal ≡ in alto.

package org.estia.app.schermate.sociale

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import org.estia.app.Casa
import org.estia.app.Frasi
import org.estia.app.Modo
import org.estia.app.PaginaPersona
import org.estia.app.Post
import org.estia.app.Relazioni
import org.estia.app.accettaSeguace
import org.estia.app.persona
import org.estia.app.postDi
import org.estia.app.relazioni
import org.estia.app.aspetto.Piastrella
import org.estia.app.schermate.struttura.InterruttoreLente
import org.estia.app.schermate.StatoCarico
import org.estia.app.segui
import org.estia.app.smettiDiSeguire
import org.estia.app.Stretta
import org.estia.app.ErroreCasa
import org.estia.app.tendiLaMano
import org.estia.app.sciogliLaStretta
import org.estia.app.togliSeguace

private fun presenzaBreve(presenza: String?): String? = when (presenza) {
    "non_presente" -> Frasi.t("presenza.breve.non_presente")
    "presente_privato" -> Frasi.t("presenza.breve.presente_privato")
    "presente_pubblico" -> Frasi.t("presenza.breve.presente_pubblico")
    else -> null
}

private fun follower(n: Int) = if (n == 1) Frasi.t("profilo.follower.one") else Frasi.t("profilo.follower.other", mapOf("n" to "$n"))

private fun seguiti(n: Int) = if (n == 1) Frasi.t("profilo.seguiti.one") else Frasi.t("profilo.seguiti.other", mapOf("n" to "$n"))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SchermataPersona(
    casa: Casa,
    chi: Chi,
    onIndietro: (() -> Unit)?,
    onModifica: () -> Unit,
    onApriPersona: (Chi) -> Unit,
    onApriPost: (Post) -> Unit,
    modifier: Modifier = Modifier,
    /** La barra in alto della scheda Profilo; senza, quella con la freccia indietro. */
    barra: (@Composable () -> Unit)? = null,
    onApriCasa: () -> Unit = {},
    /** Cambia quando il proprio profilo è stato modificato, per rileggerlo. */
    versione: Int = 0,
) {
    val modo by casa.modo.collectAsState()
    val istanza by casa.istanza.collectAsState()
    val remota = chi.instanceKey
    var persona by remember(chi) { mutableStateOf<PaginaPersona?>(null) }
    var post by remember(chi) { mutableStateOf<List<Post>>(emptyList()) }
    var cursore by remember(chi) { mutableStateOf<String?>(null) }
    var mancante by remember(chi) { mutableStateOf<String?>(null) }
    var relazioni by remember { mutableStateOf<Relazioni?>(null) }
    var stato by remember(chi) { mutableStateOf(StatoCarico.Carico) }
    var aggiorno by remember { mutableStateOf(false) }
    var lavoro by remember { mutableStateOf<String?>(null) }
    var elencoAperto by remember { mutableStateOf<Int?>(null) }
    var altri by remember { mutableStateOf(false) }
    val avvisi = remember { SnackbarHostState() }
    val ambito = rememberCoroutineScope()
    val lista = rememberLazyListState()

    suspend fun carica() {
        try {
            coroutineScope {
                val p = async { casa.persona(chi.username, remota) }
                val b = async { casa.postDi(chi.username, remota, modo.feed) }
                val r = async { runCatching { casa.relazioni() }.getOrNull() }
                persona = p.await()
                val pagina = b.await()
                post = pagina.posts
                cursore = pagina.nextCursor
                mancante = pagina.mancanti.firstOrNull()?.let { nomeDiCasa(it.istanza, it.instanceKey) }
                relazioni = r.await() ?: relazioni
            }
            stato = StatoCarico.Pronto
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // I post possono mancare (profilo privato) anche se la persona c'è.
            stato = if (persona != null) StatoCarico.Pronto else StatoCarico.Errore
        }
    }

    LaunchedEffect(chi, modo, versione) { carica() }

    LaunchedEffect(lista) {
        snapshotFlow {
            val info = lista.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 3
        }.distinctUntilChanged().filter { it }.collect {
            val c = cursore ?: return@collect
            if (altri) return@collect
            altri = true
            try {
                val pagina = casa.postDi(chi.username, remota, modo.feed, c)
                post = (post + pagina.posts).distinctBy { it.id }
                cursore = pagina.nextCursor
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                avvisi.showSnackbar(Frasi.t("profilo.errore_altri"))
            } finally {
                altri = false
            }
        }
    }

    fun agisci(nome: String, azione: suspend () -> Unit, detto: String?) {
        if (lavoro != null) return
        lavoro = nome
        ambito.launch {
            try {
                azione()
                carica()
                if (detto != null) avvisi.showSnackbar(detto)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                avvisi.showSnackbar(Frasi.t("comune.non_ha_funzionato"))
            } finally {
                lavoro = null
            }
        }
    }

    val chiave = remota ?: "locale"
    fun smetti() {
        val riga = relazioni?.following?.firstOrNull { it.username == chi.username && it.instanceKey == chiave } ?: return
        agisci("smetti", { casa.smettiDiSeguire(riga.id) }, Frasi.t("profilo.non_la_segui"))
    }

    val tu = persona?.relazione == "sei_tu"

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(avvisi) },
        topBar = {
            if (barra != null) barra() else TopAppBar(
                navigationIcon = {
                    if (onIndietro != null) {
                        IconButton(onClick = onIndietro) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = Frasi.t("comune.indietro"))
                        }
                    }
                },
                title = {
                    Text(
                        if (tu || onIndietro == null) "@${chi.username}" else persona?.displayName ?: "@${chi.username}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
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
            when {
                p == null && stato == StatoCarico.Errore -> Vuoto(
                    Frasi.t("profilo.errore"),
                    azione = { TextButton(onClick = { ambito.launch { stato = StatoCarico.Carico; carica() } }) { Text(Frasi.t("app_chat.riprova")) } },
                )
                p == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                else -> LazyColumn(state = lista, modifier = Modifier.fillMaxSize()) {
                    item(key = "testa") {
                        Testa(
                            p,
                            relazioni,
                            lavoro,
                            onModifica = onModifica,
                            onSegui = {
                                agisci("segui", { casa.segui(chiave, chi.username) }, Frasi.t("profilo.richiesta_mandata"))
                            },
                            onSmetti = ::smetti,
                            onAttivaLettura = {
                                agisci("lettura", { casa.segui(chiave, chi.username) }, Frasi.t("profilo.lettura_attivata"))
                            },
                            onElenco = { if (tu) elencoAperto = it },
                            casaLocale = istanza?.let { (it.name?.takeIf { n -> n.isNotBlank() } ?: nomeDiQuesta(casa)) to it.publicKey },
                            onApriCasa = onApriCasa,
                            stretta = {
                                p.stretta?.let { BloccoStretta(casa, chiave, chi.username, p.displayName, it) }
                            },
                        )
                    }
                    // Chi chiede di seguirti: si decide da qui, come sul web.
                    val inAttesa = if (tu) relazioni?.followers?.filter { it.state == "in_attesa" }.orEmpty() else emptyList()
                    if (inAttesa.isNotEmpty()) {
                        item(key = "chiedono") { Gruppo(Frasi.t("profilo.vogliono_seguirti")) }
                        items(inAttesa, key = { "chiede/${it.id}" }) { r ->
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                leadingContent = { Volto(r.username, r.username, 40.dp) },
                                headlineContent = { Text("@${r.username}") },
                                supportingContent = {
                                    Text(
                                        if (r.instanceKey == "locale") {
                                            Frasi.t("profilo.da_questa_istanza")
                                        } else {
                                            Frasi.t("presenza.da_altra_istanza", mapOf("chiave" to r.instanceKey.take(16)))
                                        },
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                trailingContent = {
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        TextButton(
                                            enabled = lavoro == null,
                                            onClick = { agisci("rifiuta", { casa.togliSeguace(r.id) }, Frasi.t("profilo.richiesta_rifiutata")) },
                                        ) { Text(Frasi.t("profilo.rifiuta")) }
                                        Button(
                                            enabled = lavoro == null,
                                            onClick = {
                                                agisci(
                                                    "accetta",
                                                    { casa.accettaSeguace(r.id) },
                                                    Frasi.t("profilo.ora_ti_segue", mapOf("utente" to r.username)),
                                                )
                                            },
                                        ) { Text(Frasi.t("profilo.accetta")) }
                                    }
                                },
                            )
                        }
                    }
                    if (remota == null) {
                        item(key = "lente") {
                            Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), Alignment.Center) {
                                InterruttoreLente(modo, casa::scegliModo, istanza?.publicKey)
                            }
                        }
                    }
                    item(key = "riga") { HorizontalDivider(color = MaterialTheme.colorScheme.outline) }
                    mancante?.let { m ->
                        item(key = "mancante") {
                            Text(
                                Frasi.t("profilo.mancante", mapOf("casa" to m)),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                    if (post.isEmpty()) {
                        item(key = "vuoto") { NienteDaLeggere(p, remota != null, modo, tu) }
                    }
                    items(post, key = { it.id }) { x ->
                        SchedaPost(
                            casa,
                            x,
                            onCambiato = { c -> post = post.map { if (it.id == c.id) c else it } },
                            onEliminato = { e -> post = post.filter { it.id != e.id } },
                            onCommenti = onApriPost,
                            onApriPersona = { if (it != chi) onApriPersona(it) },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    }
                    if (cursore != null) {
                        item(key = "altri") {
                            Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp)) }
                        }
                    }
                }
            }
        }
    }

    elencoAperto?.let { scheda ->
        Elenco(
            relazioni,
            scheda,
            onChiudi = { elencoAperto = null },
            onApri = {
                elencoAperto = null
                onApriPersona(it)
            },
        )
    }
}

@Composable
private fun Testa(
    p: PaginaPersona,
    relazioni: Relazioni?,
    lavoro: String?,
    onModifica: () -> Unit,
    onSegui: () -> Unit,
    onSmetti: () -> Unit,
    onAttivaLettura: () -> Unit,
    onElenco: (Int) -> Unit,
    casaLocale: Pair<String, String?>?,
    onApriCasa: () -> Unit,
    /** La stretta di mano, sotto il nome (ADR 0053). */
    stretta: @Composable () -> Unit = {},
) {
    val tu = p.relazione == "sei_tu"
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Il nome grande, la foto a destra; sotto il nome, la Casa in cui abita.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(p.displayName, style = MaterialTheme.typography.headlineMedium)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "@${p.username}",
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    val r = p.remoto
                    val (nome, chiave) = if (r != null) nomeDiCasa(r.istanza, r.instanceKey) to r.instanceKey else casaLocale ?: ("" to null)
                    if (nome.isNotBlank()) {
                        Row(
                            Modifier
                                .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(50))
                                .clickable(enabled = r == null, onClick = onApriCasa)
                                .padding(start = 4.dp, end = 10.dp, top = 3.dp, bottom = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (chiave != null) Piastrella(chiave, lato = 18.dp)
                            Text(
                                nome,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            Volto(p.displayName, p.username, 76.dp, foto = p.avatarId)
        }
        if (!tu) stretta()
        if (p.bio.isNotBlank()) Text(p.bio, style = MaterialTheme.typography.bodyLarge)
        if (p.remoto == null) {
            val da = meseEAnno(p.createdAt)?.let { Frasi.t("profilo.da_quando", mapOf("quando" to it)) }
            val riga = listOfNotNull(da, presenzaBreve(p.presence)).joinToString(" · ")
            if (riga.isNotEmpty()) {
                Text(riga, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                val seguaci = if (tu) relazioni?.followers?.count { it.state == "accettato" } ?: p.followerCount else p.followerCount
                val seguo = if (tu) relazioni?.following?.size ?: p.followingCount else p.followingCount
                Text(
                    follower(seguaci),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clickable(enabled = tu) { onElenco(0) }.padding(vertical = 4.dp),
                )
                Text(
                    seguiti(seguo),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clickable(enabled = tu) { onElenco(1) }.padding(vertical = 4.dp),
                )
            }
        }
        val pieno = Modifier.fillMaxWidth().heightIn(min = 40.dp)
        when (p.relazione) {
            "sei_tu" -> OutlinedButton(onClick = onModifica, modifier = pieno) { Text(Frasi.t("profilo.modifica")) }
            "seguito" -> if (p.remoto != null && p.leggibile == false) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onAttivaLettura, enabled = lavoro == null, modifier = Modifier.weight(1f)) {
                        Text(Frasi.t(if (lavoro == "lettura") "profilo.attivo_lettura" else "profilo.attiva_lettura"))
                    }
                    OutlinedButton(onClick = onSmetti, enabled = lavoro == null, modifier = Modifier.weight(1f)) {
                        Text(Frasi.t(if (lavoro == "smetti") "profilo.smetto_breve" else "profilo.smetti"))
                    }
                }
            } else {
                OutlinedButton(onClick = onSmetti, enabled = lavoro == null, modifier = pieno) {
                    Text(Frasi.t(if (lavoro == "smetti") "profilo.smetto_breve" else "profilo.smetti"))
                }
            }
            "in_attesa" -> FilledTonalButton(onClick = {}, enabled = false, modifier = pieno) { Text(Frasi.t("profilo.richiesta_in_attesa")) }
            else -> Button(onClick = onSegui, enabled = lavoro == null, modifier = pieno) {
                Text(Frasi.t(if (lavoro == "segui") "profilo.mando_richiesta" else "profilo.segui"))
            }
        }
    }
}

/**
 * La stretta di mano con questa persona (ADR 0053). Tre gradini: si segue, ci
 * si segue a vicenda, ci si stringe la mano. Solo l'ultimo apre la chat fra
 * Case diverse e i gruppi. Chi abita la stessa Casa ha la stretta di base.
 */
@Composable
private fun BloccoStretta(casa: Casa, chiave: String, username: String, nome: String, iniziale: Stretta) {
    var stretta by remember(chiave, username) { mutableStateOf(iniziale) }
    var lavoro by remember { mutableStateOf(false) }
    var errore by remember { mutableStateOf<String?>(null) }
    val ambito = rememberCoroutineScope()
    fun fai(gesto: suspend () -> Stretta) {
        if (lavoro) return
        lavoro = true
        errore = null
        ambito.launch {
            try {
                stretta = gesto()
            } catch (e: CancellationException) {
                throw e
            } catch (e: ErroreCasa) {
                errore = if (e.codice == "serve_follow_reciproco") {
                    Frasi.t("errori.serve_follow_reciproco")
                } else {
                    Frasi.t("comune.non_ha_funzionato")
                }
            } catch (e: Exception) {
                errore = Frasi.t("comune.non_ha_funzionato")
            } finally {
                lavoro = false
            }
        }
    }
    val chi = mapOf("nome" to nome)
    val testo = when (stretta.stato) {
        "stretta" -> stretta.il?.let { meseEAnno(it) }?.let { Frasi.t("stretta.stretta_da", mapOf("quando" to it)) } ?: Frasi.t("stretta.stretta")
        "tesa" -> Frasi.t("stretta.tesa", chi)
        "ricevuta" -> Frasi.t("stretta.ricevuta", chi)
        "possibile" -> if (stretta.base) null else Frasi.t("stretta.possibile")
        else -> Frasi.t("stretta.nessuna")
    }
    val fatta = stretta.stato == "stretta" || stretta.base
    Surface(
        color = if (fatta) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(IconeSociali.Mano, contentDescription = null, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (stretta.base && stretta.stato != "stretta") {
                    Text(Frasi.t("stretta.base"), style = MaterialTheme.typography.titleSmall)
                }
                testo?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                errore?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }
            when (stretta.stato) {
                "possibile", "ricevuta" -> if (stretta.base) {
                    OutlinedButton(onClick = { fai { casa.tendiLaMano(chiave, username) } }, enabled = !lavoro) {
                        Text(Frasi.t("stretta.stringi"))
                    }
                } else {
                    Button(onClick = { fai { casa.tendiLaMano(chiave, username) } }, enabled = !lavoro) {
                        Text(Frasi.t("stretta.stringi"))
                    }
                }
                "tesa" -> OutlinedButton(onClick = { fai { casa.sciogliLaStretta(chiave, username) } }, enabled = !lavoro) {
                    Text(Frasi.t("stretta.ritira"))
                }
                "stretta" -> TextButton(onClick = { fai { casa.sciogliLaStretta(chiave, username) } }, enabled = !lavoro) {
                    Text(Frasi.t("stretta.sciogli"))
                }
            }
        }
    }
}

/** Perché non ci sono post: non sempre vuol dire che non ne ha scritti. */
@Composable
private fun NienteDaLeggere(p: PaginaPersona, remota: Boolean, modo: Modo, tu: Boolean) {
    val (titolo, testo) = when {
        tu && modo == Modo.Rete -> Frasi.t("profilo.vuoto.tu_rete") to ""
        tu -> Frasi.t("profilo.vuoto.non_ha_scritto") to ""
        remota && p.relazione == "seguito" && p.leggibile == false ->
            Frasi.t("profilo.vuoto.lettura_non_attiva") to Frasi.t("profilo.vuoto.prova_mancante")
        remota && p.relazione != "seguito" && p.pubblico != true ->
            Frasi.t("profilo.vuoto.chiedi") to Frasi.t("profilo.vuoto.privato_remoto")
        !remota && p.relazione != "seguito" && p.pubblico == false ->
            Frasi.t("profilo.vuoto.chiedi") to Frasi.t("profilo.vuoto.privato_locale")
        else -> Frasi.t("profilo.vuoto.non_ha_scritto") to ""
    }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(50), modifier = Modifier.size(64.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(IconeSociali.Griglia, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        Text(titolo, style = MaterialTheme.typography.titleMedium)
        if (testo.isNotEmpty()) {
            Text(testo, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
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
