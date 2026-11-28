// Dentro la Casa. Le schede sono quelle di sistema: su iOS 26 la barra è
// Liquid Glass da sé, e si riduce scorrendo (ADR 0051 §1).
//
// Cinque voci, come un social: Home, Messaggi, Scrivi (al centro), Cerca,
// Profilo. Qui vivono anche l'ascolto delle novità e l'elenco delle conversazioni:
// stanno sopra le schede perché i messaggi arrivano anche mentre si guarda
// la bacheca, e il numero dei non letti sta sulla scheda.

import SwiftUI
import UIKit

struct Dentro: View {
    @EnvironmentObject private var casa: Casa
    @Environment(\.scenePhase) private var faseDellaScena
    @StateObject private var ascolto = Ascolto()
    @StateObject private var elenco = ElencoChat()
    @StateObject private var sociale = Sociale()
    @State private var scheda: Scheda = .home

    /// Le cinque voci della barra. «Scrivi» sta al centro e non è una scheda
    /// vera: apre il compositore sopra quella che si sta guardando, che resta
    /// scelta.
    enum Scheda: Hashable {
        case home, messaggi, crea, cerca, profilo
    }

    private var selezione: Binding<Scheda> {
        Binding(
            get: { scheda },
            set: { nuova in
                if nuova == .crea {
                    sociale.scrivi()
                } else {
                    scheda = nuova
                }
            }
        )
    }

    var body: some View {
        TabView(selection: selezione) {
            Tab(Frasi.t("nav.home"), systemImage: "house", value: Scheda.home) {
                Bacheca()
            }
            Tab(Frasi.t("nav.messaggi"), systemImage: "bubble.left.and.bubble.right", value: Scheda.messaggi) {
                Messaggi()
            }
            .badge(elenco.nonLettiTotali)
            Tab(value: Scheda.crea) {
                Color.clear
            } label: {
                Label {
                    Text(Frasi.t("nav.crea"))
                } icon: {
                    Image(uiImage: IconaScrivi.immagine)
                        .renderingMode(.original)
                }
            }
            Tab(Frasi.t("nav.cerca"), systemImage: "magnifyingglass", value: Scheda.cerca) {
                SchermataCerca()
            }
            Tab(Frasi.t("nav.profilo"), systemImage: "person.crop.circle", value: Scheda.profilo) {
                Profilo()
            }
        }
        .modifier(BarraCheSiRiduce())
        .sheet(isPresented: $sociale.compositoreAperto) {
            SchermataCrea()
                .environmentObject(casa)
                .environmentObject(sociale)
                .presentationDetents([.large])
        }
        .environmentObject(ascolto)
        .environmentObject(elenco)
        .environmentObject(sociale)
        .task { elenco.collega(casa: casa, ascolto: ascolto) }
        .task { await sociale.caricaRelazioni(casa) }
        // L'attesa lunga gira solo in primo piano: quando la scena cambia
        // fase il `.task` si cancella, e riparte al ritorno.
        .task(id: faseDellaScena == .active) {
            guard faseDellaScena == .active else { return }
            await ascolto.ascolta(casa)
        }
    }
}

/// L'icona di «Scrivi»: il più nel cerchio pieno d'ocra, disegnata con i suoi
/// colori invece che col tono della barra, perché si veda che è l'azione.
enum IconaScrivi {
    static let immagine: UIImage = {
        let ocra = UIColor { t in UIColor(esadecimale: t.userInterfaceStyle == .dark ? 0xF0B84A : 0xEDB03A) }
        let sopra = UIColor { t in UIColor(esadecimale: t.userInterfaceStyle == .dark ? 0x1F1603 : 0x221803) }
        let configurazione = UIImage.SymbolConfiguration(pointSize: 26, weight: .semibold)
            .applying(UIImage.SymbolConfiguration(paletteColors: [sopra, ocra]))
        let simbolo = UIImage(systemName: "plus.circle.fill", withConfiguration: configurazione) ?? UIImage()
        return simbolo.withRenderingMode(.alwaysOriginal)
    }()
}

private struct BarraCheSiRiduce: ViewModifier {
    func body(content: Content) -> some View {
        if #available(iOS 26, *) {
            content.tabBarMinimizeBehavior(.onScrollDown)
        } else {
            content
        }
    }
}
