// Le nuvolette di una conversazione: il testo, chi e quando, la risposta
// citata dentro, e per i propri messaggi a che punto sono (l'orologio, una
// spunta, due spunte, il punto esclamativo). Più i separatori fra i giorni,
// la riga dei non letti e ciò che succede al gruppo.

import SwiftUI
import UIKit

/// A che punto è un messaggio mio.
enum StatoInvio: Equatable {
    /// Parte adesso: non è ancora nell'archivio della propria casa.
    case inCorso
    /// È nell'archivio: una spunta.
    case inviato
    /// Qualcuno della propria casa l'ha letto: due spunte.
    case letto
    /// Non è partito: si riprova o si scarta.
    case fallito

    var etichetta: String {
        switch self {
        case .inCorso: Frasi.t("app_chat.invio")
        case .inviato: Frasi.t("app_chat.inviato")
        case .letto: Frasi.t("app_chat.letto")
        case .fallito: Frasi.t("app_chat.non_inviato")
        }
    }
}

/// L'orologio, una spunta o due. Il carattere lo dà chi la usa.
struct Spunte: View {
    let stato: StatoInvio

    var body: some View {
        Group {
            switch stato {
            case .inCorso:
                Image(systemName: "clock")
                    .foregroundStyle(Tema.testoTenue)
            case .inviato:
                Image(systemName: "checkmark")
                    .fontWeight(.semibold)
                    .foregroundStyle(Tema.testoTenue)
            case .letto:
                HStack(spacing: -5) {
                    Image(systemName: "checkmark")
                    Image(systemName: "checkmark")
                }
                .fontWeight(.semibold)
                .foregroundStyle(Tema.testoAccento)
            case .fallito:
                Image(systemName: "exclamationmark.circle.fill")
                    .foregroundStyle(Tema.pericolo)
            }
        }
        .imageScale(.small)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(stato.etichetta)
    }
}

/// Il messaggio a cui una nuvoletta risponde, come lo si mostra dentro.
struct Citazione: Equatable {
    let id: String
    /// `nil` quando il messaggio citato non è fra quelli caricati.
    let autore: String?
    let testo: String
}

/// Una nuvoletta pronta da mostrare: il messaggio, il suo stato, e dove sta
/// nel gruppo di messaggi consecutivi della stessa persona.
struct Voce: Identifiable {
    let messaggio: Messaggio
    /// Solo per i propri messaggi.
    let invio: StatoInvio?
    /// Non è ancora nell'archivio: esiste solo su questo telefono.
    let locale: Bool
    /// Il primo del gruppo: porta il nome, in un gruppo.
    let primo: Bool
    /// L'ultimo del gruppo: porta l'avatar e la coda.
    let ultimo: Bool
    let citazione: Citazione?

    var id: String { messaggio.id }
}

struct Nuvoletta: View {
    let voce: Voce
    let gruppo: Bool
    /// Chi l'ha scritto, già detto come va mostrato.
    let mittente: String
    /// La chiave del colore di chi scrive, la stessa dell'elenco.
    var chiaveColore: String? = nil
    /// Che cosa racconta, se è un evento del gruppo.
    let evento: String?
    let puoRispondere: Bool
    let puoRitirare: Bool
    /// Appena raggiunta da una citazione: si accende un momento.
    let evidenziata: Bool
    let rispondi: () -> Void
    let ritira: () -> Void
    let vaiA: (String) -> Void
    let riprova: () -> Void
    let scarta: () -> Void

    @State private var trascina: CGFloat = 0
    @State private var scattato = false

    /// Quanto si trascina verso destra perché diventi una risposta.
    private static let soglia: CGFloat = 56
    private static let lato: CGFloat = 30

    private var m: Messaggio { voce.messaggio }
    private var mio: Bool { m.mio }
    /// Il messaggio è un post condiviso: si disegna come una cartolina.
    private var condiviso: PostCondiviso? {
        m.stato == .letto ? m.testo.flatMap(PostCondiviso.init(messaggio:)) : nil
    }

    private var ora: String {
        Quando.data(m.creatoIl).map(Quando.ora) ?? ""
    }

    var body: some View {
        if let evento {
            Text(evento)
                .font(Tema.corpo(.footnote))
                .foregroundStyle(Tema.testoTenue)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 12)
                .padding(.vertical, 5)
                .modifier(Vetro(forma: RoundedRectangle(cornerRadius: 14, style: .continuous)))
                .frame(maxWidth: .infinity)
                .padding(.vertical, 6)
        } else {
            ZStack(alignment: .leading) {
                frecciaDellaRisposta
                riga
                    .offset(x: trascina)
            }
            .padding(.top, voce.primo ? 6 : 0)
            .simultaneousGesture(trascinaPerRispondere)
            .sensoryFeedback(.impact(weight: .light), trigger: scattato) { _, adesso in adesso }
        }
    }

    // MARK: la riga

    private var riga: some View {
        HStack(alignment: .bottom, spacing: 6) {
            if mio { Spacer(minLength: 52) }
            if gruppo && !mio {
                if voce.ultimo {
                    Avatar(nome: mittente, chiave: chiaveColore ?? m.mittente ?? mittente, lato: Self.lato)
                } else {
                    Color.clear.frame(width: Self.lato, height: 1)
                }
            }
            if voce.invio == .fallito {
                Menu {
                    Button(action: riprova) {
                        Label(Frasi.t("app_chat.riprova"), systemImage: "arrow.clockwise")
                    }
                    Button(role: .destructive, action: scarta) {
                        Label(Frasi.t("app_chat.scarta"), systemImage: "trash")
                    }
                } label: {
                    Image(systemName: "exclamationmark.circle.fill")
                        .font(.system(size: 22))
                        .foregroundStyle(Tema.pericolo)
                        .frame(width: 32, height: 32)
                        .contentShape(Rectangle())
                }
                .accessibilityLabel(Frasi.t("app_chat.non_inviato"))
            }
            nuvola
            if !mio { Spacer(minLength: 52) }
        }
        // Dentro una cartolina c'è un pulsante: VoiceOver deve arrivarci.
        .accessibilityElement(children: condiviso == nil ? .ignore : .contain)
        .accessibilityLabel(etichetta)
        .accessibilityActions { azioni }
    }

    private var forma: UnevenRoundedRectangle {
        let grande: CGFloat = 18
        let vicino: CGFloat = 6
        let coda: CGFloat = 4
        return mio
            ? UnevenRoundedRectangle(
                topLeadingRadius: grande,
                bottomLeadingRadius: grande,
                bottomTrailingRadius: voce.ultimo ? coda : vicino,
                topTrailingRadius: voce.primo ? grande : vicino,
                style: .continuous
            )
            : UnevenRoundedRectangle(
                topLeadingRadius: voce.primo ? grande : vicino,
                bottomLeadingRadius: voce.ultimo ? coda : vicino,
                bottomTrailingRadius: grande,
                topTrailingRadius: grande,
                style: .continuous
            )
    }

    private var nuvola: some View {
        VStack(alignment: .leading, spacing: 4) {
            if gruppo, !mio, voce.primo {
                Text(mittente)
                    .font(Tema.corpo(.caption, peso: .semibold))
                    .foregroundStyle(Iniziale.colori[Iniziale.indice(chiaveColore ?? m.mittente ?? mittente)].1)
                    .lineLimit(1)
            }
            if let citazione = voce.citazione {
                Button { vaiA(citazione.id) } label: { citato(citazione) }
                    .buttonStyle(.plain)
                    .disabled(citazione.autore == nil)
            }
            // L'ora e le spunte stanno nell'angolo in basso a destra, sopra
            // uno spazio trasparente in coda al testo: se l'ultima riga è
            // corta ci stanno accanto, altrimenti vanno sotto da sole.
            if let condiviso {
                CartolinaPost(dove: condiviso)
                    .padding(.top, 3)
                meta
                    .frame(width: CartolinaPost.larghezza, alignment: .trailing)
            } else {
                ZStack(alignment: .bottomTrailing) {
                    contenuto
                    meta
                        .offset(y: 2)
                }
            }
        }
        .padding(.horizontal, 12)
        .padding(.top, 7)
        .padding(.bottom, 6)
        .background(mio ? Tema.nuvolaMia : Tema.superficie2, in: forma)
        .overlay {
            if !mio { forma.stroke(Tema.bordo, lineWidth: 0.5) }
        }
        .overlay {
            if evidenziata { forma.fill(Tema.accento.opacity(0.25)) }
        }
        .opacity(voce.invio == .fallito ? 0.75 : 1)
        .contentShape(.contextMenuPreview, forma)
        .contextMenu { azioni }
    }

    /// Lo spazio che l'ora e le spunte occupano, scritto trasparente in coda
    /// al testo.
    private var riserva: Text {
        var spazio = "\u{2007}\u{2007}" + ora
        if !m.attestato { spazio += "\u{2007}\u{2007}\u{2007}" }
        if mio { spazio += "\u{2007}\u{2007}\u{2007}" }
        return Text(spazio).font(Tema.corpo(.caption2)).foregroundStyle(.clear)
    }

    @ViewBuilder private var contenuto: some View {
        switch m.stato {
        case .letto:
            Text("\(Text(m.testo ?? ""))\(riserva)")
                .font(Tema.corpo())
                .foregroundStyle(Tema.testo)
        case .nonSiApre:
            Text("\(Text(Frasi.t("messaggi.non_si_apre.titolo")).italic())\(riserva)")
                .font(Tema.corpo())
                .foregroundStyle(Tema.testoTenue)
        case .nonDisponibile:
            Text("\(Text(Frasi.t("messaggi.non_disponibile.titolo")).italic())\(riserva)")
                .font(Tema.corpo())
                .foregroundStyle(Tema.testoTenue)
        }
    }

    private var meta: some View {
        HStack(spacing: 3) {
            if !m.attestato {
                Image(systemName: "exclamationmark.triangle")
                    .imageScale(.small)
            }
            Text(ora)
            if let invio = voce.invio, invio != .fallito {
                Spunte(stato: invio)
            }
        }
        .font(Tema.corpo(.caption2))
        .foregroundStyle(Tema.testoTenue)
        .accessibilityHidden(true)
    }

    private func citato(_ citazione: Citazione) -> some View {
        HStack(spacing: 8) {
            Rectangle()
                .fill(Tema.accento)
                .frame(width: 3)
            VStack(alignment: .leading, spacing: 1) {
                if let autore = citazione.autore {
                    Text(autore)
                        .font(Tema.corpo(.caption, peso: .semibold))
                        .foregroundStyle(Tema.testoAccento)
                        .lineLimit(1)
                }
                Text(citazione.testo)
                    .font(Tema.corpo(.footnote))
                    .italic(citazione.autore == nil)
                    .foregroundStyle(Tema.testoTenue)
                    .lineLimit(2)
                    .multilineTextAlignment(.leading)
            }
            .padding(.vertical, 5)
            .padding(.trailing, 8)
        }
        .fixedSize(horizontal: false, vertical: true)
        .background(Tema.accento.opacity(mio ? 0.2 : 0.12))
        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
        .accessibilityLabel(Frasi.t("messaggi.risposta_a", ["nome": citazione.autore ?? ""]) + ": " + citazione.testo)
    }

    // MARK: la risposta trascinando

    private var frecciaDellaRisposta: some View {
        let quanto = min(trascina / Self.soglia, 1)
        return Image(systemName: "arrowshape.turn.up.left.fill")
            .font(.system(size: 14, weight: .semibold))
            .foregroundStyle(Tema.testoAccento)
            .frame(width: 32, height: 32)
            .modifier(Vetro(forma: Circle()))
            .scaleEffect(0.5 + 0.5 * quanto)
            .opacity(quanto)
            .padding(.leading, 4)
            .accessibilityHidden(true)
    }

    /// Verso destra, come in ogni chat: oltre la soglia diventa una
    /// risposta. Comincia solo se il gesto è orizzontale, così la cronologia
    /// scorre come sempre.
    private var trascinaPerRispondere: some Gesture {
        DragGesture(minimumDistance: 20, coordinateSpace: .local)
            .onChanged { gesto in
                guard puoRispondere, !voce.locale else { return }
                let x = gesto.translation.width
                let y = gesto.translation.height
                guard trascina > 0 || (x > 0 && abs(x) > abs(y) * 1.6) else { return }
                let avanti = max(0, x)
                trascina = avanti < Self.soglia ? avanti : Self.soglia + (avanti - Self.soglia) * 0.25
                if trascina >= Self.soglia, !scattato { scattato = true }
                if trascina < Self.soglia, scattato { scattato = false }
            }
            .onEnded { _ in
                if scattato { rispondi() }
                scattato = false
                withAnimation(.spring(response: 0.3, dampingFraction: 0.8)) { trascina = 0 }
            }
    }

    // MARK: le azioni

    /// Le azioni su una nuvoletta: dal menu del tocco lungo, e da VoiceOver.
    @ViewBuilder private var azioni: some View {
        if voce.invio == .fallito {
            Button(action: riprova) {
                Label(Frasi.t("app_chat.riprova"), systemImage: "arrow.clockwise")
            }
        }
        if puoRispondere, !voce.locale {
            Button(action: rispondi) {
                Label(Frasi.t("app_chat.rispondi"), systemImage: "arrowshape.turn.up.left")
            }
        }
        if m.stato == .letto, condiviso == nil, let testo = m.testo, !testo.isEmpty {
            Button {
                UIPasteboard.general.string = testo
            } label: {
                Label(Frasi.t("app_chat.copia"), systemImage: "doc.on.doc")
            }
        }
        if puoRitirare, !voce.locale {
            Button(role: .destructive, action: ritira) {
                Label(Frasi.t("app_messaggi.ritira"), systemImage: "trash")
            }
        }
        if voce.invio == .fallito {
            Button(role: .destructive, action: scarta) {
                Label(Frasi.t("app_chat.scarta"), systemImage: "xmark.bin")
            }
        }
    }

    /// Ciò che VoiceOver legge: chi, che cosa, quando, a che punto.
    private var etichetta: String {
        var parti: [String] = [mio ? Frasi.t("messaggi.tu") : mittente]
        if let citazione = voce.citazione {
            parti.append(Frasi.t("messaggi.risposta_a", ["nome": citazione.autore ?? ""]))
        }
        switch m.stato {
        case .letto: parti.append(PostCondiviso.inBreve(m.testo ?? ""))
        case .nonSiApre: parti.append(Frasi.t("messaggi.non_si_apre.titolo"))
        case .nonDisponibile: parti.append(Frasi.t("messaggi.non_disponibile.titolo"))
        }
        parti.append(ora)
        if let invio = voce.invio { parti.append(invio.etichetta) }
        if !m.attestato { parti.append(Frasi.t("messaggi.non_attestato")) }
        return parti.filter { !$0.isEmpty }.joined(separator: ", ")
    }
}

/// Il giorno, in una capsula di vetro al centro: «Oggi», «Ieri», la data.
struct SeparatoreDelGiorno: View {
    let testo: String

    var body: some View {
        Text(testo)
            .font(Tema.corpo(.caption, peso: .semibold))
            .foregroundStyle(Tema.testoTenue)
            .padding(.horizontal, 12)
            .padding(.vertical, 4)
            .modifier(Vetro(forma: Capsule()))
            .frame(maxWidth: .infinity)
            .padding(.vertical, 8)
            .accessibilityAddTraits(.isHeader)
    }
}

/// Da qui in giù, ciò che non si era ancora letto aprendo la conversazione.
struct SeparatoreNonLetti: View {
    var body: some View {
        Text(Frasi.t("app_chat.non_letti"))
            .font(Tema.corpo(.footnote, peso: .semibold))
            .foregroundStyle(Tema.testoAccento)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 5)
            .background(Tema.superficie2)
            .padding(.horizontal, -10)
            .padding(.vertical, 8)
            .accessibilityAddTraits(.isHeader)
    }
}
