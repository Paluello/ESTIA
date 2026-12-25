// Ciò che le pagine sociali si passano fra loro, tenuto da `Dentro` sopra le
// schede: le persone che si seguono, i post già aperti, l'avviso in fondo, e a
// chi scrivere quando si lascia la bacheca per i messaggi. Come `Sociale.swift`.

package org.estia.app.schermate.sociale

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.estia.app.Casa
import org.estia.app.Commento
import org.estia.app.Frasi
import org.estia.app.Post
import org.estia.app.Relazioni
import org.estia.app.relazioni
import org.estia.app.schermate.chat.Destinatario

internal class Sociale {
    var relazioni by mutableStateOf<Relazioni?>(null)
        private set

    suspend fun caricaRelazioni(casa: Casa) {
        try {
            relazioni = casa.relazioni()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Restano quelle di prima.
        }
    }

    /**
     * I post aperti, come li conosce chi li ha aperti: uno di un'altra Casa
     * non si può rileggere col solo id.
     */
    val post = mutableStateMapOf<String, Post>()

    /** Le risposte già lette di ogni post: tornandoci si vedono subito. */
    val commenti = mutableStateMapOf<String, List<Commento>>()

    /** I post arrivati nelle chat come cartoline, per dove stanno. */
    val cartoline = mutableStateMapOf<PostCondiviso, PostAperto>()

    /** «Vedi» sull'avviso: i Messaggi aprono la conversazione con questa persona. */
    var scriviA by mutableStateOf<Destinatario?>(null)

    var avviso by mutableStateOf<Avviso?>(null)
        private set

    /** Una riga in fondo che dice che cosa è successo, e se ne va da sola. */
    fun avvisa(testo: String, apre: Destinatario? = null) {
        avviso = Avviso(testo, apre)
    }

    fun viaLAvviso(quale: Avviso? = avviso) {
        if (avviso === quale) avviso = null
    }

    class Avviso(val testo: String, val apre: Destinatario?)

    /** Il cuore, le risposte e le eliminazioni fatte in un'altra pagina. */
    fun ascolta(novita: NovitaPost) {
        when (novita) {
            is NovitaPost.Cambiato -> if (novita.post.id in post) post[novita.post.id] = novita.post
            is NovitaPost.Commenti -> commenti[novita.post] = novita.commenti
            is NovitaPost.Eliminato -> commenti.remove(novita.id)
        }
    }
}

internal val LocalSociale = staticCompositionLocalOf { Sociale() }

/** Dove si vede l'avviso: in fondo, sopra ciò che c'è. */
@Composable
internal fun MostraAvvisi(sociale: Sociale, modifier: Modifier = Modifier, onVedi: (Destinatario) -> Unit) {
    val adesso = sociale.avviso
    LaunchedEffect(adesso) {
        if (adesso == null) return@LaunchedEffect
        delay(if (adesso.apre == null) 2_500 else 5_000)
        sociale.viaLAvviso(adesso)
    }
    AnimatedContent(
        targetState = adesso,
        transitionSpec = { (fadeIn() + slideInVertically { it / 2 }) togetherWith fadeOut() },
        contentAlignment = Alignment.BottomCenter,
        label = "avviso",
        modifier = modifier.fillMaxWidth(),
    ) { avviso ->
        if (avviso == null) {
            Box(Modifier.fillMaxWidth())
        } else {
            Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) {
                Surface(
                    color = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    shape = RoundedCornerShape(10.dp),
                    shadowElevation = 4.dp,
                    modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                ) {
                    Row(Modifier.defaultMinSize(minHeight = 48.dp).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            avviso.testo,
                            style = Filo.carattere,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(vertical = 14.dp),
                        )
                        if (avviso.apre != null) {
                            Text(
                                Frasi.t("app_condividi.vedi"),
                                style = Filo.nome,
                                color = org.estia.app.aspetto.Lenti.sopraInverso(),
                                modifier = Modifier
                                    .clickable(role = Role.Button) {
                                        sociale.viaLAvviso()
                                        onVedi(avviso.apre)
                                    }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
