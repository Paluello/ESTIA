// I segni di ESTIA, dal design approvato il 22/12/2026: il bollino che dice
// chi legge, il pavimento di piastrelle della Casa e la targa col suo nome.

import SwiftUI
import UIKit

/// Il bollino tondo: casetta su ocra per ciò che resta in Casa, globo su
/// ardesia per ciò che va in Rete. Accanto c'è sempre scritto, quindi
/// VoiceOver lo salta.
struct Bollino: View {
    let lente: Lente
    var lato: CGFloat = 22

    var body: some View {
        Image(systemName: lente == .istanza ? "house.fill" : "globe")
            .font(.system(size: lato * 0.54, weight: .bold))
            .foregroundStyle(Tema.sopraPieno(lente))
            .frame(width: lato, height: lato)
            .background(Tema.pieno(lente), in: Circle())
            .accessibilityHidden(true)
    }
}

/// Il pavimento della Casa: la sua piastrella, ripetuta.
struct Pavimento: View {
    let chiave: String
    var lato: CGFloat = 65
    @Environment(\.displayScale) private var scala

    var body: some View {
        let d = Piastrella.disegno(chiave)
        Canvas(opaque: true) { ctx, size in
            // Un numero intero di piastrelle in larghezza, così ai bordi non
            // resta mezza.
            let colonne = max(1, (size.width / lato).rounded())
            // Lati e metà cadono su pixel interi, o fra una piastrella e
            // l'altra si vede un filo; l'ultima a destra sborda di poco.
            let passo = (size.width / colonne * scala / 2).rounded(.up) * 2 / scala
            ctx.fill(Path(CGRect(origin: .zero, size: size)), with: .color(Piastrella.fondo(d)))
            for riga in 0..<Int((size.height / passo).rounded(.up)) {
                for colonna in 0..<Int(colonne) {
                    var qui = ctx
                    qui.translateBy(x: CGFloat(colonna) * passo, y: CGFloat(riga) * passo)
                    qui.scaleBy(x: passo / 100, y: passo / 100)
                    Piastrella.dipingi(qui, d)
                }
            }
        }
        .accessibilityHidden(true)
    }
}

/// La targa smaltata col nome della Casa. I colori sono fissi: è un oggetto,
/// non segue il tema.
struct Targa: View {
    let nome: String
    var dimensione: CGFloat = 27

    private static let blu = Color(chiaro: 0x2F4F6E, scuro: 0x2F4F6E)
    private static let smalto = Color(chiaro: 0xFDFDFB, scuro: 0xFDFDFB)

    var body: some View {
        Text(nome)
            .font(Tema.insegna(dimensione))
            .multilineTextAlignment(.center)
            .lineLimit(3)
            .minimumScaleFactor(0.6)
            .foregroundStyle(Self.blu)
            .padding(.horizontal, 22)
            .padding(.top, 12)
            .padding(.bottom, 13)
            .overlay(RoundedRectangle(cornerRadius: 6, style: .continuous).stroke(Self.blu, lineWidth: 2.5))
            .padding(6)
            .background(Self.smalto, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            .shadow(color: .black.opacity(0.28), radius: 12, y: 8)
            .padding(.horizontal, 32)
            .accessibilityAddTraits(.isHeader)
    }
}

/// In cima alle pagine di una Casa: il suo pavimento, con la targa sopra. Va
/// sotto la barra di sistema, che resta col solo pulsante per tornare.
struct TestataCasa: View {
    let nome: String
    let chiave: String?
    var altezza: CGFloat = 300
    /// La Casa è spenta: il pavimento perde il colore.
    var spenta = false

    var body: some View {
        ZStack {
            if let chiave {
                Pavimento(chiave: chiave)
                    .saturation(spenta ? 0 : 1)
                    .opacity(spenta ? 0.45 : 1)
            } else {
                Tema.superficie2
            }
            Targa(nome: nome)
                .padding(.top, 48)
        }
        .frame(maxWidth: .infinity)
        .frame(height: altezza)
        .clipped()
    }
}

/// La freccetta: c'è solo dove toccando si apre qualcosa.
struct Freccetta: View {
    var body: some View {
        Image(systemName: "chevron.right")
            .font(.system(size: 14, weight: .semibold))
            .foregroundStyle(Tema.testoTenue)
            .accessibilityHidden(true)
    }
}

/// Un titolo dentro una pagina («14 persone», «Case vicine»).
struct TitoloSezione: View {
    let testo: String

    init(_ testo: String) { self.testo = testo }

    var body: some View {
        Text(testo)
            .font(Tema.misura(21, relativo: .title3, peso: .bold))
            .foregroundStyle(Tema.testo)
            .frame(maxWidth: .infinity, alignment: .leading)
            .accessibilityAddTraits(.isHeader)
    }
}

/// Il pulsante largo e scuro: l'azione principale di una pagina.
struct PulsanteLargoScuro: ButtonStyle {
    @Environment(\.isEnabled) private var acceso

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(Tema.corpo(.body, peso: .bold))
            // Spento resta leggibile: cambia fondo, non sbiadisce la scritta.
            .foregroundStyle(acceso ? Tema.sfondo : Tema.testoTenue)
            .multilineTextAlignment(.center)
            .padding(.horizontal, 12)
            .padding(.vertical, 8)
            .frame(maxWidth: .infinity, minHeight: 52)
            .background(acceso ? Tema.testo : Tema.superficie2, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            .scaleEffect(configuration.isPressed ? 0.97 : 1)
            .animation(.easeOut(duration: 0.15), value: configuration.isPressed)
    }
}

/// Il pulsante largo e quieto: la seconda azione.
struct PulsanteLargoTenue: ButtonStyle {
    @Environment(\.isEnabled) private var acceso

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(Tema.corpo(.body, peso: .bold))
            .foregroundStyle(Tema.testo)
            .multilineTextAlignment(.center)
            .padding(.horizontal, 12)
            .padding(.vertical, 8)
            .frame(maxWidth: .infinity, minHeight: 52)
            .background(Tema.superficie2, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            .opacity(acceso ? 1 : 0.55)
            .scaleEffect(configuration.isPressed ? 0.97 : 1)
            .animation(.easeOut(duration: 0.15), value: configuration.isPressed)
    }
}

/// L'interruttore Casa | Rete: il selettore segmentato di iOS, quello vero
/// (`UISegmentedControl`), non uno disegnato da noi. Mattia ha scelto
/// l'interruttore il 22/12/2026 e il 24 ha chiesto che fosse quello
/// dell'iPhone: vetro, trascinamento e misure li mette il sistema.
///
/// Non passa da `Picker`, che nella barra in alto a volte mostra per un attimo
/// le scritte doppie (developer.apple.com/forums/thread/835868).
struct InterruttoreLente: View {
    @Binding var lente: Lente
    /// Largo quanto la pagina, o quanto basta (in cima alla Home).
    var pieno = true
    /// Sul foglio colorato di Scrivi: chiaro o scuro secondo il foglio, non
    /// secondo il telefono.
    var aspetto: ColorScheme?

    var body: some View {
        SegmentiLente(lente: $lente, aspetto: aspetto)
            .frame(maxWidth: pieno ? .infinity : 200)
            .accessibilityElement(children: .contain)
            .accessibilityLabel(Frasi.t("modo.etichetta"))
    }
}

private struct SegmentiLente: UIViewRepresentable {
    @Binding var lente: Lente
    let aspetto: ColorScheme?
    /// Si legge perché cambiando la grandezza del testo si rifaccia il carattere.
    @Environment(\.dynamicTypeSize) private var caratteri

    func makeCoordinator() -> Regista { Regista(self) }

    func makeUIView(context: Context) -> UISegmentedControl {
        let segmenti = UISegmentedControl(items: Lente.allCases.map {
            $0 == .istanza ? Frasi.t("app_ui.casa") : Frasi.t("app_ui.rete")
        })
        segmenti.selectedSegmentIndex = Self.posto(lente)
        segmenti.addTarget(context.coordinator, action: #selector(Regista.scelto(_:)), for: .valueChanged)
        return segmenti
    }

    func updateUIView(_ segmenti: UISegmentedControl, context: Context) {
        context.coordinator.padre = self
        if context.coordinator.caratteri != caratteri {
            context.coordinator.caratteri = caratteri
            segmenti.setTitleTextAttributes([.font: Tema.carattereDiSistema(15, .semibold, .subheadline, massimo: 21)], for: .normal)
        }
        segmenti.overrideUserInterfaceStyle = switch aspetto {
        case .light: .light
        case .dark: .dark
        default: .unspecified
        }
        let posto = Self.posto(lente)
        if segmenti.selectedSegmentIndex != posto { segmenti.selectedSegmentIndex = posto }
    }

    func sizeThatFits(_ proposta: ProposedViewSize, uiView: UISegmentedControl, context: Context) -> CGSize? {
        let sua = uiView.intrinsicContentSize
        let larghezza = proposta.width.flatMap { $0.isFinite ? $0 : nil } ?? max(sua.width, 200)
        return CGSize(width: larghezza, height: max(sua.height, 36))
    }

    private static func posto(_ lente: Lente) -> Int { Lente.allCases.firstIndex(of: lente) ?? 0 }

    @MainActor
    final class Regista: NSObject {
        var padre: SegmentiLente
        var caratteri: DynamicTypeSize?

        init(_ padre: SegmentiLente) { self.padre = padre }

        @objc func scelto(_ segmenti: UISegmentedControl) {
            guard Lente.allCases.indices.contains(segmenti.selectedSegmentIndex) else { return }
            padre.lente = Lente.allCases[segmenti.selectedSegmentIndex]
        }
    }
}
