// La stretta di mano (ADR 0053) in una pagina sua: a sinistra il pavimento
// della tua Casa, a destra quello dell'altra. Dicendo di sì si toccano.

import SwiftUI

struct SchermataStretta: View {
    @EnvironmentObject private var casa: Casa
    @Environment(\.dismiss) private var chiudi
    @Environment(\.accessibilityReduceMotion) private var fermo

    let chi: RiferimentoPersona
    let persona: PersonaVista
    /// La stretta com'è dopo il sì.
    var fatta: (Stretta) -> Void = { _ in }

    /// Dopo il sì: «stretta» se l'altra mano c'era già, «tesa» se si aspetta.
    @State private var esito: String?
    @State private var lavoro = false
    @State private var errore: String?

    private var unite: Bool { esito == "stretta" }

    var body: some View {
        VStack(spacing: 0) {
            pavimenti
            VStack(alignment: .leading, spacing: 10) {
                Text(titolo)
                    .font(Tema.titolo(31, relativo: .largeTitle))
                    .tracking(-0.5)
                    .foregroundStyle(Tema.testo)
                    .accessibilityAddTraits(.isHeader)
                Text(testo)
                    .font(Tema.misura(18))
                    .lineSpacing(3)
                    .foregroundStyle(Tema.testo)
                if let errore {
                    Text(errore)
                        .font(Tema.corpo(.subheadline))
                        .foregroundStyle(Tema.pericolo)
                }
                Spacer(minLength: 12)
                if esito == nil {
                    Button(Frasi.t("stretta.stringi")) { Task { await stringi() } }
                        .buttonStyle(PulsanteLargoScuro())
                        .disabled(lavoro)
                    Button(Frasi.t("app_ui.non_ora")) { chiudi() }
                        .buttonStyle(.plain)
                        .font(Tema.corpo(.callout, peso: .bold))
                        .frame(maxWidth: .infinity, minHeight: 46)
                } else {
                    Button(Frasi.t("app_ui.ho_capito")) { chiudi() }
                        .buttonStyle(PulsanteLargoScuro())
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
            .padding(.horizontal, 16)
            .padding(.top, 28)
            .padding(.bottom, 12)
        }
        .background(Tema.sfondo)
        .overlay(alignment: .topLeading) {
            Button { chiudi() } label: {
                Image(systemName: "xmark")
                    .font(.body.weight(.semibold))
                    .frame(width: 44, height: 44)
            }
            .foregroundStyle(Tema.testo)
            .modifier(Vetro(forma: Circle()))
            .padding(.leading, 12)
            .accessibilityLabel(Frasi.t("comune.chiudi"))
        }
        .sensoryFeedback(.success, trigger: unite)
    }

    private var titolo: String {
        switch esito {
        case nil: Frasi.t("app_ui.stretta.titolo", ["nome": persona.displayName])
        case "stretta": Frasi.t("app_ui.stretta.fatta")
        default: Frasi.t("app_ui.stretta.tesa")
        }
    }

    private var testo: String {
        let n = ["nome": persona.displayName]
        switch esito {
        case nil: return Frasi.t("app_ui.stretta.testo", ["casa": casa.nomeIstanza])
        case "stretta": return Frasi.t("app_ui.stretta.fatta.testo", n)
        default: return Frasi.t("stretta.tesa", n)
        }
    }

    /// Le due metà: fra loro resta una striscia bianca finché le mani non si
    /// stringono.
    private var pavimenti: some View {
        GeometryReader { spazio in
            let meta = spazio.size.width / 2
            let distanza: CGFloat = unite ? 0 : 26
            ZStack {
                HStack(spacing: 0) {
                    lato(casa.istanza?.publicKey)
                        .frame(width: meta)
                        .offset(x: -distanza)
                    lato(chi.instanceKey ?? casa.istanza?.publicKey)
                        .frame(width: meta)
                        .offset(x: distanza)
                }
                HStack(spacing: unite ? -18 : 76) {
                    if let io = casa.utente {
                        mano(Avatar(nome: io.displayName, chiave: io.username, lato: 104, foto: io.avatarId))
                    }
                    mano(Avatar(nome: persona.displayName, chiave: persona.username, lato: 104, foto: persona.avatarId))
                }
                .padding(.top, 40)
            }
            .animation(fermo ? nil : .spring(response: 0.55, dampingFraction: 0.72), value: unite)
        }
        .frame(maxHeight: 420)
        .clipped()
        .ignoresSafeArea(edges: .top)
    }

    @ViewBuilder
    private func lato(_ chiave: String?) -> some View {
        if let chiave { Pavimento(chiave: chiave) } else { Tema.superficie2 }
    }

    private func mano(_ avatar: Avatar) -> some View {
        avatar
            .padding(5)
            .background(Tema.sfondo, in: Circle())
    }

    private func stringi() async {
        lavoro = true
        errore = nil
        defer { lavoro = false }
        do {
            let nuova = try await casa.chiedi(
                Stretta.self, "POST", "/api/v1/strette",
                corpo: RichiestaFollow(instanceKey: chi.chiaveFollow, username: chi.username)
            )
            fatta(nuova)
            esito = nuova.stato
        } catch {
            errore = Frasi.errore(error, ripiego: Frasi.t("comune.non_ha_funzionato"))
        }
    }
}
