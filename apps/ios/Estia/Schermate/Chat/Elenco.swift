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
    /// I nomi delle Case collegate, per chiave: «Casa Rossi» accanto a chi
    /// abita lì, invece di «altra Casa».
    @Published private(set) var nomiCase: [String: String] = [:]

    /// Il nome della Casa di questa chiave, o «altra Casa» se non è collegata.
    func nomeCasa(_ chiave: String?) -> String {
        guard let chiave, let nome = nomiCase[chiave], !nome.isEmpty else { return Frasi.t("app_nuovo.altra_casa") }
        return nome
    }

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
        #if DEBUG
        if Demo.attiva {
            nomiCase = ["officina-stadera": "Officina Stadera"]
            conversazioni = Demo.conversazioni
            io = Demo.io
            stato = .pronto
            return
        }
        #endif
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
            if nomiCase.isEmpty, let collegate = try? await casa.chiedi(IstanzeCollegate.self, "GET", "/api/v1/instances") {
                nomiCase = Dictionary(
                    collegate.instances.compactMap { i in i.instanceKey.map { ($0, i.declaredName) } },
                    uniquingKeysWith: { primo, _ in primo }
                )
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
    @State private var foglio: Foglio?
    /// La pila: conversazioni e bozze (`Meta`), e da lì profili e post,
    /// come nel resto dell'app.
    @State private var percorso = NavigationPath()
    /// La conversazione aperta accanto all'elenco, su uno schermo largo.
    @State private var scelta: String?
    /// Il primo messaggio scritto nella bozza, che la conversazione appena
    /// creata manda appena è aperta.
    @State private var primi: [String: String] = [:]
    @State private var cerca = ""

    /// Il foglio aperto: scegliere a chi scrivere, o creare un gruppo.
    enum Foglio: String, Identifiable {
        case nuovo, gruppo
        var id: String { rawValue }
    }

    /// Dove porta la pila: una conversazione, o la bozza di una che nascerà
    /// al primo messaggio.
    enum Meta: Hashable {
        case conversazione(String)
        case bozza(Destinatario)
    }

    private var io: Io? { elenco.io }

    /// Le conversazioni da elencare: quelle a due senza nemmeno un messaggio
    /// non si mostrano, come in ogni chat. Si ritrovano scegliendo la persona.
    private var elencate: [Conversazione] {
        elenco.conversazioni.filter { $0.gruppo || $0.ultimoMessaggioIl != nil || $0.nonLetti > 0 }
    }

    private var trovate: [Conversazione] {
        let cercato = cerca.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cercato.isEmpty else { return elencate }
        return elencate.filter { c in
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

    /// Su uno schermo largo l'elenco e la conversazione stanno accanto.
    @Environment(\.horizontalSizeClass) private var larghezza
    private var largo: Bool { larghezza == .regular }

    var body: some View {
        HStack(spacing: 0) {
            if largo {
                NavigationStack { colonnaElenco }
                    .frame(width: Largo.elencoChat)
                Divider().overlay(Tema.bordo).ignoresSafeArea()
                NavigationStack(path: $percorso) {
                    Avviso(titolo: Frasi.t("app_messaggi.scegli"), testo: "")
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                        .background(Tema.sfondo)
                        .navigationDestination(for: Meta.self) { meta in
                            // Dietro non c'è niente a cui tornare: l'elenco è
                            // qui accanto.
                            pagina(meta).navigationBarBackButtonHidden()
                        }
                        // Profili e post, aperti dal titolo di una conversazione.
                        .destinazioniEstia()
                }
            } else {
                NavigationStack(path: $percorso) {
                    colonnaElenco
                        .navigationDestination(for: Meta.self) { pagina($0) }
                        .destinazioniEstia()
                }
            }
        }
        .background(Tema.sfondo)
    }

    @ViewBuilder
    private func pagina(_ meta: Meta) -> some View {
        switch meta {
        case let .conversazione(id):
            if let c = elenco.conversazioni.first(where: { $0.id == id }) {
                SchermataConversazione(
                    conversazione: c,
                    io: io,
                    primo: primi[id],
                    cambiata: { await elenco.carica() },
                    uscita: { esce(da: c.id) },
                    primoMandato: { primi[id] = nil }
                )
                // Ogni conversazione è una pagina nuova, col suo stato.
                .id(id)
            }
        case let .bozza(destinatario):
            BozzaConversazione(destinatario: destinatario) { creata, testo in
                elenco.aggiungi(creata)
                primi[creata.id] = testo
                apriPagina(creata.id)
            }
        }
    }

    private var colonnaElenco: some View {
        Group {
            if let io, !io.approvato {
                // Finché aspetta il sì non c'è niente da elencare: si dice
                // perché, si mostra il codice, e dove andare a dirlo.
                ScrollView {
                    AttesaDelSi(codice: io.codice, ricontrolla: { await elenco.carica() })
                        .padding(20)
                        .background(Tema.superficie2, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
                        .padding(16)
                }
            } else if elencate.isEmpty {
                vuoto
            } else {
                lista
            }
        }
        .background(Tema.sfondo)
        .navigationTitle(titolo)
        .toolbarTitleDisplayMode(.large)
        .toolbar {
            // Scrivere a qualcuno comincia dal pulsante in basso a
            // destra; qui resta il gruppo.
            if io?.approvato == true {
                ToolbarItem(placement: .primaryAction) {
                    Button { foglio = .gruppo } label: {
                        Image(systemName: "person.2.badge.plus")
                    }
                    .accessibilityLabel(Frasi.t("gruppi.nuovo.voce"))
                }
            }
        }
        .sheet(item: $foglio) { quale in
            switch quale {
            case .nuovo:
                NuovoMessaggio(
                    io: io,
                    conversazioni: elenco.conversazioni,
                    scegli: { scegli($0) },
                    nuovoGruppo: { foglio = .gruppo }
                )
            case .gruppo:
                NuovoGruppo(io: io) { creato in apri(creato) }
            }
        }
        // Il pulsante tondo in basso a destra, che qui comincia una conversazione.
        .onChange(of: sociale.nuovaChat) { _, _ in
            percorso = NavigationPath()
            if io?.approvato == true { foglio = .nuovo }
        }
        // Da un profilo: aspetta che l'elenco si sappia, o si aprirebbe la
        // bozza di una conversazione che c'è già.
        .onChange(of: sociale.scriviA, initial: true) { _, _ in scriviDalProfilo() }
        .onChange(of: elenco.io?.id) { _, _ in scriviDalProfilo() }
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
            if adesso.isEmpty {
                scelta = nil
                Task { await elenco.carica() }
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
                Button { foglio = .nuovo } label: {
                    Text(Frasi.t("app_nuovo.scrivi"))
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
                // Un pulsante e non un collegamento: niente freccia a destra,
                // che è il segno delle impostazioni, non delle chat.
                Button { apriPagina(c.id) } label: {
                    RigaConversazione(conversazione: c, io: io, foto: fotoDi(c), casaAltrove: casaDi(c))
                }
                .accessibilityAddTraits(largo && scelta == c.id ? .isSelected : [])
                .listRowBackground(largo && scelta == c.id ? Tema.superficie2 : Tema.sfondo)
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

    private func apriPagina(_ id: String) {
        scelta = id
        percorso = NavigationPath([Meta.conversazione(id)])
    }

    private func apri(_ creata: Conversazione) {
        foglio = nil
        elenco.aggiungi(creata)
        apriPagina(creata.id)
    }

    /// La foto dell'altra persona, se abita la tua Casa (di chi abita altrove
    /// la foto non arriva ancora).
    private func fotoDi(_ c: Conversazione) -> String? {
        guard let altro = altroMembro(c, io: io), altro.casa == io?.casa else { return nil }
        return persone.persone.first { $0.username == altro.username }?.avatarId
    }

    /// Il nome della Casa dell'altra persona, se non è la tua.
    private func casaDi(_ c: Conversazione) -> String? {
        guard let altro = altroMembro(c, io: io), altro.casa != io?.casa else { return nil }
        return elenco.nomeCasa(altro.casa)
    }

    /// Si è scelta una persona: la conversazione che c'è già, o una bozza.
    private func scegli(_ d: Destinatario) {
        foglio = nil
        if let c = d.conversazione(fra: elenco.conversazioni, io: io) {
            apriPagina(c.id)
        } else {
            scelta = nil
            percorso = NavigationPath([Meta.bozza(d)])
        }
    }

    private func scriviDalProfilo() {
        guard let chi = sociale.scriviA, let io else { return }
        sociale.scriviA = nil
        if io.approvato { scegli(chi) }
    }

    /// Si è usciti da un gruppo: si torna all'elenco, dove non c'è più.
    private func esce(da id: String) {
        percorso = NavigationPath()
        elenco.togli(id)
    }
}

/// Il pulsante largo dell'invito a cominciare: vetro tinto su iOS 26.
private struct PulsanteLargo: ViewModifier {
    func body(content: Content) -> some View {
        if #available(iOS 26, *) {
            content
                .buttonStyle(.glassProminent)
                .tint(Tema.testo)
                .foregroundStyle(Tema.sfondo)
        } else {
            content
                .buttonStyle(.borderedProminent)
                .tint(Tema.testo)
                .foregroundStyle(Tema.sfondo)
        }
    }
}

/// Una riga dell'elenco: avatar, nome, ora; sotto l'ultima riga e i non letti.
private struct RigaConversazione: View {
    let conversazione: Conversazione
    let io: Io?
    let foto: String?
    /// Il nome della Casa dell'altra persona, quando non è la tua.
    let casaAltrove: String?

    private var chiave: String {
        guard let altro = altroMembro(conversazione, io: io) else { return conversazione.id }
        return chiaveColore(username: altro.username, casa: altro.casa, io: io)
    }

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
            Avatar(nome: nome, chiave: chiave, lato: 52, foto: foto)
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
                        .layoutPriority(1)
                    if let casaAltrove {
                        TargaCasa(nome: casaAltrove)
                    }
                    Spacer(minLength: 4)
                    if let spunte {
                        Spunte(stato: spunte)
                            .font(Tema.corpo(.caption))
                    }
                    if let quando {
                        Text(Quando.breve(quando))
                            .font(Tema.corpo(.footnote, peso: nonLetti > 0 ? .semibold : .regular))
                            .foregroundStyle(nonLetti > 0 ? Tema.testo : Tema.testoTenue)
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
                            .foregroundStyle(.white)
                            .padding(.horizontal, 7)
                            .frame(minWidth: 22, minHeight: 22)
                            .background(Tema.rosso, in: Capsule())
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
