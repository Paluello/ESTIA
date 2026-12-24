// Il profilo di una persona, come lo vede chi lo apre, nella forma del design
// del 22/12/2026: il nome grande e la foto, la sua Casa che si apre, e sotto
// due mucchi separati: ciò che sta in Casa e ciò che va in Rete, ognuno col suo
// bollino e con una riga che dice chi lo legge. Le foto si guardano anche a
// griglia. Di chi abita un'altra Casa si vede solo la Rete.
//
// Non c'è un conteggio dei post, ed è voluto: i post si dividono fra Casa e
// Rete, e un numero solo mentirebbe su tutte e due (`PersonView`).

import SwiftUI

struct SchermataPersona: View {
    @EnvironmentObject private var casa: Casa
    @EnvironmentObject private var sociale: Sociale
    @AppStorage(Lente.chiave) private var lente: Lente = .istanza

    let chi: RiferimentoPersona
    /// È la radice della scheda Profilo: lì sta l'ingranaggio.
    var radice = false

    enum Vista: CaseIterable {
        case post, foto
        var nome: String { self == .post ? Frasi.t("app_ios.profilo.post") : Frasi.t("app_ios.profilo.foto") }
    }

    private static var vistaIniziale: Vista {
        #if DEBUG
        if Demo.schermata == "profilo-foto" { return .foto }
        #endif
        return .post
    }

    @State private var persona: PersonaVista?
    @State private var post: [Post] = []
    @State private var cursore: String?
    @State private var mancante: String?
    @State private var carico = true
    @State private var errore: String?
    @State private var nota: String?
    @State private var lavoro: String?
    @State private var vista: Vista = Self.vistaIniziale
    @State private var modifica = false
    @Namespace private var rigaScheda
    @State private var elenco: ElencoRelazioni.Quale?
    /// Solo sul proprio: se chi chiede di seguirti entra subito.
    @State private var apertiAiFollow: Bool?

    private var remoto: Bool { chi.instanceKey != nil }
    /// Il mucchio che si guarda: di chi abita altrove c'è solo la Rete.
    private var scheda: Lente { remoto ? .rete : lente }
    private var mio: Bool { persona?.relazione == .seiTu }

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 0, pinnedViews: []) {
                if let persona {
                    testa(persona)
                        .padding(.horizontal, Filo.margine)
                        .padding(.top, 8)
                    if mio { richieste }
                    if let nota {
                        Nota(testo: nota).padding(.horizontal, Filo.margine).padding(.top, 10)
                    }
                    if let errore {
                        Nota(testo: errore, guasto: true).padding(.horizontal, Filo.margine).padding(.top, 10)
                    }
                    if let mancante {
                        Nota(testo: Frasi.t("profilo.mancante", [
                            "casa": mancante.isEmpty ? Frasi.t("profilo.quell_istanza") : mancante,
                        ]))
                        .padding(.horizontal, Filo.margine).padding(.top, 10)
                    }
                    schede
                    contenuto(persona)
                } else if carico {
                    ProgressView(Frasi.t("comune.carico"))
                        .font(Tema.corpo())
                        .frame(maxWidth: .infinity)
                        .padding(.top, 120)
                } else {
                    VStack(spacing: 16) {
                        Avviso(
                            titolo: Frasi.t("profilo.errore"),
                            testo: remoto ? Frasi.t("profilo.errore.remoto") : ""
                        )
                        Button(Frasi.t("sicurezza.riprova")) { Task { await carica() } }
                            .modifier(PulsanteChiaro())
                    }
                    .padding(.top, 80)
                }
            }
            .colonna()
        }
        .background(Tema.sfondo)
        // Il nome sta già grande nella pagina: in alto resta per il pulsante
        // che torna, e per VoiceOver.
        .navigationTitle(persona?.displayName ?? chi.username)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .principal) { Color.clear.frame(width: 1, height: 1) }
            if radice {
                ToolbarItem(placement: .topBarTrailing) {
                    NavigationLink(value: PaginaEstia.impostazioni) {
                        Image(systemName: "gearshape")
                    }
                    .accessibilityLabel(Frasi.t("nav.impostazioni"))
                }
            }
        }
        .refreshable { await carica() }
        .task(id: "\(chi.username)|\(chi.instanceKey ?? "")|\(lente.rawValue)") { await carica() }
        // I post dell'altro mucchio non restano sotto il titolo sbagliato.
        .onChange(of: lente) { _, _ in
            guard !remoto else { return }
            post = []
            cursore = nil
            carico = true
        }
        .sheet(isPresented: $modifica) {
            SchermataModificaProfilo(salvato: { Task { await carica() } })
        }
        .sheet(item: $elenco) { quale in
            ElencoRelazioni(quale: quale)
        }
        .onReceive(NovitaPost.canale) { novita in
            switch novita {
            case let .cambiato(nuovo):
                if let i = post.firstIndex(where: { $0.id == nuovo.id }) { post[i] = nuovo }
            case let .eliminato(id): post.removeAll { $0.id == id }
            case .commenti: break
            }
        }
    }

    // MARK: La testa

    private func testa(_ p: PersonaVista) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(alignment: .center, spacing: 14) {
                VStack(alignment: .leading, spacing: 4) {
                    Text(p.displayName)
                        .font(Tema.titolo(31, relativo: .largeTitle))
                        .tracking(-0.5)
                        .foregroundStyle(Tema.testo)
                        .fixedSize(horizontal: false, vertical: true)
                        .accessibilityAddTraits(.isHeader)
                    HStack(spacing: 6) {
                        Text("@\(p.username)")
                            .lineLimit(1)
                        if mio, apertiAiFollow == false {
                            Image(systemName: "lock.fill")
                                .font(.caption)
                                .accessibilityLabel(Frasi.t("app_ui.profilo.chiuso"))
                        }
                    }
                    .font(Tema.corpo(.callout))
                    .foregroundStyle(Tema.testoTenue)
                }
                Spacer(minLength: 0)
                Avatar(nome: p.displayName, chiave: p.username, lato: 84, foto: p.avatarId)
            }
            rigaCasa(p)
            if !p.bio.isEmpty {
                Text(p.bio)
                    .font(Tema.misura(18))
                    .lineSpacing(3)
                    .foregroundStyle(Tema.testo)
                    .fixedSize(horizontal: false, vertical: true)
            }
            if !remoto { conti(p) }
            if !mio, let stretta = p.stretta {
                BloccoStretta(chi: chi, persona: p, iniziale: stretta, cambiata: { Task { await carica() } })
                    .id("\(chi.chiaveFollow)|\(chi.username)")
            }
            azione(p)
        }
    }

    /// La Casa da cui viene la persona: si apre, la propria come le altre.
    private func rigaCasa(_ p: PersonaVista) -> some View {
        let vicina = p.remoto.map { CasaVicina(chiave: $0.instanceKey, nome: $0.istanza) }
        let chiave = vicina?.chiave ?? casa.istanza?.publicKey
        return NavigationLink(value: vicina.map(PaginaEstia.vicina) ?? .casa) {
            HStack(spacing: 9) {
                if let chiave {
                    Piastrella(chiave: chiave, lato: 26)
                }
                Text(vicina?.nome ?? casa.nomeIstanza)
                    .font(Tema.corpo(.callout))
                    .foregroundStyle(Tema.testo)
                    .lineLimit(1)
                Freccetta()
            }
            .frame(minHeight: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    /// Quanti ti seguono e quanti ne segui: gli elenchi si aprono solo sul
    /// proprio profilo, e solo lì sembrano pulsanti.
    private func conti(_ p: PersonaVista) -> some View {
        HStack(spacing: 20) {
            if mio {
                Button { elenco = .follower } label: {
                    conto(p.followerCount, Frasi.n("app_ui.ti_seguono", p.followerCount))
                }
                Button { elenco = .seguiti } label: {
                    conto(p.followingCount, Frasi.t("app_ui.ne_segui"))
                }
            } else {
                conto(p.followerCount, Frasi.n("app_ui.la_seguono", p.followerCount))
                conto(p.followingCount, Frasi.t("app_ui.ne_segue"))
            }
        }
        .buttonStyle(.plain)
        .font(Tema.corpo(.callout))
        .foregroundStyle(Tema.testo)
    }

    private func conto(_ n: Int, _ etichetta: String) -> some View {
        (Text("\(n) ").fontWeight(.bold) + Text(etichetta))
            .lineLimit(1)
            .frame(minHeight: 44)
            .contentShape(Rectangle())
    }

    @ViewBuilder
    private func azione(_ p: PersonaVista) -> some View {
        Group {
            if puoScrivere(p) {
                // Uno solo dei due è scuro: finché non la si segue, è «Segui».
                if p.relazione == .nessuna {
                    scriviLe(p).buttonStyle(PulsanteLargoTenue())
                } else {
                    scriviLe(p).buttonStyle(PulsanteLargoScuro())
                }
            }
            switch p.relazione {
            case .seiTu:
                Button(Frasi.t("profilo.modifica")) { modifica = true }
                    .buttonStyle(PulsanteLargoTenue())
            case .seguito:
                if remoto && p.leggibile == false {
                    Button(lavoro == "lettura" ? Frasi.t("profilo.attivo_lettura") : Frasi.t("profilo.attiva_lettura")) {
                        Task { await agisci("lettura", detto: Frasi.t("profilo.lettura_attivata")) {
                            _ = try await sociale.segui(chi, casa: casa)
                        } }
                    }
                    .buttonStyle(PulsanteLargoScuro())
                }
                Button(lavoro == "smetti" ? Frasi.t("profilo.smetto_breve") : Frasi.t("profilo.smetti")) {
                    Task { await agisci("smetti", detto: Frasi.t("profilo.non_la_segui")) {
                        if sociale.relazioni == nil { await sociale.caricaRelazioni(casa) }
                        try await sociale.smetti(chi, casa: casa)
                    } }
                }
                .buttonStyle(PulsanteLargoTenue())
            case .inAttesa:
                Button(Frasi.t("profilo.richiesta_in_attesa")) {}
                    .buttonStyle(PulsanteLargoTenue())
                    .disabled(true)
            case .nessuna:
                Button(lavoro == "segui" ? Frasi.t("profilo.mando_richiesta") : Frasi.t("profilo.segui")) {
                    Task { await agisci("segui", detto: Frasi.t("profilo.richiesta_mandata")) {
                        _ = try await sociale.segui(chi, casa: casa)
                    } }
                }
                .buttonStyle(PulsanteLargoScuro())
            }
        }
        .disabled(lavoro != nil)
    }

    private func scriviLe(_ p: PersonaVista) -> some View {
        Button {
            sociale.scriviA = Destinatario(
                username: chi.username, casa: chi.instanceKey, nome: p.displayName,
                foto: remoto ? nil : p.avatarId
            )
        } label: {
            Label(Frasi.t("profilo.invia_messaggio"), systemImage: "paperplane")
        }
    }

    /// Ci si può scrivere: la mano è stretta, o si abita la stessa Casa
    /// (ADR 0053).
    private func puoScrivere(_ p: PersonaVista) -> Bool {
        guard p.relazione != .seiTu, let s = p.stretta else { return false }
        return s.stato == "stretta" || s.base
    }

    /// Chi vuole seguirti, sul tuo profilo: si accetta o si rifiuta da qui.
    @ViewBuilder
    private var richieste: some View {
        let inAttesa = sociale.relazioni?.followers.filter { $0.state == "in_attesa" } ?? []
        if !inAttesa.isEmpty {
            VStack(alignment: .leading, spacing: 10) {
                Text(Frasi.t("profilo.vogliono_seguirti"))
                    .font(Tema.corpo(.headline, peso: .bold))
                    .foregroundStyle(Tema.testo)
                ForEach(inAttesa) { f in
                    HStack(spacing: 10) {
                        Avatar(nome: f.username, chiave: f.username, lato: 36)
                        VStack(alignment: .leading, spacing: 1) {
                            Text("@\(f.username)")
                                .font(Tema.corpo(.subheadline, peso: .semibold))
                            Text(f.instanceKey == "locale"
                                ? Frasi.t("profilo.da_questa_istanza")
                                : Frasi.t("profilo.da_altra_istanza", ["chiave": String(f.instanceKey.prefix(16))]))
                                .font(Tema.corpo(.caption))
                                .foregroundStyle(Tema.testoTenue)
                                .lineLimit(2)
                        }
                        Spacer(minLength: 0)
                        Button(lavoro == "accetta:\(f.id)" ? Frasi.t("profilo.accetto") : Frasi.t("profilo.accetta")) {
                            Task { await agisci("accetta:\(f.id)", detto: Frasi.t("profilo.ora_ti_segue", ["utente": f.username])) {
                                try await casa.esegui("POST", "/api/v1/profile/followers/\(Percorso.pezzo(f.id))/accetta")
                            } }
                        }
                        .modifier(PulsantePieno())
                        .controlSize(.small)
                        Button(lavoro == "rifiuta:\(f.id)" ? Frasi.t("profilo.rifiuto") : Frasi.t("profilo.rifiuta")) {
                            Task { await agisci("rifiuta:\(f.id)", detto: Frasi.t("profilo.richiesta_rifiutata")) {
                                try await casa.esegui("DELETE", "/api/v1/profile/followers/\(Percorso.pezzo(f.id))")
                            } }
                        }
                        .modifier(PulsanteChiaro())
                        .controlSize(.small)
                    }
                    .font(Tema.corpo(.footnote, peso: .semibold))
                    .disabled(lavoro != nil)
                }
            }
            .padding(14)
            .background(Tema.superficie2, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .padding(.horizontal, Filo.margine)
            .padding(.top, 14)
        }
    }

    // MARK: I post

    /// L'interruttore Casa | Rete con sotto chi legge, e poi le due schede a
    /// tutta larghezza, come in Threads: i post, o le sole foto. La riga sotto
    /// quella accesa ha il colore del mucchio che si guarda.
    private var schede: some View {
        VStack(alignment: .leading, spacing: 0) {
            Group {
                if remoto {
                    HStack(spacing: 8) {
                        Bollino(lente: .rete, lato: 24)
                        Text(Frasi.t("app_ui.rete"))
                            .font(Tema.titolo(24, relativo: .title2))
                            .foregroundStyle(Tema.testo)
                    }
                    .frame(minHeight: 44)
                    .accessibilityElement(children: .combine)
                    .accessibilityAddTraits(.isHeader)
                } else {
                    InterruttoreLente(lente: $lente)
                }
                Text(chiLegge)
                    .font(Tema.corpo(.footnote))
                    .foregroundStyle(Tema.testoTenue)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.top, 8)
            }
            .padding(.horizontal, Filo.margine)
            HStack(spacing: 0) {
                ForEach(Vista.allCases, id: \.self) { v in
                    Button {
                        withAnimation(.snappy(duration: 0.25)) { vista = v }
                    } label: {
                        Text(v.nome)
                            .font(Filo.nome)
                            .foregroundStyle(vista == v ? Tema.testo : Tema.testoTenue)
                            .frame(maxWidth: .infinity, minHeight: 46)
                            .overlay(alignment: .bottom) {
                                if vista == v {
                                    Rectangle()
                                        .fill(Tema.pieno(scheda))
                                        .frame(height: 2)
                                        .matchedGeometryEffect(id: "scheda", in: rigaScheda)
                                }
                            }
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(vista == v ? .isSelected : [])
                }
            }
            .padding(.top, 8)
            Divider().overlay(Tema.bordo)
        }
        .padding(.top, 20)
    }

    /// Chi può leggere il mucchio che si sta guardando.
    private var chiLegge: String {
        let nome = persona?.displayName ?? chi.username
        if remoto { return Frasi.t("app_ui.legge.fuori", ["nome": nome]) }
        if scheda == .istanza {
            return mio
                ? Frasi.n("app_ui.legge.casa_mia", casa.istanza?.memberCount ?? 0, ["casa": casa.nomeIstanza])
                : Frasi.t("app_ui.legge.casa", ["casa": casa.nomeIstanza])
        }
        return mio ? Frasi.t("app_ui.legge.rete_mia") : Frasi.t("app_ui.legge.rete", ["nome": nome])
    }

    @ViewBuilder
    private func contenuto(_ p: PersonaVista) -> some View {
        if post.isEmpty {
            if carico {
                ProgressView().frame(maxWidth: .infinity).padding(40)
            } else if mancante == nil {
                vuoto(p)
            }
        } else if vista == .post {
            ForEach(post) { item in
                SchedaPost(post: item)
                Divider().overlay(Tema.bordo)
                    .onAppear {
                        if item.id == post.last?.id { Task { await ancora() } }
                    }
            }
        } else {
            griglia
        }
    }

    /// Tre colonne di quadrati, da bordo a bordo, come la griglia di
    /// Instagram. Un tocco apre il post.
    private var griglia: some View {
        let conFoto = post.filter { !$0.images.isEmpty }
        return VStack(spacing: 0) {
            if conFoto.isEmpty && cursore == nil {
                Text(Frasi.t("app_ui.nessuna_foto"))
                    .font(Tema.corpo())
                    .foregroundStyle(Tema.testoTenue)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, Filo.margine)
                    .padding(.vertical, 24)
            }
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 2), count: 3), spacing: 2) {
                ForEach(conFoto) { item in
                    riquadro(item)
                        .onAppear {
                            if item.id == conFoto.last?.id { Task { await ancora() } }
                        }
                }
            }
            if cursore != nil {
                ProgressView().padding(24)
            }
        }
        // I post di solo testo qui non si vedono: si continua a leggere finché
        // le foto riempiono lo schermo, o finché i post finiscono.
        .task(id: post.count) {
            if conFoto.count < 18, cursore != nil { await ancora() }
        }
    }

    private func riquadro(_ item: Post) -> some View {
        NavigationLink(value: PostAperto(post: item)) {
            Color.clear
                .aspectRatio(1, contentMode: .fit)
                .overlay {
                    ImmagineDellaCasa(
                        percorso: item.sorgente(item.images[0]).percorso(miniatura: true),
                        lato: 220
                    )
                }
                .clipped()
                .overlay(alignment: .topTrailing) {
                    if item.images.count > 1 {
                        Image(systemName: "square.on.square.fill")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(.white)
                            .shadow(color: .black.opacity(0.4), radius: 2)
                            .padding(7)
                            .accessibilityHidden(true)
                    }
                }
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(item.images[0].altText.isEmpty
            ? Frasi.t("post.immagine_di", ["nome": item.author.displayName])
            : item.images[0].altText)
    }

    private func vuoto(_ p: PersonaVista) -> some View {
        let chiuso = p.relazione == .nessuna && p.pubblico != true
        let titolo: String
        if remoto {
            titolo = chiuso ? Frasi.t("profilo.vuoto.chiedi")
                : p.leggibile == false ? Frasi.t("profilo.vuoto.lettura_non_attiva")
                : Frasi.t("profilo.vuoto.niente")
        } else if lente == .istanza {
            titolo = chiuso ? Frasi.t("profilo.vuoto.chiedi") : Frasi.t("profilo.vuoto.non_ha_scritto")
        } else {
            titolo = p.relazione == .seiTu ? Frasi.t("profilo.vuoto.tu_rete")
                : chiuso ? Frasi.t("profilo.vuoto.chiedi") : Frasi.t("profilo.vuoto.niente")
        }
        var testo = ""
        if remoto && chiuso { testo = Frasi.t("profilo.vuoto.privato_remoto") }
        if remoto && p.leggibile == false { testo = Frasi.t("profilo.vuoto.prova_mancante") }
        if !remoto && chiuso { testo = Frasi.t("profilo.vuoto.privato_locale") }
        return VStack(alignment: .leading, spacing: 8) {
            Text(titolo)
                .font(Tema.misura(21, relativo: .title3, peso: .bold))
                .foregroundStyle(Tema.testo)
            if !testo.isEmpty {
                Text(testo)
                    .font(Tema.corpo())
                    .foregroundStyle(Tema.testoTenue)
            }
            if p.relazione == .seiTu {
                Button(Frasi.t("nav.crea")) { sociale.scrivi() }
                    .buttonStyle(PulsanteLargoScuro())
                    .padding(.top, 8)
            }
        }
        .fixedSize(horizontal: false, vertical: true)
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, Filo.margine)
        .padding(.vertical, 24)
    }

    // MARK: Le richieste

    private var percorsoPersona: String {
        if let k = chi.instanceKey {
            return "/api/v1/remote/\(Percorso.pezzo(k))/\(Percorso.pezzo(chi.username))"
        }
        return "/api/v1/profiles/\(Percorso.pezzo(chi.username))"
    }

    private func percorsoPost(_ cursore: String?) -> String {
        if remoto {
            return Percorso.con("\(percorsoPersona)/posts", [("cursor", cursore)])
        }
        return Percorso.con("\(percorsoPersona)/posts", [("feed", lente.feed), ("cursor", cursore)])
    }

    private func carica() async {
        carico = true
        errore = nil
        mancante = nil
        defer { carico = false }
        async let relazioni: Void = sociale.caricaRelazioni(casa)
        do {
            let letta = try await casa.chiedi(PersonaVista.self, "GET", percorsoPersona)
            persona = letta
            if letta.relazione == .seiTu,
               let mio = try? await casa.chiedi(MioProfilo.self, "GET", "/api/v1/profile") {
                apertiAiFollow = mio.openFollows
            }
        } catch {
            if persona == nil {
                _ = await relazioni
                return
            }
            errore = Frasi.t("profilo.errore")
        }
        do {
            let pagina = try await casa.chiedi(PaginaBacheca.self, "GET", percorsoPost(nil))
            post = pagina.posts
            cursore = pagina.nextCursor
            if remoto { mancante = pagina.mancanti?.first?.istanza }
        } catch {
            post = []
            cursore = nil
        }
        _ = await relazioni
    }

    private func ancora() async {
        guard let attuale = cursore, lavoro != "ancora" else { return }
        lavoro = "ancora"
        defer { lavoro = nil }
        do {
            let pagina = try await casa.chiedi(PaginaBacheca.self, "GET", percorsoPost(attuale))
            let visti = Set(post.map(\.id))
            post.append(contentsOf: pagina.posts.filter { !visti.contains($0.id) })
            cursore = pagina.nextCursor
        } catch {
            // Passando da una scheda all'altra la domanda si annulla.
            guard !Task.isCancelled else { return }
            errore = Frasi.errore(error, ripiego: Frasi.t("profilo.errore_altri"))
        }
    }

    private func agisci(_ id: String, detto: String, _ azione: () async throws -> Void) async {
        nota = nil
        errore = nil
        lavoro = id
        defer { lavoro = nil }
        do {
            try await azione()
            await carica()
            nota = detto
        } catch {
            errore = Frasi.errore(error, ripiego: Frasi.t("comune.non_ha_funzionato"))
        }
    }
}

/// Chi segui, o chi ti segue: dal proprio profilo, toccando i numeri.
struct ElencoRelazioni: View {
    enum Quale: String, Identifiable {
        case seguiti, follower
        var id: String { rawValue }
    }

    @EnvironmentObject private var casa: Casa
    @EnvironmentObject private var sociale: Sociale
    @Environment(\.dismiss) private var chiudi
    let quale: Quale

    private struct Riga: Identifiable {
        let id: String
        let username: String
        let instanceKey: String
        let nota: String
    }

    private var righe: [Riga] {
        guard let r = sociale.relazioni else { return [] }
        switch quale {
        case .seguiti:
            return r.following.map { s in
                var nota = s.instanceKey == "locale" ? Frasi.t("profilo.su_questa_istanza") : Frasi.t("profilo.su_altra_istanza")
                if s.state == "in_attesa" { nota += Frasi.t("profilo.in_attesa") }
                if s.state == "accettato" && !s.leggibile { nota += Frasi.t("profilo.lettura_non_attiva") }
                return Riga(id: s.id, username: s.username, instanceKey: s.instanceKey, nota: nota)
            }
        case .follower:
            return r.followers.filter { $0.state == "accettato" }.map { f in
                Riga(id: f.id, username: f.username, instanceKey: f.instanceKey,
                     nota: f.instanceKey == "locale" ? Frasi.t("profilo.su_questa_istanza") : Frasi.t("profilo.su_altra_istanza"))
            }
        }
    }

    var body: some View {
        NavigationStack {
            List {
                if righe.isEmpty {
                    Text(quale == .seguiti ? Frasi.t("profilo.non_segui_nessuno") : Frasi.t("profilo.nessuno_ti_segue"))
                        .font(Tema.corpo())
                        .foregroundStyle(Tema.testoTenue)
                        .listRowBackground(Tema.superficie)
                }
                ForEach(righe) { r in
                    let suo = r.instanceKey == "locale" ? nil : r.instanceKey
                    NavigationLink(value: RiferimentoPersona(username: r.username, instanceKey: suo)) {
                        HStack(spacing: 12) {
                            AvatarConCasa(nome: r.username, chiave: r.username, lato: 44, casa: suo)
                            VStack(alignment: .leading, spacing: 2) {
                                Text("@\(r.username)")
                                    .font(Tema.corpo(.body, peso: .semibold))
                                    .foregroundStyle(Tema.testo)
                                Text(r.nota)
                                    .font(Tema.corpo(.footnote))
                                    .foregroundStyle(Tema.testoTenue)
                            }
                        }
                    }
                    .listRowBackground(Tema.superficie)
                }
            }
            .listStyle(.plain)
            .scrollContentBackground(.hidden)
            .background(Tema.sfondo)
            .navigationTitle(quale == .seguiti
                ? Frasi.n("profilo.seguiti", sociale.relazioni?.following.count ?? 0)
                : Frasi.n("profilo.follower", righe.count))
            .navigationBarTitleDisplayMode(.inline)
            .destinazioniEstia()
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button { chiudi() } label: { Image(systemName: "xmark") }
                        .accessibilityLabel(Frasi.t("comune.chiudi"))
                }
            }
            .task { await sociale.caricaRelazioni(casa) }
        }
        .presentationDetents([.large])
    }
}

/// La stretta di mano con questa persona (ADR 0053). Tre gradini: si segue,
/// ci si segue a vicenda, ci si stringe la mano. Solo l'ultimo apre la chat
/// fra Case diverse e i gruppi. Chi abita la stessa Casa ha la stretta di
/// base, e qui non c'è niente da dire. Il sì si dà in una pagina sua, dove i
/// due pavimenti si toccano.
struct BloccoStretta: View {
    @EnvironmentObject private var casa: Casa
    let chi: RiferimentoPersona
    let persona: PersonaVista
    /// La stretta è cambiata: il profilo si rilegge, perché da lei dipende se
    /// ci si può scrivere.
    let cambiata: () -> Void
    @State private var stretta: Stretta
    @State private var lavoro = false
    @State private var errore: String?
    @State private var chiediSciogli = false
    @State private var pagina = false

    init(chi: RiferimentoPersona, persona: PersonaVista, iniziale: Stretta, cambiata: @escaping () -> Void) {
        self.chi = chi
        self.persona = persona
        self.cambiata = cambiata
        _stretta = State(initialValue: iniziale)
    }

    private var testo: String {
        let n = ["nome": persona.displayName]
        switch stretta.stato {
        case "stretta":
            if let il = stretta.il, let quando = Quando.data(il) {
                return Frasi.t("stretta.stretta_da", [
                    "quando": quando.formatted(.dateTime.month(.wide).year().locale(Quando.luogo)),
                ])
            }
            return Frasi.t("stretta.stretta")
        case "tesa": return Frasi.t("stretta.tesa", n)
        case "ricevuta": return Frasi.t("stretta.ricevuta", n)
        case "possibile": return Frasi.t("stretta.possibile")
        default: return Frasi.t("stretta.nessuna")
        }
    }

    var body: some View {
        if !stretta.base {
            VStack(alignment: .leading, spacing: 8) {
                if stretta.stato == "possibile" || stretta.stato == "ricevuta" {
                    Button {
                        pagina = true
                    } label: {
                        Label(Frasi.t("stretta.stringi"), systemImage: "hand.raised")
                    }
                    .buttonStyle(PulsanteLargoScuro())
                }
                HStack(alignment: .firstTextBaseline, spacing: 12) {
                    Text(testo)
                        .font(Tema.corpo(.subheadline))
                        .foregroundStyle(Tema.testoTenue)
                        .fixedSize(horizontal: false, vertical: true)
                    Spacer(minLength: 0)
                    if stretta.stato == "tesa" {
                        Button(Frasi.t("stretta.ritira")) { fai("/api/v1/strette/sciogli") }
                    } else if stretta.stato == "stretta" {
                        Button(Frasi.t("stretta.sciogli")) { chiediSciogli = true }
                    }
                }
                .font(Tema.corpo(.subheadline, peso: .bold))
                .foregroundStyle(Tema.testo)
                .buttonStyle(.plain)
                if let errore {
                    Text(errore)
                        .font(Tema.corpo(.footnote))
                        .foregroundStyle(Tema.pericolo)
                }
            }
            .disabled(lavoro)
            .confirmationDialog(
                Frasi.t("app_ui.sciogli.titolo", ["nome": persona.displayName]),
                isPresented: $chiediSciogli, titleVisibility: .visible
            ) {
                Button(Frasi.t("stretta.sciogli"), role: .destructive) { fai("/api/v1/strette/sciogli") }
                Button(Frasi.t("comune.annulla"), role: .cancel) {}
            } message: {
                Text(Frasi.t("app_ui.sciogli.testo"))
            }
            .fullScreenCover(isPresented: $pagina) {
                SchermataStretta(chi: chi, persona: persona, fatta: { stretta = $0; cambiata() })
                    .environmentObject(casa)
            }
        }
    }

    private func fai(_ percorso: String) {
        guard !lavoro else { return }
        lavoro = true
        errore = nil
        Task {
            defer { lavoro = false }
            do {
                stretta = try await casa.chiedi(
                    Stretta.self, "POST", percorso,
                    corpo: RichiestaFollow(instanceKey: chi.chiaveFollow, username: chi.username)
                )
                cambiata()
            } catch {
                errore = Frasi.errore(error, ripiego: Frasi.t("comune.non_ha_funzionato"))
            }
        }
    }
}
