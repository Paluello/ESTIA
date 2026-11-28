// Dentro la Casa: la barra di navigazione di Material 3 con cinque voci —
// Home, Messaggi, Scrivi al centro, Cerca, Profilo — e una schermata per
// scheda (ADR 0051 §1). «Scrivi» non è una scheda: apre il foglio per un post
// nuovo sopra quella in cui si è. Ogni scheda tiene la sua pila (un profilo
// aperto dalla bacheca, le impostazioni dal proprio profilo): toccare di
// nuovo la scheda in cui si è torna alla sua radice.

package org.estia.app.schermate

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import org.estia.app.Casa
import org.estia.app.Frasi
import org.estia.app.schermate.sociale.Bozza
import org.estia.app.schermate.sociale.Cerca
import org.estia.app.schermate.sociale.Chi
import org.estia.app.schermate.sociale.Crea
import org.estia.app.schermate.sociale.ModificaProfilo
import org.estia.app.schermate.sociale.SchermataPersona

/** Le quattro schede vere; «Scrivi» sta in mezzo ma non è una di loro. */
private enum class Voce { Home, Messaggi, Cerca, Profilo }

private data class Scheda(val frase: String, val piena: ImageVector, val vuota: ImageVector, val voce: Voce?)

private val schede = listOf(
    Scheda("nav.home", Icons.Filled.Home, Icons.Outlined.Home, Voce.Home),
    Scheda("nav.messaggi", Icons.Filled.Email, Icons.Outlined.Email, Voce.Messaggi),
    Scheda("nav.crea", Icons.Filled.Add, Icons.Filled.Add, null),
    Scheda("nav.cerca", Icons.Filled.Search, Icons.Outlined.Search, Voce.Cerca),
    Scheda("nav.profilo", Icons.Filled.AccountCircle, Icons.Outlined.AccountCircle, Voce.Profilo),
)

/*
 * Una tappa nella pila di una scheda, scritta come testo perché si salvi con
 * lo stato dell'attività: «p|chiave|nome» un profilo («-» per la chiave di
 * casa), «impostazioni», «modifica».
 */
private fun tappaPersona(chi: Chi) = "p|${chi.instanceKey ?: "-"}|${chi.username}"

private fun personaDi(tappa: String): Chi? {
    val parti = tappa.split("|", limit = 3)
    if (parti.size != 3 || parti[0] != "p") return null
    return Chi(parti[2], parti[1].takeIf { it != "-" })
}

private const val IMPOSTAZIONI = "impostazioni"
private const val MODIFICA = "modifica"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Dentro(casa: Casa) {
    var scelta by rememberSaveable { mutableStateOf(Voce.Home) }
    var pile by rememberSaveable { mutableStateOf(mapOf<Voce, List<String>>()) }
    var scrivo by rememberSaveable { mutableStateOf(false) }
    // Dentro una conversazione la barra si toglie: sotto c'è il campo per scrivere.
    var inConversazione by remember { mutableStateOf(false) }
    var nonLetti by remember { mutableIntStateOf(0) }
    var versioneProfilo by remember { mutableIntStateOf(0) }
    val io by casa.utente.collectAsState()
    val ambito = rememberCoroutineScope()
    val bozza = remember { Bozza(ambito) }
    val bacheca = remember { StatoBacheca() }
    val custodia = rememberSaveableStateHolder()

    val pila = pile[scelta].orEmpty()
    fun apri(tappa: String) {
        pile = pile + (scelta to (pila + tappa))
    }
    fun indietro() {
        pile = pile + (scelta to pila.dropLast(1))
    }
    val apriPersona: (Chi) -> Unit = { chi ->
        // Il proprio nome porta al proprio profilo, non a una copia nella pila.
        if (chi.instanceKey == null && chi.username == io?.username) {
            scelta = Voce.Profilo
            pile = pile + (Voce.Profilo to emptyList())
        } else {
            apri(tappaPersona(chi))
        }
    }

    // I non letti per il segno sulla voce Messaggi: all'inizio, a ogni novità
    // e quando si esce da una conversazione (che li ha appena letti).
    val contaNonLetti: suspend () -> Unit = remember {
        {
            try {
                val sessioni = casa.sessioniPronte()
                if (sessioni.io().approvato) nonLetti = sessioni.conversazioni().sumOf { it.nonLetti.toInt() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Il segno resta com'era: lo correggerà la prossima novità.
            }
        }
    }
    LaunchedEffect(Unit) {
        contaNonLetti()
        casa.ascolto.cambiamenti.collectLatest {
            delay(500)
            contaNonLetti()
        }
    }
    LaunchedEffect(scelta, inConversazione) {
        if (!inConversazione) contaNonLetti()
    }

    if (pila.isNotEmpty()) BackHandler { indietro() }
    // Da un'altra scheda, il tasto indietro riporta alla bacheca prima di uscire.
    if (pila.isEmpty() && scelta != Voce.Home && !(scelta == Voce.Messaggi && inConversazione)) {
        BackHandler { scelta = Voce.Home }
    }

    val modificaAperta = pila.lastOrNull() == MODIFICA
    Scaffold(
        // I margini di sistema li prendono le barre in alto di ogni scheda.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            AnimatedVisibility(
                visible = !(scelta == Voce.Messaggi && inConversazione) && !modificaAperta,
                enter = expandVertically(expandFrom = Alignment.Top),
                exit = shrinkVertically(shrinkTowards = Alignment.Top),
            ) {
                NavigationBar {
                    schede.forEach { scheda ->
                        val etichetta = Frasi.t(scheda.frase)
                        val voce = scheda.voce
                        if (voce == null) {
                            NavigationBarItem(
                                selected = false,
                                onClick = { scrivo = true },
                                icon = { TastoScrivi(etichetta) },
                            )
                        } else {
                            val attiva = scelta == voce
                            NavigationBarItem(
                                selected = attiva,
                                onClick = {
                                    if (attiva) pile = pile + (voce to emptyList()) else scelta = voce
                                },
                                icon = {
                                    if (voce == Voce.Messaggi && nonLetti > 0) {
                                        BadgedBox(badge = { Badge { Text(if (nonLetti > 99) "99+" else "$nonLetti") } }) {
                                            Icon(if (attiva) scheda.piena else scheda.vuota, contentDescription = null)
                                        }
                                    } else {
                                        Icon(if (attiva) scheda.piena else scheda.vuota, contentDescription = null)
                                    }
                                },
                                label = { Text(etichetta) },
                            )
                        }
                    }
                }
            }
        },
    ) { margini ->
        val modificatore = Modifier.padding(margini).consumeWindowInsets(margini)
        AnimatedContent(
            targetState = scelta to pila.lastOrNull(),
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "scheda",
            modifier = modificatore,
        ) { (voce, tappa) ->
            // Lo stato salvabile di ogni schermata resta quando ci si torna.
            custodia.SaveableStateProvider("${voce.name}/${tappa ?: ""}") {
                val pieno = Modifier.fillMaxSize()
                val chi = tappa?.let(::personaDi)
                when {
                    chi != null -> SchermataPersona(
                        casa,
                        chi,
                        onIndietro = ::indietro,
                        onModifica = { apri(MODIFICA) },
                        onImpostazioni = { apri(IMPOSTAZIONI) },
                        onApriPersona = apriPersona,
                        modifier = pieno,
                    )
                    tappa == IMPOSTAZIONI -> Impostazioni(casa, onIndietro = ::indietro, modifier = pieno)
                    tappa == MODIFICA -> ModificaProfilo(
                        casa,
                        onChiudi = ::indietro,
                        onSalvato = {
                            versioneProfilo++
                            indietro()
                        },
                        modifier = pieno,
                    )
                    voce == Voce.Home -> Bacheca(
                        casa,
                        bacheca,
                        onCrea = { scrivo = true },
                        onApriPersona = apriPersona,
                        onCerca = { scelta = Voce.Cerca },
                        modifier = pieno,
                    )
                    voce == Voce.Messaggi -> Messaggi(casa, pieno, onAperta = { inConversazione = it })
                    voce == Voce.Cerca -> Cerca(casa, onApriPersona = apriPersona, modifier = pieno)
                    else -> {
                        val mio = io
                        if (mio == null) {
                            Box(pieno)
                        } else {
                            SchermataPersona(
                                casa,
                                Chi(mio.username),
                                onIndietro = null,
                                onModifica = { apri(MODIFICA) },
                                onImpostazioni = { apri(IMPOSTAZIONI) },
                                onApriPersona = apriPersona,
                                modifier = pieno,
                                versione = versioneProfilo,
                            )
                        }
                    }
                }
            }
        }
    }

    if (scrivo) {
        Crea(
            casa,
            bozza,
            onChiudi = { scrivo = false },
            onPubblicato = { post, destinazione ->
                scrivo = false
                // Si vede subito dove è andato: la bacheca, nella lente del post.
                bacheca.inCima(post, destinazione)
                casa.scegliModo(destinazione)
                scelta = Voce.Home
                pile = pile + (Voce.Home to emptyList())
                versioneProfilo++
            },
        )
    }
}

/** «Scrivi», al centro: un tasto pieno nell'accento, più grande delle altre voci. */
@Composable
private fun TastoScrivi(etichetta: String) {
    Surface(
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        shape = RoundedCornerShape(16.dp),
        shadowElevation = 2.dp,
        modifier = Modifier
            .size(width = 56.dp, height = 40.dp)
            .semantics { contentDescription = etichetta },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(26.dp))
        }
    }
}
