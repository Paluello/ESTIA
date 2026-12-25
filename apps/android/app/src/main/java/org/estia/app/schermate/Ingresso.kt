// L'ingresso, un passo alla volta, come sull'iPhone: ogni pagina chiede una
// cosa sola, e si torna indietro con la freccia o col gesto.
//
// Due strade (ADR 0054): «Ho un invito», per chi chiede di entrare, e «Ho già
// un account», con il QR della Casa, nome e password. Il QR si inquadra
// dall'app (`Scanner`) o con la fotocamera del telefono, che apre `estia://…`;
// oppure si incolla il collegamento. Qualunque QR arrivi, ognuno porta alla
// sua pagina, anche se si è presa l'altra strada.

package org.estia.app.schermate

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.estia.app.Casa
import org.estia.app.Frasi
import org.estia.app.aspetto.Pavimento
import org.estia.app.aspetto.PulsanteLargo
import org.estia.app.aspetto.Segni
import org.estia.nucleo.ErroreNucleo

/** Le pagine dopo il benvenuto. */
internal enum class Passo {
    /** Aprire l'invito, poi le tre domande. */
    Invito, Nome, Password, Presentati,

    /** Trovare la Casa, poi nome utente e password di sempre. */
    Rientra, Credenziali,
}

/**
 * Un collegamento di ESTIA, anche in mezzo ad altro testo: chi riceve un
 * invito copia spesso il messaggio intero.
 */
internal data class CollegamentoIngresso(val porta: Porta, val testo: String) {
    enum class Porta {
        /** `estia://casa`: dice solo dov'è la Casa. */
        Casa,

        /** `estia://invito`: chi non è ancora membro chiede di entrare. */
        Invito,

        /** `estia://ingresso`: il QR «Aggiungi un dispositivo», che entra da sé. */
        Dispositivo,
    }

    companion object {
        private val forma = Regex("""estia://(casa|invito|ingresso)\?[^\s<>"«»]+""")

        fun leggi(testo: String): CollegamentoIngresso? {
            val trovato = forma.find(testo) ?: return null
            val porta = when (trovato.groupValues[1]) {
                "casa" -> Porta.Casa
                "invito" -> Porta.Invito
                else -> Porta.Dispositivo
            }
            return CollegamentoIngresso(porta, trovato.value)
        }
    }
}

/**
 * La forma di un nome utente, come `USERNAME_PATTERN` in packages/contracts:
 * la Casa controlla comunque, qui serve a dirlo prima di mandare.
 */
internal object NomeUtente {
    private val forma = Regex("^[a-z0-9][a-z0-9_.-]{1,30}[a-z0-9]$")
    private val accenti = Regex("\\p{Mn}+")
    private val altro = Regex("[^a-z0-9]+")

    fun vale(testo: String): Boolean = forma.matches(testo)

    /** «Sara Lodi» diventa «sara.lodi». */
    fun proposto(nome: String): String = Normalizer.normalize(nome, Normalizer.Form.NFD)
        .replace(accenti, "")
        .lowercase(Locale.ROOT)
        .replace(altro, ".")
        .trim('.')
        .take(32)
        .trimEnd('.')
}

private const val PASSWORD_MINIMA = 12

private enum class Spiegazione(val titolo: String, vararg val paragrafi: String) {
    SenzaInvito(
        "ingresso_passi.senza_invito.titolo",
        "ingresso_passi.senza_invito.uno",
        "ingresso_passi.senza_invito.due",
        "ingresso_passi.senza_invito.tre",
    ),
    SenzaQr("ingresso_passi.senza_qr.titolo", "ingresso_passi.senza_qr.uno", "ingresso_passi.senza_qr.due", "ingresso_passi.senza_qr.tre"),
    Dimenticata("ingresso_passi.dimenticata.titolo", "ingresso_passi.dimenticata.uno", "ingresso_passi.dimenticata.due"),
}

@Composable
fun SchermataIngresso(casa: Casa) = Ingresso(casa, emptyList())

/** `inizio` serve alle foto di prova: di solito si parte dal benvenuto. */
@Composable
internal fun Ingresso(casa: Casa, inizio: List<Passo>) {
    var percorso by rememberSaveable { mutableStateOf(inizio) }
    var collegamento by rememberSaveable { mutableStateOf("") }
    // Ciò che si sta scrivendo nel campo, prima che diventi un collegamento.
    var incollato by rememberSaveable { mutableStateOf("") }
    var nome by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    // Il nome utente segue il nome finché non lo si tocca.
    var usernameScelto by rememberSaveable { mutableStateOf(false) }
    // La password non si scrive nello stato che Android conserva.
    var password by remember { mutableStateOf("") }
    var messaggio by rememberSaveable { mutableStateOf("") }
    var inCorso by remember { mutableStateOf(false) }
    var errore by remember { mutableStateOf<String?>(null) }
    var scanner by remember { mutableStateOf(false) }
    var spiega by remember { mutableStateOf<Spiegazione?>(null) }
    val ambito = rememberCoroutineScope()
    val arrivato by casa.collegamentoArrivato.collectAsState()

    LaunchedEffect(Unit) {
        // Android ha chiuso l'app a metà: la password va scritta di nuovo.
        if (percorso.lastOrNull() == Passo.Presentati && password.isEmpty()) percorso = percorso - Passo.Presentati
    }

    fun vai(passo: Passo) {
        // Due tocchi veloci non aprono due pagine.
        if (percorso.lastOrNull() == passo) return
        errore = null
        percorso = percorso + passo
    }

    /** Torna a una pagina di prima, con l'errore da mostrare lì. */
    fun torna(passi: List<Passo>, testo: String) {
        percorso = passi
        errore = testo
    }

    fun indietro() {
        if (inCorso) return
        errore = null
        percorso = percorso.dropLast(1)
    }

    /** Una chiamata alla Casa alla volta, con l'errore detto da chi la fa. */
    fun prova(azione: suspend () -> Unit, seFallisce: (Exception) -> Unit) {
        if (inCorso) return
        inCorso = true
        errore = null
        ambito.launch {
            try {
                azione()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                seFallisce(e)
            } finally {
                inCorso = false
            }
        }
    }

    /** Il QR «Aggiungi un dispositivo». */
    fun entra() = prova({ casa.entra(collegamento) }) { e ->
        // La Casa non dice perché ha rifiutato, e nemmeno l'app lo inventa.
        errore = Frasi.t(
            if (e is ErroreNucleo.CodiceNonAccettato || e is ErroreNucleo.Formato) {
                "ingresso_app.non_accettato"
            } else {
                "ingresso_app.non_raggiungibile"
            },
        )
    }

    fun chiediDiEntrare() = prova({
        casa.chiediDiEntrare(collegamento, username, password, nome.trim(), messaggio.trim())
    }) { e ->
        when {
            e is ErroreNucleo.Casa && codiceDellaCasa(e) == "username_taken" ->
                torna(listOf(Passo.Invito, Passo.Nome), Frasi.t("errori.username_taken"))
            e is ErroreNucleo.Casa && codiceDellaCasa(e) == "invite_requests_full" -> errore = Frasi.t("errori.invite_requests_full")
            e is ErroreNucleo.InvitoNonAccettato || e is ErroreNucleo.Formato || e is ErroreNucleo.Casa ->
                torna(listOf(Passo.Invito), Frasi.t("ingresso_app.invito.non_accettato"))
            else -> errore = Frasi.t("ingresso_app.non_raggiungibile")
        }
    }

    fun entraNellAccount() = prova({ casa.accedi(collegamento, username, password) }) { e ->
        when {
            e is ErroreNucleo.Formato -> torna(listOf(Passo.Rientra), Frasi.t("ingresso_app.account.casa_non_valida"))
            e is ErroreNucleo.Casa && codiceDellaCasa(e) == "invalid_credentials" -> errore = Frasi.t("errori.invalid_credentials")
            else -> errore = Frasi.t("ingresso_app.non_raggiungibile")
        }
    }

    /** Un collegamento inquadrato, incollato o aperto da fuori. */
    fun arriva(testo: String) {
        if (inCorso) return
        errore = null
        val letto = CollegamentoIngresso.leggi(testo)
        if (letto == null) {
            incollato = testo
            val dove = percorso.lastOrNull()
            torna(
                if (dove == Passo.Invito || dove == Passo.Rientra) percorso else listOf(Passo.Invito),
                Frasi.t("ingresso_passi.non_estia"),
            )
            return
        }
        incollato = ""
        collegamento = letto.testo
        when (letto.porta) {
            CollegamentoIngresso.Porta.Casa -> percorso = listOf(Passo.Rientra, Passo.Credenziali)
            // Con un account, anche un invito dice soltanto dov'è la Casa.
            CollegamentoIngresso.Porta.Invito -> percorso =
                if (percorso.firstOrNull() == Passo.Rientra) listOf(Passo.Rientra, Passo.Credenziali) else listOf(Passo.Invito, Passo.Nome)
            CollegamentoIngresso.Porta.Dispositivo -> {
                val dove = percorso.lastOrNull()
                if (dove != Passo.Invito && dove != Passo.Rientra) percorso = listOf(Passo.Rientra)
                entra()
            }
        }
    }

    LaunchedEffect(arrivato) {
        val testo = arrivato ?: return@LaunchedEffect
        casa.collegamentoArrivato.value = null
        arriva(testo)
    }

    BackHandler(enabled = percorso.isNotEmpty() && !scanner, onBack = ::indietro)

    val trova: @Composable ColumnScope.(String) -> Unit = { esempio ->
        PulsanteLargo(Frasi.t("ingresso_app.scanner.apri"), { scanner = true }, acceso = !inCorso, icona = Segni.Qr)
        CampoDiPasso(
            Frasi.t("ingresso_app.collegamento_incolla"),
            incollato,
            { incollato = it },
            esempio = esempio,
            acceso = !inCorso,
            tastiera = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Go,
            ),
            onInvio = { if (incollato.isNotBlank()) arriva(incollato) },
            accanto = { Incolla(acceso = !inCorso) { arriva(it) } },
        )
        if (inCorso) StoCollegando()
        errore?.let { AvvisoErrore(it) }
    }

    AnimatedContent(
        targetState = percorso,
        transitionSpec = {
            val avanti = targetState.size >= initialState.size
            val passo = tween<IntOffset>(300, easing = FastOutSlowInEasing)
            slideInHorizontally(passo) { if (avanti) it else -it / 4 } togetherWith
                slideOutHorizontally(passo) { if (avanti) -it / 4 else it } using null
        },
        contentKey = { it.lastOrNull() },
        label = "passo",
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
    ) { qui ->
        when (qui.lastOrNull()) {
            null -> Benvenuto(
                onInvito = { vai(Passo.Invito) },
                onAccount = { vai(Passo.Rientra) },
                onSenzaInvito = { spiega = Spiegazione.SenzaInvito },
            )
            Passo.Invito -> PaginaDiPasso("ingresso_passi.invito.titolo", "ingresso_passi.invito.testo", ::indietro) {
                trova("estia://invito?…")
            }
            Passo.Nome -> {
                val completo = nome.isNotBlank() && NomeUtente.vale(username) && errore == null
                val sulNome = remember { FocusRequester() }
                val sulloUsername = remember { FocusRequester() }
                LaunchedEffect(Unit) {
                    delay(350)
                    runCatching { if (errore != null) sulloUsername.requestFocus() else if (nome.isEmpty()) sulNome.requestFocus() }
                }
                PaginaDiPasso(
                    "ingresso_passi.nome.titolo",
                    "ingresso_passi.nome.testo",
                    ::indietro,
                    piede = { PulsanteLargo(Frasi.t("ingresso_app.account.continua"), { vai(Passo.Password) }, acceso = completo) },
                ) {
                    CampoDiPasso(
                        Frasi.t("ingresso_passi.nome.campo"),
                        nome,
                        {
                            nome = it
                            if (!usernameScelto) username = NomeUtente.proposto(it)
                        },
                        esempio = Frasi.t("ingresso_passi.nome.esempio"),
                        contenuto = ContentType.PersonFullName,
                        tastiera = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Next,
                        ),
                        fuoco = sulNome,
                    )
                    CampoDiPasso(
                        Frasi.t("ingresso_app.invito.username"),
                        username,
                        {
                            if (it != username) {
                                username = it.lowercase(Locale.ROOT)
                                usernameScelto = it.isNotEmpty()
                                errore = null
                            }
                        },
                        contenuto = ContentType.NewUsername,
                        tastiera = KeyboardOptions(
                            capitalization = KeyboardCapitalization.None,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Next,
                        ),
                        onInvio = { if (completo) vai(Passo.Password) },
                        fuoco = sulloUsername,
                        aiuto = errore?.let { Aiuto.No(it) }
                            ?: if (username.isEmpty() || NomeUtente.vale(username)) {
                                Aiuto.Testo(Frasi.t("ingresso_passi.username.aiuto"))
                            } else {
                                Aiuto.No(Frasi.t("ingresso_passi.username.non_vale"))
                            },
                    )
                }
            }
            Passo.Password -> {
                val basta = password.length >= PASSWORD_MINIMA
                PaginaDiPasso(
                    "ingresso_passi.password.titolo",
                    "ingresso_passi.password.testo",
                    ::indietro,
                    piede = { PulsanteLargo(Frasi.t("ingresso_app.account.continua"), { vai(Passo.Presentati) }, acceso = basta) },
                ) {
                    CampoPassword(
                        password,
                        { password = it },
                        nuova = true,
                        onInvio = { if (basta) vai(Passo.Presentati) },
                        fuocoSubito = true,
                        aiuto = when {
                            basta -> Aiuto.Si(Frasi.t("ingresso_passi.password.basta"))
                            password.isEmpty() -> Aiuto.Testo(Frasi.t("ingresso_passi.password.minimo"))
                            else -> Aiuto.Testo(Frasi.n("ingresso_passi.password.manca", PASSWORD_MINIMA - password.length))
                        },
                    )
                }
            }
            Passo.Presentati -> PaginaDiPasso(
                "ingresso_passi.presentati.titolo",
                "ingresso_passi.presentati.testo",
                ::indietro,
                piede = {
                    PulsanteCheAspetta("ingresso_passi.presentati.invia", "ingresso_app.invito.invio", inCorso, onClick = ::chiediDiEntrare)
                },
            ) {
                CampoDiPasso(
                    Frasi.t("ingresso_passi.presentati.campo"),
                    messaggio,
                    { messaggio = it },
                    esempio = Frasi.t("ingresso_passi.presentati.esempio"),
                    acceso = !inCorso,
                    righe = 4,
                    tastiera = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                errore?.let { AvvisoErrore(it) }
            }
            Passo.Rientra -> PaginaDiPasso("ingresso_passi.rientra.titolo", "ingresso_passi.rientra.testo", ::indietro) {
                trova("estia://casa?…")
                PulsanteDiTesto("ingresso_passi.senza_qr") { spiega = Spiegazione.SenzaQr }
            }
            Passo.Credenziali -> {
                val pronte = username.isNotBlank() && password.isNotEmpty() && !inCorso
                val sulloUsername = remember { FocusRequester() }
                LaunchedEffect(Unit) {
                    delay(350)
                    if (username.isEmpty()) runCatching { sulloUsername.requestFocus() }
                }
                PaginaDiPasso(
                    "ingresso_app.account.titolo",
                    "ingresso_passi.credenziali.testo",
                    ::indietro,
                    piede = {
                        PulsanteCheAspetta(
                            "ingresso_app.account.continua",
                            "ingresso_app.collego",
                            inCorso,
                            acceso = pronte,
                            onClick = ::entraNellAccount,
                        )
                    },
                ) {
                    CampoDiPasso(
                        Frasi.t("ingresso_app.invito.username"),
                        username,
                        { username = it },
                        contenuto = ContentType.Username,
                        acceso = !inCorso,
                        tastiera = KeyboardOptions(
                            capitalization = KeyboardCapitalization.None,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Next,
                        ),
                        fuoco = sulloUsername,
                    )
                    CampoPassword(
                        password,
                        { password = it },
                        nuova = false,
                        acceso = !inCorso,
                        onInvio = { if (pronte) entraNellAccount() },
                        aiuto = errore?.let { Aiuto.No(it) },
                    )
                    PulsanteDiTesto("ingresso_passi.dimenticata") { spiega = Spiegazione.Dimenticata }
                }
            }
        }
    }

    spiega?.let { quale -> FoglioSpiega(quale.titolo, quale.paragrafi.toList()) { spiega = null } }
    if (scanner) {
        Scanner(
            onChiudi = { scanner = false },
            onTrovato = {
                scanner = false
                arriva(it)
            },
        )
    }
}

@Composable
private fun Benvenuto(onInvito: () -> Unit, onAccount: () -> Unit, onSenzaInvito: () -> Unit) {
    val pulsanti: @Composable ColumnScope.() -> Unit = {
        PulsanteLargo(Frasi.t("ingresso_app.benvenuto.prima_volta"), onInvito)
        PulsanteLargo(Frasi.t("ingresso_app.benvenuto.ho_un_account"), onAccount, tenue = true)
        TextButton(onSenzaInvito, Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)) {
            Text(Frasi.t("ingresso_passi.senza_invito"), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        }
    }
    val fissi = piedeFisso()
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Pavimento("estia", Modifier.fillMaxWidth().height(300.dp))
            Column(
                Modifier.widthIn(max = LARGHEZZA).fillMaxWidth().padding(horizontal = 20.dp).padding(top = 28.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    Frasi.t("ingresso_passi.benvenuto.titolo"),
                    style = MaterialTheme.typography.headlineLarge.copy(fontSize = 36.sp, lineHeight = 41.sp),
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    Frasi.t("ingresso_passi.benvenuto.testo"),
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 19.sp, lineHeight = 26.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!fissi) pulsanti()
            }
        }
        if (fissi) Piede(pulsanti)
    }
}
