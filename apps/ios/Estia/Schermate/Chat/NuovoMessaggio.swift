// Scrivere a qualcuno di nuovo: si sceglie da un elenco (chi abita la tua
// Casa, chi segui altrove, le persone delle conversazioni recenti, chi la
// ricerca trova nella rete) invece di ricordarne il nome utente. Il nome
// scritto a mano, con `nome@chiave` per un'altra Casa, resta come ultima riga.
//
// Scegliere non crea niente: se con quella persona c'è già una conversazione
// si apre quella, altrimenti si apre una bozza, e la conversazione nasce sulla
// Casa solo quando parte il primo messaggio. Niente righe «Nessun messaggio».

import SwiftUI

/// A chi si scrive: un vicino di casa (`casa` nil) o una persona di
/// un'altra Casa, con il nome da mostrare mentre la conversazione non c'è.
struct Destinatario: Hashable, Identifiable {
    let username: String
    let casa: String?
    let nome: String
    /// La foto del profilo, per chi abita la tua Casa.
    var foto: String? = nil

    var id: String { "\(casa ?? "")/\(username)" }

    var persona: PersonaDaInvitare { PersonaDaInvitare(username: username, casa: casa) }

    /// La conversazione a due già aperta con questa persona, se c'è.
    func conversazione(fra conversazioni: [Conversazione], io: Io?) -> Conversazione? {
        let suaCasa = casa ?? io?.casa
        return conversazioni.first { c in
            !c.gruppo && c.membri.contains { $0.id != io?.id && $0.username == username && (suaCasa == nil || $0.casa == suaCasa) }
        }
    }
}

/// Da dove si sceglie a chi scrivere, o a chi mandare un post.
extension Destinatario {
    /// Le persone delle conversazioni a due più recenti, con messaggi.
    static func recenti(_ conversazioni: [Conversazione], io: Io?, quanti: Int) -> [Destinatario] {
        var visti = Set<String>()
        return conversazioni
            .filter { !$0.gruppo && $0.ultimoMessaggioIl != nil }
            .compactMap { c -> Destinatario? in
                guard let altro = c.membri.first(where: { $0.id != io?.id }) else { return nil }
                let d = Destinatario(
                    username: altro.username,
                    casa: altro.casa == io?.casa ? nil : altro.casa,
                    nome: nomeDellaPersona(altro)
                )
                return visti.insert(d.id).inserted ? d : nil
            }
            .prefix(quanti)
            .map { $0 }
    }

    /// Chi abita la tua Casa, in ordine di nome.
    static func diCasa(_ persone: [PersonaDiCasa], io: String?) -> [Destinatario] {
        persone
            .filter { $0.username != io }
            .map { Destinatario(username: $0.username, casa: nil, nome: $0.displayName.isEmpty ? $0.username : $0.displayName, foto: $0.avatarId) }
            .sorted { $0.nome.localizedCaseInsensitiveCompare($1.nome) == .orderedAscending }
    }

    /// Chi segui nelle altre Case.
    static func seguiti(_ relazioni: Relazioni?) -> [Destinatario] {
        (relazioni?.following ?? [])
            .filter { $0.state == "accettato" && $0.instanceKey != "locale" }
            .map { Destinatario(username: $0.username, casa: $0.instanceKey, nome: $0.username) }
    }
}

/// Il foglio «Nuovo messaggio».
struct NuovoMessaggio: View {
    @EnvironmentObject private var casa: Casa
    @EnvironmentObject private var persone: PersoneDellaCasa
    @EnvironmentObject private var sociale: Sociale
    @Environment(\.dismiss) private var chiudi

    let io: Io?
    let conversazioni: [Conversazione]
    let scegli: (Destinatario) -> Void
    let nuovoGruppo: () -> Void

    @State private var cerca = ""
    @State private var trovati: [Destinatario] = []
    @State private var cercando = false

    private var cercato: String { cerca.trimmingCharacters(in: .whitespacesAndNewlines) }

    /// Le persone delle conversazioni a due più recenti, con messaggi.
    private var recenti: [Destinatario] {
        Destinatario.recenti(conversazioni, io: io, quanti: 5)
    }

    private var diCasa: [Destinatario] {
        Destinatario.diCasa(persone.persone, io: io?.username)
    }

    private var seguiti: [Destinatario] {
        Destinatario.seguiti(sociale.relazioni)
    }

    private func filtra(_ elenco: [Destinatario]) -> [Destinatario] {
        guard !cercato.isEmpty else { return elenco }
        return elenco.filter {
            $0.nome.localizedCaseInsensitiveContains(cercato) || $0.username.localizedCaseInsensitiveContains(cercato)
        }
    }

    /// Le sezioni, senza ripetere chi è già comparso più su.
    private var sezioni: [(titolo: String, persone: [Destinatario])] {
        var visti = Set<String>()
        func nuovi(_ elenco: [Destinatario]) -> [Destinatario] {
            elenco.filter { visti.insert($0.id).inserted }
        }
        let tutte: [(String, [Destinatario])] = [
            (Frasi.t("app_nuovo.recenti"), nuovi(filtra(recenti))),
            (Frasi.t("app_nuovo.casa"), nuovi(filtra(diCasa))),
            (Frasi.t("app_nuovo.seguiti"), nuovi(filtra(seguiti))),
            (Frasi.t("app_nuovo.trovati"), cercato.isEmpty ? [] : nuovi(trovati)),
        ]
        return tutte.filter { !$0.1.isEmpty }.map { (titolo: $0.0, persone: $0.1) }
    }

    /// Il nome scritto a mano, quando l'elenco non basta: `nome@chiave`
    /// per chi abita in una Casa che non si conosce ancora.
    private var aMano: Destinatario? {
        guard let p = personaDaInvitare(cercato) else { return nil }
        let d = Destinatario(username: p.username, casa: p.casa, nome: p.username)
        let gia = sezioni.flatMap(\.persone).contains { $0.username == d.username && (d.casa == nil || $0.casa == d.casa) }
        return gia ? nil : d
    }

    var body: some View {
        NavigationStack {
            List {
                if cercato.isEmpty {
                    Section {
                        Button {
                            nuovoGruppo()
                        } label: {
                            Label(Frasi.t("app_nuovo.gruppo"), systemImage: "person.3")
                                .font(Tema.corpo(.body, peso: .semibold))
                                .foregroundStyle(Tema.testo)
                        }
                    }
                }
                ForEach(sezioni, id: \.titolo) { sezione in
                    Section(sezione.titolo) {
                        ForEach(sezione.persone) { d in
                            Button { scegli(d) } label: { RigaPersona(destinatario: d, io: io) }
                        }
                    }
                }
                if cercando {
                    Section {
                        HStack(spacing: 8) {
                            ProgressView()
                            Text(Frasi.t("app_nuovo.cercando"))
                                .font(Tema.corpo(.callout))
                                .foregroundStyle(Tema.testoTenue)
                        }
                    }
                }
                if let aMano {
                    Section {
                        Button { scegli(aMano) } label: {
                            Label {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(Frasi.t("app_nuovo.a_mano", ["chi": cercato]))
                                        .font(Tema.corpo(.body, peso: .semibold))
                                        .foregroundStyle(Tema.testo)
                                    Text(Frasi.t("app_nuovo.a_mano.nota"))
                                        .font(Tema.corpo(.footnote))
                                        .foregroundStyle(Tema.testoTenue)
                                }
                            } icon: {
                                Image(systemName: "at")
                            }
                        }
                    }
                }
                if sezioni.isEmpty, !cercando, cercato.isEmpty, persone.letto {
                    Text(Frasi.t("app_nuovo.vuoto"))
                        .font(Tema.corpo(.callout))
                        .foregroundStyle(Tema.testoTenue)
                }
            }
            .searchable(
                text: $cerca,
                placement: .navigationBarDrawer(displayMode: .always),
                prompt: Frasi.t("app_nuovo.cerca")
            )
            .textInputAutocapitalization(.never)
            .autocorrectionDisabled()
            .navigationTitle(Frasi.t("app_nuovo.titolo"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(Frasi.t("comune.annulla")) { chiudi() }
                }
            }
            .task {
                if !persone.letto { await persone.carica(casa) }
                if sociale.relazioni == nil { await sociale.caricaRelazioni(casa) }
            }
            .task(id: cercato) { await cercaNellaRete() }
        }
    }

    /// La ricerca della Casa, nella rete: aspetta che si smetta di scrivere.
    private func cercaNellaRete() async {
        let termine = cercato
        guard termine.count >= 2, !termine.contains("@") else {
            trovati = []
            cercando = false
            return
        }
        try? await Task.sleep(for: .milliseconds(350))
        guard !Task.isCancelled else { return }
        cercando = true
        defer { if !Task.isCancelled { cercando = false } }
        let percorso = Percorso.con("/api/v1/profiles", [("q", termine), ("ambito", "rete")])
        guard let r = try? await casa.chiedi(RisultatiRicerca.self, "GET", percorso), !Task.isCancelled else { return }
        let locali = r.locali
            .filter { $0.username != io?.username }
            .map { Destinatario(username: $0.username, casa: nil, nome: $0.displayName, foto: $0.avatarId) }
        let remoti = r.remoti.map { Destinatario(username: $0.username, casa: $0.instanceKey, nome: $0.displayName) }
        trovati = locali + remoti
    }
}

/// Una persona nell'elenco: iniziali, nome, `@nome` e, se abita altrove, «altra Casa».
private struct RigaPersona: View {
    @EnvironmentObject private var elenco: ElencoChat
    let destinatario: Destinatario
    let io: Io?

    var body: some View {
        HStack(spacing: 12) {
            Avatar(
                nome: destinatario.nome,
                chiave: chiaveColore(username: destinatario.username, casa: destinatario.casa, io: io),
                lato: 40,
                foto: destinatario.foto
            )
            VStack(alignment: .leading, spacing: 1) {
                Text(destinatario.nome)
                    .font(Tema.corpo(.body, peso: .semibold))
                    .foregroundStyle(Tema.testo)
                    .lineLimit(1)
                Text(destinatario.casa == nil
                    ? "@\(destinatario.username)"
                    : "@\(destinatario.username) · \(elenco.nomeCasa(destinatario.casa))")
                    .font(Tema.corpo(.footnote))
                    .foregroundStyle(Tema.testoTenue)
                    .lineLimit(1)
            }
        }
        .accessibilityElement(children: .combine)
    }
}

/// La conversazione che non c'è ancora: il nome in alto, una riga che dice
/// che comincia al primo messaggio, il campo per scrivere. Al primo invio la
/// Casa crea la conversazione, e il testo passa a quella vera.
struct BozzaConversazione: View {
    @EnvironmentObject private var casa: Casa
    let destinatario: Destinatario
    let creata: (Conversazione, String) -> Void

    @State private var testo = ""
    @State private var inCorso = false
    @State private var errore: String?
    @FocusState private var scrivendo: Bool

    var body: some View {
        ScrollView {
            VStack(spacing: 12) {
                Avatar(nome: destinatario.nome, chiave: chiaveColore(username: destinatario.username, casa: destinatario.casa, io: nil), lato: 72, foto: destinatario.foto)
                    .padding(.top, 40)
                Text(destinatario.nome)
                    .font(Tema.titolo(22, relativo: .title2))
                    .foregroundStyle(Tema.testo)
                Text(Frasi.t("app_nuovo.bozza", ["nome": destinatario.nome]))
                    .font(Tema.corpo(.callout))
                    .foregroundStyle(Tema.testoTenue)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .modifier(Vetro(forma: RoundedRectangle(cornerRadius: 16, style: .continuous)))
                    .padding(.horizontal, 24)
                if inCorso {
                    ProgressView(Frasi.t("app_nuovo.creo"))
                        .font(Tema.corpo(.callout))
                        .padding(.top, 8)
                }
            }
            .frame(maxWidth: .infinity)
        }
        .scrollDismissesKeyboard(.interactively)
        .background(Tema.sfondo)
        .safeAreaInset(edge: .bottom, spacing: 0) {
            CampoDiScrittura(
                testo: $testo,
                scrivendo: $scrivendo,
                segnaposto: Frasi.t("app_chat.scrivi"),
                spento: inCorso,
                risposta: nil,
                errore: errore,
                annullaRisposta: {},
                invia: { Task { await comincia() } }
            )
        }
        .navigationTitle(destinatario.nome)
        .navigationBarTitleDisplayMode(.inline)
        .senzaBarraSotto()
        .onAppear { scrivendo = true }
    }

    private func comincia() async {
        let primo = testo.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !primo.isEmpty, !inCorso else { return }
        inCorso = true
        errore = nil
        defer { inCorso = false }
        do {
            let sessioni = try await casa.sessioniPronte()
            let conversazione = try await sessioni.creaDiretta(con: destinatario.persona)
            testo = ""
            creata(conversazione, primo)
        } catch {
            errore = codiceDellaCasa(error) == "user_not_found"
                ? Frasi.t("messaggi.nessuno_trovato")
                : spiegaErroreChat(error)
        }
    }
}
