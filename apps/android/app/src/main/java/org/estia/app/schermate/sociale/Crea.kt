// Scrivere un post: un foglio a schermo intero, aperto dal tasto al centro
// della barra in basso. Il testo, fino a quattro fotografie (come il web:
// `MEDIA_MAX_PER_POST`), e chi lo leggerà — la Casa o chi ti segue. Le foto
// salgono appena scelte, già ridotte e ricompresse; se qualcosa non va il
// testo resta lì, e chiudendo il foglio la bozza aspetta il ritorno.

package org.estia.app.schermate.sociale

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.estia.app.Casa
import org.estia.app.FotoPronta
import org.estia.app.Frasi
import org.estia.app.MediaCaricato
import org.estia.app.MediaDelPost
import org.estia.app.Modo
import org.estia.app.Post
import org.estia.app.pubblica
import org.estia.app.preparaFoto
import org.estia.app.schermate.SceltaLente

/** Quante fotografie porta un post: `MEDIA_MAX_PER_POST`. */
const val FOTO_MASSIME = 4

/** Quanto può essere lungo un post: `POST_MAX_LENGTH`. */
private const val POST_MASSIMO = 5000

/** Una foto della bozza: si prepara, sale, e resta pronta per il post. */
class FotoInBozza(val uri: Uri) {
    var pronta by mutableStateOf<FotoPronta?>(null)
    var media by mutableStateOf<MediaCaricato?>(null)
    var errore by mutableStateOf<String?>(null)
    var descrizione by mutableStateOf("")
    internal var lavoro: Job? = null
    val salendo: Boolean get() = media == null && errore == null
}

/**
 * La bozza, tenuta da `Dentro`: sopravvive al foglio chiuso, e le foto
 * continuano a salire anche mentre si guarda altrove.
 */
class Bozza(private val ambito: CoroutineScope) {
    var testo by mutableStateOf("")
    val foto = mutableStateListOf<FotoInBozza>()

    /** Dove va il post: `null` segue la lente in cui si sta. */
    var destinazione by mutableStateOf<Modo?>(null)
    var pubblico by mutableStateOf(false)
    var errore by mutableStateOf(false)

    val vuota: Boolean get() = testo.isBlank() && foto.isEmpty()

    fun aggiungi(context: Context, casa: Casa, scelte: List<Uri>) {
        // La stessa foto scelta due volte entra una volta sola.
        val nuove = scelte.distinct().filter { uri -> foto.none { it.uri == uri } }
        for (uri in nuove.take(FOTO_MASSIME - foto.size)) {
            val nuova = FotoInBozza(uri)
            foto += nuova
            sali(context, casa, nuova)
        }
    }

    fun riprova(context: Context, casa: Casa, f: FotoInBozza) {
        f.errore = null
        sali(context, casa, f)
    }

    private fun sali(context: Context, casa: Casa, f: FotoInBozza) {
        f.lavoro?.cancel()
        f.lavoro = ambito.launch {
            val pronta = f.pronta ?: try {
                preparaFoto(context, f.uri).also { f.pronta = it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                f.errore = Frasi.t("media.non_apre")
                return@launch
            }
            try {
                f.media = casa.caricaImmagine(pronta.byte, pronta.tipo)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                f.errore = Frasi.t("composer.errore_immagine")
            }
        }
    }

    fun togli(f: FotoInBozza) {
        f.lavoro?.cancel()
        foto.remove(f)
    }

    fun svuota() {
        testo = ""
        foto.forEach { it.lavoro?.cancel() }
        foto.clear()
        destinazione = null
        errore = false
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Crea(casa: Casa, bozza: Bozza, onChiudi: () -> Unit, onPubblicato: (Post, Modo) -> Unit) {
    val context = LocalContext.current
    val io by casa.utente.collectAsState()
    val lente by casa.modo.collectAsState()
    val destinazione = bozza.destinazione ?: lente
    val campo = remember { FocusRequester() }
    var descrivi by remember { mutableStateOf<FotoInBozza?>(null) }
    val ambito = rememberCoroutineScope()

    val piuFoto = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(FOTO_MASSIME)) {
        bozza.aggiungi(context, casa, it)
    }
    val unaFoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) bozza.aggiungi(context, casa, listOf(uri))
    }
    fun scegliFoto() {
        val richiesta = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        // La scelta multipla vuole almeno due posti.
        if (FOTO_MASSIME - bozza.foto.size >= 2) piuFoto.launch(richiesta) else unaFoto.launch(richiesta)
    }

    val salgono = bozza.foto.any { it.salendo }
    val guaste = bozza.foto.any { it.errore != null }
    val puo = !bozza.vuota && !salgono && !guaste && !bozza.pubblico

    fun pubblica() {
        if (!puo) return
        bozza.pubblico = true
        bozza.errore = false
        ambito.launch {
            try {
                val post = casa.pubblica(
                    bozza.testo.trim(),
                    destinazione.scope,
                    bozza.foto.mapNotNull { f -> f.media?.let { MediaDelPost(it.id, f.descrizione) } },
                )
                bozza.svuota()
                onPubblicato(post, destinazione)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                bozza.errore = true
            } finally {
                bozza.pubblico = false
            }
        }
    }

    Dialog(onDismissRequest = onChiudi, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // La tastiera si apre da sé: si è toccato «Scrivi» per scrivere.
        LaunchedEffect(Unit) { runCatching { campo.requestFocus() } }
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                Column {
                    TopAppBar(
                        navigationIcon = {
                            IconButton(onClick = onChiudi) { Icon(Icons.Filled.Close, contentDescription = Frasi.t("comune.chiudi")) }
                        },
                        title = { Text(Frasi.t("scrivi.titolo")) },
                        actions = {
                            Button(
                                onClick = ::pubblica,
                                enabled = puo,
                                modifier = Modifier.padding(end = 8.dp),
                            ) {
                                Text(Frasi.t(if (bozza.pubblico) "composer.pubblico" else "composer.pubblica"))
                            }
                        },
                    )
                    if (bozza.pubblico || salgono) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    } else {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    }
                }
            },
            bottomBar = {
                Column(Modifier.navigationBarsPadding().imePadding()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = ::scegliFoto, enabled = bozza.foto.size < FOTO_MASSIME && !bozza.pubblico) {
                            Icon(IconeSociali.AggiungiFoto, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text(Frasi.t("composer.aggiungi_foto"))
                        }
                        Spacer(Modifier.weight(1f))
                        Text(
                            "${bozza.foto.size}/$FOTO_MASSIME",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val restano = POST_MASSIMO - bozza.testo.length
                        if (restano < 500) {
                            Text(
                                "  $restano",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (restano < 50) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(end = 8.dp),
                            )
                        }
                    }
                }
            },
        ) { margini ->
            Column(
                Modifier
                    .padding(margini)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (bozza.errore) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    ) {
                        Text(Frasi.t("composer.errore_pubblica"), modifier = Modifier.padding(12.dp))
                    }
                }
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    io?.let { Volto(it.displayName, it.username, 40.dp, foto = it.avatarId) }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        io?.let { Text(it.displayName, style = MaterialTheme.typography.titleSmall) }
                        SceltaLente(destinazione, { bozza.destinazione = it })
                        Text(
                            if (destinazione == Modo.Casa) {
                                Frasi.t("composer.destinazione.locale", mapOf("istanza" to nomeDiQuesta(casa)))
                            } else {
                                Frasi.t("composer.destinazione.seguiti")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                TextField(
                    value = bozza.testo,
                    onValueChange = { if (it.length <= POST_MASSIMO) bozza.testo = it },
                    placeholder = { Text(Frasi.t("composer.cosa_c_e"), style = MaterialTheme.typography.bodyLarge) },
                    textStyle = MaterialTheme.typography.bodyLarge,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                    enabled = !bozza.pubblico,
                    modifier = Modifier.fillMaxWidth().padding(start = 56.dp).focusRequester(campo),
                )
                if (bozza.foto.isNotEmpty()) {
                    LazyRow(
                        contentPadding = PaddingValues(start = 72.dp, end = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(bozza.foto, key = { it.uri.toString() }) { f ->
                            Anteprima(
                                f,
                                onTogli = { bozza.togli(f) },
                                onRiprova = { bozza.riprova(context, casa, f) },
                                onDescrivi = { descrivi = f },
                            )
                        }
                    }
                }
            }
        }
    }

    descrivi?.let { f ->
        var testo by remember(f) { mutableStateOf(f.descrizione) }
        AlertDialog(
            onDismissRequest = { descrivi = null },
            title = { Text(Frasi.t("composer.descrizione")) },
            text = {
                OutlinedTextField(
                    value = testo,
                    onValueChange = { if (it.length <= 300) testo = it },
                    placeholder = { Text(Frasi.t("composer.descrizione_esempio")) },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    f.descrizione = testo
                    descrivi = null
                }) { Text(Frasi.t("comune.salva")) }
            },
            dismissButton = { TextButton(onClick = { descrivi = null }) { Text(Frasi.t("comune.annulla")) } },
        )
    }
}

@Composable
private fun Anteprima(f: FotoInBozza, onTogli: () -> Unit, onRiprova: () -> Unit, onDescrivi: () -> Unit) {
    val pronta = f.pronta
    val proporzioneFoto = if (pronta != null) proporzione(pronta.larghezza, pronta.altezza) else 0.8f
    Box(
        Modifier
            .height(180.dp)
            .aspectRatio(proporzioneFoto)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(enabled = f.media != null, onClick = onDescrivi),
    ) {
        if (pronta != null) {
            Image(
                pronta.anteprima,
                contentDescription = f.descrizione.ifBlank { null },
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        when {
            f.errore != null -> Column(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable(onClick = onRiprova)
                    .padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = Frasi.t("app_chat.riprova"), tint = Color.White)
                Text(f.errore.orEmpty(), color = Color.White, style = MaterialTheme.typography.labelSmall)
            }
            f.salendo -> Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.3f)), Alignment.Center) {
                CircularProgressIndicator(color = Color.White, modifier = Modifier.size(28.dp))
            }
            f.descrizione.isNotBlank() -> Surface(
                color = Color.Black.copy(alpha = 0.6f),
                contentColor = Color.White,
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier.align(Alignment.BottomStart).padding(6.dp),
            ) { Text(Frasi.t("composer.descrizione"), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)) }
        }
        Surface(
            color = Color.Black.copy(alpha = 0.6f),
            contentColor = Color.White,
            shape = CircleShape,
            modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(28.dp),
        ) {
            IconButton(onClick = onTogli) {
                Icon(Icons.Filled.Close, contentDescription = Frasi.t("composer.togli_immagine"), modifier = Modifier.size(16.dp))
            }
        }
    }
}
