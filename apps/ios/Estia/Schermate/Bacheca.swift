// La bacheca: i post della Casa (`feed=locale`) o della Rete, cioè di chi
// segui qui e sulle altre case (`feed=seguiti`, ADR 0018). Le due lenti non
// si sovrappongono: un post sta in una o nell'altra.
//
// In Rete ogni Casa risponde per conto suo, come fa il web: i post arrivano
// man mano, e chi non risponde si dice per nome invece di sparire.

import SwiftUI

@MainActor
final class StatoBacheca: ObservableObject {
    enum Stato: Equatable { case carico, pronto, errore }

    @Published private(set) var post: [Post] = []
    @Published private(set) var stato: Stato = .carico
    @Published private(set) var mancanti: [CasaMancante] = []
    @Published private(set) var cursore: String?
    @Published private(set) var altriInArrivo = false
    private var lente: Lente = .istanza
    private var giro = 0
    private var corsa: Task<Void, Never>?
    private var letta: Date?

    /// Tornando sulla bacheca si rilegge solo se è passato un po': i post già
    /// letti si vedono subito.
    func caricaSeServe(_ lente: Lente, casa: Casa) async {
        if let letta, stato == .pronto, Date.now.timeIntervalSince(letta) < 60 { return }
        await carica(lente, casa: casa)
    }

    /// La lettura non dipende da chi l'ha chiesta: cambiando scheda o lente a
    /// metà va avanti, e chi la chiede di nuovo aspetta quella.
    func carica(_ lente: Lente, casa: Casa) async {
        if let corsa { return await corsa.value }
        let nuova = Task { await leggi(lente, casa: casa) }
        corsa = nuova
        await nuova.value
        corsa = nil
    }

    private func leggi(_ lente: Lente, casa: Casa) async {
        self.lente = lente
        giro += 1
        let questo = giro
        // Con dei post già a schermo si rilegge senza svuotare la pagina.
        if post.isEmpty { stato = .carico }
        do {
            switch lente {
            case .istanza:
                let pagina = try await casa.chiedi(
                    PaginaBacheca.self, "GET", Percorso.con("/api/v1/posts", [("feed", "locale")])
                )
                guard questo == giro else { return }
                post = pagina.posts
                cursore = pagina.nextCursor
                mancanti = []
            case .rete:
                try await caricaRete(casa: casa, giro: questo)
            }
            guard questo == giro else { return }
            stato = .pronto
            letta = .now
        } catch {
            guard questo == giro else { return }
            stato = .errore
        }
    }

    /// La propria Casa e ogni Casa collegata, insieme; ciascuna aggiunge i
    /// suoi post appena li ha. Rileggendo, invece, l'elenco si cambia una volta
    /// sola alla fine: altrimenti i post sparirebbero e tornerebbero uno a uno.
    private func caricaRete(casa: Casa, giro questo: Int) async throws {
        var raccolti: [String: Post] = [:]
        var mancano: [CasaMancante] = []
        let fonti = try? await casa.chiedi(
            FontiBacheca.self, "GET", Percorso.con("/api/v1/posts/sources", [("feed", "seguiti")])
        )
        let primaVolta = post.isEmpty
        var localeRiuscito = false
        var errori = 0
        await withTaskGroup(of: (FontiBacheca.Remota?, Result<PaginaBacheca, Error>).self) { gruppo in
            gruppo.addTask {
                let r = await Self.leggi(casa, Percorso.con("/api/v1/posts", [("feed", "seguiti"), ("source", "local")]))
                return (nil, r)
            }
            for remota in fonti?.remotes ?? [] {
                gruppo.addTask {
                    let r = await Self.leggi(casa, Percorso.con(
                        "/api/v1/posts", [("feed", "seguiti"), ("instanceKey", remota.instanceKey)]
                    ))
                    return (remota, r)
                }
            }
            for await (remota, esito) in gruppo {
                guard questo == giro else { continue }
                switch esito {
                case let .success(pagina):
                    for p in pagina.posts { raccolti[p.id] = p }
                    if remota == nil {
                        localeRiuscito = true
                        cursore = pagina.nextCursor
                    }
                    for m in pagina.mancanti ?? [] where !mancano.contains(m) { mancano.append(m) }
                    if primaVolta { post = Self.ordina(Array(raccolti.values)) }
                case .failure:
                    errori += 1
                    if let remota {
                        let m = CasaMancante(instanceKey: remota.instanceKey, istanza: remota.istanza)
                        if !mancano.contains(m) { mancano.append(m) }
                    }
                }
                if primaVolta { mancanti = mancano }
            }
        }
        guard questo == giro else { return }
        if !localeRiuscito && raccolti.isEmpty && errori > 0 { throw ErroreCasa.irraggiungibile }
        post = Self.ordina(Array(raccolti.values))
        mancanti = mancano
    }

    nonisolated private static func leggi(_ casa: Casa, _ percorso: String) async -> Result<PaginaBacheca, Error> {
        do {
            return .success(try await casa.chiedi(PaginaBacheca.self, "GET", percorso))
        } catch {
            return .failure(error)
        }
    }

    private static func ordina(_ elenco: [Post]) -> [Post] {
        elenco.sorted { $0.createdAt > $1.createdAt }
    }

    func ancora(casa: Casa) async {
        guard let cursore, !altriInArrivo else { return }
        altriInArrivo = true
        defer { altriInArrivo = false }
        guard let pagina = try? await casa.chiedi(
            PaginaBacheca.self, "GET",
            Percorso.con("/api/v1/posts", [("feed", lente.feed), ("cursor", cursore)])
        ) else { return }
        var perId = Dictionary(post.map { ($0.id, $0) }, uniquingKeysWith: { _, b in b })
        for p in pagina.posts { perId[p.id] = p }
        post = Self.ordina(Array(perId.values))
        self.cursore = pagina.nextCursor
        for m in pagina.mancanti ?? [] where !mancanti.contains(m) { mancanti.append(m) }
    }

    func sostituisci(_ nuovo: Post) {
        guard let i = post.firstIndex(where: { $0.id == nuovo.id }) else { return }
        post[i] = nuovo
    }

    func togli(_ id: String) {
        guard post.contains(where: { $0.id == id }) else { return }
        post.removeAll { $0.id == id }
    }

    /// Un post appena scritto da qui: va in cima.
    func accogli(_ nuovo: Post) {
        post.removeAll { $0.id == nuovo.id }
        post.insert(nuovo, at: 0)
    }
}

struct Bacheca: View {
    @EnvironmentObject private var casa: Casa
    @EnvironmentObject private var sociale: Sociale
    @StateObject private var inCasa = StatoBacheca()
    @StateObject private var inRete = StatoBacheca()
    @AppStorage(Lente.chiave) private var lente: Lente = .istanza
    /// Dov'è lo scorrimento fra le due pagine. Comanda la lente, che possono
    /// cambiare anche il profilo o un post pubblicato altrove; solo mentre si
    /// sfoglia è il dito a comandare lei.
    @State private var posizione = ScrollPosition()
    @State private var colDito = false
    @Environment(\.accessibilityReduceMotion) private var fermo

    var body: some View {
        NavigationStack {
            pagine
                .background(Tema.sfondo)
                .navigationTitle(Frasi.t("nav.home"))
                .navigationBarTitleDisplayMode(.inline)
                // La barra è quella di sistema: l'interruttore al posto del
                // titolo, e a destra si cerca.
                .toolbar {
                    ToolbarItem(placement: .principal) {
                        InterruttoreLente(lente: scelta, pieno: false)
                            .frame(width: 200)
                    }
                    ToolbarItem(placement: .topBarTrailing) {
                        NavigationLink(value: PaginaEstia.cerca) {
                            Image(systemName: "magnifyingglass")
                        }
                        .accessibilityLabel(Frasi.t("nav.cerca"))
                    }
                }
                .destinazioniEstia()
        }
        .task { await casa.aggiornaIstanzaSeManca() }
        // Prima quella che si guarda, poi l'altra: passando di là è già pronta.
        .task {
            let prima = lente
            await stato(prima).caricaSeServe(prima, casa: casa)
            let altra: Lente = prima == .istanza ? .rete : .istanza
            await stato(altra).caricaSeServe(altra, casa: casa)
        }
        .task(id: lente) { await stato(lente).caricaSeServe(lente, casa: casa) }
        .onChange(of: sociale.pubblicato?.id) { _, _ in
            guard let nuovo = sociale.pubblicato else { return }
            (nuovo.scope == "local" ? inCasa : inRete).accogli(nuovo)
        }
    }

    private func stato(_ l: Lente) -> StatoBacheca { l == .istanza ? inCasa : inRete }

    private var scelta: Binding<Lente> {
        Binding(
            get: { lente },
            set: { nuova in
                colDito = false
                lente = nuova
            }
        )
    }

    private func inizio(_ l: Lente, _ larghezza: CGFloat) -> CGFloat { l == .rete ? larghezza : 0 }

    /// La pagina che occupa più di metà schermo.
    nonisolated private static func sotto(_ g: ScrollGeometry) -> Lente {
        g.contentOffset.x > g.containerSize.width / 2 ? .rete : .istanza
    }

    /// Le due bacheche stanno una accanto all'altra e si sfogliano col dito,
    /// come le pagine di iOS. Restano vive tutte e due: tornando si è dove si
    /// era. Le pagine arrivano sotto le barre di vetro, e a ciascuna si ridà
    /// lo spazio che le barre occupano.
    private var pagine: some View {
        GeometryReader { spazio in
            ScrollView(.horizontal) {
                HStack(spacing: 0) {
                    ForEach(Lente.allCases) { l in
                        ColonnaBacheca(lente: l, bacheca: stato(l))
                            .safeAreaPadding(.top, spazio.safeAreaInsets.top)
                            .safeAreaPadding(.bottom, spazio.safeAreaInsets.bottom)
                            .frame(
                                width: spazio.size.width,
                                height: spazio.size.height + spazio.safeAreaInsets.top + spazio.safeAreaInsets.bottom
                            )
                            .accessibilityHidden(l != lente)
                    }
                }
            }
            .scrollTargetBehavior(.paging)
            .scrollPosition($posizione)
            .defaultScrollAnchor(lente == .rete ? .trailing : .leading, for: .initialOffset)
            .scrollIndicators(.hidden)
            // Quando la larghezza si sa (all'apertura, girando l'iPad) ci si
            // rimette sulla pagina giusta: prima non c'è dove andare.
            .onScrollGeometryChange(for: CGFloat.self) { $0.containerSize.width } action: { _, larga in
                if larga > 0, !colDito { posizione.scrollTo(x: inizio(lente, larga)) }
            }
            .onScrollGeometryChange(for: Lente.self, of: Self.sotto) { _, nuova in
                if colDito, nuova != lente { lente = nuova }
            }
            .onScrollPhaseChange { _, fase, contesto in
                if fase == .interacting {
                    colDito = true
                } else if fase == .idle, colDito {
                    let arrivata = Self.sotto(contesto.geometry)
                    if arrivata != lente { lente = arrivata }
                    colDito = false
                }
            }
            .onChange(of: lente) { _, nuova in
                guard !colDito else { return }
                withAnimation(fermo ? nil : .snappy(duration: 0.3)) {
                    posizione.scrollTo(x: inizio(nuova, spazio.size.width))
                }
            }
            .ignoresSafeArea(.container, edges: .vertical)
        }
    }
}

/// I post di una lente, dall'ultimo arrivato fino alla fine.
private struct ColonnaBacheca: View {
    @EnvironmentObject private var casa: Casa
    @EnvironmentObject private var sociale: Sociale
    let lente: Lente
    @ObservedObject var bacheca: StatoBacheca
    /// Chi guarda si fa trovare solo dalla sua Casa: la Rete vuota lo spiega.
    @State private var fuoriDallaRete = false

    var body: some View {
        ScrollView {
            LazyVStack(spacing: 0) {
                RigaCasa(lente: lente)
                RigaScrivi(lente: lente)
                if bacheca.post.isEmpty {
                    senzaPost
                } else {
                    if bacheca.stato == .errore {
                        Nota(testo: Frasi.t("feed.errore_lettura"), guasto: true)
                            .padding(.horizontal, 16)
                            .padding(.top, 8)
                    }
                    ForEach(bacheca.post) { p in
                        SchedaPost(post: p)
                        Divider().overlay(Tema.bordo)
                            .onAppear {
                                if p.id == bacheca.post.last?.id {
                                    Task { await bacheca.ancora(casa: casa) }
                                }
                            }
                    }
                    if bacheca.altriInArrivo {
                        ProgressView().padding(24)
                    } else if bacheca.cursore == nil, bacheca.stato == .pronto {
                        fine
                    }
                }
            }
            .colonna()
        }
        .refreshable { await bacheca.carica(lente, casa: casa) }
        // Il cuore messo o la risposta scritta nel post aperto si ritrovano qui.
        .onReceive(NovitaPost.canale) { novita in
            switch novita {
            case let .cambiato(post): bacheca.sostituisci(post)
            case let .eliminato(id): bacheca.togli(id)
            case .commenti: break
            }
        }
    }

    /// In fondo la bacheca finisce, e lo dice. In Casa c'è il suo pavimento;
    /// in Rete chi non ha risposto, per nome.
    @ViewBuilder
    private var fine: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(Frasi.t("feed.fine.titolo"))
                .font(Tema.misura(21, relativo: .title3, peso: .bold))
                .foregroundStyle(Tema.testo)
            Text(testoFine)
                .font(Tema.corpo(.callout))
                .foregroundStyle(Tema.testoTenue)
                .fixedSize(horizontal: false, vertical: true)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 16)
        .padding(.top, 34)
        .padding(.bottom, 30)
        if lente == .istanza, let chiave = casa.istanza?.publicKey {
            Pavimento(chiave: chiave)
                .frame(height: 195)
        }
    }

    private var testoFine: String {
        if lente == .istanza { return Frasi.t("feed.fine.casa", ["casa": casa.nomeIstanza]) }
        guard let prima = bacheca.mancanti.first else { return Frasi.t("feed.fine.rete") }
        return bacheca.mancanti.count == 1
            ? Frasi.t("feed.fine.manca", ["casa": prima.nome])
            : Frasi.t("feed.fine.mancano", ["case": bacheca.mancanti.map(\.nome).joined(separator: ", ")])
    }

    @ViewBuilder
    private var senzaPost: some View {
        switch bacheca.stato {
        case .carico:
            ProgressView(Frasi.t("comune.carico"))
                .font(Tema.corpo())
                .frame(maxWidth: .infinity)
                .padding(.top, 120)
        case .errore:
            VStack(alignment: .leading, spacing: 16) {
                parole(Frasi.t("feed.errore_lettura"), Frasi.t("comune.non_ha_funzionato"))
                Button(Frasi.t("sicurezza.riprova")) {
                    Task { await bacheca.carica(lente, casa: casa) }
                }
                .buttonStyle(PulsanteLargoTenue())
            }
            .padding(.horizontal, 16)
            .padding(.top, 34)
        case .pronto:
            VStack(alignment: .leading, spacing: 18) {
                if lente == .istanza {
                    parole(Frasi.t("feed.vuoto.istanza.titolo"), Frasi.t("feed.vuoto.casa.testo"))
                    Button(Frasi.t("feed.vuoto.istanza.crea")) { sociale.scrivi() }
                        .buttonStyle(PulsanteLargoScuro())
                } else if fuoriDallaRete {
                    // Chi non si fa trovare dalle Case vicine non le vede: qui
                    // si dice, e si va dove si cambia.
                    parole(Frasi.t("app_ui.rete.spenta.titolo"), Frasi.t("app_ui.rete.spenta.testo"))
                    NavigationLink {
                        SchermataPresenza()
                    } label: {
                        Text(Frasi.t("app_ui.chi_ti_trova"))
                    }
                    .buttonStyle(PulsanteLargoScuro())
                } else {
                    parole(Frasi.t("feed.vuoto.rete.titolo"), bacheca.mancanti.isEmpty
                        ? Frasi.t("feed.vuoto.rete_app.testo") : testoFine)
                    NavigationLink(value: PaginaEstia.cerca) {
                        Text(Frasi.t("nav.cerca"))
                    }
                    .buttonStyle(PulsanteLargoScuro())
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, 34)
            .padding(.bottom, 34)
            .task { await guardaPresenza() }
            if lente == .istanza, let chiave = casa.istanza?.publicKey {
                Pavimento(chiave: chiave).frame(height: 260)
            }
        }
    }

    private func guardaPresenza() async {
        guard lente == .rete,
              let mio = try? await casa.chiedi(MioProfilo.self, "GET", "/api/v1/profile") else { return }
        fuoriDallaRete = !mio.presence.inEstiaNet
    }

    private func parole(_ titolo: String, _ testo: String) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(titolo)
                .font(Tema.titolo(28, relativo: .title))
                .foregroundStyle(Tema.testo)
            Text(testo)
                .font(Tema.misura(18))
                .foregroundStyle(Tema.testoTenue)
        }
        .fixedSize(horizontal: false, vertical: true)
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// La prima riga della bacheca: di chi è, e dove si va toccandola. In Casa il
/// suo nome e quante persone ci abitano, in Rete le Case vicine.
private struct RigaCasa: View {
    @EnvironmentObject private var casa: Casa
    let lente: Lente
    @Environment(\.dynamicTypeSize) private var caratteri

    var body: some View {
        VStack(spacing: 0) {
            NavigationLink(value: lente == .istanza ? PaginaEstia.casa : PaginaEstia.caseVicine) {
                HStack(spacing: 8) {
                    if lente == .rete {
                        Image(systemName: "globe")
                            .font(.system(size: 18, weight: .medium))
                            .frame(width: 24)
                            .accessibilityHidden(true)
                        Text(Frasi.t("app_ui.rete.persone"))
                            .font(Tema.corpo(.subheadline, peso: .semibold))
                    } else {
                        if let chiave = casa.istanza?.publicKey {
                            Piastrella(chiave: chiave, lato: 24)
                        } else {
                            Image(systemName: "house").accessibilityHidden(true)
                        }
                        // Con i caratteri molto grandi una riga non basta:
                        // le persone vanno sotto il nome.
                        let insieme = caratteri.isAccessibilitySize
                            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 2))
                            : AnyLayout(HStackLayout(spacing: 8))
                        insieme {
                            Text(casa.nomeIstanza)
                                .font(Tema.corpo(.subheadline, peso: .bold))
                                .foregroundStyle(Tema.testo)
                            if let quanti = casa.istanza?.memberCount {
                                Text(Frasi.n("app_ui.persone", quanti))
                                    .font(Tema.corpo(.subheadline, peso: .semibold))
                                    .layoutPriority(1)
                            }
                        }
                    }
                    Freccetta()
                    Spacer(minLength: 0)
                }
                .lineLimit(caratteri.isAccessibilitySize ? 3 : 1)
                .multilineTextAlignment(.leading)
                .foregroundStyle(Tema.testoTenue)
                .frame(minHeight: 44)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityElement(children: .combine)
            .padding(.horizontal, Filo.margine)
            Divider().overlay(Tema.bordo)
        }
    }
}

/// La riga per scrivere in cima ai post, come in Threads: apre il foglio di
/// Scrivi, già sulla bacheca che si sta guardando.
private struct RigaScrivi: View {
    @EnvironmentObject private var casa: Casa
    @EnvironmentObject private var sociale: Sociale
    let lente: Lente

    var body: some View {
        if let io = casa.utente {
            Button { sociale.scrivi() } label: {
                HStack(alignment: .top, spacing: Filo.spazio) {
                    Avatar(nome: io.displayName, chiave: io.username, lato: Filo.avatar, foto: io.avatarId)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(io.displayName)
                            .font(Filo.nome)
                            .foregroundStyle(Tema.testo)
                            .lineLimit(1)
                        Text(lente == .istanza
                            ? Frasi.t("insegna.scrivi") : Frasi.t("app_ui.invito_a_scrivere.rete"))
                            .font(Filo.carattere)
                            .foregroundStyle(Tema.testoTenue)
                    }
                    Spacer(minLength: 0)
                }
                .padding(.horizontal, Filo.margine)
                .padding(.vertical, Filo.sopra)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityElement(children: .combine)
            Divider().overlay(Tema.bordo)
        }
    }
}

/// L'iniziale nel cerchio, con uno dei sei colori d'avatar scelto dalla chiave.
struct Iniziale: View {
    let nome: String
    let chiave: String

    /// Fondo e lettera, chiaro e scuro: toni caldi che stanno accanto all'ocra.
    static let colori: [(Color, Color)] = [
        (Color(chiaro: 0xF6E3B4, scuro: 0x3B2E0E), Color(chiaro: 0x6B4700, scuro: 0xEBC56E)),
        (Color(chiaro: 0xD5E6DA, scuro: 0x173326), Color(chiaro: 0x1F4A39, scuro: 0x93CFAB)),
        (Color(chiaro: 0xD7E5EE, scuro: 0x162F3D), Color(chiaro: 0x204A62, scuro: 0x8FC0DE)),
        (Color(chiaro: 0xF3D9CF, scuro: 0x3C1D15), Color(chiaro: 0x7D2F1E, scuro: 0xEBA18D)),
        (Color(chiaro: 0xE4DDF0, scuro: 0x2A2240), Color(chiaro: 0x4A3A75, scuro: 0xC4B5EE)),
        (Color(chiaro: 0xE3E6C8, scuro: 0x2B2F12), Color(chiaro: 0x4A5216, scuro: 0xC9D08A)),
    ]

    static func indice(_ chiave: String) -> Int {
        var somma = 0
        for scalare in chiave.unicodeScalars {
            somma = (somma &* 31 &+ Int(scalare.value)) & 0xFFFF
        }
        return somma % colori.count
    }

    var body: some View {
        let coppia = Self.colori[Self.indice(chiave)]
        Text(String(nome.prefix(1)).uppercased())
            .font(Tema.corpo(.headline, peso: .bold))
            .foregroundStyle(coppia.1)
            .frame(width: 40, height: 40)
            .background(coppia.0, in: Circle())
            .accessibilityHidden(true)
    }
}

struct Avviso: View {
    let titolo: String
    let testo: String

    var body: some View {
        VStack(spacing: 8) {
            Text(titolo)
                .font(Tema.titolo(22, relativo: .title2))
                .foregroundStyle(Tema.testo)
            if !testo.isEmpty {
                Text(testo)
                    .font(Tema.corpo())
                    .foregroundStyle(Tema.testoTenue)
            }
        }
        .multilineTextAlignment(.center)
        .padding(32)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

extension Date {
    static func daISO(_ testo: String) -> Date? {
        let conMillisecondi = ISO8601DateFormatter()
        conMillisecondi.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return conMillisecondi.date(from: testo) ?? ISO8601DateFormatter().date(from: testo)
    }
}
