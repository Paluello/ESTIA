// Ciò che l'elenco, la conversazione e i gruppi usano insieme: i nomi da
// mostrare, le ore dette come le dice un telefono, l'avatar, il vetro.

import SwiftUI

/// Il nome da mostrare: quello del gruppo, oppure l'altra persona.
func nomeConversazione(_ conversazione: Conversazione, io: Io?) -> String {
    if let nome = conversazione.nome, !nome.isEmpty { return nome }
    let altri = conversazione.membri.filter { $0.id != io?.id }
    if altri.isEmpty { return Frasi.t("messaggi.te_stesso") }
    return altri.map(nomeDellaPersona).joined(separator: ", ")
}

/// L'altra persona di una conversazione a due.
func altroMembro(_ conversazione: Conversazione, io: Io?) -> Persona? {
    guard !conversazione.gruppo else { return nil }
    return conversazione.membri.first { $0.id != io?.id }
}

/// La chiave del colore di una persona: il nome utente per chi abita la tua
/// Casa, come nel resto dell'app; `nome@casa` per chi abita altrove, così due
/// persone con lo stesso nome in due Case non hanno lo stesso colore.
func chiaveColore(username: String, casa: String?, io: Io?) -> String {
    guard let casa, !casa.isEmpty, casa != io?.casa else { return username }
    return "\(username)@\(casa)"
}

/// La stessa chiave, da come MLS nomina chi scrive (`username@casa`).
func chiaveColore(membro: String, io: Io?) -> String {
    let parti = membro.split(separator: "@", maxSplits: 1).map(String.init)
    return chiaveColore(username: parti.first ?? membro, casa: parti.count > 1 ? parti[1] : nil, io: io)
}

/// Chi ha scritto (`username@casa`), col nome che la conversazione conosce.
func nomeDelMittente(_ membro: String?, in conversazione: Conversazione) -> String {
    guard let membro else { return Frasi.t("messaggi.interlocutore") }
    let persona = conversazione.membri.first { "\($0.username)@\($0.casa)" == membro }
    if let nome = persona?.nome, !nome.isEmpty { return nome }
    return persona?.username ?? membro
}

/// Che cosa dice un messaggio in una riga: il testo, o lo stato per cui non
/// si legge, o ciò che è successo al gruppo.
func testoBreve(_ m: Messaggio, in conversazione: Conversazione, io: Io?) -> String {
    if let evento = m.evento {
        return testoEvento(evento, di: m, in: conversazione)
    }
    switch m.stato {
    case .letto: return PostCondiviso.inBreve(m.testo ?? "")
    case .nonSiApre: return Frasi.t("messaggi.non_si_apre.titolo")
    case .nonDisponibile: return Frasi.t("messaggi.non_disponibile.titolo")
    }
}

/// Ciò che è successo a un gruppo, raccontato da chi l'ha fatto.
func testoEvento(_ evento: Evento, di m: Messaggio, in conversazione: Conversazione) -> String {
    let di = nomeDelMittente(evento.chi, in: conversazione)
    let chi = m.mio ? Frasi.t("messaggi.tu") : nomeDelMittente(m.mittente, in: conversazione)
    switch evento.tipo {
    case .uscita: return Frasi.t("gruppi.evento.uscita", ["nome": di])
    case .ingresso: return Frasi.t("gruppi.evento.ingresso", ["chi": chi, "nome": di])
    case .rimozione: return Frasi.t("gruppi.evento.rimozione", ["chi": chi, "nome": di])
    }
}

/// `nome` o `nome@chiave-della-casa`, com'è scritto, nella forma che la Casa
/// vuole. `nil` se non c'è un nome.
func personaDaInvitare(_ testo: String) -> PersonaDaInvitare? {
    let pulito = testo
        .trimmingCharacters(in: .whitespacesAndNewlines)
        .trimmingCharacters(in: CharacterSet(charactersIn: "@"))
    let parti = pulito.split(separator: "@", maxSplits: 1).map(String.init)
    guard let username = parti.first, !username.isEmpty else { return nil }
    return PersonaDaInvitare(username: username, casa: parti.count > 1 ? parti[1] : nil)
}

/// Che cosa dire quando una conversazione non parte: la frase del codice con
/// cui la Casa ha detto di no, se la tabella la conosce, altrimenti la frase
/// generica con sotto il motivo vero, per poterlo riferire.
func spiegaErroreChat(_ errore: Error) -> String {
    if let codice = codiceDellaCasa(errore) {
        let chiave = "errori." + codice
        if Frasi.esiste(chiave) { return Frasi.t(chiave) }
    }
    return Frasi.t("messaggi.errore_avvio") + "\n" + String(describing: errore)
}

/// Il codice con cui la Casa ha detto di no (`no_device_available`, …), se è
/// stata lei: il nucleo lo passa come `casa <stato>: <codice>`.
func codiceDellaCasa(_ errore: Error) -> String? {
    guard let errore = errore as? ErroreNucleo, case let .Casa(message) = errore,
          let due = message.range(of: ": ")
    else { return nil }
    return String(message[due.upperBound...])
}

/// Vetro di sistema su iOS 26, materiale sottile prima.
struct Vetro<Forma: Shape>: ViewModifier {
    let forma: Forma

    func body(content: Content) -> some View {
        if #available(iOS 26, *) {
            content.glassEffect(.regular, in: forma)
        } else {
            content.background(.thinMaterial, in: forma)
        }
    }
}

/// Sotto la barra in alto i messaggi si fermano su un fondo pieno: nome e @
/// sono testo senza vetro, e con la sfumatura di iOS 26 si leggono insieme a
/// ciò che ci passa dietro.
struct BordoNettoInAlto: ViewModifier {
    func body(content: Content) -> some View {
        if #available(iOS 26, *) {
            content.scrollEdgeEffectStyle(.hard, for: .top)
        } else {
            content
        }
    }
}

/// Le ore come le dice un telefono, nella lingua dell'app.
enum Quando {
    /// La lingua delle frasi, con le abitudini del telefono se coincidono.
    static let luogo: Locale = {
        let corrente = Locale.current
        if corrente.language.languageCode?.identifier == Frasi.lingua { return corrente }
        return Locale(identifier: Frasi.lingua)
    }()

    private static let conFrazioni: ISO8601DateFormatter = {
        let f = ISO8601DateFormatter()
        f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return f
    }()

    private static let senzaFrazioni = ISO8601DateFormatter()

    /// L'ora di un messaggio, `2026-11-28T10:00:00.000Z`. I formattatori si
    /// tengono: una cronologia ne chiede centinaia.
    static func data(_ iso: String) -> Date? {
        conFrazioni.date(from: iso) ?? senzaFrazioni.date(from: iso)
    }

    /// Adesso, nella stessa forma delle ore che arrivano dal nucleo: si
    /// confrontano come stringhe.
    static func adesso() -> String {
        conFrazioni.string(from: .now)
    }

    /// `10:05`.
    static func ora(_ data: Date) -> String {
        data.formatted(.dateTime.hour().minute().locale(luogo))
    }

    /// Per l'elenco: l'ora oggi, «Ieri», il giorno della settimana entro una
    /// settimana, la data breve prima.
    static func breve(_ data: Date) -> String {
        let calendario = Calendar.current
        if calendario.isDateInToday(data) { return ora(data) }
        if calendario.isDateInYesterday(data) { return Frasi.t("app_chat.ieri") }
        let giorni = calendario.dateComponents(
            [.day], from: calendario.startOfDay(for: data), to: calendario.startOfDay(for: .now)
        ).day ?? 0
        if giorni < 7 { return data.formatted(.dateTime.weekday(.abbreviated).locale(luogo)) }
        return data.formatted(.dateTime.day().month(.twoDigits).year(.twoDigits).locale(luogo))
    }

    /// Per il separatore fra i giorni: «Oggi», «Ieri», oppure la data intera.
    static func giorno(_ data: Date) -> String {
        let calendario = Calendar.current
        if calendario.isDateInToday(data) { return Frasi.t("app_chat.oggi") }
        if calendario.isDateInYesterday(data) { return Frasi.t("app_chat.ieri") }
        if calendario.isDate(data, equalTo: .now, toGranularity: .year) {
            return data.formatted(.dateTime.weekday(.wide).day().month(.wide).locale(luogo))
        }
        return data.formatted(.dateTime.day().month(.wide).year().locale(luogo))
    }
}

/// Le iniziali nel cerchio, con il colore d'avatar scelto dalla chiave (gli
/// stessi sei di `Iniziale`). Besley solo da 17 punti in su: sotto, Atkinson.
struct Avatar: View {
    let nome: String
    let chiave: String
    var lato: CGFloat = 40
    /// La foto del profilo (ADR 0055): sopra le iniziali, quando arriva.
    var foto: String? = nil

    private var iniziali: String {
        let parole = nome.split(whereSeparator: { $0 == " " || $0 == "," || $0 == "@" })
        let lettere = parole.prefix(2).compactMap(\.first).map(String.init)
        return lettere.joined().uppercased()
    }

    private var carattere: Font {
        lato >= 44
            ? Tema.titolo(lato * 0.38, relativo: .title3)
            : Tema.corpo(lato >= 34 ? .callout : .caption, peso: .semibold)
    }

    var body: some View {
        let coppia = Iniziale.colori[Iniziale.indice(chiave)]
        Text(iniziali.isEmpty ? "·" : iniziali)
            .font(carattere)
            .lineLimit(1)
            .minimumScaleFactor(0.5)
            .foregroundStyle(coppia.1)
            .frame(width: lato, height: lato)
            .background(coppia.0, in: Circle())
            .overlay {
                if let foto { FotoAvatar(id: foto, lato: lato) }
            }
            .accessibilityHidden(true)
    }
}

/// Il pulsante tondo d'invio: vetro di sistema tinto d'ocra su iOS 26,
/// altrimenti pieno.
struct PulsanteTondo: ViewModifier {
    func body(content: Content) -> some View {
        if #available(iOS 26, *) {
            content
                .buttonStyle(.glassProminent)
                .buttonBorderShape(.circle)
                .tint(Tema.testo)
                .foregroundStyle(Tema.sfondo)
        } else {
            content
                .buttonStyle(.borderedProminent)
                .buttonBorderShape(.circle)
                .tint(Tema.testo)
                .foregroundStyle(Tema.sfondo)
        }
    }
}

/// Il nome della Casa di chi abita altrove, piccolo accanto al suo nome: due
/// persone con lo stesso nome in due Case non si confondono.
struct TargaCasa: View {
    let nome: String

    var body: some View {
        Text(nome)
            .font(Tema.corpo(.caption2, peso: .semibold))
            .foregroundStyle(Tema.testoTenue)
            .lineLimit(1)
            .padding(.horizontal, 6)
            .padding(.vertical, 1)
            .background(Tema.superficie2, in: Capsule())
            .overlay(Capsule().stroke(Tema.bordo, lineWidth: 0.5))
            .accessibilityLabel(Frasi.t("app_chat.di_casa", ["casa": nome]))
    }
}
