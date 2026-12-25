// Ciò che l'elenco e la conversazione aperta hanno in comune: i nomi, gli
// orari, l'avatar, lo stato di consegna e le icone che Material non porta
// nel suo pacchetto di base.

package org.estia.app.schermate.chat

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Done
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import org.estia.app.Frasi
import org.estia.app.aspetto.Atkinson
import org.estia.app.schermate.coloriAvatar
import org.estia.app.schermate.coloriAvatarScuri
import org.estia.app.schermate.sociale.PostCondiviso
import org.estia.nucleo.Conversazione
import org.estia.nucleo.Io
import org.estia.nucleo.Messaggio
import org.estia.nucleo.Persona
import org.estia.nucleo.StatoMessaggio
import org.estia.nucleo.TipoEvento

internal enum class StatoElenco { Carico, Pronto, Errore }

/** Il nome da mostrare: quello del gruppo, oppure le altre persone. */
internal fun nomeConversazione(c: Conversazione, io: Io?): String {
    c.nome?.takeIf { it.isNotBlank() }?.let { return it }
    val altri = c.membri.filter { it.id != io?.id }
    return if (altri.isEmpty()) Frasi.t("messaggi.te_stesso") else altri.joinToString(", ") { it.nome.ifBlank { it.username } }
}

/** La persona che è `username@casa` in questa conversazione, se c'è. */
internal fun personaDi(c: Conversazione, membro: String?): Persona? =
    membro?.let { chi -> c.membri.firstOrNull { "${it.username}@${it.casa}" == chi } }

/** Chi è `username@casa` in questa conversazione, detto come va mostrato. */
internal fun nomeNellaConversazione(c: Conversazione, membro: String?): String {
    if (membro == null) return Frasi.t("messaggi.interlocutore")
    val persona = personaDi(c, membro)
    return persona?.nome?.takeIf { it.isNotBlank() } ?: persona?.username ?: membro
}

/** Ciò che una riga dice di sé in un'anteprima: il testo, o perché non c'è. */
internal fun anteprima(m: Messaggio): String = when (m.stato) {
    StatoMessaggio.LETTO -> PostCondiviso.inBreve(m.testo ?: "")
    StatoMessaggio.NON_SI_APRE -> Frasi.t("messaggi.non_si_apre.titolo")
    StatoMessaggio.NON_DISPONIBILE -> Frasi.t("messaggi.non_disponibile.titolo")
}

/** La frase di un evento del gruppo (entra, esce, è tolto), se `m` è un evento. */
internal fun fraseEvento(m: Messaggio, c: Conversazione): String? {
    val evento = m.evento ?: return null
    val di = nomeNellaConversazione(c, evento.chi)
    val chi = if (m.mio) Frasi.t("messaggi.tu") else nomeNellaConversazione(c, m.mittente)
    return when (evento.tipo) {
        TipoEvento.USCITA -> Frasi.t("gruppi.evento.uscita", mapOf("nome" to di))
        TipoEvento.INGRESSO -> Frasi.t("gruppi.evento.ingresso", mapOf("chi" to chi, "nome" to di))
        TipoEvento.RIMOZIONE -> Frasi.t("gruppi.evento.rimozione", mapOf("chi" to chi, "nome" to di))
    }
}

/** Il più avanti di due istanti ISO (si confrontano come stringhe). */
internal fun piuAvanti(a: String?, b: String?): String? = when {
    a == null -> b
    b == null -> a
    else -> maxOf(a, b)
}

/* ---------- lo stato di consegna dei propri messaggi ---------- */

internal enum class Consegna { IN_INVIO, NON_INVIATO, INVIATO, LETTO }

/** Un proprio messaggio depositato: letto se gli altri sono arrivati fin lì. */
internal fun consegnaDi(m: Messaggio, lettaFinoA: String?): Consegna =
    if (lettaFinoA != null && m.creatoIl <= lettaFinoA) Consegna.LETTO else Consegna.INVIATO

internal fun descrizione(consegna: Consegna): String = when (consegna) {
    Consegna.IN_INVIO -> Frasi.t("app_chat.invio")
    Consegna.NON_INVIATO -> Frasi.t("app_chat.non_inviato")
    Consegna.INVIATO -> Frasi.t("app_chat.inviato")
    Consegna.LETTO -> Frasi.t("app_chat.letto")
}

/**
 * L'orologio, la spunta, le due spunte (nell'accento) o il segno d'errore,
 * accanto all'ora. `tinta` è il colore del resto della riga.
 */
@Composable
internal fun SegnoConsegna(consegna: Consegna, tinta: Color, modifier: Modifier = Modifier) {
    val colore = when (consegna) {
        Consegna.LETTO -> MaterialTheme.colorScheme.tertiary
        Consegna.NON_INVIATO -> MaterialTheme.colorScheme.error
        else -> tinta
    }
    val icona = when (consegna) {
        Consegna.IN_INVIO -> IconeChat.Orologio
        Consegna.NON_INVIATO -> IconeChat.Errore
        Consegna.INVIATO -> Icons.Filled.Done
        Consegna.LETTO -> IconeChat.DoppiaSpunta
    }
    Icon(icona, contentDescription = descrizione(consegna), tint = colore, modifier = modifier.size(16.dp))
}

/* ---------- l'avatar ---------- */

/** Le iniziali: la prima lettera della prima e dell'ultima parola. */
internal fun iniziali(nome: String): String {
    fun prima(parola: String): String = String(Character.toChars(parola.codePointAt(0)))
    val parole = nome.trim().split(Regex("[\\s,]+")).filter { it.isNotEmpty() }
    return when {
        parole.isEmpty() -> "?"
        parole.size == 1 -> prima(parole[0])
        else -> prima(parole.first()) + prima(parole.last())
    }.uppercase()
}

/** I due colori d'avatar (fondo, inchiostro) di una chiave, dalla tavolozza della bacheca. */
@Composable
internal fun coloriDi(chiave: String): Pair<Color, Color> {
    var somma = 0
    for (c in chiave) somma = (somma * 31 + c.code) and 0xFFFF
    val tavolozza = if (isSystemInDarkTheme()) coloriAvatarScuri else coloriAvatar
    return tavolozza[somma % tavolozza.size]
}

/** Il cerchio con le iniziali. Non si legge: il nome è già accanto. */
@Composable
internal fun Avatar(nome: String, chiave: String, grandezza: Dp, modifier: Modifier = Modifier) {
    val (sfondo, inchiostro) = coloriDi(chiave)
    Surface(
        color = sfondo,
        contentColor = inchiostro,
        shape = CircleShape,
        modifier = modifier.size(grandezza).clearAndSetSemantics {},
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                iniziali(nome),
                fontFamily = Atkinson,
                fontWeight = FontWeight.SemiBold,
                fontSize = (grandezza.value * 0.38f).sp,
                maxLines = 1,
            )
        }
    }
}

/* ---------- gli orari ---------- */

/** Le ore come le vuole il telefono (24 ore o no), i giorni nella lingua dell'app. */
internal class Orologio(context: Context) {
    private val zona = ZoneId.systemDefault()
    private val lingua = Locale.forLanguageTag(Frasi.lingua)
    private val ora = DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a", lingua)
    private val settimana = DateTimeFormatter.ofPattern("EEE", lingua)
    private val breve = DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(lingua)
    private val lunga = DateTimeFormatter.ofPattern("d MMMM", lingua)
    private val lungaConAnno = DateTimeFormatter.ofPattern("d MMMM yyyy", lingua)

    fun istante(iso: String): Instant? = runCatching { Instant.parse(iso) }.getOrNull()

    fun giornoDi(iso: String): LocalDate? = istante(iso)?.atZone(zona)?.toLocalDate()

    fun ora(iso: String): String = istante(iso)?.atZone(zona)?.format(ora) ?: ""

    /** Nell'elenco: l'ora se è oggi, «Ieri», il giorno entro la settimana, altrimenti la data. */
    fun inElenco(iso: String): String {
        val quando = istante(iso)?.atZone(zona) ?: return ""
        val oggi = LocalDate.now(zona)
        val giorno = quando.toLocalDate()
        return when {
            giorno == oggi -> quando.format(ora)
            giorno == oggi.minusDays(1) -> Frasi.t("app_chat.ieri")
            giorno.isAfter(oggi.minusDays(7)) -> quando.format(settimana).replaceFirstChar { it.titlecase(lingua) }
            else -> quando.format(breve)
        }
    }

    /** Il separatore fra i giorni: «Oggi», «Ieri», o la data. */
    fun separatore(giorno: LocalDate): String {
        val oggi = LocalDate.now(zona)
        return when {
            giorno == oggi -> Frasi.t("app_chat.oggi")
            giorno == oggi.minusDays(1) -> Frasi.t("app_chat.ieri")
            giorno.year == oggi.year -> giorno.format(lunga)
            else -> giorno.format(lungaConAnno)
        }
    }

    /** Due messaggi abbastanza vicini da stare nello stesso gruppo di nuvolette. */
    fun vicini(a: String, b: String): Boolean {
        val primo = istante(a) ?: return false
        val secondo = istante(b) ?: return false
        return Duration.between(primo, secondo).abs() <= Duration.ofMinutes(5)
    }
}

@Composable
internal fun ricordaOrologio(): Orologio {
    val context = LocalContext.current
    return remember(context, Frasi.lingua) { Orologio(context) }
}

/* ---------- le icone ---------- */

/**
 * Le icone di Material che il pacchetto di base non porta (stessi tracciati,
 * Apache 2.0): così non serve aggiungere `material-icons-extended`.
 */
internal object IconeChat {
    private fun icona(nome: String, tracciato: String, specchio: Boolean = false): ImageVector =
        ImageVector.Builder(
            name = nome,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
            autoMirror = specchio,
        ).addPath(pathData = addPathNodes(tracciato), fill = SolidColor(Color.Black)).build()

    val DoppiaSpunta: ImageVector by lazy {
        icona(
            "DoneAll",
            "M18 7l-1.41-1.41-6.34 6.34 1.41 1.41L18 7zm4.24-1.41L11.66 16.17 7.48 12l-1.41 1.41L11.66 19l12-12-1.42-1.41z" +
                "M0.41 13.41L6 19l1.41-1.41L1.83 12 0.41 13.41z",
        )
    }

    val Orologio: ImageVector by lazy {
        icona(
            "Schedule",
            "M11.99 2C6.47 2 2 6.48 2 12s4.47 10 9.99 10C17.52 22 22 17.52 22 12S17.52 2 11.99 2zM12 20c-4.42 0-8-3.58-8-8" +
                "s3.58-8 8-8 8 3.58 8 8-3.58 8-8 8zm0.5-13H11v6l5.25 3.15 0.75-1.23-4.5-2.67z",
        )
    }

    val Errore: ImageVector by lazy {
        icona(
            "Error",
            "M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm1 15h-2v-2h2v2zm0-4h-2V7h2v6z",
        )
    }

    val Rispondi: ImageVector by lazy {
        icona("Reply", "M10 9V5l-7 7 7 7v-4.1c5 0 8.5 1.6 11 5.1-1-5-4-10-11-11z", specchio = true)
    }

    val Copia: ImageVector by lazy {
        icona(
            "ContentCopy",
            "M16 1H4c-1.1 0-2 0.9-2 2v14h2V3h12V1zm3 4H8c-1.1 0-2 0.9-2 2v14c0 1.1 0.9 2 2 2h11c1.1 0 2-0.9 2-2V7" +
                "c0-1.1-0.9-2-2-2zm0 16H8V7h11v14z",
        )
    }
}

/** L'altra persona di una conversazione a due. */
internal fun altroMembro(c: Conversazione, io: Io?): Persona? =
    if (c.gruppo) null else c.membri.firstOrNull { it.id != io?.id }

/**
 * La chiave del colore di una persona: il nome utente per chi abita la tua
 * Casa, come nel resto dell'app; `nome@casa` per chi abita altrove, così due
 * persone con lo stesso nome in due Case non hanno lo stesso colore.
 */
internal fun chiaveColore(username: String, casa: String?, io: Io?): String =
    if (casa.isNullOrEmpty() || casa == io?.casa) username else "$username@$casa"

/** La stessa chiave, da come MLS nomina chi scrive (`username@casa`). */
internal fun chiaveColore(membro: String, io: Io?): String {
    val parti = membro.split("@", limit = 2)
    return chiaveColore(parti[0], parti.getOrNull(1), io)
}

/** Il nome della Casa di questa chiave, o «altra Casa» se non è collegata. */
internal fun nomeCasa(nomiCase: Map<String, String>, chiave: String?): String =
    chiave?.let { nomiCase[it] }?.takeIf { it.isNotBlank() } ?: Frasi.t("app_nuovo.altra_casa")

/**
 * Il nome della Casa di chi abita altrove, piccolo accanto al suo nome: due
 * persone con lo stesso nome in due Case non si confondono.
 */
@Composable
internal fun TargaCasa(nome: String, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(50),
        modifier = modifier.semantics { contentDescription = Frasi.t("app_chat.di_casa", mapOf("casa" to nome)) },
    ) {
        Text(
            nome,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
        )
    }
}

/** La riga in cima a ogni conversazione: chi può leggere questi messaggi. */
@Composable
internal fun RigaCifrata() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(14.dp)) {
            Text(
                Frasi.t("app_chat.cifrata"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}
