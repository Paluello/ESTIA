// «Modifica profilo»: ciò che gli altri vedono di te — nome e biografia — e
// fin dove arrivi (come `ModificaProfilo.tsx` e `impostazioni/Presenza.tsx`
// del web). Il nome utente non si cambia: è l'identità su cui poggiano i
// follow. Annulla a sinistra, Fine a destra, si salva tutto insieme.

package org.estia.app.schermate.sociale

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.estia.app.Casa
import org.estia.app.Frasi
import org.estia.app.ProfiloMio
import org.estia.app.caricaImmagine
import org.estia.app.mettiFoto
import org.estia.app.mioProfilo
import org.estia.app.preparaAvatar
import org.estia.app.salvaProfilo
import org.estia.app.togliFoto

private const val BIO_MASSIMA = 500
private const val NOME_MASSIMO = 100

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModificaProfilo(casa: Casa, onChiudi: () -> Unit, onSalvato: () -> Unit, modifier: Modifier = Modifier) {
    var profilo by remember { mutableStateOf<ProfiloMio?>(null) }
    var errore by remember { mutableStateOf<String?>(null) }
    var nome by rememberSaveable { mutableStateOf<String?>(null) }
    var bio by rememberSaveable { mutableStateOf<String?>(null) }
    var aperto by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var estiaNet by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var retePubblica by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var salvo by remember { mutableStateOf(false) }
    var cambioFoto by remember { mutableStateOf(false) }
    val ambito = rememberCoroutineScope()
    val context = LocalContext.current

    /** La foto si cambia subito, non con «Fine»: è un file, non un campo. */
    fun foto(azione: suspend () -> String?) {
        cambioFoto = true
        errore = null
        ambito.launch {
            try {
                val nuova = azione()
                profilo = profilo?.copy(avatarId = nuova)
                casa.cambiaFoto(nuova)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errore = Frasi.t("modifica.foto.errore")
            } finally {
                cambioFoto = false
            }
        }
    }
    val sceltaFoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            foto {
                val pronta = preparaAvatar(context, uri)
                casa.mettiFoto(casa.caricaImmagine(pronta.byte, pronta.tipo).id)
            }
        }
    }

    suspend fun carica() {
        try {
            val mio = casa.mioProfilo()
            profilo = mio
            if (nome == null) nome = mio.displayName
            if (bio == null) bio = mio.bio
            if (aperto == null) aperto = mio.openFollows
            if (estiaNet == null) estiaNet = mio.presence != "non_presente"
            if (retePubblica == null) retePubblica = mio.presence == "presente_pubblico"
            errore = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errore = Frasi.t("profilo.errore")
        }
    }

    LaunchedEffect(Unit) { carica() }

    val p = profilo
    val presenza = when {
        estiaNet != true -> "non_presente"
        retePubblica == true -> "presente_pubblico"
        else -> "presente_privato"
    }
    val cambiato = p != null &&
        (nome != p.displayName || bio != p.bio || aperto != p.openFollows || presenza != p.presence)

    fun salva() {
        val mio = profilo ?: return
        salvo = true
        errore = null
        ambito.launch {
            try {
                val nuovo = casa.salvaProfilo(
                    (nome ?: mio.displayName).trim(),
                    bio ?: mio.bio,
                    presenza,
                    aperto ?: mio.openFollows,
                )
                casa.rinomina(nuovo.displayName)
                onSalvato()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errore = Frasi.t("modifica.errore")
            } finally {
                salvo = false
            }
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onChiudi) { Icon(Icons.Filled.Close, contentDescription = Frasi.t("comune.annulla")) }
                },
                title = { Text(Frasi.t("modifica.titolo")) },
                actions = {
                    TextButton(onClick = ::salva, enabled = cambiato && !salvo && nome?.isNotBlank() == true) {
                        Text(Frasi.t(if (salvo) "comune.salvo" else "modifica.fine"))
                    }
                },
            )
        },
    ) { margini ->
        if (p == null) {
            Box(Modifier.padding(margini).fillMaxSize(), Alignment.Center) {
                if (errore != null) Text(errore!!, color = MaterialTheme.colorScheme.error) else CircularProgressIndicator()
            }
            return@Scaffold
        }
        Column(
            Modifier
                .padding(margini)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            errore?.let {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(it, modifier = Modifier.padding(12.dp)) }
            }
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Volto(nome.orEmpty().ifBlank { p.displayName }, p.username, 88.dp, foto = p.avatarId)
                Row {
                    TextButton(
                        enabled = !cambioFoto,
                        onClick = { sceltaFoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    ) {
                        Text(
                            if (cambioFoto) "…"
                            else Frasi.t(if (p.avatarId == null) "modifica.foto.aggiungi" else "modifica.foto.cambia"),
                        )
                    }
                    if (p.avatarId != null) {
                        TextButton(enabled = !cambioFoto, onClick = { foto { casa.togliFoto(); null } }) {
                            Text(Frasi.t("modifica.foto.togli"), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
            OutlinedTextField(
                value = nome.orEmpty(),
                onValueChange = { if (it.length <= NOME_MASSIMO) nome = it },
                label = { Text(Frasi.t("modifica.nome")) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = "@${p.username}",
                onValueChange = {},
                enabled = false,
                label = { Text(Frasi.t("comune.nome_utente")) },
                supportingText = { Text(Frasi.t("modifica.utente_aiuto")) },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = bio.orEmpty(),
                onValueChange = { if (it.length <= BIO_MASSIMA) bio = it },
                label = { Text(Frasi.t("modifica.bio")) },
                supportingText = { Text(Frasi.t("modifica.bio_rimasti", mapOf("n" to "${BIO_MASSIMA - (bio?.length ?: 0)}"))) },
                minLines = 3,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )

            Text(Frasi.t("sezioni.presenza"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp))

            Riquadro(Frasi.t("modo.istanza"), Frasi.t("presenza.istanza.intro")) {
                Column(Modifier.selectableGroup()) {
                    Scelta(Frasi.t("presenza.privato"), Frasi.t("presenza.privato.nota"), aperto != true) { aperto = false }
                    Scelta(Frasi.t("presenza.pubblico"), Frasi.t("presenza.istanza.pubblico.nota"), aperto == true) { aperto = true }
                }
            }

            Riquadro(Frasi.t("sezioni.estianet"), Frasi.t(if (estiaNet == true) "presenza.estianet.dentro" else "presenza.estianet.fuori")) {
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = {
                        Text(Frasi.t(if (estiaNet == true) "app_android.profilo.in_estianet" else "presenza.breve.non_presente"))
                    },
                    trailingContent = { Switch(checked = estiaNet == true, onCheckedChange = null) },
                    modifier = Modifier.toggleable(value = estiaNet == true, role = Role.Switch) { estiaNet = it },
                )
            }

            Riquadro(
                Frasi.t("modo.rete"),
                Frasi.t("presenza.rete.intro") + if (estiaNet != true) Frasi.t("presenza.rete.solo_preferenza") else "",
            ) {
                Column(Modifier.selectableGroup()) {
                    Scelta(Frasi.t("presenza.privato"), Frasi.t("presenza.privato.nota"), retePubblica != true) { retePubblica = false }
                    Scelta(Frasi.t("presenza.pubblico"), Frasi.t("presenza.rete.pubblico.nota"), retePubblica == true) { retePubblica = true }
                }
            }
        }
    }
}

@Composable
private fun Riquadro(titolo: String, nota: String, contenuto: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 12.dp)) {
            Text(titolo, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp))
            Text(
                nota,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            contenuto()
        }
    }
}

@Composable
private fun Scelta(titolo: String, nota: String, scelta: Boolean, onScegli: () -> Unit) {
    ListItem(
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = { RadioButton(selected = scelta, onClick = null) },
        headlineContent = { Text(titolo) },
        supportingContent = { Text(nota) },
        modifier = Modifier.selectable(selected = scelta, role = Role.RadioButton, onClick = onScegli),
    )
}
