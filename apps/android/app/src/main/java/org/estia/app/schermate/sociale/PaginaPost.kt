// Un post aperto nella sua pagina, come in Threads (studio del 28/11/2026):
// le risposte si leggono a fili (sotto il commento a cui rispondono) e si
// scrive in fondo, anche in risposta a qualcuno. Le stesse rotte di
// `CommentThread` del web, in casa o sull'altra Casa da cui viene il post.

package org.estia.app.schermate.sociale

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.estia.app.Casa
import org.estia.app.Commento
import org.estia.app.Frasi
import org.estia.app.Post
import org.estia.app.commenta
import org.estia.app.commentiDi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBar
import org.estia.app.postDaId

/** Il limite di un commento, come `COMMENT_MAX_LENGTH`. */
private const val COMMENTO_MASSIMO = 2000

/** Un commento con quanto rientra e a chi risponde, nell'ordine in cui si legge. */
private class Riga(val commento: Commento, val rientro: Boolean, val rispondeA: String?)

/** I commenti in cima, ciascuno seguito da tutte le risposte del suo filo. */
private fun inFili(commenti: List<Commento>): List<Riga> {
    val perId = commenti.associateBy { it.id }
    val figli = commenti.groupBy { it.parentId }
    val righe = ArrayList<Riga>()
    fun discendenti(id: String, dentro: MutableList<Commento>) {
        for (c in figli[id].orEmpty()) {
            dentro += c
            discendenti(c.id, dentro)
        }
    }
    val radici = commenti.filter { it.parentId == null || perId[it.parentId] == null }.sortedBy { it.createdAt }
    for (radice in radici) {
        righe += Riga(radice, false, null)
        val risposte = ArrayList<Commento>()
        discendenti(radice.id, risposte)
        for (r in risposte.sortedBy { it.createdAt }) {
            // «Risposta a …» solo quando non risponde al commento in cima.
            val padre = perId[r.parentId]
            righe += Riga(r, true, if (padre != null && padre.id != radice.id) padre.author.displayName else null)
        }
    }
    return righe
}

/**
 * Un post aperto, come in Threads: il post in grande, sotto le risposte a
 * fili, in fondo il campo per rispondere. `iniziale` è il post come lo
 * conosce chi l'ha aperto; senza, si legge dalla Casa con il suo id.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PaginaPost(
    casa: Casa,
    id: String,
    iniziale: Post?,
    onIndietro: () -> Unit,
    onCambiato: (Post) -> Unit,
    onEliminato: (Post) -> Unit,
    onApriPersona: (Chi) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ambito = rememberCoroutineScope()
    val io by casa.utente.collectAsState()
    var post by remember(id) { mutableStateOf(iniziale) }
    var nonTrovato by remember(id) { mutableStateOf(false) }
    var commenti by remember { mutableStateOf<List<Commento>?>(null) }
    var errore by remember { mutableStateOf(false) }
    var testo by rememberSaveable { mutableStateOf("") }
    var risponde by remember { mutableStateOf<Commento?>(null) }
    var invio by remember { mutableStateOf(false) }
    var erroreInvio by remember { mutableStateOf(false) }
    val campo = remember { FocusRequester() }
    val elenco = rememberLazyListState()

    suspend fun carica(p: Post) {
        errore = false
        try {
            commenti = casa.commentiDi(p)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errore = true
        }
    }

    LaunchedEffect(id) {
        val noto = post ?: try {
            casa.postDaId(id).also { post = it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            nonTrovato = true
            null
        }
        if (noto != null) carica(noto)
    }

    fun cambiato(nuovo: Post) {
        post = nuovo
        onCambiato(nuovo)
    }

    fun invia() {
        val p = post ?: return
        val pulito = testo.trim()
        if (pulito.isEmpty() || invio) return
        invio = true
        erroreInvio = false
        ambito.launch {
            try {
                val nuovo = casa.commenta(p, pulito, risponde?.id)
                commenti = commenti.orEmpty() + nuovo
                testo = ""
                risponde = null
                cambiato(p.copy(commentCount = p.commentCount + 1))
                // Il post e la riga del conto vengono prima delle risposte.
                val indice = inFili(commenti.orEmpty()).indexOfFirst { it.commento.id == nuovo.id }
                if (indice >= 0) elenco.animateScrollToItem(indice + 2)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Il testo resta nel campo: si riprova senza riscriverlo.
                erroreInvio = true
            } finally {
                invio = false
            }
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onIndietro) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = Frasi.t("comune.indietro"))
                    }
                },
                title = { Text(Frasi.t("app_ui.post")) },
            )
        },
    ) { margini ->
        val p = post
        Column(Modifier.padding(margini).fillMaxSize().imePadding()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    p == null && nonTrovato -> Vuoto(Frasi.t("app_ui.post.non_trovato"))
                    p == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                    else -> LazyColumn(state = elenco, modifier = Modifier.fillMaxSize()) {
                        item(key = "post") {
                            SchedaPost(
                                casa,
                                p,
                                onCambiato = ::cambiato,
                                onEliminato = {
                                    onEliminato(it)
                                    onIndietro()
                                },
                                onCommenti = {
                                    risponde = null
                                    campo.requestFocus()
                                },
                                onApriPersona = onApriPersona,
                                aperto = true,
                            )
                        }
                        item(key = "conto") {
                            val quanti = commenti?.size ?: p.commentCount
                            Column {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                                Text(
                                    if (quanti > 0) "${Frasi.t("app_ui.risposte")} · $quanti" else Frasi.t("app_ui.risposte"),
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                )
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                            }
                        }
                        val lista = commenti
                        when {
                            lista == null && errore -> item(key = "errore") {
                                Vuoto(
                                    Frasi.t("post.errore_commenti"),
                                    modifier = Modifier.height(240.dp),
                                    azione = { TextButton(onClick = { ambito.launch { carica(p) } }) { Text(Frasi.t("app_chat.riprova")) } },
                                )
                            }
                            lista == null -> item(key = "carico") {
                                Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) { CircularProgressIndicator() }
                            }
                            lista.isEmpty() -> item(key = "vuoto") {
                                Vuoto(Frasi.t("app_ui.risposte.nessuna"), icona = IconeSociali.Commento, modifier = Modifier.height(260.dp))
                            }
                            else -> items(inFili(lista), key = { it.commento.id }) { riga ->
                                RigaCommento(
                                    riga.commento,
                                    riga.rientro,
                                    riga.rispondeA,
                                    onRispondi = {
                                        risponde = riga.commento
                                        campo.requestFocus()
                                    },
                                    onApriPersona = { onApriPersona(Chi(riga.commento.author.username, p.remoto?.instanceKey)) },
                                )
                            }
                        }
                        item(key = "fondo") { Spacer(Modifier.height(24.dp)) }
                    }
                }
            }
            if (p != null) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                risponde?.let { r ->
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            Frasi.t("commento.risposta_a", mapOf("nome" to r.author.displayName)),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { risponde = null }) {
                            Icon(Icons.Filled.Close, contentDescription = Frasi.t("comune.annulla"))
                        }
                    }
                }
                if (erroreInvio) {
                    Text(
                        Frasi.t("comune.non_ha_funzionato"),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    io?.let { Volto(it.displayName, it.username, 32.dp, foto = it.avatarId) }
                    val segnaposto = when {
                        risponde != null -> Frasi.t("commento.rispondi_a", mapOf("nome" to risponde!!.author.displayName))
                        io?.username == p.author.username && p.remoto == null -> Frasi.t("commento.rispondi_a_te")
                        else -> Frasi.t("commento.rispondi_a", mapOf("nome" to p.author.displayName))
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        TextField(
                            value = testo,
                            onValueChange = { if (it.length <= COMMENTO_MASSIMO) testo = it },
                            placeholder = { Text(segnaposto) },
                            maxLines = 5,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                disabledContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                            ),
                            modifier = Modifier.fillMaxWidth().focusRequester(campo),
                        )
                    }
                    if (invio) {
                        CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp))
                    } else {
                        IconButton(onClick = ::invia, enabled = testo.isNotBlank()) {
                            Icon(
                                Icons.AutoMirrored.Filled.Send,
                                contentDescription = Frasi.t("comune.invia"),
                                tint = if (testo.isNotBlank()) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RigaCommento(
    commento: Commento,
    rientro: Boolean,
    rispondeA: String?,
    onRispondi: () -> Unit,
    onApriPersona: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = if (rientro) 60.dp else 16.dp, end = 16.dp, top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Volto(
            commento.author.displayName,
            commento.author.username,
            if (rientro) 28.dp else 36.dp,
            Modifier.clip(CircleShape).clickable(onClick = onApriPersona),
            foto = commento.author.avatarId,
        )
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(commento.author.displayName, style = MaterialTheme.typography.titleSmall)
                quando(commento.createdAt)?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (rispondeA != null) {
                Text(
                    Frasi.t("commento.risposta_a", mapOf("nome" to rispondeA)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val (corpo, spento) = when {
                commento.deleted -> Frasi.t("commento.eliminato") to true
                commento.hidden && commento.body.isBlank() -> Frasi.t("commento.nascosto.vuoto") to true
                else -> commento.body to false
            }
            Text(
                corpo,
                style = MaterialTheme.typography.bodyMedium,
                color = if (spento) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            if (!commento.deleted) {
                TextButton(onClick = onRispondi, contentPadding = PaddingValues(horizontal = 0.dp)) {
                    Text(Frasi.t("commento.rispondi"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
