// Lo scheletro comune delle schede, dallo studio dell'interfaccia del
// 28/11/2026: in alto a sinistra il ≡ che apre le Impostazioni (pagine vere),
// al centro l'interruttore Casa/Rete, a destra Cerca o Notifiche, a scelta in
// Impostazioni → Navigazione. Su iOS 26 i pulsanti della barra prendono il
// Liquid Glass da soli.

import CoreImage
import SwiftUI
import UIKit

/// Che cosa sta in alto a destra. Quella che non c'è va nella barra in basso.
enum InAlto: String, CaseIterable, Identifiable {
    case cerca, notifiche
    var id: String { rawValue }
    static let chiave = "estia.in_alto"
}

/// Le altre preferenze della navigazione, in Impostazioni → Navigazione.
enum PreferenzeNavigazione {
    static let scorriLente = "estia.scorri_lente"
}

/// Le pagine che si aprono da ogni scheda.
enum PaginaEstia: Hashable {
    case impostazioni, cerca, notifiche, casa, navigazione
    /// Un post di questa Casa di cui si conosce solo l'id (da una notifica).
    case post(String)
}

/// L'interruttore Casa | Rete: il centro della barra. Il segmento acceso è
/// pieno, ocra in Casa e ardesia in Rete, così si capisce dove si è senza
/// leggere.
struct InterruttoreLente: View {
    @EnvironmentObject private var casa: Casa
    @EnvironmentObject private var sociale: Sociale
    @Binding var lente: Lente
    /// Chi non è in EstiaNet tocca la Rete e sa perché è spenta.
    @State private var spiegaRete = false

    var body: some View {
        HStack(spacing: 2) {
            segmento(.istanza)
            segmento(.rete)
        }
        .padding(3)
        .accessibilityElement(children: .contain)
        .accessibilityLabel(Frasi.t("modo.etichetta"))
        .alert(Frasi.t("app_ui.rete.spenta.titolo"), isPresented: $spiegaRete) {
            Button(Frasi.t("app_ui.ho_capito"), role: .cancel) {}
        } message: {
            Text(Frasi.t("app_ui.rete.spenta.testo"))
        }
    }

    private func segmento(_ l: Lente) -> some View {
        let acceso = lente == l
        let chiusa = l == .rete && !sociale.inRete
        return Button {
            if chiusa {
                spiegaRete = true
            } else {
                withAnimation(.snappy(duration: 0.22)) { lente = l }
            }
        } label: {
            HStack(spacing: 6) {
                if l == .istanza, let chiave = casa.istanza?.publicKey {
                    Piastrella(chiave: chiave, lato: 20)
                } else if chiusa {
                    Image(systemName: "lock.fill")
                        .font(.system(size: 12, weight: .semibold))
                } else {
                    Image(systemName: l.icona)
                        .font(.system(size: 14, weight: .semibold))
                }
                Text(l == .istanza ? Frasi.t("app_ui.casa") : Frasi.t("app_ui.rete"))
                    .font(Tema.corpo(.subheadline, peso: .semibold))
                    .lineLimit(1)
            }
            .padding(.leading, 8)
            .padding(.trailing, 12)
            .frame(minHeight: 34)
            .foregroundStyle(acceso ? Tema.sopraPieno(l) : Tema.testoTenue)
            .opacity(chiusa ? 0.55 : 1)
            .background {
                if acceso {
                    Capsule().fill(Tema.pieno(l))
                }
            }
            .contentShape(Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(acceso ? .isSelected : [])
    }
}

/// La barra in alto delle schede principali.
struct BarraEstia: ViewModifier {
    @AppStorage(InAlto.chiave) private var inAlto: InAlto = .cerca
    /// La lente, solo dove la si cambia (la bacheca). Altrove il centro è il titolo.
    var lente: Binding<Lente>?
    var nuoveNotifiche = 0

    func body(content: Content) -> some View {
        content
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    NavigationLink(value: PaginaEstia.impostazioni) {
                        Image(systemName: "line.3.horizontal")
                    }
                    .accessibilityLabel(Frasi.t("nav.impostazioni"))
                }
                if let lente {
                    ToolbarItem(placement: .principal) {
                        InterruttoreLente(lente: lente)
                    }
                }
                ToolbarItem(placement: .topBarTrailing) {
                    if inAlto == .cerca {
                        NavigationLink(value: PaginaEstia.cerca) {
                            Image(systemName: "magnifyingglass")
                        }
                        .accessibilityLabel(Frasi.t("nav.cerca"))
                    } else {
                        NavigationLink(value: PaginaEstia.notifiche) {
                            Image(systemName: nuoveNotifiche > 0 ? "bell.badge" : "bell")
                        }
                        .accessibilityLabel(Frasi.t("nav.notifiche"))
                        .accessibilityValue(nuoveNotifiche > 0 ? "\(nuoveNotifiche)" : "")
                    }
                }
            }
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
                case .impostazioni: SchermataImpostazioni().senzaBarraSotto()
                case .cerca: SchermataCerca()
                case .notifiche: SchermataNotifiche()
                case .casa: SchermataCasa().senzaBarraSotto()
                case .navigazione: SchermataNavigazione().senzaBarraSotto()
                case let .post(id): PaginaPostDaId(id: id)
                }
            }
    }
}

extension View {
    func barraEstia(lente: Binding<Lente>? = nil, nuove: Int = 0) -> some View {
        modifier(BarraEstia(lente: lente, nuoveNotifiche: nuove))
    }

    /// Le pagine delle Impostazioni non hanno la barra delle schede: sono
    /// pagine di passaggio, e la barra sotto le faceva sembrare un'altra
    /// scheda.
    func senzaBarraSotto() -> some View {
        modifier(SenzaBarraSotto())
    }

    func destinazioniEstia() -> some View {
        modifier(DestinazioniEstia())
    }

    /// Il fondo che dice dove sei: ocra tenue in Casa, ardesia tenue in Rete,
    /// che sfuma nella calce scendendo.
    func sfondoLente(_ lente: Lente) -> some View {
        background {
            ZStack(alignment: .top) {
                Tema.sfondo
                LinearGradient(colors: [Tema.tenue(lente), Tema.sfondo], startPoint: .top, endPoint: .bottom)
                    .frame(height: 320)
            }
            .ignoresSafeArea()
            .animation(.easeInOut(duration: 0.25), value: lente)
        }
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

/// Una riga d'impostazione con il quadrato colorato, come le Impostazioni del
/// telefono. `spenta` aggiunge il lucchetto.
struct RigaImpostazione: View {
    let titolo: String
    let simbolo: String
    let colore: Color
    var valore: String?
    var spenta = false

    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: simbolo)
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(.white)
                .frame(width: 30, height: 30)
                .background(colore.opacity(spenta ? 0.45 : 1), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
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
                    .font(Tema.corpo(.subheadline))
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

/// Quali pagine aperte hanno nascosto la barra delle schede. Serve al tocco
/// sopra il + (in Dentro): con la barra nascosta, al suo posto c'è il campo
/// per scrivere della chat o della risposta, e il tocco non deve aprire il
/// compositore.
final class BarraSotto: ObservableObject {
    @Published private(set) var nascoste: Set<UUID> = []
    var visibile: Bool { nascoste.isEmpty }
    func nascondi(_ chi: UUID) { nascoste.insert(chi) }
    func mostra(_ chi: UUID) { nascoste.remove(chi) }
}

private struct ChiaveBarraSotto: EnvironmentKey {
    static let defaultValue: BarraSotto? = nil
}

extension EnvironmentValues {
    var barraSotto: BarraSotto? {
        get { self[ChiaveBarraSotto.self] }
        set { self[ChiaveBarraSotto.self] = newValue }
    }
}

private struct SenzaBarraSotto: ViewModifier {
    @Environment(\.barraSotto) private var barra
    @State private var chi = UUID()

    func body(content: Content) -> some View {
        content
            .toolbar(.hidden, for: .tabBar)
            .onAppear { barra?.nascondi(chi) }
            .onDisappear { barra?.mostra(chi) }
    }
}
