// L'attività: chi ha messo un cuore, chi ha risposto, chi vuole seguirti. Segue
// la stessa lente della bacheca (ADR 0025 §4): in Casa ciò che riguarda le
// cose scritte per casa, in Rete il resto. I filtri sono pillole in cima; i
// cuori sullo stesso post arrivano già raccolti in una riga sola. Come l'app
// iPhone.

package org.estia.app.schermate.sociale

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import org.estia.app.Casa
import org.estia.app.Frasi
import org.estia.app.Modo
import org.estia.app.Notifica
import org.estia.app.accettaSeguace
import org.estia.app.aspetto.Lenti
import org.estia.app.notifiche
import org.estia.app.segnaViste
import org.estia.app.schermate.struttura.InterruttoreLente
import org.estia.app.togliSeguace

private val filtri = listOf("tutte", "risposte", "cuori", "follow")

private fun nomeFiltro(f: String) = when (f) {
    "risposte" -> Frasi.t("notifiche.filtro.risposte")
    "cuori" -> Frasi.t("notifiche.filtro.cuori")
    "follow" -> Frasi.t("notifiche.filtro.follow")
    else -> Frasi.t("notifiche.filtro.tutte")
}

private fun chi(n: Notifica): String {
    val nomi = n.attori.take(2).joinToString(", ") { it.displayName }
    return when {
        n.altri <= 0 -> nomi
        n.altri == 1 -> Frasi.t("notifiche.altri.one", mapOf("nomi" to nomi, "n" to "1"))
        else -> Frasi.t("notifiche.altri.other", mapOf("nomi" to nomi, "n" to "${n.altri}"))
    }
}

private fun cosa(n: Notifica): String {
    val uno = n.attori.size + n.altri == 1
    return when (n.tipo) {
        "cuore_post" -> Frasi.t(if (uno) "notifiche.cuore_post.one" else "notifiche.cuore_post.other")
        "cuore_commento" -> Frasi.t(if (uno) "notifiche.cuore_commento.one" else "notifiche.cuore_commento.other")
        "risposta_post" -> Frasi.t("notifiche.risposta_post")
        "risposta_commento" -> Frasi.t("notifiche.risposta_commento")
        "follow_richiesta" -> Frasi.t("notifiche.follow_richiesta")
        "stretta_tesa" -> Frasi.t("notifiche.stretta_tesa")
        "stretta_fatta" -> Frasi.t("notifiche.stretta_fatta")
        else -> Frasi.t("notifiche.follow_nuovo")
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SchermataNotifiche(
    casa: Casa,
    onApriPostId: (String) -> Unit,
    onApriPersona: (Chi) -> Unit,
    /** Dopo averle lette: chi tiene il numero sulla campanella lo rilegge. */
    onViste: () -> Unit,
    modifier: Modifier = Modifier,
    onIndietro: (() -> Unit)? = null,
) {
    val modo by casa.modo.collectAsState()
    val istanza by casa.istanza.collectAsState()
    val ambito = rememberCoroutineScope()
    var filtro by rememberSaveable { mutableStateOf("tutte") }
    var voci by remember { mutableStateOf<List<Notifica>>(emptyList()) }
    var altrove by remember { mutableIntStateOf(0) }
    var cursore by remember { mutableStateOf<String?>(null) }
    var carico by remember { mutableStateOf(true) }
    var errore by remember { mutableStateOf<String?>(null) }
    var lavoro by remember { mutableStateOf<String?>(null) }
    var aggiorno by remember { mutableStateOf(false) }
    val elenco = rememberLazyListState()

    suspend fun carica() {
        carico = true
        try {
            val pagina = casa.notifiche(modo.ambito, filtro)
            voci = pagina.notifiche
            altrove = pagina.altrove
            cursore = pagina.nextCursor
            errore = null
            if (pagina.nuove > 0) runCatching { casa.segnaViste(modo.ambito) }
            onViste()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errore = Frasi.t("notifiche.errore")
        } finally {
            carico = false
        }
    }

    LaunchedEffect(modo, filtro) { carica() }

    LaunchedEffect(elenco) {
        snapshotFlow {
            val info = elenco.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 3
        }.distinctUntilChanged().filter { it }.collect {
            val c = cursore ?: return@collect
            runCatching { casa.notifiche(modo.ambito, filtro, c) }.onSuccess { pagina ->
                val visti = voci.map { it.id }.toSet()
                voci = voci + pagina.notifiche.filter { it.id !in visti }
                cursore = pagina.nextCursor
            }
        }
    }

    fun decidi(id: String, accetta: Boolean) {
        if (lavoro != null) return
        lavoro = (if (accetta) "accetta:" else "rifiuta:") + id
        ambito.launch {
            try {
                if (accetta) casa.accettaSeguace(id) else casa.togliSeguace(id)
                carica()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errore = Frasi.t("notifiche.errore_richiesta")
            } finally {
                lavoro = null
            }
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    if (onIndietro != null) {
                        IconButton(onClick = onIndietro) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = Frasi.t("comune.indietro"))
                        }
                    }
                },
                title = { Text(Frasi.t("nav.notifiche")) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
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
            LazyColumn(state = elenco, modifier = Modifier.fillMaxSize()) {
                item(key = "testa") {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        InterruttoreLente(modo, casa::scegliModo, istanza?.publicKey)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            filtri.forEach { f -> Pillola(nomeFiltro(f), filtro == f) { filtro = f } }
                        }
                        if (altrove > 0) {
                            val altra = if (modo == Modo.Casa) Modo.Rete else Modo.Casa
                            val n = mapOf("n" to "$altrove")
                            Text(
                                when {
                                    modo == Modo.Casa && altrove == 1 -> Frasi.t("notifiche.altrove.rete.one", n)
                                    modo == Modo.Casa -> Frasi.t("notifiche.altrove.rete.other", n)
                                    altrove == 1 -> Frasi.t("notifiche.altrove.istanza.one", n)
                                    else -> Frasi.t("notifiche.altrove.istanza.other", n)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceContainer, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                                    .clickable { casa.scegliModo(altra) }
                                    .padding(12.dp),
                            )
                        }
                        errore?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
                    }
                }
                if (voci.isEmpty()) {
                    item(key = "vuoto") {
                        Box(Modifier.fillMaxWidth().padding(top = 48.dp), Alignment.Center) {
                            if (carico) {
                                CircularProgressIndicator()
                            } else {
                                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Filled.Notifications, contentDescription = null, tint = Lenti.segno(modo), modifier = Modifier.size(32.dp))
                                    Text(Frasi.t("notifiche.vuoto.titolo"), style = MaterialTheme.typography.titleLarge)
                                    Text(
                                        Frasi.t(if (modo == Modo.Casa) "notifiche.vuoto.istanza" else "notifiche.vuoto.rete"),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(horizontal = 32.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                items(voci, key = { it.id }) { n ->
                    val postId = n.oggetto?.postId
                    val primo = n.attori.firstOrNull()
                    val tocco: (() -> Unit)? = when {
                        postId != null && modo == Modo.Casa -> { { onApriPostId(postId) } }
                        primo != null && n.oggetto == null && n.tipo != "follow_richiesta" -> {
                            { onApriPersona(Chi(primo.username, primo.istanza?.instanceKey)) }
                        }
                        else -> null
                    }
                    Riga(n, modo, lavoro, tocco, onDecidi = ::decidi)
                }
                item(key = "fondo") { Box(Modifier.height(24.dp)) }
            }
        }
    }
}

@Composable
private fun Pillola(testo: String, acceso: Boolean, onClick: () -> Unit) {
    val colori = MaterialTheme.colorScheme
    Text(
        testo,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = if (acceso) colori.background else colori.onSurfaceVariant,
        modifier = Modifier
            .background(if (acceso) colori.onSurface else colori.surfaceContainerLowest, CircleShape)
            .border(1.dp, if (acceso) Color.Transparent else colori.outline, CircleShape)
            .selectable(selected = acceso, role = Role.Tab, onClick = onClick)
            .defaultMinSize(minHeight = 34.dp)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
private fun Riga(n: Notifica, modo: Modo, lavoro: String?, onTocco: (() -> Unit)?, onDecidi: (String, Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (n.nuova) Lenti.tenue(modo).copy(alpha = 0.6f) else Color.Transparent)
            .then(if (onTocco != null) Modifier.clickable(onClick = onTocco) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box {
            n.attori.firstOrNull()?.let { Volto(it.displayName, it.username, 42.dp) }
            val (icona, colore) = when (n.tipo) {
                "cuore_post", "cuore_commento" -> Icons.Filled.Favorite to Lenti.cuore()
                "risposta_post", "risposta_commento" -> IconeSociali.Commento to Lenti.segno(Modo.Casa)
                "stretta_tesa", "stretta_fatta" -> IconeSociali.Mano to Lenti.segno(Modo.Rete)
                else -> Icons.Filled.Person to Lenti.segno(Modo.Rete)
            }
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 4.dp, y = 4.dp)
                    .size(20.dp)
                    .border(2.dp, MaterialTheme.colorScheme.background, CircleShape)
                    .background(colore, CircleShape)
                    .clearAndSetSemantics {},
                contentAlignment = Alignment.Center,
            ) {
                Icon(icona, contentDescription = null, tint = Color.White, modifier = Modifier.size(11.dp))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(chi(n)) }
                    append(" ")
                    append(cosa(n))
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (n.nuova) FontWeight.SemiBold else null,
            )
            n.oggetto?.risposta?.takeIf { it.isNotBlank() }?.let {
                Text("«$it»", style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            n.oggetto?.anteprima?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val id = n.followerId
            if (n.tipo == "follow_richiesta" && id != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 2.dp)) {
                    Button(onClick = { onDecidi(id, true) }, enabled = lavoro == null) {
                        Text(Frasi.t(if (lavoro == "accetta:$id") "profilo.accetto" else "profilo.accetta"))
                    }
                    OutlinedButton(onClick = { onDecidi(id, false) }, enabled = lavoro == null) {
                        Text(Frasi.t(if (lavoro == "rifiuta:$id") "profilo.rifiuto" else "profilo.rifiuta"))
                    }
                }
            }
        }
        quando(n.quando)?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
