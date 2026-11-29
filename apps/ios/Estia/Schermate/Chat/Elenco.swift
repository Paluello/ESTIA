// Le conversazioni cifrate (ADR 0038, 0043, 0052), sopra le `Sessioni` del
// nucleo: l'app chiede e mostra, il nucleo fa MLS e l'archivio. Nessuna
// chiave passa di qui.
//
// Qui l'elenco: chi, l'ultima riga, quando, quanti non letti. La
// conversazione aperta sta in Conversazione.swift, le nuvolette in
// Nuvoletta.swift, il campo per scrivere in Campo.swift, il gruppo (crearlo,
// chi c'è, aggiungere, togliere, uscire) in Gruppi.swift.

import Combine
import SwiftUI

/// L'elenco delle conversazioni, tenuto sopra le schede: si rilegge a ogni
/// novità dell'`Ascolto`, e intanto fa i giri delle conversazioni chiuse che
/// sono cambiate, perché l'anteprima e i non letti siano quelli veri.
@MainActor
final class ElencoChat: ObservableObject {
    enum Stato: Equatable { case carico, pronto, errore }

    @Published private(set) var conversazioni: [Conversazione] = []
    @Published private(set) var io: Io?
    @Published private(set) var stato: Stato = .carico
    /// Il motivo dell'ultimo guasto, da mostrare sotto l'avviso.
    @Published private(set) var dettaglio: String?

    /// La conversazione sullo schermo: i suoi giri li fa lei.
    var aperta: String?

    var nonLettiTotali: Int {
        conversazioni.reduce(0) { $0 + Int($1.nonLetti) }
    }

    private weak var casa: Casa?
    private var sottoscrizione: AnyCancellable?
    private var cambiate: Set<String> = []
    private var tutte = false
    private var rilettura: Task<Void, Never>?
    /// I giri da fare in sottofondo, uno alla volta: il nucleo li mette in
    /// fila comunque, e così un invio aspetta al più un giro.
    private var coda: [String] = []
    private var lavora = false

    func collega(casa: Casa, ascolto: Ascolto) {
        guard self.casa == nil else { return }
        self.casa = casa
        sottoscrizione = ascolto.cambi.sink { [weak self] cambio in
            self?.ricevi(cambio)
        }
    }

    /// Le novità si raccolgono per 300 millisecondi: una raffica di messaggi
    /// è una rilettura sola.
    private func ricevi(_ cambio: Cambio) {
        cambiate.formUnion(cambio.conversazioni)
        if cambio.tutte { tutte = true }
        rilettura?.cancel()
        rilettura = Task { [weak self] in
            try? await Task.sleep(for: .milliseconds(300))
            guard !Task.isCancelled, let self else { return }
            await self.applica()
        }
    }

    private func applica() async {
        var daRileggere = cambiate
        let tutto = tutte
        cambiate = []
        tutte = false
        await carica()
        if tutto {
            // Le conversazioni con messaggi di cui questo dispositivo non ha
            // ancora un'anteprima: un giro, e l'ultima riga c'è.
            daRileggere.formUnion(
                conversazioni.filter { $0.ultimo == nil && $0.ultimoMessaggioIl != nil }.map(\.id)
            )
        }
        let note = Set(conversazioni.map(\.id))
        accoda(daRileggere.filter { note.contains($0) && $0 != aperta }.sorted())
    }

    private func accoda(_ ids: [String]) {
        for id in ids where !coda.contains(id) { coda.append(id) }
        guard !lavora, !coda.isEmpty else { return }
        lavora = true
        Task { [weak self] in await self?.svuota() }
    }

    private func svuota() async {
        defer { lavora = false }
        guard let casa, let sessioni = try? await casa.sessioniPronte(), sessioni.io().approvato else {
            coda = []
            return
        }
        var fatti = 0
        while !coda.isEmpty {
            let id = coda.removeFirst()
            if id == aperta { continue }
            _ = try? await sessioni.aggiorna(conversazione: id)
            fatti += 1
        }
        if fatti > 0 { await carica() }
    }

    func carica() async {
        guard let casa else { return }
        do {
            let sessioni = try await casa.sessioniPronte()
            // Chi aspettava lo scopre dall'elenco dei dispositivi, che
            // aggiorna `approvato`.
            if !sessioni.io().approvato {
                _ = try? await sessioni.dispositivi()
            }
            io = sessioni.io()
            guard sessioni.io().approvato else {
                stato = .pronto
                return
            }
            let lette = try await sessioni.conversazioni()
            // Come in ogni chat: in cima quella dove si è scritto per ultimi.
            conversazioni = lette.sorted {
                ($0.ultimoMessaggioIl ?? $0.creataIl) > ($1.ultimoMessaggioIl ?? $1.creataIl)
            }
            stato = .pronto
        } catch {
            // Il motivo vero, piccolo sotto l'avviso: senza, un guasto sul
            // telefono di chi prova non si può capire da lontano.
            dettaglio = String(describing: error)
            if conversazioni.isEmpty { stato = .errore }
        }
    }

    /// Una conversazione appena creata, prima che la Casa la elenchi.
    func aggiungi(_ creata: Conversazione) {
        if !conversazioni.contains(where: { $0.id == creata.id }) {
            conversazioni.insert(creata, at: 0)
        }
    }

    /// Si è usciti da un gruppo: non c'è più.
    func togli(_ id: String) {
        conversazioni.removeAll { $0.id == id }
        Task { await carica() }
    }
}

struct Messaggi: View {
    @EnvironmentObject private var casa: Casa
    @EnvironmentObject private var ascolto: Ascolto
    @EnvironmentObject private var elenco: ElencoChat
    @EnvironmentObject private var sociale: Sociale
    @EnvironmentObject private var persone: PersoneDellaCasa
    @EnvironmentObject private var attivita: ContoNotifiche
    @State private var foglio: Foglio?
    @State private var percorso: [String] = []
    @State private var cerca = ""
    /// Le impostazioni dal ≡: qui in un foglio, perché questa pila porta solo
    /// le conversazioni.
    @State private var impostazioni = false

    /// Che cosa si comincia: una conversazione a due, o un gruppo.
    enum Foglio: String, Identifiable {
        case diretta, gruppo
        var id: String { rawValue }
    }

    private var io: Io? { elenco.io }

    private var trovate: [Conversazione] {
        let cercato = cerca.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cercato.isEmpty else { return elenco.conversazioni }
        return elenco.conversazioni.filter { c in
            if nomeConversazione(c, io: io).localizedCaseInsensitiveContains(cercato) { return true }
            if c.membri.contains(where: { $0.username.localizedCaseInsensitiveContains(cercato) }) { return true }
            if let ultimo = c.ultimo, ultimo.testo?.localizedCaseInsensitiveContains(cercato) == true { return true }
            return false
        }
    }

    /// Come la scheda dice di sé: «In collegamento…» mentre l'attesa lunga
    /// non riesce, come fa ogni chat.
    private var titolo: String {
        ascolto.collegato ? Frasi.t("messaggi.titolo") : Frasi.t("app_chat.collegamento")
    }

    var body: some View {
        NavigationStack(path: $percorso) {
            Group {
                if let io, !io.approvato {
                    // Finché aspetta il sì non c'è niente da elencare: si dice
                    // perché, si mostra il codice, e dove andare a dirlo.
                    ScrollView {
                        AttesaDelSi(codice: io.codice, ricontrolla: { await elenco.carica() })
                            .padding(20)
                            .background(Tema.superficie, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
                            .padding(16)
                    }
                } else if elenco.conversazioni.isEmpty {
                    vuoto
                } else {
                    lista
                }
            }
            .background(Tema.sfondo)
            .navigationTitle(titolo)
            .toolbarTitleDisplayMode(.large)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button {
                        impostazioni = true
                    } label: {
                        Image(systemName: "line.3.horizontal")
                    }
                    .accessibilityLabel(Frasi.t("nav.impostazioni"))
                }
                if io?.approvato == true {
                    ToolbarItem(placement: .primaryAction) {
                        Menu {
                            Button { foglio = .diretta } label: {
                                Label(Frasi.t("app_messaggi.nuova"), systemImage: "person")
                            }
                            Button { foglio = .gruppo } label: {
                                Label(Frasi.t("gruppi.nuovo.voce"), systemImage: "person.3")
                            }
                        } label: {
                            Image(systemName: "square.and.pencil")
                        }
                        .accessibilityLabel(Frasi.t("app_messaggi.nuova_o_gruppo"))
                    }
                }
            }
            .navigationDestination(for: String.self) { id in
                if let c = elenco.conversazioni.first(where: { $0.id == id }) {
                    SchermataConversazione(
                        conversazione: c,
                        io: io,
                        cambiata: { await elenco.carica() },
                        uscita: { esce(da: c.id) }
                    )
                }
            }
            .sheet(isPresented: $impostazioni) {
                NavigationStack {
                    SchermataImpostazioni()
                        .destinazioniEstia()
                }
                .environmentObject(casa)
                .environmentObject(sociale)
                .environmentObject(persone)
                .environmentObject(attivita)
            }
            .sheet(item: $foglio) { quale in
                switch quale {
                case .diretta:
                    NuovaConversazione { creata in apri(creata) }
                case .gruppo:
                    NuovoGruppo(io: io) { creato in apri(creato) }
                }
            }
            .refreshable { await elenco.carica() }
            .task {
                // Di solito l'ha già collegato `Dentro`; non si sa chi parte prima.
                elenco.collega(casa: casa, ascolto: ascolto)
                await elenco.carica()
                // Chi aspetta il sì ricontrolla da sé ogni dieci secondi: il sì
                // arriva da un altro dispositivo, e qui non lo annuncia nessuno.
                while !Task.isCancelled, elenco.io?.approvato == false {
                    try? await Task.sleep(for: .seconds(10))
                    await elenco.carica()
                }
            }
            // Tornati all'elenco, l'ultima riga di quella appena lasciata.
            .onChange(of: percorso) { _, adesso in
                if adesso.isEmpty { Task { await elenco.carica() } }
            }
        }
    }

    @ViewBuilder private var vuoto: some View {
        switch elenco.stato {
        case .carico:
            ProgressView(Frasi.t("messaggi.caricamento"))
                .font(Tema.corpo())
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        case .errore:
            VStack(spacing: 12) {
                Avviso(titolo: Frasi.t("app_chat.errore_elenco"), testo: Frasi.t("comune.non_ha_funzionato"))
                if let dettaglio = elenco.dettaglio {
                    Text(dettaglio)
                        .font(Tema.corpo(.caption))
                        .foregroundStyle(Tema.testoTenue)
                        .multilineTextAlignment(.center)
                        .textSelection(.enabled)
                        .padding(.horizontal, 24)
                }
            }
        case .pronto:
            VStack(spacing: 0) {
                Image(systemName: "bubble.left.and.bubble.right")
                    .font(.system(size: 44, weight: .light))
                    .foregroundStyle(Tema.testoAccento)
                    .padding(.bottom, -16)
                    .accessibilityHidden(true)
                Avviso(titolo: Frasi.t("app_chat.nessuna"), testo: Frasi.t("app_chat.nessuna.testo"))
                    .frame(maxHeight: 220)
                Button { foglio = .diretta } label: {
                    Text(Frasi.t("app_messaggi.nuova"))
                        .font(Tema.corpo(.body, peso: .semibold))
                        .padding(.horizontal, 8)
                }
                .modifier(PulsanteLargo())
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
    }

    private var lista: some View {
        List {
            ForEach(trovate, id: \.id) { c in
                NavigationLink(value: c.id) {
                    RigaConversazione(conversazione: c, io: io)
                }
                .listRowBackground(Tema.sfondo)
                .listRowSeparatorTint(Tema.bordo)
                .alignmentGuide(.listRowSeparatorLeading) { d in d[.leading] + 64 }
                .listRowInsets(EdgeInsets(top: 8, leading: 16, bottom: 8, trailing: 16))
            }
        }
        .listStyle(.plain)
        .scrollContentBackground(.hidden)
        .searchable(text: $cerca, prompt: Frasi.t("app_chat.cerca"))
        .overlay {
            if trovate.isEmpty, !cerca.isEmpty {
                Avviso(titolo: Frasi.t("app_chat.nessuna"), testo: "")
            }
        }
    }

    private func apri(_ creata: Conversazione) {
        foglio = nil
        elenco.aggiungi(creata)
        percorso = [creata.id]
    }

    /// Si è usciti da un gruppo: si torna all'elenco, dove non c'è più.
    private func esce(da id: String) {
        percorso = []
        elenco.togli(id)
    }
}

/// Il pulsante largo dell'invito a cominciare: vetro tinto su iOS 26.
private struct PulsanteLargo: ViewModifier {
    func body(content: Content) -> some View {
        if #available(iOS 26, *) {
            content
                .buttonStyle(.glassProminent)
                .tint(Tema.accento)
                .foregroundStyle(Tema.sopraAccento)
        } else {
            content
                .buttonStyle(.borderedProminent)
                .tint(Tema.accento)
                .foregroundStyle(Tema.sopraAccento)
        }
    }
}

/// Una riga dell'elenco: avatar, nome, ora; sotto l'ultima riga e i non letti.
private struct RigaConversazione: View {
    let conversazione: Conversazione
    let io: Io?

    private var quando: Date? {
        (conversazione.ultimo?.creatoIl).flatMap(Quando.data)
            ?? conversazione.ultimoMessaggioIl.flatMap(Quando.data)
    }

    /// Lo stato dell'ultimo messaggio, se è mio: una spunta o due.
    private var spunte: StatoInvio? {
        guard let ultimo = conversazione.ultimo, ultimo.mio, ultimo.evento == nil else { return nil }
        if let letta = conversazione.lettaFinoA, ultimo.creatoIl <= letta { return .letto }
        return .inviato
    }

    /// Chi ha scritto l'ultima riga, davanti al testo: «Tu:», o il nome in
    /// un gruppo.
    private var chi: String? {
        guard let ultimo = conversazione.ultimo, ultimo.evento == nil else { return nil }
        if ultimo.mio { return Frasi.t("app_chat.tu") }
        return conversazione.gruppo ? nomeDelMittente(ultimo.mittente, in: conversazione) : nil
    }

    /// Quando l'anteprima non c'è (il messaggio non è ancora stato aperto
    /// su questo dispositivo), una riga neutra: chi c'è.
    private var neutra: String {
        if conversazione.ultimoMessaggioIl == nil { return Frasi.t("app_chat.nessun_messaggio") }
        if conversazione.gruppo {
            return conversazione.membri.filter { $0.id != io?.id }.map(nomeDellaPersona).joined(separator: ", ")
        }
        let altro = conversazione.membri.first { $0.id != io?.id }
        return altro.map { "@\($0.username)" } ?? ""
    }

    var body: some View {
        let nome = nomeConversazione(conversazione, io: io)
        let nonLetti = conversazione.nonLetti
        HStack(spacing: 12) {
            Avatar(nome: nome, chiave: conversazione.id, lato: 52)
            VStack(alignment: .leading, spacing: 3) {
                HStack(alignment: .firstTextBaseline, spacing: 6) {
                    if conversazione.gruppo {
                        Image(systemName: "person.2.fill")
                            .font(.system(size: 12))
                            .foregroundStyle(Tema.testoTenue)
                            .accessibilityHidden(true)
                    }
                    Text(nome)
                        .font(Tema.corpo(.body, peso: .semibold))
                        .foregroundStyle(Tema.testo)
                        .lineLimit(1)
                    Spacer(minLength: 4)
                    if let spunte {
                        Spunte(stato: spunte)
                            .font(Tema.corpo(.caption))
                    }
                    if let quando {
                        Text(Quando.breve(quando))
                            .font(Tema.corpo(.footnote, peso: nonLetti > 0 ? .semibold : .regular))
                            .foregroundStyle(nonLetti > 0 ? Tema.testoAccento : Tema.testoTenue)
                    }
                }
                HStack(alignment: .top, spacing: 8) {
                    anteprima
                        .font(Tema.corpo(.subheadline))
                        .foregroundStyle(Tema.testoTenue)
                        .lineLimit(2)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    if nonLetti > 0 {
                        Text(nonLetti > 999 ? "999+" : "\(nonLetti)")
                            .font(Tema.corpo(.caption, peso: .bold))
                            .monospacedDigit()
                            .foregroundStyle(Tema.sopraAccento)
                            .padding(.horizontal, 7)
                            .frame(minWidth: 22, minHeight: 22)
                            .background(Tema.accento, in: Capsule())
                    }
                }
            }
        }
        .padding(.vertical, 2)
        .accessibilityElement(children: .combine)
    }

    @ViewBuilder private var anteprima: some View {
        if let ultimo = conversazione.ultimo {
            let testo = testoBreve(ultimo, in: conversazione, io: io)
            let corsivo = ultimo.evento != nil || ultimo.stato != .letto
            if let chi {
                Text("\(Text(chi + ": ").foregroundStyle(Tema.testo))\(Text(testo).italic(corsivo))")
            } else {
                Text(testo).italic(corsivo)
            }
        } else {
            Text(neutra)
        }
    }
}

/// Il foglio per cominciare una conversazione con qualcuno.
private struct NuovaConversazione: View {
    @EnvironmentObject private var casa: Casa
    @Environment(\.dismiss) private var chiudi
    let creata: (Conversazione) -> Void

    @State private var chi = ""
    @State private var inCorso = false
    @State private var errore: String?

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField(Frasi.t("messaggi.cerca.segnaposto"), text: $chi)
                        .font(Tema.corpo())
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .textContentType(.username)
                        .submitLabel(.go)
                        .onSubmit { Task { await comincia() } }
                } header: {
                    Text(Frasi.t("app_messaggi.chi"))
                } footer: {
                    Text(errore ?? Frasi.t("app_messaggi.chi.aiuto"))
                        .foregroundStyle(errore == nil ? Tema.testoTenue : Tema.pericolo)
                }
            }
            .navigationTitle(Frasi.t("app_messaggi.nuova"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(Frasi.t("comune.annulla")) { chiudi() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    if inCorso {
                        ProgressView()
                    } else {
                        Button(Frasi.t("app_messaggi.comincia")) { Task { await comincia() } }
                            .disabled(personaDaInvitare(chi) == nil)
                    }
                }
            }
        }
        .presentationDetents([.medium])
    }

    private func comincia() async {
        guard let persona = personaDaInvitare(chi), !inCorso else { return }
        inCorso = true
        errore = nil
        defer { inCorso = false }
        do {
            let sessioni = try await casa.sessioniPronte()
            let conversazione = try await sessioni.creaDiretta(con: persona)
            creata(conversazione)
        } catch {
            errore = codiceDellaCasa(error) == "user_not_found"
                ? Frasi.t("messaggi.nessuno_trovato")
                : Frasi.t("messaggi.errore_avvio")
        }
    }
}
