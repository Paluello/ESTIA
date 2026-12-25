// La stretta di mano fra due persone (ADR 0053): il blocco nel profilo, e la
// pagina sua. Lì a sinistra c'è il pavimento della tua Casa, a destra quello
// dell'altra: dicendo di sì si toccano.

package org.estia.app.schermate.sociale

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.estia.app.Casa
import org.estia.app.ErroreCasa
import org.estia.app.Frasi
import org.estia.app.PaginaPersona
import org.estia.app.Stretta
import org.estia.app.aspetto.Parole
import org.estia.app.aspetto.Pavimento
import org.estia.app.aspetto.PulsanteLargo
import org.estia.app.aspetto.Segni
import org.estia.app.sciogliLaStretta
import org.estia.app.tendiLaMano

private fun erroreStretta(e: Exception): String =
    Frasi.t(if ((e as? ErroreCasa)?.codice == "serve_follow_reciproco") "errori.serve_follow_reciproco" else "comune.non_ha_funzionato")

/**
 * La stretta con questa persona. Tre gradini: si segue, ci si segue a vicenda,
 * ci si stringe la mano. Solo l'ultimo apre la chat fra Case diverse e i
 * gruppi. Chi abita la stessa Casa ha la stretta di base, e qui non c'è niente
 * da dire.
 */
@Composable
internal fun BloccoStretta(casa: Casa, chi: Chi, p: PaginaPersona, stretta: Stretta, onCambiata: () -> Unit) {
    if (stretta.base) return
    val chiave = chi.instanceKey ?: "locale"
    var lavoro by remember { mutableStateOf(false) }
    var errore by remember { mutableStateOf<String?>(null) }
    var chiediSciogli by remember { mutableStateOf(false) }
    var pagina by remember { mutableStateOf(false) }
    val ambito = rememberCoroutineScope()
    val nome = mapOf("nome" to p.displayName)

    fun sciogli() {
        if (lavoro) return
        lavoro = true
        errore = null
        ambito.launch {
            try {
                casa.sciogliLaStretta(chiave, chi.username)
                onCambiata()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errore = erroreStretta(e)
            } finally {
                lavoro = false
            }
        }
    }

    Column {
        if (stretta.stato == "possibile" || stretta.stato == "ricevuta") {
            PulsanteLargo(Frasi.t("stretta.stringi"), { pagina = true }, icona = IconeSociali.Mano, acceso = !lavoro, modifier = Modifier.padding(bottom = 8.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                when (stretta.stato) {
                    "stretta" -> stretta.il?.let(::meseEAnno)?.let { Frasi.t("stretta.stretta_da", mapOf("quando" to it)) } ?: Frasi.t("stretta.stretta")
                    "tesa" -> Frasi.t("stretta.tesa", nome)
                    "ricevuta" -> Frasi.t("stretta.ricevuta", nome)
                    "possibile" -> Frasi.t("stretta.possibile")
                    else -> Frasi.t("stretta.nessuna")
                },
                style = Filo.carattere,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (stretta.stato == "tesa" || stretta.stato == "stretta") {
                TextButton(onClick = { if (stretta.stato == "tesa") sciogli() else chiediSciogli = true }, enabled = !lavoro) {
                    Text(Frasi.t(if (stretta.stato == "tesa") "stretta.ritira" else "stretta.sciogli"), style = Filo.nome, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
        errore?.let { Text(it, style = Filo.conto, color = MaterialTheme.colorScheme.error) }
    }

    if (chiediSciogli) {
        AlertDialog(
            onDismissRequest = { chiediSciogli = false },
            title = { Text(Frasi.t("app_ui.sciogli.titolo", nome)) },
            text = { Text(Frasi.t("app_ui.sciogli.testo")) },
            confirmButton = {
                TextButton(onClick = {
                    chiediSciogli = false
                    sciogli()
                }) { Text(Frasi.t("stretta.sciogli"), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { chiediSciogli = false }) { Text(Frasi.t("comune.annulla")) } },
        )
    }
    if (pagina) {
        var fatta by remember { mutableStateOf(false) }
        val chiudi = {
            pagina = false
            if (fatta) onCambiata()
        }
        Dialog(onDismissRequest = chiudi, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            PaginaStretta(casa, chi, p, onFatta = { fatta = true }, onChiudi = chiudi)
        }
    }
}

@Composable
internal fun PaginaStretta(casa: Casa, chi: Chi, p: PaginaPersona, onFatta: () -> Unit, onChiudi: () -> Unit) {
    // Dopo il sì: «stretta» se l'altra mano c'era già, «tesa» se si aspetta.
    var esito by remember { mutableStateOf<String?>(null) }
    var lavoro by remember { mutableStateOf(false) }
    var errore by remember { mutableStateOf<String?>(null) }
    val ambito = rememberCoroutineScope()
    val vista = LocalView.current
    val nome = mapOf("nome" to p.displayName)

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Pavimenti(casa, chi, p, unite = esito == "stretta", onChiudi)
        Column(
            Modifier.fillMaxSize().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (esito) {
                null -> Parole(Frasi.t("app_ui.stretta.titolo", nome), Frasi.t("app_ui.stretta.testo", mapOf("casa" to nomeDiQuesta(casa))))
                "stretta" -> Parole(Frasi.t("app_ui.stretta.fatta"), Frasi.t("app_ui.stretta.fatta.testo", nome))
                else -> Parole(Frasi.t("app_ui.stretta.tesa"), Frasi.t("stretta.tesa", nome))
            }
            errore?.let { Text(it, style = Filo.carattere, color = MaterialTheme.colorScheme.error) }
            Spacer(Modifier.weight(1f))
            if (esito != null) {
                PulsanteLargo(Frasi.t("app_ui.ho_capito"), onChiudi)
            } else {
                PulsanteLargo(
                    Frasi.t("stretta.stringi"),
                    {
                        lavoro = true
                        errore = null
                        ambito.launch {
                            try {
                                val nuova = casa.tendiLaMano(chi.instanceKey ?: "locale", chi.username)
                                onFatta()
                                esito = nuova.stato
                                vista.tocco(true)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                errore = erroreStretta(e)
                            } finally {
                                lavoro = false
                            }
                        }
                    },
                    acceso = !lavoro,
                )
                TextButton(onClick = onChiudi, modifier = Modifier.fillMaxWidth()) {
                    Text(Frasi.t("app_ui.non_ora"), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

/** Le due metà: fra loro resta una striscia bianca finché le mani non si stringono. */
@Composable
private fun ColumnScope.Pavimenti(casa: Casa, chi: Chi, p: PaginaPersona, unite: Boolean, onChiudi: () -> Unit) {
    val io by casa.utente.collectAsState()
    val istanza by casa.istanza.collectAsState()
    val molla = spring<androidx.compose.ui.unit.Dp>(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow)
    val distanza by animateDpAsState(if (unite) 0.dp else 26.dp, molla, label = "pavimenti")
    val mani by animateDpAsState(if (unite) 48.dp else 95.dp, molla, label = "mani")
    val sfondo = MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 420.dp).fillMaxHeight().clipToBounds(), Alignment.Center) {
        Row(Modifier.fillMaxSize()) {
            listOf(istanza?.publicKey to -distanza, (chi.instanceKey ?: istanza?.publicKey) to distanza).forEach { (chiave, x) ->
                val meta = Modifier.weight(1f).fillMaxHeight().offset(x = x)
                if (chiave != null) Pavimento(chiave, meta) else Box(meta.background(MaterialTheme.colorScheme.surfaceContainer))
            }
        }
        Row(Modifier.padding(top = 40.dp)) {
            val cerchio = Modifier.background(sfondo, CircleShape).padding(5.dp)
            Box {
                io?.let { Volto(it.displayName, it.username, 104.dp, Modifier.offset(x = -mani).then(cerchio), foto = it.avatarId) }
                Volto(p.displayName, p.username, 104.dp, Modifier.offset(x = mani).then(cerchio), foto = p.avatarId)
            }
        }
        Surface(onClick = onChiudi, shape = CircleShape, color = sfondo, modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(8.dp).size(44.dp)) {
            Box(contentAlignment = Alignment.Center) { Icon(Segni.Chiudi, contentDescription = Frasi.t("comune.chiudi")) }
        }
    }
}
