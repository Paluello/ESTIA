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

    func scrivi() { compositoreAperto = true }

    /// Cresce quando dalla scheda Messaggi si tocca il pulsante tondo: chi
    /// tiene l'elenco apre una conversazione nuova.
    @Published private(set) var nuovaChat = 0

    func cominciaChat() { nuovaChat += 1 }

    /// Da un profilo si è chiesto di scrivere a questa persona: `Dentro` passa
    /// ai Messaggi, e l'elenco apre la conversazione o la sua bozza.
    @Published var scriviA: Destinatario?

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

/// Il pulsante pieno, scuro (vetro tinto su iOS 26). L'ocra e l'ardesia
/// restano a ciò che dice Casa e Rete.
struct PulsantePieno: ViewModifier {
    func body(content: Content) -> some View {
        if #available(iOS 26, *) {
            content
                .buttonStyle(.glassProminent)
                .tint(Tema.testo)
                .foregroundStyle(Tema.sfondo)
        } else {
            content
                .buttonStyle(.borderedProminent)
                .tint(Tema.testo)
                .foregroundStyle(Tema.sfondo)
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
