// Un post nella bacheca o in un profilo: chi l'ha scritto, quando, il testo,
// le fotografie (una o una fila da scorrere), il cuore e i commenti. Come il
// `PostCard` del web, con i gesti di un'app: due tocchi sull'immagine per il
// cuore, un tocco per guardarla a schermo intero.

package org.estia.app.schermate.sociale

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.estia.app.Casa
import org.estia.app.Frasi
import org.estia.app.Post
import org.estia.app.Variante
import org.estia.app.cuore
import org.estia.app.eliminaPost
import org.estia.app.percorsoImmagine

/** Chi aprire quando si tocca un nome: in casa (`instanceKey` nullo) o su un'altra Casa. */
data class Chi(val username: String, val instanceKey: String? = null)

/** Il cuore si disegna solo se quella Casa sa riceverlo (ADR 0025 §1). */
internal fun cuoreDisponibile(post: Post) = post.remoto == null || post.remoto.cuoriDisponibili

@Composable
internal fun SchedaPost(
    casa: Casa,
    post: Post,
    onCambiato: (Post) -> Unit,
    onEliminato: (Post) -> Unit,
    onCommenti: (Post) -> Unit,
    onApriPersona: (Chi) -> Unit,
    modifier: Modifier = Modifier,
    aperto: Boolean = false,
) {
    val ambito = rememberCoroutineScope()
    val vista = LocalView.current
    var menu by remember { mutableStateOf(false) }
    var chiediElimina by remember { mutableStateOf(false) }
    var elimino by remember { mutableStateOf(false) }
    var nota by remember(post.id) { mutableStateOf<String?>(null) }
    var guardata by remember { mutableStateOf<Int?>(null) }
    val chi = Chi(post.author.username, post.remoto?.instanceKey)

    fun cambiaCuore(acceso: Boolean) {
        if (acceso == post.liked) return
        vista.tocco(acceso)
        val prima = post
        // Subito sullo schermo; se la Casa dice di no, si torna indietro.
        onCambiato(post.copy(liked = acceso, likeCount = (post.likeCount + if (acceso) 1 else -1).coerceAtLeast(0)))
        nota = null
        ambito.launch {
            try {
                val esito = casa.cuore(prima, acceso)
                onCambiato(prima.copy(liked = esito.liked, likeCount = esito.likeCount))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onCambiato(prima)
                nota = Frasi.t(if (prima.remoto != null) "post.cuore_non_arrivato" else "comune.non_ha_funzionato")
            }
        }
    }

    Row(
        modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Volto(
            post.author.displayName,
            post.author.username,
            40.dp,
            Modifier.clip(CircleShape).clickable { onApriPersona(chi) },
            foto = post.author.avatarId,
        )
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier
                        .weight(1f)
                        .clickable { onApriPersona(chi) }
                        .semantics(mergeDescendants = true) {},
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        post.author.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Text(
                        "@${post.author.username}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    quando(post.createdAt)?.let {
                        Text(
                            "· $it",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
                if (post.canDelete) {
                    Box {
                        IconButton(onClick = { menu = true }) {
                            Icon(
                                Icons.Filled.MoreVert,
                                contentDescription = Frasi.t("post.altre_azioni.etichetta", mapOf("nome" to post.author.displayName)),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text(Frasi.t("post.elimina.voce"), color = MaterialTheme.colorScheme.error) },
                                onClick = {
                                    menu = false
                                    chiediElimina = true
                                },
                            )
                        }
                    }
                } else {
                    Spacer(Modifier.size(width = 12.dp, height = 48.dp))
                }
            }
            // Da dove arriva, quando non è di casa; «Rete» per un proprio post che esce.
            val provenienza = when {
                post.remoto != null -> Frasi.t("post.da_casa", mapOf("casa" to nomeDiCasa(post.remoto.istanza, post.remoto.instanceKey)))
                post.scope != "local" -> Frasi.t("post.rete")
                else -> null
            }
            if (provenienza != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    val chiaveRemota = post.remoto?.instanceKey
                    if (chiaveRemota != null) {
                        org.estia.app.aspetto.Piastrella(chiaveRemota, lato = 14.dp)
                    } else {
                        Icon(IconeSociali.Rete, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(14.dp))
                    }
                    Text(provenienza, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
                }
            }
            // Come in Threads: toccare il post lo apre, con le risposte sotto.
            Column(
                Modifier
                    .padding(end = 12.dp)
                    .clickable(enabled = !aperto, onClickLabel = Frasi.t("app_ui.post")) { onCommenti(post) },
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (post.hidden) {
                    Text(
                        Frasi.t(if (post.canModerate || post.canDelete) "post.nascosto.visibile" else "post.nascosto.vuoto"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (post.body.isNotBlank()) {
                    Text(
                        post.body,
                        style = if (aperto) {
                            MaterialTheme.typography.bodyLarge.copy(fontSize = 19.sp, lineHeight = 27.sp)
                        } else {
                            MaterialTheme.typography.bodyLarge
                        },
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                val remoto = post.remoto
                if (remoto != null && remoto.immagini > 0 && post.images.isEmpty()) {
                    Text(
                        if (remoto.immagini == 1) {
                            Frasi.t("post.foto_non_disponibili.one")
                        } else {
                            Frasi.t("post.foto_non_disponibili.other", mapOf("n" to "${remoto.immagini}"))
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (post.images.isNotEmpty()) {
                    Galleria(
                        casa,
                        post,
                        onApri = { guardata = it },
                        onDoppioTocco = { if (cuoreDisponibile(post)) cambiaCuore(true) },
                    )
                }
            }
            Azioni(
                post,
                onCuore = { cambiaCuore(!post.liked) },
                onCommenti = { onCommenti(post) },
            )
            nota?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 8.dp))
            }
        }
    }

    guardata?.let { indice ->
        Visore(casa, post, indice, onChiudi = { guardata = null })
    }

    if (chiediElimina) {
        AlertDialog(
            onDismissRequest = { if (!elimino) chiediElimina = false },
            title = { Text(Frasi.t("post.elimina.titolo")) },
            text = { Text(Frasi.t("post.elimina.testo")) },
            confirmButton = {
                TextButton(
                    enabled = !elimino,
                    onClick = {
                        elimino = true
                        ambito.launch {
                            try {
                                casa.eliminaPost(post.id)
                                chiediElimina = false
                                onEliminato(post)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                chiediElimina = false
                                nota = Frasi.t("post.errore_elimina")
                            } finally {
                                elimino = false
                            }
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(Frasi.t(if (elimino) "post.elimino" else "post.elimina.conferma")) }
            },
            dismissButton = {
                TextButton(enabled = !elimino, onClick = { chiediElimina = false }) { Text(Frasi.t("comune.annulla")) }
            },
        )
    }
}

@Composable
private fun Azioni(post: Post, onCuore: () -> Unit, onCommenti: () -> Unit) {
    // Da fuori il cuore c'è se quella Casa lo sa ricevere; senza, non c'è
    // nemmeno la risposta, come sul web.
    if (!cuoreDisponibile(post)) {
        Spacer(Modifier.size(8.dp))
        return
    }
    Row(Modifier.padding(start = 0.dp), verticalAlignment = Alignment.CenterVertically) {
        val scala = remember { Animatable(1f) }
        val ambito = rememberCoroutineScope()
        IconToggleButton(
            checked = post.liked,
            onCheckedChange = {
                onCuore()
                ambito.launch {
                    scala.snapTo(0.7f)
                    scala.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
                }
            },
            modifier = Modifier.semantics {
                contentDescription = Frasi.t(if (post.liked) "post.togli_mi_piace" else "post.metti_mi_piace")
            },
        ) {
            Icon(
                if (post.liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                contentDescription = null,
                tint = if (post.liked) org.estia.app.aspetto.Lenti.cuore() else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.scale(scala.value),
            )
        }
        if (post.likeCount > 0) {
            Text(
                "${post.likeCount}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clearAndSetSemantics {},
            )
        }
        Spacer(Modifier.width(8.dp))
        val commenti = if (post.commentCount == 1) {
            Frasi.t("post.commenti.one")
        } else {
            Frasi.t("post.commenti.other", mapOf("n" to "${post.commentCount}"))
        }
        IconButton(onClick = onCommenti, modifier = Modifier.semantics { contentDescription = commenti }) {
            Icon(IconeSociali.Commento, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (post.commentCount > 0) {
            Text(
                "${post.commentCount}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clickable(onClick = onCommenti)
                    .padding(end = 8.dp)
                    .clearAndSetSemantics {},
            )
        }
    }
}

/**
 * Le fotografie di un post: una sola alla sua proporzione, più d'una in una
 * fila da scorrere col numero in alto. Nel feed scende la miniatura (640 px).
 */
@Composable
private fun Galleria(casa: Casa, post: Post, onApri: (Int) -> Unit, onDoppioTocco: () -> Unit) {
    val prima = post.images.first()
    val lato = with(LocalDensity.current) { LocalConfiguration.current.screenWidthDp.dp.roundToPx() }
    val stato = rememberPagerState { post.images.size }
    val cuore = remember { Animatable(0f) }
    val ambito = rememberCoroutineScope()
    val descrizioneDi = { i: Int ->
        post.images[i].altText.ifBlank { Frasi.t("post.immagine_di", mapOf("nome" to post.author.displayName)) }
    }
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(proporzione(prima.width, prima.height))
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        HorizontalPager(stato, modifier = Modifier.fillMaxSize(), key = { post.images[it].id }) { pagina ->
            val immagine = post.images[pagina]
            ImmagineCasa(
                casa,
                percorsoImmagine(immagine.id, Variante.Miniatura, post.remoto, post.author.username),
                lato,
                descrizioneDi(pagina),
                Modifier
                    .fillMaxSize()
                    .pointerInput(immagine.id) {
                        detectTapGestures(
                            onTap = { onApri(pagina) },
                            onDoubleTap = {
                                onDoppioTocco()
                                ambito.launch {
                                    cuore.snapTo(0f)
                                    cuore.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
                                    cuore.animateTo(0f, tween(durationMillis = 250, delayMillis = 350))
                                }
                            },
                        )
                    },
            )
        }
        if (cuore.value > 0f && cuoreDisponibile(post)) {
            Icon(
                Icons.Filled.Favorite,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(96.dp)
                    .graphicsLayer {
                        scaleX = 0.6f + 0.4f * cuore.value
                        scaleY = 0.6f + 0.4f * cuore.value
                        alpha = cuore.value.coerceIn(0f, 1f)
                    },
            )
        }
        if (post.images.size > 1) {
            Surface(
                color = Color.Black.copy(alpha = 0.55f),
                contentColor = Color.White,
                shape = RoundedCornerShape(50),
                modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
            ) {
                Text(
                    "${stato.currentPage + 1}/${post.images.size}",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            Puntini(post.images.size, stato.currentPage, Modifier.align(Alignment.BottomCenter).padding(10.dp))
        }
    }
}

@Composable
internal fun Puntini(quanti: Int, corrente: Int, modifier: Modifier = Modifier) {
    Row(modifier.clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        repeat(quanti) { i ->
            Box(
                Modifier
                    .size(if (i == corrente) 7.dp else 6.dp)
                    .background(Color.White.copy(alpha = if (i == corrente) 1f else 0.55f), CircleShape),
            )
        }
    }
}
