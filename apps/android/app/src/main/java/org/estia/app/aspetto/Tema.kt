// Colori e caratteri del design approvato il 22/12/2026, dagli stessi valori
// dell'app iPhone: fondo bianco, testo scuro, e i due colori che dicono dove
// va ciò che scrivi. Ocra è la Casa, ardesia è la Rete; stanno solo lì, non
// sui pulsanti qualunque, che sono scuri. I componenti restano quelli di
// Material 3, con i loro gesti e le loro transizioni (ADR 0051 §1): qui si
// danno solo colori e caratteri.

package org.estia.app.aspetto

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import org.estia.app.Modo
import org.estia.app.R

private val chiaro = lightColorScheme(
    primary = Color(0xFF16211C),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFF7E6C1),
    onPrimaryContainer = Color(0xFF7A5200),
    secondary = Color(0xFF16211C),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE4E9E6),
    onSecondaryContainer = Color(0xFF16211C),
    tertiary = Color(0xFF7A5200),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF7E6C1),
    onTertiaryContainer = Color(0xFF7A5200),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF16211C),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF16211C),
    surfaceTint = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFEEF1EF),
    onSurfaceVariant = Color(0xFF5E6964),
    inverseSurface = Color(0xFF16211C),
    inverseOnSurface = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFEEF1EF),
    surfaceContainerHigh = Color(0xFFEEF1EF),
    surfaceContainerHighest = Color(0xFFE4E9E6),
    outline = Color(0xFFE1E6E3),
    outlineVariant = Color(0xFFE1E6E3),
    error = Color(0xFFBC3B26),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFBEAE7),
    onErrorContainer = Color(0xFFBC3B26),
)

private val scuro = darkColorScheme(
    primary = Color(0xFFEDF1EE),
    onPrimary = Color(0xFF0C1210),
    primaryContainer = Color(0xFF3A2F17),
    onPrimaryContainer = Color(0xFFF0B84A),
    secondary = Color(0xFFEDF1EE),
    onSecondary = Color(0xFF0C1210),
    secondaryContainer = Color(0xFF2A3530),
    onSecondaryContainer = Color(0xFFEDF1EE),
    tertiary = Color(0xFFF0B84A),
    onTertiary = Color(0xFF0C1210),
    tertiaryContainer = Color(0xFF3A2F17),
    onTertiaryContainer = Color(0xFFF0B84A),
    background = Color(0xFF0C1210),
    onBackground = Color(0xFFEDF1EE),
    surface = Color(0xFF0C1210),
    onSurface = Color(0xFFEDF1EE),
    surfaceTint = Color(0xFF0C1210),
    surfaceVariant = Color(0xFF1C2521),
    onSurfaceVariant = Color(0xFF9DA9A3),
    inverseSurface = Color(0xFFEDF1EE),
    inverseOnSurface = Color(0xFF0C1210),
    surfaceContainerLowest = Color(0xFF0C1210),
    surfaceContainerLow = Color(0xFF1A2320),
    surfaceContainer = Color(0xFF1C2521),
    surfaceContainerHigh = Color(0xFF1C2521),
    surfaceContainerHighest = Color(0xFF2A3530),
    outline = Color(0xFF232D29),
    outlineVariant = Color(0xFF232D29),
    error = Color(0xFFEE8A7F),
    onError = Color(0xFF0C1210),
    errorContainer = Color(0xFF2A1512),
    onErrorContainer = Color(0xFFEE8A7F),
)

/** Besley sta in un posto solo: la targa col nome della Casa. */
@OptIn(ExperimentalTextApi::class)
val Besley = FontFamily(
    Font(
        R.font.besley,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600)),
    ),
)

/** Atkinson Hyperlegible Next per tutto ciò che si legge. */
@OptIn(ExperimentalTextApi::class)
val Atkinson = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold, FontWeight.ExtraBold).flatMap { peso ->
        listOf(
            Font(
                R.font.atkinson_hyperlegible_next,
                weight = peso,
                variationSettings = FontVariation.Settings(FontVariation.weight(peso.weight)),
            ),
            Font(
                R.font.atkinson_hyperlegible_next_italic,
                weight = peso,
                style = FontStyle.Italic,
                variationSettings = FontVariation.Settings(FontVariation.weight(peso.weight)),
            ),
        )
    },
)

private fun Typography.conCaratteri(): Typography {
    fun titolo(stile: TextStyle) = stile.copy(fontFamily = Atkinson, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.sp)
    // Material allarga le lettere per Roboto: Atkinson è già larga di suo.
    fun corpo(stile: TextStyle) = stile.copy(fontFamily = Atkinson, letterSpacing = 0.sp)
    return copy(
        displayLarge = titolo(displayLarge),
        displayMedium = titolo(displayMedium),
        displaySmall = titolo(displaySmall),
        headlineLarge = titolo(headlineLarge),
        headlineMedium = titolo(headlineMedium),
        headlineSmall = titolo(headlineSmall),
        titleLarge = corpo(titleLarge).copy(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
        titleMedium = corpo(titleMedium),
        titleSmall = corpo(titleSmall),
        bodyLarge = corpo(bodyLarge),
        bodyMedium = corpo(bodyMedium),
        bodySmall = corpo(bodySmall),
        labelLarge = corpo(labelLarge),
        labelMedium = corpo(labelMedium),
        labelSmall = corpo(labelSmall),
    )
}

private val caratteri = Typography().conCaratteri()

/** Giorno, notte, o come il telefono. La scelta resta su questo telefono. */
enum class Aspetto(val chiave: String) {
    Automatico("app_ui.aspetto.automatico"),
    Giorno("app_ui.aspetto.giorno"),
    Notte("app_ui.aspetto.notte"),
    ;

    companion object {
        private const val VOCE = "aspetto"
        private var _scelto by mutableStateOf(Automatico)
        val scelto: Aspetto get() = _scelto

        private fun preferenze(contesto: Context) = contesto.getSharedPreferences("estia", Context.MODE_PRIVATE)

        fun carica(contesto: Context) {
            val scritto = preferenze(contesto).getString(VOCE, null)
            _scelto = entries.firstOrNull { it.name == scritto } ?: Automatico
        }

        fun scegli(contesto: Context, aspetto: Aspetto) {
            _scelto = aspetto
            preferenze(contesto).edit().putString(VOCE, aspetto.name).apply()
        }
    }
}

/** Se si disegna con i colori della notte: lo dice il tema, non il telefono. */
val LocalNotte = staticCompositionLocalOf { false }

@Composable
fun EstiaTema(contenuto: @Composable () -> Unit) {
    val notte = when (Aspetto.scelto) {
        Aspetto.Automatico -> isSystemInDarkTheme()
        Aspetto.Giorno -> false
        Aspetto.Notte -> true
    }
    CompositionLocalProvider(LocalNotte provides notte) {
        MaterialTheme(
            colorScheme = if (notte) scuro else chiaro,
            typography = caratteri,
        ) {
            BarreDiSistema(scritteChiare = notte)
            // Anche fuori da una Surface si scrive con l'inchiostro del tema:
            // il nero di partenza di notte non si leggerebbe.
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground, content = contenuto)
        }
    }
}

/*
 * I colori che dicono dove sei: ocra in Casa, ardesia in Rete. Gli stessi
 * valori dell'app iPhone.
 */
private fun colore(chiaro: Long, scuro: Long, buio: Boolean) = Color(if (buio) scuro else chiaro)

object Lenti {
    /** Un segno sul fondo della pagina: di giorno l'ocra è più scuro, o non arriverebbe a 3:1. */
    @Composable
    fun segno(modo: Modo): Color {
        val buio = LocalNotte.current
        return if (modo == Modo.Casa) colore(0xFFC68400, 0xFFEDB03A, buio) else colore(0xFF2F6480, 0xFF6FB0D0, buio)
    }

    @Composable
    fun pieno(modo: Modo): Color =
        if (modo == Modo.Casa) Color(0xFFEDB03A) else colore(0xFF2F6480, 0xFF6FB0D0, LocalNotte.current)

    @Composable
    fun sopraPieno(modo: Modo): Color =
        if (modo == Modo.Casa) Color(0xFF221803) else colore(0xFFFFFFFF, 0xFF08171F, LocalNotte.current)

    /** Il cuore acceso: non cambia con la lente. */
    @Composable
    fun cuore(): Color = colore(0xFFBC3B26, 0xFFD8573F, LocalNotte.current)

    /** Il segno dei non letti. */
    @Composable
    fun rosso(): Color = colore(0xFFBC3B26, 0xFFC74A33, LocalNotte.current)

    @Composable
    fun bene(): Color = colore(0xFF2A6B4C, 0xFF84C7A0, LocalNotte.current)

    /** I collegamenti scritti in un testo. */
    @Composable
    fun collegamento(): Color = pieno(Modo.Rete)

    /** Un pulsante sopra un avviso, che ha il fondo del colore del testo. */
    @Composable
    fun sopraInverso(): Color = colore(0xFFEDB03A, 0xFF7A5200, LocalNotte.current)
}

/** I colori dei quadratini nelle impostazioni, gli stessi dell'iPhone. */
enum class ColoreIcona(private val giorno: Long, private val notte: Long = giorno) {
    Ardesia(0xFF2F6480), Bosco(0xFF2A6B4C), Ocra(0xFFB37A0E), Terracotta(0xFFA8502F), Notte(0xFF2B3A4A, 0xFF43566A),
    Grigio(0xFF6F7A75), Rosso(0xFFBC3B26),
    ;

    val colore: Color
        @Composable get() = Color(if (LocalNotte.current) notte else giorno)
}
