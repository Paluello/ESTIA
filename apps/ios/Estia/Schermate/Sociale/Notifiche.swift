// Le notifiche: chi ha messo un cuore, chi ha risposto, chi vuole seguirti, chi
// ti tende la mano. Un elenco solo, dal più recente: la Casa tiene due conti,
// uno per lente ([ADR 0025] §4), e qui si leggono insieme. I cuori sullo stesso
// post arrivano già raccolti in una riga sola.

import SwiftUI

struct SchermataNotifiche: View {
    @EnvironmentObject private var casa: Casa
    @EnvironmentObject private var attivita: ContoNotifiche

    /// Una notifica, con la lente da cui viene: solo i post della Casa si
    /// aprono sapendone l'id.
    private struct Voce: Identifiable {
        let lente: Lente
        let notifica: Notifica
        var id: String { "\(lente.rawValue)/\(notifica.id)" }
    }

    @State private var voci: [Voce] = []
    @State private var cursori: [Lente: String] = [:]
    @State private var carico = true
    @State private var errore: String?
    @State private var lavoro: String?

    /// La mano appena tesa sta in cima, col pavimento della sua Casa.
    private var mano: Voce? { voci.first { $0.notifica.tipo == "stretta_tesa" && $0.notifica.nuova } }

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 0) {
                if let errore {
                    Nota(testo: errore, guasto: true)
                        .padding(.horizontal, 16)
                        .padding(.bottom, 8)
                }
                if voci.isEmpty {
                    if carico {
                        ProgressView(Frasi.t("notifiche.carico"))
                            .font(Tema.corpo())
                            .frame(maxWidth: .infinity)
                            .padding(.top, 100)
                    } else if errore == nil {
                        VStack(alignment: .leading, spacing: 6) {
                            Text(Frasi.t("notifiche.vuoto.titolo"))
                                .font(Tema.misura(21, relativo: .title3, peso: .bold))
                                .foregroundStyle(Tema.testo)
                            Text(Frasi.t("app_ui.notifiche.vuoto"))
                                .font(Tema.corpo())
                                .foregroundStyle(Tema.testoTenue)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                        .padding(.horizontal, 16)
                        .padding(.top, 24)
                    }
                }
                if let mano { cartolina(mano.notifica) }
                ForEach(voci) { v in
                    if v.id != mano?.id {
                        riga(v)
                            .onAppear {
                                if v.id == voci.last?.id { Task { await ancora() } }
                            }
                    }
                }
            }
            .padding(.top, 4)
            .padding(.bottom, 24)
            .colonna()
        }
        .background(Tema.sfondo)
        .safeAreaInset(edge: .top, spacing: 0) {
            Text(Frasi.t("nav.notifiche"))
                .font(Tema.titolo(28, relativo: .title))
                .tracking(-0.4)
                .foregroundStyle(Tema.testo)
                .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                .padding(.horizontal, 16)
                .padding(.vertical, 4)
                .colonna()
                .background(Tema.sfondo)
                .accessibilityAddTraits(.isHeader)
        }
        .navigationTitle(Frasi.t("nav.notifiche"))
        .toolbar(.hidden, for: .navigationBar)
        .refreshable { await carica() }
        .task { await carica() }
    }

    /// Chi ti tende la mano: il pavimento della sua Casa e l'invito a vedere chi è.
    @ViewBuilder
    private func cartolina(_ n: Notifica) -> some View {
        if let primo = n.attori.first {
            VStack(spacing: 0) {
                if let chiave = primo.istanza?.instanceKey ?? casa.istanza?.publicKey {
                    Pavimento(chiave: chiave).frame(height: 84)
                }
                VStack(alignment: .leading, spacing: 12) {
                    Text(primo.istanza.map {
                        Frasi.t("app_ui.notifiche.mano_da", ["nome": primo.displayName, "casa": $0.nome])
                    } ?? Frasi.t("app_ui.notifiche.mano", ["nome": primo.displayName]))
                        .font(Tema.corpo())
                        .foregroundStyle(Tema.testo)
                        .fixedSize(horizontal: false, vertical: true)
                    NavigationLink(value: persona(primo)) {
                        Text(Frasi.t("app_ui.notifiche.vedi_chi_e"))
                    }
                    .buttonStyle(PulsanteLargoScuro())
                }
                .padding(14)
            }
            .background(Tema.superficie2)
            .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
            .padding(.horizontal, 16)
            .padding(.bottom, 14)
        }
    }

    private func persona(_ attore: Notifica.Attore) -> RiferimentoPersona {
        RiferimentoPersona(username: attore.username, instanceKey: attore.istanza?.instanceKey)
    }

    @ViewBuilder
    private func riga(_ v: Voce) -> some View {
        let n = v.notifica
        if let postId = n.oggetto?.postId, v.lente == .istanza {
            NavigationLink(value: PaginaEstia.post(postId)) { contenuto(n) }
                .buttonStyle(.plain)
        } else if let primo = n.attori.first, n.tipo != "follow_richiesta" {
            NavigationLink(value: persona(primo)) { contenuto(n) }
                .buttonStyle(.plain)
        } else {
            contenuto(n)
        }
    }

    private func contenuto(_ n: Notifica) -> some View {
        HStack(alignment: .top, spacing: 12) {
            if let primo = n.attori.first {
                AvatarConCasa(nome: primo.displayName, chiave: primo.username, lato: 44,
                              casa: primo.istanza?.instanceKey)
            }
            VStack(alignment: .leading, spacing: 4) {
                (Text(chi(n)).fontWeight(.bold) + Text(" " + cosa(n)))
                    .font(Tema.corpo())
                    .foregroundStyle(Tema.testo)
                    .fixedSize(horizontal: false, vertical: true)
                if let detto = n.oggetto?.risposta ?? n.oggetto?.anteprima, !detto.isEmpty {
                    Text(detto)
                        .font(Tema.corpo(.subheadline))
                        .foregroundStyle(Tema.testoTenue)
                        .lineLimit(2)
                }
                if n.tipo == "follow_richiesta", let id = n.followerId {
                    HStack(spacing: 8) {
                        Button(lavoro == "accetta:\(id)" ? Frasi.t("profilo.accetto") : Frasi.t("profilo.accetta")) {
                            Task { await decidi(id, accetta: true) }
                        }
                        .modifier(PulsantePieno())
                        Button(lavoro == "rifiuta:\(id)" ? Frasi.t("profilo.rifiuto") : Frasi.t("profilo.rifiuta")) {
                            Task { await decidi(id, accetta: false) }
                        }
                        .modifier(PulsanteChiaro())
                    }
                    .font(Tema.corpo(.subheadline, peso: .bold))
                    .disabled(lavoro != nil)
                    .padding(.top, 4)
                }
            }
            Spacer(minLength: 4)
            HStack(spacing: 6) {
                Text(QuandoPost.breve(n.quando))
                    .font(Tema.misura(14, relativo: .subheadline))
                    .monospacedDigit()
                    .foregroundStyle(Tema.testoTenue)
                if n.nuova {
                    Circle().fill(Tema.rosso).frame(width: 8, height: 8)
                        .accessibilityLabel(Frasi.t("app_ui.notifiche.nuova"))
                }
            }
            .padding(.top, 2)
        }
        .multilineTextAlignment(.leading)
        .padding(.horizontal, 16)
        .padding(.vertical, 11)
        .frame(maxWidth: .infinity, alignment: .leading)
        .contentShape(Rectangle())
    }

    private func chi(_ n: Notifica) -> String {
        let nomi = n.attori.prefix(2).map(\.displayName).joined(separator: ", ")
        guard n.altri > 0 else { return nomi }
        return Frasi.n("notifiche.altri", n.altri, ["nomi": nomi])
    }

    private func cosa(_ n: Notifica) -> String {
        let quanti = n.attori.count + n.altri
        switch n.tipo {
        case "cuore_post": return Frasi.n("notifiche.cuore_post", quanti)
        case "cuore_commento": return Frasi.n("notifiche.cuore_commento", quanti)
        case "risposta_post": return Frasi.t("notifiche.risposta_post")
        case "risposta_commento": return Frasi.t("notifiche.risposta_commento")
        case "follow_richiesta": return Frasi.t("notifiche.follow_richiesta")
        case "stretta_tesa": return Frasi.t("notifiche.stretta_tesa")
        case "stretta_fatta": return Frasi.t("notifiche.stretta_fatta")
        default: return Frasi.t("notifiche.follow_nuovo")
        }
    }

    private func leggi(_ lente: Lente, dopo cursore: String? = nil) async throws -> PaginaNotifiche {
        try await casa.chiedi(PaginaNotifiche.self, "GET", Percorso.con("/api/v1/notifiche", [
            ("lente", lente.ambito), ("filtro", "tutte"), ("cursor", cursore),
        ]))
    }

    private static func ordina(_ voci: [Voce]) -> [Voce] {
        voci.sorted { $0.notifica.quando > $1.notifica.quando }
    }

    private func carica() async {
        carico = true
        defer { carico = false }
        do {
            async let inCasa = leggi(.istanza)
            async let inRete = leggi(.rete)
            let pagine: [(Lente, PaginaNotifiche)] = [(.istanza, try await inCasa), (.rete, try await inRete)]
            voci = Self.ordina(pagine.flatMap { lente, pagina in
                pagina.notifiche.map { Voce(lente: lente, notifica: $0) }
            })
            cursori = [:]
            errore = nil
            for (lente, pagina) in pagine {
                cursori[lente] = pagina.nextCursor
                if pagina.nuove > 0 {
                    try? await casa.esegui("POST", "/api/v1/notifiche/viste", corpo: NotificheViste(lente: lente.ambito))
                }
            }
            await attivita.aggiorna(casa)
        } catch {
            guard !Task.isCancelled else { return }
            errore = Frasi.errore(error, ripiego: Frasi.t("notifiche.errore"))
        }
    }

    private func ancora() async {
        for (lente, cursore) in cursori {
            guard let pagina = try? await leggi(lente, dopo: cursore) else { continue }
            let visti = Set(voci.map(\.id))
            let nuove = pagina.notifiche.map { Voce(lente: lente, notifica: $0) }.filter { !visti.contains($0.id) }
            voci = Self.ordina(voci + nuove)
            cursori[lente] = pagina.nextCursor
        }
    }

    private func decidi(_ id: String, accetta: Bool) async {
        lavoro = (accetta ? "accetta:" : "rifiuta:") + id
        defer { lavoro = nil }
        do {
            if accetta {
                try await casa.esegui("POST", "/api/v1/profile/followers/\(Percorso.pezzo(id))/accetta")
            } else {
                try await casa.esegui("DELETE", "/api/v1/profile/followers/\(Percorso.pezzo(id))")
            }
            await carica()
        } catch {
            errore = Frasi.errore(error, ripiego: Frasi.t("notifiche.errore_richiesta"))
        }
    }
}
