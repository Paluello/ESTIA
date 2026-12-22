// Le Case vicine: quelle collegate alla propria. L'elenco viene dalle fonti
// della Rete (`/api/v1/posts/sources`), che ogni membro può leggere; i post di
// una Casa sono quelli delle persone che segui lì.

import SwiftUI

enum CaseVicine {
    @MainActor
    static func leggi(_ casa: Casa) async -> [CasaVicina] {
        let fonti = try? await casa.chiedi(
            FontiBacheca.self, "GET", Percorso.con("/api/v1/posts/sources", [("feed", "seguiti")])
        )
        return (fonti?.remotes ?? []).map { CasaVicina(chiave: $0.instanceKey, nome: $0.istanza) }
    }
}

/// Impostazioni → Case vicine.
struct SchermataCaseVicine: View {
    @EnvironmentObject private var casa: Casa
    @State private var vicine: [CasaVicina]?

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 0) {
                Text(vicine?.isEmpty == true
                    ? Frasi.t("app_ui.case_vicine.nessuna")
                    : Frasi.t("app_ui.case_vicine.spiega", ["casa": casa.nomeIstanza]))
                    .font(Tema.misura(18))
                    .lineSpacing(3)
                    .foregroundStyle(Tema.testo)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.bottom, 16)
                if vicine == nil {
                    ProgressView().frame(maxWidth: .infinity).padding(40)
                }
                ForEach(vicine ?? []) { v in
                    NavigationLink(value: PaginaEstia.vicina(v)) {
                        VStack(spacing: 0) {
                            HStack(spacing: 14) {
                                Piastrella(chiave: v.chiave, lato: 44)
                                Text(v.nome)
                                    .font(Tema.corpo(.body, peso: .bold))
                                    .foregroundStyle(Tema.testo)
                                    .lineLimit(2)
                                Spacer(minLength: 8)
                                Freccetta()
                            }
                            .padding(.vertical, 11)
                            Divider().overlay(Tema.bordo)
                        }
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 16)
            .colonna()
        }
        .background(Tema.sfondo)
        .navigationTitle(Frasi.t("app_ui.case_vicine"))
        .navigationBarTitleDisplayMode(.inline)
        .refreshable { vicine = await CaseVicine.leggi(casa) }
        .task { vicine = await CaseVicine.leggi(casa) }
    }
}

/// Un'altra Casa: il suo pavimento, chi segui lì, e i loro post della Rete. Se
/// non risponde il pavimento perde il colore, e si dice perché.
struct SchermataCasaVicina: View {
    @EnvironmentObject private var casa: Casa
    @EnvironmentObject private var sociale: Sociale
    let vicina: CasaVicina

    @State private var post: [Post] = []
    @State private var carico = true
    @State private var spenta = false

    private var conosciuti: [Seguito] {
        (sociale.relazioni?.following ?? []).filter { $0.instanceKey == vicina.chiave }
    }

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                TestataCasa(nome: vicina.nome, chiave: vicina.chiave, spenta: spenta)
                LazyVStack(alignment: .leading, spacing: 0) {
                    VStack(alignment: .leading, spacing: 24) {
                        if spenta {
                            VStack(alignment: .leading, spacing: 3) {
                                Text(Frasi.t("app_ui.vicina.spenta"))
                                    .font(Tema.corpo(.body, peso: .bold))
                                Text(Frasi.t("app_ui.vicina.spenta.testo"))
                                    .font(Tema.corpo(.callout))
                                    .fixedSize(horizontal: false, vertical: true)
                            }
                            .foregroundStyle(Tema.testo)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(16)
                            .background(Tema.superficie2, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                        }
                        VStack(alignment: .leading, spacing: 6) {
                            TitoloSezione(Frasi.t("app_ui.vicina.conosci"))
                            if conosciuti.isEmpty {
                                Text(Frasi.t("app_ui.vicina.nessuno"))
                                    .font(Tema.corpo())
                                    .foregroundStyle(Tema.testoTenue)
                                    .fixedSize(horizontal: false, vertical: true)
                            }
                            ForEach(conosciuti) { s in
                                RigaDiPersona(
                                    chi: RiferimentoPersona(username: s.username, instanceKey: s.instanceKey),
                                    nome: nome(di: s),
                                    nota: s.state == "accettato" ? Frasi.t("cerca.lo_segui") : Frasi.t("profilo.richiesta_in_attesa")
                                )
                            }
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.top, 22)
                    .padding(.bottom, 24)
                    if !post.isEmpty {
                        HStack(spacing: 8) {
                            Bollino(lente: .rete, lato: 24)
                            Text(Frasi.t("app_ui.rete"))
                                .font(Tema.titolo(24, relativo: .title2))
                                .foregroundStyle(Tema.testo)
                        }
                        .frame(minHeight: 44)
                        .padding(.horizontal, 16)
                        .padding(.bottom, 6)
                        Rectangle().fill(Tema.rete).frame(height: 3)
                        ForEach(post) { p in
                            SchedaPost(
                                post: p,
                                cambiato: { nuovo in
                                    if let i = post.firstIndex(where: { $0.id == nuovo.id }) { post[i] = nuovo }
                                },
                                eliminato: { id in post.removeAll { $0.id == id } }
                            )
                            Divider().overlay(Tema.bordo)
                        }
                    } else if carico {
                        ProgressView().frame(maxWidth: .infinity).padding(24)
                    }
                }
                .padding(.bottom, 40)
                .colonna()
            }
        }
        .ignoresSafeArea(edges: .top)
        .background(Tema.sfondo)
        .navigationTitle(vicina.nome)
        .navigationBarTitleDisplayMode(.inline)
        .soloIndietro()
        .refreshable { await carica() }
        .task { await carica() }
    }

    /// Il nome che si dà, se un suo post l'ha già detto; altrimenti il nome utente.
    private func nome(di s: Seguito) -> String {
        post.first { $0.author.username == s.username }?.author.displayName ?? "@\(s.username)"
    }

    private func carica() async {
        carico = true
        defer { carico = false }
        async let relazioni: Void = sociale.caricaRelazioni(casa)
        let pagina = try? await casa.chiedi(
            PaginaBacheca.self, "GET",
            Percorso.con("/api/v1/posts", [("feed", "seguiti"), ("instanceKey", vicina.chiave)])
        )
        if let pagina {
            post = pagina.posts
            spenta = pagina.mancanti?.contains { $0.instanceKey == vicina.chiave } ?? false
        }
        _ = await relazioni
    }
}
