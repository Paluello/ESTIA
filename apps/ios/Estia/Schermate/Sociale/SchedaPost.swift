// Un post nella bacheca o sul profilo: chi, quando, il testo, le foto, il
// cuore e le risposte. È la stessa scheda del web (`PostCard.tsx`), con i
// gesti di un telefono: due tocchi sulla foto per il cuore, un tocco per
// vederla intera. Come in Threads, un tocco sul testo o sul fumetto apre il
// post in una pagina sua, con le risposte (`PaginaPost`).

import SwiftUI

struct SchedaPost: View {
    @EnvironmentObject private var casa: Casa
    let post: Post
    /// Il post è cambiato qui (cuore, commenti): chi tiene l'elenco lo sostituisce.
    var cambiato: (Post) -> Void = { _ in }
    /// Il post non c'è più (eliminato).
    var eliminato: (String) -> Void = { _ in }
    /// È la testa della sua pagina: niente collegamento, testo più grande,
    /// data intera, e il fumetto porta al campo per rispondere.
    var aperto = false
    var rispondi: () -> Void = {}
    @State private var visore: Int?
    @State private var errore: String?
    @State private var chiediElimina = false
    @State private var lavoro = false
    @State private var cuoreGrande = false

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            NavigationLink(value: post.persona) {
                Avatar(nome: post.author.displayName, chiave: post.author.username, lato: 40,
                       foto: post.author.avatarId)
            }
            .buttonStyle(.plain)
            .accessibilityLabel(post.author.displayName)

            VStack(alignment: .leading, spacing: 8) {
                testa
                if aperto {
                    corpo
                } else {
                    NavigationLink(value: post) {
                        VStack(alignment: .leading, spacing: 8) { corpo }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
                if !post.images.isEmpty {
                    galleria
                } else if let remoto = post.remoto, remoto.immagini > 0 {
                    Text(Frasi.n("post.foto_non_disponibili", remoto.immagini))
                        .font(Tema.corpo(.footnote))
                        .foregroundStyle(Tema.testoTenue)
                }
                if let errore {
                    Text(errore)
                        .font(Tema.corpo(.footnote))
                        .foregroundStyle(Tema.pericolo)
                }
                azioni
                if aperto {
                    Text(QuandoPost.intera(post.createdAt) + " · " + ambito)
                        .font(Tema.corpo(.footnote))
                        .foregroundStyle(Tema.testoTenue)
                }
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 12)
        .opacity(lavoro ? 0.5 : 1)
        .fullScreenCover(item: Binding(
            get: { visore.map { IndiceVisore(indice: $0) } },
            set: { visore = $0?.indice }
        )) { scelto in
            VisoreImmagini(post: post, iniziale: scelto.indice)
                .environmentObject(casa)
        }
        .confirmationDialog(Frasi.t("post.elimina.titolo"), isPresented: $chiediElimina, titleVisibility: .visible) {
            Button(Frasi.t("post.elimina.conferma"), role: .destructive) {
                Task { await elimina() }
            }
            Button(Frasi.t("comune.annulla"), role: .cancel) {}
        } message: {
            Text(Frasi.t("post.elimina.testo"))
        }
        .sensoryFeedback(.impact(weight: .light), trigger: post.liked)
    }

    private var testa: some View {
        HStack(alignment: .firstTextBaseline, spacing: 6) {
            NavigationLink(value: post.persona) {
                HStack(alignment: .firstTextBaseline, spacing: 6) {
                    Text(post.author.displayName)
                        .font(Tema.corpo(.subheadline, peso: .semibold))
                        .foregroundStyle(Tema.testo)
                        .lineLimit(1)
                    Text("@\(post.author.username)")
                        .font(Tema.corpo(.subheadline))
                        .foregroundStyle(Tema.testoTenue)
                        .lineLimit(1)
                        .truncationMode(.middle)
                }
            }
            .buttonStyle(.plain)
            Text("·")
                .foregroundStyle(Tema.testoTenue)
                .accessibilityHidden(true)
            Text(QuandoPost.breve(post.createdAt))
                .font(Tema.corpo(.subheadline))
                .foregroundStyle(Tema.testoTenue)
                .lineLimit(1)
                .accessibilityLabel(QuandoPost.intera(post.createdAt))
                .layoutPriority(1)
            Spacer(minLength: 0)
            if post.canDelete || post.canModerate {
                menu
            }
        }
    }

    @ViewBuilder
    private var corpo: some View {
        if let remoto = post.remoto {
            HStack(spacing: 6) {
                Piastrella(chiave: remoto.instanceKey, lato: 16)
                Text(remoto.nome)
                    .font(Tema.corpo(.footnote, peso: .semibold))
                    .foregroundStyle(Tema.testoTenue)
                    .lineLimit(1)
            }
            .accessibilityElement(children: .combine)
            .accessibilityLabel(Frasi.t("post.da_casa", ["casa": remoto.nome]))
        } else if post.scope != "local" {
            Label(Frasi.t("post.rete"), systemImage: "globe")
                .font(Tema.corpo(.caption, peso: .semibold))
                .foregroundStyle(Tema.testoAccento)
        }
        if post.hidden {
            Text(post.body.isEmpty ? Frasi.t("post.nascosto.vuoto") : Frasi.t("post.nascosto.visibile"))
                .font(Tema.corpo(.footnote))
                .foregroundStyle(Tema.testoTenue)
                .padding(8)
                .background(Tema.superficie2, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
        }
        if !post.body.isEmpty {
            Text(post.body)
                .font(aperto ? Tema.corpo(.title3) : Tema.corpo())
                .foregroundStyle(Tema.testo)
                .fixedSize(horizontal: false, vertical: true)
                .textSelection(.enabled)
        }
        if post.editedAt != nil {
            Text(Frasi.t("post.modificato"))
                .font(Tema.corpo(.caption))
                .foregroundStyle(Tema.testoTenue)
        }
    }

    private var menu: some View {
        Menu {
            if post.canModerate {
                Button {
                    Task { await nascondi() }
                } label: {
                    Label(post.hidden ? Frasi.t("post.mostra_di_nuovo") : Frasi.t("post.nascondi_a_tutti"),
                          systemImage: post.hidden ? "eye" : "eye.slash")
                }
            }
            if post.canDelete {
                Button(role: .destructive) {
                    chiediElimina = true
                } label: {
                    Label(Frasi.t("post.elimina.voce"), systemImage: "trash")
                }
            }
        } label: {
            Image(systemName: "ellipsis")
                .font(.body)
                .foregroundStyle(Tema.testoTenue)
                .frame(width: 32, height: 24)
                .contentShape(Rectangle())
        }
        .accessibilityLabel(Frasi.t("post.altre_azioni.etichetta", ["nome": post.author.displayName]))
    }

    // MARK: Le foto

    private var galleria: some View {
        GalleriaPost(post: post, apri: { visore = $0 }, dueTocchi: {
            if !post.liked && post.cuorePossibile { Task { await cuore() } }
            withAnimation(.spring(response: 0.3, dampingFraction: 0.5)) { cuoreGrande = true }
            Task {
                try? await Task.sleep(for: .milliseconds(700))
                withAnimation(.easeOut(duration: 0.25)) { cuoreGrande = false }
            }
        })
        .overlay {
            if cuoreGrande {
                Image(systemName: "heart.fill")
                    .font(.system(size: 80))
                    .foregroundStyle(.white)
                    .shadow(color: .black.opacity(0.3), radius: 12)
                    .transition(.scale(scale: 0.4).combined(with: .opacity))
                    .accessibilityHidden(true)
            }
        }
    }

    // MARK: Cuore e commenti

    private var azioni: some View {
        HStack(spacing: 20) {
            if post.cuorePossibile {
                Button {
                    Task { await cuore() }
                } label: {
                    HStack(spacing: 5) {
                        Image(systemName: post.liked ? "heart.fill" : "heart")
                            .foregroundStyle(post.liked ? Tema.cuore : Tema.testoTenue)
                            .contentTransition(.symbolEffect(.replace))
                            .symbolEffect(.bounce, value: post.liked)
                        if post.likeCount > 0 {
                            Text("\(post.likeCount)")
                                .contentTransition(.numericText())
                        }
                    }
                }
                .accessibilityLabel(post.liked ? Frasi.t("post.togli_mi_piace") : Frasi.t("post.metti_mi_piace"))
                .accessibilityValue("\(post.likeCount)")
            }
            Group {
                if aperto {
                    Button(action: rispondi) { fumetto }
                } else {
                    NavigationLink(value: post) { fumetto }
                }
            }
            .accessibilityLabel(Frasi.n("post.commenti", post.commentCount))
            Spacer(minLength: 0)
        }
        .font(Tema.corpo(.subheadline))
        .foregroundStyle(Tema.testoTenue)
        .buttonStyle(.plain)
        .padding(.top, 2)
    }

    private var fumetto: some View {
        HStack(spacing: 5) {
            Image(systemName: "bubble.right")
            if post.commentCount > 0 {
                Text("\(post.commentCount)")
            }
        }
        .foregroundStyle(Tema.testoTenue)
        .frame(minHeight: 32)
        .contentShape(Rectangle())
    }

    /// A chi è scritto il post, per la riga della data nella sua pagina.
    private var ambito: String {
        if let remoto = post.remoto { return Frasi.t("post.da_casa", ["casa": remoto.nome]) }
        return post.scope == "local" ? Frasi.t("app_ui.ambito.casa") : Frasi.t("app_ui.ambito.rete")
    }

    /// Si disegna subito e si corregge dopo. Fuori casa un cuore che non
    /// arriva lo si dice: la ragione più probabile è che quella Casa sia
    /// spenta, e un cuore che torna vuoto in silenzio mentirebbe.
    private func cuore() async {
        let prima = post
        var nuovo = post
        nuovo.liked.toggle()
        nuovo.likeCount = max(0, nuovo.likeCount + (nuovo.liked ? 1 : -1))
        errore = nil
        cambiato(nuovo)
        do {
            let esito = try await casa.chiedi(EsitoCuore.self, nuovo.liked ? "PUT" : "DELETE", post.percorsoCuore)
            var giusto = nuovo
            giusto.liked = esito.liked
            giusto.likeCount = esito.likeCount
            cambiato(giusto)
        } catch {
            cambiato(prima)
            if prima.remoto != nil {
                errore = Frasi.errore(error, ripiego: Frasi.t("post.cuore_non_arrivato"))
            }
        }
    }

    private func elimina() async {
        lavoro = true
        defer { lavoro = false }
        do {
            try await casa.esegui("DELETE", post.percorsoBase)
            eliminato(post.id)
        } catch {
            errore = Frasi.errore(error, ripiego: Frasi.t("post.errore_elimina"))
        }
    }

    private func nascondi() async {
        lavoro = true
        defer { lavoro = false }
        do {
            let nuovo = try await casa.chiedi(
                Post.self, "POST", "\(post.percorsoBase)/hidden", corpo: Nascosto(hidden: !post.hidden)
            )
            cambiato(nuovo)
        } catch {
            errore = Frasi.errore(error, ripiego: Frasi.t("comune.non_ha_funzionato"))
        }
    }
}

struct IndiceVisore: Identifiable {
    let indice: Int
    var id: Int { indice }
}

/// Le foto di un post: una sola alle sue proporzioni, più d'una in un
/// carosello che si sfoglia, con il segno di quale si sta guardando.
struct GalleriaPost: View {
    let post: Post
    var apri: (Int) -> Void
    var dueTocchi: () -> Void = {}

    @State private var pagina = 0

    /// Le proporzioni del riquadro: quelle della prima foto, dentro limiti
    /// che non lasciano una foto altissima occupare tutto lo schermo.
    private var proporzione: CGFloat {
        guard let prima = post.images.first else { return 1 }
        return min(max(prima.proporzione, 0.8), 1.9)
    }

    var body: some View {
        Group {
            if post.images.count == 1, let sola = post.images.first {
                foto(sola, indice: 0)
            } else {
                TabView(selection: $pagina) {
                    ForEach(Array(post.images.enumerated()), id: \.element.id) { indice, immagine in
                        foto(immagine, indice: indice).tag(indice)
                    }
                }
                .tabViewStyle(.page(indexDisplayMode: .never))
                .overlay(alignment: .topTrailing) {
                    Text("\(pagina + 1)/\(post.images.count)")
                        .font(Tema.corpo(.caption, peso: .semibold))
                        .foregroundStyle(Tema.testo)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 4)
                        .modifier(Vetro(forma: Capsule()))
                        .padding(8)
                        .accessibilityHidden(true)
                }
                .overlay(alignment: .bottom) {
                    HStack(spacing: 5) {
                        ForEach(0..<post.images.count, id: \.self) { i in
                            Circle()
                                .fill(i == pagina ? Color.white : Color.white.opacity(0.5))
                                .frame(width: 6, height: 6)
                        }
                    }
                    .padding(.horizontal, 8)
                    .padding(.vertical, 5)
                    .modifier(Vetro(forma: Capsule()))
                    .padding(8)
                    .accessibilityHidden(true)
                }
            }
        }
        .aspectRatio(proporzione, contentMode: .fit)
        .frame(maxWidth: .infinity)
        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(Tema.bordo, lineWidth: 0.5))
        .accessibilityElement(children: .contain)
        .accessibilityLabel(Frasi.t("media.fotografie_di", ["nome": post.author.displayName]))
    }

    private func foto(_ immagine: ImmaginePost, indice: Int) -> some View {
        Color.clear
            .overlay {
                ImmagineDellaCasa(percorso: post.sorgente(immagine).percorso(miniatura: true), lato: 700)
            }
            .clipped()
            .contentShape(Rectangle())
            .onTapGesture(count: 2) { dueTocchi() }
            .onTapGesture { apri(indice) }
            .accessibilityElement()
            .accessibilityLabel(immagine.altText.isEmpty
                ? Frasi.t("post.immagine_di", ["nome": post.author.displayName])
                : immagine.altText)
            .accessibilityAddTraits(.isButton)
            .accessibilityAction { apri(indice) }
    }
}

/// Le foto di un post a tutto schermo: si sfogliano, si ingrandiscono con
/// due dita o due tocchi, si chiudono tirando giù.
struct VisoreImmagini: View {
    @Environment(\.dismiss) private var chiudi

    init(post: Post, iniziale: Int) {
        self.post = post
        _pagina = State(initialValue: iniziale)
    }

    let post: Post

    @State private var pagina: Int
    @State private var discesa: CGFloat = 0
    @State private var ingrandita = false

    var body: some View {
        ZStack {
            Color.black
                .opacity(1 - min(abs(discesa) / 400, 0.6))
                .ignoresSafeArea()
            TabView(selection: $pagina) {
                ForEach(Array(post.images.enumerated()), id: \.element.id) { indice, immagine in
                    ImmagineIngrandibile(
                        miniatura: post.sorgente(immagine).percorso(miniatura: true),
                        originale: post.sorgente(immagine).percorso(miniatura: false),
                        descrizione: immagine.altText.isEmpty
                            ? Frasi.t("post.immagine_di", ["nome": post.author.displayName])
                            : immagine.altText,
                        ingrandita: $ingrandita
                    )
                    .tag(indice)
                }
            }
            .tabViewStyle(.page(indexDisplayMode: post.images.count > 1 ? .automatic : .never))
            .offset(y: discesa)
            .simultaneousGesture(
                DragGesture(minimumDistance: 20)
                    .onChanged { gesto in
                        guard !ingrandita, abs(gesto.translation.height) > abs(gesto.translation.width) else { return }
                        discesa = gesto.translation.height
                    }
                    .onEnded { gesto in
                        if !ingrandita, abs(gesto.translation.height) > 120 {
                            chiudi()
                        } else {
                            withAnimation(.spring(response: 0.3)) { discesa = 0 }
                        }
                    }
            )
            VStack {
                HStack {
                    Spacer()
                    Button {
                        chiudi()
                    } label: {
                        Image(systemName: "xmark")
                            .font(.body.weight(.semibold))
                            .frame(width: 44, height: 44)
                    }
                    .foregroundStyle(.white)
                    .modifier(Vetro(forma: Circle()))
                    .accessibilityLabel(Frasi.t("comune.chiudi"))
                }
                .padding(.horizontal, 16)
                Spacer()
                let alt = post.images.indices.contains(pagina) ? post.images[pagina].altText : ""
                if !alt.isEmpty {
                    Text(alt)
                        .font(Tema.corpo(.footnote))
                        .foregroundStyle(.white)
                        .padding(12)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(.black.opacity(0.5))
                        .accessibilityHidden(true)
                }
            }
            .opacity(abs(discesa) > 10 ? 0 : 1)
        }
        .statusBarHidden()
        .preferredColorScheme(.dark)
    }
}

/// Una foto che si ingrandisce fino a quattro volte, e si sposta mentre è
/// ingrandita. Sotto l'originale resta la miniatura già arrivata.
private struct ImmagineIngrandibile: View {
    let miniatura: String
    let originale: String
    let descrizione: String
    @Binding var ingrandita: Bool

    @State private var scala: CGFloat = 1
    @State private var scalaPrima: CGFloat = 1
    @State private var spostamento: CGSize = .zero
    @State private var spostamentoPrima: CGSize = .zero

    var body: some View {
        GeometryReader { spazio in
            ZStack {
                ImmagineDellaCasa(percorso: miniatura, lato: 700, riempi: false)
                ImmagineDellaCasa(percorso: originale, lato: max(spazio.size.width, spazio.size.height) * 2,
                                  riempi: false, discreta: true)
            }
            .frame(width: spazio.size.width, height: spazio.size.height)
            .scaleEffect(scala)
            .offset(spostamento)
            .gesture(
                MagnifyGesture()
                    .onChanged { gesto in
                        scala = min(max(scalaPrima * gesto.magnification, 1), 4)
                    }
                    .onEnded { _ in
                        scalaPrima = scala
                        if scala <= 1.01 { torna() }
                        ingrandita = scala > 1.01
                    }
            )
            .gesture(
                DragGesture()
                    .onChanged { gesto in
                        spostamento = CGSize(
                            width: spostamentoPrima.width + gesto.translation.width,
                            height: spostamentoPrima.height + gesto.translation.height
                        )
                    }
                    .onEnded { _ in spostamentoPrima = spostamento },
                including: scala > 1.01 ? .all : .subviews
            )
            .onTapGesture(count: 2) {
                withAnimation(.spring(response: 0.35)) {
                    if scala > 1.01 {
                        torna()
                    } else {
                        scala = 2.5
                        scalaPrima = 2.5
                        ingrandita = true
                    }
                }
            }
        }
        .accessibilityElement()
        .accessibilityLabel(descrizione)
        .accessibilityAddTraits(.isImage)
    }

    private func torna() {
        scala = 1
        scalaPrima = 1
        spostamento = .zero
        spostamentoPrima = .zero
        ingrandita = false
    }
}
