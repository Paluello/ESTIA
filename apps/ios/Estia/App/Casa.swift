// Lo stato dell'app: se il telefono è già entrato in una Casa, e il
// collegamento con cui le parla. Tutto il resto lo chiedono le schermate.

import Foundation
import Network
import UIKit

struct Utente: Decodable, Equatable {
    let id: String
    let username: String
    let displayName: String
    /// `instance_admin`, `instance_moderator` o `member`. Manca solo nella
    /// risposta dell'ingresso, prima di rileggere `/auth/me`.
    let role: String?
    /// La foto del profilo (ADR 0055), se c'è.
    let avatarId: String?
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

    /// Cresce a ogni cambio: chi stava aspettando per riprovare riprova subito.
    private(set) var cambiDiRete = 0
    private let guardaLaRete = NWPathMonitor()

    /// Il telefono è passato da una rete a un'altra, o l'app è tornata in primo
    /// piano: il collegamento di prima può essere morto, e si rimette in piedi
    /// adesso invece che alla prima domanda.
    func reteCambiata() async {
        cambiDiRete += 1
        await collegamento?.reteCambiata()
    }

    /// Com'è adesso il collegamento con la Casa, per la Diagnostica.
    var statoCollegamento: StatoCollegamento? { collegamento?.statoCollegamento() }

    /// La chiave di questo telefono e quella della Casa, per la Diagnostica.
    var chiavi: (telefono: String?, casa: String?) {
        (collegamento?.chiavePubblica(), collegamento?.casa())
    }

    private func tieniDOcchioLaRete() {
        guardaLaRete.pathUpdateHandler = { [weak self] strada in
            guard strada.status == .satisfied else { return }
            Task { @MainActor [weak self] in await self?.reteCambiata() }
        }
        guardaLaRete.start(queue: .global(qos: .utility))
    }

    func avvia() async {
        #if DEBUG
        if Demo.attiva {
            utente = Demo.utente
            istanza = Demo.istanza
            accesso = Demo.accesso
            fase = Demo.fase
            return
        }
        #endif
        guard collegamento == nil else { return }
        do {
            let cassaforte = try Cassaforte()
            let collegamento = try await Collegamento.apri(deposito: cassaforte)
            self.cassaforte = cassaforte
            self.collegamento = collegamento
            tieniDOcchioLaRete()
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
        let esito = try await collegamento.entra(
            collegamento: testo.trimmingCharacters(in: .whitespacesAndNewlines),
            etichetta: UIDevice.current.name
        )
        // L'account ha già un dispositivo: si aspetta che tocchi il numero.
        if let attesa = esito.attesa {
            credenziali = nil
            try await dopoAccesso(attesa)
            return
        }
        guard let ingresso = esito.ingresso else { throw ErroreCasa.irraggiungibile }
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

    /// «Ho già un account» (ADR 0054), mentre si aspetta il sì: il numero da
    /// mostrare, chi può confermare, se c'è un codice di recupero. Resta in
    /// memoria con nome e password, che servono di nuovo solo se si passa al
    /// codice di recupero; riaprendo l'app si chiedono di nuovo.
    @Published private(set) var accesso: EsitoAccesso?
    private var credenziali: (collegamento: String, username: String, password: String)?

    /// Se nome e password di «Ho già un account» sono ancora in memoria.
    var haCredenziali: Bool { credenziali != nil }

    /// Nome e password: con il primo dispositivo si entra subito, altrimenti
    /// si aspetta che uno già dentro scelga il numero.
    func accedi(_ testo: String, username: String, password: String) async throws {
        guard let collegamento else { throw ErroreCasa.irraggiungibile }
        let testo = testo.trimmingCharacters(in: .whitespacesAndNewlines)
        let esito = try await collegamento.accedi(
            collegamento: testo, username: username, password: password,
            etichetta: UIDevice.current.name
        )
        credenziali = (testo, username, password)
        try await dopoAccesso(esito)
    }

    /// Il codice di recupero, per chi non ha più nessun dispositivo.
    func recupera(codice: String, username: String? = nil, password: String? = nil, collegamento testo: String? = nil) async throws {
        guard let collegamento else { throw ErroreCasa.irraggiungibile }
        guard let testo = testo ?? credenziali?.collegamento,
              let username = username ?? credenziali?.username,
              let password = password ?? credenziali?.password
        else { throw ErroreCasa.irraggiungibile }
        let esito = try await collegamento.recupera(
            collegamento: testo, username: username, password: password, codice: codice,
            etichetta: UIDevice.current.name
        )
        credenziali = (testo, username, password)
        // Chi era già dentro senza il sì apre una sessione nuova: le
        // conversazioni si riaprono con quella.
        sessioni = nil
        try await dopoAccesso(esito)
    }

    /// Il numero per chi è già dentro e aspetta il sì: lo si tocca su un
    /// dispositivo che legge già le chat (ADR 0054).
    func chiediIlSi() async throws -> AttesaDelNumero {
        try await chiedi(AttesaDelNumero.self, "POST", "/api/v1/dispositivi/accessi")
    }

    private func dopoAccesso(_ esito: EsitoAccesso) async throws {
        if esito.ammesso {
            accesso = nil
            credenziali = nil
            fase = .inAttesa
            await controllaRichiesta()
            if fase == .inAttesa { aspetta() }
            return
        }
        accesso = esito
        fase = .inAttesa
        aspetta()
    }

    /// Gli accessi con la password che aspettano un sì da questo dispositivo.
    @Published private(set) var accessiInAttesa: [AccessoInAttesa] = []

    /// Si rilegge finché l'app è aperta e dentro: senza la sveglia (ADR 0048)
    /// è il modo in cui il telefono vecchio si accorge del nuovo.
    func tieniDOcchioGliAccessi() async {
        while !Task.isCancelled {
            if fase == .dentro {
                let letti = (try? await chiedi(ElencoAccessi.self, "GET", "/api/v1/dispositivi/accessi"))?.accessi ?? []
                // Solo se cambia: quasi tutte le schermate guardano `Casa`, e
                // si ridisegnerebbero ogni quindici secondi per niente.
                if letti != accessiInAttesa { accessiInAttesa = letti }
            }
            try? await Task.sleep(for: .seconds(15))
        }
    }

    func confermaAccesso(_ accesso: AccessoInAttesa, numero: Int) async throws {
        defer { accessiInAttesa.removeAll { $0.id == accesso.id } }
        try await esegui("POST", "/api/v1/dispositivi/accessi/\(accesso.id)/conferma", corpo: ["numero": numero])
    }

    func rifiutaAccesso(_ accesso: AccessoInAttesa) async {
        accessiInAttesa.removeAll { $0.id == accesso.id }
        try? await esegui("POST", "/api/v1/dispositivi/accessi/\(accesso.id)/rifiuta")
    }

    /// Un codice di recupero nuovo: alla Casa va solo la metà pubblica.
    func creaCodiceDiRecupero() async throws -> String {
        let nuovo = try nuovoCodiceDiRecupero()
        try await esegui("PUT", "/api/v1/dispositivi/recupero", corpo: ["chiave": nuovo.chiavePubblica])
        return nuovo.codice
    }

    /// Prima di «Esci» (ADR 0054): se questo è l'unico dispositivo, e se c'è
    /// un codice di recupero per tornare. La disinstallazione non si vede:
    /// questo è l'ultimo momento in cui si può dire.
    func rischioDiUscire() async -> RischioDiUscire {
        guard let sessioni = try? await sessioniPronte(),
              let elenco = try? await sessioni.dispositivi()
        else { return .nessuno }
        let altri = elenco.filter { !$0.questo && $0.stato == .approvato }
        guard altri.isEmpty, elenco.contains(where: { $0.questo && $0.stato == .approvato }) else {
            return .nessuno
        }
        return await statoRecupero()?.impostata == true ? .unicoConCodice : .unicoSenzaCodice
    }

    func statoRecupero() async -> StatoRecupero? {
        try? await chiedi(StatoRecupero.self, "GET", "/api/v1/dispositivi/recupero")
    }

    /// Se l'amministratore ha già detto di sì. Non dice mai se ha detto di no:
    /// la Casa non lo dice.
    func controllaRichiesta() async {
        guard let collegamento, fase == .inAttesa else { return }
        guard let ingresso = try? await collegamento.controllaRichiesta() else { return }
        utente = try? JSONDecoder().decode(Utente.self, from: Data(ingresso.utente.utf8))
        accesso = nil
        credenziali = nil
        fase = .dentro
        await aggiornaUtente()
    }

    func smettiDiAspettare() {
        try? collegamento?.dimenticaRichiesta()
        accesso = nil
        credenziali = nil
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
        accessiInAttesa = []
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
        #if DEBUG
        if Demo.attiva { return try Demo.risposta(metodo, percorso) }
        #endif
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

    /// Il nome e la piastrella della Casa, se all'avvio non erano arrivati.
    func aggiornaIstanzaSeManca() async {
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

/// Un accesso con la password che aspetta il sì (ADR 0054).
struct AccessoInAttesa: Decodable, Identifiable, Equatable {
    let id: String
    let etichetta: String
    let creatoIl: String
    let scadeIl: String
    let scelte: [Int]
}

struct ElencoAccessi: Decodable {
    let accessi: [AccessoInAttesa]
}

/// Il numero di un dispositivo già dentro che aspetta il sì.
struct AttesaDelNumero: Decodable {
    let numero: Int
    let scadeIl: String
    let dispositivi: [String]
    let recupero: Bool
}

/// Se l'account ha un codice di recupero.
struct StatoRecupero: Decodable {
    let impostata: Bool
    let creataIl: String?
}

enum RischioDiUscire {
    case nessuno, unicoConCodice, unicoSenzaCodice
}
