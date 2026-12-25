// I volti e gli avvisi che più schermate condividono: il cerchio con
// l'iniziale, i sei colori d'avatar e lo stato vuoto più semplice.

package org.estia.app.schermate

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.estia.app.aspetto.Besley
import org.estia.app.aspetto.LocalNotte

internal val coloriAvatar = listOf(
    Color(0xFFF6E3B4) to Color(0xFF6B4700),
    Color(0xFFD5E6DA) to Color(0xFF1F4A39),
    Color(0xFFD7E5EE) to Color(0xFF204A62),
    Color(0xFFF3D9CF) to Color(0xFF7D2F1E),
    Color(0xFFE4DDF0) to Color(0xFF4A3A75),
    Color(0xFFE3E6C8) to Color(0xFF4A5216),
)

internal val coloriAvatarScuri = listOf(
    Color(0xFF3B2E0E) to Color(0xFFEBC56E),
    Color(0xFF173326) to Color(0xFF93CFAB),
    Color(0xFF162F3D) to Color(0xFF8FC0DE),
    Color(0xFF3C1D15) to Color(0xFFEBA18D),
    Color(0xFF2A2240) to Color(0xFFC4B5EE),
    Color(0xFF2B2F12) to Color(0xFFC9D08A),
)

/** L'iniziale nel cerchio, con uno dei sei colori d'avatar scelto dalla chiave. */
@Composable
fun Iniziale(nome: String, chiave: String) {
    var somma = 0
    for (c in chiave) somma = (somma * 31 + c.code) and 0xFFFF
    val tavolozza = if (LocalNotte.current) coloriAvatarScuri else coloriAvatar
    val (sfondo, testo) = tavolozza[somma % tavolozza.size]
    Surface(color = sfondo, contentColor = testo, shape = CircleShape, modifier = Modifier.size(40.dp).clearAndSetSemantics {}) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                nome.take(1).uppercase(),
                fontFamily = Besley,
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
}

@Composable
fun Avviso(titolo: String, testo: String, icona: ImageVector? = null, azione: (@Composable () -> Unit)? = null) {
    // Dentro PullToRefreshBox serve qualcosa che scorra, perché il gesto parta.
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
        item {
            Column(
                Modifier.fillMaxWidth().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (icona != null) {
                    Icon(
                        icona,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(44.dp),
                    )
                }
                Text(titolo, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                if (testo.isNotEmpty()) {
                    Text(
                        testo,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
                azione?.invoke()
            }
        }
    }
}
