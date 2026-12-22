// «Ho già un account» (ADR 0054), dalle due parti.
//
// Sul dispositivo vecchio: la richiesta «Nuovo accesso al tuo account» con tre
// numeri, uno dei quali è quello che mostra il nuovo. Scegliere il numero, non
// premere «sì»: così chi ha rubato la password non strappa una conferma a
// forza di richieste.
//
// Sul dispositivo nuovo senza nessun altro: il codice di recupero. E in
// Impostazioni → Dispositivi il codice si crea, si rifà, e si ricorda finché
// non c'è.

import CoreImage.CIFilterBuiltins
import SwiftUI

/// La richiesta sul dispositivo già dentro.
struct FoglioNuovoAccesso: View {
    @EnvironmentObject private var casa: Casa
    @Environment(\.dismiss) private var chiudi
    let accesso: AccessoInAttesa
    @State private var inCorso = false
    @State private var errore: String?

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            Text(Frasi.t("accesso_nuovo.titolo"))
                .font(Tema.titolo(24, relativo: .title2))
                .foregroundStyle(Tema.testo)
            VStack(spacing: 8) {
                riga(Frasi.t("accesso_nuovo.dispositivo"), accesso.etichetta)
                riga(Frasi.t("accesso_nuovo.quando"), quandoMedio(accesso.creatoIl))
            }
            Text(Frasi.t("accesso_nuovo.scegli"))
                .font(Tema.corpo(.callout))
                .foregroundStyle(Tema.testoTenue)
                .fixedSize(horizontal: false, vertical: true)
            HStack(spacing: 12) {
                ForEach(accesso.scelte, id: \.self) { numero in
                    Button { Task { await scegli(numero) } } label: {
                        Text("\(numero)")
                            .font(Tema.titolo(28, relativo: .title))
                            .monospacedDigit()
                            .frame(maxWidth: .infinity, minHeight: 64)
                    }
                    .buttonStyle(.bordered)
                    .tint(Tema.accento)
                    .disabled(inCorso)
                }
            }
            if let errore {
                Text(errore)
                    .font(Tema.corpo(.callout))
                    .foregroundStyle(Tema.pericolo)
                    .fixedSize(horizontal: false, vertical: true)
            }
            Button(role: .destructive) {
                Task {
                    await casa.rifiutaAccesso(accesso)
                    chiudi()
                }
            } label: {
                Text(Frasi.t("accesso_nuovo.non_sono_io"))
                    .font(Tema.corpo(.callout, peso: .semibold))
                    .frame(maxWidth: .infinity)
            }
            .disabled(inCorso)
            Text(Frasi.t("accesso_nuovo.non_sono_io.nota"))
                .font(Tema.corpo(.footnote))
                .foregroundStyle(Tema.testoTenue)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(24)
        .presentationDetents([.medium, .large])
    }

    private func riga(_ chi: String, _ cosa: String) -> some View {
        HStack {
            Text(chi).foregroundStyle(Tema.testoTenue)
            Spacer()
            Text(cosa).foregroundStyle(Tema.testo)
        }
        .font(Tema.corpo(.callout))
    }

    private func scegli(_ numero: Int) async {
        inCorso = true
        errore = nil
        defer { inCorso = false }
        do {
            try await casa.confermaAccesso(accesso, numero: numero)
            chiudi()
        } catch let ErroreCasa.risposta(_, codice) where codice == "numero_sbagliato" {
            errore = Frasi.t("errori.numero_sbagliato")
        } catch {
            errore = Frasi.t("errori.accesso_non_trovato")
        }
    }
}

/// Sul dispositivo nuovo: il codice di recupero, e nome e password se
/// l'app è stata riaperta e non li ricorda più.
struct FoglioUsaCodice: View {
    @EnvironmentObject private var casa: Casa
    @Environment(\.dismiss) private var chiudi
    @State private var codice = ""
    @State private var username = ""
    @State private var password = ""
    @State private var collegamento = ""
    @State private var inCorso = false
    @State private var errore: String?

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("K7QM · 3XRT · W9PA · HC2N · 5LDV · 8YEB", text: $codice, axis: .vertical)
                        .font(.system(.body, design: .monospaced))
                        .textInputAutocapitalization(.characters)
                        .autocorrectionDisabled()
                } footer: {
                    Text(Frasi.t("recupero_chat.usa.spiegazione"))
                }
                if !casa.haCredenziali {
                    Section {
                        TextField("estia://casa?…", text: $collegamento)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                        TextField(Frasi.t("ingresso_app.invito.username"), text: $username)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                        SecureField(Frasi.t("ingresso_app.account.password"), text: $password)
                            .textContentType(.password)
                    }
                }
                if let errore {
                    Section {
                        Text(errore).foregroundStyle(Tema.pericolo)
                    }
                }
                Section {
                    Button {
                        Task { await recupera() }
                    } label: {
                        HStack {
                            if inCorso { ProgressView() }
                            Text(Frasi.t("recupero_chat.usa.recupera"))
                        }
                        .frame(maxWidth: .infinity)
                    }
                    .disabled(inCorso || codice.isEmpty)
                }
            }
            .task {
                // Da dentro la Casa e il nome si sanno già: resta la password.
                guard !casa.haCredenziali, casa.fase == .dentro else { return }
                username = casa.utente?.username ?? ""
                collegamento = (try? await casa.chiedi(QRDellaCasa.self, "GET", "/api/v1/dispositivi/casa"))?.qr ?? ""
            }
            .navigationTitle(Frasi.t("recupero_chat.titolo"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(Frasi.t("comune.annulla")) { chiudi() }
                }
            }
        }
    }

    private func recupera() async {
        inCorso = true
        errore = nil
        defer { inCorso = false }
        do {
            if casa.haCredenziali {
                try await casa.recupera(codice: codice)
            } else {
                try await casa.recupera(
                    codice: codice, username: username, password: password, collegamento: collegamento
                )
            }
            chiudi()
        } catch ErroreNucleo.Formato {
            errore = Frasi.t("recupero_chat.usa.scritto_male")
        } catch let ErroreNucleo.Casa(message) {
            switch message.components(separatedBy: ": ").last {
            case "invalid_credentials": errore = Frasi.t("errori.invalid_credentials")
            default: errore = Frasi.t("recupero_chat.usa.non_accettato")
            }
        } catch {
            errore = Frasi.t("ingresso_app.non_raggiungibile")
        }
    }
}

/// Il codice appena creato: si mostra una volta sola.
struct FoglioCodiceNuovo: View {
    @Environment(\.dismiss) private var chiudi
    let codice: String
    @State private var copiato = false

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            Text(Frasi.t("recupero_chat.nuovo.titolo"))
                .font(Tema.titolo(24, relativo: .title2))
                .foregroundStyle(Tema.testo)
            Text(Frasi.t("recupero_chat.nuovo.testo"))
                .font(Tema.corpo(.callout))
                .foregroundStyle(Tema.testoTenue)
                .fixedSize(horizontal: false, vertical: true)
            Text(codice.replacingOccurrences(of: " · ", with: "  "))
                .font(.system(.title3, design: .monospaced).weight(.semibold))
                .multilineTextAlignment(.center)
                .textSelection(.enabled)
                .frame(maxWidth: .infinity)
                .padding(16)
                .background(Tema.superficie2, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            HStack(spacing: 10) {
                Button {
                    UIPasteboard.general.string = codice
                    copiato = true
                } label: {
                    Label(Frasi.t(copiato ? "recupero_chat.nuovo.copiato" : "recupero_chat.nuovo.copia"), systemImage: "doc.on.doc")
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.bordered)
                ShareLink(item: codice) {
                    Label(Frasi.t("recupero_chat.nuovo.condividi"), systemImage: "square.and.arrow.up")
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.bordered)
            }
            .controlSize(.large)
            Button { chiudi() } label: {
                Text(Frasi.t("recupero_chat.nuovo.salvato"))
                    .font(Tema.corpo(.headline, peso: .semibold))
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 6)
            }
            .buttonStyle(.borderedProminent)
            .tint(Tema.accento)
            .foregroundStyle(Tema.sopraAccento)
        }
        .padding(24)
        .presentationDetents([.large])
        .interactiveDismissDisabled()
    }
}

/// La riga del codice di recupero in Impostazioni → Dispositivi.
struct SezioneRecupero: View {
    @EnvironmentObject private var casa: Casa
    @State private var stato: StatoRecupero?
    @State private var nuovo: String?
    @State private var errore = false

    var body: some View {
        Section {
            if let stato, stato.impostata {
                Label(Frasi.t("recupero_chat.impostato"), systemImage: "checkmark.shield")
                    .foregroundStyle(Tema.testo)
            } else if stato != nil {
                Label(Frasi.t("recupero_chat.mancante"), systemImage: "exclamationmark.shield")
                    .foregroundStyle(Tema.pericolo)
            }
            Button(Frasi.t(stato?.impostata == true ? "recupero_chat.rifai" : "recupero_chat.crea")) {
                Task { await crea() }
            }
            if errore {
                Text(Frasi.t("recupero_chat.errore"))
                    .font(Tema.corpo(.footnote))
                    .foregroundStyle(Tema.pericolo)
            }
        } header: {
            Text(Frasi.t("recupero_chat.titolo"))
        } footer: {
            Text(Frasi.t("recupero_chat.spiegazione"))
        }
        .task { stato = await casa.statoRecupero() }
        .sheet(item: Binding(get: { nuovo.map(CodiceMostrato.init) }, set: { nuovo = $0?.codice })) {
            FoglioCodiceNuovo(codice: $0.codice)
        }
    }

    private func crea() async {
        errore = false
        do {
            nuovo = try await casa.creaCodiceDiRecupero()
            stato = await casa.statoRecupero()
        } catch {
            errore = true
        }
    }
}

/// Un codice da mostrare in un foglio.
struct CodiceMostrato: Identifiable {
    let codice: String
    var id: String { codice }
}

/// Dopo il primo ingresso, una volta: «salva il codice di recupero». Si può
/// rimandare; il promemoria resta in Impostazioni → Dispositivi.
struct InvitoAlCodice: ViewModifier {
    @EnvironmentObject private var casa: Casa
    @AppStorage("recupero.rimandato") private var rimandato = false
    @State private var mostra = false
    @State private var nuovo: String?

    func body(content: Content) -> some View {
        content
            .task {
                guard !rimandato, let stato = await casa.statoRecupero(), !stato.impostata else { return }
                mostra = true
            }
            .alert(Frasi.t("recupero_chat.invito.titolo"), isPresented: $mostra) {
                Button(Frasi.t("recupero_chat.crea")) {
                    Task { nuovo = try? await casa.creaCodiceDiRecupero() }
                }
                Button(Frasi.t("recupero_chat.invito.dopo"), role: .cancel) { rimandato = true }
            } message: {
                Text(Frasi.t("recupero_chat.invito.testo"))
            }
            .sheet(item: Binding(get: { nuovo.map(CodiceMostrato.init) }, set: { nuovo = $0?.codice })) {
                FoglioCodiceNuovo(codice: $0.codice)
            }
    }
}

/// La richiesta «Nuovo accesso» sopra qualunque scheda.
struct RichiesteDiAccesso: ViewModifier {
    @EnvironmentObject private var casa: Casa
    /// Chiusa senza rispondere: non torna fino alla prossima apertura, e
    /// scade da sola dopo dieci minuti.
    @State private var chiuse: Set<String> = []

    func body(content: Content) -> some View {
        content
            .task { await casa.tieniDOcchioGliAccessi() }
            .sheet(item: Binding(
                get: { casa.accessiInAttesa.first { !chiuse.contains($0.id) } },
                set: { nuova in
                    if nuova == nil, let aperta = casa.accessiInAttesa.first(where: { !chiuse.contains($0.id) }) {
                        chiuse.insert(aperta.id)
                    }
                }
            )) { accesso in
                FoglioNuovoAccesso(accesso: accesso)
                    .environmentObject(casa)
            }
    }
}

/// Il QR della Casa, senza codice: lo inquadra chi ha già un account da un
/// telefono nuovo, poi scrive nome e password (ADR 0054).
struct SezioneQRDellaCasa: View {
    @EnvironmentObject private var casa: Casa
    @State private var qr: String?

    var body: some View {
        Section {
            Button(Frasi.t("dispositivi_app.qr_casa")) {
                Task {
                    qr = (try? await casa.chiedi(QRDellaCasa.self, "GET", "/api/v1/dispositivi/casa"))?.qr
                }
            }
        } footer: {
            Text(Frasi.t("dispositivi_app.qr_casa.testo"))
        }
        .sheet(item: Binding(get: { qr.map(CodiceMostrato.init) }, set: { qr = $0?.codice })) { mostrato in
            VStack(spacing: 18) {
                Text(Frasi.t("dispositivi_app.qr_casa"))
                    .font(Tema.titolo(22, relativo: .title2))
                    .foregroundStyle(Tema.testo)
                ImmagineQR(testo: mostrato.codice)
                    .frame(width: 240, height: 240)
                    .padding(16)
                    .background(.white, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
                Text(Frasi.t("dispositivi_app.qr_casa.testo"))
                    .font(Tema.corpo(.callout))
                    .foregroundStyle(Tema.testoTenue)
                    .multilineTextAlignment(.center)
                ShareLink(item: mostrato.codice)
            }
            .padding(24)
            .presentationDetents([.large])
        }
    }
}

struct QRDellaCasa: Decodable {
    let casa: String
    let ticket: String?
    let qr: String
}

/// Un QR disegnato da CoreImage, nitido a qualunque misura.
struct ImmagineQR: View {
    let testo: String

    var body: some View {
        if let immagine = Self.disegna(testo) {
            Image(uiImage: immagine)
                .interpolation(.none)
                .resizable()
                .scaledToFit()
                .accessibilityLabel(Frasi.t("dispositivi_app.qr_casa"))
        }
    }

    private static func disegna(_ testo: String) -> UIImage? {
        let filtro = CIFilter.qrCodeGenerator()
        filtro.message = Data(testo.utf8)
        filtro.correctionLevel = "M"
        guard let uscita = filtro.outputImage,
              let cg = CIContext().createCGImage(uscita, from: uscita.extent)
        else { return nil }
        return UIImage(cgImage: cg)
    }
}
