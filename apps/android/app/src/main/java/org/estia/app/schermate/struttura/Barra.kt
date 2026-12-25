// Lo scheletro comune delle schede, come l'app iPhone: l'interruttore
// Casa | Rete, le pagine che si aprono da ovunque, le righe delle
// impostazioni. La barra in basso sta in `Dentro.kt`.

package org.estia.app.schermate.struttura

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import org.estia.app.Casa
import org.estia.app.Frasi
import org.estia.app.Modo
import org.estia.app.PersonaDiCasa
import org.estia.app.aspetto.ColoreIcona
import org.estia.app.aspetto.Freccetta
import org.estia.app.aspetto.Lenti
import org.estia.app.aspetto.Piastrella
import org.estia.app.aspetto.Segni
import org.estia.app.personeDiCasa

/** Le tinte dell'interruttore: di solito quelle della pagina, su Scrivi quelle del foglio. */
class TinteLente(val fondo: Color, val testo: Color, val fondoAcceso: Color, val testoAcceso: Color)

/**
 * L'interruttore Casa | Rete: due pulsanti uniti, come i gruppi di pulsanti di
 * Material 3. Quello acceso si arrotonda, l'altro tiene gli angoli dell'unione.
 */
@Composable
fun InterruttoreLente(
    modo: Modo,
    onScegli: (Modo) -> Unit,
    modifier: Modifier = Modifier,
    tinte: TinteLente = TinteLente(
        fondo = MaterialTheme.colorScheme.surfaceContainer,
        testo = MaterialTheme.colorScheme.onSurfaceVariant,
        fondoAcceso = MaterialTheme.colorScheme.primary,
        testoAcceso = MaterialTheme.colorScheme.onPrimary,
    ),
) {
    Row(
        modifier.semantics { contentDescription = Frasi.t("modo.etichetta") }.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Modo.entries.forEach { voce ->
            val acceso = voce == modo
            val fondo by animateColorAsState(if (acceso) tinte.fondoAcceso else tinte.fondo, label = "fondo")
            val testo by animateColorAsState(if (acceso) tinte.testoAcceso else tinte.testo, label = "testo")
            val interno by animateDpAsState(if (acceso) 20.dp else 8.dp, label = "angolo")
            val forma = if (voce == Modo.Casa) {
                RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp, topEnd = interno, bottomEnd = interno)
            } else {
                RoundedCornerShape(topStart = interno, bottomStart = interno, topEnd = 20.dp, bottomEnd = 20.dp)
            }
            Box(
                Modifier
                    .weight(1f)
                    // Si tocca comodo anche se il pulsante è alto 40.
                    .selectable(selected = acceso, role = Role.Tab, interactionSource = null, indication = null) { onScegli(voce) }
                    .defaultMinSize(minHeight = 48.dp)
                    .padding(vertical = 4.dp)
                    .clip(forma)
                    .background(fondo)
                    .defaultMinSize(minHeight = 40.dp),
                Alignment.Center,
            ) {
                Text(
                    Frasi.t(if (voce == Modo.Casa) "app_ui.casa" else "app_ui.rete"),
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = testo,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Il bollino tondo: casetta su ocra per ciò che resta in Casa, globo su
 * ardesia per ciò che va in Rete. Accanto c'è sempre scritto, quindi TalkBack
 * lo salta.
 */
@Composable
fun Bollino(modo: Modo, lato: Dp = 22.dp) {
    Box(Modifier.size(lato).background(Lenti.pieno(modo), CircleShape), Alignment.Center) {
        Icon(
            if (modo == Modo.Casa) Segni.CasaPiena else Segni.Globo,
            contentDescription = null,
            tint = Lenti.sopraPieno(modo),
            modifier = Modifier.size(lato * 0.66f),
        )
    }
}

/** Torna alla pagina di prima. */
@Composable
fun TastoIndietro(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(Segni.Indietro, contentDescription = Frasi.t("comune.indietro"))
    }
}

/** Le pagine che si aprono sopra una scheda, scritte come tappe della sua pila. */
object Pagine {
    const val IMPOSTAZIONI = "impostazioni"
    const val MODIFICA = "modifica"
    const val CERCA = "cerca"
    const val CASA = "casa"
    const val CASE_VICINE = "case_vicine"
    const val INVITO = "invito"
    const val DIAGNOSTICA = "diagnostica"
    const val DISPOSITIVI = "dispositivi"
    const val RICHIESTE = "richieste"
    const val PRESENZA = "presenza"
    const val DAL_PANNELLO_RETE = "pannello|rete"
    const val DAL_PANNELLO_BACKUP = "pannello|backup"

    /** Un post, sulla sua pagina o su una risposta: «post|id|risposta|scrivi». */
    fun post(id: String, fuoco: String? = null, scrivi: Boolean = false) = "post|$id|${fuoco.orEmpty()}|${if (scrivi) "scrivi" else ""}"

    fun postDi(tappa: String): TappaPost? {
        val parti = tappa.split("|")
        if (parti.size != 4 || parti[0] != "post") return null
        return TappaPost(parti[1], parti[2].ifEmpty { null }, parti[3].isNotEmpty())
    }

    /** Un'altra Casa, collegata a questa: la chiave, e il nome che si dà. */
    fun vicina(chiave: String, nome: String) = "vicina|$chiave|$nome"

    fun vicinaDi(tappa: String): Pair<String, String>? =
        tappa.split("|", limit = 3).takeIf { it.size == 3 && it[0] == "vicina" }?.let { it[1] to it[2] }
}

data class TappaPost(val id: String, val fuoco: String?, val scrivi: Boolean)

/**
 * Chi abita la Casa, per dire a un membro a chi chiedere ciò che solo chi
 * amministra può fare: nascondere una funzione fa credere che non esista.
 */
class PersoneDellaCasa {
    var persone by mutableStateOf<List<PersonaDiCasa>>(emptyList())
        private set

    /** La Casa non conosce ancora la rotta: va aggiornata. */
    var daAggiornare by mutableStateOf(false)
        private set

    suspend fun carica(casa: Casa) {
        try {
            persone = casa.personeDiCasa()
            daAggiornare = false
        } catch (e: CancellationException) {
            throw e
        } catch (e: org.estia.app.ErroreCasa) {
            if (e.stato == 404) daAggiornare = true
        } catch (e: Exception) {
            // Senza nomi la frase resta gentile: «chiedi a chi amministra».
        }
    }

    private val nomi: String
        get() {
            val nomi = persone.filter { it.amministra }.map { it.displayName }
            if (nomi.size <= 1) return nomi.firstOrNull().orEmpty()
            return nomi.dropLast(1).joinToString(", ") + " " + Frasi.t("app_ui.e") + " " + nomi.last()
        }

    /** «Per invitare qualcunə chiedi a Mattia, che amministra la Casa.» */
    fun avviso(azione: String): String {
        val n = nomi
        val quanti = persone.count { it.amministra }
        return when {
            n.isEmpty() -> Frasi.t("app_ui.solo_admin.senza_nome", mapOf("azione" to azione))
            quanti == 1 -> Frasi.t("app_ui.solo_admin.uno", mapOf("azione" to azione, "nomi" to n))
            else -> Frasi.t("app_ui.solo_admin.piu", mapOf("azione" to azione, "nomi" to n))
        }
    }
}

@Composable
fun AvvisoSoloAdmin(testo: String, onChiudi: () -> Unit) {
    AlertDialog(
        onDismissRequest = onChiudi,
        icon = { Icon(Icons.Filled.Lock, contentDescription = null) },
        title = { Text(Frasi.t("app_ui.solo_admin.titolo")) },
        text = { Text(testo) },
        confirmButton = { TextButton(onClick = onChiudi) { Text(Frasi.t("app_ui.ho_capito")) } },
    )
}

/**
 * Una riga d'impostazione: l'icona nel suo quadratino, il nome, e a destra il
 * valore di adesso. La freccetta c'è solo dove si apre una pagina. `spenta`
 * aggiunge il lucchetto.
 */
@Composable
fun RigaImpostazione(
    titolo: String,
    icona: ImageVector,
    colore: ColoreIcona,
    onClick: () -> Unit,
    valore: String? = null,
    spenta: Boolean = false,
    /** La piastrella di una Casa al posto dell'icona. */
    chiave: String? = null,
    apre: Boolean = true,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick, role = Role.Button)
            .defaultMinSize(minHeight = 54.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (chiave != null) {
            Piastrella(chiave, lato = 30.dp)
        } else {
            Box(
                Modifier
                    .size(30.dp)
                    .background(colore.colore.copy(alpha = if (spenta) 0.45f else 1f), RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icona, contentDescription = null, tint = Color.White, modifier = Modifier.size(19.dp))
            }
        }
        Text(
            titolo,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp),
            color = if (spenta) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (valore != null && !spenta) {
            Text(
                valore,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 170.dp),
            )
        }
        if (spenta) {
            Icon(
                Icons.Filled.Lock,
                contentDescription = Frasi.t("app_ui.solo_admin.etichetta"),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        } else if (apre) {
            Freccetta()
        }
    }
}
