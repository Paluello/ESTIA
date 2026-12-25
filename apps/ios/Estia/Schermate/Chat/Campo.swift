// Il campo per scrivere, in fondo alla conversazione: una barra di vetro
// che galleggia sopra la cronologia, il testo che cresce fino a sei righe, e
// il pulsante tondo d'invio che compare quando c'è qualcosa da mandare.
// Sopra, se si risponde, la striscia con il messaggio citato.

import SwiftUI

/// Il messaggio a cui si sta rispondendo, come lo mostra la striscia.
struct RispostaInCorso: Equatable {
    let autore: String
    let testo: String
}

struct CampoDiScrittura: View {
    @Binding var testo: String
    var scrivendo: FocusState<Bool>.Binding
    let segnaposto: String
    let spento: Bool
    let risposta: RispostaInCorso?
    let errore: String?
    let annullaRisposta: () -> Void
    let invia: () -> Void

    @Namespace private var vetri

    private var puoInviare: Bool {
        !spento && !testo.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    var body: some View {
        VStack(spacing: 6) {
            if let errore {
                Text(errore)
                    .font(Tema.corpo(.footnote))
                    .foregroundStyle(Tema.pericolo)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, 6)
            }
            if let risposta {
                striscia(risposta)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
            }
            InsiemeDiVetro {
                HStack(alignment: .bottom, spacing: 8) {
                    TextField(
                        "", text: $testo,
                        prompt: Text(segnaposto).foregroundStyle(Tema.testoTenue), axis: .vertical
                    )
                        .accessibilityLabel(segnaposto)
                        .font(Tema.corpo())
                        .foregroundStyle(Tema.testo)
                        .lineLimit(1...6)
                        .focused(scrivendo)
                        .disabled(spento)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 10)
                        .frame(minHeight: 44)
                        .modifier(VetroDelCampo(id: "campo", spazio: vetri))
                    if puoInviare {
                        Button(action: invia) {
                            Image(systemName: "arrow.up")
                                .font(.system(size: 18, weight: .bold))
                                .frame(width: 34, height: 34)
                        }
                        .modifier(PulsanteTondo())
                        .modifier(IdDiVetro(id: "invia", spazio: vetri))
                        .accessibilityLabel(Frasi.t("app_chat.invia"))
                        .transition(.scale(scale: 0.4).combined(with: .opacity))
                    }
                }
            }
        }
        .animation(.snappy(duration: 0.25), value: puoInviare)
        .animation(.snappy, value: risposta)
        .padding(.horizontal, 10)
        .padding(.top, 6)
        .padding(.bottom, 6)
        .modifier(FondoDelCampo())
    }

    private func striscia(_ risposta: RispostaInCorso) -> some View {
        HStack(spacing: 10) {
            Image(systemName: "arrowshape.turn.up.left.fill")
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(Tema.testoAccento)
                .accessibilityHidden(true)
            Rectangle()
                .fill(Tema.accento)
                .frame(width: 3)
            VStack(alignment: .leading, spacing: 1) {
                Text(Frasi.t("messaggi.risposta_a", ["nome": risposta.autore]))
                    .font(Tema.corpo(.caption, peso: .semibold))
                    .foregroundStyle(Tema.testoAccento)
                    .lineLimit(1)
                Text(risposta.testo)
                    .font(Tema.corpo(.footnote))
                    .foregroundStyle(Tema.testoTenue)
                    .lineLimit(1)
            }
            Spacer(minLength: 0)
            Button(action: annullaRisposta) {
                Image(systemName: "xmark")
                    .font(.system(size: 13, weight: .bold))
                    .foregroundStyle(Tema.testoTenue)
                    .frame(width: 30, height: 30)
                    .contentShape(Circle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(Frasi.t("app_chat.annulla_risposta"))
        }
        .fixedSize(horizontal: false, vertical: true)
        .padding(.horizontal, 12)
        .padding(.vertical, 6)
        .modifier(Vetro(forma: RoundedRectangle(cornerRadius: 18, style: .continuous)))
        .accessibilityElement(children: .contain)
    }
}

/// Su iOS 26 il campo e il pulsante stanno in un solo insieme di vetro, e
/// il pulsante nasce dal campo invece di comparire dal nulla.
private struct InsiemeDiVetro<Contenuto: View>: View {
    @ViewBuilder let contenuto: () -> Contenuto

    var body: some View {
        if #available(iOS 26, *) {
            GlassEffectContainer(spacing: 8) { contenuto() }
        } else {
            contenuto()
        }
    }
}

private struct VetroDelCampo: ViewModifier {
    let id: String
    let spazio: Namespace.ID

    func body(content: Content) -> some View {
        let forma = RoundedRectangle(cornerRadius: 22, style: .continuous)
        if #available(iOS 26, *) {
            content
                .glassEffect(.regular.interactive(), in: forma)
                .glassEffectID(id, in: spazio)
        } else {
            content
                .background(Tema.superficie2, in: forma)
                .overlay(forma.stroke(Tema.bordo))
        }
    }
}

private struct IdDiVetro: ViewModifier {
    let id: String
    let spazio: Namespace.ID

    func body(content: Content) -> some View {
        if #available(iOS 26, *) {
            content.glassEffectID(id, in: spazio)
        } else {
            content
        }
    }
}

/// Il fondo del campo: su iOS 26 niente, perché il vetro sta sui pezzi e la
/// cronologia scorre sotto; prima, la barra di sistema.
private struct FondoDelCampo: ViewModifier {
    func body(content: Content) -> some View {
        if #available(iOS 26, *) {
            content
        } else {
            content.background(.bar)
        }
    }
}
