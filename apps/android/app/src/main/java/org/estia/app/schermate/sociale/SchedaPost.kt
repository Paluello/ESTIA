// Un post nella bacheca o sul profilo, come in Threads: l'avatar a sinistra
// nella sua colonna, a destra nome, ora, testo, foto, cuore, risposte e
// condividi. Un tocco ovunque apre il post nella sua pagina (`PaginaPost`); su
// una foto la apre intera; sul fumetto apre il post con la tastiera pronta.
//
// In testa alla sua pagina (`aperto`) il testo prende tutta la larghezza,
// sotto l'avatar, si può selezionare e i collegamenti si toccano.

package org.estia.app.schermate.sociale

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.estia.app.Casa
import org.estia.app.Frasi
import org.estia.app.ImmaginePost
import org.estia.app.Post
import org.estia.app.Variante
import org.estia.app.aspetto.Piastrella
import org.estia.app.aspetto.Segni
import org.estia.app.cuore
import org.estia.app.eliminaPost
import org.estia.app.nascondi
import org.estia.app.percorsoImmagine

/** Chi aprire quando si tocca un nome: in casa (`instanceKey` nullo) o su un'altra Casa. */
data class Chi(val username: String, val instanceKey: String? = null)

/** Il cuore si disegna solo se quella Casa sa riceverlo (ADR 0025 §1). */
internal fun cuoreDisponibile(post: Post) = post.remoto == null || post.remoto.cuoriDisponibili

internal val Post.persona: Chi get() = Chi(author.username, remoto?.instanceKey)

@Composable
internal fun SchedaPost(
    casa: Casa,
    post: Post,
    onApriPost: (PostAperto) -> Unit,
    onApriPersona: (Chi) -> Unit,
    modifier: Modifier = Modifier,
    /** È la testa della sua pagina. */
    aperto: Boolean = false,
    /** Nella sua pagina il fumetto porta al campo per rispondere. */
    onRispondi: () -> Unit = {},
    /** Sotto c'è una risposta che gli risponde: la linea scende fino a lei. */
    linea: Boolean = false,
) {
    // Un cuore messo un attimo prima di cambiare pagina arriva lo stesso.
    val ambito = casa.viewModelScope
    val vista = LocalView.current
    var guardata by remember { mutableStateOf<Int?>(null) }
    var condiviso by remember { mutableStateOf<DaCondividere?>(null) }
    var errore by remember(post.id) { mutableStateOf<String?>(null) }
    var chiediElimina by remember { mutableStateOf(false) }
    var lavoro by remember { mutableStateOf(false) }
    // Dove cominciano foto e pulsanti: sotto il testo.
    val rientro = if (aperto) Filo.margine else Filo.testo
    val rispondi = { if (aperto) onRispondi() else onApriPost(PostAperto(post, scrivi = true)) }

    // Si disegna subito e si corregge dopo. Fuori casa un cuore che non arriva
    // lo si dice: la ragione più probabile è che quella Casa sia spenta, e un
    // cuore che torna vuoto in silenzio mentirebbe.
    fun cambiaCuore() {
        val prima = post
        val si = !prima.liked
        vista.tocco(si)
        errore = null
        NovitaPost.manda(
            NovitaPost.Cambiato(prima.copy(liked = si, likeCount = (prima.likeCount + if (si) 1 else -1).coerceAtLeast(0))),
        )
        ambito.launch {
            try {
                val esito = casa.cuore(prima, si)
                NovitaPost.manda(NovitaPost.Cambiato(prima.copy(liked = esito.liked, likeCount = esito.likeCount)))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                NovitaPost.manda(NovitaPost.Cambiato(prima))
                errore = Frasi.t(if (prima.remoto != null) "post.cuore_non_arrivato" else "comune.non_ha_funzionato")
            }
        }
    }

    fun fai(ripiego: String, azione: suspend () -> Unit) {
        if (lavoro) return
        lavoro = true
        errore = null
        ambito.launch {
            try {
                azione()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errore = Frasi.t(ripiego)
            } finally {
                lavoro = false
            }
        }
    }

    val menu: @Composable () -> Unit = {
        MenuPost(
            post,
            onNascondi = {
                fai("comune.non_ha_funzionato") {
                    NovitaPost.manda(NovitaPost.Cambiato(casa.nascondi(post, !post.hidden)))
                }
            },
            onElimina = { chiediElimina = true },
        )
    }

    val bordo = MaterialTheme.colorScheme.outline
    Column(
        modifier
            .fillMaxWidth()
            .then(if (linea) Modifier.lineaFilo(bordo) else Modifier)
            .then(
                if (aperto) Modifier else Modifier.clickable(onClickLabel = Frasi.t("app_ui.post")) { onApriPost(PostAperto(post)) },
            )
            .alpha(if (lavoro) 0.5f else 1f)
            .padding(top = Filo.sopra, bottom = 4.dp),
    ) {
        Row(
            Modifier.padding(horizontal = Filo.margine),
            horizontalArrangement = Arrangement.spacedBy(Filo.spazio),
            verticalAlignment = if (aperto) Alignment.CenterVertically else Alignment.Top,
        ) {
            VoltoConCasa(
                post.author.displayName,
                post.author.username,
                Filo.avatar,
                Modifier
                    .padding(top = if (aperto) 0.dp else Filo.scarto)
                    .clickable { onApriPersona(post.persona) }
                    .clearAndSetSemantics {},
                foto = post.author.avatarId,
                casa = post.remoto?.instanceKey,
            )
            Column(Modifier.weight(1f)) {
                IntestazioneFilo(
                    post.author.displayName,
                    post.createdAt,
                    onPersona = { onApriPersona(post.persona) },
                    casa = post.remoto?.let { nomeDiCasa(it.istanza, it.instanceKey) },
                    menu = menu,
                )
                if (!aperto) TestoPost(post, aperto = false, Modifier.padding(top = 2.dp))
            }
        }
        if (aperto) {
            TestoPost(post, aperto = true, Modifier.padding(horizontal = Filo.margine).padding(top = 10.dp))
        }
        if (post.images.isNotEmpty()) {
            GalleriaPost(casa, post, rientro, Modifier.padding(top = 8.dp)) { guardata = it }
        }
        errore?.let {
            Text(
                it,
                style = Filo.conto,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(start = rientro, end = Filo.margine, top = 8.dp),
            )
        }
        AzioniFilo(
            cuore = if (cuoreDisponibile(post)) post.liked else null,
            cuori = post.likeCount,
            risposte = post.commentCount,
            onCuore = ::cambiaCuore,
            onRispondi = rispondi,
            onCondividi = { condiviso = DaCondividere(post) },
            // Il segno, non il suo bordo da toccare, sta in linea col testo.
            modifier = Modifier.padding(start = rientro - 8.dp),
        )
    }

    guardata?.let { indice ->
        Visore(
            casa,
            post,
            indice,
            errore = errore,
            onCuore = ::cambiaCuore,
            onCommenta = {
                guardata = null
                rispondi()
            },
            onChiudi = { guardata = null },
        )
    }
    condiviso?.let { FoglioCondividi(casa, it) { condiviso = null } }
    if (chiediElimina) {
        ChiediElimina(
            Frasi.t("post.elimina.titolo"),
            Frasi.t("post.elimina.testo"),
            onNo = { chiediElimina = false },
        ) {
            chiediElimina = false
            fai("post.errore_elimina") {
                casa.eliminaPost(post.id)
                NovitaPost.manda(NovitaPost.Eliminato(post.id))
            }
        }
    }
}

@Composable
internal fun ChiediElimina(titolo: String, testo: String, onNo: () -> Unit, onSi: () -> Unit) {
    AlertDialog(
        onDismissRequest = onNo,
        title = { Text(titolo) },
        text = { Text(testo) },
        confirmButton = {
            TextButton(
                onClick = onSi,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text(Frasi.t("post.elimina.conferma")) }
        },
        dismissButton = { TextButton(onClick = onNo) { Text(Frasi.t("comune.annulla")) } },
    )
}

/** Una voce di un menu del filo, col suo segno. */
@Composable
internal fun VoceMenu(testo: String, icona: ImageVector, pericolo: Boolean = false, onClick: () -> Unit) {
    val colore = if (pericolo) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    DropdownMenuItem(
        text = { Text(testo, style = MaterialTheme.typography.bodyLarge, color = colore) },
        leadingIcon = { Icon(icona, contentDescription = null, tint = colore) },
        onClick = onClick,
    )
}

/** In cima al menu, quando è stato scritto per intero. */
@Composable
internal fun DataMenu(quando: String) {
    Text(
        QuandoPost.intera(quando),
        style = Filo.conto,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun MenuPost(post: Post, onNascondi: () -> Unit, onElimina: () -> Unit) {
    val appunti = LocalClipboardManager.current
    PuntiniFilo(Frasi.t("post.altre_azioni.etichetta", mapOf("nome" to post.author.displayName))) { chiudi ->
        DataMenu(post.createdAt)
        if (post.body.isNotEmpty()) {
            VoceMenu(Frasi.t("app_ui.copia"), Segni.Copia) {
                chiudi()
                appunti.setText(AnnotatedString(post.body))
            }
        }
        if (post.canModerate) {
            VoceMenu(
                Frasi.t(if (post.hidden) "post.mostra_di_nuovo" else "post.nascondi_a_tutti"),
                if (post.hidden) Segni.Occhio else Segni.OcchioChiuso,
            ) {
                chiudi()
                onNascondi()
            }
        }
        if (post.canDelete) {
            HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outline)
            VoceMenu(Frasi.t("post.elimina.voce"), Segni.Cestino, pericolo = true) {
                chiudi()
                onElimina()
            }
        }
    }
}

/** Le parole di un post, con ciò che serve sapere di loro. */
@Composable
private fun TestoPost(post: Post, aperto: Boolean, modifier: Modifier = Modifier) {
    val tenue = MaterialTheme.colorScheme.onSurfaceVariant
    val fotoCheMancano = if (post.images.isEmpty()) post.remoto?.immagini ?: 0 else 0
    if (post.body.isEmpty() && !post.hidden && post.editedAt == null && fotoCheMancano == 0) return
    // Un testo lunghissimo (fino a 5000 caratteri) nella bacheca si ferma, e
    // dice che continua.
    val lungo = !aperto && (post.body.length > 600 || post.body.count { it == '\n' } > 14)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (post.hidden) {
            Text(
                Frasi.t(if (post.body.isEmpty()) "post.nascosto.vuoto" else "post.nascosto.visibile"),
                style = Filo.conto,
                color = tenue,
                modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(10.dp)).padding(10.dp),
            )
        }
        if (post.body.isNotEmpty()) {
            if (aperto) {
                SelectionContainer { Text(collegamentiVivi(post.body), style = Filo.carattere) }
            } else {
                Text(
                    post.body,
                    style = Filo.carattere,
                    maxLines = if (lungo) 12 else Int.MAX_VALUE,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (lungo) Text(Frasi.t("app_ui.post.altro"), style = Filo.carattere, color = tenue)
        if (fotoCheMancano > 0) Text(Frasi.n("post.foto_non_disponibili", fotoCheMancano), style = Filo.conto, color = tenue)
        if (post.editedAt != null) Text(Frasi.t("post.modificato"), style = Filo.conto, color = tenue)
    }
}

/**
 * Il volto di una persona; se viene da un'altra Casa, con la piastrella di
 * quella Casa nell'angolo.
 */
@Composable
internal fun VoltoConCasa(
    nome: String,
    username: String,
    lato: Dp,
    modifier: Modifier = Modifier,
    foto: String? = null,
    casa: String? = null,
    chiave: String = username,
) {
    Box(modifier) {
        Volto(nome, username, lato, Modifier.clip(CircleShape), foto = foto, chiave = chiave)
        if (casa != null) {
            val segno = lato * 0.42f
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .offset(5.dp, 5.dp)
                    .background(MaterialTheme.colorScheme.background, RoundedCornerShape(segno * 0.24f + 2.dp))
                    .padding(2.dp),
            ) { Piastrella(casa, lato = segno) }
        }
    }
}

/** Ciò che avanza dello scorrere di lato resta qui, e non cambia pagina a chi sta sotto. */
private object FermaDiLato : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset = Offset(available.x, 0f)
    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity = Velocity(available.x, 0f)
}

/**
 * Le foto di un post. Una sola tiene le sue proporzioni; più d'una stanno in
 * una striscia alta uguale che scorre di lato e arriva ai bordi dello schermo,
 * passando sotto la colonna dell'avatar.
 */
@Composable
private fun GalleriaPost(casa: Casa, post: Post, rientro: Dp, modifier: Modifier = Modifier, onApri: (Int) -> Unit) {
    val sola = post.images.singleOrNull()
    if (sola != null) {
        // Una foto altissima non occupa tutto lo schermo.
        Foto(
            casa, post, sola,
            modifier
                .padding(start = rientro, end = Filo.margine)
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .aspectRatio(sola.forma.coerceIn(0.8f, 1.9f)),
        ) { onApri(0) }
    } else {
        LazyRow(
            modifier.fillMaxWidth().nestedScroll(FermaDiLato),
            contentPadding = PaddingValues(start = rientro, end = Filo.margine),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            itemsIndexed(post.images, key = { _, i -> i.id }) { indice, immagine ->
                Foto(casa, post, immagine, Modifier.height(245.dp).aspectRatio(immagine.forma.coerceIn(0.7f, 1.35f))) { onApri(indice) }
            }
        }
    }
}

private val ImmaginePost.forma: Float get() = if (width > 0 && height > 0) width.toFloat() / height else 1f

internal fun descrizioneDi(immagine: ImmaginePost, post: Post): String =
    immagine.altText.ifBlank { Frasi.t("post.immagine_di", mapOf("nome" to post.author.displayName)) }

@Composable
private fun Foto(casa: Casa, post: Post, immagine: ImmaginePost, modifier: Modifier, onApri: () -> Unit) {
    val forma = RoundedCornerShape(8.dp)
    ImmagineCasa(
        casa,
        percorsoImmagine(immagine.id, Variante.Miniatura, post.remoto, post.author.username),
        latoMiniatura(),
        descrizioneDi(immagine, post),
        modifier
            .clip(forma)
            .border(0.5.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f), forma)
            .clickable(role = Role.Image, onClick = onApri),
    )
}

/** La stessa misura ovunque: una miniatura si decodifica una volta sola. */
@Composable
internal fun latoMiniatura(): Int = with(LocalDensity.current) { LocalConfiguration.current.screenWidthDp.dp.roundToPx() }
