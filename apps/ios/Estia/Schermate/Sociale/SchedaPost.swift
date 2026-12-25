// Un post nella bacheca o sul profilo, come in Threads: l'avatar a sinistra
// nella sua colonna, a destra nome, ora, testo, foto, cuore, risposte e condividi. Un
// tocco ovunque apre il post nella sua pagina (`PaginaPost`); su una foto la
// apre intera; sul fumetto apre il post con la tastiera pronta.
//
// In testa alla sua pagina (`aperto`) il testo prende tutta la larghezza,
// sotto l'avatar, si può selezionare e i collegamenti si toccano.

import SwiftUI
import UIKit

struct SchedaPost: View {
    @EnvironmentObject private var casa: Casa
    let post: Post
    /// È la testa della sua pagina.
    var aperto = false
    /// Nella sua pagina il fumetto porta al campo per rispondere.
    var rispondi: () -> Void = {}
    /// Sotto c'è una risposta che gli risponde: la linea scende fino a lei.
    var linea = false
    @State private var visore: IndiceVisore?
    @State private var condiviso: DaCondividere?
    /// Dalla foto si è toccato il fumetto: chiusa lei, si va al campo.
    @State private var poiRispondi = false
    @State private var errore: String?
    @State private var chiediElimina = false
    @State private var lavoro = false

    /// Dove cominciano foto e pulsanti: sotto il testo.
    private var rientro: CGFloat { aperto ? Filo.margine : Filo.testo }

    var body: some View {
        if aperto {
            riga
        } else {
            riga
                .background(alignment: .topLeading) { if linea { LineaFilo() } }
                .apre(PostAperto(post: post), etichetta: "\(post.author.displayName). \(post.body)")
        }
    }

    private var riga: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(alignment: aperto ? .center : .top, spacing: Filo.spazio) {
                NavigationLink(value: post.persona) {
                    AvatarConCasa(nome: post.author.displayName, chiave: post.author.username, lato: Filo.avatar,
                                  foto: post.author.avatarId, casa: post.remoto?.instanceKey)
                }
                .buttonStyle(.plain)
                .accessibilityHidden(true)
                .padding(.top, aperto ? 0 : Filo.scarto)
                VStack(alignment: .leading, spacing: 3) {
                    IntestazioneFilo(nome: post.author.displayName, persona: post.persona,
                                     casa: post.remoto?.nome, quando: post.createdAt) { menu }
                    if !aperto, haTesto { testo }
                }
            }
            .padding(.horizontal, Filo.margine)
            if aperto, haTesto {
                testo
                    .padding(.horizontal, Filo.margine)
                    .padding(.top, 12)
            }
            if !post.images.isEmpty {
                GalleriaPost(post: post, rientro: rientro) { visore = IndiceVisore(indice: $0) }
                    .padding(.top, 8)
            }
            if let errore {
                Text(errore)
                    .font(Filo.conto)
                    .foregroundStyle(Tema.pericolo)
                    .padding(.leading, rientro)
                    .padding(.trailing, Filo.margine)
                    .padding(.top, 8)
            }
            azioni
        }
        .padding(.top, Filo.sopra)
        .padding(.bottom, 8)
        .opacity(lavoro ? 0.5 : 1)
        .fullScreenCover(item: $visore, onDismiss: {
            if poiRispondi { rispondi() }
            poiRispondi = false
        }) { scelto in
            VisoreImmagini(
                post: post,
                iniziale: scelto.indice,
                errore: errore,
                cuore: { await cuore() },
                // Il post è già aperto qui sotto: basta chiudere la foto.
                commenta: aperto ? { poiRispondi = true } : nil
            )
            .environmentObject(casa)
        }
        .condivide($condiviso)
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

    // MARK: Il testo

    private var haTesto: Bool {
        !post.body.isEmpty || post.hidden || post.editedAt != nil || (post.images.isEmpty && (post.remoto?.immagini ?? 0) > 0)
    }

    /// Un testo lunghissimo (fino a 5000 caratteri) nella bacheca si ferma, e
    /// dice che continua.
    private var lungo: Bool {
        !aperto && (post.body.count > 600 || post.body.filter(\.isNewline).count > 14)
    }

    private var testo: some View {
        VStack(alignment: .leading, spacing: 6) {
            if post.hidden {
                Text(post.body.isEmpty ? Frasi.t("post.nascosto.vuoto") : Frasi.t("post.nascosto.visibile"))
                    .font(Filo.conto)
                    .foregroundStyle(Tema.testoTenue)
                    .padding(10)
                    .background(Tema.superficie2, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            }
            if !post.body.isEmpty { parole }
            if lungo {
                Text(Frasi.t("app_ui.post.altro"))
                    .font(Filo.carattere)
                    .foregroundStyle(Tema.testoTenue)
            }
            if let remoto = post.remoto, post.images.isEmpty, remoto.immagini > 0 {
                Text(Frasi.n("post.foto_non_disponibili", remoto.immagini))
                    .font(Filo.conto)
                    .foregroundStyle(Tema.testoTenue)
            }
            if post.editedAt != nil {
                Text(Frasi.t("post.modificato"))
                    .font(Filo.conto)
                    .foregroundStyle(Tema.testoTenue)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        // Nella bacheca il tocco passa al collegamento che sta dietro, che ha
        // già il testo nella sua etichetta.
        .allowsHitTesting(aperto)
        .accessibilityHidden(!aperto)
    }

    @ViewBuilder
    private var parole: some View {
        if aperto {
            Text(Collegamenti.vivi(post.body))
                .textSelection(.enabled)
                .tint(Tema.rete)
                .modifier(ParoleFilo())
        } else {
            Text(post.body)
                .lineLimit(lungo ? 12 : nil)
                .modifier(ParoleFilo())
        }
    }

    // MARK: I tre puntini

    private var menu: some View {
        PuntiniFilo(etichetta: Frasi.t("post.altre_azioni.etichetta", ["nome": post.author.displayName])) {
            Section(QuandoPost.intera(post.createdAt)) {
                if !post.body.isEmpty {
                    Button {
                        UIPasteboard.general.string = post.body
                    } label: {
                        Label(Frasi.t("app_ui.copia"), systemImage: "doc.on.doc")
                    }
                }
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
            }
        }
    }

    // MARK: Cuore, risposte, condividi

    private var azioni: some View {
        HStack(spacing: 8) {
            if post.cuorePossibile {
                Button {
                    Task { await cuore() }
                } label: {
                    SegnoAzione(simbolo: post.liked ? "heart.fill" : "heart", acceso: post.liked, conto: post.likeCount)
                }
                .accessibilityLabel(post.liked ? Frasi.t("post.togli_mi_piace") : Frasi.t("post.metti_mi_piace"))
                .accessibilityValue("\(post.likeCount)")
            }
            Group {
                if aperto {
                    Button(action: rispondi) { fumetto }
                } else {
                    NavigationLink(value: PostAperto(post: post, scrivi: true)) { fumetto }
                }
            }
            .accessibilityLabel(Frasi.t("commento.rispondi"))
            .accessibilityValue(Frasi.n("post.commenti", post.commentCount))
            PulsanteCondividi { condiviso = DaCondividere(post: post) }
        }
        .buttonStyle(.plain)
        // Il segno, non il suo bordo da toccare, sta in linea col testo.
        .padding(.leading, rientro - 8)
        .padding(.top, 2)
    }

    private var fumetto: some View {
        SegnoAzione(simbolo: SegnoAzione.fumetto, conto: post.commentCount)
    }

    /// Il post è cambiato: lo sostituisce ogni elenco e ogni pagina che lo mostra.
    private func annuncia(_ nuovo: Post) {
        NovitaPost.canale.send(.cambiato(nuovo))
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
        annuncia(nuovo)
        do {
            let esito = try await casa.chiedi(EsitoCuore.self, nuovo.liked ? "PUT" : "DELETE", post.percorsoCuore)
            var giusto = nuovo
            giusto.liked = esito.liked
            giusto.likeCount = esito.likeCount
            annuncia(giusto)
        } catch {
            annuncia(prima)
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
            NovitaPost.canale.send(.eliminato(post.id))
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
            annuncia(nuovo)
        } catch {
            errore = Frasi.errore(error, ripiego: Frasi.t("comune.non_ha_funzionato"))
        }
    }
}

/// Il testo di un post e di una risposta.
struct ParoleFilo: ViewModifier {
    func body(content: Content) -> some View {
        content
            .font(Filo.carattere)
            .lineSpacing(3)
            .foregroundStyle(Tema.testo)
            .multilineTextAlignment(.leading)
            .fixedSize(horizontal: false, vertical: true)
    }
}

/// L'avatar di una persona; se viene da un'altra Casa, con la piastrella di
/// quella Casa nell'angolo.
struct AvatarConCasa: View {
    let nome: String
    let chiave: String
    var lato: CGFloat = 40
    var foto: String?
    /// La chiave dell'altra Casa, se non è questa.
    var casa: String?

    var body: some View {
        Avatar(nome: nome, chiave: chiave, lato: lato, foto: foto)
            .overlay(alignment: .bottomTrailing) {
                if let casa {
                    let segno = (lato * 0.42).rounded()
                    Piastrella(chiave: casa, lato: segno)
                        .padding(2)
                        .background(Tema.sfondo, in: RoundedRectangle(cornerRadius: segno * 0.24 + 2, style: .continuous))
                        .offset(x: 5, y: 5)
                }
            }
    }
}

struct IndiceVisore: Identifiable {
    let indice: Int
    var id: Int { indice }
}

/// Le foto di un post. Una sola tiene le sue proporzioni; più d'una stanno in
/// una striscia alta uguale che scorre di lato e arriva ai bordi dello
/// schermo, passando sotto la colonna dell'avatar.
struct GalleriaPost: View {
    let post: Post
    /// Dove comincia la prima foto.
    let rientro: CGFloat
    var apri: (Int) -> Void

    /// La striscia segue il dito, e quando l'ha lasciata.
    @State private var trascinata = false
    @State private var lasciata = Date.distantPast

    private static let altezza: CGFloat = 245
    private static let angolo: CGFloat = 8

    var body: some View {
        Group {
            if post.images.count == 1, let sola = post.images.first {
                // Una foto altissima non occupa tutto lo schermo.
                foto(sola, indice: 0)
                    .aspectRatio(min(max(sola.proporzione, 0.8), 1.9), contentMode: .fit)
                    .frame(maxWidth: 460, alignment: .leading)
                    .padding(.leading, rientro)
                    .padding(.trailing, Filo.margine)
            } else {
                ScrollView(.horizontal) {
                    HStack(spacing: 6) {
                        ForEach(Array(post.images.enumerated()), id: \.element.id) { indice, immagine in
                            foto(immagine, indice: indice)
                                .frame(width: Self.altezza * min(max(immagine.proporzione, 0.7), 1.35),
                                       height: Self.altezza)
                        }
                    }
                }
                .contentMargins(.leading, rientro, for: .scrollContent)
                .contentMargins(.trailing, Filo.margine, for: .scrollContent)
                .scrollIndicators(.hidden)
                .onScrollPhaseChange { prima, adesso in
                    trascinata = adesso == .interacting
                    if prima == .interacting { lasciata = .now }
                }
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityLabel(Frasi.t("media.fotografie_di", ["nome": post.author.displayName]))
    }

    private func foto(_ immagine: ImmaginePost, indice: Int) -> some View {
        let forma = RoundedRectangle(cornerRadius: Self.angolo, style: .continuous)
        return Button {
            // Trascinando piano la striscia all'indietro, iOS conta anche un
            // tocco: chi sta scorrendo non sta aprendo la foto.
            guard !trascinata, Date.now.timeIntervalSince(lasciata) > 0.25 else { return }
            apri(indice)
        } label: {
            Color.clear
                .overlay {
                    ImmagineDellaCasa(percorso: post.sorgente(immagine).percorso(miniatura: true), lato: 700)
                }
                .clipShape(forma)
                .overlay(forma.strokeBorder(Tema.testo.opacity(0.1), lineWidth: 0.5))
                .contentShape(forma)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(immagine.altText.isEmpty
            ? Frasi.t("post.immagine_di", ["nome": post.author.displayName])
            : immagine.altText)
    }
}

/// Le foto di un post a tutto schermo: si sfogliano, si ingrandiscono con
/// due dita o due tocchi, si chiudono tirando giù. Sotto, come in Threads, solo
/// cuore, commento e condividi.
struct VisoreImmagini: View {
    @EnvironmentObject private var sociale: Sociale
    @Environment(\.dismiss) private var chiudi

    let post: Post
    let errore: String?
    let cuore: () async -> Void
    /// Che cosa fare prima di chiudere, quando il post è già aperto sotto;
    /// altrimenti il post si apre qui sopra, con la tastiera pronta.
    let commenta: (() -> Void)?

    init(post: Post, iniziale: Int, errore: String?, cuore: @escaping () async -> Void, commenta: (() -> Void)?) {
        self.post = post
        self.errore = errore
        self.cuore = cuore
        self.commenta = commenta
        _pagina = State(initialValue: iniziale)
    }

    @State private var condiviso: DaCondividere?
    @State private var aperto = false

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
            .tabViewStyle(.page(indexDisplayMode: .never))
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
                azioni
            }
            .opacity(abs(discesa) > 10 ? 0 : 1)
        }
        .environment(\.colorScheme, .dark)
        .statusBarHidden()
        .sensoryFeedback(.impact(weight: .light), trigger: post.liked)
        .modifier(MostraAvvisi(avvisi: sociale.avvisi) { chi in
            sociale.scriviA = chi
            chiudi()
        })
        .condivide($condiviso)
        .sheet(isPresented: $aperto) {
            NavigationStack {
                PaginaPost(PostAperto(post: post, scrivi: true))
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) {
                            Button(Frasi.t("comune.chiudi")) { aperto = false }
                        }
                    }
                    .destinazioniEstia()
            }
        }
    }

    /// Al centro, sotto la foto (chiesto da Mattia il 25/12/2026).
    private var azioni: some View {
        VStack(spacing: 4) {
            if let errore {
                Text(errore)
                    .font(Filo.conto)
                    .foregroundStyle(.white)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 8)
            }
            HStack(spacing: 10) {
                if post.cuorePossibile {
                    Button {
                        Task { await cuore() }
                    } label: {
                        SegnoAzione(simbolo: post.liked ? "heart.fill" : "heart", acceso: post.liked,
                                    conto: post.likeCount, colore: .white, lato: 23)
                    }
                    .accessibilityLabel(post.liked ? Frasi.t("post.togli_mi_piace") : Frasi.t("post.metti_mi_piace"))
                    .accessibilityValue("\(post.likeCount)")
                }
                Button {
                    if let commenta {
                        commenta()
                        chiudi()
                    } else {
                        aperto = true
                    }
                } label: {
                    SegnoAzione(simbolo: SegnoAzione.fumetto, conto: post.commentCount, colore: .white, lato: 23)
                }
                .accessibilityLabel(Frasi.t("commento.rispondi"))
                .accessibilityValue(Frasi.n("post.commenti", post.commentCount))
                PulsanteCondividi(colore: .white, lato: 23) { condiviso = DaCondividere(post: post) }
            }
            .buttonStyle(.plain)
        }
        .padding(.horizontal, 8)
        .padding(.top, 24)
        .padding(.bottom, 6)
        .frame(maxWidth: .infinity)
        // Su una foto alta i segni restano leggibili.
        .background {
            LinearGradient(colors: [.clear, .black.opacity(0.5)], startPoint: .top, endPoint: .bottom)
                .ignoresSafeArea()
                .allowsHitTesting(false)
        }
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
