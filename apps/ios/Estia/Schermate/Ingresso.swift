// L'ingresso, un passo alla volta: dal design approvato il 22/12/2026. Ogni
// pagina chiede una cosa sola, e si torna indietro col pulsante di sistema o
// col gesto dal bordo.
//
// Due strade (ADR 0054): «Ho un invito», per chi chiede di entrare, e «Ho già
// un account», con il QR della Casa, nome e password. Il QR si inquadra
// dall'app (`FoglioScanner`) o con la fotocamera di sistema, che apre
// `estia://…`; oppure si incolla il collegamento. Qualunque QR arrivi, ognuno
// porta alla sua pagina, anche se si è presa l'altra strada.

import SwiftUI

/// Le pagine dopo il benvenuto.
enum PassoIngresso: Hashable {
    /// Aprire l'invito, poi le tre domande.
    case invito, nome, password, presentati
    /// Trovare la Casa, poi nome utente e password di sempre.
    case rientra, credenziali
}

/// Un collegamento di ESTIA, anche in mezzo ad altro testo: chi riceve un
/// invito copia spesso il messaggio intero.
enum CollegamentoIngresso: Equatable {
    /// `estia://casa`: dice solo dov'è la Casa.
    case casa(String)
    /// `estia://invito`: chi non è ancora membro chiede di entrare.
    case invito(String)
    /// `estia://ingresso`: il QR «Aggiungi un dispositivo», che entra da sé.
    case dispositivo(String)

    init?(_ testo: String) {
        guard let dove = testo.range(of: #"estia://(casa|invito|ingresso)\?[^\s<>"«»]+"#, options: .regularExpression)
        else { return nil }
        let trovato = String(testo[dove])
        if trovato.hasPrefix("estia://casa?") {
            self = .casa(trovato)
        } else if trovato.hasPrefix("estia://invito?") {
            self = .invito(trovato)
        } else {
            self = .dispositivo(trovato)
        }
    }
}

struct SchermataIngresso: View {
    @EnvironmentObject private var casa: Casa
    @State private var percorso: [PassoIngresso]
    @State private var collegamento = ""
    /// Ciò che si sta scrivendo nel campo, prima che diventi un collegamento.
    @State private var incollato = ""
    @State private var nome = ""
    @State private var username = ""
    /// Il nome utente segue il nome finché non lo si tocca.
    @State private var usernameScelto = false
    @State private var password = ""
    @State private var messaggio = ""
    @State private var inCorso = false
    @State private var errore: String?
    @State private var foglio: Foglio?
    @FocusState private var fuoco: Campo?

    private enum Campo { case nome, username, password, messaggio }

    private enum Foglio: Identifiable {
        case scanner, senzaInvito, senzaQR, passwordDimenticata
        var id: Self { self }
    }

    init(percorso: [PassoIngresso] = []) {
        _percorso = State(initialValue: percorso)
    }

    var body: some View {
        NavigationStack(path: $percorso) {
            benvenuto
                .navigationDestination(for: PassoIngresso.self) { passo in
                    pagina(passo)
                }
        }
        .onChange(of: casa.collegamentoArrivato, initial: true) { _, arrivato in
            guard let arrivato else { return }
            casa.collegamentoArrivato = nil
            arriva(arrivato)
        }
        .onChange(of: percorso) { prima, dopo in
            // Tornando indietro l'errore di quella pagina non serve più.
            if dopo.count < prima.count, !inCorso, !tengoErrore { errore = nil }
            tengoErrore = false
        }
        .sheet(item: $foglio) { quale in
            switch quale {
            case .scanner:
                FoglioScanner { arriva($0) }
            case .senzaInvito:
                FoglioSpiega(titolo: "ingresso_passi.senza_invito.titolo", paragrafi: [
                    "ingresso_passi.senza_invito.uno", "ingresso_passi.senza_invito.due", "ingresso_passi.senza_invito.tre",
                ])
            case .senzaQR:
                FoglioSpiega(titolo: "ingresso_passi.senza_qr.titolo", paragrafi: [
                    "ingresso_passi.senza_qr.uno", "ingresso_passi.senza_qr.due", "ingresso_passi.senza_qr.tre",
                ])
            case .passwordDimenticata:
                FoglioSpiega(titolo: "ingresso_passi.dimenticata.titolo", paragrafi: [
                    "ingresso_passi.dimenticata.uno", "ingresso_passi.dimenticata.due",
                ])
            }
        }
    }

    /// Si torna a una pagina di prima proprio per mostrarci un errore.
    @State private var tengoErrore = false

    @ViewBuilder
    private func pagina(_ passo: PassoIngresso) -> some View {
        switch passo {
        case .invito: apriInvito
        case .nome: comeTiChiami
        case .password: scegliPassword
        case .presentati: presentati
        case .rientra: rientra
        case .credenziali: credenziali
        }
    }

    // MARK: Benvenuto

    private var benvenuto: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                Pavimento(chiave: "estia")
                    .frame(height: 300)
                VStack(alignment: .leading, spacing: 10) {
                    Text(Frasi.t("ingresso_passi.benvenuto.titolo"))
                        .font(Tema.titolo(36))
                        .foregroundStyle(Tema.testo)
                        .accessibilityAddTraits(.isHeader)
                    Text(Frasi.t("ingresso_passi.benvenuto.testo"))
                        .font(Tema.misura(19))
                        .foregroundStyle(Tema.testoTenue)
                }
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 24)
                .padding(.top, 28)
                .padding(.bottom, 24)
                .colonna()
            }
        }
        .scrollBounceBehavior(.basedOnSize)
        .ignoresSafeArea(edges: .top)
        .overlay(alignment: .top) { VeloSottoLOra() }
        .background(Tema.sfondo)
        .toolbar(.hidden, for: .navigationBar)
        .safeAreaInset(edge: .bottom) {
            PiedeDiPasso {
                Button(Frasi.t("ingresso_app.benvenuto.prima_volta")) { vai(.invito) }
                    .buttonStyle(PulsanteLargoScuro())
                Button(Frasi.t("ingresso_app.benvenuto.ho_un_account")) { vai(.rientra) }
                    .buttonStyle(PulsanteLargoTenue())
                Button(Frasi.t("ingresso_passi.senza_invito")) { foglio = .senzaInvito }
                    .font(Tema.corpo(.body, peso: .semibold))
                    .foregroundStyle(Tema.testo)
                    .frame(maxWidth: .infinity, minHeight: 44)
            }
        }
    }

    // MARK: Ho un invito

    private var apriInvito: some View {
        PaginaDiPasso(titolo: "ingresso_passi.invito.titolo", testo: "ingresso_passi.invito.testo") {
            trovaCollegamento(esempio: "estia://invito?…")
        }
    }

    private var comeTiChiami: some View {
        PaginaDiPasso(titolo: "ingresso_passi.nome.titolo", testo: "ingresso_passi.nome.testo") {
            CampoDiPasso(etichetta: "ingresso_passi.nome.campo", aiuto: nil) {
                TextField(Frasi.t("ingresso_passi.nome.esempio"), text: $nome)
                    .accessibilityLabel(Frasi.t("ingresso_passi.nome.campo"))
                    .textContentType(.name)
                    .textInputAutocapitalization(.words)
                    .autocorrectionDisabled()
                    .submitLabel(.next)
                    .focused($fuoco, equals: .nome)
                    .onSubmit { fuoco = .username }
            }
            CampoDiPasso(
                etichetta: "ingresso_app.invito.username",
                aiuto: aiutoUsername
            ) {
                TextField("", text: Binding(
                    get: { username },
                    set: { nuovo in
                        guard nuovo != username else { return }
                        username = nuovo.lowercased()
                        usernameScelto = !nuovo.isEmpty
                        errore = nil
                    }
                ))
                .accessibilityLabel(Frasi.t("ingresso_app.invito.username"))
                .textContentType(.username)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .submitLabel(.continue)
                .focused($fuoco, equals: .username)
                .onSubmit { if nomeCompleto { vai(.password) } }
            }
        } piede: {
            Button(Frasi.t("ingresso_app.account.continua")) { vai(.password) }
                .buttonStyle(PulsanteLargoScuro())
                .disabled(!nomeCompleto)
        }
        .onChange(of: nome) { _, nuovo in
            if !usernameScelto { username = NomeUtente.proposto(da: nuovo) }
        }
        .task { if errore != nil { fuoco = .username } else if nome.isEmpty { fuoco = .nome } }
    }

    private var nomeCompleto: Bool {
        !nome.trimmingCharacters(in: .whitespaces).isEmpty && NomeUtente.vale(username) && errore == nil
    }

    private var aiutoUsername: AiutoDiCampo {
        if let errore { return .no(errore) }
        if username.isEmpty { return .testo(Frasi.t("ingresso_passi.username.aiuto")) }
        return NomeUtente.vale(username)
            ? .testo(Frasi.t("ingresso_passi.username.aiuto"))
            : .no(Frasi.t("ingresso_passi.username.non_vale"))
    }

    private var scegliPassword: some View {
        PaginaDiPasso(titolo: "ingresso_passi.password.titolo", testo: "ingresso_passi.password.testo") {
            CampoDiPasso(etichetta: "ingresso_app.account.password", aiuto: aiutoPassword) {
                CampoPassword(testo: $password, nuova: true)
                    .submitLabel(.continue)
                    .focused($fuoco, equals: .password)
                    .onSubmit { if password.count >= 12 { vai(.presentati) } }
            }
        } piede: {
            Button(Frasi.t("ingresso_app.account.continua")) { vai(.presentati) }
                .buttonStyle(PulsanteLargoScuro())
                .disabled(password.count < 12)
        }
        .task { fuoco = .password }
    }

    private var aiutoPassword: AiutoDiCampo {
        if password.count >= 12 { return .si(Frasi.t("ingresso_passi.password.basta")) }
        if password.isEmpty { return .testo(Frasi.t("ingresso_passi.password.minimo")) }
        let n = 12 - password.count
        return .testo(Frasi.t(
            n == 1 ? "ingresso_passi.password.manca.one" : "ingresso_passi.password.manca.other", ["n": "\(n)"]
        ))
    }

    private var presentati: some View {
        PaginaDiPasso(titolo: "ingresso_passi.presentati.titolo", testo: "ingresso_passi.presentati.testo") {
            CampoDiPasso(etichetta: "ingresso_passi.presentati.campo", aiuto: nil) {
                TextField(Frasi.t("ingresso_passi.presentati.esempio"), text: $messaggio, axis: .vertical)
                    .accessibilityLabel(Frasi.t("ingresso_passi.presentati.campo"))
                    .lineLimit(4...8)
                    .focused($fuoco, equals: .messaggio)
            }
            if let errore { Nota(testo: errore, guasto: true) }
        } piede: {
            pulsanteCheAspetta("ingresso_passi.presentati.invia", mentre: "ingresso_app.invito.invio") {
                await chiediDiEntrare()
            }
        }
    }

    // MARK: Ho già un account

    private var rientra: some View {
        PaginaDiPasso(titolo: "ingresso_passi.rientra.titolo", testo: "ingresso_passi.rientra.testo") {
            trovaCollegamento(esempio: "estia://casa?…")
            Button(Frasi.t("ingresso_passi.senza_qr")) { foglio = .senzaQR }
                .font(Tema.corpo(.body, peso: .semibold))
                .foregroundStyle(Tema.testo)
                .frame(minHeight: 44)
        }
    }

    private var credenziali: some View {
        PaginaDiPasso(titolo: "ingresso_app.account.titolo", testo: "ingresso_passi.credenziali.testo") {
            CampoDiPasso(etichetta: "ingresso_app.invito.username", aiuto: nil) {
                TextField("", text: $username)
                    .accessibilityLabel(Frasi.t("ingresso_app.invito.username"))
                    .textContentType(.username)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .submitLabel(.next)
                    .focused($fuoco, equals: .username)
                    .onSubmit { fuoco = .password }
            }
            CampoDiPasso(etichetta: "ingresso_app.account.password", aiuto: errore.map { .no($0) }) {
                CampoPassword(testo: $password, nuova: false)
                    .submitLabel(.go)
                    .focused($fuoco, equals: .password)
                    .onSubmit { if credenzialiPronte { Task { await entraNellAccount() } } }
            }
            Button(Frasi.t("ingresso_passi.dimenticata")) { foglio = .passwordDimenticata }
                .font(Tema.corpo(.body, peso: .semibold))
                .foregroundStyle(Tema.testo)
                .frame(minHeight: 44)
        } piede: {
            pulsanteCheAspetta("ingresso_app.account.continua", mentre: "ingresso_app.collego") {
                await entraNellAccount()
            }
            .disabled(!credenzialiPronte)
        }
        .task { if username.isEmpty { fuoco = .username } }
    }

    private var credenzialiPronte: Bool { !username.isEmpty && !password.isEmpty && !inCorso }

    // MARK: Pezzi in comune

    /// Inquadrare o incollare: le due pagine che cercano un collegamento.
    @ViewBuilder
    private func trovaCollegamento(esempio: String) -> some View {
        Button { foglio = .scanner } label: {
            Label(Frasi.t("ingresso_app.scanner.apri"), systemImage: "qrcode.viewfinder")
        }
        .buttonStyle(PulsanteLargoScuro())
        .disabled(inCorso)
        CampoDiPasso(etichetta: "ingresso_app.collegamento_incolla", aiuto: nil) {
            HStack(spacing: 8) {
                TextField(esempio, text: $incollato)
                    .accessibilityLabel(Frasi.t("ingresso_app.collegamento_incolla"))
                    .keyboardType(.URL)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .submitLabel(.go)
                    .onSubmit { if !incollato.isEmpty { arriva(incollato) } }
                // Il pulsante di sistema: incolla senza chiedere il permesso.
                PasteButton(payloadType: String.self) { testi in
                    guard let testo = testi.first else { return }
                    Task { @MainActor in arriva(testo) }
                }
                .labelStyle(.titleOnly)
                .buttonBorderShape(.capsule)
                .tint(Tema.testo)
            }
        }
        .disabled(inCorso)
        if inCorso {
            HStack(spacing: 10) {
                ProgressView()
                Text(Frasi.t("ingresso_app.collego"))
                    .font(Tema.corpo())
                    .foregroundStyle(Tema.testoTenue)
            }
            .accessibilityElement(children: .combine)
        }
        if let errore { Nota(testo: errore, guasto: true) }
    }

    private func pulsanteCheAspetta(
        _ chiave: String, mentre: String, azione: @escaping () async -> Void
    ) -> some View {
        Button { Task { await azione() } } label: {
            HStack(spacing: 10) {
                if inCorso { ProgressView().tint(Tema.sfondo) }
                Text(Frasi.t(inCorso ? mentre : chiave))
            }
        }
        .buttonStyle(PulsanteLargoScuro())
        .disabled(inCorso)
    }

    // MARK: Che cosa succede

    private func vai(_ passo: PassoIngresso) {
        // Due tocchi veloci non aprono due pagine.
        guard percorso.last != passo else { return }
        errore = nil
        percorso.append(passo)
    }

    /// Torna a una pagina di prima, con l'errore da mostrare lì.
    private func torna(a passi: [PassoIngresso], errore testo: String) {
        tengoErrore = percorso != passi
        errore = testo
        percorso = passi
    }

    /// Un collegamento inquadrato, incollato o aperto da fuori.
    private func arriva(_ testo: String) {
        guard !inCorso else { return }
        errore = nil
        guard let letto = CollegamentoIngresso(testo) else {
            incollato = testo
            errore = Frasi.t("ingresso_passi.non_estia")
            if percorso.last != .invito && percorso.last != .rientra { torna(a: [.invito], errore: errore ?? "") }
            return
        }
        incollato = ""
        switch letto {
        case let .casa(dove):
            collegamento = dove
            percorso = [.rientra, .credenziali]
        case let .invito(dove):
            collegamento = dove
            // Con un account, anche un invito dice soltanto dov'è la Casa.
            percorso = percorso.first == .rientra ? [.rientra, .credenziali] : [.invito, .nome]
        case let .dispositivo(dove):
            collegamento = dove
            if percorso.last != .invito && percorso.last != .rientra { percorso = [.rientra] }
            Task { await entra() }
        }
    }

    /// Il QR «Aggiungi un dispositivo».
    private func entra() async {
        guard !inCorso else { return }
        inCorso = true
        defer { inCorso = false }
        do {
            try await casa.entra(collegamento)
        } catch ErroreNucleo.CodiceNonAccettato, ErroreNucleo.Formato {
            // La Casa non dice perché ha rifiutato, e nemmeno l'app lo inventa.
            errore = Frasi.t("ingresso_app.non_accettato")
        } catch {
            errore = Frasi.t("ingresso_app.non_raggiungibile")
        }
    }

    private func chiediDiEntrare() async {
        guard !inCorso else { return }
        inCorso = true
        errore = nil
        defer { inCorso = false }
        do {
            try await casa.chiediDiEntrare(
                collegamento, username: username, password: password,
                nome: nome.trimmingCharacters(in: .whitespaces),
                messaggio: messaggio.trimmingCharacters(in: .whitespacesAndNewlines)
            )
        } catch ErroreNucleo.InvitoNonAccettato, ErroreNucleo.Formato {
            torna(a: [.invito], errore: Frasi.t("ingresso_app.invito.non_accettato"))
        } catch let ErroreNucleo.Casa(message) {
            // Il nucleo passa `casa <stato>: <codice>`, e il codice ha la sua frase.
            switch message.components(separatedBy: ": ").last {
            case "username_taken":
                torna(a: [.invito, .nome], errore: Frasi.t("errori.username_taken"))
            case "invite_requests_full":
                errore = Frasi.t("errori.invite_requests_full")
            default:
                torna(a: [.invito], errore: Frasi.t("ingresso_app.invito.non_accettato"))
            }
        } catch {
            errore = Frasi.t("ingresso_app.non_raggiungibile")
        }
    }

    private func entraNellAccount() async {
        guard !inCorso else { return }
        inCorso = true
        errore = nil
        defer { inCorso = false }
        do {
            try await casa.accedi(collegamento, username: username, password: password)
        } catch ErroreNucleo.Formato {
            torna(a: [.rientra], errore: Frasi.t("ingresso_app.account.casa_non_valida"))
        } catch let ErroreNucleo.Casa(message) {
            switch message.components(separatedBy: ": ").last {
            case "invalid_credentials": errore = Frasi.t("errori.invalid_credentials")
            default: errore = Frasi.t("ingresso_app.non_raggiungibile")
            }
        } catch {
            errore = Frasi.t("ingresso_app.non_raggiungibile")
        }
    }
}

/// La forma di un nome utente, come `USERNAME_PATTERN` in packages/contracts:
/// la Casa controlla comunque, qui serve a dirlo prima di mandare.
enum NomeUtente {
    static func vale(_ testo: String) -> Bool {
        testo.range(of: "^[a-z0-9][a-z0-9_.-]{1,30}[a-z0-9]$", options: .regularExpression) != nil
    }

    /// «Sara Lodi» diventa «sara.lodi».
    static func proposto(da nome: String) -> String {
        let piano = nome.folding(options: [.diacriticInsensitive, .caseInsensitive], locale: Locale(identifier: "en"))
            .lowercased()
        let pezzi = piano.split { !($0.isASCII && ($0.isLetter || $0.isNumber)) }
        return String(pezzi.joined(separator: ".").prefix(32))
            .trimmingCharacters(in: CharacterSet(charactersIn: "."))
    }
}
