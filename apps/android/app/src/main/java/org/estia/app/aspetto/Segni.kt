// I segni del design del 22/12/2026: un tratto solo, estremi tondi, gli stessi
// sull'iPhone e qui. Pieni quando la cosa è accesa: la scheda in cui si è, il
// cuore messo.

package org.estia.app.aspetto

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

object Segni {
    private fun segno(
        nome: String,
        tracciato: String,
        pieno: Boolean = false,
        spessore: Float = 1.8f,
        specchio: Boolean = false,
    ): ImageVector = ImageVector.Builder(
        name = nome,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
        autoMirror = specchio,
    ).addPath(
        pathData = addPathNodes(tracciato),
        fill = if (pieno) SolidColor(Color.Black) else null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = spessore,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    ).build()

    val Globo: ImageVector by lazy {
        segno(
            "Globo",
            "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0z M3.5 12h17M12 3.5c3 2.6 3.8 5.5 3.8 8.5s-.8 " +
                "5.9-3.8 8.5c-3-2.6-3.8-5.5-3.8-8.5s.8-5.9 3.8-8.5z",
        )
    }

    val Casa: ImageVector by lazy {
        segno(
            "Casa",
            "M4 11 12 4l8 7v8a1 1 0 0 1-1 1h-4.5v-5.5h-5V20H5a1 1 0 0 1-1-1z",
        )
    }

    val CasaPiena: ImageVector by lazy {
        segno(
            "CasaPiena",
            "M4 11 12 4l8 7v8a1 1 0 0 1-1 1h-4.5v-5.5h-5V20H5a1 1 0 0 1-1-1z",
            pieno = true,
        )
    }

    val Aereo: ImageVector by lazy {
        segno(
            "Aereo",
            "M20.5 3.5 3.5 10l6.6 3.4 3.4 6.6z M10.1 13.4l4-4",
        )
    }

    val AereoPieno: ImageVector by lazy {
        segno(
            "AereoPieno",
            "M20.5 3.5 3.5 10l6.6 3.4 3.4 6.6z",
            pieno = true,
        )
    }

    val Campana: ImageVector by lazy {
        segno(
            "Campana",
            "M6 10a6 6 0 0 1 12 0c0 5 2 6.5 2 6.5H4S6 15 6 10z M10 19.5a2.2 2.2 0 0 0 4 0",
        )
    }

    val CampanaPiena: ImageVector by lazy {
        segno(
            "CampanaPiena",
            "M6 10a6 6 0 0 1 12 0c0 5 2 6.5 2 6.5H4S6 15 6 10z M10 19.5a2.2 2.2 0 0 0 4 0",
            pieno = true,
        )
    }

    val Persona: ImageVector by lazy {
        segno(
            "Persona",
            "M8 8a4 4 0 1 0 8 0a4 4 0 1 0 -8 0z M4.5 20c.6-3.8 3.6-5.6 7.5-5.6s6.9 1.8 7.5 5.6z",
        )
    }

    val PersonaPiena: ImageVector by lazy {
        segno(
            "PersonaPiena",
            "M8 8a4 4 0 1 0 8 0a4 4 0 1 0 -8 0z M4.5 20c.6-3.8 3.6-5.6 7.5-5.6s6.9 1.8 7.5 5.6z",
            pieno = true,
        )
    }

    val Piu: ImageVector by lazy {
        segno(
            "Piu",
            "M12 5v14M5 12h14",
        )
    }

    val Cerca: ImageVector by lazy {
        segno(
            "Cerca",
            "M4.5 11a6.5 6.5 0 1 0 13 0a6.5 6.5 0 1 0 -13 0z M16 16l4.5 4.5",
        )
    }

    val Indietro: ImageVector by lazy {
        segno(
            "Indietro",
            "M20 12H5M11.5 5.5 5 12l6.5 6.5",
            specchio = true,
        )
    }

    val Occhio: ImageVector by lazy {
        segno(
            "Occhio",
            "M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12z M9 12a3 3 0 1 0 6 0a3 3 0 " +
                "1 0 -6 0z",
        )
    }

    val OcchioChiuso: ImageVector by lazy {
        segno(
            "OcchioChiuso",
            "M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12z M5 5l14 14",
        )
    }

    val Qr: ImageVector by lazy {
        segno(
            "Qr",
            "M4 8V5a1 1 0 0 1 1-1h3M16 4h3a1 1 0 0 1 1 1v3M20 16v3a1 1 0 0 1-1 1h-3M8 20H5a1 1 0 0 1-1-1v-3" +
                "M8 8h3v3H8zM13 13h3v3h-3zM13.5 8.5h2M8.5 14v2",
        )
    }

    val Chiave: ImageVector by lazy {
        segno(
            "Chiave",
            "M4 8a4 4 0 1 0 8 0a4 4 0 1 0 -8 0z M11 11l8.5 8.5M16 16l2-2",
        )
    }

    val Chiudi: ImageVector by lazy {
        segno(
            "Chiudi",
            "M6 6l12 12M18 6 6 18",
        )
    }

    val Avanti: ImageVector by lazy {
        segno(
            "Avanti",
            "M9 5l7 7-7 7",
            specchio = true,
        )
    }

    val Giu: ImageVector by lazy {
        segno(
            "Giu",
            "M5 9l7 7 7-7",
        )
    }

    val Cuore: ImageVector by lazy {
        segno(
            "Cuore",
            "M12 20S4 15.2 4 9.3A4.3 4.3 0 0 1 12 7a4.3 4.3 0 0 1 8 2.3C20 15.2 12 20 12 20z",
        )
    }

    val CuorePieno: ImageVector by lazy {
        segno(
            "CuorePieno",
            "M12 20S4 15.2 4 9.3A4.3 4.3 0 0 1 12 7a4.3 4.3 0 0 1 8 2.3C20 15.2 12 20 12 20z",
            pieno = true,
        )
    }

    val Fumetto: ImageVector by lazy {
        segno(
            "Fumetto",
            "M20 11.5a7.5 7.5 0 0 1-11 6.6L4.5 19.5l1.3-4.2A7.5 7.5 0 1 1 20 11.5z",
        )
    }

    val Puntini: ImageVector by lazy {
        segno(
            "Puntini",
            "M5.5 12h.01M12 12h.01M18.5 12h.01",
            spessore = 3f,
        )
    }

    val Foto: ImageVector by lazy {
        segno(
            "Foto",
            "M6 5h12a2.5 2.5 0 0 1 2.5 2.5v9a2.5 2.5 0 0 1 -2.5 2.5h-12a2.5 2.5 0 0 1 -2.5 -2.5v-9a2.5 2.5 " +
                "0 0 1 2.5 -2.5z M7.5 10a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0 -3 0z M4 17l5-4 3.5 2.7L16 12l4.5 4",
        )
    }

    val Su: ImageVector by lazy {
        segno(
            "Su",
            "M12 19V5M6 11l6-6 6 6",
        )
    }

    val Ingranaggio: ImageVector by lazy {
        segno(
            "Ingranaggio",
            "M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z M5.5 12a6.5 6.5 0 1 0 13 0a6.5 6.5 0 1 0 -13 0z M12 2.8v2.7" +
                "M12 18.5v2.7M2.8 12h2.7M18.5 12h2.7M5.5 5.5l1.9 1.9M16.6 16.6l1.9 1.9M18.5 5.5l-1.9 1.9M7.4 " +
                "16.6l-1.9 1.9",
        )
    }

    val Persone: ImageVector by lazy {
        segno(
            "Persone",
            "M5.5 8.5a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0z M2.5 19.5c.5-3.3 3-5 6.5-5s6 1.7 6.5 5M15.5 5.3" +
                "a3.5 3.5 0 0 1 0 6.4M18 14.9c2 .7 3.2 2.3 3.5 4.6",
        )
    }

    val Copia: ImageVector by lazy {
        segno(
            "Copia",
            "M10 8h8a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2h-8a2 2 0 0 1 -2 -2v-8a2 2 0 0 1 2 -2z M16 8V5a1 1 0 0 " +
                "0-1-1H5a1 1 0 0 0-1 1v10a1 1 0 0 0 1 1h3",
        )
    }

    val Fatto: ImageVector by lazy {
        segno(
            "Fatto",
            "M5 12.5l4.5 4.5L19 7.5",
            spessore = 3f,
        )
    }

    val AltreApp: ImageVector by lazy {
        segno(
            "AltreApp",
            "M12 15V3.5M8 7l4-3.5L16 7M7 11H5.5v9.5h13V11H17",
        )
    }

    val Cestino: ImageVector by lazy {
        segno(
            "Cestino",
            "M5 7h14M10 7V4.5h4V7M7 7l1 13h8l1-13",
        )
    }

    val Telefono: ImageVector by lazy {
        segno("Telefono", "M8.5 3h7a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2h-7a2 2 0 0 1 -2 -2v-14a2 2 0 0 1 2 -2z M11 18h2")
    }

    val PersonaPiu: ImageVector by lazy {
        segno("PersonaPiu", "M6.5 8.5a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0z M3.5 19.5c.5-3.3 3-5 6.5-5s6 1.7 6.5 5M18.5 7v6M15.5 10h6")
    }

    val MezzaLuna: ImageVector by lazy {
        segno("MezzaLuna", "M19.5 14.5A8 8 0 0 1 9.5 4.5a8 8 0 1 0 10 10z")
    }

    val Disco: ImageVector by lazy {
        segno("Disco", "M5 5h14v14h-14z M5 13.5h14M8.5 16.3h.1M12 16.3h3.5")
    }

    val Battito: ImageVector by lazy {
        segno("Battito", "M3 12.5h4l2.5-6.5 4.5 12 2.5-5.5h4.5")
    }

    /** Il foglio con la penna: scrivere un messaggio nuovo. */
    val Scrivi: ImageVector by lazy {
        segno("Scrivi", "M12 5H6.5a2 2 0 0 0 -2 2v10.5a2 2 0 0 0 2 2H17a2 2 0 0 0 2 -2V12 M10 14l.7-3.2L18.3 3.2a1.7 1.7 0 0 1 2.5 2.5L13.2 13.3z")
    }
}
