// Ciò che la parte sociale condivide fra le schede: la lente, il compositore
// che si apre dal centro della barra, il post appena pubblicato (che la
// bacheca mette in cima senza rileggere tutto), e i follow di chi guarda.

import SwiftUI

@MainActor
final class Sociale: ObservableObject {
    /// Il compositore, che si apre dal + o da un invito a scrivere. Sta in un
    /// oggetto suo: aprirlo non deve far ridisegnare i post, che guardano `Sociale`.
    let compositore = Compositore()
    /// La riga che compare in fondo dopo aver condiviso.
    let avvisi = Avvisi()
    /// I post arrivati nelle chat già letti da qui: scorrendo non lampeggiano.
    var cartoline: [PostCondiviso: PostAperto] = [:]
    /// L'ultimo post pubblicato da qui: la bacheca della sua lente lo accoglie.
    @Published var pubblicato: Post?
    /// Chi segui e chi ti segue: decide il pulsante accanto a ogni persona.
    @Published private(set) var relazioni: Relazioni?

    func scrivi() { compositore.aperto = true }

    /// Da un profilo si è chiesto di scrivere a questa persona: `Dentro` passa
    /// ai Messaggi, e l'elenco apre la conversazione o la sua bozza.
    @Published var scriviA: Destinatario?

    func caricaRelazioni(_ casa: Casa) async {
        if let lette = try? await casa.chiedi(Relazioni.self, "GET", "/api/v1/profile/follows"), lette != relazioni {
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

@MainActor
final class Compositore: ObservableObject {
    @Published var aperto = false
}

/// Il foglio di Scrivi, sopra qualunque scheda.
struct FoglioScrivi: ViewModifier {
    @ObservedObject var compositore: Compositore
    @EnvironmentObject private var casa: Casa
    let sociale: Sociale

    func body(content: Content) -> some View {
        content.sheet(isPresented: $compositore.aperto) {
            SchermataCrea()
                .environmentObject(casa)
                .environmentObject(sociale)
                .presentationDetents([.large])
        }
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
