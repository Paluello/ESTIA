// Le impostazioni, fatte come quelle dell'iPhone: in cima chi sei, poi gruppi
// di righe con l'icona colorata, il valore di adesso e la freccetta. Ogni riga
// apre una pagina vera. Le funzioni di chi amministra restano visibili anche a
// chi non amministra, spente e con il lucchetto, e toccandole dicono a chi
// chiedere.

package org.estia.app.schermate

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.estia.app.Casa
import org.estia.app.Frasi
import org.estia.app.RischioDiUscire
import org.estia.app.aspetto.Aspetto
import org.estia.app.aspetto.ColoreIcona
import org.estia.app.aspetto.Freccetta
import org.estia.app.aspetto.Segni
import org.estia.app.mioProfilo
import org.estia.app.schermate.sociale.Volto
import org.estia.app.schermate.sociale.nomeDiQuesta
import org.estia.app.schermate.struttura.AvvisoSoloAdmin
import org.estia.app.schermate.struttura.Pagine
import org.estia.app.schermate.struttura.PersoneDellaCasa
import org.estia.app.schermate.struttura.RigaImpostazione
import org.estia.app.schermate.struttura.TastoIndietro
import org.estia.app.sveglia.RigaNotifiche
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
                navigationIcon = { TastoIndietro(onIndietro) },
                title = { Text(titolo, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() }) },
            )
        },
    ) { margini ->
        Column(
            Modifier
                .padding(margini)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                content = contenuto,
            )
        }
    }
}

/** Un gruppo di righe nel suo riquadro, con il titolo piccolo sopra e la nota sotto. */
@Composable
internal fun GruppoImpostazioni(titolo: String? = null, nota: String? = null, righe: @Composable ColumnScope.() -> Unit) {
    Column {
        if (titolo != null) {
            Text(
                titolo,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 7.dp).semantics { heading() },
            )
        }
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer),
            content = righe,
        )
        if (nota != null) {
            Text(
                nota,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 7.dp),
            )
        }
    }
}

/** La riga sottile fra una voce e l'altra: parte dove comincia il testo. */
@Composable
internal fun Divisore(da: Dp = 58.dp) = HorizontalDivider(color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(start = da))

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
    val inciampi by casa.inciampi.collectAsState()
    var chiediConferma by remember { mutableStateOf(false) }
    var cambiaPassword by remember { mutableStateOf(false) }
    var eliminaAccount by remember { mutableStateOf(false) }
    var avviso by remember { mutableStateOf<String?>(null) }
    var presenza by remember { mutableStateOf<String?>(null) }
    // Gli altri dispositivi che aspettano un sì, e se questo lo aspetta ancora.
    var richieste by remember { mutableIntStateOf(0) }
    var inAttesa by remember { mutableStateOf(false) }

    fun conta(elenco: List<MioDispositivo>) {
        richieste = elenco.count { !it.questo && it.stato == StatoDispositivo.IN_ATTESA }
        inAttesa = elenco.any { it.questo && it.stato == StatoDispositivo.IN_ATTESA }
    }

    LaunchedEffect(Unit) {
        launch { runCatching { casa.sessioniPronte().dispositivi() }.onSuccess { conta(it) } }
        launch { runCatching { casa.mioProfilo() }.onSuccess { presenza = it.presence } }
        persone.carica(casa)
    }

    /** Per chi amministra apre la pagina; per gli altri resta spenta e dice a chi chiedere. */
    @Composable
    fun Amministrazione(titolo: String, icona: ImageVector, colore: ColoreIcona, azione: String, pagina: String) {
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
            GruppoImpostazioni {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onPagina(Pagine.MODIFICA) }
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Volto(io.displayName, io.username, 60.dp, foto = io.avatarId)
                    Column(Modifier.weight(1f)) {
                        Text(io.displayName, style = MaterialTheme.typography.titleLarge.copy(fontSize = 21.sp))
                        Text(
                            Frasi.t("app_ui.impostazioni.profilo"),
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Freccetta()
                }
            }
        }

        GruppoImpostazioni {
            RigaImpostazione(
                Frasi.t("app_ui.chi_ti_trova"),
                Segni.Occhio,
                ColoreIcona.Ardesia,
                onClick = { onPagina(Pagine.PRESENZA) },
                valore = presenza?.let { Frasi.t(if (it == "non_presente") "app_ui.trovarti.casa" else "app_ui.trovarti.vicine") },
            )
            Divisore()
            RigaImpostazione(
                Frasi.t("app_dispositivi.titolo"),
                Segni.Telefono,
                ColoreIcona.Bosco,
                onClick = { onPagina(Pagine.DISPOSITIVI) },
                valore = when {
                    inAttesa -> Frasi.t("chiavi.in_attesa.titolo")
                    richieste > 0 -> Frasi.n("app_ui.da_approvare", richieste)
                    else -> null
                },
            )
        }

        GruppoImpostazioni {
            RigaImpostazione(
                nomeDiQuesta(casa),
                Segni.Casa,
                ColoreIcona.Grigio,
                onClick = { onPagina(Pagine.CASA) },
                valore = istanza?.memberCount?.let { Frasi.n("app_ui.persone", it) },
                chiave = istanza?.publicKey,
            )
            Divisore()
            RigaImpostazione(Frasi.t("app_ui.case_vicine"), Segni.Casa, ColoreIcona.Ocra, onClick = { onPagina(Pagine.CASE_VICINE) })
            Divisore()
            Amministrazione(
                Frasi.t("app_ui.invita"), Segni.PersonaPiu, ColoreIcona.Bosco, Frasi.t("app_ui.solo_admin.invitare"), Pagine.INVITO,
            )
            Divisore()
            Amministrazione(
                Frasi.t("inviti.chi_ha_chiesto"),
                Segni.Persone,
                ColoreIcona.Terracotta,
                Frasi.t("app_ui.solo_admin.accogliere"),
                Pagine.RICHIESTE,
            )
            Divisore()
            Amministrazione(
                Frasi.t("app_ui.rete_estia"), Segni.Globo, ColoreIcona.Ardesia, Frasi.t("app_ui.solo_admin.rete"), Pagine.DAL_PANNELLO_RETE,
            )
            Divisore()
            Amministrazione(
                Frasi.t("app_ui.copie"), Segni.Disco, ColoreIcona.Grigio, Frasi.t("app_ui.solo_admin.backup"), Pagine.DAL_PANNELLO_BACKUP,
            )
        }

        GruppoImpostazioni {
            RigaAspetto()
            Divisore()
            RigaNotifiche(casa)
        }

        GruppoImpostazioni {
            RigaImpostazione(
                Frasi.t("app_ui.diagnostica"),
                Segni.Battito,
                ColoreIcona.Grigio,
                onClick = { onPagina(Pagine.DIAGNOSTICA) },
                valore = if (inciampi.isEmpty()) null else inciampi.size.toString(),
            )
            Divisore()
            RigaImpostazione(
                Frasi.t("account.password.titolo"), Segni.Chiave, ColoreIcona.Grigio, onClick = { cambiaPassword = true }, apre = false,
            )
            Divisore()
            RigaImpostazione(
                Frasi.t("account.elimina.titolo"), Segni.Cestino, ColoreIcona.Rosso, onClick = { eliminaAccount = true }, apre = false,
            )
        }

        GruppoImpostazioni {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { chiediConferma = true }
                    .defaultMinSize(minHeight = 54.dp)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                Alignment.Center,
            ) {
                Text(
                    Frasi.t("dispositivi.esci_da_questo"),
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }

    if (cambiaPassword) CambiaPassword(casa) { cambiaPassword = false }
    if (eliminaAccount) EliminaAccount(casa) { eliminaAccount = false }

    avviso?.let { AvvisoSoloAdmin(it) { avviso = null } }

    if (chiediConferma) {
        // Prima di «Esci»: se è l'unico dispositivo, e se il codice c'è (ADR 0054).
        var rischio by remember { mutableStateOf<RischioDiUscire?>(null) }
        LaunchedEffect(Unit) { rischio = casa.rischioDiUscire() }
        rischio?.let { ConfermaUscita(casa, it) { chiediConferma = false } }
    }
}

/** Giorno, notte, o come il telefono: si sceglie da un menu sulla riga. */
@Composable
private fun RigaAspetto() {
    val contesto = LocalContext.current
    var aperto by remember { mutableStateOf(false) }
    Box {
        RigaImpostazione(
            Frasi.t("menu.aspetto"),
            Segni.MezzaLuna,
            ColoreIcona.Notte,
            onClick = { aperto = true },
            valore = Frasi.t(Aspetto.scelto.chiave),
            apre = false,
        )
        Box(Modifier.align(Alignment.BottomEnd).padding(end = 14.dp)) {
            DropdownMenu(aperto, onDismissRequest = { aperto = false }, shape = RoundedCornerShape(16.dp)) {
                Aspetto.entries.forEach { voce ->
                    DropdownMenuItem(
                        text = { Text(Frasi.t(voce.chiave), style = MaterialTheme.typography.bodyLarge) },
                        onClick = {
                            aperto = false
                            Aspetto.scegli(contesto, voce)
                        },
                        trailingIcon = {
                            if (voce == Aspetto.scelto) Icon(Segni.Fatto, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        modifier = Modifier.semantics { selected = voce == Aspetto.scelto },
                    )
                }
            }
        }
    }
}
