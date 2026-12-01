// Ciò che la Casa racconta della parte sociale: post, immagini, commenti,
// persone, follow. Gli stessi campi di `packages/contracts`, con i nomi di là
// nelle chiavi JSON. Dove un campo è recente si decodifica con un default,
// perché una Casa un po' più vecchia non svuoti la bacheca.
//
// I nomi non toccano quelli che il nucleo già occupa (`Persona`, `Pagina`,
// `Messaggio`, …): qui sono `PersonaVista`, `PaginaBacheca`, `Commento`.

import Foundation

/// La lente con cui si guarda ESTIA (`apps/web/src/modo.ts`): la **Casa**,
/// che non esce di casa, o la **Rete**, che raggiunge chi segui sulle altre
/// istanze. Il default è la Casa: niente esce per omissione (ADR 0018).
enum Lente: String, CaseIterable, Identifiable {
    case istanza
    case rete

    var id: String { rawValue }

    /// Il feed che la Casa conosce per questa lente.
    var feed: String { self == .istanza ? "locale" : "seguiti" }
    /// Dove va un post scritto da dentro questa lente (`scopeDelFeed`).
    var scope: String { self == .istanza ? "local" : "followers" }
    /// Dove si cerca (`SearchScope`).
    var ambito: String { self == .istanza ? "istanza" : "rete" }

    var nome: String { self == .istanza ? Frasi.t("modo.istanza") : Frasi.t("modo.rete") }
    var icona: String { self == .istanza ? "house" : "globe" }

    /// La chiave con cui la lente si ricorda fra un'apertura e l'altra.
    static let chiave = "estia.modo"
}

struct IstanzaPubblica: Decodable, Equatable {
    let name: String?
    let description: String?
    /// La chiave pubblica della Casa: da qui viene la piastrella.
    let publicKey: String?
    let memberCount: Int
}

/// Chi abita la Casa, con il ruolo (`GET /api/v1/casa/persone`).
struct PersonaDiCasa: Decodable, Identifiable, Equatable {
    let username: String
    let displayName: String
    let role: String
    let avatarId: String?
    var id: String { username }
    var amministra: Bool { role == "instance_admin" }
    var modera: Bool { role == "instance_moderator" }
}

struct PersoneDiCasa: Decodable {
    let persone: [PersonaDiCasa]
}

/// Chi ha aperto un invito e chiede di entrare (`JoinRequestView`): entra
/// solo quando chi amministra dice di sì.
struct RichiestaIngresso: Decodable, Identifiable, Equatable {
    let id: String
    let username: String
    let displayName: String
    let message: String
    let createdAt: String
}

struct RichiesteIngresso: Decodable {
    let requests: [RichiestaIngresso]
}

/// Un invito appena creato: il link da mandare e, a rete accesa, il testo
/// del QR per l'app.
struct InvitoCreato: Decodable {
    let code: String
    let joinUrl: String
    let qr: String?

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        code = try c.decode(String.self, forKey: .code)
        joinUrl = try c.decode(String.self, forKey: .joinUrl)
        qr = try? c.decodeIfPresent(String.self, forKey: .qr)
    }

    private enum CodingKeys: String, CodingKey { case code, joinUrl, qr }
}

struct NuovoInvito: Encodable {
    let maxUses: Int
    let expiresInHours: Int
}

/// Una voce dell'attività (`NotificaView`).
struct Notifica: Decodable, Identifiable, Equatable {
    struct Attore: Decodable, Equatable {
        let username: String
        let displayName: String
        /// La Casa di chi agisce, se non è questa.
        let istanza: CasaMancante?
    }

    struct Oggetto: Decodable, Equatable {
        let postId: String
        let commentId: String?
        let anteprima: String
        let risposta: String?
    }

    let id: String
    let tipo: String
    let quando: String
    let attori: [Attore]
    let altri: Int
    let oggetto: Oggetto?
    let followerId: String?
    let nuova: Bool
}

struct PaginaNotifiche: Decodable {
    let notifiche: [Notifica]
    let nuove: Int
    let altrove: Int
    let nextCursor: String?
}

struct NotificheNuove: Decodable {
    let nuove: Int
    let istanza: Int
    let rete: Int
}

struct NotificheViste: Encodable {
    let lente: String
}

struct Autore: Decodable, Equatable, Hashable {
    let id: String
    let username: String
    let displayName: String
    /// La foto del profilo (ADR 0055), se c'è.
    let avatarId: String?
}

/// Un'immagine come la bacheca la mostra: le misure servono a riservarle lo
/// spazio prima che arrivi, così la bacheca non salta.
struct ImmaginePost: Decodable, Equatable, Hashable, Identifiable {
    let id: String
    let width: Int
    let height: Int
    let thumbWidth: Int
    let thumbHeight: Int
    let altText: String

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        width = max(1, try c.decodeIfPresent(Int.self, forKey: .width) ?? 1)
        height = max(1, try c.decodeIfPresent(Int.self, forKey: .height) ?? 1)
        thumbWidth = max(1, try c.decodeIfPresent(Int.self, forKey: .thumbWidth) ?? width)
        thumbHeight = max(1, try c.decodeIfPresent(Int.self, forKey: .thumbHeight) ?? height)
        altText = try c.decodeIfPresent(String.self, forKey: .altText) ?? ""
    }

    private enum CodingKeys: String, CodingKey {
        case id, width, height, thumbWidth, thumbHeight, altText
    }

    /// Larghezza su altezza.
    var proporzione: CGFloat { CGFloat(width) / CGFloat(height) }
}

/// Un post che arriva da un'altra Casa ([ADR 0023]).
struct OrigineRemota: Decodable, Equatable, Hashable {
    let instanceKey: String
    let istanza: String
    let immagini: Int
    let cuoriDisponibili: Bool

    /// Il nome che quella Casa si dà, o l'inizio della sua chiave.
    var nome: String { istanza.isEmpty ? "\(instanceKey.prefix(10))…" : istanza }
}

/// Dove stanno i byte di un'immagine, e con quale strada si chiedono.
struct SorgenteImmagine: Hashable {
    let id: String
    /// L'istanza e la persona, se il post è di un'altra Casa: allora i byte
    /// passano dal proxy `/api/v1/remote/…/media/…`.
    let remota: (instanceKey: String, username: String)?

    static func == (a: Self, b: Self) -> Bool {
        a.id == b.id && a.remota?.instanceKey == b.remota?.instanceKey && a.remota?.username == b.remota?.username
    }

    func hash(into hasher: inout Hasher) {
        hasher.combine(id)
        hasher.combine(remota?.instanceKey)
        hasher.combine(remota?.username)
    }

    func percorso(miniatura: Bool) -> String {
        let coda = miniatura ? "/thumb" : ""
        if let remota {
            return "/api/v1/remote/\(Percorso.pezzo(remota.instanceKey))/\(Percorso.pezzo(remota.username))/media/\(Percorso.pezzo(id))\(coda)"
        }
        return "/api/v1/media/\(Percorso.pezzo(id))\(coda)"
    }
}

struct Post: Decodable, Identifiable, Equatable {
    let id: String
    let author: Autore
    let body: String
    let scope: String
    let createdAt: String
    let editedAt: String?
    let hidden: Bool
    var likeCount: Int
    var liked: Bool
    var commentCount: Int
    let canDelete: Bool
    let canModerate: Bool
    let images: [ImmaginePost]
    let remoto: OrigineRemota?

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        author = try c.decode(Autore.self, forKey: .author)
        body = try c.decodeIfPresent(String.self, forKey: .body) ?? ""
        scope = try c.decodeIfPresent(String.self, forKey: .scope) ?? "local"
        createdAt = try c.decode(String.self, forKey: .createdAt)
        editedAt = try c.decodeIfPresent(String.self, forKey: .editedAt)
        hidden = try c.decodeIfPresent(Bool.self, forKey: .hidden) ?? false
        likeCount = try c.decodeIfPresent(Int.self, forKey: .likeCount) ?? 0
        liked = try c.decodeIfPresent(Bool.self, forKey: .liked) ?? false
        commentCount = try c.decodeIfPresent(Int.self, forKey: .commentCount) ?? 0
        canDelete = try c.decodeIfPresent(Bool.self, forKey: .canDelete) ?? false
        canModerate = try c.decodeIfPresent(Bool.self, forKey: .canModerate) ?? false
        images = try c.decodeIfPresent([ImmaginePost].self, forKey: .images) ?? []
        remoto = try c.decodeIfPresent(OrigineRemota.self, forKey: .remoto)
    }

    private enum CodingKeys: String, CodingKey {
        case id, author, body, scope, createdAt, editedAt, hidden, likeCount, liked
        case commentCount, canDelete, canModerate, images, remoto
    }

    func sorgente(_ immagine: ImmaginePost) -> SorgenteImmagine {
        SorgenteImmagine(
            id: immagine.id,
            remota: remoto.map { (instanceKey: $0.instanceKey, username: author.username) }
        )
    }

    /// Il cuore si disegna solo se arriva davvero: sempre in casa, fuori solo
    /// se quella Casa sa riceverlo ([ADR 0025] §1).
    var cuorePossibile: Bool { remoto == nil || remoto?.cuoriDisponibili == true }

    /// La radice dei percorsi del post: in casa, o attraverso il proxy.
    var percorsoBase: String {
        if let remoto {
            return "/api/v1/remote/\(Percorso.pezzo(remoto.instanceKey))/\(Percorso.pezzo(author.username))/posts/\(Percorso.pezzo(id))"
        }
        return "/api/v1/posts/\(Percorso.pezzo(id))"
    }

    var percorsoCuore: String {
        remoto == nil ? "\(percorsoBase)/like" : "\(percorsoBase)/cuore"
    }

    var persona: RiferimentoPersona {
        RiferimentoPersona(username: author.username, instanceKey: remoto?.instanceKey)
    }
}

/// Un post si apre in una pagina sua: è anche un valore della navigazione.
/// Due post sono lo stesso post se hanno lo stesso id.
extension Post: Hashable {
    func hash(into hasher: inout Hasher) {
        hasher.combine(id)
        hasher.combine(remoto?.instanceKey)
    }
}

struct CasaMancante: Decodable, Equatable {
    let instanceKey: String
    let istanza: String

    var nome: String {
        istanza.isEmpty ? Frasi.t("feed.casa.chiave", ["chiave": String(instanceKey.prefix(12))]) : istanza
    }
}

struct PaginaBacheca: Decodable {
    let posts: [Post]
    let nextCursor: String?
    let mancanti: [CasaMancante]?
}

struct FontiBacheca: Decodable {
    struct Remota: Decodable {
        let instanceKey: String
        let istanza: String
        let count: Int
    }

    let remotes: [Remota]
}

struct EsitoCuore: Decodable {
    let likeCount: Int
    let liked: Bool
}

struct Commento: Decodable, Identifiable, Equatable {
    let id: String
    let parentId: String?
    let author: Autore
    let body: String
    let createdAt: String
    let editedAt: String?
    let hidden: Bool
    let deleted: Bool
    var likeCount: Int
    var liked: Bool
    let canDelete: Bool
    let canModerate: Bool

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        parentId = try c.decodeIfPresent(String.self, forKey: .parentId)
        author = try c.decode(Autore.self, forKey: .author)
        body = try c.decodeIfPresent(String.self, forKey: .body) ?? ""
        createdAt = try c.decode(String.self, forKey: .createdAt)
        editedAt = try c.decodeIfPresent(String.self, forKey: .editedAt)
        hidden = try c.decodeIfPresent(Bool.self, forKey: .hidden) ?? false
        deleted = try c.decodeIfPresent(Bool.self, forKey: .deleted) ?? false
        likeCount = try c.decodeIfPresent(Int.self, forKey: .likeCount) ?? 0
        liked = try c.decodeIfPresent(Bool.self, forKey: .liked) ?? false
        canDelete = try c.decodeIfPresent(Bool.self, forKey: .canDelete) ?? false
        canModerate = try c.decodeIfPresent(Bool.self, forKey: .canModerate) ?? false
    }

    private enum CodingKeys: String, CodingKey {
        case id, parentId, author, body, createdAt, editedAt, hidden, deleted
        case likeCount, liked, canDelete, canModerate
    }
}

struct ElencoCommenti: Decodable {
    let comments: [Commento]
}

struct NuovoCommento: Encodable {
    let body: String
    let parentId: String?
}

struct MediaCaricato: Decodable {
    let id: String
    let width: Int
    let height: Int
}

struct NuovoPost: Encodable {
    struct Media: Encodable {
        let id: String
        let altText: String?
    }

    let body: String
    let scope: String
    let media: [Media]?
}

struct Nascosto: Encodable {
    let hidden: Bool
}

/// Fin dove arriva il profilo (ADR 0018): fuori da EstiaNet, oppure dentro,
/// privato o pubblico.
enum Presenza: String, Codable {
    case nonPresente = "non_presente"
    case presentePrivato = "presente_privato"
    case presentePubblico = "presente_pubblico"

    var inEstiaNet: Bool { self != .nonPresente }

    var breve: String {
        switch self {
        case .nonPresente: Frasi.t("presenza.breve.non_presente")
        case .presentePrivato: Frasi.t("presenza.breve.presente_privato")
        case .presentePubblico: Frasi.t("presenza.breve.presente_pubblico")
        }
    }
}

/// Il proprio profilo, con le scelte (`ProfileView`). È anche la forma dei
/// risultati di casa di una ricerca.
struct MioProfilo: Decodable, Equatable {
    let username: String
    let displayName: String
    let bio: String
    let presence: Presenza
    let openFollows: Bool
    var avatarId: String?

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        username = try c.decode(String.self, forKey: .username)
        displayName = try c.decodeIfPresent(String.self, forKey: .displayName) ?? username
        bio = try c.decodeIfPresent(String.self, forKey: .bio) ?? ""
        presence = (try? c.decode(Presenza.self, forKey: .presence)) ?? .nonPresente
        openFollows = try c.decodeIfPresent(Bool.self, forKey: .openFollows) ?? false
        avatarId = try c.decodeIfPresent(String.self, forKey: .avatarId)
    }

    private enum CodingKeys: String, CodingKey {
        case username, displayName, bio, presence, openFollows, avatarId
    }
}

/// La foto del profilo: un'immagine appena caricata (`PUT /api/v1/profile/avatar`).
struct CambioAvatar: Encodable {
    let mediaId: String
}

struct AvatarMesso: Decodable {
    let avatarId: String
}

struct CambioProfilo: Encodable {
    let bio: String
    let presence: Presenza
    let openFollows: Bool
    let displayName: String?
}

enum Relazione: String, Decodable {
    case seiTu = "sei_tu"
    case nessuna
    case inAttesa = "in_attesa"
    case seguito
}

/// Una persona, come la vede chi apre il suo profilo (`PersonView`).
struct PersonaVista: Decodable, Equatable {
    struct Remoto: Decodable, Equatable {
        let instanceKey: String
        let istanza: String
    }

    let username: String
    let displayName: String
    let bio: String
    let createdAt: String
    let followerCount: Int
    let followingCount: Int
    let relazione: Relazione
    let presence: Presenza?
    let pubblico: Bool?
    let remoto: Remoto?
    let leggibile: Bool?
    /// La stretta di mano con chi guarda (ADR 0053). Assente sul proprio profilo.
    let stretta: Stretta?
    let avatarId: String?

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        username = try c.decode(String.self, forKey: .username)
        displayName = try c.decodeIfPresent(String.self, forKey: .displayName) ?? username
        bio = try c.decodeIfPresent(String.self, forKey: .bio) ?? ""
        createdAt = try c.decodeIfPresent(String.self, forKey: .createdAt) ?? ""
        followerCount = try c.decodeIfPresent(Int.self, forKey: .followerCount) ?? 0
        followingCount = try c.decodeIfPresent(Int.self, forKey: .followingCount) ?? 0
        relazione = (try? c.decode(Relazione.self, forKey: .relazione)) ?? .nessuna
        presence = try? c.decodeIfPresent(Presenza.self, forKey: .presence)
        pubblico = try c.decodeIfPresent(Bool.self, forKey: .pubblico)
        remoto = try c.decodeIfPresent(Remoto.self, forKey: .remoto)
        leggibile = try c.decodeIfPresent(Bool.self, forKey: .leggibile)
        stretta = try? c.decodeIfPresent(Stretta.self, forKey: .stretta)
        avatarId = try c.decodeIfPresent(String.self, forKey: .avatarId)
    }

    private enum CodingKeys: String, CodingKey {
        case username, displayName, bio, createdAt, followerCount, followingCount
        case relazione, presence, pubblico, remoto, leggibile, stretta, avatarId
    }
}

/// La stretta di mano (`StrettaView`, ADR 0053): `nessuna`, `possibile` (vi
/// seguite, o abitate la stessa Casa), `tesa` (l'hai tesa tu), `ricevuta`
/// (l'ha tesa l'altra persona), `stretta`. `base` vuol dire stessa Casa: la
/// mano è già stretta.
struct Stretta: Decodable, Equatable {
    let stato: String
    let base: Bool
    let il: String?

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        stato = try c.decodeIfPresent(String.self, forKey: .stato) ?? "nessuna"
        base = try c.decodeIfPresent(Bool.self, forKey: .base) ?? false
        il = try c.decodeIfPresent(String.self, forKey: .il)
    }

    private enum CodingKeys: String, CodingKey { case stato, base, il }
}

/// Una persona con cui hai la mano stretta, fuori dalla base (`StrettaPersona`).
struct PersonaStretta: Decodable, Identifiable, Hashable {
    let username: String
    let displayName: String
    let instanceKey: String?
    let istanza: String?

    var id: String { "\(instanceKey ?? "locale")/\(username)" }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        username = try c.decode(String.self, forKey: .username)
        displayName = try c.decodeIfPresent(String.self, forKey: .displayName) ?? username
        instanceKey = try c.decodeIfPresent(String.self, forKey: .instanceKey)
        istanza = try c.decodeIfPresent(String.self, forKey: .istanza)
    }

    private enum CodingKeys: String, CodingKey { case username, displayName, instanceKey, istanza }
}

struct StretteVista: Decodable {
    let strette: [PersonaStretta]
}

/// Chi aprire: un vicino di casa (`instanceKey` nil) o una persona di
/// un'altra Casa. È anche il valore della navigazione.
struct RiferimentoPersona: Hashable {
    let username: String
    let instanceKey: String?

    /// La chiave del follow: «locale» per un vicino di casa.
    var chiaveFollow: String { instanceKey ?? "locale" }
}

extension RiferimentoPersona: Identifiable {
    var id: String { "\(chiaveFollow)/\(username)" }
}

struct TrovatoRemoto: Decodable, Identifiable {
    let username: String
    let displayName: String
    let instanceKey: String
    let tramite: String

    var id: String { "\(instanceKey)/\(username)" }
}

struct RisultatiRicerca: Decodable {
    let locali: [MioProfilo]
    let remoti: [TrovatoRemoto]
}

struct IstanzeCollegate: Decodable {
    struct Istanza: Decodable {
        let declaredName: String
    }

    let instances: [Istanza]
}

struct Follower: Decodable, Identifiable, Equatable {
    let id: String
    let username: String
    let instanceKey: String
    let state: String
}

struct Seguito: Decodable, Identifiable, Equatable {
    let id: String
    let username: String
    let instanceKey: String
    let state: String
    let leggibile: Bool

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        username = try c.decode(String.self, forKey: .username)
        instanceKey = try c.decode(String.self, forKey: .instanceKey)
        state = try c.decode(String.self, forKey: .state)
        leggibile = try c.decodeIfPresent(Bool.self, forKey: .leggibile) ?? true
    }

    private enum CodingKeys: String, CodingKey {
        case id, username, instanceKey, state, leggibile
    }
}

struct Relazioni: Decodable, Equatable {
    let followers: [Follower]
    let following: [Seguito]

    func seguito(_ chi: RiferimentoPersona) -> Seguito? {
        following.first { $0.username == chi.username && $0.instanceKey == chi.chiaveFollow }
    }
}

struct RichiestaFollow: Encodable {
    let instanceKey: String
    let username: String
}

/// I pezzi dei percorsi, codificati come la Casa li vuole: il filo accetta
/// solo ASCII stampabile, e confronta il percorso con la sua forma
/// normalizzata. Si lascia in chiaro soltanto ciò che nessuna normalizzazione
/// tocca (lettere e cifre ASCII, `-._~`).
enum Percorso {
    private static let sicuri = CharacterSet(
        charactersIn: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"
    )

    static func pezzo(_ testo: String) -> String {
        testo.addingPercentEncoding(withAllowedCharacters: sicuri) ?? ""
    }

    /// `percorso?chiave=valore&…`, nell'ordine dato.
    static func con(_ percorso: String, _ parametri: [(String, String?)]) -> String {
        let coppie = parametri.compactMap { chiave, valore in
            valore.map { "\(chiave)=\(pezzo($0))" }
        }
        return coppie.isEmpty ? percorso : "\(percorso)?\(coppie.joined(separator: "&"))"
    }
}
