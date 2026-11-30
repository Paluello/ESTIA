// Cercare le persone, nella lente in cui si sta (come `Cerca.tsx` del web):
// in **Casa** il nome non esce di qui; in **Rete** la domanda parte verso ogni
// Casa collegata, e ogni risultato dice tramite chi è stato trovato. Da ogni
// riga si apre il profilo, o si chiede di seguire.

package org.estia.app.schermate.sociale

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import org.estia.app.Casa
import org.estia.app.Frasi
import org.estia.app.IstanzaCollegata
import org.estia.app.Modo
import org.estia.app.Relazioni
import org.estia.app.RisultatiRicerca
import org.estia.app.Seguito
import org.estia.app.cercaPersone
import org.estia.app.istanzeCollegate
import org.estia.app.relazioni
import org.estia.app.schermate.struttura.InterruttoreLente
import org.estia.app.segui

/** Sotto i due caratteri ogni nome somiglia a ogni altro nome. */
private const val MINIMO = 2

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Cerca(
    casa: Casa,
    onApriPersona: (Chi) -> Unit,
    modifier: Modifier = Modifier,
    /** Aperta dalla lente in alto: la freccia per tornare. Come scheda: niente. */
    onIndietro: (() -> Unit)? = null,
) {
    val modo by casa.modo.collectAsState()
    val istanza by casa.istanza.collectAsState()
    var termine by rememberSaveable { mutableStateOf("") }
    var risultati by remember { mutableStateOf<RisultatiRicerca?>(null) }
    var cercando by remember { mutableStateOf(false) }
    var errore by remember { mutableStateOf(false) }
    var relazioni by remember { mutableStateOf<Relazioni?>(null) }
    var collegate by remember { mutableStateOf<List<IstanzaCollegata>?>(null) }
    var inCorso by remember { mutableStateOf<String?>(null) }
    val avvisi = remember { SnackbarHostState() }
    val ambito = rememberCoroutineScope()
    val fuoco = LocalFocusManager.current

    LaunchedEffect(Unit) {
        runCatching { relazioni = casa.relazioni() }
        runCatching { collegate = casa.istanzeCollegate() }
        if (casa.istanza.value == null) casa.aggiornaIstanza()
    }

    // Si cerca quando si smette di scrivere, nella lente scelta.
    LaunchedEffect(termine, modo) {
        val cercabile = termine.trim()
        if (cercabile.length < MINIMO) {
            risultati = null
            cercando = false
            return@LaunchedEffect
        }
        delay(300)
        cercando = true
        errore = false
        try {
            risultati = casa.cercaPersone(cercabile, modo.ambito)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errore = true
        } finally {
            cercando = false
        }
    }

    fun seguito(instanceKey: String, username: String): Seguito? =
        relazioni?.following?.firstOrNull { it.username == username && it.instanceKey == instanceKey }

    fun segui(instanceKey: String, username: String) {
        if (inCorso != null) return
        inCorso = "$instanceKey/$username"
        ambito.launch {
            try {
                casa.segui(instanceKey, username)
                val aggiornate = casa.relazioni()
                relazioni = aggiornate
                val stato = aggiornate.following.firstOrNull { it.username == username && it.instanceKey == instanceKey }?.state
                avvisi.showSnackbar(
                    Frasi.t(if (stato == "accettato") "cerca.accettato" else "cerca.richiesta", mapOf("utente" to username)),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                avvisi.showSnackbar(Frasi.t("cerca.errore_segui"))
            } finally {
                inCorso = null
            }
        }
    }

    @Composable
    fun Azione(instanceKey: String, username: String) {
        val riga = seguito(instanceKey, username)
        when {
            inCorso == "$instanceKey/$username" -> CircularProgressIndicator(Modifier.padding(8.dp))
            riga?.state == "accettato" && riga.leggibile -> Text(
                Frasi.t("cerca.lo_segui"),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            riga?.state == "accettato" -> OutlinedButton(onClick = { segui(instanceKey, username) }) {
                Text(Frasi.t("profilo.attiva_lettura"))
            }
            riga?.state == "in_attesa" -> OutlinedButton(onClick = { segui(instanceKey, username) }) {
                Text(Frasi.t("profilo.richiesta_in_attesa"))
            }
            else -> FilledTonalButton(onClick = { segui(instanceKey, username) }) { Text(Frasi.t("profilo.segui")) }
        }
    }

    val nomeCasa = istanza?.name?.takeIf { it.isNotBlank() } ?: Frasi.t("comune.questa_istanza")

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(avvisi) },
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(Frasi.t("nav.cerca")) },
                    navigationIcon = {
                        if (onIndietro != null) {
                            IconButton(onClick = onIndietro) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = Frasi.t("comune.indietro"))
                            }
                        }
                    },
                )
                TextField(
                    value = termine,
                    onValueChange = { termine = it },
                    singleLine = true,
                    placeholder = {
                        Text(
                            if (modo == Modo.Casa) {
                                Frasi.t("cerca.etichetta.istanza", mapOf("istanza" to nomeCasa))
                            } else {
                                Frasi.t("cerca.etichetta.rete")
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (termine.isNotEmpty()) {
                            IconButton(onClick = { termine = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = Frasi.t("comune.annulla"))
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { fuoco.clearFocus() }),
                    shape = RoundedCornerShape(28.dp),
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    ),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
                Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), Alignment.Center) {
                    InterruttoreLente(modo, casa::scegliModo, istanza?.publicKey)
                }
                Text(
                    Frasi.t(if (modo == Modo.Casa) "cerca.aiuto.istanza" else "cerca.aiuto.rete"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp),
                )
            }
        },
    ) { margini ->
        Box(Modifier.padding(margini).fillMaxSize()) {
            val trovati = risultati
            val abbastanza = termine.trim().length >= MINIMO
            when {
                !abbastanza && modo == Modo.Casa -> {
                    val membri = istanza?.memberCount ?: 0
                    Vuoto(
                        Frasi.t("cerca.chi_abita", mapOf("istanza" to nomeCasa)),
                        Frasi.t("cerca.scrivi_nome") + if (membri > 0) {
                            " " + if (membri == 1) Frasi.t("cerca.membri.one") else Frasi.t("cerca.membri.other", mapOf("n" to "$membri"))
                        } else {
                            ""
                        },
                        icona = IconeSociali.Persone,
                    )
                }
                !abbastanza -> Dove(collegate)
                trovati == null && cercando -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                trovati == null && errore -> Vuoto(Frasi.t("comune.non_ha_funzionato"))
                trovati == null -> {}
                trovati.locali.isEmpty() && (modo == Modo.Casa || trovati.remoti.isEmpty()) -> Vuoto(
                    Frasi.t("cerca.nessuno.titolo"),
                    if (modo == Modo.Casa) {
                        Frasi.t("cerca.nessuno.istanza", mapOf("rete" to Frasi.t("cerca.nessuno.rete_lente")))
                    } else {
                        Frasi.t("cerca.nessuno.rete")
                    },
                )
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    if (trovati.locali.isNotEmpty()) {
                        item { Gruppo(Frasi.t(if (modo == Modo.Casa) "cerca.qui" else "cerca.qui_e_rete")) }
                        items(trovati.locali, key = { "l/${it.username}" }) { p ->
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                leadingContent = { Volto(p.displayName, p.username, 44.dp, foto = p.avatarId) },
                                headlineContent = { Text(p.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = {
                                    Text(
                                        "@${p.username}" + if (p.bio.isNotBlank()) " · ${p.bio}" else "",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                trailingContent = {
                                    if (p.username != casa.utente.value?.username) Azione("locale", p.username)
                                },
                                modifier = Modifier.clickable { onApriPersona(Chi(p.username)) },
                            )
                        }
                    }
                    if (modo == Modo.Rete && trovati.remoti.isNotEmpty()) {
                        item { Gruppo(Frasi.t("cerca.altre_istanze")) }
                        items(trovati.remoti, key = { "r/${it.instanceKey}/${it.username}" }) { p ->
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                leadingContent = { Volto(p.displayName, p.username, 44.dp) },
                                headlineContent = { Text(p.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = {
                                    Text(
                                        "@${p.username} · " + Frasi.t(
                                            "cerca.trovato_tramite",
                                            mapOf("casa" to p.tramite.ifBlank { Frasi.t("cerca.senza_nome_minuscolo") }),
                                        ),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                trailingContent = { Azione(p.instanceKey, p.username) },
                                modifier = Modifier.clickable { onApriPersona(Chi(p.username, p.instanceKey)) },
                            )
                        }
                        item {
                            Text(
                                Frasi.t("cerca.nomi_dichiarati"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                }
            }
            if (cercando && trovati != null) {
                androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
            }
        }
    }
}

@Composable
internal fun Gruppo(titolo: String) {
    Text(
        titolo,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.tertiary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

/** In Rete, prima di scrivere: dove si sta cercando. */
@Composable
private fun Dove(collegate: List<IstanzaCollegata>?) {
    LazyColumn(Modifier.fillMaxSize()) {
        item { Gruppo(Frasi.t("cerca.dove")) }
        when {
            collegate == null -> item { Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator() } }
            collegate.isEmpty() -> item {
                Text(
                    Frasi.t("cerca.nessun_collegamento", mapOf("amministrazione" to Frasi.t("cerca.amministrazione"))),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
            else -> {
                items(collegate) { c ->
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        leadingContent = { Icon(IconeSociali.Rete, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                        headlineContent = { Text(c.declaredName.ifBlank { Frasi.t("cerca.senza_nome") }) },
                    )
                }
                item {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            Frasi.t("cerca.nomi_dichiarati"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
