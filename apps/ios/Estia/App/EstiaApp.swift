import SwiftUI

@main
struct EstiaApp: App {
    @StateObject private var casa = Casa()
    @AppStorage(Aspetto.chiave) private var aspetto: Aspetto = .automatico

    init() { Tema.vestiLeBarre() }

    var body: some Scene {
        WindowGroup {
            Radice()
                .environmentObject(casa)
                .tint(Tema.testo)
                .preferredColorScheme(aspetto.schema)
                .task { await casa.avvia() }
                // Il QR inquadrato con la fotocamera apre `estia://ingresso?...`.
                .onOpenURL { url in
                    if url.scheme == "estia", url.host == "ingresso" || url.host == "invito" || url.host == "casa" {
                        casa.collegamentoArrivato = url.absoluteString
                    }
                }
        }
    }
}

struct Radice: View {
    @EnvironmentObject private var casa: Casa

    var body: some View {
        switch casa.fase {
        case .avvio:
            ProgressView()
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(Tema.sfondo)
        case .ingresso:
            #if DEBUG
            SchermataIngresso(percorso: Demo.passi)
            #else
            SchermataIngresso()
            #endif
        case .inAttesa:
            #if DEBUG
            SchermataInAttesa(senzaDispositivo: Demo.schermata == "ingresso-senza")
            #else
            SchermataInAttesa()
            #endif
        case .dentro:
            #if DEBUG
            Group {
                if Demo.ePagina {
                    DemoPagina()
                } else {
                    Dentro()
                }
            }
            .modifier(DemoOrizzontale())
            #else
            Dentro()
            #endif
        case let .guasto(motivo):
            Guasto(motivo: motivo)
        }
    }
}

struct Guasto: View {
    let motivo: String

    var body: some View {
        Text(Frasi.t("ingresso_app.cassaforte", ["motivo": motivo]))
            .font(Tema.corpo())
            .foregroundStyle(Tema.pericolo)
            .padding(24)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(Tema.sfondo)
    }
}
