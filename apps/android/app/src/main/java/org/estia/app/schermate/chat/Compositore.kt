// Il campo per scrivere, in fondo alla conversazione: cresce fino a sei
// righe, il tasto d'invio compare quando c'è qualcosa da mandare, e sopra
// c'è la striscia della risposta.

package org.estia.app.schermate.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.estia.app.Frasi

/** A che cosa si risponde, come lo dice la striscia sopra il campo. */
internal data class Risposta(val titolo: String, val testo: String)

@Composable
internal fun Compositore(
    testo: String,
    onTesto: (String) -> Unit,
    segnaposto: String,
    scrivibile: Boolean,
    inviabile: Boolean,
    risposta: Risposta?,
    onAnnullaRisposta: () -> Unit,
    errore: String?,
    fuoco: FocusRequester,
    onInvia: () -> Unit,
) {
    // L'ultima risposta resta in mano mentre la striscia si chiude.
    var mostrata by remember { mutableStateOf(risposta) }
    if (risposta != null) mostrata = risposta

    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, tonalElevation = 2.dp) {
        Column(
            Modifier
                .fillMaxWidth()
                // La tastiera, o la barra di sistema quando la tastiera è giù.
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                .padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            errore?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            AnimatedVisibility(
                visible = risposta != null,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                mostrata?.let { BarraDellaRisposta(it, onAnnullaRisposta) }
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Box(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    BasicTextField(
                        value = testo,
                        onValueChange = onTesto,
                        enabled = scrivibile,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.tertiary),
                        minLines = 1,
                        maxLines = 6,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(fuoco),
                        decorationBox = { campo ->
                            Box {
                                if (testo.isEmpty()) {
                                    Text(
                                        segnaposto,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                campo()
                            }
                        },
                    )
                }
                AnimatedVisibility(
                    visible = scrivibile && testo.isNotBlank(),
                    enter = expandHorizontally(expandFrom = Alignment.Start) + scaleIn() + fadeIn(),
                    exit = shrinkHorizontally(shrinkTowards = Alignment.Start) + scaleOut() + fadeOut(),
                ) {
                    FilledIconButton(
                        onClick = onInvia,
                        enabled = inviabile,
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = Modifier.padding(start = 6.dp).size(48.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = Frasi.t("app_chat.invia"))
                    }
                }
            }
        }
    }
}

/** Sopra il campo: a che cosa si sta rispondendo, e come smettere. */
@Composable
private fun BarraDellaRisposta(risposta: Risposta, onAnnulla: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(IconeChat.Rispondi, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
        Box(
            Modifier
                .width(3.dp)
                .height(34.dp)
                .background(MaterialTheme.colorScheme.tertiary, RoundedCornerShape(2.dp)),
        )
        Column(Modifier.weight(1f)) {
            Text(
                risposta.titolo,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.tertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                risposta.testo,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onAnnulla) {
            Icon(Icons.Filled.Close, contentDescription = Frasi.t("app_chat.annulla_risposta"))
        }
    }
}
