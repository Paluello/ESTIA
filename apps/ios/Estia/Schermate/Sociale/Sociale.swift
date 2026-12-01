// Ciò che la parte sociale condivide fra le schede: la lente, il compositore
// che si apre dal centro della barra, il post appena pubblicato (che la
// bacheca mette in cima senza rileggere tutto), e i follow di chi guarda.

import SwiftUI

@MainActor
final class Sociale: ObservableObject {
    /// Il compositore è aperto, dalla scheda «Scrivi» o da un invito a scrivere.
    @Published var compositoreAperto = false
    /// L'ultimo post pubblicato da qui: la bacheca della sua lente lo accoglie.
    @Published var pubblicato: Post?
    /// Chi segui e chi ti segue: decide il pulsante accanto a ogni persona.
    @Published private(set) var relazioni: Relazioni?
    /// Chi guarda è in EstiaNet. Chi non c'è non usa la Rete: lì non lo
    /// troverebbe nessuno, e chi trova lui riceverebbe «non esiste».
    @Published var inRete = true

    func scrivi() { compositoreAperto = true }

    func caricaPresenza(_ casa: Casa) async {
        if let mio = try? await casa.chiedi(MioProfilo.self, "GET", "/api/v1/profile") {
            inRete = mio.presence.inEstiaNet
        }
    }

    func caricaRelazioni(_ casa: Casa) async {
        if let lette = try? await casa.chiedi(Relazioni.self, "GET", "/api/v1/profile/follows") {
            relazioni = lette
        }
    }

    /// Chiede di seguire, e dice com'è andata: entrato subito, o in attesa.
    func segui(_ chi: RiferimentoPersona, casa: Casa) async throws -> String {
        try await casa.esegui(
            "POST", "/api/v1/profile/follows",
            corpo: RichiestaFollow(instanceKey: chi.chiaveFollow, username: chi.username)
        )
        await caricaRelazioni(casa)
        return relazioni?.seguito(chi)?.state == "accettato"
            ? Frasi.t("cerca.accettato", ["utente": chi.username])
            : Frasi.t("cerca.richiesta", ["utente": chi.username])
    }

    func smetti(_ chi: RiferimentoPersona, casa: Casa) async throws {
        guard let riga = relazioni?.seguito(chi) else { return }
        try await casa.esegui("DELETE", "/api/v1/profile/follows/\(Percorso.pezzo(riga.id))")
        await caricaRelazioni(casa)
    }

    func dimentica() {
        relazioni = nil
        pubblicato = nil
    }
}

/// Le date dei post: «3 min», «2 h», poi il giorno.
enum QuandoPost {
    static func breve(_ iso: String) -> String {
        guard let data = Quando.data(iso) else { return "" }
        let secondi = Date.now.timeIntervalSince(data)
        if secondi < 7 * 24 * 3600 {
            return data.formatted(.relative(presentation: .numeric, unitsStyle: .narrow).locale(Quando.luogo))
        }
        return Quando.breve(data)
    }

    static func intera(_ iso: String) -> String {
        guard let data = Quando.data(iso) else { return iso }
        return data.formatted(.dateTime.day().month(.wide).year().hour().minute().locale(Quando.luogo))
    }
}

/// Il segmento Casa / Rete: in cima alla bacheca e alla ricerca, come la
/// lente del web.
struct SceltaLente: View {
    @Binding var lente: Lente

    var body: some View {
        Picker(Frasi.t("modo.etichetta"), selection: $lente) {
            ForEach(Lente.allCases) { l in
                Text(l.nome).tag(l)
            }
        }
        .pickerStyle(.segmented)
        .fixedSize()
        .accessibilityLabel(Frasi.t("modo.etichetta"))
    }
}

/// Il pulsante pieno d'ocra (vetro tinto su iOS 26).
struct PulsantePieno: ViewModifier {
    func body(content: Content) -> some View {
        if #available(iOS 26, *) {
            content
                .buttonStyle(.glassProminent)
                .tint(Tema.accento)
                .foregroundStyle(Tema.sopraAccento)
        } else {
            content
                .buttonStyle(.borderedProminent)
                .tint(Tema.accento)
                .foregroundStyle(Tema.sopraAccento)
        }
    }
}

/// Il pulsante secondario, di vetro chiaro su iOS 26.
struct PulsanteChiaro: ViewModifier {
    func body(content: Content) -> some View {
        if #available(iOS 26, *) {
            content.buttonStyle(.glass)
        } else {
            content.buttonStyle(.bordered)
        }
    }
}

/// Una riga d'avviso dentro un elenco: un fatto, o un errore.
struct Nota: View {
    let testo: String
    var guasto = false

    var body: some View {
        Text(testo)
            .font(Tema.corpo(.subheadline))
            .foregroundStyle(guasto ? Tema.pericolo : Tema.testo)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(12)
            .background(guasto ? Tema.sfondoPericolo : Tema.superficie2,
                        in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }
}
