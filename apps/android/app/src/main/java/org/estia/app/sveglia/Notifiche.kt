// La riga «Notifiche» delle impostazioni (ADR 0048): accende o spegne la
// sveglia di questo telefono con UnifiedPush, e dice perché quando non si può.

package org.estia.app.sveglia

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.estia.app.Casa
import org.estia.app.Frasi
import org.estia.app.StatoSveglia
import org.estia.app.schermate.struttura.RigaImpostazione
import org.estia.app.statoSveglia
import org.estia.app.togliSveglia
import org.unifiedpush.android.connector.UnifiedPush

@Composable
fun RigaNotifiche(casa: Casa) {
    val context = LocalContext.current
    val ambito = rememberCoroutineScope()
    var stato by remember { mutableStateOf<StatoSveglia?>(null) }
    var accesa by remember { mutableStateOf(Sveglia.voluta(context)) }
    var spiega by remember { mutableStateOf<String?>(null) }
    var lavoro by remember { mutableStateOf(false) }

    suspend fun rileggi() {
        stato = try {
            casa.statoSveglia()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    LaunchedEffect(Unit) { rileggi() }

    fun accendi() {
        UnifiedPush.tryUseCurrentOrDefaultDistributor(context) { trovato ->
            if (!trovato) {
                spiega = Frasi.t("app_sveglia.serve_distributore")
                return@tryUseCurrentOrDefaultDistributor
            }
            Sveglia.segnaVoluta(context, true)
            accesa = true
            // Il distributore risponde con l'indirizzo in `ServizioSveglia`;
            // la Casa lo riceve da `inviaSveglia`.
            UnifiedPush.register(context)
            casa.inviaSveglia()
        }
    }

    val permesso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { dato ->
        if (dato) accendi() else spiega = Frasi.t("app_sveglia.permesso")
    }

    fun spegni() {
        lavoro = true
        Sveglia.segnaVoluta(context, false)
        accesa = false
        UnifiedPush.unregister(context)
        Sveglia.dimentica(context)
        ambito.launch {
            runCatching { casa.togliSveglia() }
            rileggi()
            lavoro = false
        }
    }

    val attivaInCasa = stato?.attiva == true
    RigaImpostazione(
        Frasi.t("app_sveglia.titolo"),
        Icons.Filled.Notifications,
        MaterialTheme.colorScheme.tertiary,
        onClick = {
            when {
                lavoro -> Unit
                stato == null -> ambito.launch { rileggi() }
                !attivaInCasa -> spiega = Frasi.t("app_sveglia.spenta_dalla_casa")
                accesa -> spegni()
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !Sveglia.puoMostrare(context) ->
                    permesso.launch(Manifest.permission.POST_NOTIFICATIONS)
                else -> accendi()
            }
        },
        valore = when {
            stato == null -> null
            !attivaInCasa -> Frasi.t("app_sveglia.non_disponibili")
            accesa -> Frasi.t("sveglia.accesa")
            else -> Frasi.t("sveglia.spenta")
        },
    )

    spiega?.let {
        AlertDialog(
            onDismissRequest = { spiega = null },
            title = { Text(Frasi.t("app_sveglia.titolo")) },
            text = { Text(it) },
            confirmButton = { TextButton(onClick = { spiega = null }) { Text(Frasi.t("app_ui.ho_capito")) } },
        )
    }
}
