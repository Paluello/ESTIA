// Le impostazioni, dal ≡ in alto a sinistra di ogni scheda (studio
// dell'interfaccia del 28/11/2026): un elenco a gruppi con i quadrati
// colorati, poche voci, il valore attuale a destra. Ogni riga apre una pagina
// vera. Le funzioni di chi amministra restano visibili anche a chi non
// amministra, spente e con il lucchetto, e toccandole dicono a chi chiedere.

package org.estia.app.schermate

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.estia.app.Casa
import org.estia.app.Frasi
import org.estia.app.aspetto.Lenti
import org.estia.app.schermate.sociale.IconeSociali
import org.estia.app.schermate.sociale.Volto
import org.estia.app.schermate.struttura.AvvisoSoloAdmin
import org.estia.app.schermate.struttura.Pagine
import org.estia.app.schermate.struttura.PersoneDellaCasa
import org.estia.app.schermate.struttura.RigaImpostazione
import org.estia.nucleo.MioDispositivo
import org.estia.nucleo.StatoDispositivo

/** Una pagina con la freccia per tornare e il contenuto che scorre. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PaginaSemplice(
    titolo: String,
    onIndietro: () -> Unit,
    modifier: Modifier = Modifier,
    contenuto: @Composable ColumnScope.() -> Unit,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onIndietro) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = Frasi.t("comune.indietro"))
                    }
                },
                title = { Text(titolo) },
            )
        },
    ) { margini ->
        Column(
            Modifier
                .padding(margini)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            content = contenuto,
        )
    }
}

/** Un gruppo di righe, con il titolo piccolo sopra. */
@Composable
internal fun GruppoImpostazioni(titolo: String?, righe: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (titolo != null) {
            Text(
                titolo.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp),
            )
        }
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(content = righe)
        }
    }
}

@Composable
private fun Divisore() = HorizontalDivider(color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(start = 58.dp))

@Composable
fun Impostazioni(
    casa: Casa,
    persone: PersoneDellaCasa,
    onIndietro: () -> Unit,
    onPagina: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val utente by casa.utente.collectAsState()
    val istanza by casa.istanza.collectAsState()
    val inAlto by casa.inAlto.collectAsState()
    val inciampi by casa.inciampi.collectAsState()
    var chiediConferma by remember { mutableStateOf(false) }
    var cambiaPassword by remember { mutableStateOf(false) }
    var eliminaAccount by remember { mutableStateOf(false) }
    var avviso by remember { mutableStateOf<String?>(null) }
    // Gli altri dispositivi che aspettano un sì, e se questo lo aspetta ancora.
    var richieste by remember { mutableIntStateOf(0) }
    var inAttesa by remember { mutableStateOf(false) }

    fun conta(elenco: List<MioDispositivo>) {
        richieste = elenco.count { !it.questo && it.stato == StatoDispositivo.IN_ATTESA }
        inAttesa = elenco.any { it.questo && it.stato == StatoDispositivo.IN_ATTESA }
    }

    LaunchedEffect(Unit) {
        runCatching { casa.sessioniPronte().dispositivi() }.onSuccess { conta(it) }
        persone.carica(casa)
    }

    /** Per chi amministra apre la pagina; per gli altri resta spenta e dice a chi chiedere. */
    @Composable
    fun Amministrazione(titolo: String, icona: androidx.compose.ui.graphics.vector.ImageVector, colore: Color, azione: String, pagina: String) {
        val amministra = casa.amministra
        RigaImpostazione(
            titolo,
            icona,
            colore,
            onClick = { if (amministra) onPagina(pagina) else avviso = persone.avviso(azione) },
            spenta = !amministra,
        )
    }

    PaginaSemplice(Frasi.t("nav.impostazioni"), onIndietro, modifier) {
        utente?.let { io ->
            GruppoImpostazioni(null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onPagina(Pagine.MODIFICA) }
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Volto(io.displayName, io.username, 52.dp, foto = io.avatarId)
                    Column(Modifier.weight(1f)) {
                        Text(io.displayName, style = MaterialTheme.typography.titleLarge)
                        Text(
                            Frasi.t("app_ui.impostazioni.profilo"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                }
            }
        }

        GruppoImpostazioni(Frasi.t("app_ui.impostazioni.tu")) {
            RigaImpostazione(
                Frasi.t("app_dispositivi.titolo"),
                Icons.Filled.Lock,
                Lenti.bene(),
                onClick = { onPagina(Pagine.DISPOSITIVI) },
                valore = when {
                    inAttesa -> Frasi.t("chiavi.in_attesa.titolo")
                    richieste > 0 -> "$richieste"
                    else -> null
                },
            )
        }

        GruppoImpostazioni(Frasi.t("app_ui.impostazioni.casa")) {
            RigaImpostazione(
                istanza?.name?.takeIf { it.isNotBlank() } ?: Frasi.t("app_ui.casa"),
                Icons.Filled.Home,
                MaterialTheme.colorScheme.primary,
                onClick = { onPagina(Pagine.CASA) },
                valore = istanza?.memberCount?.let {
                    if (it == 1) Frasi.t("app_ui.persone.one", mapOf("n" to "$it")) else Frasi.t("app_ui.persone.other", mapOf("n" to "$it"))
                },
                chiave = istanza?.publicKey,
            )
            Divisore()
            Amministrazione(Frasi.t("app_ui.invita"), Icons.Filled.Add, Lenti.segno(org.estia.app.Modo.Casa), Frasi.t("app_ui.solo_admin.invitare"), Pagine.INVITO)
            Divisore()
            Amministrazione(Frasi.t("inviti.chi_ha_chiesto"), Icons.Filled.Person, Lenti.bene(), Frasi.t("app_ui.solo_admin.accogliere"), Pagine.RICHIESTE)
            Divisore()
            Amministrazione(Frasi.t("app_ui.rete_estia"), IconeSociali.Rete, Lenti.segno(org.estia.app.Modo.Rete), Frasi.t("app_ui.solo_admin.rete"), Pagine.DAL_PANNELLO_RETE)
            Divisore()
            Amministrazione(Frasi.t("app_ui.backup"), Icons.Filled.Build, MaterialTheme.colorScheme.onSurfaceVariant, Frasi.t("app_ui.solo_admin.backup"), Pagine.DAL_PANNELLO_BACKUP)
        }

        GruppoImpostazioni(Frasi.t("app_ui.impostazioni.app")) {
            RigaImpostazione(
                Frasi.t("app_ui.navigazione"),
                Icons.Filled.Menu,
                MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = { onPagina(Pagine.NAVIGAZIONE) },
                valore = Frasi.t(if (inAlto == "cerca") "nav.cerca" else "nav.notifiche"),
            )
            Divisore()
            org.estia.app.sveglia.RigaNotifiche(casa)
            Divisore()
            RigaImpostazione(
                Frasi.t("app_ui.diagnostica"),
                Icons.Filled.Build,
                MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = { onPagina(Pagine.DIAGNOSTICA) },
                valore = if (inciampi.isEmpty()) null else inciampi.size.toString(),
            )
        }

        GruppoImpostazioni(null) {
            TextButton(
                onClick = { chiediConferma = true },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth().padding(4.dp),
            ) {
                Text(Frasi.t("dispositivi.esci_da_questo"))
            }
            Divisore()
            TextButton(
                onClick = { cambiaPassword = true },
                modifier = Modifier.fillMaxWidth().padding(4.dp),
            ) {
                Text(Frasi.t("account.password.titolo"))
            }
            Divisore()
            TextButton(
                onClick = { eliminaAccount = true },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth().padding(4.dp),
            ) {
                Text(Frasi.t("account.elimina.pulsante"))
            }
        }
    }

    if (cambiaPassword) CambiaPassword(casa) { cambiaPassword = false }
    if (eliminaAccount) EliminaAccount(casa) { eliminaAccount = false }

    avviso?.let { AvvisoSoloAdmin(it) { avviso = null } }

    if (chiediConferma) {
        // Prima di «Esci»: se è l'unico dispositivo, e se il codice c'è (ADR 0054).
        var rischio by remember { mutableStateOf<org.estia.app.RischioDiUscire?>(null) }
        LaunchedEffect(Unit) { rischio = casa.rischioDiUscire() }
        rischio?.let { ConfermaUscita(casa, it) { chiediConferma = false } }
    }
}
