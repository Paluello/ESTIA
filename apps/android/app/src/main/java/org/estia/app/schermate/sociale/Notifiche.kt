// Le notifiche: chi ha messo un cuore, chi ha risposto, chi vuole seguirti, chi
// ti tende la mano. Un elenco solo, dal più recente: la Casa tiene due conti,
// uno per lente (ADR 0025 §4), e qui si leggono insieme. I cuori sullo stesso
// post arrivano già raccolti in una riga sola. Come l'app iPhone.

package org.estia.app.schermate.sociale

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import org.estia.app.AttoreNotifica
import org.estia.app.Casa
import org.estia.app.Frasi
import org.estia.app.Modo
import org.estia.app.Notifica
import org.estia.app.accettaSeguace
import org.estia.app.aspetto.Lenti
import org.estia.app.aspetto.Pavimento
import org.estia.app.aspetto.Piastrella
import org.estia.app.aspetto.PulsanteLargo
import org.estia.app.aspetto.TitoloSezione
import org.estia.app.notifiche
import org.estia.app.segnaViste
import org.estia.app.togliSeguace

/**
 * Una notifica, con la lente da cui viene: solo i post della Casa si aprono
 * sapendone l'id.
 */
private class VoceNotifica(val modo: Modo, val notifica: Notifica) {
    val id = "${modo.name}/${notifica.id}"
}

private fun chi(n: Notifica): String {
    val nomi = n.attori.take(2).joinToString(", ") { it.displayName }
    return if (n.altri <= 0) nomi else Frasi.n("notifiche.altri", n.altri, mapOf("nomi" to nomi))
}

private fun cosa(n: Notifica): String {
    val quanti = n.attori.size + n.altri
    return when (n.tipo) {
        "cuore_post" -> Frasi.n("notifiche.cuore_post", quanti)
        "cuore_commento" -> Frasi.n("notifiche.cuore_commento", quanti)
        "risposta_post" -> Frasi.t("notifiche.risposta_post")
        "risposta_commento" -> Frasi.t("notifiche.risposta_commento")
        "follow_richiesta" -> Frasi.t("notifiche.follow_richiesta")
        "stretta_tesa" -> Frasi.t("notifiche.stretta_tesa")
        "stretta_fatta" -> Frasi.t("notifiche.stretta_fatta")
        else -> Frasi.t("notifiche.follow_nuovo")
    }
}

private val AttoreNotifica.persona get() = Chi(username, istanza?.instanceKey)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SchermataNotifiche(
    casa: Casa,
    /** Il post, e la risposta di cui si parla se ce n'è una. */
    onApriPostId: (String, String?) -> Unit,
    onApriPersona: (Chi) -> Unit,
    /** Dopo averle lette: chi tiene il numero sulla campanella lo rilegge. */
    onViste: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ambito = rememberCoroutineScope()
    var voci by remember { mutableStateOf<List<VoceNotifica>>(emptyList()) }
    var cursori by remember { mutableStateOf<Map<Modo, String>>(emptyMap()) }
    var carico by remember { mutableStateOf(true) }
    var errore by remember { mutableStateOf<String?>(null) }
    var lavoro by remember { mutableStateOf<String?>(null) }
    var aggiorno by remember { mutableStateOf(false) }
    val elenco = rememberLazyListState()

    fun metti(nuove: List<VoceNotifica>) {
        voci = nuove.distinctBy { it.id }.sortedByDescending { it.notifica.quando }
    }

    suspend fun carica() {
        carico = true
        try {
            val pagine = coroutineScope { Modo.entries.map { m -> async { m to casa.notifiche(m.ambito, "tutte") } }.awaitAll() }
            metti(pagine.flatMap { (m, pagina) -> pagina.notifiche.map { VoceNotifica(m, it) } })
            cursori = pagine.mapNotNull { (m, pagina) -> pagina.nextCursor?.let { m to it } }.toMap()
            errore = null
            for ((m, pagina) in pagine) if (pagina.nuove > 0) runCatching { casa.segnaViste(m.ambito) }
            onViste()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errore = Frasi.t("notifiche.errore")
        } finally {
            carico = false
        }
    }

    LaunchedEffect(Unit) { carica() }
    LaunchedEffect(elenco) {
        snapshotFlow {
            val info = elenco.layoutInfo
            cursori.isNotEmpty() && (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 3
        }.distinctUntilChanged().filter { it }.collect {
            for ((m, da) in cursori) {
                val pagina = try {
                    casa.notifiche(m.ambito, "tutte", da)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    continue
                }
                metti(voci + pagina.notifiche.map { VoceNotifica(m, it) })
                cursori = pagina.nextCursor?.let { cursori + (m to it) } ?: (cursori - m)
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

    // La mano appena tesa sta in cima, col pavimento della sua Casa.
    val mano = voci.firstOrNull { it.notifica.tipo == "stretta_tesa" && it.notifica.nuova && it.notifica.attori.isNotEmpty() }
    Scaffold(
        modifier = modifier,
        topBar = { TopAppBar(title = { Text(Frasi.t("nav.notifiche"), style = MaterialTheme.typography.headlineMedium) }) },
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
            LazyColumn(state = elenco, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp)) {
                errore?.let { e ->
                    item(key = "errore") {
                        Text(e, style = Filo.carattere, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                    }
                }
                if (voci.isEmpty() && carico) {
                    item(key = "carico") { Box(Modifier.fillMaxWidth().padding(top = 100.dp), Alignment.Center) { CircularProgressIndicator() } }
                } else if (voci.isEmpty() && errore == null) {
                    item(key = "vuoto") {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            TitoloSezione(Frasi.t("notifiche.vuoto.titolo"))
                            Text(Frasi.t("app_ui.notifiche.vuoto"), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (mano != null) {
                    item(key = "mano") { CartolinaMano(casa, mano.notifica.attori.first()) { onApriPersona(it) } }
                }
                items(voci.filter { it !== mano }, key = { it.id }) { v ->
                    val n = v.notifica
                    val oggetto = n.oggetto
                    val primo = n.attori.firstOrNull()
                    RigaNotifica(
                        n,
                        lavoro,
                        onTocco = when {
                            oggetto != null && v.modo == Modo.Casa -> ({ onApriPostId(oggetto.postId, oggetto.commentId) })
                            primo != null && n.tipo != "follow_richiesta" -> ({ onApriPersona(primo.persona) })
                            else -> null
                        },
                        onDecidi = ::decidi,
                    )
                }
            }
        }
    }
}

/** Chi ti tende la mano: il pavimento della sua Casa e l'invito a vedere chi è. */
@Composable
private fun CartolinaMano(casa: Casa, chi: AttoreNotifica, onApri: (Chi) -> Unit) {
    val istanza by casa.istanza.collectAsState()
    Column(
        Modifier
            .padding(start = 16.dp, end = 16.dp, bottom = 14.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer),
    ) {
        (chi.istanza?.instanceKey ?: istanza?.publicKey)?.let { Pavimento(it, Modifier.fillMaxWidth().height(84.dp)) }
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                chi.istanza?.let { Frasi.t("app_ui.notifiche.mano_da", mapOf("nome" to chi.displayName, "casa" to nomeDiCasa(it.istanza, it.instanceKey))) }
                    ?: Frasi.t("app_ui.notifiche.mano", mapOf("nome" to chi.displayName)),
                style = MaterialTheme.typography.bodyLarge,
            )
            PulsanteLargo(Frasi.t("app_ui.notifiche.vedi_chi_e"), { onApri(chi.persona) })
        }
    }
}

@Composable
private fun RigaNotifica(n: Notifica, lavoro: String?, onTocco: (() -> Unit)?, onDecidi: (String, Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onTocco != null) Modifier.clickable(onClick = onTocco) else Modifier)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        n.attori.firstOrNull()?.let { primo ->
            Box {
                Volto(primo.displayName, primo.username, 44.dp)
                // Chi viene da fuori porta la piastrella della sua Casa.
                primo.istanza?.let {
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .offset(x = 4.dp, y = 4.dp)
                            .background(MaterialTheme.colorScheme.background, RoundedCornerShape(6.dp))
                            .padding(2.dp),
                    ) { Piastrella(it.instanceKey, lato = 18.dp) }
                }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(chi(n)) }
                    append(" ")
                    append(cosa(n))
                },
                style = MaterialTheme.typography.bodyLarge,
            )
            (n.oggetto?.risposta ?: n.oggetto?.anteprima)?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = Filo.carattere, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            val id = n.followerId
            if (n.tipo == "follow_richiesta" && id != null) {
                DueScelte(
                    si = Frasi.t(if (lavoro == "accetta:$id") "profilo.accetto" else "profilo.accetta"),
                    no = Frasi.t(if (lavoro == "rifiuta:$id") "profilo.rifiuto" else "profilo.rifiuta"),
                    accese = lavoro == null,
                ) { onDecidi(id, it) }
            }
        }
        Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(QuandoPost.breve(n.quando), style = Filo.conto, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (n.nuova) {
                Box(Modifier.size(8.dp).background(Lenti.rosso(), CircleShape).semantics { contentDescription = Frasi.t("app_ui.notifiche.nuova") })
            }
        }
    }
}
