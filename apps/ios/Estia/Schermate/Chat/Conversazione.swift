// Una conversazione aperta: la cronologia, e sotto il campo per scrivere.
//
// I messaggi non si vanno più a cercare ogni dieci secondi: l'`Ascolto`
// dice quando questa conversazione è cambiata, e solo allora si fa un giro
// (`aggiorna`). Un giro alla volta: se ne arriva un altro mentre il primo
// lavora, se ne fa esattamente uno dopo.
//
// Ciò che si scrive compare subito, con l'orologio; diventa una spunta
// quando è nell'archivio della propria casa, due quando qualcuno della casa
// l'ha letto. Se non parte resta lì, con il punto esclamativo, e il testo non
// si perde.

import SwiftUI

/// Lo stato di una conversazione aperta: la cronologia, ciò che sta
/// partendo, fin dove hanno letto gli altri, e i segni di lettura propri.
@MainActor
final class StatoConversazione: ObservableObject {
    /// Un messaggio che parte da questo telefono e non è ancora
    /// nell'archivio.
    struct InUscita: Identifiable, Equatable {
        enum Fase: Equatable { case attesa, invio, fallito }

        let id: String
        let testo: String
        let risponde: String?
        let creatoIl: String
        let mittente: String?
        var fase: Fase

        /// Com'è da mostrare: una nuvoletta come le altre.
        var messaggio: Messaggio {
            Messaggio(
                id: id,
                creatoIl: creatoIl,
                mittente: mittente,
                mio: true,
                stato: .letto,
                testo: testo,
                attestato: true,
                risponde: risponde,
                evento: nil
            )
        }
    }

    let id: String
    private weak var casa: Casa?

    @Published private(set) var messaggi: [Messaggio] = []
    @Published private(set) var inUscita: [InUscita] = []
    @Published private(set) var apertura: Apertura?
    @Published private(set) var senzaCronologia = false
    @Published private(set) var estranei: [String] = []
    /// Gli id di chi va fatto rientrare: chi amministra la sua Casa gli ha
    /// riaperto l'account, e il suo dispositivo nuovo non rientra da sé
    /// (ADR 0054 §4).
    @Published private(set) var daRiaccogliere: [String] = []
    /// Questo dispositivo aspetta ancora il sì: non crea e non rientra.
    @Published private(set) var aspettaIlSi = false
    @Published var errore: String?
    /// La conversazione non si è aperta: perché, detto per chi legge. Un giro
    /// riuscito lo toglie.
    @Published private(set) var nonParte: String?
    /// Fin dove hanno letto gli altri di questa casa.
    @Published private(set) var lettaFinoA: String?
    /// Il segno per la pagina più vecchia, se ce n'è una.
    @Published private(set) var prima: String?
    @Published private(set) var caricaPrimaInCorso = false
    /// Il primo caricamento è finito (bene o male).
    @Published private(set) var pronta = false
    /// Il primo messaggio non letto all'apertura: lì va la riga dei non letti.
    @Published private(set) var nonLettiDa: String?
    /// Messaggi arrivati mentre si guardava più su.
    @Published var arrivatiSotto = 0
    @Published var risponde: Messaggio?

    /// La cronologia è in fondo: chi arriva si vede, e non si conta.
    var inFondo = true
    /// Sale quando arriva qualcosa mentre si guardava in fondo. Lo si decide
    /// qui, prima che la cronologia si allunghi: un attimo dopo la pagina non
    /// risulta più in fondo.
    @Published private(set) var daSeguire = 0
    /// La conversazione è sullo schermo e l'app in primo piano: solo così
    /// si segna letto.
    var attiva = false {
        didSet { if attiva { valutaLettura() } }
    }

    private var ultimaPagina: Set<String> = []
    private var pagineVecchie = 0
    private var giroInCorso = false
    private var unAltroGiro = false
    private var spedisce = false
    /// I messaggi degli altri sullo schermo, con la loro ora.
    private var visibili: [String: String] = [:]
    private var segnata: String?
    private var daSegnare: String?
    private var segno: Task<Void, Never>?

    init(id: String, lettaFinoA: String?) {
        self.id = id
        self.lettaFinoA = lettaFinoA
    }

    /// Non si scrive, per ora: si ricontrolla con calma da sé.
    var bloccata: Bool {
        aspettaIlSi || apertura != .pronta || senzaCronologia || !estranei.isEmpty
    }

    // MARK: l'apertura e i giri

    /// Un altro tentativo, dopo che non si era aperta.
    func riprova(casa: Casa) async {
        pronta = false
        nonParte = nil
        await avvia(casa: casa, nonLetti: 0)
    }

    func avvia(casa: Casa, nonLetti: UInt32) async {
        guard !pronta else { return }
        self.casa = casa
        #if DEBUG
        if Demo.attiva {
            messaggi = Demo.messaggi(id)
            apertura = .pronta
            nonLettiDa = primoNonLetto(nonLetti)
            pronta = true
            return
        }
        #endif
        // Una Casa che non risponde non lascia la chat ferma su «Apro la
        // conversazione…»: dopo un po' lo si dice. Se poi la risposta arriva,
        // la chat si apre lo stesso.
        let sentinella = Task { [weak self] in
            try? await Task.sleep(for: .seconds(25))
            guard let self, !Task.isCancelled, !self.pronta else { return }
            self.nonParte = Frasi.t("app_chat.non_risponde")
            self.pronta = true
        }
        defer { sentinella.cancel() }
        do {
            let sessioni = try await casa.sessioniPronte()
            apertura = try await sessioni.apriConversazione(conversazione: id)
            nonParte = nil
            aspettaIlSi = false
            if apertura == .pronta {
                let pagina = try await sessioni.cronologia(conversazione: id, prima: nil)
                messaggi = pagina.messaggi
                prima = pagina.prima
                ultimaPagina = Set(pagina.messaggi.map(\.id))
                nonLettiDa = primoNonLetto(nonLetti)
            }
        } catch ErroreNucleo.DispositivoInAttesa {
            // Non è un guasto: la mossa è su un altro dispositivo, e si dice.
            aspettaIlSi = true
        } catch {
            nonParte = spiegaErroreChat(error)
        }
        pronta = true
        // Un giro subito: applica gli handshake arretrati e porta fin dove
        // hanno letto gli altri.
        richiediGiro()
    }

    private func primoNonLetto(_ nonLetti: UInt32) -> String? {
        guard nonLetti > 0 else { return nil }
        let altrui = messaggi.filter { !$0.mio && $0.evento == nil }
        guard !altrui.isEmpty else { return nil }
        let n = min(Int(nonLetti), altrui.count)
        return altrui[altrui.count - n].id
    }

    /// Un giro, adesso o subito dopo quello in corso. Mai due insieme, e
    /// mai più di uno in attesa.
    func richiediGiro() {
        guard pronta else { return }
        if giroInCorso {
            unAltroGiro = true
            return
        }
        giroInCorso = true
        Task { [weak self] in
            guard let self else { return }
            repeat {
                self.unAltroGiro = false
                await self.giro()
            } while self.unAltroGiro
            self.giroInCorso = false
        }
    }

    /// Fa rientrare chi è stato riaperto: con un invito, come la prima volta.
    func faiRientrare(_ membroId: String, nome: String) async {
        guard let casa, let sessioni = try? await casa.sessioniPronte() else { return }
        do {
            try await sessioni.faiEntrare(conversazione: id, membroId: membroId)
            daRiaccogliere.removeAll { $0 == membroId }
        } catch {
            errore = Frasi.t("gruppi.entra.errore", ["nome": nome])
        }
        await giro()
    }

    private func giro() async {
        guard let casa, let sessioni = try? await casa.sessioniPronte() else { return }
        let a: Aggiornamento
        do {
            a = try await sessioni.aggiorna(conversazione: id)
        } catch ErroreNucleo.DispositivoInAttesa {
            aspettaIlSi = true
            return
        } catch {
            return
        }
        aspettaIlSi = false
        nonParte = nil
        apertura = a.apertura
        senzaCronologia = a.senzaCronologia
        estranei = a.estranei
        daRiaccogliere = a.daRiaccogliere
        if let letta = a.lettaFinoA, letta > (lettaFinoA ?? "") { lettaFinoA = letta }
        guard a.apertura == .pronta else { return }
        if pagineVecchie == 0 { prima = a.prima }

        // Il giro porta solo ciò che il nucleo non aveva già consegnato: se
        // l'apertura non aveva letto la pagina (o un giro in sottofondo
        // dell'elenco l'ha già vista), la si chiede intera.
        var mancanti: [Messaggio] = []
        let noti = Set(messaggi.map(\.id)).union(a.nuovi.map(\.id))
        if a.pagina.contains(where: { !noti.contains($0) }),
           let pagina = try? await sessioni.cronologia(conversazione: id, prima: nil) {
            mancanti = pagina.messaggi
        }

        // Da qui niente più attese: si fonde sullo stato di adesso, che un
        // invio può aver cambiato nel frattempo.
        var perId = Dictionary(messaggi.map { ($0.id, $0) }, uniquingKeysWith: { _, ultimo in ultimo })
        for m in mancanti where perId[m.id] == nil { perId[m.id] = m }
        for m in a.nuovi { perId[m.id] = m }
        // Ciò che era nell'ultima pagina e non c'è più l'ha ritirato chi
        // l'aveva scritto. Solo dentro la finestra che la pagina nuova copre:
        // un messaggio scivolato fuori dalla pagina perché ne sono arrivati
        // altri non è ritirato.
        let inPagina = Set(a.pagina)
        let soglia = a.pagina.compactMap { perId[$0]?.creatoIl }.min()
        let ritirati = ultimaPagina.subtracting(inPagina).filter { ritirato in
            guard let soglia else { return true }
            guard let m = perId[ritirato] else { return false }
            return m.creatoIl >= soglia
        }
        for ritirato in ritirati { perId[ritirato] = nil }

        let giaNoti = Set(messaggi.map(\.id))
        let ordinati = perId.values.sorted { ($0.creatoIl, $0.id) < ($1.creatoIl, $1.id) }
        let arrivati = ordinati.filter { !giaNoti.contains($0.id) && !$0.mio }.count
        let siSegue = inFondo && ordinati.last?.id != messaggi.last?.id
        withAnimation(.snappy) { messaggi = ordinati }
        ultimaPagina = inPagina
        if siSegue {
            daSeguire += 1
        } else if !inFondo {
            arrivatiSotto += arrivati
        }
        if let citato = risponde, ritirati.contains(citato.id) { risponde = nil }
    }

    /// La pagina più vecchia. `true` se ha portato qualcosa.
    func caricaPrima() async -> Bool {
        guard let segno = prima, !caricaPrimaInCorso, let casa else { return false }
        caricaPrimaInCorso = true
        defer { caricaPrimaInCorso = false }
        guard let sessioni = try? await casa.sessioniPronte(),
              let pagina = try? await sessioni.cronologia(conversazione: id, prima: segno)
        else { return false }
        let noti = Set(messaggi.map(\.id))
        let vecchi = pagina.messaggi.filter { !noti.contains($0.id) }
        messaggi = vecchi + messaggi
        prima = pagina.prima
        pagineVecchie += 1
        return !vecchi.isEmpty
    }

    // MARK: lo scrivere

    func invia(_ testo: String, risponde: String?, mittente: String?) {
        inUscita.append(InUscita(
            id: "locale-\(UUID().uuidString)",
            testo: testo,
            risponde: risponde,
            creatoIl: Quando.adesso(),
            mittente: mittente,
            fase: .attesa
        ))
        spedisci()
    }

    func riprova(_ id: String) {
        guard let i = inUscita.firstIndex(where: { $0.id == id }) else { return }
        inUscita[i].fase = .attesa
        spedisci()
    }

    func scarta(_ id: String) {
        withAnimation(.snappy) { inUscita.removeAll { $0.id == id } }
    }

    /// Uno alla volta, nell'ordine in cui sono stati scritti.
    private func spedisci() {
        guard !spedisce else { return }
        spedisce = true
        Task { [weak self] in
            guard let self else { return }
            while let i = self.inUscita.firstIndex(where: { $0.fase == .attesa }) {
                self.inUscita[i].fase = .invio
                let voce = self.inUscita[i]
                do {
                    guard let casa = self.casa else { throw ErroreCasa.irraggiungibile }
                    let sessioni = try await casa.sessioniPronte()
                    let mandato = try await sessioni.invia(
                        conversazione: self.id,
                        testo: voce.testo,
                        risponde: voce.risponde
                    )
                    self.inUscita.removeAll { $0.id == voce.id }
                    self.messaggi.removeAll { $0.id == mandato.id }
                    self.messaggi.append(mandato)
                    self.messaggi.sort { ($0.creatoIl, $0.id) < ($1.creatoIl, $1.id) }
                } catch {
                    if let j = self.inUscita.firstIndex(where: { $0.id == voce.id }) {
                        self.inUscita[j].fase = .fallito
                    }
                    // Può essere cambiato chi c'è, o la cronologia: il giro lo dice.
                    self.richiediGiro()
                }
            }
            self.spedisce = false
        }
    }

    /// Il ritiro: la voce esce dall'archivio della propria casa, e da qui.
    func ritira(_ m: Messaggio) async {
        errore = nil
        do {
            guard let casa else { throw ErroreCasa.irraggiungibile }
            try await casa.sessioniPronte().ritira(conversazione: id, messaggio: m.id)
            withAnimation(.snappy) {
                messaggi.removeAll { $0.id == m.id }
                if risponde?.id == m.id { risponde = nil }
            }
            ultimaPagina.remove(m.id)
        } catch {
            errore = Frasi.t("app_messaggi.ritira.errore")
        }
    }

    // MARK: il segno di lettura

    /// Un messaggio di un altro entra o esce dallo schermo.
    func visibile(_ m: Messaggio, _ si: Bool) {
        if si {
            visibili[m.id] = m.creatoIl
            valutaLettura()
        } else {
            visibili[m.id] = nil
        }
    }

    /// Si segna letto fino al più recente dei messaggi degli altri sullo
    /// schermo, se è più avanti dell'ultimo segno, dopo un attimo di calma.
    private func valutaLettura() {
        guard attiva, let fino = visibili.values.max(), fino > (segnata ?? "") else { return }
        daSegnare = fino
        segno?.cancel()
        segno = Task { [weak self] in
            try? await Task.sleep(for: .milliseconds(400))
            guard !Task.isCancelled else { return }
            await self?.segnaOra()
        }
    }

    private func segnaOra() async {
        guard attiva, let fino = daSegnare, fino > (segnata ?? ""), let casa,
              let sessioni = try? await casa.sessioniPronte()
        else { return }
        do {
            try await sessioni.segnaLetta(conversazione: id, finoA: fino)
            if fino > (segnata ?? "") { segnata = fino }
        } catch {
            // Si riprova al prossimo messaggio che entra sullo schermo.
        }
    }
}

/// Una riga della cronologia: un giorno, la riga dei non letti, un messaggio.
private enum Riga: Identifiable {
    case giorno(id: String, testo: String)
    case nonLetti
    case voce(Voce)

    var id: String {
        switch self {
        case let .giorno(id, _): id
        case .nonLetti: SchermataConversazione.idNonLetti
        case let .voce(voce): voce.id
        }
    }
}

/// Dove stanno i messaggi sullo schermo mentre se ne caricano di più vecchi:
/// serve a rimetterli lì quando sopra ne compaiono altri. Una classe, perché
/// scorrere non ridisegni niente.
private final class Posti {
    var primo: String?
    var righe: [String: CGRect] = [:]
    /// Quanto è alta la parte che si legge, fra la barra e il campo.
    var alto: CGFloat = 0

    /// Il messaggio più in mezzo allo schermo, e l'ancora che lo tiene lì.
    var fermo: (id: String, ancora: UnitPoint)? {
        let mezzo = alto / 2
        guard let (id, r) = righe.min(by: { abs($0.value.midY - mezzo) < abs($1.value.midY - mezzo) }),
              alto - r.height > 1 else { return nil }
        return (id, UnitPoint(x: 0.5, y: r.minY / (alto - r.height)))
    }
}

struct SchermataConversazione: View {
    @EnvironmentObject private var casa: Casa
    @EnvironmentObject private var ascolto: Ascolto
    @EnvironmentObject private var elenco: ElencoChat
    @Environment(\.scenePhase) private var faseDellaScena
    let conversazione: Conversazione
    let io: Io?
    /// Il primo messaggio, scritto nella bozza prima che la conversazione
    /// esistesse: parte appena è aperta, o resta nel campo se non si può.
    let primo: String?
    /// Chi c'è è cambiato: l'elenco si ricarica.
    let cambiata: () async -> Void
    /// Questa persona è uscita dal gruppo.
    let uscita: () -> Void
    /// Il primo messaggio è partito, o è tornato nel campo.
    let primoMandato: () -> Void

    @StateObject private var modello: StatoConversazione
    @State private var testo = ""
    @State private var daRitirare: Messaggio?
    @State private var info = false
    @State private var inFondo = true
    /// Mentre arriva una pagina più vecchia la cronologia si tiene ferma dal
    /// fondo, così ciò che si stava guardando non salta.
    @State private var tieniIlFondo = false
    /// Mentre si apre sui non letti niente tira verso il fondo: se no la
    /// pagina ci torna, e il separatore resta fuori vista.
    @State private var versoNonLetti: Bool
    /// La pagina è già dove deve aprirsi: da qui in poi, arrivando in cima, si
    /// caricano i messaggi più vecchi.
    @State private var aperta = false
    @State private var inCima = false
    @State private var posti = Posti()
    @State private var evidenziato: String?
    @State private var inviati = 0
    @FocusState private var scrivendo: Bool

    static let idFondo = "fondo"
    static let idNonLetti = "non-letti"

    init(
        conversazione: Conversazione,
        io: Io?,
        primo: String? = nil,
        cambiata: @escaping () async -> Void,
        uscita: @escaping () -> Void,
        primoMandato: @escaping () -> Void = {}
    ) {
        self.conversazione = conversazione
        self.io = io
        self.primo = primo
        self.cambiata = cambiata
        self.uscita = uscita
        self.primoMandato = primoMandato
        _versoNonLetti = State(initialValue: conversazione.nonLetti > 0)
        _modello = StateObject(wrappedValue: StatoConversazione(
            id: conversazione.id,
            lettaFinoA: conversazione.lettaFinoA
        ))
    }

    private var nome: String { nomeConversazione(conversazione, io: io) }

    private var altro: String {
        conversazione.membri.first { $0.id != io?.id }.map(nomeDellaPersona) ?? Frasi.t("messaggi.questa_persona")
    }

    /// Come questa persona firma i propri messaggi: `username@casa`.
    private var ioMembro: String? {
        io.map { "\($0.username)@\($0.casa)" }
    }

    /// Perché non si può scrivere, se non si può.
    private var blocco: (titolo: String, testo: String)? {
        let nome = ["nome": altro]
        if modello.aspettaIlSi {
            return (
                Frasi.t("chat.dispositivo_in_attesa.titolo"),
                Frasi.t("chat.dispositivo_in_attesa.testo") + "\n\n" + Frasi.t("chat.dispositivo_in_attesa.cosa_fare")
            )
        }
        if conversazione.congelata {
            return (
                Frasi.t("chat.congelato.titolo"),
                Frasi.t("chat.congelato.testo") + "\n\n" + Frasi.t("chat.congelato.cosa_fare")
            )
        }
        switch modello.apertura {
        case .none: return nil
        case .tolto: return (Frasi.t("chat.tolto.titolo"), Frasi.t("chat.tolto.testo"))
        case .inAttesa:
            return conversazione.gruppo
                ? (Frasi.t("chat.gruppo_in_attesa.titolo"), Frasi.t("chat.gruppo_in_attesa.testo", nome))
                : (Frasi.t("chat.in_attesa.titolo"), Frasi.t("chat.in_attesa.testo", nome))
        case .pronta:
            if modello.senzaCronologia {
                return (Frasi.t("chat.cronologia.titolo"), Frasi.t("chat.cronologia.testo", nome))
            }
            if !modello.estranei.isEmpty {
                let nomi = ["nomi": modello.estranei.joined(separator: ", ")]
                return (Frasi.t("chat.estranei.titolo"), Frasi.t("chat.estranei.testo", nomi))
            }
            return nil
        }
    }

    private var spento: Bool { blocco != nil || modello.apertura != .pronta }

    /// Che cosa dice il campo di scrittura: «Messaggio», o perché è spento.
    private var segnaposto: String {
        let nome = ["nome": altro]
        if modello.aspettaIlSi { return Frasi.t("chat.dispositivo_in_attesa.segnaposto") }
        if modello.nonParte != nil { return Frasi.t("app_chat.non_parte.segnaposto") }
        if conversazione.congelata { return Frasi.t("chat.congelato.segnaposto") }
        switch modello.apertura {
        case .tolto: return Frasi.t("chat.tolto.segnaposto")
        case .inAttesa:
            return conversazione.gruppo
                ? Frasi.t("chat.gruppo_in_attesa.segnaposto", nome)
                : Frasi.t("chat.in_attesa.segnaposto", nome)
        case .pronta:
            if modello.senzaCronologia { return Frasi.t("chat.cronologia.segnaposto", nome) }
            if !modello.estranei.isEmpty { return Frasi.t("chat.estranei.segnaposto") }
            return Frasi.t("app_chat.scrivi")
        case .none:
            return Frasi.t("app_chat.scrivi")
        }
    }

    /// Sotto il nome: «In collegamento…» mentre l'attesa lunga non riesce,
    /// altrimenti quanti sono in un gruppo, o chi è l'altra persona.
    private var sottotitolo: String? {
        if !ascolto.collegato { return Frasi.t("app_chat.collegamento") }
        if conversazione.gruppo {
            return Frasi.t("app_chat.membri", ["n": "\(conversazione.membri.count)"])
        }
        guard let altro = conversazione.membri.first(where: { $0.id != io?.id }) else { return nil }
        // Chi abita altrove porta anche il nome della sua Casa.
        if altro.casa != io?.casa { return "@\(altro.username) · \(elenco.nomeCasa(altro.casa))" }
        return "@\(altro.username)"
    }

    private var puoAprireInfo: Bool { conversazione.gruppo && modello.apertura != .tolto }

    /// Nelle conversazioni a due il titolo porta al profilo dell'altra persona.
    private var profiloDellAltro: RiferimentoPersona? {
        guard let altro = altroMembro(conversazione, io: io) else { return nil }
        return RiferimentoPersona(username: altro.username, instanceKey: altro.casa == io?.casa ? nil : altro.casa)
    }

    var body: some View {
        ScrollViewReader { lettore in
            ScrollView {
                LazyVStack(spacing: 2) {
                    testata(lettore)
                    ForEach(righe()) { riga in
                        vista(di: riga, lettore: lettore)
                    }
                    Color.clear
                        .frame(height: 1)
                        .id(Self.idFondo)
                }
                .padding(.horizontal, 10)
                .padding(.top, 8)
                .padding(.bottom, 4)
                .colonna()
            }
            .defaultScrollAnchor(versoNonLetti ? UnitPoint.top : UnitPoint.bottom, for: .initialOffset)
            .defaultScrollAnchor(
                !versoNonLetti && (inFondo || tieniIlFondo) ? UnitPoint.bottom : UnitPoint.top, for: .sizeChanges
            )
            .scrollDismissesKeyboard(.interactively)
            .modifier(BordoNettoInAlto())
            .onScrollGeometryChange(for: Bool.self) { g in
                // `visibleRect` arriva anche sotto la barra e sotto il campo;
                // `containerSize` esclude già tutti e due.
                g.visibleRect.maxY - g.contentInsets.bottom >= g.contentSize.height - 80
            } action: { _, adesso in
                inFondo = adesso
                modello.inFondo = adesso
                if adesso { modello.arrivatiSotto = 0 }
            }
            // Il campo cresce mentre si scrive: chi è in fondo ci resta.
            .onScrollGeometryChange(for: CGFloat.self) { $0.contentInsets.bottom } action: { prima, adesso in
                guard adesso > prima, scrivendo, inFondo else { return }
                lettore.scrollTo(Self.idFondo, anchor: .bottom)
            }
            .overlay(alignment: .bottomTrailing) { pulsanteInFondo(lettore) }
            .animation(.snappy, value: inFondo)
            // Chi arriva si vede solo se si stava già guardando in fondo; ciò
            // che si scrive si vede sempre.
            .onChange(of: modello.daSeguire) { _, _ in
                Task {
                    // Il tempo di disporre la riga nuova.
                    try? await Task.sleep(for: .milliseconds(50))
                    withAnimation(.snappy) { lettore.scrollTo(Self.idFondo, anchor: .bottom) }
                }
            }
            .onScrollGeometryChange(for: Bool.self) { g in
                g.contentOffset.y + g.contentInsets.top <= 60
            } action: { _, adesso in
                inCima = adesso
                if adesso { caricaPrima(lettore) }
            }
            .onScrollGeometryChange(for: CGFloat.self) { $0.containerSize.height } action: { _, adesso in
                posti.alto = adesso
            }
            // Nello stesso aggiornamento in cui compaiono: un attimo dopo si
            // vedrebbe lampeggiare la cima.
            .onChange(of: modello.messaggi.first?.id) { _, _ in
                guard tieniIlFondo, let fermo = posti.fermo else { return }
                lettore.scrollTo(fermo.id, anchor: fermo.ancora)
            }
            .onChange(of: aperta) { _, _ in
                if inCima { caricaPrima(lettore) }
            }
            .onChange(of: modello.inUscita.count) { prima, adesso in
                guard adesso > prima else { return }
                withAnimation(.snappy) { lettore.scrollTo(Self.idFondo, anchor: .bottom) }
            }
            .onChange(of: scrivendo) { _, si in
                guard si, inFondo else { return }
                Task {
                    try? await Task.sleep(for: .milliseconds(350))
                    withAnimation(.snappy) { lettore.scrollTo(Self.idFondo, anchor: .bottom) }
                }
            }
            .task { await avvio(lettore) }
        }
        .background(Tema.sfondo)
        .safeAreaInset(edge: .bottom, spacing: 0) { campo.colonna() }
        .navigationTitle(nome)
        .navigationBarTitleDisplayMode(.inline)
        .senzaBarraSotto()
        .toolbar { testataDellaBarra }
        .sheet(isPresented: $info) {
            InfoGruppo(
                conversazione: conversazione,
                io: io,
                cambiata: cambiata,
                uscita: {
                    info = false
                    uscita()
                }
            )
        }
        .confirmationDialog(
            Frasi.t("app_messaggi.ritira.titolo"),
            isPresented: Binding(get: { daRitirare != nil }, set: { if !$0 { daRitirare = nil } }),
            titleVisibility: .visible,
            presenting: daRitirare
        ) { m in
            Button(Frasi.t("app_messaggi.ritira"), role: .destructive) {
                Task { await modello.ritira(m) }
            }
            Button(Frasi.t("comune.annulla"), role: .cancel) {}
        } message: { _ in
            Text(Frasi.t("app_messaggi.ritira.testo"))
        }
        .onReceive(ascolto.cambi) { cambio in
            if cambio.tocca(conversazione.id) { modello.richiediGiro() }
        }
        .onAppear {
            elenco.aperta = conversazione.id
            modello.attiva = faseDellaScena == .active
        }
        .onDisappear {
            if elenco.aperta == conversazione.id { elenco.aperta = nil }
            modello.attiva = false
        }
        .onChange(of: faseDellaScena) { _, fase in
            modello.attiva = fase == .active
        }
        .sensoryFeedback(.impact(weight: .light), trigger: inviati)
    }

    // MARK: la barra in alto

    @ToolbarContentBuilder private var testataDellaBarra: some ToolbarContent {
        ToolbarItem(placement: .principal) {
            if puoAprireInfo {
                Button { info = true } label: { titolo }
                    .buttonStyle(.plain)
                    .accessibilityHint(Frasi.t("gruppi.membri.voce"))
            } else if let profiloDellAltro {
                NavigationLink(value: profiloDellAltro) { titolo }
                    .buttonStyle(.plain)
                    .accessibilityHint(Frasi.t("messaggi.vedi_profilo"))
            } else {
                titolo
            }
        }
        if let profiloDellAltro, let altro = altroMembro(conversazione, io: io) {
            ToolbarItem(placement: .topBarTrailing) {
                NavigationLink(value: profiloDellAltro) {
                    Avatar(nome: nome, chiave: chiaveColore(username: altro.username, casa: altro.casa, io: io), lato: 32)
                }
                .accessibilityLabel(Frasi.t("messaggi.vedi_profilo"))
            }
        }
        if puoAprireInfo {
            ToolbarItem(placement: .topBarTrailing) {
                Button { info = true } label: {
                    Avatar(nome: nome, chiave: conversazione.id, lato: 32)
                }
                .accessibilityLabel(Frasi.t("gruppi.membri.voce"))
            }
        }
    }

    private var titolo: some View {
        VStack(spacing: 1) {
            Text(nome)
                .font(Tema.titolo(17, relativo: .headline))
                .foregroundStyle(Tema.testo)
                .lineLimit(1)
            if let sottotitolo {
                HStack(spacing: 4) {
                    if !ascolto.collegato {
                        ProgressView()
                            .controlSize(.mini)
                    }
                    Text(sottotitolo)
                        .font(Tema.corpo(.caption))
                        .foregroundStyle(ascolto.collegato ? Tema.testoTenue : Tema.testoAccento)
                        .lineLimit(1)
                }
            }
        }
        .frame(maxWidth: 260)
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isHeader)
    }

    // MARK: la cronologia

    /// Sopra i messaggi: perché non si scrive, il caricamento, la pagina
    /// più vecchia.
    @ViewBuilder private func testata(_ lettore: ScrollViewProxy) -> some View {
        if let motivo = modello.nonParte {
            VStack(alignment: .leading, spacing: 10) {
                Riquadro(titolo: Frasi.t("app_chat.non_parte.titolo"), testo: motivo)
                Button(Frasi.t("sicurezza.riprova")) {
                    Task { await modello.riprova(casa: casa) }
                }
                .buttonStyle(PulsanteLargoTenue())
            }
            .padding(.bottom, 8)
        } else if let blocco {
            Riquadro(titolo: blocco.titolo, testo: blocco.testo)
                .padding(.bottom, 8)
        }
        ForEach(conversazione.membri.filter { modello.daRiaccogliere.contains($0.id) }, id: \.id) { persona in
            VStack(alignment: .leading, spacing: 10) {
                Text(Frasi.t("messaggi.riaccogli.avviso", ["nome": nomeDellaPersona(persona)]))
                    .font(Tema.corpo(.callout))
                    .foregroundStyle(Tema.testo)
                Button(Frasi.t("messaggi.riaccogli.fai_rientrare")) {
                    Task { await modello.faiRientrare(persona.id, nome: nomeDellaPersona(persona)) }
                }
                .buttonStyle(.bordered)
            }
            .padding(14)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Tema.superficie2, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            .padding(.bottom, 8)
        }
        if !modello.pronta {
            ProgressView(Frasi.t("messaggi.apro"))
                .font(Tema.corpo(.callout))
                .frame(maxWidth: .infinity)
                .padding(.top, 40)
        } else if modello.prima != nil, !modello.messaggi.isEmpty {
            ProgressView()
                .frame(maxWidth: .infinity)
                .padding(.vertical, 12)
        } else if modello.apertura == .pronta, !modello.messaggi.isEmpty {
            // In cima alla conversazione: chi può leggere questi messaggi.
            Text(Frasi.t("app_chat.cifrata"))
                .font(Tema.corpo(.footnote))
                .foregroundStyle(Tema.testoTenue)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 14)
                .padding(.vertical, 8)
                // È contenuto, non un comando: niente vetro, che scorrendo
                // sotto quello della barra si confonderebbe col nome.
                .background(Tema.superficie2, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                .padding(.horizontal, 24)
                .padding(.vertical, 8)
                .frame(maxWidth: .infinity)
        } else if modello.apertura == .pronta, modello.messaggi.isEmpty, modello.inUscita.isEmpty {
            Text(Frasi.t("messaggi.nessun_messaggio"))
                .font(Tema.corpo(.callout))
                .foregroundStyle(Tema.testoTenue)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 16)
                .padding(.vertical, 10)
                .modifier(Vetro(forma: RoundedRectangle(cornerRadius: 16, style: .continuous)))
                .padding(.top, 32)
        }
    }

    @ViewBuilder private func vista(di riga: Riga, lettore: ScrollViewProxy) -> some View {
        switch riga {
        case let .giorno(_, testo):
            SeparatoreDelGiorno(testo: testo)
                .id(riga.id)
        case .nonLetti:
            SeparatoreNonLetti()
                .id(riga.id)
        case let .voce(voce):
            let m = voce.messaggio
            Nuvoletta(
                voce: voce,
                gruppo: conversazione.gruppo,
                mittente: m.mio ? Frasi.t("messaggi.tu") : nomeDelMittente(m.mittente, in: conversazione),
                chiaveColore: m.mittente.map { chiaveColore(membro: $0, io: io) },
                evento: m.evento.map { testoEvento($0, di: m, in: conversazione) },
                puoRispondere: !spento,
                puoRitirare: m.mio && modello.apertura == .pronta && !conversazione.congelata,
                evidenziata: evidenziato == m.id,
                rispondi: {
                    withAnimation(.snappy) { modello.risponde = m }
                    scrivendo = true
                },
                ritira: { daRitirare = m },
                vaiA: { id in vaiA(id, lettore: lettore) },
                riprova: { modello.riprova(m.id) },
                scarta: { modello.scarta(m.id) }
            )
            .id(m.id)
            .onGeometryChange(for: CGRect?.self) { [tieniIlFondo] g in
                tieniIlFondo ? g.frame(in: .scrollView) : nil
            } action: { posto in
                guard let posto, modello.messaggi.first?.id == posti.primo else { return }
                posti.righe[m.id] = posto
            }
            .onScrollVisibilityChange(threshold: 0.5) { si in
                guard !m.mio, !voce.locale else { return }
                modello.visibile(m, si)
            }
        }
    }

    /// La cronologia come si mostra: i giorni, i non letti, e i messaggi
    /// raggruppati quando la stessa persona scrive di seguito.
    private func righe() -> [Riga] {
        struct Grezza {
            let messaggio: Messaggio
            let invio: StatoInvio?
            let locale: Bool
        }
        let letta = modello.lettaFinoA
        let archiviati = modello.messaggi.map { m -> Grezza in
            var invio: StatoInvio?
            if m.mio, m.evento == nil {
                // Fin dove hanno letto gli altri: le ore si confrontano come
                // stringhe ISO.
                if let letta, m.creatoIl <= letta { invio = .letto } else { invio = .inviato }
            }
            return Grezza(messaggio: m, invio: invio, locale: false)
        }
        let partenti = modello.inUscita.map { u -> Grezza in
            let invio: StatoInvio = u.fase == .fallito ? .fallito : .inCorso
            return Grezza(messaggio: u.messaggio, invio: invio, locale: true)
        }
        let tutti = archiviati + partenti
        let perId = Dictionary(modello.messaggi.map { ($0.id, $0) }, uniquingKeysWith: { primo, _ in primo })
        let calendario = Calendar.current

        var righe: [Riga] = []
        righe.reserveCapacity(tutti.count + 8)
        var giornoPrima: Date?
        for (i, grezza) in tutti.enumerated() {
            let m = grezza.messaggio
            let data = Quando.data(m.creatoIl) ?? .now
            let giorno = calendario.startOfDay(for: data)
            if giorno != giornoPrima {
                righe.append(.giorno(id: "giorno-\(Int(giorno.timeIntervalSince1970))", testo: Quando.giorno(data)))
                giornoPrima = giorno
            }
            if m.id == modello.nonLettiDa { righe.append(.nonLetti) }
            let precedente = i > 0 ? tutti[i - 1].messaggio : nil
            let successivo = i + 1 < tutti.count ? tutti[i + 1].messaggio : nil
            righe.append(.voce(Voce(
                messaggio: m,
                invio: grezza.invio,
                locale: grezza.locale,
                primo: !Self.diSeguito(precedente, m),
                ultimo: !Self.diSeguito(m, successivo),
                citazione: citazione(di: m, fra: perId)
            )))
        }
        return righe
    }

    /// Due messaggi della stessa persona, lo stesso giorno, a meno di cinque
    /// minuti: stanno nello stesso gruppo.
    private static func diSeguito(_ a: Messaggio?, _ b: Messaggio?) -> Bool {
        guard let a, let b, a.evento == nil, b.evento == nil, a.mio == b.mio,
              a.mio || a.mittente == b.mittente,
              let da = Quando.data(a.creatoIl), let db = Quando.data(b.creatoIl),
              Calendar.current.isDate(da, inSameDayAs: db),
              abs(db.timeIntervalSince(da)) < 5 * 60
        else { return false }
        return true
    }

    private func citazione(di m: Messaggio, fra perId: [String: Messaggio]) -> Citazione? {
        guard let id = m.risponde else { return nil }
        guard let citato = perId[id] else {
            return Citazione(id: id, autore: nil, testo: Frasi.t("app_messaggi.citato_assente"))
        }
        return Citazione(
            id: id,
            autore: citato.mio ? Frasi.t("messaggi.tu") : nomeDelMittente(citato.mittente, in: conversazione),
            testo: testoBreve(citato, in: conversazione, io: io)
        )
    }

    @ViewBuilder private func pulsanteInFondo(_ lettore: ScrollViewProxy) -> some View {
        if !inFondo {
            Button {
                withAnimation(.snappy) { lettore.scrollTo(Self.idFondo, anchor: .bottom) }
            } label: {
                Image(systemName: "chevron.down")
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundStyle(Tema.testo)
                    .frame(width: 44, height: 44)
            }
            .modifier(PulsanteDiVetro())
            .overlay(alignment: .top) {
                if modello.arrivatiSotto > 0 {
                    Text("\(modello.arrivatiSotto)")
                        .font(Tema.corpo(.caption, peso: .bold))
                        .monospacedDigit()
                        .foregroundStyle(Tema.sopraAccento)
                        .padding(.horizontal, 6)
                        .frame(minWidth: 22, minHeight: 22)
                        .background(Tema.accento, in: Capsule())
                        .offset(y: -12)
                        .accessibilityHidden(true)
                }
            }
            .accessibilityLabel(Frasi.t("app_chat.in_fondo"))
            .accessibilityValue(modello.arrivatiSotto > 0 ? "\(modello.arrivatiSotto)" : "")
            .padding(.trailing, 14)
            .padding(.bottom, 10)
            .transition(.scale(scale: 0.6).combined(with: .opacity))
        }
    }

    // MARK: il campo

    private var campo: some View {
        CampoDiScrittura(
            testo: $testo,
            scrivendo: $scrivendo,
            segnaposto: segnaposto,
            spento: spento,
            risposta: modello.risponde.map { citato in
                RispostaInCorso(
                    autore: citato.mio ? Frasi.t("messaggi.tu") : nomeDelMittente(citato.mittente, in: conversazione),
                    testo: testoBreve(citato, in: conversazione, io: io)
                )
            },
            errore: modello.errore,
            annullaRisposta: {
                withAnimation(.snappy) { modello.risponde = nil }
            },
            invia: invia
        )
    }

    // MARK: i gesti

    private func avvio(_ lettore: ScrollViewProxy) async {
        await modello.avvia(casa: casa, nonLetti: conversazione.nonLetti)
        if let primo, !primo.isEmpty {
            if modello.apertura == .pronta, !spento {
                modello.invia(primo, risponde: nil, mittente: ioMembro)
                inviati += 1
            } else {
                testo = primo
            }
            primoMandato()
        }
        // Aperta: ai non letti se ce ne sono, altrimenti in fondo.
        try? await Task.sleep(for: .milliseconds(60))
        if modello.nonLettiDa != nil {
            lettore.scrollTo(Self.idNonLetti, anchor: .top)
            try? await Task.sleep(for: .milliseconds(400))
            versoNonLetti = false
        } else {
            versoNonLetti = false
            lettore.scrollTo(Self.idFondo, anchor: .bottom)
            try? await Task.sleep(for: .milliseconds(100))
        }
        aperta = true
        // Finché non si può scrivere (si aspetta un invito, il sì, la
        // cronologia), si ricontrolla con calma da sé: non tutto ciò che
        // sblocca una conversazione passa dalle novità.
        while !Task.isCancelled {
            try? await Task.sleep(for: .seconds(15))
            if modello.bloccata { modello.richiediGiro() }
        }
    }

    private func invia() {
        let daMandare = testo.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !daMandare.isEmpty, !spento else { return }
        modello.invia(daMandare, risponde: modello.risponde?.id, mittente: ioMembro)
        testo = ""
        withAnimation(.snappy) { modello.risponde = nil }
        inviati += 1
    }

    private func caricaPrima(_ lettore: ScrollViewProxy) {
        guard aperta, !tieniIlFondo, modello.prima != nil, !modello.caricaPrimaInCorso,
              let primo = modello.messaggi.first?.id else { return }
        // Una chat corta sta in cima e in fondo insieme: lì si resta in fondo.
        let eraInFondo = inFondo
        tieniIlFondo = true
        posti.primo = primo
        posti.righe = [:]
        Task {
            let caricati = await modello.caricaPrima()
            if caricati, eraInFondo {
                try? await Task.sleep(for: .milliseconds(30))
                lettore.scrollTo(Self.idFondo, anchor: .bottom)
            }
            try? await Task.sleep(for: .milliseconds(250))
            tieniIlFondo = false
            // Ancora in cima (pagina corta): si va avanti con la prossima.
            if caricati, inCima { caricaPrima(lettore) }
        }
    }

    /// Dalla citazione al messaggio citato, che si accende un momento.
    private func vaiA(_ id: String, lettore: ScrollViewProxy) {
        withAnimation(.snappy) { lettore.scrollTo(id, anchor: .center) }
        evidenziato = id
        Task {
            try? await Task.sleep(for: .seconds(1.2))
            withAnimation(.easeOut(duration: 0.4)) {
                if evidenziato == id { evidenziato = nil }
            }
        }
    }
}

/// Il pulsante tondo che riporta in fondo: vetro su iOS 26, materiale prima.
private struct PulsanteDiVetro: ViewModifier {
    func body(content: Content) -> some View {
        if #available(iOS 26, *) {
            content
                .buttonStyle(.glass)
                .buttonBorderShape(.circle)
        } else {
            content
                .buttonStyle(.plain)
                .background(.regularMaterial, in: Circle())
                .overlay(Circle().stroke(Tema.bordo, lineWidth: 0.5))
        }
    }
}

private struct Riquadro: View {
    let titolo: String
    let testo: String

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(titolo)
                .font(Tema.corpo(.headline, peso: .semibold))
                .foregroundStyle(Tema.testo)
            Text(testo)
                .font(Tema.corpo(.callout))
                .foregroundStyle(Tema.testoTenue)
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Tema.superficie2, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
    }
}
