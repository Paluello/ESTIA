// Condividere un post: si manda nei Messaggi a una o più persone, e nella chat
// arriva come una cartolina da toccare.
//
// Nel messaggio non viaggia il contenuto, solo dove sta: chi lo riceve lo
// chiede alla propria Casa come ogni altro post, e la Casa di chi l'ha scritto
// decide se darglielo. Così un post resta di chi poteva già leggerlo, e se
// viene eliminato sparisce anche da qui (scelto da Mattia il 24/12/2026). Alle
// altre app vanno soltanto i propri.

import SwiftUI
import UIKit

/// Il post da condividere, o una risposta sotto quel post.
struct DaCondividere: Identifiable {
    let post: Post
    var risposta: Commento?

    var id: String { risposta?.id ?? post.id }
    var testo: String { risposta?.body ?? post.body }
    var autore: Autore { risposta?.author ?? post.author }
}

// MARK: Il messaggio

/// Dove sta un post condiviso, com'è scritto nel messaggio: una riga che si
/// legge anche dove le cartoline non ci sono (il web, un'app di prima), e il
/// collegamento.
struct PostCondiviso: Hashable {
    let casa: String
    let utente: String
    let id: String
    var risposta: String?
    /// C'è almeno una foto: la cartolina le tiene il posto mentre arriva.
    var foto = false

    private static let radice = "estia://post"

    init(_ cosa: DaCondividere, miaCasa: String) {
        casa = cosa.post.remoto?.instanceKey ?? miaCasa
        utente = cosa.post.author.username
        id = cosa.post.id
        risposta = cosa.risposta?.id
        foto = cosa.risposta == nil && !cosa.post.images.isEmpty
    }

    /// Da un messaggio, se è proprio un post condiviso: due righe, e la seconda
    /// è il collegamento. Un testo che lo cita in mezzo ad altro resta testo.
    init?(messaggio: String) {
        let righe = messaggio.split(separator: "\n", omittingEmptySubsequences: false)
        guard righe.count == 2, righe[1].hasPrefix(Self.radice + "?"),
              let voci = URLComponents(string: String(righe[1]))?.queryItems
        else { return nil }
        func valore(_ nome: String) -> String? {
            guard let v = voci.first(where: { $0.name == nome })?.value,
                  !v.isEmpty, v != ".", v != ".." else { return nil }
            return v
        }
        guard let casa = valore("casa"), let utente = valore("utente"), let id = valore("id") else { return nil }
        self.casa = casa
        self.utente = utente
        self.id = id
        risposta = valore("risposta")
        foto = valore("foto") == "1"
    }

    func messaggio(di nome: String) -> String {
        let riga = Frasi.t(risposta == nil ? "app_condividi.messaggio" : "app_condividi.messaggio.risposta", ["nome": nome])
            .replacingOccurrences(of: "\n", with: " ")
        return riga + "\n" + Percorso.con(Self.radice, [
            ("casa", casa), ("utente", utente), ("id", id), ("risposta", risposta), ("foto", foto ? "1" : nil),
        ])
    }

    /// Come si dice in una riga (l'elenco delle chat, una citazione).
    static func inBreve(_ testo: String) -> String {
        guard PostCondiviso(messaggio: testo) != nil else { return testo }
        return String(testo.prefix { $0 != "\n" })
    }

    func percorso(miaCasa: String?) -> String {
        if casa == miaCasa { return "/api/v1/posts/\(Percorso.pezzo(id))" }
        return "/api/v1/remote/\(Percorso.pezzo(casa))/\(Percorso.pezzo(utente))/posts/\(Percorso.pezzo(id))"
    }
}

// MARK: Il foglio

extension View {
    /// Il foglio «Condividi», quando c'è qualcosa da condividere.
    func condivide(_ cosa: Binding<DaCondividere?>) -> some View {
        sheet(item: cosa) { FoglioCondividi(cosa: $0) }
    }
}

/// L'aeroplanino sotto ogni post e ogni risposta.
struct PulsanteCondividi: View {
    var colore: Color = Tema.testo
    var lato: CGFloat = 18
    let azione: () -> Void

    var body: some View {
        Button(action: azione) {
            SegnoAzione(simbolo: "paperplane", conto: 0, colore: colore, lato: lato)
        }
        .accessibilityLabel(Frasi.t("app_condividi.titolo"))
    }
}

struct FoglioCondividi: View {
    @EnvironmentObject private var casa: Casa
    @EnvironmentObject private var sociale: Sociale
    @EnvironmentObject private var persone: PersoneDellaCasa
    @EnvironmentObject private var elenco: ElencoChat
    @Environment(\.dismiss) private var chiudi

    let cosa: DaCondividere

    @State private var scelti: [Destinatario] = []
    @State private var invio = false
    @State private var preparo = false
    @State private var errore: String?
    @State private var fuori: PerAltreApp?
    @State private var altezza: CGFloat = 360

    private var post: Post { cosa.post }
    private var soloCasa: Bool { post.remoto == nil && post.scope == "local" }
    private var ioUtente: String? { casa.utente?.username }
    /// Alle altre app vanno solo le proprie parole.
    private var mio: Bool {
        guard let ioUtente, cosa.autore.username == ioUtente else { return false }
        return post.remoto == nil
    }

    var body: some View {
        VStack(spacing: 0) {
            Text(Frasi.t("app_condividi.titolo"))
                .font(Tema.misura(17, relativo: .headline, peso: .bold))
                .foregroundStyle(Tema.testo)
                .accessibilityAddTraits(.isHeader)
            Text(chiLoApre)
                .font(Filo.conto)
                .foregroundStyle(Tema.testoTenue)
                .multilineTextAlignment(.center)
                .padding(.top, 2)
                .padding(.horizontal, 24)
            gente
            if let errore {
                Text(errore)
                    .font(Filo.conto)
                    .foregroundStyle(Tema.pericolo)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 24)
                    .padding(.bottom, 12)
            }
            if !scelti.isEmpty { manda }
            altro
        }
        .padding(.top, 26)
        .padding(.bottom, 12)
        .frame(maxWidth: .infinity)
        .fixedSize(horizontal: false, vertical: true)
        .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { altezza = $0 }
        .frame(maxHeight: .infinity, alignment: .top)
        .background(Tema.sfondo)
        .animation(.snappy, value: scelti.isEmpty)
        .presentationDetents([.height(altezza)])
        .presentationDragIndicator(.visible)
        .interactiveDismissDisabled(invio)
        .sheet(item: $fuori) { AltreApp(cose: $0.cose).presentationDetents([.medium, .large]) }
        .sensoryFeedback(.selection, trigger: scelti)
        .task {
            if !persone.letto { await persone.carica(casa) }
            if sociale.relazioni == nil { await sociale.caricaRelazioni(casa) }
        }
    }

    /// Chi riceve un post lo apre solo se poteva già leggerlo: si dice prima.
    private var chiLoApre: String {
        if soloCasa { return Frasi.t("app_condividi.apre.casa", ["casa": casa.nomeIstanza]) }
        if post.remoto == nil, post.author.username == ioUtente { return Frasi.t("app_condividi.apre.tuo") }
        return Frasi.t("app_condividi.apre.segue", ["nome": post.author.displayName])
    }

    // MARK: le persone

    /// Prima chi si è sentito da poco. Un post di Casa va solo a chi ci abita,
    /// uno proprio in Rete solo a chi ti segue: gli altri non lo aprirebbero.
    private var destinatari: [Destinatario] {
        let diCasa = Destinatario.diCasa(persone.persone, io: ioUtente)
        let recenti = Destinatario.recenti(elenco.conversazioni, io: elenco.io, quanti: 12)
        let ammessi: [Destinatario]
        if soloCasa {
            ammessi = diCasa
        } else if post.remoto == nil, post.author.username == ioUtente {
            ammessi = (sociale.relazioni?.followers ?? [])
                .filter { $0.state == "accettato" }
                .map { f in
                    if f.instanceKey == "locale" {
                        return diCasa.first { $0.username == f.username }
                            ?? Destinatario(username: f.username, casa: nil, nome: f.username)
                    }
                    return Destinatario(username: f.username, casa: f.instanceKey, nome: f.username)
                }
        } else {
            ammessi = recenti + diCasa + Destinatario.seguiti(sociale.relazioni)
        }
        let noti = Dictionary((diCasa + recenti).map { ($0.id, $0) }, uniquingKeysWith: { a, _ in a })
        let permessi = Set(ammessi.map(\.id))
        // A chi l'ha scritto non si manda il suo.
        let autore = Destinatario(username: cosa.autore.username, casa: post.remoto?.instanceKey, nome: "").id
        var visti: Set<String> = [autore]
        return (recenti.filter { permessi.contains($0.id) } + ammessi)
            .filter { visti.insert($0.id).inserted }
            // Il nome e la foto migliori che si conoscono.
            .map { noti[$0.id] ?? $0 }
    }

    @ViewBuilder
    private var gente: some View {
        let tutti = destinatari
        if tutti.isEmpty {
            Text(Frasi.t("app_condividi.nessuno"))
                .font(Filo.carattere)
                .foregroundStyle(Tema.testoTenue)
                .multilineTextAlignment(.center)
                .padding(24)
        } else {
            ScrollView(.horizontal) {
                LazyHStack(alignment: .top, spacing: 4) {
                    ForEach(tutti) { persona($0) }
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 18)
            }
            .scrollIndicators(.hidden)
            .fixedSize(horizontal: false, vertical: true)
            .disabled(invio)
        }
    }

    private func persona(_ d: Destinatario) -> some View {
        let scelta = scelti.contains(d)
        return Button {
            errore = nil
            if scelta { scelti.removeAll { $0 == d } } else { scelti.append(d) }
        } label: {
            VStack(spacing: 7) {
                AvatarConCasa(nome: d.nome, chiave: chiaveColore(username: d.username, casa: d.casa, io: elenco.io),
                              lato: 60, foto: d.foto, casa: d.casa)
                    .overlay(alignment: .topTrailing) {
                        if scelta {
                            Image(systemName: "checkmark.circle.fill")
                                .font(.system(size: 22))
                                .symbolRenderingMode(.palette)
                                .foregroundStyle(Tema.sfondo, Tema.testo)
                                .background(Tema.sfondo, in: Circle().inset(by: -2))
                                .offset(x: 4, y: -2)
                                .transition(.scale.combined(with: .opacity))
                        }
                    }
                Text(d.nome.split(separator: " ").first.map(String.init) ?? d.nome)
                    .font(Filo.conto)
                    .foregroundStyle(Tema.testo)
                    .lineLimit(1)
            }
            .frame(width: 76)
            .contentShape(Rectangle())
            .animation(.snappy(duration: 0.2), value: scelta)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(d.nome)
        .accessibilityAddTraits(scelta ? .isSelected : [])
    }

    private var manda: some View {
        Button {
            Task { await spedisci() }
        } label: {
            ZStack {
                Text(scelti.count == 1
                    ? Frasi.t("app_condividi.manda_a", ["nome": scelti[0].nome])
                    : Frasi.t("app_condividi.manda_a.tanti", ["n": "\(scelti.count)"]))
                    .opacity(invio ? 0 : 1)
                if invio { ProgressView().tint(Tema.sfondo) }
            }
            .font(Tema.corpo(.body, peso: .semibold))
            .lineLimit(1)
            .frame(maxWidth: .infinity, minHeight: 34)
        }
        .modifier(PulsantePieno())
        .buttonBorderShape(.capsule)
        .disabled(invio)
        .padding(.horizontal, 16)
        .padding(.bottom, 12)
    }

    // MARK: copiare, e le altre app

    private var altro: some View {
        VStack(spacing: 0) {
            if !cosa.testo.isEmpty {
                voce(Frasi.t("app_condividi.copia"), "doc.on.doc") {
                    UIPasteboard.general.string = cosa.testo
                    sociale.avvisi.di(Frasi.t("app_condividi.copiato"))
                    chiudi()
                }
            }
            if mio {
                if !cosa.testo.isEmpty { Divider().overlay(Tema.bordo).padding(.leading, 52) }
                voce(Frasi.t("app_condividi.altre_app"), "square.and.arrow.up", lavora: preparo) {
                    Task { await prepara() }
                }
            }
        }
        .background(Tema.superficie2, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
        .padding(.horizontal, 16)
        .disabled(invio || preparo)
    }

    private func voce(_ nome: String, _ simbolo: String, lavora: Bool = false, azione: @escaping () -> Void) -> some View {
        Button(action: azione) {
            HStack(spacing: 14) {
                Image(systemName: simbolo)
                    .font(.system(size: 18))
                    .frame(width: 22)
                Text(nome).font(Tema.corpo())
                Spacer(minLength: 0)
                if lavora { ProgressView() }
            }
            .foregroundStyle(Tema.testo)
            .padding(.horizontal, 16)
            .frame(minHeight: 52)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    /// Il testo e le foto intere, da dare al foglio di condivisione dell'iPhone.
    private func prepara() async {
        preparo = true
        defer { preparo = false }
        errore = nil
        var cose: [Any] = cosa.testo.isEmpty ? [] : [cosa.testo]
        if cosa.risposta == nil {
            for immagine in post.images {
                guard let foto = try? await Immagini.carica(
                    post.sorgente(immagine).percorso(miniatura: false), lato: 1600, casa: casa
                ) else {
                    errore = Frasi.t("media.non_disponibile")
                    return
                }
                cose.append(foto)
            }
        }
        if !cose.isEmpty { fuori = PerAltreApp(cose: cose) }
    }

    // MARK: mandare

    /// Uno alla volta. Chi non l'ha ricevuto resta scelto, col motivo sopra
    /// il pulsante: si ritocca e riparte solo per lui.
    private func spedisci() async {
        guard !invio, !scelti.isEmpty else { return }
        invio = true
        defer { invio = false }
        errore = nil
        var arrivati: [Destinatario] = []
        var guasto: String?
        for d in scelti {
            do {
                try await manda(a: d)
                arrivati.append(d)
            } catch ErroreNucleo.DispositivoInAttesa {
                guasto = Frasi.t("app_condividi.in_attesa")
                break
            } catch {
                guasto = Frasi.t("app_condividi.non_mandato", ["nome": d.nome])
            }
        }
        scelti.removeAll { arrivati.contains($0) }
        if !arrivati.isEmpty { Task { await elenco.carica() } }
        if let guasto {
            errore = guasto
            return
        }
        guard let primo = arrivati.first else { return }
        sociale.avvisi.di(
            arrivati.count == 1
                ? Frasi.t("app_condividi.mandato_a", ["nome": primo.nome])
                : Frasi.t("app_condividi.mandato_a.tanti", ["n": "\(arrivati.count)"]),
            apre: arrivati.count == 1 ? primo : nil
        )
        chiudi()
    }

    private func manda(a d: Destinatario) async throws {
        let sessioni = try await casa.sessioniPronte()
        let conversazione: Conversazione
        if let gia = d.conversazione(fra: elenco.conversazioni, io: elenco.io) {
            conversazione = gia
        } else {
            conversazione = try await sessioni.creaDiretta(con: d.persona)
            elenco.aggiungi(conversazione)
        }
        // Il gruppo cifrato nasce, o si riprende, aprendola.
        guard try await sessioni.apriConversazione(conversazione: conversazione.id) == .pronta else {
            throw ErroreCasa.irraggiungibile
        }
        let messaggio = PostCondiviso(cosa, miaCasa: sessioni.io().casa).messaggio(di: cosa.autore.displayName)
        _ = try await sessioni.invia(conversazione: conversazione.id, testo: messaggio, risponde: nil)
    }
}

private struct PerAltreApp: Identifiable {
    let id = UUID()
    let cose: [Any]
}

/// Il foglio di condivisione dell'iPhone.
private struct AltreApp: UIViewControllerRepresentable {
    let cose: [Any]

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: cose, applicationActivities: nil)
    }

    func updateUIViewController(_: UIActivityViewController, context: Context) {}
}

// MARK: L'avviso in fondo

/// Una riga che dice che cosa è successo, e se ne va da sola. Sta in un
/// oggetto suo: comparire non fa ridisegnare i post.
@MainActor
final class Avvisi: ObservableObject {
    struct Avviso: Equatable {
        let id = UUID()
        let testo: String
        /// «Vedi» apre la conversazione con questa persona.
        var apre: Destinatario?
    }

    @Published private(set) var adesso: Avviso?

    func di(_ testo: String, apre: Destinatario? = nil) {
        let nuovo = Avviso(testo: testo, apre: apre)
        adesso = nuovo
        UIAccessibility.post(notification: .announcement, argument: testo)
        Task {
            try? await Task.sleep(for: .seconds(apre == nil ? 2 : 4))
            if adesso == nuovo { adesso = nil }
        }
    }

    func via() { adesso = nil }
}

/// Dove si vede l'avviso: in fondo, sopra la barra.
struct MostraAvvisi: ViewModifier {
    @ObservedObject var avvisi: Avvisi
    var sopra: CGFloat = 72
    let vedi: (Destinatario) -> Void

    func body(content: Content) -> some View {
        content
            .overlay(alignment: .bottom) {
                if let avviso = avvisi.adesso {
                    HStack(spacing: 14) {
                        Text(avviso.testo)
                        if let chi = avviso.apre {
                            Button {
                                avvisi.via()
                                vedi(chi)
                            } label: {
                                Text(Frasi.t("app_condividi.vedi"))
                                    .fontWeight(.bold)
                                    .underline()
                                    .contentShape(Rectangle().inset(by: -14))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .font(Tema.corpo(.subheadline, peso: .semibold))
                    .foregroundStyle(Tema.sfondo)
                    .lineLimit(1)
                    .padding(.horizontal, 18)
                    .padding(.vertical, 12)
                    .background(Tema.testo, in: Capsule())
                    .padding(.horizontal, 24)
                    .padding(.bottom, sopra)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
                }
            }
            .animation(.snappy, value: avvisi.adesso)
    }
}

// MARK: La cartolina nella chat

/// Il post condiviso, dentro una nuvoletta: la foto, chi, le prime parole. Un
/// tocco lo apre. La sua altezza è decisa subito, così la chat non salta
/// quando il post arriva.
struct CartolinaPost: View {
    @EnvironmentObject private var casa: Casa
    @EnvironmentObject private var elenco: ElencoChat
    @EnvironmentObject private var sociale: Sociale
    let dove: PostCondiviso

    private enum Stato {
        case carico, guasto, chiuso
        case pronto(PostAperto)
    }

    @State private var stato: Stato = .carico

    static let larghezza: CGFloat = 236
    private static let altezzaFoto: CGFloat = 150

    var body: some View {
        Group {
            switch stato {
            case let .pronto(aperto):
                NavigationLink(value: aperto) { disegno(aperto) }
                    .buttonStyle(.plain)
            case .carico:
                segnaposto { ProgressView() }
                    .accessibilityLabel(Frasi.t("comune.carico"))
            case .chiuso:
                segnaposto { motivo(Frasi.t("app_condividi.chiuso"), "lock") }
            case .guasto:
                Button {
                    Task { await carica() }
                } label: {
                    segnaposto { motivo(Frasi.t("app_condividi.non_arriva"), "arrow.clockwise") }
                }
                .buttonStyle(.plain)
            }
        }
        .frame(width: Self.larghezza)
        .task(id: dove) { await carica() }
    }

    private func disegno(_ aperto: PostAperto) -> some View {
        let risposta = aperto.fuoco.flatMap { id in aperto.commenti.first { $0.id == id } }
        let chi = risposta?.author ?? aperto.post.author
        let testo = risposta?.body ?? aperto.post.body
        return VStack(alignment: .leading, spacing: 0) {
            if dove.foto {
                Color.clear
                    .frame(height: Self.altezzaFoto)
                    .overlay {
                        if let prima = aperto.post.images.first {
                            ImmagineDellaCasa(percorso: aperto.post.sorgente(prima).percorso(miniatura: true), lato: 400)
                        }
                    }
                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
            }
            HStack(spacing: 8) {
                AvatarConCasa(nome: chi.displayName, chiave: chi.username, lato: 24, foto: chi.avatarId,
                              casa: risposta == nil ? aperto.post.remoto?.instanceKey : nil)
                Text(chi.displayName).font(Filo.nome).lineLimit(1)
            }
            .frame(height: 24)
            .padding(.top, 8)
            Text(testo)
                .font(Filo.carattere)
                .lineLimit(2, reservesSpace: true)
                .multilineTextAlignment(.leading)
                .padding(.top, 4)
        }
        .foregroundStyle(Tema.testo)
        .frame(maxWidth: .infinity, alignment: .leading)
        .contentShape(Rectangle())
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("\(Frasi.t(risposta == nil ? "app_condividi.messaggio" : "app_condividi.messaggio.risposta", ["nome": chi.displayName])). \(testo)")
        .accessibilityAddTraits(.isButton)
    }

    /// Alto quanto la cartolina che verrà.
    private func segnaposto(@ViewBuilder _ dentro: () -> some View) -> some View {
        VStack(spacing: 0) {
            if dove.foto { Color.clear.frame(height: Self.altezzaFoto) }
            Color.clear.frame(height: 24).padding(.top, 8)
            Text(" ").font(Filo.carattere).lineLimit(2, reservesSpace: true).padding(.top, 4)
        }
        .frame(maxWidth: .infinity)
        .overlay { dentro() }
        .contentShape(Rectangle())
    }

    private func motivo(_ testo: String, _ simbolo: String) -> some View {
        VStack(spacing: 6) {
            Image(systemName: simbolo)
            Text(testo).multilineTextAlignment(.center)
        }
        .font(Filo.conto)
        .foregroundStyle(Tema.testoTenue)
    }

    private func carica() async {
        // Quello già letto si vede subito, ma si richiede: può non esserci più.
        let prima = sociale.cartoline[dove]
        stato = prima.map(Stato.pronto) ?? .carico
        do {
            let post = try await casa.chiedi(Post.self, "GET", dove.percorso(miaCasa: elenco.io?.casa))
            var aperto = PostAperto(post: post)
            if let risposta = dove.risposta {
                let commenti = try await casa.chiedi(
                    ElencoCommenti.self, "GET", "\(post.percorsoBase)/comments"
                ).comments
                // La risposta non c'è più: resta il post.
                if commenti.contains(where: { $0.id == risposta && !$0.deleted }) {
                    aperto.fuoco = risposta
                    aperto.commenti = commenti
                }
            }
            sociale.cartoline[dove] = aperto
            stato = .pronto(aperto)
        } catch is CancellationError {
            return
        } catch ErroreCasa.risposta(stato: 404, _) {
            // Eliminato, o non è per te: la Casa non dice quale dei due.
            sociale.cartoline[dove] = nil
            stato = .chiuso
        } catch {
            if !Task.isCancelled, prima == nil { stato = .guasto }
        }
    }
}
