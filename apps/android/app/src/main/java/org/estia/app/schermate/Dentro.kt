// Dentro la Casa, come l'app iPhone: una barra piatta attaccata al bordo, con
// cinque icone senza testo — Home, Messaggi (l'aereo di carta), +, Notifiche,
// Profilo. Il nome di ogni voce lo legge TalkBack. Il + sta al centro e fa una
// cosa sola, da ogni scheda: scrive un post. È giallo in Casa e ardesia in Rete.
//
// Ogni scheda tiene la sua pila (un profilo, un post aperto, le impostazioni):
// toccare di nuovo la scheda in cui si è torna alla sua radice. Trascinando dal
// bordo si vede già la pagina di sotto, come vuole Android.

package org.estia.app.schermate

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.estia.app.Casa
import org.estia.app.Frasi
import org.estia.app.Modo
import org.estia.app.aspetto.Lenti
import org.estia.app.aspetto.Segni
import org.estia.app.notificheNuove
import org.estia.app.schermate.sociale.Bozza
import org.estia.app.schermate.sociale.Cerca
import org.estia.app.schermate.sociale.Chi
import org.estia.app.schermate.sociale.Crea
import org.estia.app.schermate.sociale.LocalSociale
import org.estia.app.schermate.sociale.ModificaProfilo
import org.estia.app.schermate.sociale.MostraAvvisi
import org.estia.app.schermate.sociale.NovitaPost
import org.estia.app.schermate.sociale.PaginaPost
import org.estia.app.schermate.sociale.PostAperto
import org.estia.app.schermate.sociale.Presenza
import org.estia.app.schermate.sociale.SchermataNotifiche
import org.estia.app.schermate.sociale.SchermataPersona
import org.estia.app.schermate.sociale.Sociale
import org.estia.app.schermate.sociale.Vuoto
import org.estia.app.schermate.struttura.PaginaDalPannello
import org.estia.app.schermate.struttura.Pagine
import org.estia.app.schermate.struttura.PersoneDellaCasa
import org.estia.app.schermate.struttura.SchermataCasa
import org.estia.app.schermate.struttura.SchermataCasaVicina
import org.estia.app.schermate.struttura.SchermataCaseVicine
import org.estia.app.schermate.struttura.SchermataInvito
import org.estia.app.schermate.struttura.SchermataRichieste

/** Le quattro schede vere; «Scrivi» sta in mezzo ma non è una di loro. */
internal enum class Voce(val frase: String, val vuota: ImageVector, val piena: ImageVector) {
    Home("nav.home", Segni.Casa, Segni.CasaPiena),
    Messaggi("nav.messaggi", Segni.Aereo, Segni.AereoPieno),
    Notifiche("nav.notifiche", Segni.Campana, Segni.CampanaPiena),
    Profilo("nav.profilo", Segni.Persona, Segni.PersonaPiena),
}

/*
 * Una tappa nella pila di una scheda, scritta come testo perché si salvi con
 * lo stato dell'attività: «p|chiave|nome» un profilo («-» per la chiave di
 * casa), o una delle `Pagine`.
 */
private fun tappaPersona(chi: Chi) = "p|${chi.instanceKey ?: "-"}|${chi.username}"

private fun personaDi(tappa: String): Chi? {
    val parti = tappa.split("|", limit = 3)
    if (parti.size != 3 || parti[0] != "p") return null
    return Chi(parti[2], parti[1].takeIf { it != "-" })
}

/** Che cosa si sta guardando: la scheda, quanto in fondo alla pila, e la tappa. */
private data class Dove(val voce: Voce, val profondita: Int, val tappa: String?) {
    /** Dove si salva lo stato della pagina: due tappe uguali nella stessa pila sono due pagine. */
    val chiave get() = "${voce.name}/$profondita/${tappa.orEmpty()}"
}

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
    var nuove by remember { mutableIntStateOf(0) }
    val io by casa.utente.collectAsState()
    val modo by casa.modo.collectAsState()
    val ambito = rememberCoroutineScope()
    val bozza = remember { Bozza(ambito) }
    val inCasa = remember { StatoBacheca(Modo.Casa) }
    val inRete = remember { StatoBacheca(Modo.Rete) }
    val sociale = remember { Sociale() }
    val persone = remember { PersoneDellaCasa() }
    val custodia = rememberSaveableStateHolder()

    val pila = pile[scelta].orEmpty()
    val dove = Dove(scelta, pila.size, pila.lastOrNull())
    fun apri(tappa: String) {
        pile = pile + (scelta to pile[scelta].orEmpty() + tappa)
    }
    fun svuota(voce: Voce) {
        pile[voce].orEmpty().forEachIndexed { i, tappa -> custodia.removeState(Dove(voce, i + 1, tappa).chiave) }
        pile = pile + (voce to emptyList())
    }
    fun indietro() {
        val qui = pile[scelta].orEmpty()
        if (qui.isEmpty()) return
        // Riaprendola la pagina ricomincia da capo.
        custodia.removeState(Dove(scelta, qui.size, qui.last()).chiave)
        pile = pile + (scelta to qui.dropLast(1))
    }
    val apriPost: (PostAperto) -> Unit = { a ->
        sociale.post[a.post.id] = a.post
        a.commenti?.let { sociale.commenti[a.post.id] = it }
        apri(Pagine.post(a.post.id, a.fuoco, a.scrivi))
    }
    val apriPersona: (Chi) -> Unit = { chi ->
        // Il proprio nome porta al proprio profilo, non a una copia nella pila.
        if (chi.instanceKey == null && chi.username == io?.username) {
            svuota(Voce.Profilo)
            scelta = Voce.Profilo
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
        casa.ascolto.cambiamenti.collectLatest {
            delay(500)
            contaNonLetti()
        }
    }
    LaunchedEffect(scelta, inConversazione) {
        if (!inConversazione) contaNonLetti()
    }
    LaunchedEffect(Unit) { persone.carica(casa) }
    LaunchedEffect(Unit) { sociale.caricaRelazioni(casa) }
    LaunchedEffect(Unit) {
        NovitaPost.canale.collect {
            sociale.ascolta(it)
            inCasa.ascolta(it)
            inRete.ascolta(it)
        }
    }
    // Le novità dell'attività per il segno sulla campanella: ogni minuto.
    suspend fun contaNuove() {
        try {
            nuove = casa.notificheNuove().nuove
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Il segno resta com'era.
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            contaNuove()
            delay(60_000)
        }
    }
    // «Scrivi un messaggio» da un profilo, o «Vedi» sull'avviso.
    LaunchedEffect(sociale.scriviA) {
        if (sociale.scriviA != null) scelta = Voce.Messaggi
    }

    // Il gesto indietro: la pagina di sotto si vede già mentre si trascina.
    val stato = remember { SeekableTransitionState(dove) }
    val passaggio = rememberTransition(stato, label = "pagina")
    val prima = when {
        pila.isNotEmpty() -> Dove(scelta, pila.size - 1, pila.getOrNull(pila.size - 2))
        // Da un'altra scheda si torna alla bacheca prima di uscire.
        scelta != Voce.Home -> Dove(Voce.Home, pile[Voce.Home].orEmpty().size, pile[Voce.Home]?.lastOrNull())
        else -> null
    }
    LaunchedEffect(dove) {
        if (stato.currentState != dove) {
            stato.animateTo(dove)
        } else if (stato.targetState != dove) {
            // Il gesto è stato lasciato a metà: la pagina torna al suo posto.
            animate(stato.fraction, 0f, animationSpec = tween(180)) { f, _ -> launch { stato.seekTo(f) } }
            stato.snapTo(dove)
        }
    }
    PredictiveBackHandler(enabled = prima != null && !(scelta == Voce.Messaggi && inConversazione && pila.isEmpty())) { gesto ->
        val verso = prima ?: return@PredictiveBackHandler
        try {
            gesto.collect { stato.seekTo(it.progress, verso) }
        } catch (e: CancellationException) {
            ambito.launch {
                animate(stato.fraction, 0f, animationSpec = tween(180)) { f, _ -> launch { stato.seekTo(f) } }
                stato.snapTo(dove)
            }
            throw e
        }
        if (pila.isNotEmpty()) indietro() else scelta = Voce.Home
    }

    val barraVisibile = !(scelta == Voce.Messaggi && inConversazione && pila.isEmpty()) &&
        pila.lastOrNull().let { it != Pagine.MODIFICA && (it == null || Pagine.postDi(it) == null) }

    CompositionLocalProvider(LocalSociale provides sociale) {
        Scaffold(
            // I margini di sistema li prendono le barre in alto di ogni scheda.
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                AnimatedVisibility(
                    visible = barraVisibile,
                    enter = expandVertically(expandFrom = Alignment.Top),
                    exit = shrinkVertically(shrinkTowards = Alignment.Top),
                ) {
                    BarraSotto(
                        scelta,
                        modo,
                        nonLetti,
                        nuove,
                        onScegli = { if (it == scelta) svuota(it) else scelta = it },
                        onScrivi = { scrivo = true },
                    )
                }
            },
        ) { margini ->
            Box(Modifier.padding(margini).consumeWindowInsets(margini)) {
                val verso = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
                passaggio.AnimatedContent(
                    transitionSpec = {
                        val a = targetState
                        val da = initialState
                        when {
                            a.voce != da.voce -> fadeIn(tween(120)) togetherWith fadeOut(tween(120))
                            // Si entra: la pagina nuova arriva da destra, sopra quella di prima.
                            a.profondita > da.profondita ->
                                slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { verso * it } togetherWith
                                    slideOutHorizontally(tween(300, easing = FastOutSlowInEasing)) { -verso * it / 4 }
                            a.profondita < da.profondita ->
                                (
                                    slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { -verso * it / 4 } togetherWith
                                        slideOutHorizontally(tween(300, easing = FastOutSlowInEasing)) { verso * it }
                                    ).apply { targetContentZIndex = -1f }
                            else -> EnterTransition.None togetherWith ExitTransition.None
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                ) { qui ->
                    // Lo stato salvabile di ogni pagina resta quando ci si torna.
                    custodia.SaveableStateProvider(qui.chiave) {
                        val pieno = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
                        val tappa = qui.tappa
                        val chi = tappa?.let(::personaDi)
                        val post = tappa?.let(Pagine::postDi)
                        val vicina = tappa?.let(Pagine::vicinaDi)
                        when {
                            chi != null -> SchermataPersona(
                                casa,
                                chi,
                                onIndietro = ::indietro,
                                onPagina = ::apri,
                                onApriPersona = apriPersona,
                                onApriPost = apriPost,
                                onScrivi = { scrivo = true },
                                modifier = pieno,
                            )
                            post != null -> PaginaPost(
                                casa,
                                post.id,
                                post.fuoco,
                                scriviSubito = post.scrivi,
                                onIndietro = ::indietro,
                                onApriPost = apriPost,
                                onApriPersona = apriPersona,
                                modifier = pieno,
                            )
                            vicina != null -> SchermataCasaVicina(
                                casa,
                                vicina.first,
                                vicina.second,
                                onIndietro = ::indietro,
                                onApriPersona = apriPersona,
                                onApriPost = apriPost,
                                modifier = pieno,
                            )
                            tappa == Pagine.IMPOSTAZIONI -> Impostazioni(casa, persone, onIndietro = ::indietro, onPagina = ::apri, modifier = pieno)
                            tappa == Pagine.PRESENZA -> Presenza(
                                casa,
                                onIndietro = ::indietro,
                                onCambiata = { versioneProfilo++ },
                                modifier = pieno,
                            )
                            tappa == Pagine.MODIFICA -> ModificaProfilo(
                                casa,
                                onChiudi = ::indietro,
                                onSalvato = {
                                    versioneProfilo++
                                    indietro()
                                },
                                onPresenza = { apri(Pagine.PRESENZA) },
                                modifier = pieno,
                            )
                            tappa == Pagine.CERCA -> Cerca(casa, onApriPersona = apriPersona, modifier = pieno, onIndietro = ::indietro)
                            tappa == Pagine.CASA -> SchermataCasa(
                                casa,
                                persone,
                                onIndietro = ::indietro,
                                onPagina = ::apri,
                                onApriPersona = apriPersona,
                                modifier = pieno,
                            )
                            tappa == Pagine.CASE_VICINE -> SchermataCaseVicine(casa, onIndietro = ::indietro, onPagina = ::apri, modifier = pieno)
                            tappa == Pagine.RICHIESTE -> SchermataRichieste(casa, persone, onIndietro = ::indietro, modifier = pieno)
                            tappa == Pagine.INVITO -> SchermataInvito(casa, onIndietro = ::indietro, modifier = pieno)
                            tappa == Pagine.DIAGNOSTICA -> SchermataDiagnostica(casa, onIndietro = ::indietro, modifier = pieno)
                            tappa == Pagine.DISPOSITIVI -> ElencoDispositivi(casa, onIndietro = ::indietro, onCambiato = {}, modifier = pieno)
                            tappa == Pagine.DAL_PANNELLO_RETE -> PaginaDalPannello(Frasi.t("app_ui.rete_estia"), ::indietro, pieno)
                            tappa == Pagine.DAL_PANNELLO_BACKUP -> PaginaDalPannello(Frasi.t("app_ui.copie"), ::indietro, pieno)
                            qui.voce == Voce.Home -> Bacheca(
                                casa,
                                inCasa,
                                inRete,
                                onScrivi = { scrivo = true },
                                onApriPersona = apriPersona,
                                onApriPost = apriPost,
                                onPagina = ::apri,
                                modifier = pieno,
                            )
                            qui.voce == Voce.Messaggi -> Messaggi(
                                casa,
                                pieno,
                                onAperta = { inConversazione = it },
                                onApriPersona = apriPersona,
                                onApriPost = apriPost,
                            )
                            qui.voce == Voce.Notifiche -> SchermataNotifiche(
                                casa,
                                onApriPostId = { id, risposta -> apri(Pagine.post(id, risposta)) },
                                onApriPersona = apriPersona,
                                onViste = { ambito.launch { contaNuove() } },
                                modifier = pieno,
                            )
                            else -> {
                                val mio = io
                                if (mio == null) {
                                    // La Casa non ha ancora detto chi sei: le impostazioni
                                    // e l'uscita restano, anche con la Casa spenta.
                                    ProfiloSenzaCasa(casa, onImpostazioni = { apri(Pagine.IMPOSTAZIONI) }, modifier = pieno)
                                } else {
                                    SchermataPersona(
                                        casa,
                                        Chi(mio.username),
                                        onIndietro = null,
                                        onPagina = ::apri,
                                        onApriPersona = apriPersona,
                                        onApriPost = apriPost,
                                        onScrivi = { scrivo = true },
                                        modifier = pieno,
                                        versione = versioneProfilo,
                                    )
                                }
                            }
                        }
                    }
                }
                MostraAvvisi(sociale, Modifier.align(Alignment.BottomCenter)) { sociale.scriviA = it }
            }
        }

        // Il foglio sale dal basso, sopra tutto, e scende quando si chiude.
        AnimatedVisibility(
            scrivo,
            enter = slideInVertically(tween(320, easing = FastOutSlowInEasing)) { it },
            exit = slideOutVertically(tween(250, easing = FastOutSlowInEasing)) { it },
        ) {
            Crea(
                casa,
                bozza,
                onChiudi = { scrivo = false },
                onPubblicato = { post, destinazione ->
                    scrivo = false
                    // Si vede subito dove è andato: la bacheca, nella lente del post.
                    (if (destinazione == Modo.Casa) inCasa else inRete).accogli(post, ambito)
                    casa.scegliModo(destinazione)
                    svuota(Voce.Home)
                    scelta = Voce.Home
                    versioneProfilo++
                },
            )
        }
        // «Ho già un account» da un altro dispositivo (ADR 0054), e il codice di
        // recupero da salvare dopo il primo ingresso.
        RichiesteDiAccesso(casa)
        InvitoAlCodice(casa)
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ProfiloSenzaCasa(casa: Casa, onImpostazioni: () -> Unit, modifier: Modifier) {
    Scaffold(
        modifier = modifier,
        topBar = {
            androidx.compose.material3.TopAppBar(
                title = { Text(Frasi.t("nav.profilo")) },
                actions = {
                    androidx.compose.material3.IconButton(onClick = onImpostazioni) {
                        Icon(Segni.Ingranaggio, contentDescription = Frasi.t("nav.impostazioni"))
                    }
                },
            )
        },
    ) { dentro ->
        Vuoto(
            Frasi.t("comune.istanza_irraggiungibile"),
            modifier = Modifier.padding(dentro),
            azione = { TextButton(onClick = casa::riprovaUtente) { Text(Frasi.t("app_chat.riprova")) } },
        )
    }
}

/** La barra in basso: piatta, attaccata al bordo, solo icone. */
@Composable
internal fun BarraSotto(
    scelta: Voce,
    modo: Modo,
    messaggi: Int,
    notifiche: Int,
    onScegli: (Voce) -> Unit,
    onScrivi: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).navigationBarsPadding()) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp)) {
            @Composable
            fun scheda(voce: Voce, conto: Int = 0) {
                val attiva = scelta == voce
                TastoBarra(
                    if (attiva) voce.piena else voce.vuota,
                    // Il numero lo dice anche TalkBack.
                    Frasi.t(voce.frase) + if (conto > 0) ", $conto" else "",
                    attiva,
                    conto = conto,
                    modifier = Modifier.weight(1f),
                ) { onScegli(voce) }
            }
            scheda(Voce.Home)
            scheda(Voce.Messaggi, messaggi)
            TastoBarra(
                Segni.Piu,
                Frasi.t("nav.crea"),
                attiva = false,
                colore = Lenti.segno(modo),
                lato = 28,
                ruolo = Role.Button,
                modifier = Modifier.weight(1f),
                onClick = onScrivi,
            )
            scheda(Voce.Notifiche, notifiche)
            scheda(Voce.Profilo)
        }
    }
}

@Composable
private fun TastoBarra(
    icona: ImageVector,
    nome: String,
    attiva: Boolean,
    modifier: Modifier = Modifier,
    conto: Int = 0,
    colore: Color = MaterialTheme.colorScheme.onSurface,
    lato: Int = 25,
    ruolo: Role = Role.Tab,
    onClick: () -> Unit,
) {
    val tocco = remember { MutableInteractionSource() }
    val premuto by tocco.collectIsPressedAsState()
    // La pastiglia si apre sotto l'icona scelta, come nella barra di Material.
    val pastiglia by animateFloatAsState(if (attiva || premuto) 1f else 0f, tween(200), label = "pastiglia")
    Box(
        modifier.height(64.dp).selectable(selected = attiva, interactionSource = tocco, indication = null, role = ruolo, onClick = onClick),
        Alignment.Center,
    ) {
        Box(
            Modifier
                .size(60.dp, 34.dp)
                .graphicsLayer {
                    alpha = pastiglia
                    scaleX = 0.4f + 0.6f * pastiglia
                }
                .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
        )
        Icon(icona, contentDescription = nome, tint = colore, modifier = Modifier.size(lato.dp))
        if (conto > 0) {
            Box(
                Modifier
                    .offset(x = 13.dp, y = (-11).dp)
                    .widthIn(min = 18.dp)
                    .height(18.dp)
                    .background(Lenti.rosso(), CircleShape)
                    .padding(horizontal = 5.dp),
                Alignment.Center,
            ) {
                Text(
                    if (conto > 99) "99+" else "$conto",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.sp),
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
            }
        }
    }
}
