// Il profilo di una persona, come lo vede chi lo apre (`Profilo.tsx`), nella
// forma dello studio del 28/11/2026: il nome grande a sinistra e la foto a
// destra, come Threads; sotto il nome la Casa con la sua piastrella; i numeri
// piccoli; le schede Post e Foto, con le foto a griglia come Instagram. Il
// proprio ha in più «Modifica profilo» e le richieste di chi vuole seguirti.
//
// Non c'è un conteggio dei post, ed è voluto: i post si dividono fra Casa e
// Rete, e un numero solo mentirebbe su tutte e due (`PersonView`).

import SwiftUI
import UIKit

struct SchermataPersona: View {
    @EnvironmentObject private var casa: Casa
    @EnvironmentObject private var sociale: Sociale
    @AppStorage(Lente.chiave) private var lente: Lente = .istanza

    @EnvironmentObject private var chat: ElencoChat

    let chi: RiferimentoPersona
    /// È la radice della scheda Profilo: lì sta l'ingranaggio.
    var radice = false
    /// Aperto dalla chat con questa persona: «Invia un messaggio» non serve.
    var nellaChat = false

    enum Vista: String, CaseIterable, Identifiable {
        case post, foto
        var id: String { rawValue }
    }

    @State private var persona: PersonaVista?
    @State private var post: [Post] = []
    @State private var cursore: String?
    @State private var mancante: String?
    @State private var carico = true
    @State private var errore: String?
    @State private var nota: String?
    @State private var lavoro: String?
    @State private var vista: Vista = .post
    @State private var modifica = false
    @State private var elenco: ElencoRelazioni.Quale?
    @State private var visore: (post: Post, indice: Int)?
    /// Solo sul proprio: se chi chiede di seguirti entra subito.
    @State private var apertiAiFollow: Bool?
    @State private var chiediSmetti = false

    private var remoto: Bool { chi.instanceKey != nil }
    private var mio: Bool { persona?.relazione == .seiTu }

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 0, pinnedViews: []) {
                if let persona {
                    testa(persona)
                        .padding(.horizontal, 16)
                        .padding(.top, 8)
                    if mio { richieste }
                    if let nota {
                        Nota(testo: nota).padding(.horizontal, 16).padding(.top, 10)
                    }
                    if let errore {
                        Nota(testo: errore, guasto: true).padding(.horizontal, 16).padding(.top, 10)
                    }
                    if let mancante {
                        Nota(testo: Frasi.t("profilo.mancante", [
                            "casa": mancante.isEmpty ? Frasi.t("profilo.quell_istanza") : mancante,
                        ]))
                        .padding(.horizontal, 16).padding(.top, 10)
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
                        Avviso(titolo: Frasi.t("profilo.errore"), testo: remoto ? Frasi.t("profilo.errore.remoto") : "")
                        Button(Frasi.t("sicurezza.riprova")) { Task { await carica() } }
                            .modifier(PulsanteChiaro())
                    }
                    .padding(.top, 80)
                }
            }
        }
        .background(Tema.sfondo)
        .navigationTitle(persona?.displayName ?? chi.username)
        .navigationBarTitleDisplayMode(.inline)
        .refreshable { await carica() }
        .toolbar { menuPersona }
        .confirmationDialog(
            Frasi.t("profilo.smetti_di_seguire", ["utente": chi.username]),
            isPresented: $chiediSmetti,
            titleVisibility: .visible
        ) {
            Button(Frasi.t("profilo.smetti"), role: .destructive) {
                Task { await agisci("smetti", detto: Frasi.t("profilo.non_la_segui")) {
                    if sociale.relazioni == nil { await sociale.caricaRelazioni(casa) }
                    try await sociale.smetti(chi, casa: casa)
                } }
            }
            Button(Frasi.t("comune.annulla"), role: .cancel) {}
        }
        .task(id: "\(chi.username)|\(chi.instanceKey ?? "")|\(lente.rawValue)") { await carica() }
        .sheet(isPresented: $modifica) {
            SchermataModificaProfilo(salvato: { Task { await carica() } })
        }
        .sheet(item: $elenco) { quale in
            ElencoRelazioni(quale: quale)
        }
        .fullScreenCover(isPresented: Binding(get: { visore != nil }, set: { if !$0 { visore = nil } })) {
            if let visore {
                VisoreImmagini(post: visore.post, iniziale: visore.indice)
            }
        }
    }

    // MARK: La testa

    private func testa(_ p: PersonaVista) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .top, spacing: 14) {
                VStack(alignment: .leading, spacing: 6) {
                    Text(p.displayName)
                        .font(Tema.titolo(28, relativo: .title))
                        .foregroundStyle(Tema.testo)
                        .fixedSize(horizontal: false, vertical: true)
                    HStack(spacing: 8) {
                        Text("@\(p.username)")
                            .font(Tema.corpo(.subheadline))
                            .foregroundStyle(Tema.testoTenue)
                            .lineLimit(1)
                        pillolaCasa(p)
                        if mio, let aperti = apertiAiFollow, !aperti {
                            Image(systemName: "lock.fill")
                                .font(.caption)
                                .foregroundStyle(Tema.testoTenue)
                                .accessibilityLabel(Frasi.t("app_ui.profilo.chiuso"))
                        }
                    }
                }
                Spacer(minLength: 0)
                Avatar(nome: p.displayName, chiave: p.username, lato: 76, foto: p.avatarId)
            }
            if !mio, let stretta = p.stretta {
                BloccoStretta(chi: chi, nome: p.displayName, iniziale: stretta) {
                    Task { await carica() }
                }
                .id("\(chi.chiaveFollow)|\(chi.username)|\(stretta.stato)")
            }
            if !p.bio.isEmpty {
                Text(p.bio)
                    .font(Tema.corpo())
                    .foregroundStyle(Tema.testo)
                    .fixedSize(horizontal: false, vertical: true)
            }
            if !remoto {
                HStack(spacing: 4) {
                    conto(p.followerCount, Frasi.t("app_ios.profilo.follower")) {
                        if mio { elenco = .follower }
                    }
                    Text("·").foregroundStyle(Tema.testoTenue).accessibilityHidden(true)
                    conto(p.followingCount, Frasi.t("app_ios.profilo.seguiti")) {
                        if mio { elenco = .seguiti }
                    }
                    if let quando = Quando.data(p.createdAt) {
                        Text("· " + Frasi.t("profilo.da_quando", [
                            "quando": quando.formatted(.dateTime.month(.wide).year().locale(Quando.luogo)),
                        ]))
                        .lineLimit(1)
                    }
                }
                .font(Tema.corpo(.footnote))
                .foregroundStyle(Tema.testoTenue)
            }
            azione(p)
        }
    }

    /// La Casa da cui viene la persona: piastrella e nome. La propria si apre.
    @ViewBuilder
    private func pillolaCasa(_ p: PersonaVista) -> some View {
        if let r = p.remoto {
            HStack(spacing: 5) {
                Piastrella(chiave: r.instanceKey, lato: 18)
                Text(r.istanza.isEmpty ? "\(r.instanceKey.prefix(10))…" : r.istanza)
                    .lineLimit(1)
            }
            .font(Tema.corpo(.caption, peso: .semibold))
            .foregroundStyle(Tema.testo)
            .padding(.leading, 3)
            .padding(.trailing, 9)
            .frame(height: 26)
            .background(Tema.superficie2, in: Capsule())
            .accessibilityElement(children: .combine)
            .accessibilityLabel(Frasi.t("profilo.da_casa", ["casa": r.istanza]))
        } else {
            NavigationLink(value: PaginaEstia.casa) {
                HStack(spacing: 5) {
                    if let chiave = casa.istanza?.publicKey {
                        Piastrella(chiave: chiave, lato: 18)
                    }
                    Text(casa.nomeIstanza).lineLimit(1)
                }
                .font(Tema.corpo(.caption, peso: .semibold))
                .foregroundStyle(Tema.testo)
                .padding(.leading, 3)
                .padding(.trailing, 9)
                .frame(height: 26)
                .background(Tema.superficie2, in: Capsule())
            }
            .buttonStyle(.plain)
        }
    }

    private func conto(_ n: Int, _ etichetta: String, tocca: @escaping () -> Void) -> some View {
        Button(action: tocca) {
            (Text("\(n) ").fontWeight(.semibold).foregroundColor(Tema.testo) + Text(etichetta))
                .lineLimit(1)
                .frame(minHeight: 32)
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .combine)
    }

    @ViewBuilder
    private func azione(_ p: PersonaVista) -> some View {
        let occupato = lavoro != nil
        switch p.relazione {
        case .seiTu:
            Button {
                modifica = true
            } label: {
                Text(Frasi.t("profilo.modifica"))
                    .font(Tema.corpo(.subheadline, peso: .semibold))
                    .frame(maxWidth: .infinity)
            }
            .modifier(PulsanteChiaro())
            .controlSize(.large)
        case .seguito:
            VStack(spacing: 10) {
                HStack(spacing: 10) {
                    // «Segui già» al posto di «Smetti»: toccandolo si chiede
                    // conferma, e smettere sta anche nel menu in alto.
                    Button {
                        chiediSmetti = true
                    } label: {
                        Label(
                            lavoro == "smetti" ? Frasi.t("profilo.smetto_breve") : Frasi.t("profilo.segui_gia"),
                            systemImage: "checkmark"
                        )
                        .font(Tema.corpo(.subheadline, peso: .semibold))
                        .frame(maxWidth: .infinity)
                    }
                    .modifier(PulsanteChiaro())
                    if puoScrivere(p) { pulsanteMessaggio(pieno: true) }
                }
                if remoto && p.leggibile == false {
                    Button {
                        Task { await agisci("lettura", detto: Frasi.t("profilo.lettura_attivata")) {
                            _ = try await sociale.segui(chi, casa: casa)
                        } }
                    } label: {
                        Text(lavoro == "lettura" ? Frasi.t("profilo.attivo_lettura") : Frasi.t("profilo.attiva_lettura"))
                            .font(Tema.corpo(.subheadline, peso: .semibold))
                            .frame(maxWidth: .infinity)
                    }
                    .modifier(PulsantePieno())
                }
            }
            .controlSize(.large)
            .disabled(occupato)
        case .inAttesa:
            HStack(spacing: 10) {
                Button {} label: {
                    Text(Frasi.t("profilo.richiesta_in_attesa"))
                        .font(Tema.corpo(.subheadline, peso: .semibold))
                        .frame(maxWidth: .infinity)
                }
                .modifier(PulsanteChiaro())
                .disabled(true)
                if puoScrivere(p) { pulsanteMessaggio(pieno: false) }
            }
            .controlSize(.large)
        case .nessuna:
            HStack(spacing: 10) {
                Button {
                    Task { await agisci("segui", detto: Frasi.t("profilo.richiesta_mandata")) {
                        _ = try await sociale.segui(chi, casa: casa)
                    } }
                } label: {
                    Text(lavoro == "segui" ? Frasi.t("profilo.mando_richiesta") : Frasi.t("profilo.segui"))
                        .font(Tema.corpo(.subheadline, peso: .semibold))
                        .frame(maxWidth: .infinity)
                }
                .modifier(PulsantePieno())
                if puoScrivere(p) { pulsanteMessaggio(pieno: false) }
            }
            .controlSize(.large)
            .disabled(occupato)
        }
    }

    /// Ci si può scrivere: la mano è stretta, o si abita la stessa Casa
    /// (ADR 0053). Dentro la chat il pulsante non serve.
    private func puoScrivere(_ p: PersonaVista) -> Bool {
        guard !nellaChat, let s = p.stretta else { return false }
        return s.stato == "stretta" || s.base
    }

    private func pulsanteMessaggio(pieno: Bool) -> some View {
        Button {
            chat.scriviA = PersonaDaInvitare(username: chi.username, casa: chi.instanceKey)
        } label: {
            Label(Frasi.t("profilo.invia_messaggio"), systemImage: "paperplane")
                .font(Tema.corpo(.subheadline, peso: .semibold))
                .frame(maxWidth: .infinity)
        }
        .modifier(PulsanteVariabile(pieno: pieno))
    }

    /// Il menu in alto a destra sul profilo di un altro: la stretta di mano
    /// con la data e «Sciogli», smettere di seguire, copiare il nome.
    @ToolbarContentBuilder
    private var menuPersona: some ToolbarContent {
        if let p = persona, !mio {
            ToolbarItem(placement: .topBarTrailing) {
                Menu {
                    if let s = p.stretta, s.stato == "stretta" || s.base {
                        Section(testoStretta(s)) {
                            if s.stato == "stretta" {
                                Button(Frasi.t("stretta.sciogli_la_stretta"), systemImage: "hand.raised.slash", role: .destructive) {
                                    Task { await agisci("sciogli", detto: Frasi.t("stretta.sciolta")) {
                                        _ = try await casa.chiedi(
                                            Stretta.self, "POST", "/api/v1/strette/sciogli",
                                            corpo: RichiestaFollow(instanceKey: chi.chiaveFollow, username: chi.username)
                                        )
                                    } }
                                }
                            }
                        }
                    }
                    if p.relazione == .seguito {
                        Button(Frasi.t("profilo.smetti"), systemImage: "person.badge.minus", role: .destructive) {
                            chiediSmetti = true
                        }
                    }
                    Button(Frasi.t("profilo.copia_nome"), systemImage: "doc.on.doc") {
                        UIPasteboard.general.string = chi.instanceKey.map { "\(chi.username)@\($0)" } ?? chi.username
                    }
                } label: {
                    Image(systemName: "ellipsis.circle")
                }
                .accessibilityLabel(Frasi.t("profilo.altro"))
            }
        }
    }

    private func testoStretta(_ s: Stretta) -> String {
        if s.stato == "stretta" {
            if let il = s.il, let quando = Quando.data(il) {
                return Frasi.t("stretta.stretta_da", [
                    "quando": quando.formatted(.dateTime.month(.wide).year().locale(Quando.luogo)),
                ])
            }
            return Frasi.t("stretta.stretta")
        }
        return Frasi.t("stretta.base")
    }

    /// Chi vuole seguirti, sul tuo profilo: si accetta o si rifiuta da qui.
    @ViewBuilder
    private var richieste: some View {
        let inAttesa = sociale.relazioni?.followers.filter { $0.state == "in_attesa" } ?? []
        if !inAttesa.isEmpty {
            VStack(alignment: .leading, spacing: 10) {
                Text(Frasi.t("profilo.vogliono_seguirti"))
                    .font(Tema.titolo(17, relativo: .headline))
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
            .background(Tema.superficie, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .padding(.horizontal, 16)
            .padding(.top, 14)
        }
    }

    // MARK: I post

    /// Post o Foto con la riga sotto la scheda accesa; per chi abita qui,
    /// sopra, in quale lente.
    private var schede: some View {
        VStack(spacing: 12) {
            if !remoto {
                InterruttoreLente(lente: $lente)
                    .frame(maxWidth: .infinity)
            }
            HStack(spacing: 0) {
                ForEach(Vista.allCases) { v in
                    Button {
                        withAnimation(.snappy(duration: 0.2)) { vista = v }
                    } label: {
                        Text(v == .post ? Frasi.t("app_ios.profilo.post") : Frasi.t("app_ios.profilo.foto"))
                            .font(Tema.corpo(.subheadline, peso: .semibold))
                            .foregroundStyle(vista == v ? Tema.testo : Tema.testoTenue)
                            .frame(maxWidth: .infinity, minHeight: 44)
                            .overlay(alignment: .bottom) {
                                if vista == v {
                                    Capsule().fill(Tema.testo).frame(width: 56, height: 2.5)
                                }
                            }
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(vista == v ? .isSelected : [])
                }
            }
            .overlay(alignment: .bottom) { Divider().overlay(Tema.bordo) }
        }
        .padding(.top, 18)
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
                SchedaPost(
                    post: item,
                    cambiato: { nuovo in
                        if let i = post.firstIndex(where: { $0.id == nuovo.id }) { post[i] = nuovo }
                    },
                    eliminato: { id in post.removeAll { $0.id == id } }
                )
                Divider().overlay(Tema.bordo)
                    .onAppear {
                        if item.id == post.last?.id { Task { await ancora() } }
                    }
            }
        } else {
            griglia
        }
    }

    private var griglia: some View {
        let conFoto = post.filter { !$0.images.isEmpty }
        return Group {
            if conFoto.isEmpty {
                Text(Frasi.t("profilo.vuoto.niente"))
                    .font(Tema.corpo(.subheadline))
                    .foregroundStyle(Tema.testoTenue)
                    .frame(maxWidth: .infinity)
                    .padding(40)
            } else {
                LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 2), count: 3), spacing: 2) {
                    ForEach(conFoto) { item in
                        Button {
                            visore = (item, 0)
                        } label: {
                            Color.clear
                                .aspectRatio(1, contentMode: .fit)
                                .overlay {
                                    ImmagineDellaCasa(
                                        percorso: item.sorgente(item.images[0]).percorso(miniatura: true),
                                        lato: 260
                                    )
                                }
                                .clipped()
                                .overlay(alignment: .topTrailing) {
                                    if item.images.count > 1 {
                                        Image(systemName: "square.on.square.fill")
                                            .font(.caption)
                                            .foregroundStyle(.white)
                                            .shadow(radius: 2)
                                            .padding(6)
                                    }
                                }
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel(item.images[0].altText.isEmpty
                            ? Frasi.t("post.immagine_di", ["nome": item.author.displayName])
                            : item.images[0].altText)
                        .onAppear {
                            if item.id == conFoto.last?.id { Task { await ancora() } }
                        }
                    }
                }
            }
        }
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
        return VStack(spacing: 12) {
            Image(systemName: chiuso ? "lock" : "text.bubble")
                .font(.system(size: 32))
                .foregroundStyle(Tema.testoAccento)
            Text(titolo)
                .font(Tema.titolo(20, relativo: .title3))
                .foregroundStyle(Tema.testo)
            if !testo.isEmpty {
                Text(testo)
                    .font(Tema.corpo(.subheadline))
                    .foregroundStyle(Tema.testoTenue)
            }
            if p.relazione == .seiTu {
                Button {
                    sociale.scrivi()
                } label: {
                    Label(Frasi.t("nav.crea"), systemImage: "square.and.pencil")
                        .font(Tema.corpo(.body, peso: .semibold))
                }
                .modifier(PulsantePieno())
            }
        }
        .multilineTextAlignment(.center)
        .frame(maxWidth: .infinity)
        .padding(32)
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
                    NavigationLink(value: RiferimentoPersona(
                        username: r.username, instanceKey: r.instanceKey == "locale" ? nil : r.instanceKey
                    )) {
                        HStack(spacing: 12) {
                            Avatar(nome: r.username, chiave: r.username, lato: 40)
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
            .scrollContentBackground(.hidden)
            .background(Tema.sfondo)
            .navigationTitle(quale == .seguiti
                ? Frasi.n("profilo.seguiti", sociale.relazioni?.following.count ?? 0)
                : Frasi.n("profilo.follower", righe.count))
            .navigationBarTitleDisplayMode(.inline)
            .navigationDestination(for: RiferimentoPersona.self) { chi in
                SchermataPersona(chi: chi)
            }
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button { chiudi() } label: { Image(systemName: "xmark") }
                        .accessibilityLabel(Frasi.t("comune.chiudi"))
                }
            }
            .task { await sociale.caricaRelazioni(casa) }
        }
        .presentationDetents([.medium, .large])
    }
}

/// La stretta di mano con questa persona (ADR 0053). Tre gradini: si segue,
/// ci si segue a vicenda, ci si stringe la mano. Solo l'ultimo apre la chat
/// fra Case diverse e i gruppi. Chi abita la stessa Casa ha la stretta di base.
struct BloccoStretta: View {
    @EnvironmentObject private var casa: Casa
    let chi: RiferimentoPersona
    let nome: String
    /// La stretta è cambiata: il profilo si rilegge (il pulsante per
    /// scrivere dipende da lei).
    var cambiata: () -> Void = {}
    @State private var stretta: Stretta
    @State private var lavoro = false
    @State private var errore: String?

    init(chi: RiferimentoPersona, nome: String, iniziale: Stretta, cambiata: @escaping () -> Void = {}) {
        self.chi = chi
        self.nome = nome
        self.cambiata = cambiata
        _stretta = State(initialValue: iniziale)
    }

    private var fatta: Bool { stretta.stato == "stretta" || stretta.base }

    private var testo: String? {
        let n = ["nome": nome]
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
        case "possibile": return stretta.base ? nil : Frasi.t("stretta.possibile")
        default: return Frasi.t("stretta.nessuna")
        }
    }

    var body: some View {
        HStack(alignment: .center, spacing: 12) {
            Image(systemName: fatta ? "hand.raised.fill" : "hand.raised")
                .font(.title3)
                .foregroundStyle(fatta ? Tema.accentoForte : Tema.testoTenue)
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                if stretta.base && stretta.stato != "stretta" {
                    Text(Frasi.t("stretta.base"))
                        .font(Tema.corpo(.subheadline, peso: .semibold))
                        .foregroundStyle(Tema.testo)
                }
                if let testo {
                    Text(testo)
                        .font(Tema.corpo(.subheadline))
                        .foregroundStyle(Tema.testo)
                }
                if let errore {
                    Text(errore)
                        .font(Tema.corpo(.footnote))
                        .foregroundStyle(Tema.pericolo)
                }
            }
            .fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 0)
            gesto
                .disabled(lavoro)
        }
        .padding(12)
        .background(Tema.superficie2, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
    }

    @ViewBuilder private var gesto: some View {
        switch stretta.stato {
        case "possibile", "ricevuta":
            if stretta.base {
                Button(Frasi.t("stretta.stringi")) { fai("/api/v1/strette") }
                    .modifier(PulsanteChiaro())
            } else {
                Button(Frasi.t("stretta.stringi")) { fai("/api/v1/strette") }
                    .modifier(PulsantePieno())
            }
        case "tesa":
            Button(Frasi.t("stretta.ritira")) { fai("/api/v1/strette/sciogli") }
                .modifier(PulsanteChiaro())
        default:
            EmptyView()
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

/// Pieno o chiaro, a seconda di che cosa gli sta accanto.
private struct PulsanteVariabile: ViewModifier {
    let pieno: Bool

    func body(content: Content) -> some View {
        if pieno {
            content.modifier(PulsantePieno())
        } else {
            content.modifier(PulsanteChiaro())
        }
    }
}
