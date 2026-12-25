// L'elenco delle conversazioni: l'avatar, il nome, l'ultima riga, l'ora,
// i non letti e la spunta del proprio ultimo messaggio. In alto la barra che
// si richiude scorrendo, con la ricerca; in basso il tasto per cominciare.

package org.estia.app.schermate.chat

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import org.estia.app.Casa
import org.estia.app.Frasi
import org.estia.app.PersonaDiCasa
import org.estia.app.aspetto.Lenti
import org.estia.app.aspetto.Segni
import org.estia.app.schermate.AttesaDelSi
import org.estia.app.schermate.Avviso
import org.estia.app.schermate.sociale.Volto
import org.estia.app.schermate.struttura.TastoIndietro
import org.estia.nucleo.Conversazione
import org.estia.nucleo.Io
import org.estia.nucleo.StatoMessaggio

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ElencoConversazioni(
    casa: Casa,
    conversazioni: List<Conversazione>,
    io: Io?,
    nomiCase: Map<String, String>,
    vicini: List<PersonaDiCasa>,
    stato: StatoElenco,
    aggiorno: Boolean,
    onAggiorna: () -> Unit,
    onRicontrolla: suspend () -> Unit,
    onApri: (Conversazione) -> Unit,
    onNuova: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var cerco by rememberSaveable { mutableStateOf(false) }
    var cerca by rememberSaveable { mutableStateOf("") }
    val barra = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val orologio = ricordaOrologio()
    // Come ogni chat: finché la Casa non risponde lo dice il titolo.
    val collegato by casa.ascolto.collegato.collectAsState()
    val fuocoRicerca = remember { FocusRequester() }

    fun smettiDiCercare() {
        cerco = false
        cerca = ""
    }
    BackHandler(enabled = cerco) { smettiDiCercare() }

    val chiave = cerca.trim().lowercase()
    val mostrate = if (chiave.isEmpty()) {
        conversazioni
    } else {
        conversazioni.filter { c ->
            nomeConversazione(c, io).lowercase().contains(chiave) ||
                c.membri.any { it.username.lowercase().contains(chiave) || it.nome.lowercase().contains(chiave) } ||
                c.ultimo?.testo?.lowercase()?.contains(chiave) == true
        }
    }

    Scaffold(
        modifier = modifier.nestedScroll(barra.nestedScrollConnection),
        topBar = {
            if (cerco) {
                LaunchedEffect(Unit) { runCatching { fuocoRicerca.requestFocus() } }
                TopAppBar(
                    navigationIcon = {
                        TastoIndietro({ smettiDiCercare() })
                    },
                    title = {
                        TextField(
                            value = cerca,
                            onValueChange = { cerca = it },
                            placeholder = { Text(Frasi.t("app_chat.cerca")) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                            ),
                            textStyle = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.fillMaxWidth().focusRequester(fuocoRicerca),
                        )
                    },
                    actions = {
                        if (cerca.isNotEmpty()) {
                            IconButton(onClick = { cerca = "" }) {
                                Icon(Segni.Chiudi, contentDescription = Frasi.t("comune.annulla"))
                            }
                        }
                    },
                )
            } else {
                LargeTopAppBar(
                    title = { Text(Frasi.t(if (collegato) "messaggi.titolo" else "app_chat.collegamento"), style = MaterialTheme.typography.headlineMedium) },
                    actions = {
                        if (io?.approvato == true && conversazioni.isNotEmpty()) {
                            IconButton(onClick = { cerco = true }) {
                                Icon(Segni.Cerca, contentDescription = Frasi.t("app_chat.cerca"))
                            }
                        }
                        // Apre «Nuovo messaggio», dove c'è anche «Nuovo gruppo».
                        if (io?.approvato == true) {
                            IconButton(onClick = onNuova) {
                                Icon(Segni.Scrivi, contentDescription = Frasi.t("app_messaggi.nuova_o_gruppo"))
                            }
                        }
                    },
                    // Il fondo resta quello della pagina, anche scorrendo.
                    colors = TopAppBarDefaults.largeTopAppBarColors(scrolledContainerColor = MaterialTheme.colorScheme.background),
                    scrollBehavior = barra,
                )
            }
        },
    ) { margini ->
        PullToRefreshBox(
            isRefreshing = aggiorno,
            onRefresh = onAggiorna,
            modifier = Modifier.padding(margini).fillMaxSize(),
        ) {
            when {
                // Finché aspetta il sì non c'è niente da elencare: si dice
                // perché, si mostra il codice, e dove andare a dirlo.
                io != null && !io.approvato -> LazyColumn(Modifier.fillMaxSize()) {
                    item(key = "attesa") {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                        ) {
                            AttesaDelSi(casa, io.codice, onRicontrolla = onRicontrolla, modifier = Modifier.padding(20.dp))
                        }
                    }
                }
                conversazioni.isEmpty() && stato == StatoElenco.Carico ->
                    Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                conversazioni.isEmpty() && stato == StatoElenco.Errore ->
                    Avviso(Frasi.t("app_chat.errore_elenco"), Frasi.t("comune.non_ha_funzionato"))
                conversazioni.isEmpty() -> Avviso(Frasi.t("app_chat.nessuna"), Frasi.t("app_chat.nessuna.testo"), Segni.Fumetto) {
                    Button(onClick = onNuova, modifier = Modifier.padding(top = 8.dp)) { Text(Frasi.t("app_nuovo.scrivi")) }
                }
                mostrate.isEmpty() -> Avviso(Frasi.t("app_chat.nessuna"), "")
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                    items(mostrate, key = { it.id }) { c ->
                        val altro = altroMembro(c, io)
                        RigaConversazione(
                            c,
                            io,
                            orologio,
                            // La foto arriva per chi abita la tua Casa; di chi abita altrove non ancora.
                            foto = altro?.takeIf { it.casa == io?.casa }?.let { a -> vicini.firstOrNull { it.username == a.username }?.avatarId },
                            casaAltrove = altro?.takeIf { it.casa != io?.casa }?.let { nomeCasa(nomiCase, it.casa) },
                        ) { onApri(c) }
                        HorizontalDivider(
                            Modifier.padding(start = 80.dp),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RigaConversazione(
    c: Conversazione,
    io: Io?,
    orologio: Orologio,
    foto: String?,
    casaAltrove: String?,
    onClick: () -> Unit,
) {
    val nome = nomeConversazione(c, io)
    val ultimo = c.ultimo
    val nonLetti = c.nonLetti.toInt()
    val tenue = MaterialTheme.colorScheme.onSurfaceVariant
    val quando = (ultimo?.creatoIl ?: c.ultimoMessaggioIl)?.let { orologio.inElenco(it) } ?: ""

    // L'ultima riga: «Tu: …» per i propri, il nome di chi scrive nei gruppi.
    val forte = MaterialTheme.colorScheme.onSurface
    val riga = buildAnnotatedString {
        if (ultimo == null) {
            // Un messaggio che questo telefono non ha ancora aperto: chi c'è.
            if (c.ultimoMessaggioIl == null) {
                append(Frasi.t("app_chat.nessun_messaggio"))
            } else if (c.gruppo) {
                append(c.membri.filter { it.id != io?.id }.joinToString(", ") { it.nome.ifBlank { it.username } })
            } else {
                altroMembro(c, io)?.let { append("@${it.username}") }
            }
        } else {
            val evento = fraseEvento(ultimo, c)
            if (evento != null) {
                append(evento)
            } else {
                val chi = when {
                    ultimo.mio -> Frasi.t("app_chat.tu")
                    c.gruppo -> nomeNellaConversazione(c, ultimo.mittente).split(" ").first()
                    else -> null
                }
                if (chi != null) {
                    withStyle(SpanStyle(color = forte)) { append("$chi: ") }
                }
                if (ultimo.stato == StatoMessaggio.LETTO) {
                    append(anteprima(ultimo).replace('\n', ' '))
                } else {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(anteprima(ultimo)) }
                }
            }
        }
    }

    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val altro = altroMembro(c, io)
        Volto(
            nome,
            altro?.username ?: c.id,
            52.dp,
            foto = foto,
            chiave = altro?.let { chiaveColore(it.username, it.casa, io) } ?: c.id,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (c.gruppo) {
                    Icon(Segni.Persone, contentDescription = null, tint = tenue, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                }
                Text(
                    nome,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (casaAltrove != null) {
                    Spacer(Modifier.width(6.dp))
                    TargaCasa(casaAltrove)
                }
                Spacer(Modifier.weight(1f))
                if (ultimo != null && ultimo.mio && ultimo.evento == null) {
                    Spacer(Modifier.width(6.dp))
                    SegnoConsegna(consegnaDi(ultimo, c.lettaFinoA), tenue)
                }
                if (quando.isNotEmpty()) {
                    Spacer(Modifier.width(4.dp))
                    Text(
                        quando,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (nonLetti > 0) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (nonLetti > 0) forte else tenue,
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    riga,
                    style = MaterialTheme.typography.bodyMedium,
                    color = tenue,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (nonLetti > 0) {
                    Spacer(Modifier.width(8.dp))
                    NonLetti(nonLetti)
                }
            }
        }
    }
}

/** La pillola dei non letti. */
@Composable
private fun NonLetti(quanti: Int) {
    Box(
        Modifier
            .defaultMinSize(minWidth = 22.dp, minHeight = 22.dp)
            .background(Lenti.rosso(), RoundedCornerShape(50))
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (quanti > 999) "999+" else "$quanti",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
    }
}
