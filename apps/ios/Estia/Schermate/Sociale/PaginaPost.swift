// Il post aperto, come in Threads: in alto il post intero, sotto le risposte,
// in fondo il campo «Rispondi a…» sempre pronto. Le risposte alle risposte
// stanno un passo più a destra, legate da una linea; oltre il secondo
// livello si nascondono dietro «Vedi altre N risposte».

import SwiftUI
import UIKit

struct PaginaPost: View {
    @EnvironmentObject private var casa: Casa
    @Environment(\.dismiss) private var chiudi

    @State private var post: Post
    @State private var commenti: [Commento] = []
    @State private var carico = true
    @State private var errore: String?
    @State private var testo = ""
    @State private var rispondiA: Commento?
    @State private var invio = false
    @State private var daEliminare: Commento?
    /// I rami aperti oltre il secondo livello.
    @State private var aperti: Set<String> = []
    @FocusState private var campoAttivo: Bool

    init(post: Post) {
        _post = State(initialValue: post)
    }

    private var perPadre: [String: [Commento]] {
        Dictionary(grouping: commenti, by: { $0.parentId ?? "" })
            .mapValues { $0.sorted { $0.createdAt < $1.createdAt } }
    }

    /// Ciò che si vede, in ordine: le prime risposte, le loro risposte, e il
    /// resto solo se il ramo è aperto.
    private var voci: [VoceRisposta] {
        let figli = perPadre
        let ids = Set(commenti.map(\.id))
        var risultato: [VoceRisposta] = []
        var visti = Set<String>()

        func discendenti(_ id: String) -> [Commento] {
            var tutti: [Commento] = []
            for f in figli[id] ?? [] {
                tutti.append(f)
                tutti += discendenti(f.id)
            }
            return tutti
        }

        // Le risposte il cui padre non è arrivato contano come prime.
        let prime = commenti.filter { $0.parentId == nil || !ids.contains($0.parentId!) }
            .sorted { $0.createdAt < $1.createdAt }
        for c in prime where !visti.contains(c.id) {
            visti.insert(c.id)
            let sotto = figli[c.id] ?? []
            risultato.append(VoceRisposta(commento: c, livello: 0, linea: !sotto.isEmpty, nascoste: 0))
            for r in sotto where !visti.contains(r.id) {
                visti.insert(r.id)
                let resto = discendenti(r.id)
                let aperto = aperti.contains(r.id)
                risultato.append(VoceRisposta(commento: r, livello: 1, linea: false,
                                              nascoste: aperto ? 0 : resto.count))
                if aperto {
                    for d in resto where !visti.contains(d.id) {
                        visti.insert(d.id)
                        risultato.append(VoceRisposta(commento: d, livello: 2, linea: false, nascoste: 0))
                    }
                } else {
                    for d in resto { visti.insert(d.id) }
                }
            }
        }
        return risultato
    }

    private var inCasa: Bool { post.remoto == nil && post.scope == "local" }

    private var vive: Int { commenti.filter { !$0.deleted }.count }

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 0) {
                SchedaPost(
                    post: post,
                    cambiato: { post = $0 },
                    eliminato: { _ in chiudi() },
                    aperto: true,
                    rispondi: {
                        rispondiA = nil
                        campoAttivo = true
                    }
                )
                Divider().overlay(Tema.bordo)

                if let errore {
                    Nota(testo: errore, guasto: true).padding(16)
                }
                if carico && commenti.isEmpty {
                    ProgressView(Frasi.t("post.carico_commenti"))
                        .font(Tema.corpo())
                        .frame(maxWidth: .infinity)
                        .padding(32)
                } else if commenti.isEmpty {
                    Text(Frasi.t("app_ui.risposte.nessuna"))
                        .font(Tema.corpo(.subheadline))
                        .foregroundStyle(Tema.testoTenue)
                        .frame(maxWidth: .infinity)
                        .padding(32)
                }
                ForEach(voci) { voce in
                    RigaRisposta(
                        voce: voce,
                        cuorePossibile: post.remoto == nil,
                        rispondi: {
                            rispondiA = voce.commento
                            campoAttivo = true
                        },
                        cuore: { await cuore(voce.commento) }
                    )
                    .contextMenu { menu(voce.commento) }
                    if voce.nascoste > 0 {
                        Button {
                            withAnimation(.snappy) { _ = aperti.insert(voce.commento.id) }
                        } label: {
                            HStack(spacing: 6) {
                                Text(Frasi.n("app_ui.risposte.altre", voce.nascoste))
                                Image(systemName: "chevron.down")
                            }
                            .font(Tema.corpo(.footnote, peso: .semibold))
                            .foregroundStyle(Tema.testo)
                            .padding(.leading, 104)
                            .padding(.vertical, 6)
                            .frame(minHeight: 44)
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            .padding(.bottom, 16)
            .colonna()
        }
        .background(Tema.sfondo)
        .scrollDismissesKeyboard(.interactively)
        .navigationTitle(Frasi.t("app_ui.post"))
        .navigationBarTitleDisplayMode(.inline)
        // Al posto di «Post», chi lo può leggere.
        .toolbar {
            ToolbarItem(placement: .principal) {
                HStack(spacing: 8) {
                    Bollino(lente: inCasa ? .istanza : .rete)
                    Text(inCasa
                        ? Frasi.t("app_ui.solo_casa", ["casa": casa.nomeIstanza])
                        : Frasi.t("app_ui.in_rete"))
                        .font(Tema.corpo(.body, peso: .bold))
                        .foregroundStyle(Tema.testo)
                        .lineLimit(1)
                }
                .accessibilityElement(children: .combine)
            }
        }
        .toolbar(.hidden, for: .tabBar)
        .safeAreaInset(edge: .bottom) { campo.colonna() }
        .refreshable { await carica() }
        .task { await carica() }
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

    @ViewBuilder
    private func menu(_ c: Commento) -> some View {
        if !c.deleted {
            Button {
                rispondiA = c
                campoAttivo = true
            } label: {
                Label(Frasi.t("commento.rispondi"), systemImage: "arrowshape.turn.up.left")
            }
            Button {
                UIPasteboard.general.string = c.body
            } label: {
                Label(Frasi.t("app_ui.copia"), systemImage: "doc.on.doc")
            }
        }
        if c.canDelete && post.remoto == nil && !c.deleted {
            Button(role: .destructive) {
                daEliminare = c
            } label: {
                Label(Frasi.t("comune.elimina"), systemImage: "trash")
            }
        }
    }

    private var campo: some View {
        VStack(alignment: .leading, spacing: 6) {
            if let rispondiA {
                HStack {
                    Text(Frasi.t("commento.risposta_a", ["nome": rispondiA.author.displayName]))
                        .font(Tema.corpo(.footnote))
                        .foregroundStyle(Tema.testoTenue)
                    Spacer()
                    Button {
                        self.rispondiA = nil
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .foregroundStyle(Tema.testoTenue)
                    }
                    .accessibilityLabel(Frasi.t("comune.annulla"))
                }
                .padding(.horizontal, 6)
            }
            HStack(alignment: .bottom, spacing: 8) {
                if let io = casa.utente {
                    Avatar(nome: io.displayName, chiave: io.username, lato: 30, foto: io.avatarId)
                        .padding(.bottom, 6)
                }
                TextField(segnaposto, text: $testo, axis: .vertical)
                    .font(Tema.corpo())
                    .lineLimit(1...5)
                    .focused($campoAttivo)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 10)
                    .modifier(Vetro(forma: RoundedRectangle(cornerRadius: 21, style: .continuous)))
                    .accessibilityLabel(Frasi.t("commento.testo"))
                Button {
                    Task { await invia() }
                } label: {
                    Group {
                        if invio {
                            ProgressView()
                        } else {
                            Image(systemName: "arrow.up")
                                .font(.body.weight(.semibold))
                        }
                    }
                    .frame(width: 30, height: 30)
                }
                .modifier(PulsanteTondo())
                .disabled(testo.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || invio)
                .accessibilityLabel(Frasi.t("comune.invia"))
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
    }

    private var segnaposto: String {
        let chi = rispondiA?.author ?? post.author
        if chi.username == casa.utente?.username && post.remoto == nil { return Frasi.t("commento.rispondi_a_te") }
        return Frasi.t("commento.rispondi_a", ["nome": chi.displayName])
    }

    private func contati() {
        var nuovo = post
        nuovo.commentCount = vive
        post = nuovo
    }

    private func carica() async {
        carico = true
        defer { carico = false }
        do {
            commenti = try await casa.chiedi(ElencoCommenti.self, "GET", "\(post.percorsoBase)/comments").comments
            errore = nil
            contati()
        } catch {
            errore = Frasi.errore(error, ripiego: Frasi.t("post.errore_commenti"))
        }
    }

    private func invia() async {
        let corpo = testo.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !corpo.isEmpty else { return }
        invio = true
        defer { invio = false }
        do {
            let nuovo = try await casa.chiedi(
                Commento.self, "POST", "\(post.percorsoBase)/comments",
                corpo: NuovoCommento(body: corpo, parentId: rispondiA?.id)
            )
            commenti.append(nuovo)
            if let padre = rispondiA?.id { aperti.insert(padre) }
            testo = ""
            rispondiA = nil
            errore = nil
            contati()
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
    }

    private func elimina(_ c: Commento) async {
        do {
            try await casa.esegui("DELETE", "/api/v1/comments/\(Percorso.pezzo(c.id))")
            await carica()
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
                PaginaPost(post: post)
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

struct VoceRisposta: Identifiable {
    let commento: Commento
    /// 0 risponde al post, 1 a una risposta, 2 più in fondo (ramo aperto).
    let livello: Int
    /// Una linea scende dall'avatar verso le sue risposte.
    let linea: Bool
    /// Quante risposte più in fondo restano chiuse sotto questa.
    let nascoste: Int
    var id: String { commento.id }
}

private struct RigaRisposta: View {
    let voce: VoceRisposta
    let cuorePossibile: Bool
    var rispondi: () -> Void
    var cuore: () async -> Void

    private var commento: Commento { voce.commento }
    /// Le risposte a un post di questa Casa vengono da chi ci abita.
    private var dicasa: Bool { cuorePossibile }

    private var nome: some View {
        Text(commento.author.displayName)
            .font(Tema.corpo(.footnote, peso: .semibold))
            .foregroundStyle(Tema.testo)
    }

    var body: some View {
        HStack(alignment: .top, spacing: 10) {
            VStack(spacing: 4) {
                Avatar(nome: commento.author.displayName, chiave: commento.author.username,
                       lato: voce.livello == 0 ? 36 : 28, foto: commento.author.avatarId)
                if voce.linea {
                    Capsule()
                        .fill(Tema.bordo)
                        .frame(width: 2)
                        .frame(maxHeight: .infinity)
                }
            }
            VStack(alignment: .leading, spacing: 4) {
                if commento.deleted {
                    Text(Frasi.t("commento.eliminato"))
                        .font(Tema.corpo(.subheadline))
                        .italic()
                        .foregroundStyle(Tema.testoTenue)
                } else {
                    HStack(spacing: 6) {
                        if dicasa {
                            NavigationLink(value: RiferimentoPersona(username: commento.author.username, instanceKey: nil)) {
                                nome
                            }
                            .buttonStyle(.plain)
                        } else {
                            nome
                        }
                        Text(QuandoPost.breve(commento.createdAt))
                            .font(Tema.corpo(.footnote))
                            .foregroundStyle(Tema.testoTenue)
                    }
                    if commento.hidden {
                        Text(commento.body.isEmpty ? Frasi.t("commento.nascosto.vuoto") : Frasi.t("commento.nascosto.visibile"))
                            .font(Tema.corpo(.footnote))
                            .foregroundStyle(Tema.testoTenue)
                    }
                    if !commento.body.isEmpty {
                        Text(commento.body)
                            .font(Tema.corpo(.subheadline))
                            .foregroundStyle(Tema.testo)
                            .fixedSize(horizontal: false, vertical: true)
                            .textSelection(.enabled)
                    }
                    HStack(spacing: 18) {
                        if cuorePossibile {
                            Button {
                                Task { await cuore() }
                            } label: {
                                HStack(spacing: 4) {
                                    Image(systemName: commento.liked ? "heart.fill" : "heart")
                                        .foregroundStyle(commento.liked ? Tema.cuore : Tema.testoTenue)
                                        .symbolEffect(.bounce, value: commento.liked)
                                    if commento.likeCount > 0 {
                                        Text("\(commento.likeCount)")
                                    }
                                }
                                .frame(minHeight: 32)
                                .contentShape(Rectangle())
                            }
                            .accessibilityLabel(commento.liked ? Frasi.t("post.togli_mi_piace") : Frasi.t("post.metti_mi_piace"))
                            .sensoryFeedback(.impact(weight: .light), trigger: commento.liked)
                        }
                        Button(action: rispondi) {
                            Text(Frasi.t("commento.rispondi"))
                                .frame(minHeight: 32)
                                .contentShape(Rectangle())
                        }
                    }
                    .font(Tema.corpo(.footnote, peso: .semibold))
                    .foregroundStyle(Tema.testoTenue)
                    .buttonStyle(.plain)
                }
            }
            Spacer(minLength: 0)
        }
        .fixedSize(horizontal: false, vertical: true)
        .padding(.leading, 16 + CGFloat(voce.livello) * 44)
        .padding(.trailing, 16)
        .padding(.top, 10)
    }
}
