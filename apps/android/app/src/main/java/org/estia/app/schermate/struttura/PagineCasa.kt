// Le pagine della Casa: il suo pavimento con chi la abita, le Case vicine,
// l'invito (solo per chi amministra), e ciò che per ora si fa solo dal pannello
// della Casa. Come l'app iPhone.

package org.estia.app.schermate.struttura

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.estia.app.Casa
import org.estia.app.FonteRemota
import org.estia.app.Frasi
import org.estia.app.InvitoCreato
import org.estia.app.Modo
import org.estia.app.Post
import org.estia.app.RichiestaIngresso
import org.estia.app.aspetto.CodiceQR
import org.estia.app.aspetto.Freccetta
import org.estia.app.aspetto.Lenti
import org.estia.app.aspetto.Piastrella
import org.estia.app.aspetto.PulsanteLargo
import org.estia.app.aspetto.Segni
import org.estia.app.aspetto.TestataCasa
import org.estia.app.aspetto.TitoloSezione
import org.estia.app.bacheca
import org.estia.app.creaInvito
import org.estia.app.decidiIngresso
import org.estia.app.fontiBacheca
import org.estia.app.richiesteIngresso
import org.estia.app.schermate.GruppoImpostazioni
import org.estia.app.schermate.PaginaSemplice
import org.estia.app.schermate.sociale.Chi
import org.estia.app.schermate.sociale.LocalSociale
import org.estia.app.schermate.sociale.NovitaPost
import org.estia.app.schermate.sociale.PostAperto
import org.estia.app.schermate.sociale.SchedaPost
import org.estia.app.schermate.sociale.Volto
import org.estia.app.schermate.sociale.nomeDiQuesta
import org.estia.app.schermate.sociale.quando

/**
 * Una pagina con in cima il pavimento della Casa, che passa sotto l'orologio:
 * resta solo il pulsante per tornare.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PaginaColPavimento(
    nome: String,
    chiave: String?,
    onIndietro: () -> Unit,
    onAggiorna: suspend () -> Unit,
    modifier: Modifier = Modifier,
    altezza: Dp = 300.dp,
    spenta: Boolean = false,
    contenuto: LazyListScope.() -> Unit,
) {
    val ambito = rememberCoroutineScope()
    var aggiorno by remember { mutableStateOf(false) }
    val elenco = rememberLazyListState()
    val sfondo = MaterialTheme.colorScheme.background
    Box(modifier.background(sfondo)) {
        PullToRefreshBox(
            isRefreshing = aggiorno,
            onRefresh = {
                ambito.launch {
                    aggiorno = true
                    onAggiorna()
                    aggiorno = false
                }
            },
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(state = elenco, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
                item(key = "testata") { TestataCasa(nome, chiave, altezza = altezza, spenta = spenta) }
                contenuto()
            }
        }
        // Passato il pavimento, l'orologio torna su un fondo suo.
        val oltre by remember { derivedStateOf { elenco.firstVisibleItemIndex > 0 } }
        if (oltre) Box(Modifier.fillMaxWidth().background(sfondo).statusBarsPadding())
        Surface(
            onClick = onIndietro,
            shape = CircleShape,
            color = sfondo,
            shadowElevation = 2.dp,
            modifier = Modifier.statusBarsPadding().padding(8.dp).size(44.dp),
        ) {
            Box(contentAlignment = Alignment.Center) { Icon(Segni.Indietro, contentDescription = Frasi.t("comune.indietro")) }
        }
    }
}

/** Una persona in un elenco piano: si apre il suo profilo. */
@Composable
internal fun RigaDiPersona(nome: String, username: String, foto: String?, nota: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Volto(nome, username, 40.dp, foto = foto)
        Text(nome, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (nota != null) {
            Text(nota, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        Freccetta()
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(horizontal = 16.dp))
}

/** Le Case collegate alla propria, dalle fonti della Rete: chiave e nome. */
private suspend fun Casa.caseVicine(): List<FonteRemota> = try {
    fontiBacheca(Modo.Rete.feed).remotes
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    emptyList()
}

private val FonteRemota.nome: String get() = istanza.ifBlank { Frasi.t("cerca.senza_nome") }

/** Quante persone si vedono prima di «Mostra tutte». */
private const val PRIME_PERSONE = 5

/** La Casa: il suo pavimento con la targa, chi la abita, le Case vicine. */
@Composable
internal fun SchermataCasa(
    casa: Casa,
    persone: PersoneDellaCasa,
    onIndietro: () -> Unit,
    onPagina: (String) -> Unit,
    onApriPersona: (Chi) -> Unit,
    modifier: Modifier = Modifier,
) {
    val istanza by casa.istanza.collectAsState()
    var avviso by remember { mutableStateOf<String?>(null) }
    var tutte by rememberSaveable { mutableStateOf(false) }
    var vicine by remember { mutableStateOf<List<FonteRemota>>(emptyList()) }
    suspend fun carica() {
        persone.carica(casa)
        vicine = casa.caseVicine()
    }
    LaunchedEffect(Unit) { carica() }

    PaginaColPavimento(nomeDiQuesta(casa), istanza?.publicKey, onIndietro, ::carica, modifier) {
        item(key = "invita") {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                istanza?.description?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, lineHeight = 26.sp), modifier = Modifier.padding(bottom = 12.dp))
                }
                if (casa.amministra) {
                    PulsanteLargo(Frasi.t("app_ui.invita"), { onPagina(Pagine.INVITO) })
                    PulsanteLargo(Frasi.t("inviti.chi_ha_chiesto"), { onPagina(Pagine.RICHIESTE) }, tenue = true)
                } else {
                    PulsanteLargo(
                        Frasi.t("app_ui.invita"),
                        { avviso = persone.avviso(Frasi.t("app_ui.solo_admin.invitare")) },
                        icona = Icons.Filled.Lock,
                        tenue = true,
                    )
                }
            }
        }
        item(key = "chi abita") {
            val n = persone.persone.size
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TitoloSezione(if (n == 0) Frasi.t("app_ui.casa.chi_abita") else Frasi.n("app_ui.persone", n))
                if (persone.daAggiornare) {
                    Text(
                        Frasi.t("app_ui.casa.da_aggiornare"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        items(if (tutte) persone.persone else persone.persone.take(PRIME_PERSONE), key = { it.username }) { p ->
            val ruolo = when {
                p.amministra -> Frasi.t("app_ui.ruolo.admin")
                p.modera -> Frasi.t("app_ui.ruolo.moderatore")
                else -> null
            }
            RigaDiPersona(p.displayName, p.username, p.avatarId, ruolo) { onApriPersona(Chi(p.username)) }
        }
        if (persone.persone.size > PRIME_PERSONE) {
            item(key = "tutte") {
                TextButton(onClick = { tutte = !tutte }, modifier = Modifier.padding(horizontal = 4.dp)) {
                    Text(
                        Frasi.t(if (tutte) "app_ui.mostra_meno" else "app_ui.mostra_tutte"),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        if (vicine.isNotEmpty()) {
            item(key = "vicine") { TitoloSezione(Frasi.t("app_ui.case_vicine"), Modifier.padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 12.dp)) }
            items(vicine.chunked(4), key = { it.first().instanceKey }) { fila ->
                Row(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    fila.forEach { v ->
                        BoxWithConstraints(
                            Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button) {
                                onPagina(Pagine.vicina(v.instanceKey, v.nome))
                            },
                        ) {
                            val lato = maxWidth
                            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Piastrella(v.instanceKey, lato = lato)
                                Text(v.nome, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    repeat(4 - fila.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }

    avviso?.let { AvvisoSoloAdmin(it) { avviso = null } }
}

/** Le Case vicine: quelle collegate alla propria. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SchermataCaseVicine(casa: Casa, onIndietro: () -> Unit, onPagina: (String) -> Unit, modifier: Modifier = Modifier) {
    var vicine by remember { mutableStateOf<List<FonteRemota>?>(null) }
    LaunchedEffect(Unit) { vicine = casa.caseVicine() }
    Scaffold(
        modifier = modifier,
        topBar = { TopAppBar(navigationIcon = { TastoIndietro(onIndietro) }, title = { Text(Frasi.t("app_ui.case_vicine")) }) },
    ) { margini ->
        LazyColumn(Modifier.padding(margini).fillMaxSize()) {
            val elenco = vicine
            item(key = "spiega") {
                if (elenco == null) {
                    Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { CircularProgressIndicator() }
                } else {
                    Text(
                        if (elenco.isEmpty()) {
                            Frasi.t("app_ui.case_vicine.nessuna")
                        } else {
                            Frasi.t("app_ui.case_vicine.spiega", mapOf("casa" to nomeDiQuesta(casa)))
                        },
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, lineHeight = 25.sp),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }
            items(elenco.orEmpty(), key = { it.instanceKey }) { v ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button) { onPagina(Pagine.vicina(v.instanceKey, v.nome)) }
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Piastrella(v.instanceKey, lato = 44.dp)
                    Text(v.nome, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, maxLines = 2, modifier = Modifier.weight(1f))
                    Freccetta()
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(horizontal = 16.dp))
            }
        }
    }
}

/**
 * Un'altra Casa: il suo pavimento, chi segui lì, e i loro post della Rete. Se
 * non risponde il pavimento perde il colore, e si dice perché.
 */
@Composable
internal fun SchermataCasaVicina(
    casa: Casa,
    chiave: String,
    nome: String,
    onIndietro: () -> Unit,
    onApriPersona: (Chi) -> Unit,
    onApriPost: (PostAperto) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sociale = LocalSociale.current
    var post by remember { mutableStateOf<List<Post>>(emptyList()) }
    var carico by remember { mutableStateOf(true) }
    var spenta by remember { mutableStateOf(false) }
    val conosciuti = sociale.relazioni?.following?.filter { it.instanceKey == chiave }.orEmpty()

    suspend fun carica() {
        carico = true
        sociale.caricaRelazioni(casa)
        try {
            val pagina = casa.bacheca(Modo.Rete.feed, instanceKey = chiave)
            post = pagina.posts
            spenta = pagina.mancanti.any { it.instanceKey == chiave }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            spenta = true
        } finally {
            carico = false
        }
    }
    LaunchedEffect(chiave) { carica() }
    LaunchedEffect(Unit) {
        NovitaPost.canale.collect { n ->
            when (n) {
                is NovitaPost.Cambiato -> post = post.map { if (it.id == n.post.id) n.post else it }
                is NovitaPost.Eliminato -> post = post.filter { it.id != n.id }
                is NovitaPost.Commenti -> {}
            }
        }
    }

    PaginaColPavimento(nome, chiave, onIndietro, ::carica, modifier, spenta = spenta) {
        if (spenta) {
            item(key = "spenta") {
                Column(
                    Modifier
                        .padding(start = 16.dp, end = 16.dp, top = 22.dp)
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(16.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(Frasi.t("app_ui.vicina.spenta"), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                    Text(Frasi.t("app_ui.vicina.spenta.testo"), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        item(key = "conosci") {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TitoloSezione(Frasi.t("app_ui.vicina.conosci"))
                if (conosciuti.isEmpty()) {
                    Text(Frasi.t("app_ui.vicina.nessuno"), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        items(conosciuti, key = { "persona/${it.id}" }) { s ->
            RigaDiPersona(
                // Il nome che si dà, se un suo post l'ha già detto; altrimenti il nome utente.
                post.firstOrNull { it.author.username == s.username }?.author?.displayName ?: "@${s.username}",
                s.username,
                foto = null,
                nota = Frasi.t(if (s.state == "accettato") "cerca.lo_segui" else "profilo.richiesta_in_attesa"),
            ) { onApriPersona(Chi(s.username, s.instanceKey)) }
        }
        if (post.isEmpty()) {
            if (carico) item(key = "carico") { Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator() } }
        } else {
            item(key = "rete") {
                Row(
                    Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Bollino(Modo.Rete, 24.dp)
                    TitoloSezione(Frasi.t("app_ui.rete"))
                }
                HorizontalDivider(thickness = 2.dp, color = Lenti.pieno(Modo.Rete))
            }
            items(post, key = { it.id }) { p ->
                SchedaPost(casa, p, onApriPost = onApriPost, onApriPersona = onApriPersona)
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            }
        }
    }
}

/** Un invito per una persona: il link da mandare. Solo chi amministra arriva qui. */
@Composable
fun SchermataInvito(casa: Casa, onIndietro: () -> Unit, modifier: Modifier = Modifier) {
    val ambito = rememberCoroutineScope()
    val contesto = LocalContext.current
    var invito by remember { mutableStateOf<InvitoCreato?>(null) }
    var creo by remember { mutableStateOf(false) }
    var errore by remember { mutableStateOf(false) }

    PaginaSemplice(Frasi.t("app_ui.invita"), onIndietro, modifier) {
        Text(Frasi.t("app_ui.invito.spiega"), style = MaterialTheme.typography.bodyLarge)
        val fatto = invito
        if (fatto == null) {
            Button(
                onClick = {
                    creo = true
                    errore = false
                    ambito.launch {
                        try {
                            invito = casa.creaInvito()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            errore = true
                        } finally {
                            creo = false
                        }
                    }
                },
                enabled = !creo,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(Frasi.t(if (creo) "app_ui.invito.creo" else "app_ui.invito.crea")) }
            if (errore) {
                Text(Frasi.t("comune.non_ha_funzionato"), color = MaterialTheme.colorScheme.error)
            }
        } else {
            // Il testo che conta è il QR d'invito (`estia://invito?...`): ha la
            // chiave della Casa, e funziona da ovunque. Il link web porta
            // all'indirizzo con cui il filo ha raggiunto la Casa, che dall'app
            // è sempre «localhost»: serve solo se il QR manca (rete spenta).
            val codice = fatto.qr ?: fatto.joinUrl
            val appunti = LocalClipboardManager.current
            var copiato by remember { mutableStateOf(false) }
            if (fatto.qr != null) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Surface(color = Color.White, shape = RoundedCornerShape(24.dp)) {
                        CodiceQR(
                            fatto.qr,
                            Frasi.t("app_ui.invito.qr"),
                            Modifier.padding(16.dp).widthIn(max = 240.dp).fillMaxWidth(),
                        )
                    }
                }
            }
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        Frasi.t("app_ui.invito.codice"),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SelectionContainer {
                        Text(codice, style = MaterialTheme.typography.bodyMedium)
                    }
                    Text(
                        Frasi.t("app_ui.invito.come"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        Frasi.t("app_ui.invito.vale"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            OutlinedButton(
                onClick = {
                    appunti.setText(AnnotatedString(codice))
                    copiato = true
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(Frasi.t(if (copiato) "comune.copiato_breve" else "comune.copia")) }
            Button(
                onClick = {
                    val manda = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, Frasi.t("app_ui.invito.messaggio", mapOf("codice" to codice)))
                    }
                    contesto.startActivity(Intent.createChooser(manda, Frasi.t("app_ui.invito.manda")))
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Filled.Share, contentDescription = null)
                Text(Frasi.t("app_ui.invito.manda"), modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

/** Una funzione di chi amministra che sul telefono non c'è ancora. */
@Composable
fun PaginaDalPannello(titolo: String, onIndietro: () -> Unit, modifier: Modifier = Modifier) {
    PaginaSemplice(titolo, onIndietro, modifier) {
        Box(Modifier.fillMaxWidth().padding(top = 48.dp), Alignment.Center) {
            Text(
                Frasi.t("app_ui.dal_pannello"),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Chi ha aperto un invito e aspetta: solo chi amministra lo vede, e decide qui. */
@Composable
fun RichiesteDiIngresso(casa: Casa, persone: PersoneDellaCasa) {
    val ambito = rememberCoroutineScope()
    var richieste by remember { mutableStateOf<List<RichiestaIngresso>?>(null) }
    var lavoro by remember { mutableStateOf<String?>(null) }
    var esito by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    LaunchedEffect(Unit) { richieste = runCatching { casa.richiesteIngresso() }.getOrDefault(emptyList()) }

    fun decidi(r: RichiestaIngresso, si: Boolean) {
        if (lavoro != null) return
        lavoro = (if (si) "si:" else "no:") + r.id
        ambito.launch {
            try {
                casa.decidiIngresso(r.id, si)
                esito = (if (si) Frasi.t("inviti.entrato", mapOf("nome" to r.displayName)) else Frasi.t("inviti.rifiutata")) to false
                richieste = richieste.orEmpty().filter { it.id != r.id }
                persone.carica(casa)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                esito = Frasi.t("inviti.non_ha_funzionato") to true
            } finally {
                lavoro = null
            }
        }
    }

    GruppoImpostazioni(Frasi.t("inviti.chi_ha_chiesto")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            esito?.let { (testo, guasto) ->
                Text(testo, color = if (guasto) MaterialTheme.colorScheme.error else org.estia.app.aspetto.Lenti.bene())
            }
            val elenco = richieste
            when {
                elenco == null -> Text(Frasi.t("comune.carico"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                elenco.isEmpty() -> Text(
                    Frasi.t("inviti.nessuno_aspetta"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> elenco.forEach { r ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Volto(r.displayName, r.username, 40.dp)
                            Column {
                                Text(r.displayName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "@${r.username} · " + Frasi.t("inviti.ha_chiesto", mapOf("quando" to (quando(r.createdAt) ?: ""))),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (r.message.isNotBlank()) Text("«${r.message}»", style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { decidi(r, true) }, enabled = lavoro == null) {
                                Text(Frasi.t(if (lavoro == "si:${r.id}") "inviti.apro" else "inviti.fai_entrare"))
                            }
                            OutlinedButton(onClick = { decidi(r, false) }, enabled = lavoro == null) {
                                Text(Frasi.t(if (lavoro == "no:${r.id}") "inviti.rifiuto_richiesta" else "profilo.rifiuta"))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Le richieste d'ingresso in una pagina, dalle Impostazioni. */
@Composable
fun SchermataRichieste(casa: Casa, persone: PersoneDellaCasa, onIndietro: () -> Unit, modifier: Modifier = Modifier) {
    PaginaSemplice(Frasi.t("inviti.chi_ha_chiesto"), onIndietro, modifier) {
        RichiesteDiIngresso(casa, persone)
    }
}
