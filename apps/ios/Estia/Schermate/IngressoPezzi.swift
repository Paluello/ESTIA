// I pezzi delle pagine d'ingresso: una pagina con titolo, una domanda e il
// pulsante in fondo; il campo con la sua riga d'aiuto; il foglio che spiega.

import SwiftUI

/// Una pagina dell'ingresso. Il titolo sta nella pagina e non nella barra,
/// così con i caratteri grandi va a capo invece di tagliarsi.
struct PaginaDiPasso<Contenuto: View, Piede: View>: View {
    let titolo: String
    let testo: String
    let contenuto: Contenuto
    let piede: Piede
    /// Con i caratteri molto grandi il pulsante fisso coprirebbe i campi: sta
    /// in fondo alla pagina, e si scorre.
    @Environment(\.dynamicTypeSize) private var caratteri
    private var colPiede: Bool { Piede.self != EmptyView.self }

    init(
        titolo: String, testo: String,
        @ViewBuilder contenuto: () -> Contenuto,
        @ViewBuilder piede: () -> Piede = { EmptyView() }
    ) {
        self.titolo = titolo
        self.testo = testo
        self.contenuto = contenuto()
        self.piede = piede()
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 22) {
                VStack(alignment: .leading, spacing: 8) {
                    Text(Frasi.t(titolo))
                        .font(Tema.titolo(31))
                        .foregroundStyle(Tema.testo)
                        .accessibilityAddTraits(.isHeader)
                    Text(Frasi.t(testo))
                        .font(Tema.corpo())
                        .foregroundStyle(Tema.testoTenue)
                }
                .fixedSize(horizontal: false, vertical: true)
                contenuto
                if colPiede, caratteri.isAccessibilitySize {
                    VStack(spacing: 10) { piede }
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 24)
            .padding(.top, 8)
            .padding(.bottom, 24)
            .colonna()
        }
        .scrollDismissesKeyboard(.interactively)
        .background(Tema.sfondo)
        .navigationBarTitleDisplayMode(.inline)
        .safeAreaInset(edge: .bottom) {
            if colPiede, !caratteri.isAccessibilitySize { PiedeDiPasso { piede } }
        }
    }
}

/// I pulsanti in fondo alla pagina, sopra la tastiera quando c'è.
struct PiedeDiPasso<Contenuto: View>: View {
    @ViewBuilder let contenuto: Contenuto

    var body: some View {
        VStack(spacing: 10) { contenuto }
            .padding(.horizontal, 24)
            .padding(.vertical, 12)
            .colonna()
            .background(Tema.sfondo)
    }
}

/// La riga sotto un campo. Il colore non basta: c'è anche il segno.
enum AiutoDiCampo {
    case testo(String), si(String), no(String)
}

struct CampoDiPasso<Campo: View>: View {
    let etichetta: String
    let aiuto: AiutoDiCampo?
    @ViewBuilder let campo: Campo

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(Frasi.t(etichetta))
                .font(Tema.corpo(.subheadline, peso: .semibold))
                .foregroundStyle(Tema.testo)
                // La stessa parola è già l'etichetta del campo.
                .accessibilityHidden(true)
            campo
                .font(Tema.corpo())
                .foregroundStyle(Tema.testo)
                .padding(.horizontal, 14)
                .padding(.vertical, 8)
                .frame(minHeight: 52)
                .background(Tema.superficie2, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            switch aiuto {
            case let .testo(testo):
                Text(testo)
                    .font(Tema.corpo(.subheadline))
                    .foregroundStyle(Tema.testoTenue)
            case let .si(testo):
                Label(testo, systemImage: "checkmark.circle.fill")
                    .font(Tema.corpo(.subheadline))
                    .foregroundStyle(Tema.bene)
            case let .no(testo):
                Label(testo, systemImage: "exclamationmark.circle.fill")
                    .font(Tema.corpo(.subheadline))
                    .foregroundStyle(Tema.pericolo)
            case nil:
                EmptyView()
            }
        }
    }
}

/// Una password, che si può guardare mentre la si scrive.
struct CampoPassword: View {
    @Binding var testo: String
    let nuova: Bool
    @State private var visibile = false

    var body: some View {
        HStack(spacing: 4) {
            Group {
                if visibile {
                    TextField("", text: $testo)
                } else {
                    SecureField("", text: $testo)
                }
            }
            .accessibilityLabel(Frasi.t("ingresso_app.account.password"))
            .textContentType(nuova ? .newPassword : .password)
            .textInputAutocapitalization(.never)
            .autocorrectionDisabled()
            Button { visibile.toggle() } label: {
                Image(systemName: visibile ? "eye.slash" : "eye")
                    .foregroundStyle(Tema.testoTenue)
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(Frasi.t(visibile ? "ingresso_passi.password.nascondi" : "ingresso_passi.password.mostra"))
        }
    }
}

/// Un foglio che spiega e si chiude: niente da scegliere.
struct FoglioSpiega: View {
    let titolo: String
    let paragrafi: [String]
    @Environment(\.dismiss) private var chiudi

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    Text(Frasi.t(titolo))
                        .font(Tema.titolo(27))
                        .accessibilityAddTraits(.isHeader)
                    ForEach(paragrafi, id: \.self) { chiave in
                        Text(Frasi.t(chiave)).font(Tema.corpo())
                    }
                }
                .foregroundStyle(Tema.testo)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.horizontal, 24)
                .padding(.bottom, 24)
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .background(Tema.sfondo)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button(Frasi.t("comune.chiudi")) { chiudi() }
                }
            }
        }
        .presentationDetents([.medium, .large])
    }
}
