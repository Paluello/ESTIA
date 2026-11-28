// Lo stato dell'app: se il telefono è già entrato in una Casa, e il
// collegamento con cui le parla. Tutto il resto lo chiedono le schermate.

package org.estia.app

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.estia.nucleo.Collegamento
import org.estia.nucleo.DomandaDiEntrare
import org.estia.nucleo.Sessioni

/**
 * La Casa ha risposto con uno stato che non è 2xx, o non ha risposto. Il
 * `motivo` è quello che ha detto il nucleo: finisce nella Diagnostica.
 */
class ErroreCasa(val stato: Int?, val codice: String?, val motivo: String? = null) :
    Exception(if (stato == null) "casa: ${motivo ?: "irraggiungibile"}" else "casa: $stato $codice")

/** Una cosa andata storta, per la pagina Diagnostica: quando, dove, perché. */
data class Inciampo(val quando: Long, val dove: String, val motivo: String)

/**
 * La lente con cui si guarda ESTIA (come `modo.ts` del web): la **Casa**, che
 * non esce di qui, e la **Rete**, che raggiunge chi ti segue. Decide il feed,
 * dove si cerca e chi leggerà un post nuovo.
 */
enum class Modo(val feed: String, val scope: String, val ambito: String) {
    Casa("locale", "local", "istanza"),
    Rete("seguiti", "followers", "rete"),
}

sealed interface Fase {
    data object Avvio : Fase
    data object Ingresso : Fase

    /**
     * Ha chiesto di entrare con un invito, e l'amministratore non ha ancora
     * deciso: appena dice di sì, questa chiave è dentro.
     */
    data object InAttesa : Fase
    data object Dentro : Fase

    /** La cassaforte non si apre: le chiavi non avrebbero dove stare. */
    data class Guasto(val motivo: String) : Fase
}

class Casa(applicazione: Application) : AndroidViewModel(applicazione) {
    private val json = Json { ignoreUnknownKeys = true }
    private var collegamento: Collegamento? = null
    private var cassaforte: Cassaforte? = null

    /** Le conversazioni MLS, aperte la prima volta che servono. */
    private var sessioni: Sessioni? = null

    /**
     * Gli ultimi errori, i più recenti in cima: si leggono in Impostazioni →
     * Diagnostica e si copiano, per capire da lontano che cosa non va.
     */
    private val _inciampi = MutableStateFlow<List<Inciampo>>(emptyList())
    val inciampi: StateFlow<List<Inciampo>> = _inciampi.asStateFlow()

    fun annota(dove: String, e: Throwable) {
        val motivo = (e as? ErroreCasa)?.let { it.motivo ?: it.message } ?: "${e.javaClass.simpleName}: ${e.message}"
        android.util.Log.w("estia", "$dove: $motivo")
        _inciampi.value = (listOf(Inciampo(System.currentTimeMillis(), dove, motivo)) + _inciampi.value).take(40)
    }

    /** La chiave pubblica di questo telefono e quella della Casa, per la Diagnostica. */
    fun chiavi(): Pair<String?, String?> = collegamento.let { it?.chiavePubblica() to it?.casa() }
    private val serraturaSessioni = Mutex()

    private val _fase = MutableStateFlow<Fase>(Fase.Avvio)
    val fase: StateFlow<Fase> = _fase.asStateFlow()

    private val _utente = MutableStateFlow<Utente?>(null)
    val utente: StateFlow<Utente?> = _utente.asStateFlow()

    /** La lente scelta, ricordata sul telefono come il web la ricorda nel browser. */
    private val preferenze = applicazione.getSharedPreferences("estia", android.content.Context.MODE_PRIVATE)
    private val _modo = MutableStateFlow(
        runCatching { Modo.valueOf(preferenze.getString("modo", null) ?: "") }.getOrDefault(Modo.Casa),
    )
    val modo: StateFlow<Modo> = _modo.asStateFlow()

    fun scegliModo(nuovo: Modo) {
        _modo.value = nuovo
        preferenze.edit().putString("modo", nuovo.name).apply()
    }

    /**
     * Che cosa sta in alto a destra («cerca» o «notifiche»): l'altra va nella
     * barra in basso. Si sceglie in Impostazioni → Navigazione.
     */
    private val _inAlto = MutableStateFlow(preferenze.getString("in_alto", null) ?: "cerca")
    val inAlto: StateFlow<String> = _inAlto.asStateFlow()

    fun scegliInAlto(voce: String) {
        _inAlto.value = voce
        preferenze.edit().putString("in_alto", voce).apply()
    }

    /** Un colpo di dito di lato sulla bacheca passa da Casa a Rete. */
    private val _scorriLente = MutableStateFlow(preferenze.getBoolean("scorri_lente", true))
    val scorriLente: StateFlow<Boolean> = _scorriLente.asStateFlow()

    fun scegliScorriLente(acceso: Boolean) {
        _scorriLente.value = acceso
        preferenze.edit().putBoolean("scorri_lente", acceso).apply()
    }

    /** Chi amministra la Casa può invitare, accogliere, cambiare la rete. */
    val amministra: Boolean get() = _utente.value?.role == "instance_admin"

    /** Il nome e i membri della Casa, per i testi che la nominano. */
    private val _istanza = MutableStateFlow<IstanzaPubblica?>(null)
    val istanza: StateFlow<IstanzaPubblica?> = _istanza.asStateFlow()

    /** Le immagini già scese dal filo, finché si è dentro. */
    val immagini = Immagini(this)

    /** Un collegamento `estia://ingresso` arrivato da fuori, per la schermata d'ingresso. */
    val collegamentoArrivato = MutableStateFlow<String?>(null)

    /** L'app si vede: l'attesa lunga delle novità gira solo allora. */
    private val _primoPiano = MutableStateFlow(false)
    val primoPiano: StateFlow<Boolean> = _primoPiano.asStateFlow()

    /** Le novità delle conversazioni, una sola attesa lunga per tutta l'app. */
    val ascolto = Ascolto(viewModelScope, ::sessioniPronte, ::annota) { _fase.first { it == Fase.Dentro } }

    /** I messaggi scritti che stanno partendo, o che non sono partiti. */
    val posta = Posta(viewModelScope, ::sessioniPronte, ::annota)

    /** Da `onStart` e `onStop` dell'attività. */
    fun inPrimoPiano(attivo: Boolean) {
        _primoPiano.value = attivo
        if (attivo) ascolto.avvia() else ascolto.ferma()
    }

    init {
        viewModelScope.launch {
            try {
                val aperta = withContext(Dispatchers.IO) { Cassaforte(getApplication()) }
                cassaforte = aperta
                val aperto = Collegamento.apri(aperta)
                collegamento = aperto
                when {
                    aperto.casa() != null -> {
                        _fase.value = Fase.Dentro
                        aggiornaUtente()
                    }
                    aperto.inAttesa() != null -> {
                        _fase.value = Fase.InAttesa
                        aspetta()
                    }
                    else -> _fase.value = Fase.Ingresso
                }
            } catch (e: Exception) {
                annota("avvio", e)
                _fase.value = Fase.Guasto(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    suspend fun entra(testo: String) {
        val aperto = collegamento ?: throw ErroreCasa(null, null)
        val ingresso = aperto.entra(testo.trim(), "${Build.MANUFACTURER} ${Build.MODEL}".trim())
        _utente.value = runCatching { json.decodeFromString(Utente.serializer(), ingresso.utente) }.getOrNull()
        _fase.value = Fase.Dentro
        aggiornaUtente()
    }

    /**
     * La domanda con il QR d'invito (`estia://invito`), per chi non è ancora
     * membro. Se la Casa la registra si aspetta l'amministratore.
     */
    suspend fun chiediDiEntrare(testo: String, username: String, password: String, nome: String, messaggio: String) {
        val aperto = collegamento ?: throw ErroreCasa(null, null)
        aperto.chiediDiEntrare(
            testo.trim(),
            DomandaDiEntrare(
                username = username,
                password = password,
                nome = nome.ifBlank { null },
                messaggio = messaggio.ifBlank { null },
            ),
            "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
        )
        _fase.value = Fase.InAttesa
        aspetta()
    }

    /** Se l'amministratore ha già detto di sì. Non dice mai di no: la Casa non lo dice. */
    suspend fun controllaRichiesta() {
        val aperto = collegamento ?: return
        if (_fase.value != Fase.InAttesa) return
        val ingresso = runCatching { aperto.controllaRichiesta() }
            .onFailure { annota("attesa del sì", it) }
            .getOrNull() ?: return
        _utente.value = runCatching { json.decodeFromString(Utente.serializer(), ingresso.utente) }.getOrNull()
        _fase.value = Fase.Dentro
        aggiornaUtente()
    }

    fun smettiDiAspettare() {
        runCatching { collegamento?.dimenticaRichiesta() }
        attesa?.cancel()
        _fase.value = Fase.Ingresso
    }

    private var attesa: Job? = null

    /** Riprova ogni cinque secondi finché la fase resta «in attesa»: il sì deve vedersi subito. */
    private fun aspetta() {
        attesa?.cancel()
        attesa = viewModelScope.launch {
            while (_fase.value == Fase.InAttesa) {
                delay(5_000)
                controllaRichiesta()
            }
        }
    }

    fun esci() {
        viewModelScope.launch {
            ascolto.ferma()
            posta.svuota()
            runCatching { collegamento?.dimenticaCasa() }
            serraturaSessioni.withLock { sessioni = null }
            // Le immagini sono materiale della sessione: non restano a chi entra dopo.
            immagini.dimentica()
            _istanza.value = null
            if (_primoPiano.value) ascolto.avvia()
            _utente.value = null
            _fase.value = Fase.Ingresso
        }
    }

    /**
     * Una richiesta dell'API dei membri, sul filo verso la Casa: qualunque
     * metodo, con un corpo JSON se c'è.
     */
    suspend fun <T> chiedi(tipo: KSerializer<T>, metodo: String, percorso: String, corpo: JsonElement? = null): T {
        val testo = manda(metodo, percorso, corpo).decodeToString()
        return json.decodeFromString(tipo, testo)
    }

    /** Come `chiedi`, per le rotte che non rispondono niente da leggere (204). */
    suspend fun fai(metodo: String, percorso: String, corpo: JsonElement? = null) {
        manda(metodo, percorso, corpo)
    }

    private suspend fun manda(metodo: String, percorso: String, corpo: JsonElement?): ByteArray {
        val intestazioni = buildMap {
            put("accept", "application/json")
            if (corpo != null) put("content-type", "application/json")
        }
        return grezza(metodo, percorso, intestazioni, corpo?.toString()?.encodeToByteArray() ?: ByteArray(0))
    }

    /** I byte di una risposta così come arrivano: un'immagine, per esempio. */
    suspend fun scarica(percorso: String): ByteArray = grezza("GET", percorso, emptyMap(), ByteArray(0))

    /**
     * Un'immagine già compressa sale come corpo della richiesta, senza nome
     * di file (come `uploadMedia` del web, ADR 0011): il formato la Casa lo
     * legge dai byte.
     */
    suspend fun caricaImmagine(byte: ByteArray, tipo: String): MediaCaricato {
        val risposta = grezza("POST", "/api/v1/media", mapOf("accept" to "application/json", "content-type" to tipo), byte)
        return json.decodeFromString(MediaCaricato.serializer(), risposta.decodeToString())
    }

    private suspend fun grezza(
        metodo: String,
        percorso: String,
        intestazioni: Map<String, String>,
        corpo: ByteArray,
    ): ByteArray {
        val aperto = collegamento ?: throw ErroreCasa(null, null)
        val risposta = try {
            aperto.chiedi(metodo, percorso, intestazioni, corpo)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            val errore = ErroreCasa(null, null, "${e.javaClass.simpleName}: ${e.message}")
            annota("$metodo ${percorso.substringBefore('?')}", errore)
            throw errore
        }
        val stato = risposta.stato.toInt()
        if (stato !in 200..299) {
            val codice = runCatching {
                json.parseToJsonElement(risposta.corpo.decodeToString()).jsonObject["code"]?.jsonPrimitive?.contentOrNull
            }.getOrNull()
            val errore = ErroreCasa(stato, codice)
            annota("$metodo ${percorso.substringBefore('?')}", errore)
            throw errore
        }
        return risposta.corpo
    }

    /**
     * Prepara il dispositivo per le conversazioni (identità MLS, chiave di
     * firma, KeyPackage) la prima volta, poi restituisce sempre le stesse.
     */
    suspend fun sessioniPronte(): Sessioni = serraturaSessioni.withLock {
        sessioni ?: run {
            val aperto = collegamento ?: throw ErroreCasa(null, null)
            val deposito = cassaforte ?: throw ErroreCasa(null, null)
            try {
                Sessioni.apri(aperto, deposito).also { sessioni = it }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                annota("apertura delle conversazioni", e)
                throw e
            }
        }
    }

    private suspend fun aggiornaUtente() {
        runCatching { chiedi(Utente.serializer(), "GET", "/api/v1/auth/me") }
            .onSuccess { _utente.value = it }
            .onFailure { if (it !is ErroreCasa) annota("chi sei", it) }
        aggiornaIstanza()
    }

    /** Di nuovo chi sei, quando la Casa non aveva risposto. */
    fun riprovaUtente() {
        viewModelScope.launch { aggiornaUtente() }
    }

    suspend fun aggiornaIstanza() {
        runCatching { chiedi(IstanzaPubblica.serializer(), "GET", "/api/v1/instance") }.onSuccess { _istanza.value = it }
    }

    /** Dopo «Modifica profilo»: il nome nuovo deve vedersi ovunque. */
    fun rinomina(nome: String) {
        _utente.value = _utente.value?.copy(displayName = nome)
    }
}
