// Lo schermo largo: iPad (e, quando ci sarà, il Mac). Sono le stesse pagine
// del telefono. Cambiano tre cose: la barra in basso diventa una colonna di
// icone a sinistra, il testo non si allarga oltre una misura che si legge
// bene, e nei Messaggi l'elenco resta accanto alla conversazione.
//
// Decide la classe di larghezza, non il dispositivo: un iPad con due app
// affiancate può essere stretto come un telefono, e allora è un telefono.

import SwiftUI

enum Largo {
    /// Quanto si allarga una pagina da leggere.
    static let lettura: CGFloat = 660
    static let barra: CGFloat = 92
    static let elencoChat: CGFloat = 340
}

extension View {
    /// Ciò che sta in una pagina che scorre: al centro, non più largo di così.
    /// Si scorre anche dai margini, perché la pagina resta larga.
    func colonna() -> some View {
        frame(maxWidth: Largo.lettura)
            .frame(maxWidth: .infinity)
    }

    /// Lo stesso per gli elenchi di sistema, che la larghezza la vogliono
    /// come margine.
    func colonnaDiElenco() -> some View {
        modifier(ColonnaDiElenco())
    }
}

private struct ColonnaDiElenco: ViewModifier {
    @State private var larghezza: CGFloat = 0

    func body(content: Content) -> some View {
        let avanza = (larghezza - Largo.lettura) / 2
        content
            .contentMargins(.horizontal, avanza > 20 ? avanza : nil, for: .scrollContent)
            .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { larghezza = $0 }
    }
}

/// La barra del telefono messa in piedi: le quattro icone in un vetro solo, e
/// sotto, staccato, il pulsante tondo.
struct BarraLaterale: View {
    @Binding var scheda: Dentro.Scheda
    let messaggi: Int
    let notifiche: Int
    let lente: Lente

    var body: some View {
        VStack(spacing: 14) {
            Spacer(minLength: 0)
            VStack(spacing: 4) {
                voce(.home, "house", Frasi.t("nav.home"), tasto: "1")
                voce(.messaggi, "paperplane", Frasi.t("nav.messaggi"), segno: messaggi, tasto: "2")
                voce(.notifiche, "bell", Frasi.t("nav.notifiche"), segno: notifiche, tasto: "3")
                voce(.profilo, "person", Frasi.t("nav.profilo"), tasto: "4")
            }
            .padding(5)
            .modifier(Vetro(forma: Capsule()))
            azione
            Spacer(minLength: 0)
        }
        .frame(width: Largo.barra)
        .frame(maxHeight: .infinity)
        .background(Tema.sfondo)
    }

    private func voce(
        _ quale: Dentro.Scheda, _ simbolo: String, _ nome: String, segno: Int = 0, tasto: KeyEquivalent
    ) -> some View {
        let accesa = scheda == quale
        return Button { scheda = quale } label: {
            Image(systemName: simbolo)
                .font(.system(size: 21, weight: .medium))
                .foregroundStyle(Tema.testo)
                .frame(width: 54, height: 54)
                .background(accesa ? Tema.testo.opacity(0.1) : .clear, in: Circle())
                .overlay(alignment: .topTrailing) {
                    if segno > 0 {
                        Text(segno > 99 ? "99+" : "\(segno)")
                            .font(Tema.misura(12, relativo: .caption, peso: .bold))
                            .monospacedDigit()
                            .foregroundStyle(.white)
                            .padding(.horizontal, 5)
                            .frame(minWidth: 19, minHeight: 19)
                            .background(Tema.rosso, in: Capsule())
                            .offset(x: -3, y: 5)
                    }
                }
                .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .hoverEffect(.highlight)
        .keyboardShortcut(tasto, modifiers: .command)
        .accessibilityLabel(nome)
        .accessibilityValue(segno > 0 ? "\(segno)" : "")
        .accessibilityAddTraits(accesa ? .isSelected : [])
    }

    private var azione: some View {
        let chat = scheda == .messaggi
        return Button { scheda = .azione } label: {
            Image(systemName: chat ? "square.and.pencil" : "plus")
                .font(.system(size: 20, weight: .bold))
                .foregroundStyle(chat ? Tema.sfondo : Tema.sopraPieno(lente))
                .frame(width: 54, height: 54)
                .background(chat ? Tema.testo : Tema.pieno(lente), in: Circle())
                .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .hoverEffect(.lift)
        .keyboardShortcut("n", modifiers: .command)
        .accessibilityLabel(chat ? Frasi.t("app_messaggi.nuova") : Frasi.t("nav.crea"))
    }
}
