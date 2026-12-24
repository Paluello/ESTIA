// Una Casa finta, per guardare le schermate senza averne una: solo nelle build
// di prova (`DEBUG`), mai nell'app che si installa. Si accende con l'argomento
// d'avvio `-schermata <nome>`; `scripts/anteprime.sh` fotografa così ogni
// pagina nel simulatore. Persone, Case e post sono inventati.

#if DEBUG
import SwiftUI
import UIKit

enum Demo {
    /// La schermata chiesta all'avvio (`-schermata rete`), se c'è.
    /// `-orizzontale` in fondo al nome la disegna larga (iPad).
    static let schermata: String? = UserDefaults.standard.string(forKey: "schermata")
        .map { $0.replacingOccurrences(of: "-orizzontale", with: "") }

    static let orizzontale = UserDefaults.standard.string(forKey: "schermata")?.hasSuffix("-orizzontale") == true

    static var attiva: Bool { schermata != nil }

    static let utente = Utente(id: "io", username: "mattia", displayName: "Mattia", role: "instance_admin", avatarId: nil)
    static let istanza = IstanzaPubblica(
        name: "Via Padova 12",
        description: "Quattro piani, un cortile e una caldaia che va capita. Qui si scrive come sulle scale: con garbo.",
        publicKey: "via-padova-12", memberCount: 14
    )

    private static let stadera = ["instanceKey": "officina-stadera", "istanza": "Officina Stadera"]
    private static let lume = ["instanceKey": "casa-lume", "istanza": "Casa Lume"]

    private static func fa(_ ore: Double) -> String {
        ISO8601DateFormatter().string(from: Date.now.addingTimeInterval(-ore * 3600))
    }

    private static func post(
        _ id: String, _ nome: String, _ utente: String, _ testo: String, ore: Double,
        ambito: String = "local", cuori: Int = 0, amato: Bool = false, risposte: Int = 0,
        foto: Int = 0, casa: [String: String]? = nil
    ) -> [String: Any] {
        var p: [String: Any] = [
            "id": id, "author": ["id": utente, "username": utente, "displayName": nome],
            "body": testo, "scope": ambito, "createdAt": fa(ore), "likeCount": cuori, "liked": amato,
            "commentCount": risposte, "canDelete": utente == "mattia",
        ]
        if foto > 0 {
            // Orizzontale, verticale, quadrata: la striscia le tiene alte uguale.
            let misure = [(1200, 880), (880, 1200), (1000, 1000)]
            p["images"] = (0..<foto).map { i -> [String: Any] in
                ["id": "foto-\(id)-\(i)", "width": misure[i % 3].0, "height": misure[i % 3].1, "altText": "Una foto di prova"]
            }
        }
        if let casa {
            p["remoto"] = ["instanceKey": casa["instanceKey"]!, "istanza": casa["istanza"]!,
                           "immagini": 0, "cuoriDisponibili": true] as [String: Any]
        }
        return p
    }

    private static let inCasa = [
        post("p1", "Marta Riva", "marta", "La caldaia è ripartita. Se stasera l'acqua torna fredda, scrivetemi prima di chiamare il tecnico.", ore: 0.4, cuori: 6, amato: true, risposte: 5),
        post("p2", "Giulio Ferri", "giulio", "Il gatto del secondo piano ha scelto il mio davanzale.", ore: 3, cuori: 9, risposte: 2, foto: 1),
        post("p3", "Mattia", "mattia", "Sabato metto ordine in cantina. Chi ha roba lì sotto passi a dirmelo.", ore: 20, cuori: 4),
    ]
    private static let inRete = [
        post("r1", "Bruno Costa", "bruno", "In officina è arrivato un tornio del 1961. Domenica lo accendiamo, chi vuole viene a sentirlo.", ore: 1, ambito: "followers", cuori: 12, risposte: 4, casa: stadera),
        post("r2", "Mattia", "mattia", "Rifatto il pavimento del ballatoio, un mattone alla volta. Ci ho messo tre settimane.", ore: 26, ambito: "followers", cuori: 19, amato: true, risposte: 1, foto: 3),
    ]

    private static func persona(
        _ utente: String, _ nome: String, _ bio: String, relazione: String, casa: [String: String]? = nil, stretta: String? = nil
    ) -> [String: Any] {
        var p: [String: Any] = [
            "username": utente, "displayName": nome, "bio": bio, "createdAt": fa(24 * 90),
            "followerCount": 9, "followingCount": 11, "relazione": relazione, "leggibile": true, "pubblico": true,
        ]
        if let casa { p["remoto"] = casa }
        if let stretta { p["stretta"] = ["stato": stretta, "base": casa == nil] as [String: Any] }
        return p
    }

    private static func notifica(
        _ id: String, _ tipo: String, _ utente: String, _ nome: String, ore: Double,
        nuova: Bool = false, casa: [String: String]? = nil, anteprima: String? = nil
    ) -> [String: Any] {
        var attore: [String: Any] = ["username": utente, "displayName": nome]
        if let casa { attore["istanza"] = casa }
        var n: [String: Any] = ["id": id, "tipo": tipo, "quando": fa(ore), "attori": [attore], "altri": 0, "nuova": nuova]
        if let anteprima { n["oggetto"] = ["postId": "p3", "anteprima": anteprima] }
        return n
    }

    /// La risposta della Casa finta; ciò che non conosce non c'è (404).
    static func risposta(_ metodo: String, _ percorso: String) throws -> RispostaCasa {
        if percorso.hasPrefix("/api/v1/media/") {
            return RispostaCasa(stato: 200, intestazioni: [:], corpo: foto(percorso))
        }
        let strada = percorso.split(separator: "?").first.map(String.init) ?? percorso
        let rete = percorso.contains("feed=seguiti") || percorso.contains("lente=rete")
        let corpo: [String: Any]
        switch strada {
        case "/api/v1/posts/sources":
            corpo = ["remotes": [stadera, lume].map { casa -> [String: Any] in
                ["instanceKey": casa["instanceKey"]!, "istanza": casa["istanza"]!, "count": 1]
            }]
        case "/api/v1/posts":
            if percorso.contains("casa-lume") {
                corpo = ["posts": [], "mancanti": [lume]]
            } else if percorso.contains("officina-stadera") {
                corpo = ["posts": [inRete[0]]]
            } else {
                corpo = ["posts": rete ? [inRete[1]] : inCasa]
            }
        case "/api/v1/profiles/mattia/posts":
            // Tanti post con foto, per vedere la griglia piena.
            let conFoto = (1...11).map { n -> [String: Any] in
                post("g\(n)", "Mattia", "mattia", "Il cortile, giorno \(n).", ore: 24 * Double(n), cuori: n, foto: n % 4 == 0 ? 2 : 1)
            }
            corpo = ["posts": rete ? [inRete[1]] : [inCasa[2]] + conFoto]
        case "/api/v1/remote/officina-stadera/bruno/posts":
            corpo = ["posts": [inRete[0]]]
        case "/api/v1/profiles/mattia":
            corpo = persona("mattia", "Mattia", "Secondo piano, scala B. Costruisco ESTIA la sera.", relazione: "sei_tu")
        case "/api/v1/remote/officina-stadera/bruno":
            corpo = persona("bruno", "Bruno Costa", "Torni, frese e pazienza.", relazione: "seguito", casa: stadera, stretta: "ricevuta")
        case "/api/v1/profiles/marta":
            corpo = persona("marta", "Marta Riva", "Pane il sabato, orto quando si può.", relazione: "seguito", stretta: "stretta")
        case "/api/v1/profiles/marta/posts":
            corpo = ["posts": rete ? [] : [inCasa[0]]]
        case "/api/v1/profile":
            corpo = ["username": "mattia", "displayName": "Mattia", "presence": "presente_privato", "openFollows": true]
        case "/api/v1/profile/follows":
            corpo = ["followers": [], "following": [
                ["id": "f1", "username": "bruno", "instanceKey": "officina-stadera", "state": "accettato"],
                ["id": "f2", "username": "marta", "instanceKey": "locale", "state": "accettato"],
            ]]
        case "/api/v1/casa/persone":
            let nomi = [("marta", "Marta Riva", "instance_admin"), ("mattia", "Mattia", "instance_admin"),
                        ("giulio", "Giulio Ferri", "member"), ("nadia", "Nadia Haddad", "instance_moderator"),
                        ("pietro", "Pietro Sala", "member"), ("lucia", "Lucia Conti", "member")]
            corpo = ["persone": nomi.map { ["username": $0.0, "displayName": $0.1, "role": $0.2] }]
        case "/api/v1/notifiche":
            corpo = ["notifiche": rete
                ? [notifica("n1", "stretta_tesa", "bruno", "Bruno Costa", ore: 1, nuova: true, casa: stadera),
                   notifica("n2", "follow_nuovo", "ilaria", "Ilaria Neri", ore: 30, casa: lume)]
                : [notifica("n3", "cuore_post", "marta", "Marta Riva", ore: 2, nuova: true, anteprima: "Sabato metto ordine in cantina."),
                   notifica("n4", "risposta_post", "giulio", "Giulio Ferri", ore: 5, anteprima: "Sabato metto ordine in cantina.")],
                "nuove": 0, "altrove": 0]
        case "/api/v1/notifiche/nuove":
            corpo = ["nuove": 2, "istanza": 1, "rete": 1]
        case "/api/v1/posts/p2":
            corpo = inCasa[1]
        case "/api/v1/posts/p1/comments":
            corpo = ["comments": [
                ["id": "c1", "author": ["id": "nadia", "username": "nadia", "displayName": "Nadia Haddad"],
                 "body": "Al terzo è tiepida, ma va.", "createdAt": fa(0.3), "likeCount": 1],
                ["id": "c2", "parentId": "c1", "author": ["id": "marta", "username": "marta", "displayName": "Marta Riva"],
                 "body": "Dalle ancora mezz'ora.", "createdAt": fa(0.2)],
                ["id": "c3", "parentId": "c2", "author": ["id": "nadia", "username": "nadia", "displayName": "Nadia Haddad"],
                 "body": "Adesso scotta. Grazie!", "createdAt": fa(0.1), "likeCount": 2, "liked": true],
                ["id": "c4", "parentId": "c1", "author": ["id": "pietro", "username": "pietro", "displayName": "Pietro Sala"],
                 "body": "Anche da me.", "createdAt": fa(0.15)],
                ["id": "c5", "author": ["id": "giulio", "username": "giulio", "displayName": "Giulio Ferri"],
                 "body": "Il numero del tecnico è sulla porta della cantina, se serve.", "createdAt": fa(0.25), "likeCount": 3],
            ]]
        case "/api/v1/posts/p2/comments":
            corpo = ["comments": [
                ["id": "c6", "author": ["id": "marta", "username": "marta", "displayName": "Marta Riva"],
                 "body": "Ieri era sul mio. Fa il giro.", "createdAt": fa(2.5), "likeCount": 4],
                ["id": "c7", "author": ["id": "lucia", "username": "lucia", "displayName": "Lucia Conti"],
                 "body": "Si chiama Brace, se vi serve chiamarlo.", "createdAt": fa(2)],
            ]]
        case "/api/v1/posts/r2/comments":
            corpo = ["comments": [
                ["id": "c8", "author": ["id": "marta", "username": "marta", "displayName": "Marta Riva"],
                 "body": "Adesso ci si cammina volentieri.", "createdAt": fa(20), "likeCount": 2],
            ]]
        case "/api/v1/admin/invites":
            corpo = ["code": "prova", "joinUrl": "https://esempio.invalid/entra", "qr": "estia://invito?prova=1"]
        default:
            throw ErroreCasa.risposta(stato: 404, codice: nil)
        }
        return RispostaCasa(stato: 200, intestazioni: [:], corpo: try JSONSerialization.data(withJSONObject: corpo))
    }

    private static func foto(_ percorso: String) -> Data {
        let lato = CGSize(width: 1200, height: 880)
        let formato = UIGraphicsImageRendererFormat()
        formato.scale = 1
        return UIGraphicsImageRenderer(size: lato, format: formato).jpegData(withCompressionQuality: 0.8) { ctx in
            // Un colore per foto, sempre lo stesso.
            let colori: [UInt32] = [0xA35A3C, 0x8DA6A0, 0x5C7A94, 0xC29A4B, 0x6F8256]
            let somma = percorso.unicodeScalars.reduce(0) { $0 + Int($1.value) }
            UIColor(esadecimale: colori[somma % colori.count]).setFill()
            ctx.fill(CGRect(origin: .zero, size: lato))
            UIColor(white: 1, alpha: 0.22).setFill()
            for i in 0..<7 {
                ctx.cgContext.fillEllipse(in: CGRect(x: CGFloat(i) * 190 - 60, y: 520 - CGFloat(i % 3) * 120, width: 260, height: 260))
            }
        }
    }

    /// Le schermate che stanno su una scheda; le altre sono pagine.
    private static let schede: Set<String> = [
        "home", "rete", "messaggi", "conversazione", "notifiche", "profilo", "profilo-rete", "profilo-foto", "scrivi", "scrivi-rete",
    ]
    static var ePagina: Bool { schermata.map { !schede.contains($0) } ?? false }

    /// Le pagine prima di entrare (`-schermata ingresso-…`).
    static var fase: Casa.Fase {
        switch schermata {
        case "ingresso-attesa", "ingresso-numero", "ingresso-senza": return .inAttesa
        default: return schermata?.hasPrefix("ingresso") == true ? .ingresso : .dentro
        }
    }

    static var accesso: EsitoAccesso? {
        guard schermata == "ingresso-numero" || schermata == "ingresso-senza" else { return nil }
        return EsitoAccesso(ammesso: false, numero: 47, dispositivi: ["iPad di Sara"], recupero: true)
    }

    static var passi: [PassoIngresso] {
        switch schermata {
        case "ingresso-invito": return [.invito]
        case "ingresso-nome": return [.invito, .nome]
        case "ingresso-password": return [.invito, .nome, .password]
        case "ingresso-presentati": return [.invito, .nome, .password, .presentati]
        case "ingresso-rientra": return [.rientra]
        case "ingresso-credenziali": return [.rientra, .credenziali]
        default: return []
        }
    }

    static func apri(_ percorso: inout NavigationPath) {
        switch schermata {
        case "casa": percorso.append(PaginaEstia.casa)
        case "vicina": percorso.append(PaginaEstia.vicina(CasaVicina(chiave: "officina-stadera", nome: "Officina Stadera")))
        case "spenta": percorso.append(PaginaEstia.vicina(CasaVicina(chiave: "casa-lume", nome: "Casa Lume")))
        case "vicine": percorso.append(PaginaEstia.caseVicine)
        case "impostazioni", "impostazioni-giu": percorso.append(PaginaEstia.impostazioni)
        case "invito": percorso.append(PaginaEstia.invito)
        case "cerca": percorso.append(PaginaEstia.cerca)
        case "persona": percorso.append(RiferimentoPersona(username: "bruno", instanceKey: "officina-stadera"))
        case "vicino": percorso.append(RiferimentoPersona(username: "marta", instanceKey: nil))
        case "post", "post-risposta", "post-foto":
            let quale = schermata == "post-foto" ? inRete[1] : inCasa[0]
            if let dati = try? JSONSerialization.data(withJSONObject: quale),
               let post = try? JSONDecoder().decode(Post.self, from: dati) {
                var aperto = PostAperto(post: post)
                if schermata == "post-risposta",
                   let letta = try? risposta("GET", "/api/v1/posts/p1/comments"),
                   let elenco = try? JSONDecoder().decode(ElencoCommenti.self, from: letta.corpo) {
                    aperto.fuoco = "c2"
                    aperto.commenti = elenco.comments
                }
                percorso.append(aperto)
            }
        default: break
        }
    }
}

/// Le conversazioni finte. Il nucleo qui non c'è: l'elenco e la conversazione
/// le leggono da qui invece che da `Sessioni`.
extension Demo {
    static let io = Io(
        id: "io", username: "mattia", casa: "via-padova-12", dispositivo: "d1", approvato: true, codice: "12345678"
    )
    static let marta = Destinatario(username: "marta", casa: nil, nome: "Marta Riva")

    private static func membro(_ utente: String, _ nome: String, casa: String = "via-padova-12") -> Persona {
        Persona(id: utente == "mattia" ? "io" : utente, username: utente, nome: nome, casa: casa, ruolo: nil)
    }

    private static func messaggio(_ id: String, _ testo: String, di utente: String, casa: String = "via-padova-12", ore: Double) -> Messaggio {
        Messaggio(
            id: id, creatoIl: fa(ore), mittente: "\(utente)@\(casa)", mio: utente == "mattia",
            stato: .letto, testo: testo, attestato: true, risponde: nil, evento: nil
        )
    }

    private static func conversazione(
        _ id: String, _ altri: [Persona], nome: String? = nil, nonLetti: UInt32 = 0, ultimo: Messaggio
    ) -> Conversazione {
        Conversazione(
            id: id, gruppo: nome != nil, nome: nome, membri: [membro("mattia", "Mattia")] + altri, nonLetti: nonLetti,
            creataIl: fa(24 * 30), ultimoMessaggioIl: ultimo.creatoIl, ordinataQui: true, congelata: false,
            lettaFinoA: ultimo.mio ? ultimo.creatoIl : nil, ultimo: ultimo
        )
    }

    static let conversazioni: [Conversazione] = [
        conversazione("marta", [membro("marta", "Marta Riva")], nonLetti: 2, ultimo: messaggi("marta").last!),
        conversazione(
            "cortile", [membro("nadia", "Nadia Haddad"), membro("giulio", "Giulio Ferri")], nome: "Festa in cortile",
            ultimo: messaggio("g1", "Le sedie le porto io.", di: "giulio", ore: 3)
        ),
        conversazione(
            "bruno", [membro("bruno", "Bruno Costa", casa: "officina-stadera")],
            ultimo: messaggio("b1", "Passo giovedì a prendere il trapano.", di: "mattia", ore: 26)
        ),
    ]

    static func messaggi(_ conversazione: String) -> [Messaggio] {
        guard conversazione == "marta" else { return [] }
        return [
            messaggio("m1", "Ciao Marta, la caldaia tiene?", di: "mattia", ore: 2),
            messaggio("m2", "Per ora sì. Al terzo piano arriva tiepida.", di: "marta", ore: 1.9),
            messaggio("m3", "Allora stasera passo a vedere la pressione.", di: "mattia", ore: 1.8),
            messaggio("m4", "Perfetto, dopo le sette ci sono.", di: "marta", ore: 0.3),
            messaggio("m6", "Un post di Giulio Ferri\nestia://post?casa=via-padova-12&utente=giulio&id=p2&foto=1", di: "marta", ore: 0.25),
            messaggio("m5", "Ti lascio la chiave della cantina sotto il vaso, quello rosso vicino alle biciclette.", di: "marta", ore: 0.2),
        ]
    }
}

extension Demo {
    /// Un post di Marta, o uno di Mattia con le foto.
    static func post(foto: Bool) -> Post? {
        guard let dati = try? JSONSerialization.data(withJSONObject: foto ? inRete[1] : inCasa[0]) else { return nil }
        return try? JSONDecoder().decode(Post.self, from: dati)
    }

    /// Bruno, che ha già teso la mano.
    static var bruno: PersonaVista? {
        guard let r = try? risposta("GET", "/api/v1/remote/officina-stadera/bruno") else { return nil }
        return try? JSONDecoder().decode(PersonaVista.self, from: r.corpo)
    }
}

/// Lo schermo girato di un iPad da 11 pollici. Il simulatore non si gira da
/// riga di comando: la pagina si dispone larga e si rimpicciolisce.
struct DemoOrizzontale: ViewModifier {
    func body(content: Content) -> some View {
        if Demo.orizzontale {
            content
                .frame(width: 1210, height: 834)
                .scaleEffect(834.0 / 1210)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else {
            content
        }
    }
}

/// Una pagina sola, aperta come da una scheda.
struct DemoPagina: View {
    @Environment(\.horizontalSizeClass) private var larghezza
    @State private var percorso = NavigationPath()
    @StateObject private var sociale = Sociale()
    @StateObject private var persone = PersoneDellaCasa()
    @StateObject private var attivita = ContoNotifiche()
    @StateObject private var elenco = ElencoChat()

    var body: some View {
        HStack(spacing: 0) {
            if larghezza == .regular {
                BarraLaterale(scheda: .constant(.profilo), messaggi: 2, notifiche: 2, lente: .istanza)
            }
            pagina
        }
        .environmentObject(sociale)
        .environmentObject(persone)
        .environmentObject(attivita)
        .environmentObject(elenco)
        .onAppear { if percorso.isEmpty { Demo.apri(&percorso) } }
    }

    private var pagina: some View {
        Group {
            if Demo.schermata == "stretta", let bruno = Demo.bruno {
                SchermataStretta(chi: RiferimentoPersona(username: "bruno", instanceKey: "officina-stadera"), persona: bruno)
            } else if Demo.schermata == "trovarti" {
                NavigationStack { SchermataPresenza() }
            } else if Demo.schermata == "nuovo-messaggio" {
                NuovoMessaggio(io: Demo.io, conversazioni: Demo.conversazioni, scegli: { _ in }, nuovoGruppo: {})
            } else if Demo.schermata == "condividi", let post = Demo.post(foto: false) {
                Tema.sfondo.sheet(isPresented: .constant(true)) { FoglioCondividi(cosa: DaCondividere(post: post)) }
            } else if Demo.schermata == "visore", let post = Demo.post(foto: true) {
                VisoreImmagini(post: post, iniziale: 0, errore: nil, cuore: {}, commenta: nil)
            } else if Demo.schermata == "bozza" {
                NavigationStack {
                    BozzaConversazione(destinatario: Destinatario(username: "marta", casa: nil, nome: "Marta Riva")) { _, _ in }
                }
            } else {
                NavigationStack(path: $percorso) {
                    Tema.sfondo.destinazioniEstia()
                }
            }
        }
        // «…-giu» mostra il fondo: la pagina è più alta dello schermo, e si
        // vede dal basso.
        .frame(height: Demo.schermata?.hasSuffix("-giu") == true ? 1350 : nil)
        .frame(maxHeight: .infinity, alignment: .bottom)
    }
}
#endif
