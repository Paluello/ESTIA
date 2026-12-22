// Diagnostica: com'è il collegamento fra questo telefono e la sua Casa. Si
// copia e si manda a chi aiuta: da lontano è l'unico modo di sapere se la
// lentezza viene dalla strada (diretta o da un relay) o dalla Casa.

import SwiftUI
import UIKit

struct SchermataDiagnostica: View {
    @EnvironmentObject private var casa: Casa
    @State private var testo = ""
    @State private var copiato = false

    var body: some View {
        List {
            Section {
                Text(testo)
                    .font(.system(.footnote, design: .monospaced))
                    .foregroundStyle(Tema.testo)
                    .textSelection(.enabled)
            } footer: {
                Text(Frasi.t("app_ui.diagnostica.collegamento"))
                    .font(Tema.corpo(.footnote))
            }
            .listRowBackground(Tema.rigaGruppo)

            Section {
                Button(Frasi.t(copiato ? "comune.copiato_breve" : "comune.copia")) {
                    UIPasteboard.general.string = testo
                    copiato = true
                }
                .font(Tema.corpo())
            }
            .listRowBackground(Tema.rigaGruppo)
        }
        .listStyle(.insetGrouped)
        .colonnaDiElenco()
        .scrollContentBackground(.hidden)
        .background(Tema.fondoGruppi)
        .navigationTitle(Frasi.t("app_ui.diagnostica"))
        .navigationBarTitleDisplayMode(.inline)
        // Finché la si guarda si rilegge: si vede il passaggio dal relay alla
        // strada diretta, quando riesce.
        .task {
            while !Task.isCancelled {
                testo = descrivi()
                try? await Task.sleep(for: .seconds(2))
            }
        }
    }

    private func descrivi() -> String {
        let versione = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "-"
        let chiavi = casa.chiavi
        var righe = [
            "ESTIA iPhone \(versione)",
            "iOS \(UIDevice.current.systemVersion)",
            "Questo telefono: \(chiavi.telefono ?? "-")",
            "Casa: \(chiavi.casa ?? "-")",
        ]
        if let s = casa.statoCollegamento {
            righe += [
                "Collegamento: \(s.diretto ? "diretto" : "relay \(s.relay ?? "-")")",
                "Ritardo: \(s.ritardoMs) ms",
                "Ultima risposta: \(s.rispostaMs) ms",
                "Apertura del collegamento: \(s.collegamentoMs) ms",
            ]
        } else {
            righe.append("Collegamento: nessuno aperto")
        }
        return righe.joined(separator: "\n")
    }
}
