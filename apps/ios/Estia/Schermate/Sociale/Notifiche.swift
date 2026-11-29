// L'attività: chi ha messo un cuore, chi ha risposto, chi vuole seguirti. Segue
// la stessa lente della bacheca ([ADR 0025] §4): in Casa ciò che riguarda le
// cose scritte per casa, in Rete il resto. I filtri sono pillole in cima; i
// cuori sullo stesso post arrivano già raccolti in una riga sola.

import SwiftUI

struct SchermataNotifiche: View {
    @EnvironmentObject private var casa: Casa
    @EnvironmentObject private var attivita: ContoNotifiche
    @AppStorage(Lente.chiave) private var lente: Lente = .istanza

    enum Filtro: String, CaseIterable, Identifiable {
        case tutte, risposte, cuori, follow
        var id: String { rawValue }
        var nome: String {
            switch self {
            case .tutte: Frasi.t("notifiche.filtro.tutte")
            case .risposte: Frasi.t("notifiche.filtro.risposte")
            case .cuori: Frasi.t("notifiche.filtro.cuori")
            case .follow: Frasi.t("notifiche.filtro.follow")
            }
        }
    }

    @State private var filtro: Filtro = .tutte
    @State private var voci: [Notifica] = []
    @State private var altrove = 0
    @State private var cursore: String?
    @State private var carico = true
    @State private var errore: String?
    @State private var lavoro: String?

    var body: some View {
        List {
            Section {
                VStack(alignment: .leading, spacing: 12) {
                    InterruttoreLente(lente: $lente)
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(Filtro.allCases) { f in pillola(f) }
                        }
                    }
                }
                .listRowBackground(Color.clear)
                .listRowSeparator(.hidden)
                .listRowInsets(EdgeInsets(top: 4, leading: 16, bottom: 4, trailing: 16))
                if altrove > 0 {
                    Button {
                        lente = lente == .istanza ? .rete : .istanza
                    } label: {
                        Nota(testo: Frasi.n(lente == .istanza ? "notifiche.altrove.rete" : "notifiche.altrove.istanza", altrove))
                    }
                    .buttonStyle(.plain)
                    .listRowBackground(Color.clear)
                    .listRowSeparator(.hidden)
                }
                if let errore {
                    Nota(testo: errore, guasto: true)
                        .listRowBackground(Color.clear)
                        .listRowSeparator(.hidden)
                }
            }
            if voci.isEmpty {
                Section {
                    if carico {
                        ProgressView(Frasi.t("notifiche.carico"))
                            .font(Tema.corpo())
                            .frame(maxWidth: .infinity)
                            .padding(.top, 40)
                    } else {
                        VStack(spacing: 10) {
                            Image(systemName: "bell")
                                .font(.system(size: 32))
                                .foregroundStyle(Tema.testoLente(lente))
                            Text(Frasi.t("notifiche.vuoto.titolo"))
                                .font(Tema.titolo(20, relativo: .title3))
                                .foregroundStyle(Tema.testo)
                            Text(Frasi.t(lente == .istanza ? "notifiche.vuoto.istanza" : "notifiche.vuoto.rete"))
                                .font(Tema.corpo(.subheadline))
                                .foregroundStyle(Tema.testoTenue)
                        }
                        .multilineTextAlignment(.center)
                        .frame(maxWidth: .infinity)
                        .padding(.top, 40)
                    }
                }
                .listRowBackground(Color.clear)
                .listRowSeparator(.hidden)
            } else {
                Section {
                    ForEach(voci) { n in
                        riga(n)
                            .listRowBackground(n.nuova ? Tema.tenue(lente).opacity(0.6) : Color.clear)
                            .onAppear {
                                if n.id == voci.last?.id { Task { await ancora() } }
                            }
                    }
                }
            }
        }
        .listStyle(.plain)
        .scrollContentBackground(.hidden)
        .sfondoLente(lente)
        .navigationTitle(Frasi.t("nav.notifiche"))
        .navigationBarTitleDisplayMode(.large)
        .refreshable { await carica() }
        .task(id: "\(lente.rawValue)|\(filtro.rawValue)") { await carica() }
    }

    private func pillola(_ f: Filtro) -> some View {
        let acceso = filtro == f
        return Button {
            filtro = f
        } label: {
            HStack(spacing: 5) {
                if acceso {
                    Image(systemName: "checkmark").font(.caption.weight(.bold))
                }
                Text(f.nome)
            }
            .font(Tema.corpo(.footnote, peso: .semibold))
            .foregroundStyle(acceso ? Tema.sfondo : Tema.testoTenue)
            .padding(.horizontal, 12)
            .frame(minHeight: 34)
            .background(acceso ? Tema.testo : Tema.superficie, in: Capsule())
            .overlay(Capsule().stroke(acceso ? Color.clear : Tema.bordo, lineWidth: 1))
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(acceso ? .isSelected : [])
    }

    @ViewBuilder
    private func riga(_ n: Notifica) -> some View {
        let contenuto = HStack(alignment: .top, spacing: 12) {
            ZStack(alignment: .bottomTrailing) {
                if let primo = n.attori.first {
                    Avatar(nome: primo.displayName, chiave: primo.username, lato: 42)
                }
                segno(n.tipo)
                    .offset(x: 4, y: 4)
            }
            VStack(alignment: .leading, spacing: 4) {
                (Text(chi(n)).fontWeight(.semibold) + Text(" " + cosa(n)))
                    .font(Tema.corpo(.subheadline, peso: n.nuova ? .semibold : .regular))
                    .foregroundStyle(Tema.testo)
                    .fixedSize(horizontal: false, vertical: true)
                if let risposta = n.oggetto?.risposta, !risposta.isEmpty {
                    Text("«\(risposta)»")
                        .font(Tema.corpo(.subheadline))
                        .foregroundStyle(Tema.testo)
                        .lineLimit(3)
                }
                if let anteprima = n.oggetto?.anteprima, !anteprima.isEmpty {
                    Text(anteprima)
                        .font(Tema.corpo(.footnote))
                        .foregroundStyle(Tema.testoTenue)
                        .lineLimit(1)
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
                    .font(Tema.corpo(.footnote, peso: .semibold))
                    .controlSize(.small)
                    .disabled(lavoro != nil)
                    .padding(.top, 2)
                }
            }
            Spacer(minLength: 4)
            Text(QuandoPost.breve(n.quando))
                .font(Tema.corpo(.caption))
                .foregroundStyle(Tema.testoTenue)
        }
        .padding(.vertical, 4)

        if let postId = n.oggetto?.postId, lente == .istanza {
            NavigationLink(value: PaginaEstia.post(postId)) { contenuto }
        } else if let primo = n.attori.first, n.oggetto == nil, n.tipo != "follow_richiesta" {
            NavigationLink(value: RiferimentoPersona(username: primo.username, instanceKey: primo.istanza?.instanceKey)) {
                contenuto
            }
        } else {
            contenuto
        }
    }

    /// Il tipo come segno sulla foto: cuore, fumetto, persona.
    private func segno(_ tipo: String) -> some View {
        let (simbolo, colore): (String, Color) = switch tipo {
        case "cuore_post", "cuore_commento": ("heart.fill", Tema.cuore)
        case "risposta_post", "risposta_commento": ("bubble.right.fill", Tema.accentoForte)
        case "stretta_tesa", "stretta_fatta": ("hand.raised.fill", Tema.rete)
        default: ("person.fill", Tema.rete)
        }
        return Image(systemName: simbolo)
            .font(.system(size: 9, weight: .bold))
            .foregroundStyle(.white)
            .frame(width: 20, height: 20)
            .background(colore, in: Circle())
            .overlay(Circle().stroke(Tema.sfondo, lineWidth: 2))
            .accessibilityHidden(true)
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

    private func percorso(_ cursore: String?) -> String {
        Percorso.con("/api/v1/notifiche", [
            ("lente", lente.ambito), ("filtro", filtro.rawValue), ("cursor", cursore),
        ])
    }

    private func carica() async {
        carico = true
        defer { carico = false }
        do {
            let pagina = try await casa.chiedi(PaginaNotifiche.self, "GET", percorso(nil))
            voci = pagina.notifiche
            altrove = pagina.altrove
            cursore = pagina.nextCursor
            errore = nil
            if pagina.nuove > 0 {
                try? await casa.esegui("POST", "/api/v1/notifiche/viste", corpo: NotificheViste(lente: lente.ambito))
            }
            await attivita.aggiorna(casa)
        } catch {
            errore = Frasi.errore(error, ripiego: Frasi.t("notifiche.errore"))
        }
    }

    private func ancora() async {
        guard let cursore else { return }
        guard let pagina = try? await casa.chiedi(PaginaNotifiche.self, "GET", percorso(cursore)) else { return }
        let visti = Set(voci.map(\.id))
        voci += pagina.notifiche.filter { !visti.contains($0.id) }
        self.cursore = pagina.nextCursor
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
