// Condividere un post: si manda nei Messaggi a una o più persone, e nella chat
// arriva come una cartolina da toccare.
//
// Nel messaggio non viaggia il contenuto, solo dove sta: chi lo riceve lo
// chiede alla propria Casa come ogni altro post, e la Casa di chi l'ha scritto
// decide se darglielo. Così un post resta di chi poteva già leggerlo, e se
// viene eliminato sparisce anche da qui (scelto da Mattia il 24/12/2026). Alle
// altre app vanno soltanto i propri. Lo stesso messaggio dell'app iPhone.

package org.estia.app.schermate.sociale

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.estia.app.Autore
import org.estia.app.Casa
import org.estia.app.Commento
import org.estia.app.ErroreCasa
import org.estia.app.Frasi
import org.estia.app.PersonaDiCasa
import org.estia.app.Post
import org.estia.app.Variante
import org.estia.app.aspetto.Segni
import org.estia.app.commentiDi
import org.estia.app.percorsoImmagine
import org.estia.app.personeDiCasa
import org.estia.app.postDaDove
import org.estia.app.schermate.chat.Destinatario
import org.estia.app.schermate.chat.chiaveColore
import org.estia.nucleo.Apertura
import org.estia.nucleo.Conversazione
import org.estia.nucleo.ErroreNucleo
import org.estia.nucleo.Io

/** Il post da condividere, o una risposta sotto quel post. */
internal data class DaCondividere(val post: Post, val risposta: Commento? = null) {
    val testo: String get() = risposta?.body ?: post.body
    val autore: Autore get() = risposta?.author ?: post.author
}

/**
 * Dove sta un post condiviso, com'è scritto nel messaggio: una riga che si
 * legge anche dove le cartoline non ci sono (il web, un'app di prima), e il
 * collegamento.
 */
internal data class PostCondiviso(
    val casa: String,
    val utente: String,
    val id: String,
    val risposta: String? = null,
    /** C'è almeno una foto: la cartolina le tiene il posto mentre arriva. */
    val foto: Boolean = false,
) {
    fun messaggio(di: String): String {
        val riga = Frasi.t(if (risposta == null) "app_condividi.messaggio" else "app_condividi.messaggio.risposta", mapOf("nome" to di))
            .replace("\n", " ")
        val voci = listOf("casa" to casa, "utente" to utente, "id" to id, "risposta" to risposta, "foto" to if (foto) "1" else null)
        return riga + "\n" + RADICE + voci.filter { it.second != null }
            .joinToString("&", prefix = "?") { (k, v) -> "$k=${Uri.encode(v)}" }
    }

    companion object {
        private const val RADICE = "estia://post"

        fun di(cosa: DaCondividere, miaCasa: String) = PostCondiviso(
            casa = cosa.post.remoto?.instanceKey ?: miaCasa,
            utente = cosa.post.author.username,
            id = cosa.post.id,
            risposta = cosa.risposta?.id,
            foto = cosa.risposta == null && cosa.post.images.isNotEmpty(),
        )

        /**
         * Da un messaggio, se è proprio un post condiviso: due righe, e la
         * seconda è il collegamento. Un testo che lo cita in mezzo ad altro
         * resta testo.
         */
        fun da(messaggio: String?): PostCondiviso? {
            val righe = messaggio?.split("\n") ?: return null
            if (righe.size != 2 || !righe[1].startsWith("$RADICE?")) return null
            val dove = runCatching { Uri.parse(righe[1]) }.getOrNull() ?: return null
            fun valore(nome: String): String? =
                dove.getQueryParameter(nome)?.takeIf { it.isNotEmpty() && it != "." && it != ".." }
            return PostCondiviso(
                casa = valore("casa") ?: return null,
                utente = valore("utente") ?: return null,
                id = valore("id") ?: return null,
                risposta = valore("risposta"),
                foto = valore("foto") == "1",
            )
        }

        /** Come si dice in una riga (l'elenco delle chat, una citazione). */
        fun inBreve(testo: String): String = if (da(testo) == null) testo else testo.substringBefore("\n")
    }
}

/* ---------- a chi ---------- */

private fun diCasa(persone: List<PersonaDiCasa>, io: String?): List<Destinatario> = persone
    .filter { it.username != io }
    .map { Destinatario(it.username, null, it.displayName.ifBlank { it.username }, it.avatarId) }
    .sortedBy { it.nome.lowercase() }

private fun recenti(conversazioni: List<Conversazione>, io: Io?): List<Destinatario> = conversazioni
    .filter { !it.gruppo && it.ultimoMessaggioIl != null }
    .mapNotNull { c ->
        val altro = c.membri.firstOrNull { it.id != io?.id } ?: return@mapNotNull null
        Destinatario(altro.username, altro.casa.takeIf { it != io?.casa }, altro.nome.ifEmpty { altro.username })
    }
    .distinctBy { it.chiave }
    .take(12)

/**
 * A chi si può mandare. Un post di Casa va solo a chi ci abita, uno proprio in
 * Rete solo a chi ti segue: gli altri non lo aprirebbero. Prima chi si è
 * sentito da poco.
 */
private fun destinatari(
    cosa: DaCondividere,
    ioUtente: String?,
    io: Io?,
    persone: List<PersonaDiCasa>,
    conversazioni: List<Conversazione>,
    relazioni: org.estia.app.Relazioni?,
): List<Destinatario> {
    val post = cosa.post
    val vicini = diCasa(persone, ioUtente)
    val sentiti = recenti(conversazioni, io)
    val ammessi = when {
        post.remoto == null && post.scope == "local" -> vicini
        post.remoto == null && post.author.username == ioUtente ->
            relazioni?.followers.orEmpty().filter { it.state == "accettato" }.map { f ->
                if (f.instanceKey == "locale") {
                    vicini.firstOrNull { it.username == f.username } ?: Destinatario(f.username, null, f.username)
                } else {
                    Destinatario(f.username, f.instanceKey, f.username)
                }
            }
        else -> sentiti + vicini + relazioni?.following.orEmpty()
            .filter { it.state == "accettato" && it.instanceKey != "locale" }
            .map { Destinatario(it.username, it.instanceKey, it.username) }
    }
    // Il nome e la foto migliori che si conoscono.
    val noti = (sentiti + vicini).associateBy { it.chiave }
    val permessi = ammessi.mapTo(HashSet()) { it.chiave }
    // A chi l'ha scritto non si manda il suo.
    val visti = hashSetOf(Destinatario(cosa.autore.username, post.remoto?.instanceKey, "").chiave)
    return (sentiti.filter { it.chiave in permessi } + ammessi)
        .filter { visti.add(it.chiave) }
        .map { noti[it.chiave] ?: it }
}

/* ---------- il foglio ---------- */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FoglioCondividi(casa: Casa, cosa: DaCondividere, onChiudi: () -> Unit) {
    val stato = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val ambito = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = onChiudi, sheetState = stato) {
        DentroCondividi(casa, cosa) {
            ambito.launch { stato.hide() }.invokeOnCompletion { onChiudi() }
        }
    }
}

@Composable
internal fun DentroCondividi(casa: Casa, cosa: DaCondividere, onChiudi: () -> Unit) {
    val sociale = LocalSociale.current
    val ambito = rememberCoroutineScope()
    val contesto = LocalContext.current
    val appunti = LocalClipboardManager.current
    val utente by casa.utente.collectAsState()
    var persone by remember { mutableStateOf<List<PersonaDiCasa>?>(null) }
    var conversazioni by remember { mutableStateOf<List<Conversazione>>(emptyList()) }
    var io by remember { mutableStateOf<Io?>(null) }
    var scelti by remember { mutableStateOf<List<Destinatario>>(emptyList()) }
    var invio by remember { mutableStateOf(false) }
    var preparo by remember { mutableStateOf(false) }
    var errore by remember { mutableStateOf<String?>(null) }
    val post = cosa.post
    val soloCasa = post.remoto == null && post.scope == "local"
    // Alle altre app vanno solo le proprie parole.
    val mio = utente != null && cosa.autore.username == utente?.username && post.remoto == null

    LaunchedEffect(Unit) {
        launch { if (sociale.relazioni == null) sociale.caricaRelazioni(casa) }
        launch { persone = runCatching { casa.personeDiCasa() }.getOrDefault(emptyList()) }
        try {
            val sessioni = casa.sessioniPronte()
            io = sessioni.io()
            if (sessioni.io().approvato) conversazioni = sessioni.conversazioni()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            casa.annota("condividi", e)
        }
    }

    suspend fun manda(d: Destinatario) {
        val sessioni = casa.sessioniPronte()
        val conversazione = d.conversazione(conversazioni, io) ?: sessioni.creaDiretta(d.persona)
        // Il gruppo cifrato nasce, o si riprende, aprendola.
        if (sessioni.apriConversazione(conversazione.id) != Apertura.PRONTA) throw ErroreCasa(null, null)
        sessioni.invia(conversazione.id, PostCondiviso.di(cosa, sessioni.io().casa).messaggio(cosa.autore.displayName), null)
    }

    // Uno alla volta. Chi non l'ha ricevuto resta scelto, col motivo sopra il
    // pulsante: si ritocca e riparte solo per lui.
    fun spedisci() {
        if (invio || scelti.isEmpty()) return
        invio = true
        errore = null
        ambito.launch {
            val arrivati = ArrayList<Destinatario>()
            var guasto: String? = null
            try {
                for (d in scelti) {
                    try {
                        manda(d)
                        arrivati += d
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: ErroreNucleo.DispositivoInAttesa) {
                        guasto = Frasi.t("app_condividi.in_attesa")
                        break
                    } catch (e: Exception) {
                        casa.annota("condividi", e)
                        guasto = Frasi.t("app_condividi.non_mandato", mapOf("nome" to d.nome))
                    }
                }
            } finally {
                scelti = scelti - arrivati.toSet()
                invio = false
            }
            errore = guasto
            if (guasto != null || arrivati.isEmpty()) return@launch
            val uno = arrivati.singleOrNull()
            sociale.avvisa(
                if (uno != null) {
                    Frasi.t("app_condividi.mandato_a", mapOf("nome" to uno.nome))
                } else {
                    Frasi.t("app_condividi.mandato_a.tanti", mapOf("n" to "${arrivati.size}"))
                },
                apre = uno,
            )
            onChiudi()
        }
    }

    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            Frasi.t("app_condividi.titolo"),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { heading() },
        )
        // Chi riceve un post lo apre solo se poteva già leggerlo: si dice prima.
        Text(
            when {
                soloCasa -> Frasi.t("app_condividi.apre.casa", mapOf("casa" to nomeDiQuesta(casa)))
                post.remoto == null && post.author.username == utente?.username -> Frasi.t("app_condividi.apre.tuo")
                else -> Frasi.t("app_condividi.apre.segue", mapOf("nome" to post.author.displayName))
            },
            style = Filo.conto,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp),
        )
        val tutti = destinatari(cosa, utente?.username, io, persone.orEmpty(), conversazioni, sociale.relazioni)
        when {
            tutti.isEmpty() && persone == null -> Box(Modifier.height(130.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp)) }
            tutti.isEmpty() -> Text(
                Frasi.t("app_condividi.nessuno"),
                style = Filo.carattere,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(24.dp),
            )
            else -> LazyRow(
                Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(tutti, key = { it.chiave }) { d ->
                    val scelto = scelti.any { it.chiave == d.chiave }
                    PersonaDaScegliere(d, io, scelto, attiva = !invio) {
                        errore = null
                        scelti = if (scelto) scelti.filter { it.chiave != d.chiave } else scelti + d
                    }
                }
            }
        }
        errore?.let {
            Text(
                it,
                style = Filo.conto,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp),
            )
        }
        AnimatedVisibility(scelti.isNotEmpty()) {
            Button(
                onClick = ::spedisci,
                enabled = !invio,
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp).height(52.dp),
            ) {
                if (invio) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                } else {
                    Text(
                        if (scelti.size == 1) {
                            Frasi.t("app_condividi.manda_a", mapOf("nome" to scelti[0].nome))
                        } else {
                            Frasi.t("app_condividi.manda_a.tanti", mapOf("n" to "${scelti.size}"))
                        },
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Column(
            Modifier
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer),
        ) {
            if (cosa.testo.isNotEmpty()) {
                VoceFoglio(Frasi.t("app_condividi.copia"), Segni.Copia) {
                    appunti.setText(AnnotatedString(cosa.testo))
                    sociale.avvisa(Frasi.t("app_condividi.copiato"))
                    onChiudi()
                }
            }
            if (mio) {
                if (cosa.testo.isNotEmpty()) {
                    HorizontalDivider(Modifier.padding(start = 56.dp), color = MaterialTheme.colorScheme.outline)
                }
                VoceFoglio(Frasi.t("app_condividi.altre_app"), Segni.AltreApp, lavora = preparo) {
                    if (preparo) return@VoceFoglio
                    preparo = true
                    errore = null
                    ambito.launch {
                        try {
                            val invito = perAltreApp(contesto, casa, cosa)
                            contesto.startActivity(Intent.createChooser(invito, null))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            errore = Frasi.t("media.non_disponibile")
                        } finally {
                            preparo = false
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonaDaScegliere(d: Destinatario, io: Io?, scelto: Boolean, attiva: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .width(76.dp)
            .clip(RoundedCornerShape(16.dp))
            .toggleable(scelto, enabled = attiva, role = Role.Checkbox) { onClick() }
            .semantics(mergeDescendants = true) { contentDescription = d.nome }
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box {
            VoltoConCasa(d.nome, d.username, 60.dp, foto = d.foto, casa = d.casa, chiave = chiaveColore(d.username, d.casa, io))
            if (scelto) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(4.dp, (-2).dp)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow, CircleShape)
                        .padding(2.dp)
                        .size(22.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(Segni.Fatto, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(14.dp)) }
            }
        }
        Text(
            d.nome.substringBefore(" "),
            style = Filo.conto,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

@Composable
private fun VoceFoglio(nome: String, icona: ImageVector, lavora: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = 56.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(icona, contentDescription = null, modifier = Modifier.size(24.dp))
        Text(nome, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (lavora) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
    }
}

/**
 * Il testo e le foto intere, per il foglio di condivisione di Android. Le foto
 * passano da un file nella cache dell'app, che l'altra app può leggere solo
 * per questa volta; la volta dopo si buttano.
 */
private suspend fun perAltreApp(contesto: Context, casa: Casa, cosa: DaCondividere): Intent {
    val foto = if (cosa.risposta == null) {
        cosa.post.images.map { casa.scarica(percorsoImmagine(it.id, Variante.Originale, null, cosa.post.author.username)) }
    } else {
        emptyList()
    }
    val dove = withContext(Dispatchers.IO) {
        val cartella = File(contesto.cacheDir, "condivise")
        cartella.deleteRecursively()
        cartella.mkdirs()
        foto.mapIndexed { i, byte ->
            val coda = when {
                byte.size > 3 && byte[0] == 0xFF.toByte() -> "jpg"
                byte.size > 3 && byte[0] == 0x89.toByte() -> "png"
                else -> "webp"
            }
            val file = File(cartella, "foto-${i + 1}.$coda")
            file.writeBytes(byte)
            FileProvider.getUriForFile(contesto, "${contesto.packageName}.condivise", file)
        }
    }
    return Intent(if (dove.size > 1) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND).apply {
        type = if (dove.isEmpty()) "text/plain" else "image/*"
        if (cosa.testo.isNotEmpty()) putExtra(Intent.EXTRA_TEXT, cosa.testo)
        when {
            dove.size > 1 -> putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(dove))
            dove.size == 1 -> putExtra(Intent.EXTRA_STREAM, dove[0])
        }
        if (dove.isNotEmpty()) {
            clipData = ClipData.newUri(contesto.contentResolver, null, dove[0]).apply {
                dove.drop(1).forEach { addItem(ClipData.Item(it)) }
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}

/* ---------- la cartolina nella chat ---------- */

private sealed interface Cartolina {
    data object Carico : Cartolina
    data object Guasta : Cartolina

    /** Eliminato, o non è per te: la Casa non dice quale dei due. */
    data object Chiusa : Cartolina
    data class Pronta(val aperto: PostAperto) : Cartolina
}

/**
 * Il post condiviso, dentro una nuvoletta: la foto, chi, le prime parole. Un
 * tocco lo apre. La sua altezza è decisa subito, così la chat non salta quando
 * il post arriva.
 */
@Composable
internal fun CartolinaPost(casa: Casa, dove: PostCondiviso, miaCasa: String?, onApri: (PostAperto) -> Unit) {
    val sociale = LocalSociale.current
    val ambito = rememberCoroutineScope()
    var stato by remember(dove) {
        mutableStateOf(sociale.cartoline[dove]?.let { Cartolina.Pronta(it) } ?: Cartolina.Carico)
    }

    // Quello già letto si vede subito, ma si richiede: può non esserci più.
    suspend fun carica() {
        val prima = sociale.cartoline[dove]
        if (prima == null) stato = Cartolina.Carico
        try {
            val post = casa.postDaDove(dove.casa.takeIf { it != miaCasa }, dove.utente, dove.id)
            var aperto = PostAperto(post)
            if (dove.risposta != null) {
                val commenti = casa.commentiDi(post)
                // La risposta non c'è più: resta il post.
                if (commenti.any { it.id == dove.risposta && !it.deleted }) aperto = PostAperto(post, dove.risposta, commenti)
            }
            sociale.cartoline[dove] = aperto
            stato = Cartolina.Pronta(aperto)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ErroreCasa) {
            if (e.stato == 404) {
                sociale.cartoline.remove(dove)
                stato = Cartolina.Chiusa
            } else if (prima == null) {
                stato = Cartolina.Guasta
            }
        } catch (e: Exception) {
            if (prima == null) stato = Cartolina.Guasta
        }
    }
    LaunchedEffect(dove, miaCasa) { if (miaCasa != null) carica() }

    val adesso = stato
    val tocco = when (adesso) {
        is Cartolina.Pronta -> Modifier.clickable(role = Role.Button) { onApri(adesso.aperto) }
        Cartolina.Guasta -> Modifier.clickable(role = Role.Button) { ambito.launch { carica() } }
        else -> Modifier
    }
    Box(Modifier.width(236.dp).clip(RoundedCornerShape(10.dp)).then(tocco)) {
        val aperto = (adesso as? Cartolina.Pronta)?.aperto
        val risposta = aperto?.fuoco?.let { id -> aperto.commenti?.firstOrNull { it.id == id } }
        val chi = risposta?.author ?: aperto?.post?.author
        Column {
            if (dove.foto) {
                val prima = aperto?.post?.images?.firstOrNull()
                if (prima != null) {
                    ImmagineCasa(
                        casa,
                        percorsoImmagine(prima.id, Variante.Miniatura, aperto.post.remoto, aperto.post.author.username),
                        latoMiniatura(),
                        descrizioneDi(prima, aperto.post),
                        Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(10.dp)),
                    )
                } else {
                    Box(Modifier.height(150.dp))
                }
            }
            Row(
                Modifier.padding(top = 8.dp).height(24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (chi != null) {
                    VoltoConCasa(
                        chi.displayName, chi.username, 24.dp, foto = chi.avatarId,
                        casa = if (risposta == null) aperto?.post?.remoto?.instanceKey else null,
                    )
                    Text(chi.displayName, style = Filo.nome, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Text(
                risposta?.body ?: aperto?.post?.body ?: "",
                style = Filo.carattere,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        Box(Modifier.matchParentSize(), Alignment.Center) {
            when (adesso) {
                Cartolina.Carico -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                Cartolina.Chiusa -> Motivo(Frasi.t("app_condividi.chiuso"))
                Cartolina.Guasta -> Motivo(Frasi.t("app_condividi.non_arriva"))
                is Cartolina.Pronta -> {}
            }
        }
    }
}

@Composable
private fun Motivo(testo: String) {
    Text(
        testo,
        style = Filo.conto,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(horizontal = 12.dp),
    )
}
