// Dentro la Casa. Le schede sono quelle di sistema: su iOS 26 la barra è
// Liquid Glass da sé, e si riduce scorrendo (ADR 0051 §1).
//
// Quattro icone senza testo, dal design del 22/12/2026: Home, Messaggi (l'aereo
// di carta), Notifiche, Profilo. Il nome di ogni scheda lo legge VoiceOver.
// Staccato a destra sta il pulsante tondo: scrive un post, nel colore della
// Casa o della Rete, e in Messaggi comincia una conversazione. È la scheda che
// iOS 26 tiene separata dalle altre (`role: .search`), così resta di vetro e
// si comporta come il resto della barra.
//
// Qui vivono anche l'ascolto delle novità e l'elenco delle conversazioni:
// stanno sopra le schede perché i messaggi arrivano anche mentre si guarda
// la bacheca, e il numero dei non letti sta sulla scheda.

import SwiftUI
import UIKit

struct Dentro: View {
    @EnvironmentObject private var casa: Casa
    @Environment(\.colorScheme) private var tema
    @Environment(\.scenePhase) private var faseDellaScena
    @StateObject private var ascolto = Ascolto()
    @StateObject private var elenco = ElencoChat()
    @StateObject private var sociale = Sociale()
    @StateObject private var attivita = ContoNotifiche()
    @StateObject private var persone = PersoneDellaCasa()
    @StateObject private var barraSotto = BarraSotto()
    @AppStorage(Lente.chiave) private var lente: Lente = .istanza
    @State private var scheda: Scheda = .home
    /// Su uno schermo largo la barra è in piedi, a sinistra (`Largo.swift`).
    @Environment(\.horizontalSizeClass) private var larghezza
    private var largo: Bool { larghezza == .regular }

    /// Le voci della barra. `azione` non è una scheda vera: fa la sua cosa
    /// sopra quella che si sta guardando, che resta scelta.
    enum Scheda: Hashable {
        case home, messaggi, notifiche, profilo, azione
    }

    private var selezione: Binding<Scheda> {
        Binding(
            get: { scheda },
            set: { nuova in
                guard nuova == .azione else {
                    scheda = nuova
                    return
                }
                if scheda == .messaggi {
                    sociale.cominciaChat()
                } else {
                    sociale.scrivi()
                }
            }
        )
    }

    var body: some View {
        HStack(spacing: 0) {
            if largo {
                BarraLaterale(scheda: selezione, messaggi: elenco.nonLettiTotali, notifiche: attivita.nuove, lente: lente)
            }
            schede
        }
        .background(Tema.sfondo)
        .tint(Tema.testo)
        // «Ho già un account» da un altro dispositivo (ADR 0054), e il codice
        // di recupero da salvare dopo il primo ingresso.
        .modifier(RichiesteDiAccesso())
        .modifier(InvitoAlCodice())
        .sheet(isPresented: $sociale.compositoreAperto) {
            SchermataCrea()
                .environmentObject(casa)
                .environmentObject(sociale)
                .presentationDetents([.large])
        }
        .onChange(of: sociale.scriviA) { _, chi in
            if chi != nil { scheda = .messaggi }
        }
        .environmentObject(ascolto)
        .environmentObject(elenco)
        .environmentObject(sociale)
        .environmentObject(attivita)
        .environmentObject(persone)
        .environment(\.barraSotto, barraSotto)
        #if DEBUG
        .onAppear { mostraDemo() }
        #endif
        .task { elenco.collega(casa: casa, ascolto: ascolto) }
        .task { await sociale.caricaRelazioni(casa) }
        .task { await persone.carica(casa) }
        // L'attesa lunga gira solo in primo piano: quando la scena cambia
        // fase il `.task` si cancella, e riparte al ritorno.
        .task(id: faseDellaScena == .active) {
            guard faseDellaScena == .active else { return }
            await casa.reteCambiata()
            await ascolto.ascolta(casa)
        }
        .task(id: faseDellaScena == .active) {
            guard faseDellaScena == .active else { return }
            await attivita.segui(casa)
        }
    }

    /// Le schede restano le stesse anche quando la barra è a sinistra, così
    /// allargando o stringendo la finestra non si perde dove si era.
    private var schede: some View {
        TabView(selection: selezione) {
            Tab(value: Scheda.home) {
                Bacheca()
                    .toolbar(largo || barraSotto.nascosta ? .hidden : .automatic, for: .tabBar)
            } label: {
                icona("house", Frasi.t("nav.home"))
            }
            Tab(value: Scheda.messaggi) {
                Messaggi()
                    .toolbar(largo || barraSotto.nascosta ? .hidden : .automatic, for: .tabBar)
            } label: {
                icona("paperplane", Frasi.t("nav.messaggi"))
            }
            .badge(elenco.nonLettiTotali)
            Tab(value: Scheda.notifiche) {
                NavigationStack {
                    SchermataNotifiche()
                        .destinazioniEstia()
                }
                .toolbar(largo || barraSotto.nascosta ? .hidden : .automatic, for: .tabBar)
            } label: {
                icona("bell", Frasi.t("nav.notifiche"))
            }
            .badge(attivita.nuove)
            Tab(value: Scheda.profilo) {
                Profilo()
                    .toolbar(largo || barraSotto.nascosta ? .hidden : .automatic, for: .tabBar)
            } label: {
                icona("person", Frasi.t("nav.profilo"))
            }
            Tab(value: Scheda.azione, role: .search) {
                Color.clear
            } label: {
                Image(uiImage: DischettoAzione.immagine(
                    simbolo: scheda == .messaggi ? "square.and.pencil" : "plus",
                    fondo: scheda == .messaggi ? Tema.testo : Tema.pieno(lente),
                    segno: scheda == .messaggi ? Tema.sfondo : Tema.sopraPieno(lente),
                    tema: tema
                ))
                .accessibilityLabel(scheda == .messaggi ? Frasi.t("app_messaggi.nuova") : Frasi.t("nav.crea"))
            }
        }
        .modifier(BarraCheSiRiduce())
    }

    #if DEBUG
    /// La scheda chiesta all'avvio per le foto delle schermate (`Demo`).
    private func mostraDemo() {
        guard let quale = Demo.schermata else { return }
        lente = quale.hasSuffix("rete") ? .rete : .istanza
        switch quale {
        case "messaggi": scheda = .messaggi
        case "conversazione": sociale.scriviA = Demo.marta
        case "notifiche": scheda = .notifiche
        case "profilo", "profilo-rete": scheda = .profilo
        case "scrivi", "scrivi-rete": sociale.scrivi()
        default: break
        }
    }
    #endif

    /// Solo l'icona: il nome è per VoiceOver.
    private func icona(_ simbolo: String, _ nome: String) -> some View {
        Image(systemName: simbolo)
            .environment(\.symbolVariants, .none)
            .accessibilityLabel(nome)
    }
}

/// Il disco colorato del pulsante tondo. La barra di sistema ricolora i
/// simboli; un'immagine già dipinta la lascia com'è.
enum DischettoAzione {
    static func immagine(simbolo: String, fondo: Color, segno: Color, tema: ColorScheme) -> UIImage {
        let tratti = UITraitCollection(userInterfaceStyle: tema == .dark ? .dark : .light)
        let lato: CGFloat = 38
        let disegno = UIGraphicsImageRenderer(size: CGSize(width: lato, height: lato)).image { _ in
            UIColor(fondo).resolvedColor(with: tratti).setFill()
            UIBezierPath(ovalIn: CGRect(x: 0, y: 0, width: lato, height: lato)).fill()
            let forma = UIImage.SymbolConfiguration(pointSize: 18, weight: .bold)
            guard let icona = UIImage(systemName: simbolo, withConfiguration: forma)?
                .withTintColor(UIColor(segno).resolvedColor(with: tratti), renderingMode: .alwaysOriginal)
            else { return }
            icona.draw(at: CGPoint(x: (lato - icona.size.width) / 2, y: (lato - icona.size.height) / 2))
        }
        return disegno.withRenderingMode(.alwaysOriginal)
    }
}

/// Quante novità ci sono nell'attività, per il segno sulla scheda o sulla
/// campanella. Si rilegge ogni minuto in primo piano, e subito quando la
/// schermata le segna come viste.
@MainActor
final class ContoNotifiche: ObservableObject {
    @Published private(set) var nuove = 0

    func segui(_ casa: Casa) async {
        while !Task.isCancelled {
            await aggiorna(casa)
            try? await Task.sleep(for: .seconds(60))
        }
    }

    func aggiorna(_ casa: Casa) async {
        if let conto = try? await casa.chiedi(NotificheNuove.self, "GET", "/api/v1/notifiche/nuove") {
            nuove = conto.nuove
        }
    }
}

private struct BarraCheSiRiduce: ViewModifier {
    func body(content: Content) -> some View {
        if #available(iOS 26, *) {
            content.tabBarMinimizeBehavior(.onScrollDown)
        } else {
            content
        }
    }
}
