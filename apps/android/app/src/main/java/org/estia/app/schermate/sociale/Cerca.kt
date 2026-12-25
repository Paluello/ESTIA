// Cercare le persone: in Casa la domanda non esce di casa; in Rete parte
// adesso verso ogni Casa collegata, e ogni risultato dice tramite chi è stato
// trovato (ADR 0018, `Cerca.tsx`). Non c'è nessun indice: chi è spento non
// risponde. Il campo sta in cima, con la freccia dentro, come nelle ricerche
// di Android.

package org.estia.app.schermate.sociale

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.estia.app.Casa
import org.estia.app.EsitoRete
import org.estia.app.Frasi
import org.estia.app.IstanzaCollegata
import org.estia.app.Modo
import org.estia.app.ProfiloMio
import org.estia.app.Relazioni
import org.estia.app.RisultatiRicerca
import org.estia.app.Seguito
import org.estia.app.TrovatoRemoto
import org.estia.app.aspetto.Gruppo
import org.estia.app.aspetto.Segni
import org.estia.app.cercaPersone
import org.estia.app.istanzeCollegate
import org.estia.app.relazioni
import org.estia.app.schermate.struttura.InterruttoreLente
import org.estia.app.schermate.struttura.TastoIndietro
import org.estia.app.segui
import org.estia.app.suggeriti

/** Sotto i due caratteri ogni nome somiglia a ogni altro nome. */
private const val MINIMO = 2

private data class Domanda(val lente: Modo, val parola: String)

@Composable
fun Cerca(
    casa: Casa,
    onApriPersona: (Chi) -> Unit,
    onIndietro: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sociale = LocalSociale.current
    val ambito = rememberCoroutineScope()
    val tastiera = LocalSoftwareKeyboardController.current
    val istanza by casa.istanza.collectAsState()
    val io by casa.utente.collectAsState()

    // Parte da quella della Home e poi è sua: cambiando dove si cerca la
    // bacheca, che sta sotto, non si muove.
    var lente by rememberSaveable { mutableStateOf(casa.modo.value) }
    var termine by rememberSaveable { mutableStateOf("") }

    // Le risposte già avute: passando da Casa a Rete e ritorno non si chiede
    // due volte. Finiscono chiudendo la pagina.
    val avuti = remember { mutableStateMapOf<Domanda, RisultatiRicerca>() }
    // Mentre arriva la risposta nuova resta quella di prima, della stessa lente.
    var mostrata by remember { mutableStateOf<Pair<Modo, RisultatiRicerca>?>(null) }
    val suggeriti = remember { mutableStateMapOf<Modo, RisultatiRicerca>() }
    var collegate by remember { mutableStateOf<List<IstanzaCollegata>?>(null) }
    var cercando by remember { mutableStateOf(false) }
    var errore by remember { mutableStateOf(false) }
    var lavoro by remember { mutableStateOf<String?>(null) }

    val domanda = Domanda(lente, termine.trim())
    val abbastanza = domanda.parola.length >= MINIMO
    // Un «nessuno» di prima non vale per la parola nuova.
    val risultati = avuti[domanda]
        ?: mostrata?.takeIf { it.first == lente && (it.second.locali.isNotEmpty() || it.second.remoti.isNotEmpty()) }?.second

    LaunchedEffect(Unit) {
        launch { sociale.caricaRelazioni(casa) }
        launch {
            try {
                collegate = casa.istanzeCollegate()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Senza elenco si cerca lo stesso.
            }
        }
        if (casa.istanza.value == null) casa.aggiornaIstanza()
    }
    LaunchedEffect(lente) {
        if (suggeriti[lente] != null) return@LaunchedEffect
        try {
            suggeriti[lente] = casa.suggeriti(lente.ambito)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Una Casa più vecchia non li manda: la ricerca c'è comunque.
        }
    }
    // Si aspetta che smetta di scrivere, poi si chiede; una domanda nuova
    // cancella quella vecchia.
    LaunchedEffect(domanda) {
        errore = false
        cercando = false
        if (!abbastanza) {
            mostrata = null
            return@LaunchedEffect
        }
        avuti[domanda]?.let {
            mostrata = domanda.lente to it
            return@LaunchedEffect
        }
        delay(300)
        cercando = true
        try {
            val trovati = casa.cercaPersone(domanda.parola, domanda.lente.ambito)
            avuti[domanda] = trovati
            mostrata = domanda.lente to trovati
            cercando = false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errore = true
            cercando = false
        }
    }

    fun segui(chi: Chi) {
        if (lavoro != null) return
        lavoro = chi.riga
        ambito.launch {
            try {
                casa.segui(chi.instanceKey ?: "locale", chi.username)
                sociale.caricaRelazioni(casa)
                val stato = sociale.relazioni?.seguito(chi)?.state
                sociale.avvisa(Frasi.t(if (stato == "accettato") "cerca.accettato" else "cerca.richiesta", mapOf("utente" to chi.username)))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                sociale.avvisa(Frasi.t("cerca.errore_segui"))
            } finally {
                lavoro = null
            }
        }
    }

    val nomeCasa = istanza?.name?.takeIf { it.isNotBlank() } ?: Frasi.t("comune.questa_istanza")
    val riga: @Composable (Chi, String, String, String?) -> Unit = { chi, nome, sotto, foto ->
        RigaTrovata(
            chi,
            nome,
            sotto,
            foto,
            seguito = sociale.relazioni?.seguito(chi),
            io = chi.instanceKey == null && chi.username == io?.username,
            lavora = lavoro == chi.riga,
            libero = lavoro == null,
            onApri = {
                tastiera?.hide()
                onApriPersona(chi)
            },
            onSegui = { segui(chi) },
        )
    }

    Column(modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
        CampoCerca(
            termine,
            { termine = it },
            if (lente == Modo.Casa) Frasi.t("cerca.etichetta.istanza", mapOf("istanza" to nomeCasa)) else Frasi.t("cerca.etichetta.rete"),
            onIndietro,
        )
        InterruttoreLente(lente, { lente = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp))
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding() + 24.dp),
        ) {
            item(key = "aiuto") {
                Text(
                    Frasi.t(if (lente == Modo.Casa) "cerca.aiuto.istanza" else "cerca.aiuto.rete"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp),
                )
            }
            when {
                !abbastanza -> primaDiCercare(lente, nomeCasa, istanza?.memberCount, collegate, suggeriti[lente], riga)
                errore && !cercando -> item(key = "errore") {
                    Text(
                        Frasi.t("cerca.errore"),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .padding(16.dp)
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(16.dp))
                            .padding(16.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                else -> {
                    if (risultati == null || cercando) item(key = "attesa") { Attesa() }
                    if (risultati != null) trovati(lente, risultati, riga)
                }
            }
        }
    }
}

private val Chi.riga: String get() = "${instanceKey ?: "locale"}/$username"

private fun Relazioni.seguito(chi: Chi): Seguito? =
    following.firstOrNull { it.username == chi.username && it.instanceKey == (chi.instanceKey ?: "locale") }

/** Il campo di ricerca di Android: alto, tondo, con la freccia dentro. */
@Composable
private fun CampoCerca(termine: String, onTermine: (String) -> Unit, invito: String, onIndietro: () -> Unit) {
    val fuoco = remember { FocusRequester() }
    val tastiera = LocalSoftwareKeyboardController.current
    // La tastiera si apre la prima volta, non tornando da un profilo.
    var aperta by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!aperta) {
            aperta = true
            // Finita l'entrata della pagina, o scattano insieme.
            delay(320)
            runCatching { fuoco.requestFocus() }
        }
    }
    TextField(
        value = termine,
        onValueChange = onTermine,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp),
        placeholder = { Text(invito, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 17.sp) },
        leadingIcon = { TastoIndietro(onIndietro) },
        trailingIcon = if (termine.isEmpty()) {
            null
        } else {
            {
                IconButton(onClick = {
                    onTermine("")
                    runCatching { fuoco.requestFocus() }
                }) { Icon(Segni.Chiudi, contentDescription = Frasi.t("comune.annulla"), modifier = Modifier.size(20.dp)) }
            }
        },
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            imeAction = ImeAction.Search,
        ),
        keyboardActions = KeyboardActions(onSearch = { tastiera?.hide() }),
        shape = RoundedCornerShape(28.dp),
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .heightIn(min = 56.dp)
            .focusRequester(fuoco),
    )
}

@Composable
private fun Attesa() {
    Row(
        Modifier.fillMaxWidth().padding(24.dp).semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.5.dp)
        Text(Frasi.t("cerca.cerco"), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Detto(testo: String) {
    Text(
        testo,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(16.dp),
    )
}

@Composable
private fun AlCentro(titolo: String, testo: String) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 32.dp).padding(top = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(titolo, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(
            testo,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

private fun diQui(p: ProfiloMio) = "@${p.username}" + if (p.bio.isNotBlank()) " · ${p.bio}" else ""

private fun diAltrove(p: TrovatoRemoto) = "@${p.username} · " +
    Frasi.t("cerca.trovato_tramite", mapOf("casa" to p.tramite.ifBlank { Frasi.t("cerca.senza_nome_minuscolo") }))

private typealias DisegnaRiga = @Composable (Chi, String, String, String?) -> Unit

private fun LazyListScope.vicini(titolo: String, persone: List<ProfiloMio>, riga: DisegnaRiga) = item(key = "vicini") {
    Gruppo(titolo, righe = persone.map { p -> { riga(Chi(p.username), p.displayName, diQui(p), p.avatarId) } })
}

private fun LazyListScope.lontani(titolo: String, persone: List<TrovatoRemoto>, riga: DisegnaRiga) = item(key = "lontani") {
    Gruppo(titolo, righe = persone.map { p -> { riga(Chi(p.username, p.instanceKey), p.displayName, diAltrove(p), null) } })
}

private fun LazyListScope.primaDiCercare(
    lente: Modo,
    nomeCasa: String,
    membri: Int?,
    collegate: List<IstanzaCollegata>?,
    suggeriti: RisultatiRicerca?,
    riga: DisegnaRiga,
) {
    if (lente == Modo.Casa) {
        item(key = "invito") {
            AlCentro(
                Frasi.t("cerca.chi_abita", mapOf("istanza" to nomeCasa)),
                Frasi.t("cerca.scrivi_nome") + (membri?.takeIf { it > 0 }?.let { " " + Frasi.n("cerca.membri", it) } ?: ""),
            )
        }
        val locali = suggeriti?.locali.orEmpty()
        if (locali.isNotEmpty()) vicini(Frasi.t("cerca.suggeriti.istanza"), locali, riga)
        return
    }
    when {
        collegate == null -> {}
        collegate.isEmpty() -> item(key = "dove") {
            Gruppo(
                Frasi.t("cerca.dove"),
                righe = listOf { Detto(Frasi.t("cerca.nessun_collegamento", mapOf("amministrazione" to Frasi.t("cerca.amministrazione")))) },
            )
        }
        else -> {
            item(key = "dove") {
                Gruppo(
                    Frasi.t("cerca.dove"),
                    nota = Frasi.t("cerca.nomi_dichiarati"),
                    righe = collegate.map { c ->
                        {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Segni.Casa, contentDescription = null, modifier = Modifier.size(22.dp))
                                Text(c.declaredName.ifBlank { Frasi.t("cerca.senza_nome") }, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    },
                )
            }
            if (suggeriti != null) {
                if (suggeriti.remoti.isEmpty()) {
                    item(key = "lontani") {
                        Gruppo(
                            Frasi.t("cerca.suggeriti.rete"),
                            righe = listOf { Detto(perche(suggeriti.rete, Frasi.t("cerca.suggeriti.vuoto"))) },
                        )
                    }
                } else {
                    lontani(Frasi.t("cerca.suggeriti.rete"), suggeriti.remoti, riga)
                }
            }
        }
    }
}

private fun LazyListScope.trovati(lente: Modo, r: RisultatiRicerca, riga: DisegnaRiga) {
    if (r.locali.isNotEmpty()) vicini(Frasi.t(if (lente == Modo.Casa) "cerca.qui" else "cerca.qui_e_rete"), r.locali, riga)
    if (lente == Modo.Rete && r.remoti.isNotEmpty()) lontani(Frasi.t("cerca.altre_istanze"), r.remoti, riga)
    if (r.locali.isEmpty() && (lente == Modo.Casa || r.remoti.isEmpty())) {
        item(key = "nessuno") {
            AlCentro(
                Frasi.t("cerca.nessuno.titolo"),
                if (lente == Modo.Casa) {
                    Frasi.t("cerca.nessuno.istanza", mapOf("rete" to Frasi.t("cerca.nessuno.rete_lente")))
                } else {
                    perche(r.rete, Frasi.t("cerca.nessuno.rete"))
                },
            )
        }
    }
}

/**
 * Perché la rete non ha dato nessuno: nessun collegamento, una Casa che non ha
 * risposto, o persone che non hanno scelto di comparire. `ripiego` vale per
 * una Casa più vecchia, che l'esito non lo manda.
 */
private fun perche(esito: EsitoRete?, ripiego: String): String = when {
    esito == null -> ripiego
    esito.collegate == 0 -> Frasi.t("cerca.nessuno.nessuna_collegata")
    esito.senzaRisposta.isNotEmpty() -> Frasi.t(
        "cerca.nessuno.senza_risposta",
        mapOf("case" to esito.senzaRisposta.joinToString(", ") { it.ifBlank { Frasi.t("cerca.senza_nome_minuscolo") } }),
    )
    else -> Frasi.t("cerca.nessuno.invisibili")
}

/** Una persona trovata: si apre il suo profilo, o si segue da qui. */
@Composable
private fun RigaTrovata(
    chi: Chi,
    nome: String,
    sotto: String,
    foto: String?,
    seguito: Seguito?,
    io: Boolean,
    lavora: Boolean,
    libero: Boolean,
    onApri: () -> Unit,
    onSegui: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onApri).padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Volto(nome, chi.username, 44.dp, foto = foto)
        Column(Modifier.weight(1f)) {
            Text(
                nome.ifBlank { chi.username },
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                sotto,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        when {
            io -> {}
            lavora -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp)
            seguito?.state == "accettato" && seguito.leggibile -> Text(
                Frasi.t("cerca.lo_segui"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> {
                val pieno = seguito == null
                Button(
                    onClick = onSegui,
                    enabled = libero,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (pieno) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = if (pieno) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    modifier = Modifier.widthIn(max = 160.dp),
                ) {
                    Text(
                        when (seguito?.state) {
                            "accettato" -> Frasi.t("cerca.attiva_lettura")
                            "in_attesa" -> Frasi.t("cerca.in_attesa")
                            else -> Frasi.t("profilo.segui")
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}
