// Dentro la Casa. Le schede sono quelle di sistema: su iOS 26 la barra è
// Liquid Glass da sé, e si riduce scorrendo (ADR 0051 §1).
//
// Qui vivono anche l'ascolto delle novità e l'elenco delle conversazioni:
// stanno sopra le schede perché i messaggi arrivano anche mentre si guarda
// la bacheca, e il numero dei non letti sta sulla scheda.

import SwiftUI

struct Dentro: View {
    @EnvironmentObject private var casa: Casa
    @Environment(\.scenePhase) private var faseDellaScena
    @StateObject private var ascolto = Ascolto()
    @StateObject private var elenco = ElencoChat()

    var body: some View {
        TabView {
            Tab(Frasi.t("nav.home"), systemImage: "house") {
                Bacheca()
            }
            Tab(Frasi.t("nav.messaggi"), systemImage: "bubble.left.and.bubble.right") {
                Messaggi()
            }
            .badge(elenco.nonLettiTotali)
            Tab(Frasi.t("nav.profilo"), systemImage: "person.crop.circle") {
                Profilo()
            }
        }
        .modifier(BarraCheSiRiduce())
        .environmentObject(ascolto)
        .environmentObject(elenco)
        .task { elenco.collega(casa: casa, ascolto: ascolto) }
        // L'attesa lunga gira solo in primo piano: quando la scena cambia
        // fase il `.task` si cancella, e riparte al ritorno.
        .task(id: faseDellaScena == .active) {
            guard faseDellaScena == .active else { return }
            await ascolto.ascolta(casa)
        }
    }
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
