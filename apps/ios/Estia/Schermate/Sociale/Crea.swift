// Scrivere un post: il testo, fino a quattro foto (MEDIA_MAX_PER_POST), e a
// chi va — la Casa o chi ti segue — detto per esteso prima di pubblicare,
// come sul web (`Composer.tsx`). Le foto salgono appena scelte, una per
// richiesta, già rimpicciolite e senza metadati (ADR 0011).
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
    @State private var destinazione: Lente = .istanza
    @State private var allegati: [Allegato] = []
    @State private var scelti: [PhotosPickerItem] = []
    @State private var errore: String?
    @State private var pubblico = false
    @State private var chiediScarta = false
    @State private var descrivendo: UUID?
    @State private var descrizione = ""
    @FocusState private var scrivendo: Bool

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
    private var posto: Int { Self.massimoFoto - allegati.count }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    HStack(alignment: .top, spacing: 12) {
                        if let io = casa.utente {
                            Avatar(nome: io.displayName, chiave: io.username, lato: 40, foto: io.avatarId)
                        }
                        VStack(alignment: .leading, spacing: 6) {
                            if let io = casa.utente {
                                Text(io.displayName)
                                    .font(Tema.corpo(.subheadline, peso: .semibold))
                                    .foregroundStyle(Tema.testo)
                            }
                            campo
                        }
                    }
                    if !allegati.isEmpty {
                        striscia
                    }
                    if let errore {
                        Nota(testo: errore, guasto: true)
                    }
                    Text(destinazione == .istanza
                        ? Frasi.t("composer.destinazione.locale", ["istanza": casa.nomeIstanza])
                        : Frasi.t("composer.destinazione.seguiti"))
                        .font(Tema.corpo(.footnote))
                        .foregroundStyle(Tema.testoTenue)
                }
                .padding(16)
            }
            .scrollDismissesKeyboard(.interactively)
            .background(Tema.sfondo)
            .safeAreaInset(edge: .bottom) { barra }
            .navigationTitle(Frasi.t("scrivi.titolo"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(Frasi.t("comune.annulla")) {
                        if haContenuto { chiediScarta = true } else { chiudi() }
                    }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button {
                        Task { await pubblica() }
                    } label: {
                        if pubblico {
                            ProgressView()
                        } else {
                            Text(Frasi.t("composer.pubblica"))
                                .font(Tema.corpo(.body, peso: .semibold))
                        }
                    }
                    .modifier(PulsantePieno())
                    .disabled(!puoPubblicare)
                }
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
        .onAppear {
            destinazione = lente
            scrivendo = true
        }
    }

    private var campo: some View {
        ZStack(alignment: .topLeading) {
            if testo.isEmpty {
                Text(Frasi.t("composer.cosa_c_e"))
                    .font(Tema.corpo())
                    .foregroundStyle(Tema.testoTenue)
                    .padding(.top, 8)
                    .padding(.leading, 5)
                    .accessibilityHidden(true)
            }
            TextEditor(text: $testo)
                .font(Tema.corpo())
                .foregroundStyle(Tema.testo)
                .scrollContentBackground(.hidden)
                .scrollDisabled(true)
                .frame(minHeight: 120)
                .focused($scrivendo)
                .onChange(of: testo) { _, _ in errore = nil }
                .accessibilityLabel(destinazione == .istanza
                    ? Frasi.t("composer.scrivi_a", ["istanza": casa.nomeIstanza])
                    : Frasi.t("composer.scrivi_a_seguiti"))
        }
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

    /// In fondo, sopra la tastiera: le foto, a chi va, quanto testo resta.
    private var barra: some View {
        HStack(spacing: 12) {
            PhotosPicker(
                selection: $scelti,
                maxSelectionCount: max(posto, 1),
                selectionBehavior: .ordered,
                matching: .images
            ) {
                Image(systemName: "photo.on.rectangle.angled")
                    .font(.title3)
                    .frame(width: 44, height: 44)
            }
            .disabled(posto <= 0 || pubblico)
            .modifier(Vetro(forma: Circle()))
            .accessibilityLabel(posto <= 0 ? Frasi.t("composer.immagini_massimo") : Frasi.t("composer.aggiungi_foto"))

            Menu {
                Picker(Frasi.t("modo.etichetta"), selection: $destinazione) {
                    Label(casa.nomeIstanza, systemImage: Lente.istanza.icona).tag(Lente.istanza)
                    Label(Frasi.t("composer.chi_ti_segue"), systemImage: Lente.rete.icona).tag(Lente.rete)
                }
            } label: {
                HStack(spacing: 6) {
                    Image(systemName: destinazione.icona)
                    Text(destinazione == .istanza ? casa.nomeIstanza : Frasi.t("composer.chi_ti_segue"))
                        .lineLimit(1)
                    Image(systemName: "chevron.up.chevron.down")
                        .font(.caption2)
                }
                .font(Tema.corpo(.subheadline, peso: .semibold))
                .foregroundStyle(Tema.testoAccento)
                .padding(.horizontal, 14)
                .frame(height: 44)
                .modifier(Vetro(forma: Capsule()))
            }

            Spacer(minLength: 0)

            let resto = Self.massimoTesto - testo.count
            if resto < 500 {
                Text("\(resto)")
                    .font(Tema.corpo(.footnote, peso: .semibold))
                    .foregroundStyle(resto < 0 ? Tema.pericolo : Tema.testoTenue)
                    .monospacedDigit()
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 8)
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
