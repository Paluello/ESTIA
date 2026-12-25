// Dopo la domanda: chi ha chiesto di entrare aspetta la Casa, chi rientra
// aspetta di toccare il numero su un altro suo dispositivo (ADR 0054). L'app
// ricontrolla da sola; da qui si può solo ricontrollare subito o smettere.

package org.estia.app.schermate

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.estia.app.Casa
import org.estia.app.Frasi
import org.estia.app.Modo
import org.estia.app.aspetto.Lenti
import org.estia.app.aspetto.PulsanteLargo
import org.estia.app.aspetto.Segni
import org.estia.nucleo.EsitoAccesso

@Composable
fun SchermataInAttesa(casa: Casa) {
    val accesso by casa.accesso.collectAsState()
    when (val a = accesso) {
        null -> RichiestaInviata(casa)
        else -> ConfermaColNumero(casa, a)
    }
}

/** «Ho un invito»: la Casa deve ancora decidere. */
@Composable
private fun RichiestaInviata(casa: Casa) {
    var annulla by remember { mutableStateOf(false) }
    var controllo by remember { mutableStateOf(false) }
    var dettagli by remember { mutableStateOf(false) }
    val ambito = rememberCoroutineScope()
    PaginaDiPasso(
        "ingresso_app.attesa.titolo",
        "ingresso_passi.attesa.testo",
        onIndietro = null,
        destra = {
            TextButton(onClick = { annulla = true }) {
                Text(Frasi.t("ingresso_passi.attesa.annulla"), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            }
        },
        piede = {
            PulsanteLargo(
                Frasi.t("ingresso_app.attesa.controlla"),
                {
                    controllo = true
                    ambito.launch {
                        try {
                            casa.controllaRichiesta()
                        } finally {
                            controllo = false
                        }
                    }
                },
                acceso = !controllo,
                tenue = true,
            )
        },
    ) {
        Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Tappa(Stato.Fatta, "ingresso_passi.attesa.chiesto")
            Tappa(Stato.Adesso, "ingresso_passi.attesa.decide", "ingresso_passi.attesa.decide.nota")
            Tappa(Stato.Dopo, "ingresso_passi.attesa.entri")
        }
        // La Casa non dice mai di no (docs/ACCESSO_DEL_DISPOSITIVO.md): l'unica
        // cosa vera da dire è a chi chiedere.
        Text(
            Frasi.t("ingresso_passi.attesa.silenzio"),
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 21.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // Se qualcosa non va prima di entrare, le Impostazioni non ci sono ancora.
        PulsanteDiTesto("app_ui.diagnostica") { dettagli = !dettagli }
        if (dettagli) ContenutoDiagnostica(casa)
    }
    if (annulla) {
        AlertDialog(
            onDismissRequest = { annulla = false },
            title = { Text(Frasi.t("ingresso_passi.attesa.annulla.titolo")) },
            text = { Text(Frasi.t("ingresso_passi.attesa.annulla.testo")) },
            confirmButton = {
                TextButton(
                    onClick = casa::smettiDiAspettare,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(Frasi.t("ingresso_passi.attesa.annulla.si")) }
            },
            dismissButton = { TextButton(onClick = { annulla = false }) { Text(Frasi.t("ingresso_passi.attesa.annulla.no")) } },
        )
    }
}

private enum class Stato { Fatta, Adesso, Dopo }

@Composable
private fun Tappa(stato: Stato, titolo: String, nota: String? = null) {
    val quieto = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        when (stato) {
            Stato.Fatta -> Box(Modifier.size(24.dp).background(Lenti.bene(), CircleShape), Alignment.Center) {
                Icon(Segni.Fatto, contentDescription = null, tint = MaterialTheme.colorScheme.background, modifier = Modifier.size(16.dp))
            }
            Stato.Adesso -> Box(Modifier.size(24.dp).border(6.dp, Lenti.segno(Modo.Casa), CircleShape))
            Stato.Dopo -> Box(Modifier.size(24.dp).border(2.dp, quieto, CircleShape))
        }
        Column {
            Text(
                Frasi.t(titolo),
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp),
                fontWeight = FontWeight.Bold,
                color = if (stato == Stato.Dopo) quieto else MaterialTheme.colorScheme.onSurface,
            )
            if (nota != null) Text(Frasi.t(nota), style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp), color = quieto)
        }
    }
}

/** La Casa tiene l'accesso dieci minuti (ADR 0054). */
private const val VALE_MS = 600_000L

/**
 * «Ho già un account»: il numero da toccare sul dispositivo vecchio, e una
 * pagina a parte per chi un altro dispositivo non ce l'ha.
 */
@Composable
private fun ConfermaColNumero(casa: Casa, accesso: EsitoAccesso) {
    var senza by rememberSaveable { mutableStateOf(false) }
    var codice by remember { mutableStateOf(false) }
    // Scaduto, il numero non vale più e aspettare è inutile.
    val dal = rememberSaveable { System.currentTimeMillis() }
    var scaduto by remember { mutableStateOf(false) }
    LaunchedEffect(dal) {
        delay((dal + VALE_MS - System.currentTimeMillis()).coerceIn(0, VALE_MS))
        scaduto = true
    }
    val numero = accesso.numero
    val confermabile = numero != null && accesso.dispositivi.isNotEmpty()
    BackHandler(enabled = senza && confermabile && !scaduto) { senza = false }

    val annulla: @Composable () -> Unit = {
        TextButton(onClick = casa::smettiDiAspettare) {
            Text(Frasi.t("comune.annulla"), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        }
    }
    when {
        scaduto -> PaginaDiPasso(
            "ingresso_passi.scaduto.titolo",
            "ingresso_passi.scaduto.testo",
            onIndietro = null,
            piede = { PulsanteLargo(Frasi.t("ingresso_passi.scaduto.ricomincia"), casa::smettiDiAspettare) },
        ) {}
        confermabile && !senza -> PaginaDiPasso(
            "ingresso_passi.numero.titolo",
            "ingresso_passi.numero.testo",
            onIndietro = null,
            destra = annulla,
            piede = { PulsanteLargo(Frasi.t("ingresso_passi.numero.senza"), { senza = true }, tenue = true) },
        ) {
            val dice = Frasi.t("ingresso_app.conferma.numero", mapOf("numero" to "$numero"))
            Text(
                "$numero",
                style = MaterialTheme.typography.displayLarge.copy(fontSize = 112.sp, lineHeight = 116.sp),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp).semantics { contentDescription = dice },
            )
            Text(
                Frasi.t("ingresso_passi.numero.dove", mapOf("dispositivi" to accesso.dispositivi.joinToString(", "))),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 21.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        // Nessuno può confermare: si va dritti alle altre strade.
        else -> PaginaDiPasso(
            "ingresso_passi.senza.titolo",
            "ingresso_passi.senza.testo",
            onIndietro = if (confermabile) ({ senza = false }) else null,
            destra = annulla,
            piede = if (accesso.recupero) {
                { PulsanteLargo(Frasi.t("ingresso_app.conferma.usa_codice"), { codice = true }) }
            } else {
                null
            },
        ) {
            Strada(
                Segni.Chiave,
                "ingresso_passi.senza.codice",
                if (accesso.recupero) "ingresso_passi.senza.codice.nota" else "ingresso_passi.senza.codice.manca",
            )
            Strada(Segni.Persone, "ingresso_passi.senza.casa", "ingresso_passi.senza.casa.nota")
        }
    }
    if (codice) DialogoUsaCodice(casa) { codice = false }
}

@Composable
private fun Strada(segno: ImageVector, titolo: String, nota: String) {
    val quieto = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Icon(segno, contentDescription = null, tint = quieto, modifier = Modifier.size(26.dp))
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(Frasi.t(titolo), style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp), fontWeight = FontWeight.Bold)
            Text(Frasi.t(nota), style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 22.sp), color = quieto)
        }
    }
}
