// «Sblocca le chat» (ADR 0054): per chi è già dentro la Casa ma non legge
// ancora i messaggi. Un pulsante solo, e poi il numero da toccare su un
// dispositivo che li legge già; sotto, le strade di chi non ne ha più.

import SwiftUI

struct SbloccaLeChat: View {
    @EnvironmentObject private var casa: Casa
    /// Chiamata finché il numero è in vista: al sì, chi ospita la vista la toglie.
    var ricontrolla: (() async -> Void)?

    @State private var attesa: AttesaDelNumero?
    @State private var inCorso = false
    @State private var errore: String?
    @State private var codice = false

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text(Frasi.t("sblocca_chat.testo"))
                .font(Tema.corpo(.callout))
                .foregroundStyle(Tema.testoTenue)
                .fixedSize(horizontal: false, vertical: true)
            if let attesa {
                numero(attesa)
            } else {
                Button { Task { await chiedi() } } label: {
                    HStack(spacing: 8) {
                        if inCorso { ProgressView() }
                        Text(Frasi.t("sblocca_chat.pulsante"))
                            .font(Tema.corpo(.headline, peso: .semibold))
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 4)
                }
                .buttonStyle(.borderedProminent)
                .tint(Tema.accento)
                .foregroundStyle(Tema.sopraAccento)
                .disabled(inCorso)
            }
            if let errore {
                Text(errore)
                    .font(Tema.corpo(.callout))
                    .foregroundStyle(Tema.pericolo)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .task(id: attesa?.scadeIl) { await aspetta() }
        .sheet(isPresented: $codice) {
            FoglioUsaCodice()
                .environmentObject(casa)
        }
    }

    @ViewBuilder
    private func numero(_ attesa: AttesaDelNumero) -> some View {
        if attesa.dispositivi.isEmpty {
            Text(Frasi.t("ingresso_app.conferma.nessun_dispositivo"))
                .font(Tema.corpo(.callout))
                .foregroundStyle(Tema.testo)
                .fixedSize(horizontal: false, vertical: true)
        } else {
            Text(Frasi.t("ingresso_app.conferma.testo", ["dispositivi": attesa.dispositivi.joined(separator: ", ")]))
                .font(Tema.corpo(.callout))
                .foregroundStyle(Tema.testo)
                .fixedSize(horizontal: false, vertical: true)
            Text("\(attesa.numero)")
                .font(Tema.titolo(56, relativo: .largeTitle))
                .monospacedDigit()
                .foregroundStyle(Tema.testoAccento)
                .frame(maxWidth: .infinity)
                .accessibilityLabel(Frasi.t("ingresso_app.conferma.numero", ["numero": "\(attesa.numero)"]))
        }
        if attesa.recupero {
            Button { codice = true } label: {
                Text(Frasi.t("ingresso_app.conferma.usa_codice"))
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(.bordered)
            .controlSize(.large)
        }
        Text(Frasi.t("ingresso_app.conferma.amministratore"))
            .font(Tema.corpo(.footnote))
            .foregroundStyle(Tema.testoTenue)
            .fixedSize(horizontal: false, vertical: true)
    }

    private func chiedi() async {
        inCorso = true
        errore = nil
        defer { inCorso = false }
        do {
            attesa = try await casa.chiediIlSi()
        } catch {
            errore = Frasi.t("sblocca_chat.errore")
            // Forse il sì è già arrivato da un'altra parte.
            await ricontrolla?()
        }
    }

    /// Ricontrolla finché il numero vale: la Casa lo tiene dieci minuti.
    private func aspetta() async {
        guard attesa != nil else { return }
        for _ in 0..<150 {
            try? await Task.sleep(for: .seconds(4))
            if Task.isCancelled { return }
            await ricontrolla?()
        }
        attesa = nil
        errore = Frasi.t("sblocca_chat.scaduto")
    }
}
