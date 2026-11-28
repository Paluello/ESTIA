// Le pagine che si aprono dalle Impostazioni: la Casa con chi la abita,
// l'invito (solo per chi amministra), la navigazione, e ciò che per ora si fa
// solo dal pannello della Casa. Come l'app iPhone.

package org.estia.app.schermate.struttura

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.selection.SelectionContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.estia.app.Casa
import org.estia.app.Frasi
import org.estia.app.InvitoCreato
import org.estia.app.aspetto.Piastrella
import org.estia.app.creaInvito
import org.estia.app.schermate.GruppoImpostazioni
import org.estia.app.schermate.PaginaSemplice
import org.estia.app.schermate.sociale.Volto

/** La Casa: la piastrella grande, il nome, chi la abita e con quale ruolo. */
@Composable
fun SchermataCasa(
    casa: Casa,
    persone: PersoneDellaCasa,
    onIndietro: () -> Unit,
    onPagina: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val istanza by casa.istanza.collectAsState()
    var avviso by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { persone.carica(casa) }
    val nome = istanza?.name?.takeIf { it.isNotBlank() } ?: Frasi.t("app_ui.casa")

    PaginaSemplice(nome, onIndietro, modifier) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            istanza?.publicKey?.let { Piastrella(it, lato = 96.dp) }
            Text(nome, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            val n = istanza?.memberCount ?: persone.persone.size
            Text(
                if (n == 1) Frasi.t("app_ui.persone.one", mapOf("n" to "$n")) else Frasi.t("app_ui.persone.other", mapOf("n" to "$n")),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            istanza?.description?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            }
            val amministra = casa.amministra
            OutlinedButton(
                onClick = { if (amministra) onPagina(Pagine.INVITO) else avviso = persone.avviso(Frasi.t("app_ui.solo_admin.invitare")) },
                modifier = Modifier.padding(top = 8.dp),
            ) {
                Icon(if (amministra) Icons.Filled.Add else Icons.Filled.Lock, contentDescription = null)
                Text(Frasi.t("app_ui.invita"), modifier = Modifier.padding(start = 8.dp))
            }
        }
        if (persone.persone.isNotEmpty()) {
            GruppoImpostazioni(Frasi.t("app_ui.persone.other", mapOf("n" to "${persone.persone.size}"))) {
                persone.persone.forEachIndexed { i, p ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(start = 64.dp))
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Volto(p.displayName, p.username, 36.dp)
                        Column(Modifier.weight(1f)) {
                            Text(p.displayName, style = MaterialTheme.typography.bodyLarge)
                            Text("@${p.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        val ruolo = when {
                            p.amministra -> Frasi.t("app_ui.ruolo.admin")
                            p.modera -> Frasi.t("app_ui.ruolo.moderatore")
                            else -> null
                        }
                        if (ruolo != null) {
                            Text(
                                ruolo,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier
                                    .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(50))
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    avviso?.let { AvvisoSoloAdmin(it) { avviso = null } }
}

/** Un invito per una persona: il link da mandare. Solo chi amministra arriva qui. */
@Composable
fun SchermataInvito(casa: Casa, onIndietro: () -> Unit, modifier: Modifier = Modifier) {
    val ambito = rememberCoroutineScope()
    val contesto = LocalContext.current
    var invito by remember { mutableStateOf<InvitoCreato?>(null) }
    var creo by remember { mutableStateOf(false) }
    var errore by remember { mutableStateOf(false) }

    PaginaSemplice(Frasi.t("app_ui.invita"), onIndietro, modifier) {
        Text(Frasi.t("app_ui.invito.spiega"), style = MaterialTheme.typography.bodyLarge)
        val fatto = invito
        if (fatto == null) {
            Button(
                onClick = {
                    creo = true
                    errore = false
                    ambito.launch {
                        try {
                            invito = casa.creaInvito()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            errore = true
                        } finally {
                            creo = false
                        }
                    }
                },
                enabled = !creo,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(Frasi.t(if (creo) "app_ui.invito.creo" else "app_ui.invito.crea")) }
            if (errore) {
                Text(Frasi.t("comune.non_ha_funzionato"), color = MaterialTheme.colorScheme.error)
            }
        } else {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectionContainer {
                        Text(fatto.joinUrl, style = MaterialTheme.typography.bodyLarge)
                    }
                    Text(
                        Frasi.t("app_ui.invito.vale"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Button(
                onClick = {
                    val manda = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, fatto.joinUrl)
                    }
                    contesto.startActivity(Intent.createChooser(manda, Frasi.t("app_ui.invito.manda")))
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Filled.Share, contentDescription = null)
                Text(Frasi.t("app_ui.invito.manda"), modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

/** Che cosa sta in alto a destra, e i gesti della bacheca. */
@Composable
fun SchermataNavigazione(casa: Casa, onIndietro: () -> Unit, modifier: Modifier = Modifier) {
    val inAlto by casa.inAlto.collectAsState()
    val scorri by casa.scorriLente.collectAsState()
    PaginaSemplice(Frasi.t("app_ui.navigazione"), onIndietro, modifier) {
        GruppoImpostazioni(Frasi.t("app_ui.navigazione.in_alto")) {
            listOf("cerca" to "nav.cerca", "notifiche" to "nav.notifiche").forEach { (voce, frase) ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .selectable(selected = inAlto == voce, role = Role.RadioButton, onClick = { casa.scegliInAlto(voce) })
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(Frasi.t(frase), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    RadioButton(selected = inAlto == voce, onClick = null)
                }
            }
        }
        Text(
            Frasi.t("app_ui.navigazione.in_alto.nota"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        GruppoImpostazioni(Frasi.t("app_ui.navigazione.bacheca")) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .selectable(selected = scorri, role = Role.Switch, onClick = { casa.scegliScorriLente(!scorri) })
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(Frasi.t("app_ui.navigazione.scorri"), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(checked = scorri, onCheckedChange = null)
            }
        }
    }
}

/** Una funzione di chi amministra che sul telefono non c'è ancora. */
@Composable
fun PaginaDalPannello(titolo: String, onIndietro: () -> Unit, modifier: Modifier = Modifier) {
    PaginaSemplice(titolo, onIndietro, modifier) {
        Box(Modifier.fillMaxWidth().padding(top = 48.dp), Alignment.Center) {
            Text(
                Frasi.t("app_ui.dal_pannello"),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
