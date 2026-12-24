// Scrivere un post: il testo, fino a quattro foto (MEDIA_MAX_PER_POST), e a
// chi va — la Casa o chi ti segue — detto per esteso prima di pubblicare,
// come sul web (`Composer.tsx`). Le foto salgono appena scelte, una per
// richiesta, già rimpicciolite e senza metadati (ADR 0011).
//
// Il foglio è tutto del colore di dove va il post: ocra per la Casa, ardesia
// per la Rete. Cambiando titolo cambia colore, e non ci si sbaglia.
//
// Se qualcosa non va, il testo resta: si riprova senza riscriverlo.

import PhotosUI
import SwiftUI

struct SchermataCrea: View {
    @EnvironmentObject private var casa: Casa
    @EnvironmentObject private var sociale: Sociale
    @Environment(\.dismiss) private var chiudi
    @AppStorage(Lente.chiave) private var lente: Lente = .istanza

    static let massimoFoto = 4
    static let massimoTesto = 5000

    @State private var testo = ""
    /// Parte dalla lente che si sta guardando: il foglio si apre già del suo
    /// colore.
    @State private var destinazione = Lente.ricordata
    @State private var allegati: [Allegato] = []
    @State private var scelti: [PhotosPickerItem] = []
    @State private var errore: String?
    @State private var pubblico = false
    @State private var chiediScarta = false
    @State private var descrivendo: UUID?
    @State private var descrizione = ""
    @FocusState private var scrivendo: Bool
    @Environment(\.colorScheme) private var tema

    struct Allegato: Identifiable {
        let id = UUID()
        let anteprima: UIImage
        let dati: Data
        let larghezza: Int
        let altezza: Int
        var mediaId: String?
        var errore: String?
        var alt = ""
    }

    private var pronti: [Allegato] { allegati.filter { $0.mediaId != nil } }
    private var inSalita: Bool { allegati.contains { $0.mediaId == nil && $0.errore == nil } }
    private var haContenuto: Bool {
        !testo.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || !allegati.isEmpty
    }
    private var puoPubblicare: Bool {
        !pubblico && !inSalita && !allegati.contains { $0.errore != nil }
            && (!testo.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || !pronti.isEmpty)
            && testo.count <= Self.massimoTesto
    }
    private var fondo: Color { Tema.pieno(destinazione) }
    private var sopra: Color { Tema.sopraPieno(destinazione) }
    /// Scuro soltanto sull'ardesia di giorno, dove le scritte sono bianche.
    private var aspettoDelFoglio: ColorScheme { destinazione == .rete && tema == .light ? .dark : .light }
    private var posto: Int { Self.massimoFoto - allegati.count }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    InterruttoreLente(lente: $destinazione, aspetto: aspettoDelFoglio)
                        .padding(.bottom, 12)
                    Text(destinazione == .istanza
                        ? Frasi.n("app_ui.leggono.casa", casa.istanza?.memberCount ?? 0, ["casa": casa.nomeIstanza])
                        : Frasi.t("app_ui.leggono.rete"))
                        .font(Tema.corpo(.callout))
                        .fixedSize(horizontal: false, vertical: true)
                    campo
                        .padding(.top, 20)
                    if !allegati.isEmpty {
                        striscia
                            .padding(.top, 12)
                    }
                    if let errore {
                        Nota(testo: errore, guasto: true)
                            .padding(.top, 14)
                    }
                }
                .foregroundStyle(sopra)
                .padding(.horizontal, 16)
                .padding(.bottom, 16)
            }
            .scrollDismissesKeyboard(.interactively)
            .background(fondo.ignoresSafeArea().animation(.easeOut(duration: 0.2), value: destinazione))
            .safeAreaInset(edge: .bottom) { barra }
            .navigationTitle(Frasi.t("composer.titolo"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbarBackground(.hidden, for: .navigationBar)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button {
                        if haContenuto { chiediScarta = true } else { chiudi() }
                    } label: {
                        Image(systemName: "xmark")
                    }
                    .tint(sopra)
                    .accessibilityLabel(Frasi.t("comune.chiudi"))
                }
                .senzaVetro()
                ToolbarItem(placement: .principal) {
                    Text(Frasi.t("composer.titolo"))
                        .font(Tema.corpo(.headline, peso: .bold))
                        .foregroundStyle(sopra)
                        .accessibilityAddTraits(.isHeader)
                }
                ToolbarItem(placement: .confirmationAction) { pulsantePubblica }
                    .senzaVetro()
            }
            .confirmationDialog(Frasi.t("app_ios.crea.scarta.titolo"), isPresented: $chiediScarta, titleVisibility: .visible) {
                Button(Frasi.t("app_ios.crea.scarta"), role: .destructive) { chiudi() }
                Button(Frasi.t("app_ios.crea.continua"), role: .cancel) {}
            }
            .alert(Frasi.t("composer.descrizione"), isPresented: Binding(
                get: { descrivendo != nil }, set: { if !$0 { descrivendo = nil } }
            )) {
                TextField(Frasi.t("composer.descrizione_esempio"), text: $descrizione)
                Button(Frasi.t("comune.salva")) {
                    if let id = descrivendo, let i = allegati.firstIndex(where: { $0.id == id }) {
                        allegati[i].alt = String(descrizione.prefix(300))
                    }
                    descrivendo = nil
                }
                Button(Frasi.t("comune.annulla"), role: .cancel) { descrivendo = nil }
            } message: {
                Text(Frasi.t("composer.descrizione_esempio"))
            }
            .onChange(of: scelti) { _, nuovi in
                guard !nuovi.isEmpty else { return }
                let presi = Array(nuovi.prefix(posto))
                scelti = []
                Task { await aggiungi(presi) }
            }
        }
        .interactiveDismissDisabled(haContenuto)
        .onAppear { scrivendo = true }
    }

    /// Il campo di sistema che cresce con il testo.
    private var campo: some View {
        TextField(
            "", text: $testo,
            prompt: Text(destinazione == .istanza ? Frasi.t("insegna.scrivi") : Frasi.t("app_ui.invito_a_scrivere.rete"))
                .foregroundStyle(sopra.opacity(0.75)),
            axis: .vertical
        )
        .font(Tema.misura(24, relativo: .title2))
        .lineSpacing(4)
        .foregroundStyle(sopra)
        .tint(sopra)
        .frame(minHeight: 160, alignment: .topLeading)
        .contentShape(Rectangle())
        .onTapGesture { scrivendo = true }
        .focused($scrivendo)
        .onChange(of: testo) { _, _ in
            if errore != nil { errore = nil }
        }
        .accessibilityLabel(destinazione == .istanza
            ? Frasi.t("composer.scrivi_a", ["istanza": casa.nomeIstanza])
            : Frasi.t("composer.scrivi_a_seguiti"))
    }

    /// Le foto scelte, in fila: ciascuna dice se sta salendo o se non ce
    /// l'ha fatta, si descrive e si toglie.
    private var striscia: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 10) {
                ForEach(allegati) { a in
                    Image(uiImage: a.anteprima)
                        .resizable()
                        .scaledToFill()
                        .frame(width: allegati.count == 1 ? 220 : 150, height: altezza(a))
                        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                        .overlay {
                            if a.mediaId == nil && a.errore == nil {
                                ZStack {
                                    Color.black.opacity(0.35)
                                    ProgressView(Frasi.t("composer.carico"))
                                        .tint(.white)
                                        .foregroundStyle(.white)
                                        .font(Tema.corpo(.footnote))
                                }
                                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                            } else if a.errore != nil {
                                Button {
                                    Task { await sali(a.id) }
                                } label: {
                                    ZStack {
                                        Tema.sfondoPericolo.opacity(0.85)
                                        VStack(spacing: 4) {
                                            Image(systemName: "arrow.clockwise")
                                            Text(Frasi.t("sicurezza.riprova"))
                                                .font(Tema.corpo(.footnote, peso: .semibold))
                                        }
                                        .foregroundStyle(Tema.pericolo)
                                    }
                                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        .overlay(alignment: .topTrailing) {
                            Button {
                                togli(a.id)
                            } label: {
                                Image(systemName: "xmark")
                                    .font(.caption.weight(.bold))
                                    .frame(width: 28, height: 28)
                            }
                            .foregroundStyle(Tema.testo)
                            .modifier(Vetro(forma: Circle()))
                            .padding(6)
                            .accessibilityLabel(Frasi.t("composer.togli_immagine"))
                        }
                        .overlay(alignment: .bottomLeading) {
                            if a.mediaId != nil {
                                Button {
                                    descrizione = a.alt
                                    descrivendo = a.id
                                } label: {
                                    Label(a.alt.isEmpty ? "ALT" : "ALT ✓", systemImage: "text.below.photo")
                                        .labelStyle(.titleOnly)
                                        .font(Tema.corpo(.caption, peso: .semibold))
                                        .padding(.horizontal, 8)
                                        .padding(.vertical, 4)
                                }
                                .foregroundStyle(Tema.testo)
                                .modifier(Vetro(forma: Capsule()))
                                .padding(6)
                                .accessibilityLabel(Frasi.t("composer.descrizione"))
                                .accessibilityValue(a.alt)
                            }
                        }
                }
            }
        }
    }

    private func altezza(_ a: Allegato) -> CGFloat {
        guard allegati.count == 1 else { return 190 }
        return min(300, max(120, 220 * CGFloat(a.altezza) / CGFloat(max(a.larghezza, 1))))
    }

    /// In alto a destra, dove iOS mette l'azione che conclude. In Rete lo dice:
    /// è l'ultima cosa che si legge prima che il post esca dalla Casa.
    private var pulsantePubblica: some View {
        Button {
            Task { await pubblica() }
        } label: {
            if pubblico {
                ProgressView().tint(sopra)
            } else {
                Text(destinazione == .istanza ? Frasi.t("composer.pubblica") : Frasi.t("composer.pubblica_in_rete"))
                    .font(Tema.corpo(.body, peso: .bold))
            }
        }
        .modifier(AzioneSulFoglio(acceso: puoPubblicare, sopra: sopra, fondo: fondo))
        .disabled(!puoPubblicare)
    }

    /// In fondo, sopra la tastiera: le foto e quanto testo resta.
    private var barra: some View {
        HStack(spacing: 12) {
            PhotosPicker(
                selection: $scelti,
                maxSelectionCount: max(posto, 1),
                selectionBehavior: .ordered,
                matching: .images
            ) {
                Label(Frasi.t("app_ios.profilo.foto"), systemImage: "photo")
                    .font(Tema.corpo(.callout, peso: .bold))
                    .frame(minHeight: 48)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .opacity(posto <= 0 ? 0.5 : 1)
            .disabled(posto <= 0 || pubblico)
            .accessibilityLabel(posto <= 0 ? Frasi.t("composer.immagini_massimo") : Frasi.t("composer.aggiungi_foto"))

            Spacer(minLength: 0)

            let resto = Self.massimoTesto - testo.count
            if resto < 500 {
                Text("\(resto)")
                    .font(Tema.corpo(.subheadline, peso: .bold))
                    .monospacedDigit()
            }
        }
        .foregroundStyle(sopra)
        .padding(.horizontal, 16)
        .padding(.vertical, 8)
        .background(fondo.animation(.easeOut(duration: 0.2), value: destinazione))
    }

    // MARK: Le foto

    private func aggiungi(_ elementi: [PhotosPickerItem]) async {
        errore = nil
        for elemento in elementi where allegati.count < Self.massimoFoto {
            guard let grezzi = try? await elemento.loadTransferable(type: Data.self) else {
                errore = Frasi.t("media.non_apre")
                continue
            }
            let pronta = await Task.detached(priority: .userInitiated) {
                Immagini.prepara(grezzi)
            }.value
            guard let pronta else {
                errore = Frasi.t("media.non_apre")
                continue
            }
            let allegato = Allegato(
                anteprima: pronta.anteprima, dati: pronta.dati,
                larghezza: pronta.larghezza, altezza: pronta.altezza
            )
            allegati.append(allegato)
            Task { await sali(allegato.id) }
        }
    }

    private func sali(_ id: UUID) async {
        guard let i = allegati.firstIndex(where: { $0.id == id }) else { return }
        allegati[i].errore = nil
        let dati = allegati[i].dati
        do {
            let media = try await casa.caricaImmagine(dati, tipo: "image/jpeg")
            if let j = allegati.firstIndex(where: { $0.id == id }) { allegati[j].mediaId = media.id }
        } catch {
            let detto = Frasi.errore(error, ripiego: Frasi.t("composer.errore_immagine"))
            if let j = allegati.firstIndex(where: { $0.id == id }) { allegati[j].errore = detto }
            errore = detto
        }
    }

    private func togli(_ id: UUID) {
        allegati.removeAll { $0.id == id }
        if !allegati.contains(where: { $0.errore != nil }) { errore = nil }
    }

    private func pubblica() async {
        pubblico = true
        errore = nil
        defer { pubblico = false }
        let media = pronti.compactMap { a in
            a.mediaId.map {
                NuovoPost.Media(id: $0, altText: a.alt.trimmingCharacters(in: .whitespaces).isEmpty ? nil : a.alt)
            }
        }
        do {
            let post = try await casa.chiedi(
                Post.self, "POST", "/api/v1/posts",
                corpo: NuovoPost(body: testo, scope: destinazione.scope, media: media.isEmpty ? nil : media)
            )
            sociale.pubblicato = post
            if destinazione != lente { lente = destinazione }
            chiudi()
        } catch {
            errore = Frasi.errore(error, ripiego: Frasi.t("composer.errore_pubblica"))
        }
    }
}

/// L'azione piena sul foglio colorato: scura quando si può pubblicare, solo
/// scritta quando manca qualcosa. I colori si mettono a mano: `glassProminent`
/// nella barra ignora il nostro, e scriveva bianco sull'ocra.
private struct AzioneSulFoglio: ViewModifier {
    let acceso: Bool
    let sopra: Color
    let fondo: Color

    func body(content: Content) -> some View {
        if acceso {
            content.buttonStyle(AccesoSulFoglio(sopra: sopra, fondo: fondo))
        } else {
            content.buttonStyle(SpentoSulFoglio(sopra: sopra))
        }
    }
}

private struct AccesoSulFoglio: ButtonStyle {
    let sopra: Color
    let fondo: Color

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .foregroundStyle(fondo)
            .padding(.horizontal, 16)
            .frame(minHeight: 38)
            .background(sopra, in: Capsule())
            .opacity(configuration.isPressed ? 0.8 : 1)
    }
}

/// «Pubblica» quando non c'è ancora niente da pubblicare: il grigio di sistema
/// sul foglio colorato non si legge.
private struct SpentoSulFoglio: ButtonStyle {
    let sopra: Color

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .foregroundStyle(sopra.opacity(0.9))
            .padding(.horizontal, 8)
    }
}

private extension ToolbarContent {
    /// Sul foglio ardesia il vetro diventa azzurro chiaro, e le scritte
    /// bianche non si leggono: qui i pulsanti stanno direttamente sul foglio.
    @ToolbarContentBuilder
    func senzaVetro() -> some ToolbarContent {
        if #available(iOS 26, *) {
            sharedBackgroundVisibility(.hidden)
        } else {
            self
        }
    }
}
