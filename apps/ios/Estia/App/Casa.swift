// Lo stato dell'app: se il telefono è già entrato in una Casa, e il
// collegamento con cui le parla. Tutto il resto lo chiedono le schermate.

import Foundation
import UIKit

struct Utente: Decodable, Equatable {
    let id: String
    let username: String
    let displayName: String
    /// `instance_admin`, `instance_moderator` o `member`. Manca solo nella
    /// risposta dell'ingresso, prima di rileggere `/auth/me`.
    let role: String?
}

enum ErroreCasa: Error {
    /// La Casa ha risposto con uno stato che non è 2xx, e il suo codice d'errore.
    case risposta(stato: Int, codice: String?)
    case irraggiungibile
}

@MainActor
final class Casa: ObservableObject {
    enum Fase: Equatable {
        case avvio
        case ingresso
        /// Ha chiesto di entrare con un invito, e l'amministratore non ha
        /// ancora deciso: appena dice di sì, questa chiave è dentro.
        case inAttesa
        case dentro
        /// La cassaforte non si apre: le chiavi non avrebbero dove stare.
        case guasto(String)
    }

    @Published private(set) var fase: Fase = .avvio
    @Published private(set) var utente: Utente?
    /// Come si chiama la Casa e quanti ci abitano: lo dicono il compositore
    /// («Lo vedono solo i membri di …») e la ricerca.
    @Published private(set) var istanza: IstanzaPubblica?
    /// L'ultima volta che si è chiesto chi sei, la Casa non ha risposto: le
    /// schermate che aspettano l'utente lo dicono, invece di caricare per sempre.
    @Published private(set) var irraggiungibile = false
    private var collegamento: Collegamento?
    private var cassaforte: Cassaforte?
    /// Le conversazioni MLS, aperte la prima volta che servono.
    private var sessioni: Sessioni?

    /// Un collegamento `estia://ingresso` arrivato da fuori (il QR inquadrato
    /// dalla fotocamera di sistema), che la schermata d'ingresso usa subito.
    @Published var collegamentoArrivato: String?

    func avvia() async {
        guard collegamento == nil else { return }
        do {
            let cassaforte = try Cassaforte()
            let collegamento = try await Collegamento.apri(deposito: cassaforte)
            self.cassaforte = cassaforte
            self.collegamento = collegamento
            if collegamento.casa() != nil {
                fase = .dentro
                await aggiornaUtente()
            } else if collegamento.inAttesa() != nil {
                fase = .inAttesa
                aspetta()
            } else {
                fase = .ingresso
            }
        } catch {
            fase = .guasto(String(describing: error))
        }
    }

    func entra(_ testo: String) async throws {
        guard let collegamento else { throw ErroreCasa.irraggiungibile }
        let ingresso = try await collegamento.entra(
            collegamento: testo.trimmingCharacters(in: .whitespacesAndNewlines),
            etichetta: UIDevice.current.name
        )
        utente = try? JSONDecoder().decode(Utente.self, from: Data(ingresso.utente.utf8))
        fase = .dentro
        await aggiornaUtente()
    }

    /// La domanda con il QR d'invito (`estia://invito`), per chi non è ancora
    /// membro. Se la Casa la registra si aspetta l'amministratore.
    func chiediDiEntrare(
        _ testo: String, username: String, password: String, nome: String, messaggio: String
    ) async throws {
        guard let collegamento else { throw ErroreCasa.irraggiungibile }
        _ = try await collegamento.chiediDiEntrare(
            collegamento: testo.trimmingCharacters(in: .whitespacesAndNewlines),
            domanda: DomandaDiEntrare(
                username: username, password: password,
                nome: nome.isEmpty ? nil : nome, messaggio: messaggio.isEmpty ? nil : messaggio
            ),
            etichetta: UIDevice.current.name
        )
        fase = .inAttesa
        aspetta()
    }

    /// Se l'amministratore ha già detto di sì. Non dice mai se ha detto di no:
    /// la Casa non lo dice.
    func controllaRichiesta() async {
        guard let collegamento, fase == .inAttesa else { return }
        guard let ingresso = try? await collegamento.controllaRichiesta() else { return }
        utente = try? JSONDecoder().decode(Utente.self, from: Data(ingresso.utente.utf8))
        fase = .dentro
        await aggiornaUtente()
    }

    func smettiDiAspettare() {
        try? collegamento?.dimenticaRichiesta()
        attesa?.cancel()
        fase = .ingresso
    }

    private var attesa: Task<Void, Never>?

    /// Riprova finché la fase resta «in attesa».
    private func aspetta() {
        attesa?.cancel()
        attesa = Task { [weak self] in
            while !Task.isCancelled {
                // Ogni cinque secondi: chi aspetta guarda il telefono, e il
                // sì deve vedersi subito. La domanda è piccola.
                try? await Task.sleep(for: .seconds(5))
                guard let self, self.fase == .inAttesa else { return }
                await self.controllaRichiesta()
            }
        }
    }

    func esci() async {
        try? await collegamento?.dimenticaCasa()
        attesa?.cancel()
        sessioni = nil
        utente = nil
        istanza = nil
        irraggiungibile = false
        // Le immagini sono materiale della sessione (ADR 0012): uscendo non
        // restano in memoria.
        MemoriaImmagini.condivisa.svuota()
        fase = .ingresso
    }

    /// Una richiesta dell'API dei membri, sul filo verso la Casa: qualunque
    /// metodo, con un corpo già fatto. Una risposta che non è 2xx diventa
    /// `ErroreCasa.risposta`, con il codice che la Casa ha dato.
    func richiesta(
        _ metodo: String, _ percorso: String,
        corpo: Data = Data(), tipoContenuto: String? = nil, accetta: String = "application/json"
    ) async throws -> RispostaCasa {
        guard let collegamento else { throw ErroreCasa.irraggiungibile }
        var intestazioni = ["accept": accetta]
        // Solo con un corpo: Fastify rifiuta un JSON vuoto dichiarato.
        if let tipoContenuto, !corpo.isEmpty { intestazioni["content-type"] = tipoContenuto }
        let risposta: RispostaCasa
        do {
            risposta = try await collegamento.chiedi(
                metodo: metodo, percorso: percorso, intestazioni: intestazioni, corpo: corpo
            )
        } catch {
            throw ErroreCasa.irraggiungibile
        }
        guard (200..<300).contains(Int(risposta.stato)) else {
            let codice = (try? JSONSerialization.jsonObject(with: risposta.corpo) as? [String: Any])?["code"] as? String
            throw ErroreCasa.risposta(stato: Int(risposta.stato), codice: codice)
        }
        return risposta
    }

    /// Una richiesta senza corpo, con la risposta in JSON.
    func chiedi<T: Decodable>(_ tipo: T.Type, _ metodo: String, _ percorso: String) async throws -> T {
        let risposta = try await richiesta(metodo, percorso)
        return try JSONDecoder().decode(T.self, from: risposta.corpo)
    }

    /// Una richiesta con un corpo JSON, e la risposta in JSON.
    func chiedi<T: Decodable, C: Encodable>(
        _ tipo: T.Type, _ metodo: String, _ percorso: String, corpo: C
    ) async throws -> T {
        let dati = try JSONEncoder().encode(corpo)
        let risposta = try await richiesta(metodo, percorso, corpo: dati, tipoContenuto: "application/json")
        return try JSONDecoder().decode(T.self, from: risposta.corpo)
    }

    /// Una richiesta di cui conta solo che riesca (spesso un 204).
    func esegui(_ metodo: String, _ percorso: String) async throws {
        _ = try await richiesta(metodo, percorso)
    }

    func esegui<C: Encodable>(_ metodo: String, _ percorso: String, corpo: C) async throws {
        let dati = try JSONEncoder().encode(corpo)
        _ = try await richiesta(metodo, percorso, corpo: dati, tipoContenuto: "application/json")
    }

    /// I byte di una risorsa, per esempio un'immagine (`/api/v1/media/…`):
    /// passano dal filo come tutto il resto, mai da un URL che funzioni da
    /// solo (ADR 0012).
    func scarica(_ percorso: String) async throws -> Data {
        try await richiesta("GET", percorso, accetta: "image/*").corpo
    }

    /// Un'immagine caricata come corpo intero della richiesta, senza
    /// multipart: è quello che fa il web (`POST /api/v1/media`, ADR 0011).
    func caricaImmagine(_ dati: Data, tipo: String) async throws -> MediaCaricato {
        let risposta = try await richiesta("POST", "/api/v1/media", corpo: dati, tipoContenuto: tipo)
        return try JSONDecoder().decode(MediaCaricato.self, from: risposta.corpo)
    }

    /// Prepara il dispositivo per le conversazioni (identità MLS, chiave di
    /// firma, KeyPackage) la prima volta, poi restituisce sempre le stesse.
    func sessioniPronte() async throws -> Sessioni {
        if let sessioni { return sessioni }
        guard let collegamento, let cassaforte else { throw ErroreCasa.irraggiungibile }
        let aperte = try await Sessioni.apri(collegamento: collegamento, deposito: cassaforte)
        sessioni = aperte
        return aperte
    }

    /// Chi sei, di nuovo: dopo l'ingresso, e dopo aver cambiato il nome.
    func aggiornaUtente() async {
        do {
            utente = try await chiedi(Utente.self, "GET", "/api/v1/auth/me")
            irraggiungibile = false
        } catch {
            irraggiungibile = true
            return
        }
        if istanza == nil, let casa = try? await chiedi(IstanzaPubblica.self, "GET", "/api/v1/instance") {
            istanza = casa
        }
    }

    /// Chi amministra la Casa può invitare, accogliere, cambiare la rete.
    var amministra: Bool { utente?.role == "instance_admin" }

    /// Il nome della Casa, o «questa istanza» finché non si sa.
    var nomeIstanza: String {
        if let nome = istanza?.name, !nome.isEmpty { return nome }
        return Frasi.t("comune.questa_istanza")
    }
}
