// Chi ti trova e chi ti segue (`impostazioni/Presenza.tsx`): chi aspetta un
// sì, il profilo sulla Casa e quello di rete, privato o pubblico, l'ingresso
// in EstiaNet, chi segui. Ogni scelta vale subito: non c'è un «Salva».

package org.estia.app.schermate.sociale

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.estia.app.Casa
import org.estia.app.Frasi
import org.estia.app.ProfiloMio
import org.estia.app.Seguace
import org.estia.app.Seguito
import org.estia.app.accettaSeguace
import org.estia.app.mioProfilo
import org.estia.app.salvaProfilo
import org.estia.app.schermate.Divisore
import org.estia.app.schermate.GruppoImpostazioni
import org.estia.app.schermate.PaginaSemplice
import org.estia.app.segui
import org.estia.app.smettiDiSeguire
import org.estia.app.togliSeguace

private const val FUORI = "non_presente"
private const val PRIVATO = "presente_privato"
private const val PUBBLICO = "presente_pubblico"

@Composable
fun Presenza(casa: Casa, onIndietro: () -> Unit, onCambiata: () -> Unit, modifier: Modifier = Modifier) {
    val sociale = LocalSociale.current
    val ambito = rememberCoroutineScope()
    var profilo by remember { mutableStateOf<ProfiloMio?>(null) }
    // Fuori da EstiaNet la scelta di rete è solo una preferenza, che vale entrando.
    var retePubblica by rememberSaveable { mutableStateOf(false) }
    var lavoro by remember { mutableStateOf<String?>(null) }
    var errore by remember { mutableStateOf<String?>(null) }

    suspend fun carica() {
        try {
            val mio = casa.mioProfilo()
            profilo = mio
            if (mio.presence == PRIVATO || mio.presence == PUBBLICO) retePubblica = mio.presence == PUBBLICO
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errore = Frasi.t("comune.non_ha_funzionato")
        }
    }
    LaunchedEffect(Unit) {
        launch { sociale.caricaRelazioni(casa) }
        carica()
    }

    /** Una cosa alla volta: mentre dura gli altri pulsanti aspettano. */
    fun fai(id: String, guasto: String, azione: suspend () -> Unit) {
        if (lavoro != null) return
        lavoro = id
        errore = null
        ambito.launch {
            try {
                azione()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errore = Frasi.t(guasto)
                carica()
            } finally {
                lavoro = null
            }
        }
    }

    fun salva(id: String, presenza: String, aperti: Boolean) {
        val mio = profilo ?: return
        fai(id, "aspetto.errore") {
            profilo = casa.salvaProfilo(null, mio.bio, presenza, aperti)
            onCambiata()
        }
    }

    fun decidi(id: String, detto: String, azione: suspend () -> Unit) = fai(id, "comune.non_ha_funzionato") {
        azione()
        sociale.caricaRelazioni(casa)
        sociale.avvisa(detto)
    }

    PaginaSemplice(Frasi.t("sezioni.presenza"), onIndietro, modifier) {
        errore?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(16.dp))
                    .padding(16.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        val p = profilo
        if (p == null) {
            if (errore == null) Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { CircularProgressIndicator() }
            return@PaginaSemplice
        }
        val presenza = p.presence ?: FUORI
        val aperti = p.openFollows == true
        val dentro = presenza != FUORI

        val aspettano = sociale.relazioni?.followers.orEmpty().filter { it.state == "in_attesa" }
        if (aspettano.isNotEmpty()) {
            GruppoImpostazioni(Frasi.t("presenza.vogliono_seguirti")) {
                aspettano.forEachIndexed { i, chi ->
                    if (i > 0) Divisore(16.dp)
                    ChiVuole(
                        chi,
                        lavoro,
                        onAccetta = {
                            decidi("accetta:${chi.id}", Frasi.t("presenza.ora_ti_segue", mapOf("nome" to chi.username))) {
                                casa.accettaSeguace(chi.id)
                            }
                        },
                        onRifiuta = {
                            decidi("rifiuta:${chi.id}", Frasi.t("presenza.richiesta_rifiutata")) { casa.togliSeguace(chi.id) }
                        },
                    )
                }
            }
        }

        GruppoImpostazioni(Frasi.t("modo.istanza"), nota = Frasi.t("presenza.istanza.intro")) {
            PrivatoOPubblico(aperti, "presenza.istanza.pubblico.nota", lavoro == null) { salva("istanza", presenza, it) }
        }

        GruppoImpostazioni(
            Frasi.t("modo.rete"),
            nota = Frasi.t("presenza.rete.intro") + if (dentro) "" else Frasi.t("presenza.rete.solo_preferenza"),
        ) {
            PrivatoOPubblico(if (dentro) presenza == PUBBLICO else retePubblica, "presenza.rete.pubblico.nota", lavoro == null) {
                retePubblica = it
                if (dentro) salva("rete", if (it) PUBBLICO else PRIVATO, aperti)
            }
        }

        GruppoImpostazioni(Frasi.t("sezioni.estianet")) {
            Text(
                Frasi.t(if (dentro) "presenza.estianet.dentro" else "presenza.estianet.fuori"),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 21.sp),
                modifier = Modifier.padding(16.dp),
            )
            Divisore(16.dp)
            TextButton(
                onClick = {
                    if (dentro) {
                        retePubblica = presenza == PUBBLICO
                        salva("esci", FUORI, aperti)
                    } else {
                        salva("entra", if (retePubblica) PUBBLICO else PRIVATO, aperti)
                    }
                },
                enabled = lavoro == null,
                shape = RoundedCornerShape(0.dp),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = if (dentro) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    Frasi.t(
                        when {
                            lavoro == "esci" -> "presenza.esco_estianet"
                            lavoro == "entra" -> "presenza.entro_estianet"
                            dentro -> "presenza.esci_estianet"
                            else -> "presenza.entra_estianet"
                        },
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        val seguiti = sociale.relazioni?.following.orEmpty()
        GruppoImpostazioni(Frasi.t("presenza.chi_segui")) {
            if (seguiti.isEmpty()) {
                Text(
                    Frasi.t("presenza.nessuno"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
            seguiti.forEachIndexed { i, chi ->
                if (i > 0) Divisore(16.dp)
                ChiSegui(
                    chi,
                    lavoro,
                    onControlla = {
                        decidi("controlla:${chi.id}", Frasi.t("presenza.controllato")) { casa.segui(chi.instanceKey, chi.username) }
                    },
                    onSmetti = {
                        decidi("smetti:${chi.id}", Frasi.t("presenza.non_segui_piu", mapOf("nome" to chi.username))) {
                            casa.smettiDiSeguire(chi.id)
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun PrivatoOPubblico(pubblico: Boolean, notaPubblico: String, libero: Boolean, onScegli: (Boolean) -> Unit) {
    Column(Modifier.selectableGroup()) {
        Scelta(Frasi.t("presenza.privato"), Frasi.t("presenza.privato.nota"), !pubblico, libero) { if (pubblico) onScegli(false) }
        Divisore(52.dp)
        Scelta(Frasi.t("presenza.pubblico"), Frasi.t(notaPubblico), pubblico, libero) { if (!pubblico) onScegli(true) }
    }
}

@Composable
private fun Scelta(titolo: String, nota: String, scelta: Boolean, libera: Boolean, onScegli: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = scelta, enabled = libera, role = Role.RadioButton, onClick = onScegli)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        RadioButton(
            selected = scelta,
            onClick = null,
            colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.onSurface),
            modifier = Modifier.padding(top = 2.dp).size(20.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(titolo, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(
                nota,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Corto(testo: String, libero: Boolean, pieno: Boolean = false, rosso: Boolean = false, onClick: () -> Unit) {
    val colori = MaterialTheme.colorScheme
    Button(
        onClick = onClick,
        enabled = libero,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (pieno) colori.primary else colori.surfaceContainerHighest,
            contentColor = if (pieno) colori.onPrimary else if (rosso) colori.error else colori.onSurface,
            disabledContainerColor = colori.surfaceContainerHighest,
            disabledContentColor = colori.onSurfaceVariant,
        ),
        contentPadding = PaddingValues(horizontal = 16.dp),
    ) { Text(testo, fontWeight = FontWeight.SemiBold, maxLines = 1) }
}

@Composable
private fun ChiVuole(chi: Seguace, lavoro: String?, onAccetta: () -> Unit, onRifiuta: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("@${chi.username}", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        Nota(
            if (chi.instanceKey == "locale") {
                Frasi.t("presenza.da_questa_istanza")
            } else {
                Frasi.t("presenza.da_altra_istanza", mapOf("chiave" to chi.instanceKey.take(16)))
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Corto(Frasi.t(if (lavoro == "accetta:${chi.id}") "presenza.accetto" else "presenza.accetta"), lavoro == null, pieno = true, onClick = onAccetta)
            Corto(Frasi.t(if (lavoro == "rifiuta:${chi.id}") "presenza.rifiuto" else "presenza.rifiuta"), lavoro == null, onClick = onRifiuta)
        }
    }
}

@Composable
private fun ChiSegui(chi: Seguito, lavoro: String?, onControlla: () -> Unit, onSmetti: () -> Unit) {
    val aspetta = chi.state == "in_attesa"
    val dove = Frasi.t(if (chi.instanceKey == "locale") "presenza.su_questa" else "presenza.su_altra")
    val come = when {
        aspetta -> Frasi.t("presenza.richiesta_in_attesa")
        chi.state == "accettato" && !chi.leggibile -> Frasi.t("presenza.manca_prova")
        else -> ""
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("@${chi.username}", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        Nota(dove + come)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (aspetta || !chi.leggibile) {
                Corto(Frasi.t(if (lavoro == "controlla:${chi.id}") "comune.controllo" else "presenza.controlla"), lavoro == null, onClick = onControlla)
            }
            Corto(Frasi.t(if (lavoro == "smetti:${chi.id}") "presenza.smetto" else "presenza.smetti"), lavoro == null, rosso = true, onClick = onSmetti)
        }
    }
}

@Composable
private fun Nota(testo: String) {
    Text(
        testo,
        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
