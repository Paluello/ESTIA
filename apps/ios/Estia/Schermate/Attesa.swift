// Dopo la domanda: chi ha chiesto di entrare aspetta la Casa, chi rientra
// aspetta di toccare il numero su un altro suo dispositivo (ADR 0054). L'app
// ricontrolla da sola (`Casa.aspetta`); da qui si può solo ricontrollare
// subito o smettere.

import SwiftUI

struct SchermataInAttesa: View {
    @EnvironmentObject private var casa: Casa
    /// Aperta subito, per le foto di prova.
    var senzaDispositivo = false

    var body: some View {
        if let accesso = casa.accesso {
            ConfermaColNumero(accesso: accesso, senzaDispositivo: senzaDispositivo)
        } else {
            RichiestaInviata()
        }
    }
}

/// «Ho un invito»: la Casa deve ancora decidere.
private struct RichiestaInviata: View {
    @EnvironmentObject private var casa: Casa
    @State private var annulla = false
    @State private var controllo = false

    var body: some View {
        NavigationStack {
            PaginaDiPasso(titolo: "ingresso_app.attesa.titolo", testo: "ingresso_passi.attesa.testo") {
                VStack(alignment: .leading, spacing: 20) {
                    tappa(.fatta, "ingresso_passi.attesa.chiesto", nil)
                    tappa(.adesso, "ingresso_passi.attesa.decide", "ingresso_passi.attesa.decide.nota")
                    tappa(.dopo, "ingresso_passi.attesa.entri", nil)
                }
                .padding(.top, 6)
                // La Casa non dice mai di no (docs/ACCESSO_DEL_DISPOSITIVO.md):
                // l'unica cosa vera da dire è a chi chiedere.
                Text(Frasi.t("ingresso_passi.attesa.silenzio"))
                    .font(Tema.corpo(.subheadline))
                    .foregroundStyle(Tema.testoTenue)
            } piede: {
                Button(Frasi.t("ingresso_app.attesa.controlla")) {
                    Task {
                        controllo = true
                        await casa.controllaRichiesta()
                        controllo = false
                    }
                }
                .buttonStyle(PulsanteLargoTenue())
                .disabled(controllo)
            }
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button(Frasi.t("ingresso_passi.attesa.annulla")) { annulla = true }
                }
            }
            .alert(Frasi.t("ingresso_passi.attesa.annulla.titolo"), isPresented: $annulla) {
                Button(Frasi.t("ingresso_passi.attesa.annulla.no"), role: .cancel) {}
                Button(Frasi.t("ingresso_passi.attesa.annulla.si"), role: .destructive) { casa.smettiDiAspettare() }
            } message: {
                Text(Frasi.t("ingresso_passi.attesa.annulla.testo"))
            }
        }
    }

    private enum Stato { case fatta, adesso, dopo }

    private func tappa(_ stato: Stato, _ titolo: String, _ nota: String?) -> some View {
        HStack(alignment: .top, spacing: 14) {
            Group {
                switch stato {
                case .fatta: Image(systemName: "checkmark.circle.fill").foregroundStyle(Tema.bene)
                case .adesso: Image(systemName: "circle.dotted.circle").foregroundStyle(Tema.testoAccento)
                case .dopo: Image(systemName: "circle").foregroundStyle(Tema.testoTenue)
                }
            }
            .font(.title2)
            .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                Text(Frasi.t(titolo))
                    .font(Tema.corpo(.body, peso: .bold))
                    .foregroundStyle(stato == .dopo ? Tema.testoTenue : Tema.testo)
                if let nota {
                    Text(Frasi.t(nota))
                        .font(Tema.corpo(.subheadline))
                        .foregroundStyle(Tema.testoTenue)
                }
            }
        }
        .accessibilityElement(children: .combine)
    }
}

/// «Ho già un account»: il numero da toccare sul dispositivo vecchio, e una
/// pagina a parte per chi un altro dispositivo non ce l'ha.
private struct ConfermaColNumero: View {
    @EnvironmentObject private var casa: Casa
    let accesso: EsitoAccesso
    @State private var percorso: [Pagina]
    @State private var codice = false
    /// La Casa tiene l'accesso dieci minuti (ADR 0054): dopo, il numero non
    /// vale più e aspettare è inutile.
    @State private var scaduto = false

    private enum Pagina: Hashable { case senza }

    init(accesso: EsitoAccesso, senzaDispositivo: Bool) {
        self.accesso = accesso
        _percorso = State(initialValue: senzaDispositivo ? [.senza] : [])
    }

    var body: some View {
        NavigationStack(path: $percorso) {
            Group {
                if scaduto {
                    numeroScaduto
                } else if let numero = accesso.numero, !accesso.dispositivi.isEmpty {
                    tocca(numero)
                } else {
                    // Nessuno può confermare: si va dritti alle altre strade.
                    senza
                }
            }
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button(Frasi.t("comune.annulla")) { casa.smettiDiAspettare() }
                }
            }
            .navigationDestination(for: Pagina.self) { _ in senza }
        }
        .task {
            try? await Task.sleep(for: .seconds(600))
            if !Task.isCancelled { scaduto = true }
        }
        .sheet(isPresented: $codice) {
            FoglioUsaCodice()
                .environmentObject(casa)
        }
    }

    private func tocca(_ numero: UInt8) -> some View {
        PaginaDiPasso(titolo: "ingresso_passi.numero.titolo", testo: "ingresso_passi.numero.testo") {
            Text("\(numero)")
                .font(Tema.titolo(96))
                .monospacedDigit()
                .foregroundStyle(Tema.testo)
                .frame(maxWidth: .infinity, minHeight: 190)
                .accessibilityLabel(Frasi.t("ingresso_app.conferma.numero", ["numero": "\(numero)"]))
            Text(Frasi.t("ingresso_passi.numero.dove", ["dispositivi": accesso.dispositivi.joined(separator: ", ")]))
                .font(Tema.corpo(.subheadline))
                .foregroundStyle(Tema.testoTenue)
                .multilineTextAlignment(.center)
                .frame(maxWidth: .infinity)
        } piede: {
            Button(Frasi.t("ingresso_passi.numero.senza")) { percorso = [.senza] }
                .buttonStyle(PulsanteLargoTenue())
        }
    }

    private var numeroScaduto: some View {
        PaginaDiPasso(titolo: "ingresso_passi.scaduto.titolo", testo: "ingresso_passi.scaduto.testo") {
            EmptyView()
        } piede: {
            Button(Frasi.t("ingresso_passi.scaduto.ricomincia")) { casa.smettiDiAspettare() }
                .buttonStyle(PulsanteLargoScuro())
        }
    }

    private var senza: some View {
        PaginaDiPasso(titolo: "ingresso_passi.senza.titolo", testo: "ingresso_passi.senza.testo") {
            strada(
                "key.fill", "ingresso_passi.senza.codice",
                accesso.recupero ? "ingresso_passi.senza.codice.nota" : "ingresso_passi.senza.codice.manca"
            )
            strada("person.2.fill", "ingresso_passi.senza.casa", "ingresso_passi.senza.casa.nota")
        } piede: {
            if accesso.recupero {
                Button(Frasi.t("ingresso_app.conferma.usa_codice")) { codice = true }
                    .buttonStyle(PulsanteLargoScuro())
            }
        }
    }

    private func strada(_ simbolo: String, _ titolo: String, _ nota: String) -> some View {
        HStack(alignment: .top, spacing: 14) {
            Image(systemName: simbolo)
                .font(.title3)
                .foregroundStyle(Tema.testoTenue)
                .frame(width: 30)
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 4) {
                Text(Frasi.t(titolo))
                    .font(Tema.corpo(.body, peso: .bold))
                    .foregroundStyle(Tema.testo)
                Text(Frasi.t(nota))
                    .font(Tema.corpo())
                    .foregroundStyle(Tema.testoTenue)
            }
        }
        .accessibilityElement(children: .combine)
    }
}
