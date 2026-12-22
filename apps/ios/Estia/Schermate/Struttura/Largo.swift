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
    static let elencoChat: CGFloat = 360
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

    /// Le pagine col campo per scrivere in fondo: la barra delle schede non c'è.
    func senzaBarraSotto() -> some View {
        modifier(SenzaBarraSotto())
    }

    /// Il pavimento della Casa arriva sotto l'ora, ma solo se la pagina prende
    /// tutto lo schermo. Accanto alla barra a sinistra, che è chiara, il
    /// sistema scriverebbe l'ora in bianco su bianco.
    func pavimentoFinoInCima() -> some View {
        modifier(PavimentoFinoInCima())
    }
}

/// Quali pagine aperte non vogliono la barra delle schede. `Dentro` la
/// nasconde anche quando lo schermo è largo, e ciò che chiede lui da fuori
/// vince su ciò che chiede la pagina da dentro: perciò la pagina lo dice qui.
@MainActor
final class BarraSotto: ObservableObject {
    @Published private var pagine: Set<UUID> = []
    var nascosta: Bool { !pagine.isEmpty }
    func nascondi(_ pagina: UUID) { pagine.insert(pagina) }
    func mostra(_ pagina: UUID) { pagine.remove(pagina) }
}

private struct ChiaveBarraSotto: EnvironmentKey {
    static let defaultValue: BarraSotto? = nil
}

extension EnvironmentValues {
    var barraSotto: BarraSotto? {
        get { self[ChiaveBarraSotto.self] }
        set { self[ChiaveBarraSotto.self] = newValue }
    }
}

private struct SenzaBarraSotto: ViewModifier {
    @Environment(\.barraSotto) private var barra
    @State private var pagina = UUID()

    func body(content: Content) -> some View {
        content
            .toolbar(.hidden, for: .tabBar)
            .onAppear { barra?.nascondi(pagina) }
            .onDisappear { barra?.mostra(pagina) }
    }
}

private struct PavimentoFinoInCima: ViewModifier {
    @Environment(\.horizontalSizeClass) private var larghezza
    @Environment(\.colorScheme) private var tema

    func body(content: Content) -> some View {
        content
            // L'ora segue il tema, non i colori del pavimento.
            .toolbarColorScheme(tema, for: .navigationBar)
            .ignoresSafeArea(edges: larghezza == .regular ? [] : .top)
            .overlay(alignment: .top) {
                if larghezza != .regular { VeloSottoLOra() }
            }
    }
}

/// Sul pavimento l'ora e la batteria cadono sui disegni e si leggono male:
/// un velo del colore della pagina, che sfuma appena sotto di loro. Copre solo
/// la riga dell'ora: il pulsante per tornare ha già il suo vetro.
struct VeloSottoLOra: View {
    private static let riga: CGFloat = 62

    var body: some View {
        GeometryReader { spazio in
            let sopra = spazio.safeAreaInsets.top
            LinearGradient(
                stops: [
                    .init(color: Tema.sfondo.opacity(0.88), location: 0),
                    .init(color: Tema.sfondo.opacity(0.8), location: 0.55),
                    .init(color: Tema.sfondo.opacity(0.35), location: 0.8),
                    .init(color: Tema.sfondo.opacity(0), location: 1),
                ],
                startPoint: .top, endPoint: .bottom
            )
            .frame(height: min(sopra, Self.riga) * 1.35)
            .offset(y: -sopra)
        }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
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

/// La barra del telefono messa in piedi: le stesse voci, col + al centro.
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
                azione
                voce(.notifiche, "bell", Frasi.t("nav.notifiche"), segno: notifiche, tasto: "3")
                voce(.profilo, "person", Frasi.t("nav.profilo"), tasto: "4")
            }
            .padding(5)
            .modifier(Vetro(forma: Capsule()))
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
            Image(systemName: accesa ? "\(simbolo).fill" : simbolo)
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
        Button { scheda = .azione } label: {
            Image(systemName: "plus")
                .font(.system(size: 24, weight: .semibold))
                .foregroundStyle(Tema.segno(lente))
                .frame(width: 54, height: 54)
                .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .hoverEffect(.highlight)
        .keyboardShortcut("n", modifiers: .command)
        .accessibilityLabel(Frasi.t("nav.crea"))
    }
}
