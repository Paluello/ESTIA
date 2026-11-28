// Lo scheletro comune delle schede, dallo studio dell'interfaccia del
// 28/11/2026, come l'app iPhone: in alto a sinistra il ≡ che apre le
// Impostazioni, al centro l'interruttore Casa | Rete, a destra Cerca o
// Notifiche, a scelta in Impostazioni → Navigazione.

package org.estia.app.schermate.struttura

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import org.estia.app.Casa
import org.estia.app.Frasi
import org.estia.app.Modo
import org.estia.app.PersonaDiCasa
import org.estia.app.aspetto.Lenti
import org.estia.app.aspetto.Piastrella
import org.estia.app.personeDiCasa
import org.estia.app.schermate.sociale.IconeSociali

/** L'interruttore Casa | Rete: il segmento acceso è pieno, ocra in Casa e ardesia in Rete. */
@Composable
fun InterruttoreLente(modo: Modo, onScegli: (Modo) -> Unit, chiave: String?, modifier: Modifier = Modifier) {
    Row(
        modifier
            .background(MaterialTheme.colorScheme.surfaceContainer, CircleShape)
            .padding(3.dp)
            .semantics { contentDescription = Frasi.t("modo.etichetta") },
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Modo.entries.forEach { voce ->
            val acceso = voce == modo
            val fondo by animateColorAsState(if (acceso) Lenti.pieno(voce) else Color.Transparent, label = "lente")
            Row(
                Modifier
                    .background(fondo, CircleShape)
                    .selectable(selected = acceso, role = Role.Tab, onClick = { onScegli(voce) })
                    .defaultMinSize(minHeight = 34.dp)
                    .padding(start = 8.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (voce == Modo.Casa && chiave != null) {
                    Piastrella(chiave, lato = 20.dp)
                } else {
                    Icon(
                        if (voce == Modo.Casa) Icons.Filled.Home else IconeSociali.Rete,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = if (acceso) Lenti.sopraPieno(voce) else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    Frasi.t(if (voce == Modo.Casa) "app_ui.casa" else "app_ui.rete"),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (acceso) Lenti.sopraPieno(voce) else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * La barra in alto delle schede principali. Con `lente` il centro è
 * l'interruttore; senza, è il titolo.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BarraEstia(
    casa: Casa,
    titolo: String,
    onPagina: (String) -> Unit,
    nuove: Int,
    lente: Boolean = false,
    scorrimento: TopAppBarScrollBehavior? = null,
) {
    val modo by casa.modo.collectAsState()
    val inAlto by casa.inAlto.collectAsState()
    val istanza by casa.istanza.collectAsState()
    CenterAlignedTopAppBar(
        navigationIcon = {
            IconButton(onClick = { onPagina(Pagine.IMPOSTAZIONI) }) {
                Icon(Icons.Filled.Menu, contentDescription = Frasi.t("nav.impostazioni"))
            }
        },
        title = {
            if (lente) {
                InterruttoreLente(modo, casa::scegliModo, istanza?.publicKey)
            } else {
                Text(titolo, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        actions = {
            if (inAlto == "cerca") {
                IconButton(onClick = { onPagina(Pagine.CERCA) }) {
                    Icon(Icons.Filled.Search, contentDescription = Frasi.t("nav.cerca"))
                }
            } else {
                IconButton(onClick = { onPagina(Pagine.NOTIFICHE) }) {
                    IconaNotifiche(nuove, Frasi.t("nav.notifiche"))
                }
            }
        },
        colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
            containerColor = Color.Transparent,
            scrolledContainerColor = MaterialTheme.colorScheme.surface,
        ),
        scrollBehavior = scorrimento,
    )
}

@Composable
fun IconaNotifiche(nuove: Int, descrizione: String?, piena: Boolean = false) {
    val icona = if (piena) Icons.Filled.Notifications else Icons.Outlined.Notifications
    if (nuove > 0) {
        BadgedBox(badge = { Badge { Text(if (nuove > 99) "99+" else "$nuove") } }) {
            Icon(icona, contentDescription = descrizione)
        }
    } else {
        Icon(icona, contentDescription = descrizione)
    }
}

/** Le pagine che si aprono da ogni scheda: tappe nella pila della scheda. */
object Pagine {
    const val IMPOSTAZIONI = "impostazioni"
    const val MODIFICA = "modifica"
    const val CERCA = "cerca"
    const val NOTIFICHE = "notifiche"
    const val CASA = "casa"
    const val INVITO = "invito"
    const val NAVIGAZIONE = "navigazione"
    const val DIAGNOSTICA = "diagnostica"
    const val DISPOSITIVI = "dispositivi"
    const val RICHIESTE = "richieste"
    const val PRESENZA = "presenza"
    const val DAL_PANNELLO_RETE = "pannello|rete"
    const val DAL_PANNELLO_BACKUP = "pannello|backup"

    /** Un post: «post|id», di questa Casa o tenuto in memoria da chi l'ha aperto. */
    fun post(id: String) = "post|$id"
    fun postDi(tappa: String): String? = tappa.takeIf { it.startsWith("post|") }?.removePrefix("post|")
}

/** Il fondo che dice dove sei: ocra tenue in Casa, ardesia tenue in Rete, che sfuma scendendo. */
@Composable
fun Modifier.sfondoLente(modo: Modo): Modifier {
    val tenue by animateColorAsState(Lenti.tenue(modo), label = "fondo")
    val fondo = MaterialTheme.colorScheme.background
    return this
        .background(fondo)
        .background(Brush.verticalGradient(0f to tenue, 0.4f to fondo))
}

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

/** Una riga d'impostazione con il quadrato colorato. `spenta` aggiunge il lucchetto. */
@Composable
fun RigaImpostazione(
    titolo: String,
    icona: ImageVector,
    colore: Color,
    onClick: () -> Unit,
    valore: String? = null,
    spenta: Boolean = false,
    chiave: String? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick, role = Role.Button)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (chiave != null) {
            Piastrella(chiave, lato = 30.dp)
        } else {
            Box(
                Modifier
                    .size(30.dp)
                    .background(colore.copy(alpha = if (spenta) 0.45f else 1f), RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icona, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            titolo,
            style = MaterialTheme.typography.bodyLarge,
            color = if (spenta) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (spenta) {
            Icon(
                Icons.Filled.Lock,
                contentDescription = Frasi.t("app_ui.solo_admin.etichetta"),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        } else if (valore != null) {
            Text(
                valore,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}
