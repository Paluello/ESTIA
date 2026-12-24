// Colori e caratteri del design approvato il 22/12/2026: fondo bianco, testo
// scuro, e i due colori che dicono dove va ciò che scrivi. Ocra è la Casa,
// ardesia è la Rete; stanno solo lì, non sui pulsanti qualunque.
//
// I componenti di sistema (barre, schede, fogli) restano di sistema: su iOS 26
// sono Liquid Glass da soli. Qui si danno solo i colori e i caratteri.

import SwiftUI
import UIKit

enum Tema {
    static let sfondo = Color(chiaro: 0xFFFFFF, scuro: 0x0C1210)
    /// Le righe degli elenchi: uguale al fondo, perché siano piane.
    static let superficie = Color(chiaro: 0xFFFFFF, scuro: 0x0C1210)
    /// Il grigio tenue di riquadri, campi e pulsanti quieti.
    static let superficie2 = Color(chiaro: 0xEEF1EF, scuro: 0x1C2521)
    /// Le pagine fatte come le Impostazioni dell'iPhone: fondo grigio, gruppi
    /// di righe bianche. Al buio è il contrario: gruppi più chiari del fondo.
    static let fondoGruppi = Color(chiaro: 0xF0F3F1, scuro: 0x0C1210)
    static let rigaGruppo = Color(chiaro: 0xFFFFFF, scuro: 0x1C2521)
    /// Un titolo che c'è ma non è quello acceso («Rete» mentre guardi la Casa).
    static let spento = Color(chiaro: 0x6F7A75, scuro: 0x7C8983)
    static let bordo = Color(chiaro: 0xE1E6E3, scuro: 0x232D29)
    static let testo = Color(chiaro: 0x16211C, scuro: 0xEDF1EE)
    static let testoTenue = Color(chiaro: 0x5E6964, scuro: 0x9DA9A3)
    static let accento = Color(chiaro: 0xEDB03A, scuro: 0xEDB03A)
    static let testoAccento = Color(chiaro: 0x7A5200, scuro: 0xF0B84A)
    static let sopraAccento = Color(chiaro: 0x221803, scuro: 0x221803)
    static let pericolo = Color(chiaro: 0xBC3B26, scuro: 0xEE8A7F)
    static let sfondoPericolo = Color(chiaro: 0xFBEAE7, scuro: 0x2A1512)
    /// L'ardesia della Rete, e ciò che ci sta sopra.
    static let rete = Color(chiaro: 0x2F6480, scuro: 0x6FB0D0)
    static let sopraRete = Color(chiaro: 0xFFFFFF, scuro: 0x08171F)
    /// Il cuore acceso: non cambia con la lente.
    static let cuore = Color(chiaro: 0xBC3B26, scuro: 0xD8573F)
    /// Il segno dei non letti.
    static let rosso = Color(chiaro: 0xBC3B26, scuro: 0xC74A33)
    static let bene = Color(chiaro: 0x2A6B4C, scuro: 0x84C7A0)

    /// Il + della barra è solo un segno, senza cerchio: di giorno l'ocra è più
    /// scuro di quello dei fondi, o sul vetro chiaro non arriverebbe a 3:1.
    static let segnoCasa = Color(chiaro: 0xC68400, scuro: 0xEDB03A)
    static func segno(_ lente: Lente) -> Color { lente == .istanza ? segnoCasa : rete }

    /// Il colore che dice chi legge: ocra la Casa, ardesia la Rete.
    static func pieno(_ lente: Lente) -> Color { lente == .istanza ? accento : rete }
    static func sopraPieno(_ lente: Lente) -> Color { lente == .istanza ? sopraAccento : sopraRete }

    /// La nuvoletta di chi scrive: l'ocra schiarito, perché sopra ci stiano
    /// il testo e la doppia spunta in `testoAccento`.
    static let nuvolaMia = Color(chiaro: 0xF7E6C1, scuro: 0x3A2F17)

    /// I titoli: Atkinson, molto forte.
    static func titolo(_ dimensione: CGFloat = 28, relativo: Font.TextStyle = .largeTitle) -> Font {
        .custom("Atkinson Hyperlegible Next", size: dimensione, relativeTo: relativo).weight(.heavy)
    }

    /// Besley sta in un posto solo: la targa col nome della Casa.
    static func insegna(_ dimensione: CGFloat) -> Font {
        .custom("Besley", size: dimensione, relativeTo: .title).weight(.bold)
    }

    /// Una misura precisa di Atkinson, che segue il testo grande del telefono.
    static func misura(_ dimensione: CGFloat, relativo: Font.TextStyle = .body, peso: Font.Weight = .regular) -> Font {
        .custom("Atkinson Hyperlegible Next", size: dimensione, relativeTo: relativo).weight(peso)
    }

    /// Atkinson per i componenti di UIKit, che segue il testo grande fino a
    /// `massimo` dove lo spazio è quello che è.
    @MainActor
    static func carattereDiSistema(
        _ dimensione: CGFloat, _ peso: UIFont.Weight, _ stile: UIFont.TextStyle, massimo: CGFloat = .greatestFiniteMagnitude
    ) -> UIFont {
        let descrizione = UIFontDescriptor(fontAttributes: [
            .family: "Atkinson Hyperlegible Next",
            .traits: [UIFontDescriptor.TraitKey.weight: peso.rawValue],
        ])
        let base = UIFont(descriptor: descrizione, size: dimensione)
        let misure = UIFontMetrics(forTextStyle: stile)
        return massimo == .greatestFiniteMagnitude
            ? misure.scaledFont(for: base) : misure.scaledFont(for: base, maximumPointSize: massimo)
    }

    /// I titoli delle barre di sistema, nel carattere dell'app. Si tocca solo
    /// il testo: il fondo resta quello di iOS, col suo vetro.
    @MainActor
    static func vestiLeBarre() {
        let barra = UINavigationBar.appearance()
        barra.largeTitleTextAttributes = [.font: carattereDiSistema(31, .heavy, .largeTitle)]
        barra.titleTextAttributes = [.font: carattereDiSistema(17, .bold, .headline)]
    }

    /// Atkinson Hyperlegible Next per tutto ciò che si legge.
    static func corpo(_ stile: Font.TextStyle = .body, peso: Font.Weight = .regular) -> Font {
        .custom("Atkinson Hyperlegible Next", size: dimensione(stile), relativeTo: stile).weight(peso)
    }

    private static func dimensione(_ stile: Font.TextStyle) -> CGFloat {
        switch stile {
        case .largeTitle: 34
        case .title: 28
        case .title2: 22
        case .title3: 20
        case .headline, .body: 17
        case .callout: 16
        case .subheadline: 15
        case .footnote: 13
        case .caption: 12
        case .caption2: 11
        @unknown default: 17
        }
    }
}

extension Color {
    init(chiaro: UInt32, scuro: UInt32) {
        self.init(uiColor: UIColor { tratti in
            UIColor(esadecimale: tratti.userInterfaceStyle == .dark ? scuro : chiaro)
        })
    }
}

extension UIColor {
    convenience init(esadecimale: UInt32) {
        self.init(
            red: CGFloat((esadecimale >> 16) & 0xFF) / 255,
            green: CGFloat((esadecimale >> 8) & 0xFF) / 255,
            blue: CGFloat(esadecimale & 0xFF) / 255,
            alpha: 1
        )
    }
}
