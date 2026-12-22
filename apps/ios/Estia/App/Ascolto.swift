// L'ascolto delle novità: un'attesa lunga sola per tutta l'app, al posto
// dei giri ogni dieci secondi di ogni schermata. Il nucleo torna appena
// cambia qualcosa in una conversazione di questa persona (un messaggio, una
// lettura, chi c'è), oppure dopo 25 secondi con niente; qui si ridomanda
// subito, ripassando il cursore.
//
// Chi ascolta (l'elenco, la conversazione aperta) riceve da `cambi` quali
// conversazioni rileggere. L'ascolto gira solo con l'app in primo piano: lo
// accende e lo spegne `Dentro`, guardando la fase della scena.

import Combine
import Foundation

/// Che cosa è cambiato: le conversazioni da rileggere, o tutte.
struct Cambio {
    let conversazioni: Set<String>
    /// Il cursore non valeva più, o è passato troppo tempo: si rilegge tutto.
    let tutte: Bool

    func tocca(_ conversazione: String) -> Bool {
        tutte || conversazioni.contains(conversazione)
    }
}

@MainActor
final class Ascolto: ObservableObject {
    /// `false` mentre l'attesa lunga non riesce: le schermate dicono
    /// «In collegamento…» invece di far finta di niente.
    @Published private(set) var collegato = true

    /// Ogni novità, a chi la vuole sentire.
    let cambi = PassthroughSubject<Cambio, Never>()

    /// Ogni quanto si rilegge tutto comunque, se nel frattempo non è
    /// arrivato niente: una rete di sicurezza, non il modo in cui arrivano
    /// i messaggi.
    private static let rileggiTuttoOgni: Duration = .seconds(60)
    /// Il tetto dell'attesa lunga che il nucleo accetta.
    private static let attesa: UInt32 = 25
    /// Con una Casa senza la rotta delle novità: ogni quanto si rilegge, e
    /// dopo quanto si riprova la rotta (la Casa può essersi aggiornata).
    private static let giroSenzaRotta: Duration = .seconds(4)
    private static let riprovaLaRottaDopo: Duration = .seconds(300)

    /// Il giro continuo. Si ferma quando il `Task` che lo porta viene
    /// cancellato: la domanda in corso finisce da sé entro 25 secondi, e la
    /// sua risposta si butta.
    func ascolta(_ casa: Casa) async {
        #if DEBUG
        if Demo.attiva { return }
        #endif
        var cursore: String?
        var pausa: Double = 1
        var ultimoTutto = ContinuousClock.now

        while !Task.isCancelled {
            let partenza = ContinuousClock.now
            do {
                let sessioni = try await casa.sessioniPronte()
                let novita = try await sessioni.novita(dopo: cursore, attesa: Self.attesa)
                if Task.isCancelled { return }
                collegato = true
                pausa = 1
                cursore = novita.cursore

                var tutte = novita.tutte
                if !tutte, ContinuousClock.now - ultimoTutto > Self.rileggiTuttoOgni {
                    tutte = true
                }
                if tutte { ultimoTutto = .now }
                let cambiate = Set(novita.conversazioni)
                if tutte || !cambiate.isEmpty {
                    cambi.send(Cambio(conversazioni: cambiate, tutte: tutte))
                } else if ContinuousClock.now - partenza < .seconds(1) {
                    // Una Casa che risponde subito con niente non deve far
                    // girare il telefono a vuoto.
                    try? await Task.sleep(for: .seconds(2))
                }
            } catch let ErroreNucleo.Casa(message) where message.hasPrefix("casa 404") {
                // Una Casa di prima dell'attesa lunga: la rotta non c'è. Non è
                // la rete, e non si dice «in collegamento»: si torna a
                // rileggere a giri brevi, e ogni tanto si riprova la rotta.
                if Task.isCancelled { return }
                collegato = true
                cursore = nil
                let fino = ContinuousClock.now + Self.riprovaLaRottaDopo
                while !Task.isCancelled, ContinuousClock.now < fino {
                    cambi.send(Cambio(conversazioni: [], tutte: true))
                    try? await Task.sleep(for: Self.giroSenzaRotta)
                }
            } catch ErroreNucleo.DispositivoInAttesa {
                // Non è la rete: il dispositivo aspetta il sì, e lo dice già
                // la schermata. Si riprova con calma.
                if Task.isCancelled { return }
                cursore = nil
                try? await Task.sleep(for: .seconds(10))
            } catch {
                if Task.isCancelled { return }
                collegato = false
                // Al ritorno si riparte da capo: la prima risposta dice
                // «tutte», e si rilegge ciò che è successo intanto.
                cursore = nil
                // Se intanto cambia la rete non si aspetta oltre.
                let cambi = casa.cambiDiRete
                let fino = ContinuousClock.now + .seconds(pausa)
                while !Task.isCancelled, casa.cambiDiRete == cambi, ContinuousClock.now < fino {
                    try? await Task.sleep(for: .milliseconds(500))
                }
                pausa = min(pausa * 2, 30)
            }
        }
    }
}
