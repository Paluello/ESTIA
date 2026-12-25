// Il post aperto, come in Threads: in alto il post a tutta larghezza, poi le
// risposte, ognuna con sotto le prime che le rispondono, rientrate e legate da
// una linea; in fondo il campo «Rispondi a…» sempre pronto.
//
// Un tocco su una risposta apre la stessa pagina su quella risposta: sopra, in
// fila, ciò a cui risponde; sotto, le sue. Così una discussione lunga si segue
// un passo alla volta, e tornando indietro si è dove si era.

import SwiftUI
import UIKit

struct PaginaPost: View {
    @EnvironmentObject private var casa: Casa
    @Environment(\.dismiss) private var chiudi

    /// La risposta su cui la pagina è aperta; `nil` è il post.
    private let fuoco: String?
    private let scriviSubito: Bool

    @State private var post: Post
    @State private var commenti: [Commento]
    @State private var carico = true
    @State private var errore: String?
    @State private var testo = ""
    @State private var rispondiA: Commento?
    @State private var invio = false
    @State private var daEliminare: Commento?
    @State private var ordine: Ordine = .evidenza
    /// Le risposte scritte da qui: si vedono sempre, anche oltre le prime due.
    @State private var mie: Set<String> = []
    /// Quella appena scritta: la pagina ci scorre.
    @State private var appena: String?
    /// Ciò a cui si comincia a rispondere: salita la tastiera, deve restare
    /// intero sopra il campo.
    @State private var sopraIlCampo: String?
    private static let idTesta = "testa"
    @State private var pronta = false
    @State private var condiviso: DaCondividere?
    @FocusState private var campoAttivo: Bool

    enum Ordine: CaseIterable {
        case evidenza, recenti
        var nome: String {
            self == .evidenza ? Frasi.t("app_ui.risposte.evidenza") : Frasi.t("app_ui.risposte.recenti")
        }
    }

    /// Quante risposte a una risposta si vedono prima di «Vedi altre».
    private static let primeSotto = 2

    init(_ aperto: PostAperto) {
        fuoco = aperto.fuoco
        scriviSubito = aperto.scrivi
        _post = State(initialValue: aperto.post)
        _commenti = State(initialValue: aperto.commenti)
    }

    // MARK: Chi risponde a chi

    /// Le risposte già in fila: si calcola una volta per disegno.
    private struct Albero {
        let perId: [String: Commento]
        let figli: [String: [Commento]]

        init(_ commenti: [Commento]) {
            perId = Dictionary(commenti.map { ($0.id, $0) }, uniquingKeysWith: { _, b in b })
            let noti = perId
            // Le risposte il cui padre non è arrivato contano come prime.
            figli = Dictionary(grouping: commenti) { c in
                c.parentId.flatMap { noti[$0] == nil ? nil : $0 } ?? ""
            }
            .mapValues { $0.sorted { $0.createdAt < $1.createdAt } }
        }

        func sotto(_ id: String?) -> [Commento] { figli[id ?? ""] ?? [] }

        func discendenti(_ id: String) -> [Commento] {
            var tutti: [Commento] = []
            var visti: Set<String> = [id]
            var daVedere = sotto(id)
            while let c = daVedere.popLast() {
                guard visti.insert(c.id).inserted else { continue }
                tutti.append(c)
                daVedere += sotto(c.id)
            }
            return tutti
        }

        /// Dal più lontano al più vicino: ciò a cui `id` risponde.
        func antenati(_ id: String) -> [Commento] {
            var fila: [Commento] = []
            var visti: Set<String> = [id]
            var padre = perId[id]?.parentId
            while let p = padre, let c = perId[p], visti.insert(p).inserted {
                fila.insert(c, at: 0)
                padre = c.parentId
            }
            return fila
        }
    }

    private func inOrdine(_ prime: [Commento]) -> [Commento] {
        switch ordine {
        // A parità di cuori resta la più vecchia davanti: si legge in fila.
        case .evidenza: prime.enumerated().sorted {
            $0.element.likeCount == $1.element.likeCount
                ? $0.offset < $1.offset
                : $0.element.likeCount > $1.element.likeCount
        }.map(\.element)
        case .recenti: prime.reversed()
        }
    }

    private var inCasa: Bool { post.remoto == nil && post.scope == "local" }

    private var vive: Int { commenti.filter { !$0.deleted }.count }

    // MARK: La pagina

    var body: some View {
        let albero = Albero(commenti)
        ScrollViewReader { scorri in
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 0) {
                    testa(albero)
                    risposte(albero)
                }
                .padding(.bottom, 16)
                .colonna()
            }
            // Rispondendo il post sale: non deve leggersi sotto l'intestazione.
            .modifier(BordoNettoInAlto())
            .onAppear {
                guard !pronta else { return }
                pronta = true
                // Aperta su una risposta, parte da lei: ciò a cui risponde sta
                // appena sopra.
                if let fuoco { Task { scorri.scrollTo(fuoco, anchor: .top) } }
            }
            .task(id: sopraIlCampo) {
                guard let quale = sopraIlCampo else { return }
                try? await Task.sleep(for: .milliseconds(350))
                guard !Task.isCancelled else { return }
                withAnimation(.snappy) { scorri.scrollTo(quale, anchor: .bottom) }
                sopraIlCampo = nil
            }
            .onChange(of: appena) { _, nuova in
                guard let nuova else { return }
                withAnimation(.snappy) { scorri.scrollTo(nuova, anchor: .center) }
            }
        }
        .background(Tema.sfondo)
        .scrollDismissesKeyboard(.interactively)
        .navigationTitle(Frasi.t("app_ui.post"))
        .navigationBarTitleDisplayMode(.inline)
        // Sotto «Post», chi lo può leggere.
        .toolbar {
            ToolbarItem(placement: .principal) {
                VStack(spacing: 1) {
                    Text(Frasi.t("app_ui.post"))
                        .font(Tema.misura(16, relativo: .headline, peso: .bold))
                        .foregroundStyle(Tema.testo)
                    HStack(spacing: 4) {
                        Bollino(lente: inCasa ? .istanza : .rete, lato: 14)
                        Text(inCasa
                            ? Frasi.t("app_ui.solo_casa", ["casa": casa.nomeIstanza])
                            : Frasi.t("app_ui.in_rete"))
                            .font(Tema.misura(12, relativo: .caption))
                            .foregroundStyle(Tema.testoTenue)
                    }
                }
                .lineLimit(1)
                .accessibilityElement(children: .combine)
            }
        }
        .senzaBarraSotto()
        .safeAreaInset(edge: .bottom) { campo.colonna() }
        .refreshable { await carica() }
        .task { await carica() }
        .task {
            guard scriviSubito, !campoAttivo else { return }
            // La tastiera sale quando la pagina è arrivata, non mentre entra.
            try? await Task.sleep(for: .milliseconds(450))
            if !Task.isCancelled {
                campoAttivo = true
                sopraIlCampo = fuoco ?? Self.idTesta
            }
        }
        .onReceive(NovitaPost.canale) { ascolta($0) }
        .condivide($condiviso)
        .confirmationDialog(
            Frasi.t("commento.elimina.titolo"),
            isPresented: Binding(get: { daEliminare != nil }, set: { if !$0 { daEliminare = nil } }),
            titleVisibility: .visible
        ) {
            Button(Frasi.t("post.elimina.conferma"), role: .destructive) {
                if let c = daEliminare { Task { await elimina(c) } }
            }
            Button(Frasi.t("comune.annulla"), role: .cancel) {}
        } message: {
            Text(Frasi.t("commento.elimina.testo"))
        }
    }

    /// Il post, o la fila che porta alla risposta su cui si è aperta la pagina.
    @ViewBuilder
    private func testa(_ albero: Albero) -> some View {
        if let fuoco, let questa = albero.perId[fuoco] {
            SchedaPost(post: post, linea: true)
            ForEach(albero.antenati(fuoco)) { c in
                riga(c, linea: true)
            }
            riga(questa, forma: .aperta)
                .id(fuoco)
        } else {
            SchedaPost(
                post: post,
                aperto: true,
                rispondi: {
                    rispondiA = nil
                    campoAttivo = true
                    sopraIlCampo = Self.idTesta
                }
            )
            .id(Self.idTesta)
        }
    }

    @ViewBuilder
    private func risposte(_ albero: Albero) -> some View {
        let prime = inOrdine(albero.sotto(fuoco.flatMap { albero.perId[$0]?.id }))
        Divider().overlay(Tema.bordo)
        if prime.count > 1 {
            sceltaOrdine
            Divider().overlay(Tema.bordo)
        }
        if let errore {
            Nota(testo: errore, guasto: true).padding(16)
        }
        if prime.isEmpty {
            if carico && commenti.isEmpty && post.commentCount > 0 {
                ProgressView()
                    .frame(maxWidth: .infinity)
                    .padding(32)
                    .accessibilityLabel(Frasi.t("post.carico_commenti"))
            } else if errore == nil {
                Text(Frasi.t("app_ui.risposte.nessuna"))
                    .font(Filo.carattere)
                    .foregroundStyle(Tema.testoTenue)
                    .frame(maxWidth: .infinity)
                    .padding(32)
            }
        }
        ForEach(prime) { c in
            ramo(c, albero)
            Divider().overlay(Tema.bordo)
        }
    }

    /// Una risposta, le prime che le rispondono, e quante ne restano.
    @ViewBuilder
    private func ramo(_ c: Commento, _ albero: Albero) -> some View {
        let tutte = albero.discendenti(c.id)
        let prime = Array(albero.sotto(c.id).prefix(Self.primeSotto))
        let inVista = prime + tutte.filter { d in mie.contains(d.id) && !prime.contains { $0.id == d.id } }
        let altre = tutte.count - inVista.count
        riga(c, linea: !tutte.isEmpty)
            .id(c.id)
        ForEach(inVista) { r in
            riga(r, forma: .rientrata(continua: altre > 0 || r.id != inVista.last?.id))
                .id(r.id)
        }
        if altre > 0 {
            NavigationLink(value: PostAperto(post: post, fuoco: c.id, commenti: commenti)) {
                Text(Frasi.n("app_ui.risposte.altre", altre))
                    .font(Filo.carattere)
                    .foregroundStyle(Tema.testoTenue)
                    .padding(.leading, Filo.testo)
                    .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                    .background {
                        GomitoFilo(arrivo: 22, continua: false)
                            .stroke(Tema.bordo, style: StrokeStyle(lineWidth: 2, lineCap: .round))
                            .accessibilityHidden(true)
                    }
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
        }
    }

    private func riga(_ c: Commento, forma: RigaRisposta.Forma = .piena, linea: Bool = false) -> some View {
        RigaRisposta(
            commento: c,
            forma: forma,
            linea: linea,
            apre: PostAperto(post: post, fuoco: c.id, commenti: commenti),
            autore: c.author.username == post.author.username,
            diCasa: post.remoto == nil,
            quante: commenti.filter { $0.parentId == c.id && !$0.deleted }.count,
            rispondi: {
                rispondiA = c.id == fuoco ? nil : c
                campoAttivo = true
                sopraIlCampo = c.id
            },
            cuore: { await cuore(c) },
            elimina: { daEliminare = c },
            condividi: { condiviso = DaCondividere(post: post, risposta: c) }
        )
    }

    private var sceltaOrdine: some View {
        Menu {
            Picker(Frasi.t("app_ui.risposte.ordine"), selection: $ordine) {
                ForEach(Ordine.allCases, id: \.self) { Text($0.nome).tag($0) }
            }
        } label: {
            HStack(spacing: 5) {
                Text(ordine.nome).font(Filo.nome)
                Image(systemName: "chevron.down").font(.system(size: 11, weight: .bold))
            }
            .foregroundStyle(Tema.testo)
            .padding(.horizontal, Filo.margine)
            .frame(minHeight: 44)
            .contentShape(Rectangle())
        }
        .accessibilityLabel(Frasi.t("app_ui.risposte.ordine"))
        .accessibilityValue(ordine.nome)
    }

    // MARK: Il campo

    /// A chi si sta rispondendo: a una risposta toccata, a quella su cui la
    /// pagina è aperta, o al post.
    private var padre: Commento? {
        rispondiA ?? fuoco.flatMap { f in commenti.first { $0.id == f } }
    }

    private var scritto: String { testo.trimmingCharacters(in: .whitespacesAndNewlines) }

    private var campo: some View {
        VStack(alignment: .leading, spacing: 0) {
            if let rispondiA {
                HStack(spacing: 6) {
                    Text(Frasi.t("commento.risposta_a", ["nome": rispondiA.author.displayName]))
                        .font(Filo.conto)
                        .foregroundStyle(Tema.testoTenue)
                        .lineLimit(1)
                    Spacer(minLength: 0)
                    Button {
                        self.rispondiA = nil
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .foregroundStyle(Tema.testoTenue)
                            .frame(width: 44, height: 32)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(Frasi.t("comune.annulla"))
                }
                .padding(.leading, 16)
            }
            HStack(alignment: .bottom, spacing: 10) {
                if let io = casa.utente {
                    Avatar(nome: io.displayName, chiave: io.username, lato: 28, foto: io.avatarId)
                        .padding(.bottom, 8)
                }
                TextField(
                    "", text: $testo,
                    prompt: Text(segnaposto).foregroundStyle(Tema.testoTenue), axis: .vertical
                )
                    .font(Tema.misura(16))
                    .lineLimit(1...6)
                    .focused($campoAttivo)
                    .padding(.vertical, 12)
                    .accessibilityLabel(Frasi.t("commento.testo"))
                // Il pulsante c'è quando c'è qualcosa da mandare.
                if !scritto.isEmpty {
                    Button {
                        Task { await invia() }
                    } label: {
                        Group {
                            if invio {
                                ProgressView().tint(Tema.sfondo)
                            } else {
                                Image(systemName: "arrow.up").font(.system(size: 15, weight: .bold))
                            }
                        }
                        .foregroundStyle(Tema.sfondo)
                        .frame(width: 44, height: 32)
                        .background(Tema.testo, in: Capsule())
                        .contentShape(Rectangle().inset(by: -6))
                    }
                    .buttonStyle(.plain)
                    .disabled(invio)
                    .padding(.bottom, 6)
                    .accessibilityLabel(Frasi.t("comune.invia"))
                    .transition(.scale(scale: 0.6).combined(with: .opacity))
                }
            }
            .padding(.leading, 10)
            .padding(.trailing, 8)
        }
        .modifier(Vetro(forma: RoundedRectangle(cornerRadius: 22, style: .continuous)))
        .animation(.snappy(duration: 0.2), value: scritto.isEmpty)
        .animation(.snappy(duration: 0.2), value: rispondiA?.id)
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
    }

    private var segnaposto: String {
        let chi = padre?.author ?? post.author
        if chi.username == casa.utente?.username && post.remoto == nil { return Frasi.t("commento.rispondi_a_te") }
        return Frasi.t("commento.rispondi_a", ["nome": chi.displayName])
    }

    // MARK: Le richieste

    /// Le altre pagine aperte sullo stesso post mostrano le stesse cose.
    private func ascolta(_ novita: NovitaPost) {
        switch novita {
        case let .cambiato(nuovo) where nuovo.id == post.id:
            if nuovo != post { post = nuovo }
        case let .commenti(id, nuovi) where id == post.id:
            if nuovi != commenti { commenti = nuovi }
        case let .eliminato(id) where id == post.id:
            chiudi()
        default: break
        }
    }

    private func annuncia() {
        NovitaPost.canale.send(.commenti(post: post.id, commenti))
        guard post.commentCount != vive else { return }
        post.commentCount = vive
        NovitaPost.canale.send(.cambiato(post))
    }

    private func carica() async {
        carico = true
        defer { carico = false }
        do {
            commenti = try await casa.chiedi(ElencoCommenti.self, "GET", "\(post.percorsoBase)/comments").comments
            errore = nil
            annuncia()
        } catch {
            guard !Task.isCancelled else { return }
            errore = Frasi.errore(error, ripiego: Frasi.t("post.errore_commenti"))
        }
    }

    private func invia() async {
        let corpo = scritto
        guard !corpo.isEmpty, !invio else { return }
        invio = true
        defer { invio = false }
        do {
            let nuovo = try await casa.chiedi(
                Commento.self, "POST", "\(post.percorsoBase)/comments",
                corpo: NuovoCommento(body: corpo, parentId: padre?.id)
            )
            mie.insert(nuovo.id)
            commenti.append(nuovo)
            testo = ""
            rispondiA = nil
            errore = nil
            campoAttivo = false
            appena = nuovo.id
            annuncia()
        } catch {
            // Il testo resta nel campo: si riprova senza riscriverlo.
            errore = Frasi.errore(error, ripiego: Frasi.t("comune.non_ha_funzionato"))
        }
    }

    private func cuore(_ c: Commento) async {
        guard let i = commenti.firstIndex(where: { $0.id == c.id }) else { return }
        let prima = commenti[i]
        commenti[i].liked.toggle()
        commenti[i].likeCount = max(0, commenti[i].likeCount + (commenti[i].liked ? 1 : -1))
        do {
            let esito = try await casa.chiedi(
                EsitoCuore.self, commenti[i].liked ? "PUT" : "DELETE",
                "/api/v1/comments/\(Percorso.pezzo(c.id))/like"
            )
            if let j = commenti.firstIndex(where: { $0.id == c.id }) {
                commenti[j].liked = esito.liked
                commenti[j].likeCount = esito.likeCount
            }
        } catch {
            if let j = commenti.firstIndex(where: { $0.id == c.id }) { commenti[j] = prima }
        }
        NovitaPost.canale.send(.commenti(post: post.id, commenti))
    }

    private func elimina(_ c: Commento) async {
        do {
            try await casa.esegui("DELETE", "/api/v1/comments/\(Percorso.pezzo(c.id))")
            await carica()
            if c.id == fuoco { chiudi() }
        } catch {
            errore = Frasi.errore(error, ripiego: Frasi.t("comune.non_ha_funzionato"))
        }
    }
}

/// Un post di questa Casa di cui si sa solo l'id, da una notifica: si legge e
/// si apre come gli altri.
struct PaginaPostDaId: View {
    @EnvironmentObject private var casa: Casa
    let id: String

    @State private var post: Post?
    @State private var errore: String?

    var body: some View {
        Group {
            if let post {
                PaginaPost(PostAperto(post: post))
            } else if let errore {
                Avviso(titolo: errore, testo: "")
            } else {
                ProgressView(Frasi.t("comune.carico"))
                    .font(Tema.corpo())
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .background(Tema.sfondo)
        .task {
            do {
                post = try await casa.chiedi(Post.self, "GET", "/api/v1/posts/\(Percorso.pezzo(id))")
            } catch {
                errore = Frasi.errore(error, ripiego: Frasi.t("app_ui.post.non_trovato"))
            }
        }
    }
}

/// Una risposta. È la stessa riga del post, con tre forme: piena sotto il
/// post, rientrata sotto un'altra risposta, aperta quando la pagina è sua.
private struct RigaRisposta: View {
    enum Forma: Equatable {
        case piena
        case rientrata(continua: Bool)
        case aperta
    }

    let commento: Commento
    let forma: Forma
    /// La linea scende verso ciò che le risponde.
    let linea: Bool
    let apre: PostAperto
    /// L'ha scritta chi ha scritto il post.
    let autore: Bool
    /// Il post è di questa Casa: chi risponde ci abita, e i cuori arrivano.
    let diCasa: Bool
    let quante: Int
    var rispondi: () -> Void
    var cuore: () async -> Void
    var elimina: () -> Void
    var condividi: () -> Void

    private var rientrata: Bool { if case .rientrata = forma { true } else { false } }
    private var lato: CGFloat { rientrata ? Filo.avatarPiccolo : Filo.avatar }
    private var chi: RiferimentoPersona? {
        diCasa ? RiferimentoPersona(username: commento.author.username, instanceKey: nil) : nil
    }
    /// Dove cominciano il testo e i pulsanti.
    private var rientro: CGFloat {
        switch forma {
        case .piena: Filo.testo
        case .rientrata: Filo.testoPiccolo
        case .aperta: Filo.margine
        }
    }

    var body: some View {
        switch forma {
        case .aperta: riga
        case .piena:
            riga
                .background(alignment: .topLeading) { if linea { LineaFilo() } }
                .apre(apre, etichetta: etichetta)
        case let .rientrata(continua):
            riga
                .background {
                    GomitoFilo(arrivo: 8 + Filo.avatarPiccolo / 2, continua: continua)
                        .stroke(Tema.bordo, style: StrokeStyle(lineWidth: 2, lineCap: .round))
                        .accessibilityHidden(true)
                }
                .apre(apre, etichetta: etichetta)
        }
    }

    private var etichetta: String {
        "\(commento.author.displayName). \(commento.deleted ? Frasi.t("commento.eliminato") : commento.body)"
    }

    private var riga: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(alignment: forma == .aperta ? .center : .top, spacing: rientrata ? 10 : Filo.spazio) {
                avatar
                    .padding(.top, forma == .piena ? Filo.scarto : 0)
                VStack(alignment: .leading, spacing: 3) {
                    IntestazioneFilo(nome: commento.author.displayName, persona: chi, autore: autore,
                                     quando: commento.createdAt) {
                        if !commento.deleted { menu }
                    }
                    if forma != .aperta { testo }
                }
            }
            if forma == .aperta { testo.padding(.top, 12) }
            if commento.deleted {
                Color.clear.frame(height: 8)
            } else {
                azioni
            }
        }
        .padding(.leading, rientrata ? Filo.testo : Filo.margine)
        .padding(.trailing, Filo.margine)
        .padding(.top, rientrata ? 8 : Filo.sopra)
        .padding(.bottom, rientrata ? 2 : 8)
    }

    @ViewBuilder
    private var avatar: some View {
        let disegno = Avatar(nome: commento.author.displayName, chiave: commento.author.username,
                             lato: lato, foto: commento.author.avatarId)
        if let chi {
            NavigationLink(value: chi) { disegno }
                .buttonStyle(.plain)
                .accessibilityHidden(true)
        } else {
            disegno.allowsHitTesting(false)
        }
    }

    private var testo: some View {
        VStack(alignment: .leading, spacing: 4) {
            if commento.deleted {
                Text(Frasi.t("commento.eliminato"))
                    .font(Filo.carattere)
                    .italic()
                    .foregroundStyle(Tema.testoTenue)
            } else {
                if commento.hidden {
                    Text(commento.body.isEmpty ? Frasi.t("commento.nascosto.vuoto") : Frasi.t("commento.nascosto.visibile"))
                        .font(Filo.conto)
                        .foregroundStyle(Tema.testoTenue)
                }
                if !commento.body.isEmpty {
                    if forma == .aperta {
                        Text(Collegamenti.vivi(commento.body))
                            .textSelection(.enabled)
                            .tint(Tema.rete)
                            .modifier(ParoleFilo())
                    } else {
                        Text(commento.body).modifier(ParoleFilo())
                    }
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .allowsHitTesting(forma == .aperta)
        .accessibilityHidden(forma != .aperta)
    }

    private var menu: some View {
        PuntiniFilo(etichetta: Frasi.t("commento.altre_azioni.etichetta", ["nome": commento.author.displayName])) {
            Section(QuandoPost.intera(commento.createdAt)) {
                if !commento.body.isEmpty {
                    Button {
                        UIPasteboard.general.string = commento.body
                    } label: {
                        Label(Frasi.t("app_ui.copia"), systemImage: "doc.on.doc")
                    }
                }
                if commento.canDelete && diCasa {
                    Button(role: .destructive, action: elimina) {
                        Label(Frasi.t("comune.elimina"), systemImage: "trash")
                    }
                }
            }
        }
    }

    private var azioni: some View {
        HStack(spacing: 8) {
            if diCasa {
                Button {
                    Task { await cuore() }
                } label: {
                    SegnoAzione(simbolo: commento.liked ? "heart.fill" : "heart",
                                acceso: commento.liked, conto: commento.likeCount)
                }
                .accessibilityLabel(commento.liked ? Frasi.t("post.togli_mi_piace") : Frasi.t("post.metti_mi_piace"))
                .accessibilityValue("\(commento.likeCount)")
                .sensoryFeedback(.impact(weight: .light), trigger: commento.liked)
            }
            Button(action: rispondi) {
                SegnoAzione(simbolo: SegnoAzione.fumetto, conto: quante)
            }
            .accessibilityLabel(Frasi.t("commento.rispondi"))
            .accessibilityValue(Frasi.n("post.commenti", quante))
            PulsanteCondividi(azione: condividi)
        }
        .buttonStyle(.plain)
        .padding(.leading, rientro - 8 - (rientrata ? Filo.testo : Filo.margine))
    }
}
