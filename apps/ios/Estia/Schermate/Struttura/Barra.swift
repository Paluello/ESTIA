// Lo scheletro comune delle schede, dal design del 22/12/2026: le pagine che
// si aprono da ovunque, i titoli Casa/Rete, le righe delle impostazioni. La
// barra in basso sta in `Dentro.swift`.

import CoreImage
import SwiftUI
import UIKit

/// Le pagine che si aprono da ogni scheda.
enum PaginaEstia: Hashable {
    case impostazioni, cerca, casa, icona, invito, caseVicine
    /// Un'altra Casa, collegata a questa.
    case vicina(CasaVicina)
    /// Un post di questa Casa di cui si conosce solo l'id (da una notifica).
    case post(String)
}

/// Una Casa collegata: la chiave, da cui viene la piastrella, e il nome che
/// quella Casa si dà.
struct CasaVicina: Hashable, Identifiable {
    let chiave: String
    let nome: String
    var id: String { chiave }

    init(chiave: String, nome: String) {
        self.chiave = chiave
        self.nome = nome.isEmpty ? Frasi.t("cerca.senza_nome") : nome
    }
}

/// Casa | Rete dentro una pagina (la ricerca): gli stessi titoli della Home,
/// più piccoli e col bollino.
struct InterruttoreLente: View {
    @Binding var lente: Lente

    var body: some View {
        TitoliLente(lente: $lente, dimensione: 21, bollini: true)
            .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// Dove portano i valori della navigazione: una volta sola alla radice di
/// ogni scheda, perché ogni pagina possa aprire le altre.
struct DestinazioniEstia: ViewModifier {
    func body(content: Content) -> some View {
        content
            .navigationDestination(for: RiferimentoPersona.self) { chi in
                SchermataPersona(chi: chi)
            }
            .navigationDestination(for: Post.self) { post in
                PaginaPost(post: post)
            }
            .navigationDestination(for: PaginaEstia.self) { pagina in
                switch pagina {
                case .impostazioni: SchermataImpostazioni()
                case .cerca: SchermataCerca()
                case .casa: SchermataCasa()
                case .icona: SchermataIcona()
                case .invito: SchermataInvito()
                case .caseVicine: SchermataCaseVicine()
                case let .vicina(vicina): SchermataCasaVicina(vicina: vicina)
                case let .post(id): PaginaPostDaId(id: id)
                }
            }
    }
}

extension View {
    func destinazioniEstia() -> some View {
        modifier(DestinazioniEstia())
    }
}

/// Le funzioni di chi amministra. Un membro le vede, spente e con il
/// lucchetto, e toccandole sa a chi chiedere: nascondere una funzione fa
/// credere che non esista.
struct AvvisoAmministrazione: Identifiable {
    let id = UUID()
    let azione: String
}

@MainActor
final class PersoneDellaCasa: ObservableObject {
    @Published private(set) var persone: [PersonaDiCasa] = []
    @Published private(set) var letto = false
    /// La Casa non conosce ancora la rotta (un'immagine di prima del
    /// 28/11/2026): la pagina lo dice invece di mostrare un elenco vuoto.
    @Published private(set) var daAggiornare = false

    func carica(_ casa: Casa) async {
        do {
            persone = try await casa.chiedi(PersoneDiCasa.self, "GET", "/api/v1/casa/persone").persone
            daAggiornare = false
        } catch ErroreCasa.risposta(stato: 404, _) {
            daAggiornare = true
        } catch {}
        letto = true
    }

    var amministratori: [PersonaDiCasa] { persone.filter(\.amministra) }

    /// «Mattia», «Mattia e Giulia», «Mattia, Giulia e Sara»; vuoto se non si sa.
    var nomiAmministratori: String {
        let nomi = amministratori.map(\.displayName)
        guard let ultimo = nomi.last else { return "" }
        if nomi.count == 1 { return ultimo }
        return nomi.dropLast().joined(separator: ", ") + " " + Frasi.t("app_ui.e") + " " + ultimo
    }

    /// La frase gentile: «Per invitare qualcunə chiedi a Mattia, che amministra la Casa.»
    func avviso(_ azione: String) -> String {
        let nomi = nomiAmministratori
        if nomi.isEmpty { return Frasi.t("app_ui.solo_admin.senza_nome", ["azione": azione]) }
        return amministratori.count == 1
            ? Frasi.t("app_ui.solo_admin.uno", ["azione": azione, "nomi": nomi])
            : Frasi.t("app_ui.solo_admin.piu", ["azione": azione, "nomi": nomi])
    }
}

/// I fondi delle icone nelle impostazioni: i colori dell'app, abbastanza scuri
/// da reggere il segno bianco di giorno e di notte.
enum ColoreIcona {
    case ardesia, bosco, ocra, terracotta, notte, grigio, rosso

    var colore: Color {
        switch self {
        case .ardesia: Color(chiaro: 0x2F6480, scuro: 0x2F6480)
        case .bosco: Color(chiaro: 0x2A6B4C, scuro: 0x2A6B4C)
        case .ocra: Color(chiaro: 0xB37A0E, scuro: 0xB37A0E)
        case .terracotta: Color(chiaro: 0xA8502F, scuro: 0xA8502F)
        case .notte: Color(chiaro: 0x2B3A4A, scuro: 0x43566A)
        case .grigio: Color(chiaro: 0x6F7A75, scuro: 0x6F7A75)
        case .rosso: Color(chiaro: 0xBC3B26, scuro: 0xBC3B26)
        }
    }
}

/// Una riga d'impostazione come nelle Impostazioni dell'iPhone: l'icona nel suo
/// quadratino, il nome, e a destra il valore di adesso. La freccetta la mette
/// la navigazione, quindi c'è solo dove si apre qualcosa. `spenta` aggiunge il
/// lucchetto.
struct RigaImpostazione: View {
    let titolo: String
    var valore: String?
    let simbolo: String
    let colore: ColoreIcona
    var spenta = false

    var body: some View {
        HStack(spacing: 14) {
            Image(systemName: simbolo)
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(.white)
                .frame(width: 30, height: 30)
                .background(colore.colore, in: RoundedRectangle(cornerRadius: 7, style: .continuous))
                .opacity(spenta ? 0.5 : 1)
                .accessibilityHidden(true)
            Text(titolo)
                .font(Tema.corpo())
                .foregroundStyle(spenta ? Tema.testoTenue : Tema.testo)
            Spacer(minLength: 8)
            if spenta {
                Image(systemName: "lock.fill")
                    .font(.footnote)
                    .foregroundStyle(Tema.testoTenue)
                    .accessibilityLabel(Frasi.t("app_ui.solo_admin.etichetta"))
            } else if let valore {
                Text(valore)
                    .font(Tema.corpo())
                    .foregroundStyle(Tema.testoTenue)
                    .lineLimit(1)
            }
        }
        .contentShape(Rectangle())
    }
}

/// Il codice QR come immagine, con CoreImage.
enum CodiceQR {
    static func immagine(_ testo: String) -> UIImage? {
        guard let filtro = CIFilter(name: "CIQRCodeGenerator") else { return nil }
        filtro.setValue(Data(testo.utf8), forKey: "inputMessage")
        filtro.setValue("M", forKey: "inputCorrectionLevel")
        guard let uscita = filtro.outputImage?.transformed(by: CGAffineTransform(scaleX: 10, y: 10)),
              let cg = CIContext().createCGImage(uscita, from: uscita.extent)
        else { return nil }
        return UIImage(cgImage: cg)
    }
}
