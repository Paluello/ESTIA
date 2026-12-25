// I pezzi con cui si disegnano i post e le risposte, nella forma di Threads:
// l'avatar nella sua colonna, a destra nome, ora e testo, la linea che lega
// una risposta a ciò a cui risponde. Li usano la bacheca, i profili e il post
// aperto, così una misura cambia in un posto solo.

import Combine
import SwiftUI

/// Le misure del filo, prese da Threads (threads.com su un iPhone 15, il
/// 24/12/2026): testo 15 su righe di 21, numeri 13, foto a 6 punti l'una
/// dall'altra con gli angoli di 8. La colonna dell'avatar è di 48 punti: 36 di avatar e 12
/// di vuoto. Il testo comincia lì, e lì ricominciano foto e pulsanti.
enum Filo {
    static let margine: CGFloat = 12
    static let avatar: CGFloat = 36
    static let spazio: CGFloat = 12
    static let sopra: CGFloat = 12
    /// L'avatar sta un filo più in basso del nome, e così pare allineato.
    static let scarto: CGFloat = 4
    /// Dove comincia il testo.
    static let testo = margine + avatar + spazio
    /// Il centro della colonna dell'avatar, dove scende la linea.
    static let asse = margine + avatar / 2
    /// Le risposte dentro una risposta: un passo più a destra, avatar piccolo.
    static let avatarPiccolo: CGFloat = 28
    static let testoPiccolo = testo + avatarPiccolo + 10

    static var carattere: Font { Tema.misura(15, relativo: .subheadline) }
    static var nome: Font { Tema.misura(15, relativo: .subheadline, peso: .semibold) }
    static var conto: Font { Tema.misura(13, relativo: .footnote) }
}

/// Un post o una risposta è cambiato in una pagina: le altre che lo mostrano
/// si aggiornano senza rileggere. Il cuore messo nel post aperto si ritrova
/// già acceso tornando alla bacheca.
enum NovitaPost {
    case cambiato(Post)
    case eliminato(String)
    case commenti(post: String, [Commento])

    static let canale = PassthroughSubject<NovitaPost, Never>()
}

/// Dove porta un tocco su un post o su una risposta. Con `fuoco` la pagina si
/// apre su quella risposta: sopra ciò a cui risponde, sotto le sue risposte.
struct PostAperto: Hashable {
    let post: Post
    var fuoco: String?
    /// Le risposte già lette: la pagina si disegna subito.
    var commenti: [Commento] = []
    /// Si è toccato il fumetto: la tastiera è già pronta.
    var scrivi = false

    static func == (a: Self, b: Self) -> Bool {
        a.post.id == b.post.id && a.fuoco == b.fuoco && a.scrivi == b.scrivi
    }

    func hash(into hasher: inout Hasher) {
        hasher.combine(post.id)
        hasher.combine(fuoco)
        hasher.combine(scrivi)
    }
}

extension View {
    /// Tutta la riga apre `valore`, tranne i pulsanti che ci stanno sopra: il
    /// collegamento sta dietro, e il testo lascia passare il tocco.
    func apre(_ valore: PostAperto, etichetta: String) -> some View {
        background {
            NavigationLink(value: valore) {
                Color.clear.contentShape(Rectangle())
            }
            .buttonStyle(StileRigaFilo())
            .accessibilityLabel(etichetta)
        }
    }
}

/// La riga si scurisce appena mentre la si tocca, come le righe di iOS.
private struct StileRigaFilo: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .background(Tema.superficie2.opacity(configuration.isPressed ? 0.8 : 0))
    }
}

/// Nome, eventuale Casa, ora: una riga sola, com'è «nome › argomento 2 h».
struct IntestazioneFilo<Puntini: View>: View {
    let nome: String
    /// Dove porta il nome, se chi scrive ha un profilo che si apre da qui.
    var persona: RiferimentoPersona?
    /// Il nome dell'altra Casa, se viene da fuori.
    var casa: String?
    var autore = false
    let quando: String
    @ViewBuilder var menu: Puntini

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: 5) {
            if let persona {
                NavigationLink(value: persona) { scritta }
                    .buttonStyle(.plain)
                    .layoutPriority(1)
            } else {
                scritta
                    .allowsHitTesting(false)
                    .layoutPriority(1)
            }
            Group {
                if let casa {
                    Image(systemName: "chevron.right")
                        .font(.system(size: 10, weight: .semibold))
                        .accessibilityHidden(true)
                    Text(casa).lineLimit(1)
                }
                Text(QuandoPost.breve(quando))
                    .monospacedDigit()
                    .lineLimit(1)
                    .fixedSize()
                    .accessibilityLabel(QuandoPost.intera(quando))
                if autore {
                    Text("· \(Frasi.t("commento.autore"))").lineLimit(1)
                }
            }
            .font(Filo.carattere)
            .foregroundStyle(Tema.testoTenue)
            .allowsHitTesting(false)
            Spacer(minLength: 4)
            menu
        }
    }

    private var scritta: some View {
        Text(nome)
            .font(Filo.nome)
            .foregroundStyle(Tema.testo)
            .lineLimit(1)
            .contentShape(Rectangle())
    }
}

/// I tre puntini. Il segno è piccolo e sta in linea col nome, ma si tocca
/// largo quanto un dito.
struct PuntiniFilo<Voci: View>: View {
    let etichetta: String
    @ViewBuilder var voci: Voci

    var body: some View {
        Menu {
            voci
        } label: {
            Image(systemName: "ellipsis")
                .font(.system(size: 15, weight: .medium))
                .foregroundStyle(Tema.testoTenue)
                .frame(width: 44, height: 20, alignment: .trailing)
                .contentShape(Rectangle().inset(by: -12))
        }
        .accessibilityLabel(etichetta)
    }
}

/// Un pulsante sotto il post: il segno, e il numero solo se c'è.
struct SegnoAzione: View {
    /// Il fumetto tondo, con la punta a destra come in Threads: quello di
    /// sistema l'ha a sinistra, e si specchia.
    static let fumetto = "message"

    let simbolo: String
    var acceso = false
    let conto: Int
    var colore: Color = Tema.testo
    var lato: CGFloat = 18

    var body: some View {
        HStack(spacing: 5) {
            Image(systemName: simbolo)
                .font(.system(size: lato))
                .scaleEffect(x: simbolo == Self.fumetto ? -1 : 1)
                .foregroundStyle(acceso ? Tema.cuore : colore)
                .contentTransition(.symbolEffect(.replace))
                .symbolEffect(.bounce, value: acceso)
            if conto > 0 {
                Text("\(conto)")
                    .font(Filo.conto)
                    .monospacedDigit()
                    .contentTransition(.numericText())
                    .foregroundStyle(acceso ? Tema.cuore : colore)
            }
        }
        .padding(.horizontal, 8)
        .frame(minWidth: 44, minHeight: 40, alignment: .leading)
        .contentShape(Rectangle())
    }
}

/// La linea che scende dall'avatar fino in fondo alla riga: ciò che viene
/// dopo risponde a questo.
struct LineaFilo: View {
    var body: some View {
        Capsule()
            .fill(Tema.bordo)
            .frame(width: 2)
            .padding(.top, Filo.sopra + Filo.scarto + Filo.avatar + 6)
            .padding(.leading, Filo.asse - 1)
            .accessibilityHidden(true)
    }
}

/// Il gomito che dalla linea entra in una risposta rientrata, e la linea che
/// prosegue se sotto ce n'è un'altra.
struct GomitoFilo: Shape {
    /// Quanto è in basso il centro di ciò a cui arriva.
    var arrivo: CGFloat
    var continua: Bool

    func path(in rect: CGRect) -> Path {
        let x = Filo.asse
        let raggio: CGFloat = 12
        var p = Path()
        p.move(to: CGPoint(x: x, y: 0))
        p.addLine(to: CGPoint(x: x, y: arrivo - raggio))
        p.addQuadCurve(to: CGPoint(x: x + raggio, y: arrivo), control: CGPoint(x: x, y: arrivo))
        p.addLine(to: CGPoint(x: Filo.testo - 5, y: arrivo))
        if continua {
            p.move(to: CGPoint(x: x, y: arrivo - raggio))
            p.addLine(to: CGPoint(x: x, y: rect.maxY))
        }
        return p
    }
}

/// I collegamenti scritti in un testo, che si possono toccare. Solo http e
/// https: un altro schema aprirebbe un'altra app senza dirlo.
enum Collegamenti {
    private static let cerca = try? NSDataDetector(types: NSTextCheckingResult.CheckingType.link.rawValue)

    static func vivi(_ testo: String) -> AttributedString {
        var ricco = AttributedString(testo)
        guard let cerca else { return ricco }
        for trovato in cerca.matches(in: testo, range: NSRange(testo.startIndex..., in: testo)) {
            guard let url = trovato.url, url.scheme == "https" || url.scheme == "http",
                  let dove = Range(trovato.range, in: testo),
                  let da = AttributedString.Index(dove.lowerBound, within: ricco),
                  let a = AttributedString.Index(dove.upperBound, within: ricco)
            else { continue }
            ricco[da..<a].link = url
        }
        return ricco
    }
}
