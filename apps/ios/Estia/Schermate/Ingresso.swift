// La prima schermata: collegare il telefono alla propria Casa con il codice
// monouso del QR (ADR 0044, docs/ACCESSO_DEL_DISPOSITIVO.md). Il QR si
// inquadra dall'app (`FoglioScanner`) o con la fotocamera di sistema, che apre
// `estia://ingresso`; in alternativa il collegamento si incolla qui.
//
// Prima di tutto, due porte (ADR 0054): «Ho già un account», con la Casa, nome
// e password, e «Entro per la prima volta», con un invito o un QR d'ingresso.

import SwiftUI

struct SchermataIngresso: View {
    @EnvironmentObject private var casa: Casa
    @State private var collegamento = ""
    @State private var inCorso = false
    @State private var errore: String?
    @State private var username = ""
    @State private var password = ""
    @State private var nome = ""
    @State private var messaggio = ""
    @State private var scanner = false
    @State private var modo: Modo = .scelta

    /// Da quale porta si sta entrando.
    enum Modo { case scelta, account, primaVolta }

    /// Un QR d'invito: chi non è ancora membro chiede di entrare.
    private var conInvito: Bool {
        collegamento.trimmingCharacters(in: .whitespacesAndNewlines).hasPrefix("estia://invito?")
    }

    var body: some View {
        Group {
            switch modo {
            case .scelta: scelta
            case .account: account
            case .primaVolta: primaVolta
            }
        }
        .background(Tema.sfondo)
        .onChange(of: casa.collegamentoArrivato, initial: true) { _, arrivato in
            guard let arrivato else { return }
            casa.collegamentoArrivato = nil
            arriva(arrivato)
        }
        .sheet(isPresented: $scanner) {
            FoglioScanner { arriva($0) }
        }
    }

    /// Le due porte.
    private var scelta: some View {
        VStack(spacing: 18) {
            Spacer()
            Image(systemName: "house.fill")
                .font(.system(size: 34))
                .foregroundStyle(Tema.sopraAccento)
                .frame(width: 64, height: 64)
                .background(Tema.accento, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                .accessibilityHidden(true)
            Text(Frasi.t("ingresso_app.benvenuto.titolo"))
                .font(Tema.titolo())
                .foregroundStyle(Tema.testo)
            Text(Frasi.t("ingresso_app.benvenuto.testo"))
                .font(Tema.corpo())
                .foregroundStyle(Tema.testoTenue)
                .multilineTextAlignment(.center)
            Spacer()
            Button { modo = .account } label: {
                Text(Frasi.t("ingresso_app.benvenuto.ho_un_account"))
                    .font(Tema.corpo(.headline, peso: .semibold))
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 6)
            }
            .buttonStyle(.borderedProminent)
            .tint(Tema.accento)
            .foregroundStyle(Tema.sopraAccento)
            Button { modo = .primaVolta } label: {
                Text(Frasi.t("ingresso_app.benvenuto.prima_volta"))
                    .font(Tema.corpo(.headline, peso: .semibold))
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 6)
            }
            .buttonStyle(.bordered)
            .tint(Tema.accento)
            Text(Frasi.t("ingresso_app.benvenuto.prima_volta_nota"))
                .font(Tema.corpo(.footnote))
                .foregroundStyle(Tema.testoTenue)
                .multilineTextAlignment(.center)
        }
        .padding(24)
        .frame(maxWidth: 560)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    /// «Ho già un account»: la Casa, poi nome e password.
    private var account: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                indietro
                Text(Frasi.t("ingresso_app.account.titolo"))
                    .font(Tema.titolo())
                    .foregroundStyle(Tema.testo)
                Text(Frasi.t("ingresso_app.account.spiegazione"))
                    .font(Tema.corpo())
                    .foregroundStyle(Tema.testoTenue)
                pulsanteScanner
                VStack(alignment: .leading, spacing: 8) {
                    Text(Frasi.t("ingresso_app.collegamento_incolla"))
                        .font(Tema.corpo(.subheadline, peso: .semibold))
                        .foregroundStyle(Tema.testo)
                    TextField("estia://casa?…", text: $collegamento, axis: .vertical)
                        .font(Tema.corpo(.callout))
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .lineLimit(1...4)
                        .padding(12)
                        .background(Tema.superficie, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).stroke(Tema.bordo))
                }
                campo("ingresso_app.invito.username", testo: $username)
                VStack(alignment: .leading, spacing: 8) {
                    Text(Frasi.t("ingresso_app.account.password"))
                        .font(Tema.corpo(.subheadline, peso: .semibold))
                        .foregroundStyle(Tema.testo)
                    SecureField("", text: $password)
                        .textContentType(.password)
                        .padding(12)
                        .background(Tema.superficie, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).stroke(Tema.bordo))
                }
                if let errore { riquadroErrore(errore) }
                Button { Task { await entraNellAccount() } } label: {
                    Text(Frasi.t(inCorso ? "ingresso_app.collego" : "ingresso_app.account.continua"))
                        .font(Tema.corpo(.headline, peso: .semibold))
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 6)
                }
                .buttonStyle(.borderedProminent)
                .tint(Tema.accento)
                .foregroundStyle(Tema.sopraAccento)
                .disabled(inCorso || vuoto || username.isEmpty || password.isEmpty)
            }
            .padding(24)
            .frame(maxWidth: 560)
            .frame(maxWidth: .infinity)
        }
    }

    private var indietro: some View {
        Button {
            modo = .scelta
            errore = nil
        } label: {
            Label(Frasi.t("comune.indietro"), systemImage: "chevron.left")
                .font(Tema.corpo(.callout))
        }
        .tint(Tema.testoTenue)
    }

    private func riquadroErrore(_ testo: String) -> some View {
        Text(testo)
            .font(Tema.corpo(.callout))
            .foregroundStyle(Tema.pericolo)
            .padding(12)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Tema.sfondoPericolo, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }

    private func entraNellAccount() async {
        guard !inCorso else { return }
        inCorso = true
        errore = nil
        defer { inCorso = false }
        do {
            try await casa.accedi(collegamento, username: username, password: password)
        } catch ErroreNucleo.Formato {
            errore = Frasi.t("ingresso_app.account.casa_non_valida")
        } catch let ErroreNucleo.Casa(message) {
            switch message.components(separatedBy: ": ").last {
            case "invalid_credentials": errore = Frasi.t("errori.invalid_credentials")
            default: errore = Frasi.t("ingresso_app.non_raggiungibile")
            }
        } catch {
            errore = Frasi.t("ingresso_app.non_raggiungibile")
        }
    }

    /// «Entro per la prima volta»: un invito, o il QR di un dispositivo già dentro.
    private var primaVolta: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                indietro
                Image(systemName: "house.fill")
                    .font(.system(size: 34))
                    .foregroundStyle(Tema.sopraAccento)
                    .frame(width: 64, height: 64)
                    .background(Tema.accento, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                    .accessibilityHidden(true)

                Text(Frasi.t(conInvito ? "ingresso_app.invito.titolo" : "ingresso_app.titolo"))
                    .font(Tema.titolo())
                    .foregroundStyle(Tema.testo)

                Text(Frasi.t(conInvito ? "ingresso_app.invito.spiegazione" : "ingresso_app.spiegazione"))
                    .font(Tema.corpo())
                    .foregroundStyle(Tema.testoTenue)

                pulsanteScanner

                VStack(alignment: .leading, spacing: 8) {
                    Text(Frasi.t("ingresso_app.collegamento_incolla"))
                        .font(Tema.corpo(.subheadline, peso: .semibold))
                        .foregroundStyle(Tema.testo)
                    TextField("estia://ingresso?…", text: $collegamento, axis: .vertical)
                        .font(Tema.corpo(.callout))
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .lineLimit(1...4)
                        .padding(12)
                        .background(Tema.superficie, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).stroke(Tema.bordo))
                }

                if conInvito {
                    campo("ingresso_app.invito.username", testo: $username)
                    VStack(alignment: .leading, spacing: 8) {
                        Text(Frasi.t("ingresso_app.invito.password"))
                            .font(Tema.corpo(.subheadline, peso: .semibold))
                            .foregroundStyle(Tema.testo)
                        SecureField("", text: $password)
                            .textContentType(.newPassword)
                            .padding(12)
                            .background(Tema.superficie, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).stroke(Tema.bordo))
                    }
                    campo("ingresso_app.invito.nome", testo: $nome)
                    campo("ingresso_app.invito.messaggio", testo: $messaggio)
                }

                if let errore {
                    Text(errore)
                        .font(Tema.corpo(.callout))
                        .foregroundStyle(Tema.pericolo)
                        .padding(12)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(Tema.sfondoPericolo, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                }

                if !vuoto { pulsante }
            }
            .padding(24)
            .frame(maxWidth: 560)
            .frame(maxWidth: .infinity)
        }
    }

    private var vuoto: Bool { collegamento.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }

    /// Un collegamento letto dal QR, dall'app o dalla Fotocamera di sistema.
    private func arriva(_ testo: String) {
        collegamento = testo
        errore = nil
        let pulito = testo.trimmingCharacters(in: .whitespacesAndNewlines)
        // Il QR della Casa è per chi ha già un account: aspetta nome e password.
        if pulito.hasPrefix("estia://casa?") {
            modo = .account
            return
        }
        // Con un account, anche un invito dice soltanto dov'è la Casa.
        if modo == .account && conInvito { return }
        modo = .primaVolta
        // Un QR d'invito aspetta il modulo; quello d'ingresso entra subito.
        if !conInvito { Task { await collega() } }
    }

    /// Il gesto che chi arriva si aspetta: inquadrare. Pieno finché non c'è un
    /// collegamento, poi diventa secondario, per inquadrarne un altro.
    @ViewBuilder private var pulsanteScanner: some View {
        let etichetta = Label(
            Frasi.t(vuoto ? "ingresso_app.scanner.apri" : "ingresso_app.scanner.ancora"),
            systemImage: "qrcode.viewfinder"
        )
            .font(Tema.corpo(.headline, peso: .semibold))
            .frame(maxWidth: .infinity)
            .padding(.vertical, 6)
        if vuoto {
            Button { scanner = true } label: { etichetta }
                .buttonStyle(.borderedProminent)
                .tint(Tema.accento)
                .foregroundStyle(Tema.sopraAccento)
                .disabled(inCorso)
        } else {
            Button { scanner = true } label: { etichetta }
                .buttonStyle(.bordered)
                .tint(Tema.accento)
                .disabled(inCorso)
        }
    }

    private func campo(_ chiave: String, testo: Binding<String>) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(Frasi.t(chiave))
                .font(Tema.corpo(.subheadline, peso: .semibold))
                .foregroundStyle(Tema.testo)
            TextField("", text: testo)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .padding(12)
                .background(Tema.superficie, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).stroke(Tema.bordo))
        }
    }

    @ViewBuilder private var pulsante: some View {
        let etichetta = Text(
            conInvito
                ? Frasi.t(inCorso ? "ingresso_app.invito.invio" : "ingresso_app.invito.chiedi")
                : Frasi.t(inCorso ? "ingresso_app.collego" : "ingresso_app.collega")
        )
            .font(Tema.corpo(.headline, peso: .semibold))
            .frame(maxWidth: .infinity)
            .padding(.vertical, 6)
        let azione = { Task { await collega() } }
        let spento = inCorso || collegamento.trimmingCharacters(in: .whitespaces).isEmpty
            || (conInvito && (username.isEmpty || password.count < 12))
        if #available(iOS 26, *) {
            Button(action: { _ = azione() }) { etichetta }
                .buttonStyle(.glassProminent)
                .tint(Tema.accento)
                .foregroundStyle(Tema.sopraAccento)
                .disabled(spento)
        } else {
            Button(action: { _ = azione() }) { etichetta }
                .buttonStyle(.borderedProminent)
                .tint(Tema.accento)
                .foregroundStyle(Tema.sopraAccento)
                .disabled(spento)
        }
    }

    private func collega() async {
        guard !inCorso else { return }
        inCorso = true
        errore = nil
        defer { inCorso = false }
        if conInvito {
            do {
                try await casa.chiediDiEntrare(
                    collegamento, username: username, password: password, nome: nome, messaggio: messaggio
                )
            } catch ErroreNucleo.InvitoNonAccettato, ErroreNucleo.Formato {
                errore = Frasi.t("ingresso_app.invito.non_accettato")
            } catch let ErroreNucleo.Casa(message) {
                // Il nucleo passa `casa <stato>: <codice>`, e il codice ha la sua frase.
                switch message.components(separatedBy: ": ").last {
                case "username_taken": errore = Frasi.t("errori.username_taken")
                case "invite_requests_full": errore = Frasi.t("errori.invite_requests_full")
                default: errore = Frasi.t("ingresso_app.invito.non_accettato")
                }
            } catch {
                errore = Frasi.t("ingresso_app.non_raggiungibile")
            }
            return
        }
        do {
            try await casa.entra(collegamento)
        } catch ErroreNucleo.CodiceNonAccettato, ErroreNucleo.Formato {
            // La Casa non dice perché ha rifiutato, e nemmeno l'app lo inventa.
            errore = Frasi.t("ingresso_app.non_accettato")
        } catch {
            errore = Frasi.t("ingresso_app.non_raggiungibile")
        }
    }
}

/// Dopo la domanda con invito: l'amministratore deve ancora decidere. L'app
/// riprova da sola; da qui si può controllare subito o smettere di aspettare.
struct SchermataInAttesa: View {
    @EnvironmentObject private var casa: Casa
    @State private var controllo = false
    @State private var codice = false

    var body: some View {
        if let accesso = casa.accesso {
            conferma(accesso)
        } else {
            invito
        }
    }

    /// «Ho già un account»: il numero da toccare sul dispositivo vecchio
    /// (ADR 0054), o le altre due strade quando non ce n'è nessuno.
    private func conferma(_ accesso: EsitoAccesso) -> some View {
        ScrollView {
            VStack(spacing: 18) {
                Text(Frasi.t("ingresso_app.conferma.titolo"))
                    .font(Tema.titolo())
                    .foregroundStyle(Tema.testo)
                    .multilineTextAlignment(.center)
                if let numero = accesso.numero, !accesso.dispositivi.isEmpty {
                    Text(Frasi.t("ingresso_app.conferma.testo", ["dispositivi": accesso.dispositivi.joined(separator: ", ")]))
                        .font(Tema.corpo())
                        .foregroundStyle(Tema.testoTenue)
                        .multilineTextAlignment(.center)
                    Text("\(numero)")
                        .font(Tema.titolo(64, relativo: .largeTitle))
                        .monospacedDigit()
                        .foregroundStyle(Tema.testoAccento)
                        .accessibilityLabel(Frasi.t("ingresso_app.conferma.numero", ["numero": "\(numero)"]))
                    ProgressView()
                } else {
                    Text(Frasi.t("ingresso_app.conferma.nessun_dispositivo"))
                        .font(Tema.corpo())
                        .foregroundStyle(Tema.testoTenue)
                        .multilineTextAlignment(.center)
                }
                if accesso.recupero {
                    Button { codice = true } label: {
                        Text(Frasi.t("ingresso_app.conferma.usa_codice"))
                            .font(Tema.corpo(.headline, peso: .semibold))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 6)
                    }
                    .buttonStyle(.bordered)
                    .tint(Tema.accento)
                }
                Text(Frasi.t("ingresso_app.conferma.amministratore"))
                    .font(Tema.corpo(.footnote))
                    .foregroundStyle(Tema.testoTenue)
                    .multilineTextAlignment(.center)
                Button(Frasi.t("ingresso_app.attesa.annulla")) { casa.smettiDiAspettare() }
                    .font(Tema.corpo(.callout))
                    .foregroundStyle(Tema.testoTenue)
            }
            .padding(24)
            .frame(maxWidth: 560)
            .frame(maxWidth: .infinity)
        }
        .background(Tema.sfondo)
        .sheet(isPresented: $codice) {
            FoglioUsaCodice()
                .environmentObject(casa)
        }
    }

    private var invito: some View {
        VStack(alignment: .leading, spacing: 20) {
            Image(systemName: "hourglass")
                .font(.system(size: 34))
                .foregroundStyle(Tema.sopraAccento)
                .frame(width: 64, height: 64)
                .background(Tema.accento, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                .accessibilityHidden(true)
            Text(Frasi.t("ingresso_app.attesa.titolo"))
                .font(Tema.titolo())
                .foregroundStyle(Tema.testo)
            Text(Frasi.t("ingresso_app.attesa.testo"))
                .font(Tema.corpo())
                .foregroundStyle(Tema.testoTenue)
            Button {
                Task {
                    controllo = true
                    await casa.controllaRichiesta()
                    controllo = false
                }
            } label: {
                Text(Frasi.t("ingresso_app.attesa.controlla"))
                    .font(Tema.corpo(.headline, peso: .semibold))
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 6)
            }
            .buttonStyle(.borderedProminent)
            .tint(Tema.accento)
            .foregroundStyle(Tema.sopraAccento)
            .disabled(controllo)
            Button(Frasi.t("ingresso_app.attesa.annulla")) { casa.smettiDiAspettare() }
                .font(Tema.corpo(.callout))
                .foregroundStyle(Tema.testoTenue)
                .frame(maxWidth: .infinity)
        }
        .padding(24)
        .frame(maxWidth: 560)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Tema.sfondo)
    }
}
