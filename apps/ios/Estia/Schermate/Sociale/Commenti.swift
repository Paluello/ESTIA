// I commenti di un post, in un foglio che sale dal basso: si leggono, si
// risponde a uno di loro, si scrive in fondo. Le risposte stanno sotto il
// commento a cui rispondono, rientrate.

import SwiftUI

struct FoglioCommenti: View {
    @EnvironmentObject private var casa: Casa
    @Environment(\.dismiss) private var chiudi
    let post: Post
    /// Quanti sono adesso, perché la scheda aggiorni il suo numero.
    var contati: (Int) -> Void = { _ in }

    @State private var commenti: [Commento] = []
    @State private var carico = true
    @State private var errore: String?
    @State private var testo = ""
    @State private var rispondiA: Commento?
    @State private var invio = false
    @State private var daEliminare: Commento?
    @FocusState private var campoAttivo: Bool

    /// L'albero appiattito: ogni commento con la sua profondità.
    private var ordinati: [VoceCommento] {
        let perPadre = Dictionary(grouping: commenti, by: { $0.parentId ?? "" })
        var risultato: [VoceCommento] = []
        var visti = Set<String>()
        func aggiungi(_ padre: String, _ profondita: Int) {
            for c in (perPadre[padre] ?? []).sorted(by: { $0.createdAt < $1.createdAt }) where !visti.contains(c.id) {
                visti.insert(c.id)
                risultato.append(VoceCommento(commento: c, profondita: profondita))
                aggiungi(c.id, profondita + 1)
            }
        }
        aggiungi("", 0)
        // Le risposte il cui padre non è arrivato restano comunque visibili.
        for c in commenti where !visti.contains(c.id) {
            risultato.append(VoceCommento(commento: c, profondita: 0))
        }
        return risultato
    }

    var body: some View {
        NavigationStack {
            Group {
                if carico && commenti.isEmpty {
                    ProgressView(Frasi.t("post.carico_commenti"))
                        .font(Tema.corpo())
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else if commenti.isEmpty {
                    Avviso(titolo: Frasi.t("commento.nessun_commento"), testo: errore ?? "")
                } else {
                    List {
                        if let errore {
                            Nota(testo: errore, guasto: true)
                                .listRowBackground(Color.clear)
                                .listRowSeparator(.hidden)
                        }
                        ForEach(ordinati) { voce in
                            RigaCommento(
                                commento: voce.commento,
                                risposta: voce.profondita > 0,
                                cuorePossibile: post.remoto == nil,
                                rispondi: {
                                    rispondiA = voce.commento
                                    campoAttivo = true
                                },
                                cuore: { await cuore(voce.commento) }
                            )
                            .padding(.leading, CGFloat(min(voce.profondita, 3)) * 28)
                            .listRowBackground(Color.clear)
                            .listRowSeparator(.hidden)
                            .swipeActions(edge: .trailing) {
                                if voce.commento.canDelete && post.remoto == nil && !voce.commento.deleted {
                                    Button(Frasi.t("comune.elimina"), role: .destructive) {
                                        daEliminare = voce.commento
                                    }
                                }
                            }
                            .contextMenu {
                                if !voce.commento.deleted {
                                    Button {
                                        rispondiA = voce.commento
                                        campoAttivo = true
                                    } label: {
                                        Label(Frasi.t("commento.rispondi"), systemImage: "arrowshape.turn.up.left")
                                    }
                                }
                                if voce.commento.canDelete && post.remoto == nil && !voce.commento.deleted {
                                    Button(role: .destructive) {
                                        daEliminare = voce.commento
                                    } label: {
                                        Label(Frasi.t("comune.elimina"), systemImage: "trash")
                                    }
                                }
                            }
                        }
                    }
                    .listStyle(.plain)
                    .scrollContentBackground(.hidden)
                }
            }
            .background(Tema.sfondo)
            .navigationTitle(Frasi.n("post.commenti", max(post.commentCount, commenti.count)))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button {
                        chiudi()
                    } label: {
                        Image(systemName: "xmark")
                    }
                    .accessibilityLabel(Frasi.t("comune.chiudi"))
                }
            }
            .safeAreaInset(edge: .bottom) { campo }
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
        .presentationDetents([.medium, .large])
        .presentationDragIndicator(.visible)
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
            }
            HStack(alignment: .bottom, spacing: 8) {
                TextField(segnaposto, text: $testo, axis: .vertical)
                    .font(Tema.corpo())
                    .lineLimit(1...5)
                    .focused($campoAttivo)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 10)
                    .modifier(Vetro(forma: RoundedRectangle(cornerRadius: 20, style: .continuous)))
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
        guard let rispondiA else { return Frasi.t("commento.testo") }
        if rispondiA.author.username == casa.utente?.username { return Frasi.t("commento.rispondi_a_te") }
        return Frasi.t("commento.rispondi_a", ["nome": rispondiA.author.displayName])
    }

    private func carica() async {
        carico = true
        defer { carico = false }
        do {
            commenti = try await casa.chiedi(ElencoCommenti.self, "GET", "\(post.percorsoBase)/comments").comments
            errore = nil
            contati(commenti.filter { !$0.deleted }.count)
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
            testo = ""
            rispondiA = nil
            errore = nil
            contati(commenti.filter { !$0.deleted }.count)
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

private struct VoceCommento: Identifiable {
    let commento: Commento
    let profondita: Int
    var id: String { commento.id }
}

private struct RigaCommento: View {
    let commento: Commento
    let risposta: Bool
    let cuorePossibile: Bool
    var rispondi: () -> Void
    var cuore: () async -> Void

    var body: some View {
        HStack(alignment: .top, spacing: 10) {
            Avatar(nome: commento.author.displayName, chiave: commento.author.username, lato: risposta ? 28 : 34)
            VStack(alignment: .leading, spacing: 4) {
                if commento.deleted {
                    Text(Frasi.t("commento.eliminato"))
                        .font(Tema.corpo(.subheadline))
                        .italic()
                        .foregroundStyle(Tema.testoTenue)
                } else {
                    HStack(spacing: 6) {
                        Text(commento.author.displayName)
                            .font(Tema.corpo(.footnote, peso: .semibold))
                            .foregroundStyle(Tema.testo)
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
                    }
                    Button(Frasi.t("commento.rispondi"), action: rispondi)
                        .font(Tema.corpo(.footnote, peso: .semibold))
                        .foregroundStyle(Tema.testoTenue)
                        .buttonStyle(.plain)
                }
            }
            Spacer(minLength: 0)
            if cuorePossibile && !commento.deleted {
                Button {
                    Task { await cuore() }
                } label: {
                    VStack(spacing: 2) {
                        Image(systemName: commento.liked ? "heart.fill" : "heart")
                            .foregroundStyle(commento.liked ? Tema.pericolo : Tema.testoTenue)
                            .symbolEffect(.bounce, value: commento.liked)
                        if commento.likeCount > 0 {
                            Text("\(commento.likeCount)")
                                .font(Tema.corpo(.caption2))
                                .foregroundStyle(Tema.testoTenue)
                        }
                    }
                    .frame(minWidth: 30)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(commento.liked ? Frasi.t("post.togli_mi_piace") : Frasi.t("post.metti_mi_piace"))
                .sensoryFeedback(.impact(weight: .light), trigger: commento.liked)
            }
        }
        .padding(.vertical, 4)
    }
}
