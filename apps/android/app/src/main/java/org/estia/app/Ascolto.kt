// Come le conversazioni arrivano e partono, a livello di sessione: un'attesa
// lunga sola (`novita` del nucleo) al posto delle letture ogni dieci secondi,
// e la posta in uscita che sopravvive alla schermata che l'ha scritta.
//
// Nessuna delle due tiene un testo oltre la vita dell'app: la posta in uscita
// sta in memoria, come l'anteprima del nucleo.

package org.estia.app

import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.estia.nucleo.ErroreNucleo
import org.estia.nucleo.Messaggio
import org.estia.nucleo.Sessioni

/**
 * Che cosa è cambiato: le conversazioni da rileggere, o `tutte` quando il
 * cursore non valeva più (o l'ascolto è appena ripartito) e si rilegge tutto.
 */
data class Cambiamenti(val conversazioni: Set<String>, val tutte: Boolean)

/**
 * L'attesa lunga delle novità, una sola per sessione, finché l'app è in primo
 * piano. Chi guarda una conversazione o l'elenco ascolta [cambiamenti] e
 * rilegge soltanto ciò che è cambiato.
 */
class Ascolto(
    private val ambito: CoroutineScope,
    private val sessioni: suspend () -> Sessioni,
    private val annota: (String, Throwable) -> Unit,
    private val dentro: suspend () -> Unit,
) {
    private val _cambiamenti = MutableSharedFlow<Cambiamenti>(
        extraBufferCapacity = 32,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val cambiamenti: SharedFlow<Cambiamenti> = _cambiamenti.asSharedFlow()

    /** `false` mentre l'attesa lunga non riesce: la conversazione dice «in collegamento». */
    private val _collegato = MutableStateFlow(true)
    val collegato: StateFlow<Boolean> = _collegato.asStateFlow()

    private var giro: Job? = null

    /** Parte, se non è già partito. Ogni partenza ricomincia senza cursore. */
    fun avvia() {
        if (giro?.isActive == true) return
        giro = ambito.launch { ascolta() }
    }

    fun ferma() {
        giro?.cancel()
        giro = null
    }

    private suspend fun ascolta() {
        var cursore: String? = null
        var pausa = PAUSA_MINIMA
        while (ambito.isActive) {
            dentro()
            val partito = System.currentTimeMillis()
            try {
                val n = sessioni().novita(cursore, ATTESA)
                cursore = n.cursore
                pausa = PAUSA_MINIMA
                _collegato.value = true
                if (n.tutte || n.conversazioni.isNotEmpty()) {
                    _cambiamenti.emit(Cambiamenti(n.conversazioni.toSet(), n.tutte))
                } else if (System.currentTimeMillis() - partito < 1_000) {
                    // Una risposta vuota e immediata non deve diventare un giro a vuoto.
                    delay(1_000)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ErroreNucleo.Casa) {
                if (e.message?.startsWith("casa 404") != true) {
                    annota("attesa delle novità", e)
                    _collegato.value = false
                    delay(pausa)
                    pausa = (pausa * 2).coerceAtMost(PAUSA_MASSIMA)
                    continue
                }
                // Una Casa di prima dell'attesa lunga: la rotta non c'è. Non è
                // la rete, e non si dice «in collegamento»: si torna a
                // rileggere a giri brevi, e ogni tanto si riprova la rotta.
                _collegato.value = true
                cursore = null
                val fino = System.currentTimeMillis() + RIPROVA_LA_ROTTA_DOPO
                while (ambito.isActive && System.currentTimeMillis() < fino) {
                    _cambiamenti.emit(Cambiamenti(emptySet(), true))
                    delay(GIRO_SENZA_ROTTA)
                }
            } catch (e: ErroreNucleo.DispositivoInAttesa) {
                // Non è la rete: il sì arriva da un altro dispositivo, e lo
                // dicono le schermate. Si riprova con calma.
                annota("attesa delle novità", e)
                delay(10_000)
            } catch (e: Exception) {
                annota("attesa delle novità", e)
                _collegato.value = false
                delay(pausa)
                pausa = (pausa * 2).coerceAtMost(PAUSA_MASSIMA)
            }
        }
    }

    private companion object {
        val ATTESA: UInt = 25u
        const val PAUSA_MINIMA = 1_000L
        const val PAUSA_MASSIMA = 30_000L
        const val GIRO_SENZA_ROTTA = 4_000L
        const val RIPROVA_LA_ROTTA_DOPO = 300_000L
    }
}

/**
 * Un messaggio scritto e non ancora tornato dalla Casa. `mandato` è ciò che
 * il nucleo ha restituito, finché la conversazione non lo prende con sé.
 */
data class InUscita(
    val id: String,
    val conversazione: String,
    val testo: String,
    val risponde: String?,
    val creatoIl: String,
    val fallito: Boolean = false,
    val mandato: Messaggio? = null,
)

/**
 * La posta in uscita: parte uno alla volta, nell'ordine in cui è stata
 * scritta, e non si perde se si chiude la conversazione. Ciò che non parte
 * resta, segnato, finché chi l'ha scritto non lo riprova o lo scarta.
 */
class Posta(
    private val ambito: CoroutineScope,
    private val sessioni: suspend () -> Sessioni,
    private val annota: (String, Throwable) -> Unit,
) {
    private val _inUscita = MutableStateFlow<List<InUscita>>(emptyList())
    val inUscita: StateFlow<List<InUscita>> = _inUscita.asStateFlow()

    private val coda = Channel<String>(Channel.UNLIMITED)

    init {
        ambito.launch { for (id in coda) manda(id) }
    }

    fun invia(conversazione: String, testo: String, risponde: String?): InUscita {
        val voce = InUscita(
            id = "locale-" + UUID.randomUUID().toString(),
            conversazione = conversazione,
            testo = testo,
            risponde = risponde,
            creatoIl = Instant.now().toString(),
        )
        _inUscita.update { it + voce }
        coda.trySend(voce.id)
        return voce
    }

    fun riprova(id: String) {
        _inUscita.update { elenco -> elenco.map { if (it.id == id) it.copy(fallito = false) else it } }
        coda.trySend(id)
    }

    fun scarta(id: String) {
        _inUscita.update { elenco -> elenco.filter { it.id != id } }
    }

    /** La conversazione ha preso con sé questi messaggi mandati. */
    fun dimentica(ids: Collection<String>) {
        if (ids.isEmpty()) return
        val via = ids.toSet()
        _inUscita.update { elenco -> elenco.filter { it.id !in via } }
    }

    /** Tutto via: chi esce da questa Casa non lascia niente in coda. */
    fun svuota() {
        _inUscita.value = emptyList()
    }

    private suspend fun manda(id: String) {
        val voce = _inUscita.value.firstOrNull { it.id == id } ?: return
        if (voce.fallito || voce.mandato != null) return
        try {
            val mandato = sessioni().invia(voce.conversazione, voce.testo, voce.risponde)
            _inUscita.update { elenco -> elenco.map { if (it.id == id) it.copy(mandato = mandato) else it } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            annota("invio di un messaggio", e)
            _inUscita.update { elenco -> elenco.map { if (it.id == id) it.copy(fallito = true) else it } }
        }
    }
}
