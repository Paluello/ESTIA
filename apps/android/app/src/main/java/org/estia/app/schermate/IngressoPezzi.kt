// I pezzi delle pagine d'ingresso: una pagina con titolo, una domanda e il
// pulsante in fondo; il campo con la sua riga d'aiuto; il foglio che spiega.

package org.estia.app.schermate

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.estia.app.Frasi
import org.estia.app.aspetto.Lenti
import org.estia.app.aspetto.PulsanteLargo
import org.estia.app.aspetto.Segni
import org.estia.app.schermate.struttura.TastoIndietro

internal val LARGHEZZA = 560.dp

/**
 * Con i caratteri molto grandi il pulsante fisso coprirebbe i campi: sta in
 * fondo alla pagina, e si scorre.
 */
@Composable
internal fun piedeFisso(): Boolean = LocalDensity.current.fontScale < 1.6f

/**
 * Una pagina dell'ingresso. Il titolo sta nella pagina e non nella barra, così
 * con i caratteri grandi va a capo invece di tagliarsi.
 */
@Composable
internal fun PaginaDiPasso(
    titolo: String,
    testo: String,
    onIndietro: (() -> Unit)?,
    destra: (@Composable () -> Unit)? = null,
    piede: (@Composable ColumnScope.() -> Unit)? = null,
    contenuto: @Composable ColumnScope.() -> Unit,
) {
    val fissi = piedeFisso()
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .fillMaxWidth()
                .height(64.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onIndietro != null) TastoIndietro(onIndietro)
            Spacer(Modifier.weight(1f))
            destra?.invoke()
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.widthIn(max = LARGHEZZA).fillMaxWidth().padding(horizontal = 20.dp).padding(top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        Frasi.t(titolo),
                        style = MaterialTheme.typography.headlineLarge.copy(fontSize = 30.sp, lineHeight = 35.sp),
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        Frasi.t(testo),
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 24.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                contenuto()
                if (piede != null && !fissi) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { piede() }
            }
            if (piede == null || !fissi) Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)))
        }
        if (piede != null && fissi) Piede(piede)
    }
}

/** I pulsanti in fondo alla pagina, sopra la tastiera quando c'è. */
@Composable
internal fun Piede(contenuto: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
            .widthIn(max = LARGHEZZA)
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = contenuto,
    )
}

/** La riga sotto un campo. Il colore non basta: c'è anche il segno. */
internal sealed interface Aiuto {
    val testo: String

    data class Testo(override val testo: String) : Aiuto
    data class Si(override val testo: String) : Aiuto
    data class No(override val testo: String) : Aiuto
}

@Composable
internal fun CampoDiPasso(
    etichetta: String,
    valore: String,
    onCambia: (String) -> Unit,
    esempio: String = "",
    aiuto: Aiuto? = null,
    acceso: Boolean = true,
    righe: Int = 1,
    tastiera: KeyboardOptions = KeyboardOptions.Default,
    /** Cosa fa il tasto della tastiera; senza, passa al campo dopo. */
    onInvio: (() -> Unit)? = null,
    contenuto: ContentType? = null,
    trasforma: VisualTransformation = VisualTransformation.None,
    fuoco: FocusRequester? = null,
    accanto: (@Composable () -> Unit)? = null,
) {
    var dentro by remember { mutableStateOf(false) }
    val colori = MaterialTheme.colorScheme
    val stile = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 24.sp, color = colori.onSurface)
    val forma = RoundedCornerShape(16.dp)
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(
            etichetta,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
            fontWeight = FontWeight.SemiBold,
            // La stessa parola è già il nome del campo.
            modifier = Modifier.clearAndSetSemantics {},
        )
        BasicTextField(
            value = valore,
            onValueChange = onCambia,
            enabled = acceso,
            singleLine = righe == 1,
            minLines = righe,
            maxLines = if (righe == 1) 1 else righe * 2,
            textStyle = stile,
            cursorBrush = SolidColor(colori.onSurface),
            keyboardOptions = tastiera,
            keyboardActions = onInvio?.let { fai -> KeyboardActions { fai() } } ?: KeyboardActions.Default,
            visualTransformation = trasforma,
            modifier = Modifier
                .fillMaxWidth()
                .then(if (fuoco != null) Modifier.focusRequester(fuoco) else Modifier)
                .onFocusChanged { dentro = it.isFocused }
                .semantics {
                    contentDescription = etichetta
                    if (contenuto != null) contentType = contenuto
                },
            decorationBox = { campo ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .background(colori.surfaceContainer, forma)
                        .then(if (dentro) Modifier.border(2.dp, colori.onSurface, forma) else Modifier)
                        .padding(start = 16.dp, end = if (accanto == null) 16.dp else 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f).padding(vertical = 14.dp)) {
                        if (valore.isEmpty() && esempio.isNotEmpty()) {
                            Text(
                                esempio,
                                style = stile,
                                color = colori.onSurfaceVariant,
                                maxLines = if (righe == 1) 1 else righe,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        campo()
                    }
                    accanto?.invoke()
                }
            },
        )
        aiuto?.let { RigaAiuto(it) }
    }
}

@Composable
private fun RigaAiuto(aiuto: Aiuto) {
    val colore = when (aiuto) {
        is Aiuto.Testo -> MaterialTheme.colorScheme.onSurfaceVariant
        is Aiuto.Si -> Lenti.bene()
        is Aiuto.No -> MaterialTheme.colorScheme.error
    }
    Row(
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val segno = when (aiuto) {
            is Aiuto.Testo -> null
            is Aiuto.Si -> Icons.Filled.CheckCircle
            is Aiuto.No -> Icons.Filled.Warning
        }
        if (segno != null) Icon(segno, contentDescription = null, tint = colore, modifier = Modifier.padding(top = 1.dp).size(18.dp))
        Text(aiuto.testo, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp), color = colore)
    }
}

/** Una password, che si può guardare mentre la si scrive. */
@Composable
internal fun CampoPassword(
    valore: String,
    onCambia: (String) -> Unit,
    nuova: Boolean,
    aiuto: Aiuto? = null,
    acceso: Boolean = true,
    fuocoSubito: Boolean = false,
    onInvio: () -> Unit,
) {
    var visibile by remember { mutableStateOf(false) }
    val fuoco = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (fuocoSubito) {
            // Finita l'entrata della pagina, o scattano insieme.
            delay(350)
            runCatching { fuoco.requestFocus() }
        }
    }
    CampoDiPasso(
        Frasi.t("ingresso_app.account.password"),
        valore,
        onCambia,
        aiuto = aiuto,
        acceso = acceso,
        contenuto = if (nuova) ContentType.NewPassword else ContentType.Password,
        tastiera = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Password,
            imeAction = if (nuova) ImeAction.Next else ImeAction.Go,
        ),
        onInvio = onInvio,
        trasforma = if (visibile) VisualTransformation.None else PasswordVisualTransformation(),
        fuoco = fuoco,
        accanto = {
            IconButton(onClick = { visibile = !visibile }) {
                Icon(
                    if (visibile) Segni.OcchioChiuso else Segni.Occhio,
                    contentDescription = Frasi.t(if (visibile) "ingresso_passi.password.nascondi" else "ingresso_passi.password.mostra"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}

/** «Incolla», con la parola che usa il telefono. */
@Composable
internal fun Incolla(acceso: Boolean, onTesto: (String) -> Unit) {
    val appunti = LocalClipboardManager.current
    Button(
        onClick = { appunti.getText()?.text?.takeIf { it.isNotBlank() }?.let(onTesto) },
        enabled = acceso,
        contentPadding = PaddingValues(horizontal = 16.dp),
        modifier = Modifier.height(40.dp),
    ) { Text(stringResource(android.R.string.paste), fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
}

@Composable
internal fun PulsanteCheAspetta(chiave: String, mentre: String, inCorso: Boolean, acceso: Boolean = true, onClick: () -> Unit) {
    PulsanteLargo(Frasi.t(if (inCorso) mentre else chiave), onClick, acceso = acceso && !inCorso)
}

/** Un'azione secondaria, scritta e basta. */
@Composable
internal fun PulsanteDiTesto(chiave: String, onClick: () -> Unit) {
    TextButton(
        onClick,
        contentPadding = PaddingValues(horizontal = 0.dp),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
    ) { Text(Frasi.t(chiave), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold) }
}

@Composable
internal fun StoCollegando() {
    Row(
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.5.dp)
        Text(Frasi.t("ingresso_app.collego"), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun AvvisoErrore(testo: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(16.dp))
            .padding(16.dp)
            .semantics { liveRegion = LiveRegionMode.Assertive },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val rosso = MaterialTheme.colorScheme.onErrorContainer
        Icon(Icons.Filled.Warning, contentDescription = null, tint = rosso, modifier = Modifier.size(20.dp))
        Text(testo, color = rosso, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 21.sp))
    }
}

/** Un foglio che spiega e si chiude: niente da scegliere. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FoglioSpiega(titolo: String, paragrafi: List<String>, onChiudi: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onChiudi, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                Frasi.t(titolo),
                style = MaterialTheme.typography.headlineSmall.copy(fontSize = 26.sp, lineHeight = 31.sp),
                modifier = Modifier.semantics { heading() },
            )
            paragrafi.forEach { Text(Frasi.t(it), style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 24.sp)) }
        }
    }
}
