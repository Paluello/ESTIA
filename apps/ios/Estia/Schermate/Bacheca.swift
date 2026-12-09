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
    @Published private(set) var lente: Lente = .istanza

    /// Ciò che ogni lente ha mostrato l'ultima volta, per non ripartire da
    /// vuoto quando si cambia.
    private var memoria: [Lente: [Post]] = [:]
    private var giro = 0

    func carica(_ lente: Lente, casa: Casa) async {
        if lente != self.lente {
            self.lente = lente
            post = memoria[lente] ?? []
            cursore = nil
        }
        giro += 1
        let questo = giro
        stato = .carico
        mancanti = []
        do {
            switch lente {
            case .istanza:
                let pagina = try await casa.chiedi(
                    PaginaBacheca.self, "GET", Percorso.con("/api/v1/posts", [("feed", "locale")])
                )
                guard questo == giro else { return }
                post = pagina.posts
                cursore = pagina.nextCursor
            case .rete:
                try await caricaRete(casa: casa, giro: questo)
            }
            guard questo == giro else { return }
            memoria[lente] = post
            stato = .pronto
        } catch {
            guard questo == giro else { return }
            stato = .errore
        }
    }

    /// La propria Casa e ogni Casa collegata, insieme; ciascuna aggiunge i
    /// suoi post appena li ha.
    private func caricaRete(casa: Casa, giro questo: Int) async throws {
        var raccolti: [String: Post] = [:]
        var mancano: [CasaMancante] = []
        let fonti = try? await casa.chiedi(
            FontiBacheca.self, "GET", Percorso.con("/api/v1/posts/sources", [("feed", "seguiti")])
        )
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
                    post = Self.ordina(Array(raccolti.values))
                case .failure:
                    errori += 1
                    if let remota {
                        let m = CasaMancante(instanceKey: remota.instanceKey, istanza: remota.istanza)
                        if !mancano.contains(m) { mancano.append(m) }
                    }
                }
                mancanti = mancano
            }
        }
        if !localeRiuscito && raccolti.isEmpty && errori > 0 { throw ErroreCasa.irraggiungibile }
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
        memoria[lente] = post
    }

    func sostituisci(_ nuovo: Post) {
        guard let i = post.firstIndex(where: { $0.id == nuovo.id }) else { return }
        post[i] = nuovo
        memoria[lente] = post
    }

    func togli(_ id: String) {
        post.removeAll { $0.id == id }
        memoria[lente] = post
    }

    /// Un post appena scritto da qui: va in cima, se è della lente che si
    /// sta guardando.
    func accogli(_ nuovo: Post) {
        let suo: Lente = nuovo.scope == "local" ? .istanza : .rete
        if suo == lente {
            post.removeAll { $0.id == nuovo.id }
            post.insert(nuovo, at: 0)
            memoria[lente] = post
            if stato != .pronto { stato = .pronto }
        } else {
            memoria[suo] = nil
        }
    }
}

struct Bacheca: View {
    @EnvironmentObject private var casa: Casa
    @EnvironmentObject private var sociale: Sociale
    @EnvironmentObject private var attivita: ContoNotifiche
    @StateObject private var bacheca = StatoBacheca()
    @AppStorage(Lente.chiave) private var lente: Lente = .istanza
    @AppStorage(PreferenzeNavigazione.scorriLente) private var scorriLente = true

    var body: some View {
        NavigationStack {
            contenuto
                .sfondoLente(lente)
                .navigationTitle(lente == .istanza ? casa.nomeIstanza : Frasi.t("app_ui.rete"))
                .navigationBarTitleDisplayMode(.inline)
                .barraEstia(lente: $lente, nuove: attivita.nuove)
                .destinazioniEstia()
                .refreshable { await bacheca.carica(lente, casa: casa) }
                .task(id: lente) {
                    async let nome: Void = casa.aggiornaIstanzaSeManca()
                    await bacheca.carica(lente, casa: casa)
                    await nome
                }
                .onChange(of: sociale.pubblicato?.id) { _, _ in
                    if let nuovo = sociale.pubblicato { bacheca.accogli(nuovo) }
                }
                // Un colpo di dito di lato passa da Casa a Rete, come i feed
                // di Bluesky; si spegne in Impostazioni → Navigazione.
                .simultaneousGesture(
                    DragGesture(minimumDistance: 30)
                        .onEnded { gesto in
                            guard scorriLente else { return }
                            let dx = gesto.translation.width
                            guard abs(dx) > 90, abs(dx) > abs(gesto.translation.height) * 2 else { return }
                            withAnimation(.snappy(duration: 0.22)) {
                                lente = dx < 0 ? .rete : .istanza
                            }
                        }
                )
                .sensoryFeedback(.selection, trigger: lente)
        }
    }

    /// In cima alla bacheca: in Casa la piastrella, il nome e chi ti legge, poi
    /// l'invito a scrivere; in Rete chi stai leggendo.
    @ViewBuilder
    private var insegna: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 12) {
                if lente == .istanza {
                    // Toccare la Casa apre il suo profilo: nome, descrizione, chi la abita.
                    NavigationLink(value: PaginaEstia.casa) {
                        HStack(spacing: 12) {
                            if let chiave = casa.istanza?.publicKey {
                                Piastrella(chiave: chiave, lato: 48)
                            }
                            VStack(alignment: .leading, spacing: 2) {
                                Text(casa.nomeIstanza)
                                    .font(Tema.titolo(22, relativo: .title2))
                                    .foregroundStyle(Tema.testo)
                                if let n = casa.istanza?.memberCount {
                                    Text(Frasi.n("insegna.chi_legge", n))
                                        .font(Tema.corpo(.footnote))
                                        .foregroundStyle(Tema.testoTenue)
                                }
                            }
                            Spacer(minLength: 0)
                            Image(systemName: "chevron.right")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(Tema.testoTenue)
                                .accessibilityHidden(true)
                        }
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                } else {
                    Image(systemName: "globe")
                        .font(.system(size: 24, weight: .medium))
                        .foregroundStyle(Tema.sopraRete)
                        .frame(width: 48, height: 48)
                        .background(Tema.rete, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .accessibilityHidden(true)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(Frasi.t("app_ui.rete"))
                            .font(Tema.titolo(22, relativo: .title2))
                            .foregroundStyle(Tema.testo)
                        Text(Frasi.t("app_ui.rete.chi"))
                            .font(Tema.corpo(.footnote))
                            .foregroundStyle(Tema.testoTenue)
                    }
                }
                Spacer(minLength: 0)
            }
            .accessibilityElement(children: .combine)
            if lente == .istanza {
                Button {
                    sociale.scrivi()
                } label: {
                    HStack(spacing: 10) {
                        if let io = casa.utente {
                            Avatar(nome: io.displayName, chiave: io.username, lato: 28, foto: io.avatarId)
                        }
                        Text(Frasi.t("insegna.scrivi"))
                            .font(Tema.corpo(.subheadline))
                            .foregroundStyle(Tema.testoTenue)
                        Spacer(minLength: 0)
                        Image(systemName: "photo")
                            .foregroundStyle(Tema.testoTenue)
                    }
                    .padding(.horizontal, 10)
                    .padding(.vertical, 8)
                    .background(Tema.superficie, in: Capsule())
                    .overlay(Capsule().stroke(Tema.bordo, lineWidth: 1))
                }
                .buttonStyle(.plain)
            }
        }
        .padding(.horizontal, 16)
        .padding(.top, 8)
        .padding(.bottom, 12)
    }

    @ViewBuilder
    private var contenuto: some View {
        if bacheca.post.isEmpty {
            switch bacheca.stato {
            case .carico:
                // Anche mentre si carica, in cima c'è la Casa.
                ScrollView {
                    insegna
                    ProgressView(Frasi.t("comune.carico"))
                        .font(Tema.corpo())
                        .frame(maxWidth: .infinity)
                        .padding(.top, 60)
                }
            case .errore:
                ScrollView {
                    insegna
                    VStack(spacing: 16) {
                        Avviso(titolo: Frasi.t("feed.errore_lettura"), testo: Frasi.t("comune.non_ha_funzionato"))
                        Button(Frasi.t("sicurezza.riprova")) {
                            Task { await bacheca.carica(lente, casa: casa) }
                        }
                        .modifier(PulsanteChiaro())
                    }
                    .padding(.top, 40)
                }
            case .pronto:
                ScrollView {
                    insegna
                    vuoto.padding(.top, 24)
                }
            }
        } else {
            ScrollView {
                LazyVStack(spacing: 0) {
                    insegna
                    avvisi
                    ForEach(bacheca.post) { p in
                        SchedaPost(post: p, cambiato: { bacheca.sostituisci($0) }, eliminato: { bacheca.togli($0) })
                        Divider().overlay(Tema.bordo)
                            .onAppear {
                                if p.id == bacheca.post.last?.id {
                                    Task { await bacheca.ancora(casa: casa) }
                                }
                            }
                    }
                    if bacheca.altriInArrivo {
                        ProgressView().padding(24)
                    }
                }
            }
        }
    }

    @ViewBuilder
    private var avvisi: some View {
        if bacheca.stato == .errore {
            Nota(testo: Frasi.t("feed.errore_lettura"), guasto: true)
                .padding(.horizontal, 16)
                .padding(.top, 8)
        }
        if !bacheca.mancanti.isEmpty, bacheca.stato == .pronto {
            Nota(testo: bacheca.mancanti.count == 1
                ? Frasi.t("feed.mancanti.una", ["casa": bacheca.mancanti[0].nome])
                : Frasi.n("feed.mancanti", bacheca.mancanti.count))
                .padding(.horizontal, 16)
                .padding(.top, 8)
        }
    }

    private var vuoto: some View {
        VStack(spacing: 14) {
            Image(systemName: lente == .istanza ? "house" : "globe")
                .font(.system(size: 40))
                .foregroundStyle(Tema.testoAccento)
            if lente == .istanza {
                Text(Frasi.t("feed.vuoto.istanza.titolo"))
                    .font(Tema.titolo(22, relativo: .title2))
                    .foregroundStyle(Tema.testo)
                Text(Frasi.t("feed.vuoto.istanza.testo", ["crea": Frasi.t("feed.vuoto.istanza.crea")]))
                    .font(Tema.corpo())
                    .foregroundStyle(Tema.testoTenue)
                Button {
                    sociale.scrivi()
                } label: {
                    Label(Frasi.t("feed.vuoto.istanza.crea"), systemImage: "square.and.pencil")
                        .font(Tema.corpo(.body, peso: .semibold))
                        .padding(.horizontal, 8)
                }
                .modifier(PulsantePieno())
            } else {
                Text(Frasi.t("feed.vuoto.rete.titolo"))
                    .font(Tema.titolo(22, relativo: .title2))
                    .foregroundStyle(Tema.testo)
                Text(Frasi.t("feed.vuoto.rete.testo", ["qui": Frasi.t("feed.vuoto.rete.qui")]))
                    .font(Tema.corpo())
                    .foregroundStyle(Tema.testoTenue)
            }
        }
        .multilineTextAlignment(.center)
        .padding(32)
        .frame(maxWidth: .infinity)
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
            .font(Tema.titolo(17, relativo: .headline))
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
