// La scheda Profilo: il proprio profilo, come lo vedono gli altri. In alto a
// destra si aprono le impostazioni, che sono pagine una dentro l'altra.

import SwiftUI

struct Profilo: View {
    @EnvironmentObject private var casa: Casa

    var body: some View {
        NavigationStack {
            Group {
                if let io = casa.utente {
                    SchermataPersona(chi: RiferimentoPersona(username: io.username, instanceKey: nil), radice: true)
                } else if casa.irraggiungibile {
                    // Con la Casa spenta si resta qui, e da qui si arriva
                    // comunque alle impostazioni e all'uscita.
                    VStack(spacing: 16) {
                        Avviso(titolo: Frasi.t("feed.errore_lettura"), testo: Frasi.t("comune.istanza_irraggiungibile"))
                            .frame(maxHeight: 260)
                        Button(Frasi.t("app_chat.riprova")) {
                            Task { await casa.aggiornaUtente() }
                        }
                        .buttonStyle(PulsanteLargoScuro())
                        NavigationLink(value: PaginaEstia.impostazioni) {
                            Text(Frasi.t("nav.impostazioni"))
                        }
                        .buttonStyle(PulsanteLargoTenue())
                    }
                    .padding(.horizontal, 16)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .background(Tema.sfondo)
                } else {
                    ProgressView(Frasi.t("comune.carico"))
                        .font(Tema.corpo())
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                        .background(Tema.sfondo)
                        .task { await casa.aggiornaUtente() }
                }
            }
            .destinazioniEstia()
        }
    }
}

/// Le impostazioni, fatte come quelle dell'iPhone: in cima chi sei, poi gruppi
/// di righe con l'icona colorata, il valore di adesso e la freccetta.
struct SchermataImpostazioni: View {
    @Environment(\.horizontalSizeClass) private var larghezza
    @EnvironmentObject private var casa: Casa
    @EnvironmentObject private var persone: PersoneDellaCasa
    @AppStorage(Aspetto.chiave) private var aspetto: Aspetto = .automatico
    @State private var chiediConferma = false
    @State private var rischio: RischioDiUscire = .nessuno
    @State private var codiceNuovo: String?
    @State private var modifica = false
    @State private var avviso: AvvisoAmministrazione?
    /// Gli altri dispositivi che aspettano un sì.
    @State private var richieste = 0
    /// Questo dispositivo aspetta ancora il sì.
    @State private var inAttesa = false
    @State private var profilo: MioProfilo?

    var body: some View {
        List {
            if let utente = casa.utente {
                Section {
                    Button {
                        modifica = true
                    } label: {
                        HStack(spacing: 14) {
                            Avatar(nome: utente.displayName, chiave: utente.username, lato: 60, foto: utente.avatarId)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(utente.displayName)
                                    .font(Tema.misura(21, relativo: .title3, peso: .semibold))
                                    .foregroundStyle(Tema.testo)
                                Text(Frasi.t("app_ui.impostazioni.profilo"))
                                    .font(Tema.corpo(.footnote))
                                    .foregroundStyle(Tema.testoTenue)
                            }
                            Spacer(minLength: 0)
                            // Come quella che l'elenco mette alle altre righe.
                            Image(systemName: "chevron.right")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(.tertiary)
                                .accessibilityHidden(true)
                        }
                        .padding(.vertical, 4)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
                .listRowBackground(Tema.rigaGruppo)
            }

            Section {
                NavigationLink {
                    SchermataPresenza()
                } label: {
                    RigaImpostazione(titolo: Frasi.t("app_ui.chi_ti_trova"), valore: profilo?.presence.corta,
                                     simbolo: "eye.fill", colore: .ardesia)
                }
                NavigationLink {
                    ElencoDispositivi(cambiato: { conta($0) })
                } label: {
                    RigaImpostazione(titolo: Frasi.t("app_dispositivi.titolo"),
                                     valore: inAttesa ? Frasi.t("chiavi.in_attesa.titolo")
                                         : richieste > 0 ? Frasi.n("app_ui.da_approvare", richieste) : nil,
                                     simbolo: "iphone", colore: .bosco)
                }
            }
            .listRowBackground(Tema.rigaGruppo)

            Section {
                NavigationLink(value: PaginaEstia.casa) {
                    HStack(spacing: 14) {
                        if let chiave = casa.istanza?.publicKey {
                            Piastrella(chiave: chiave, lato: 30)
                        }
                        Text(casa.nomeIstanza)
                            .font(Tema.corpo())
                            .foregroundStyle(Tema.testo)
                        Spacer(minLength: 8)
                        if let n = casa.istanza?.memberCount {
                            Text(Frasi.n("app_ui.persone", n))
                                .font(Tema.corpo())
                                .foregroundStyle(Tema.testoTenue)
                                .lineLimit(1)
                        }
                    }
                }
                NavigationLink(value: PaginaEstia.caseVicine) {
                    RigaImpostazione(titolo: Frasi.t("app_ui.case_vicine"), simbolo: "house.fill", colore: .ocra)
                }
                rigaAmministrazione(titolo: Frasi.t("app_ui.invita"), simbolo: "person.fill.badge.plus", colore: .bosco,
                                    azione: Frasi.t("app_ui.solo_admin.invitare")) {
                    SchermataInvito()
                }
                rigaAmministrazione(titolo: Frasi.t("inviti.chi_ha_chiesto"), simbolo: "hand.raised.fill", colore: .terracotta,
                                    azione: Frasi.t("app_ui.solo_admin.accogliere")) {
                    SchermataRichieste()
                }
                rigaAmministrazione(titolo: Frasi.t("app_ui.rete_estia"), simbolo: "globe", colore: .ardesia,
                                    azione: Frasi.t("app_ui.solo_admin.rete")) {
                    PaginaDalPannello(titolo: Frasi.t("app_ui.rete_estia"))
                }
                rigaAmministrazione(titolo: Frasi.t("app_ui.copie"), simbolo: "externaldrive.fill", colore: .grigio,
                                    azione: Frasi.t("app_ui.solo_admin.backup")) {
                    PaginaDalPannello(titolo: Frasi.t("app_ui.copie"))
                }
            }
            .listRowBackground(Tema.rigaGruppo)

            Section {
                Picker(selection: $aspetto) {
                    ForEach(Aspetto.allCases) { a in
                        Text(a.nome).tag(a)
                    }
                } label: {
                    RigaImpostazione(titolo: Frasi.t("menu.aspetto"), simbolo: "circle.lefthalf.filled", colore: .notte)
                }
                .pickerStyle(.menu)
                .font(Tema.corpo())
                .tint(Tema.testoTenue)
                NavigationLink(value: PaginaEstia.icona) {
                    RigaImpostazione(titolo: Frasi.t("app_ui.icona"), valore: IconaApp.attuale.nome,
                                     simbolo: "app.fill", colore: .terracotta)
                }
            }
            .listRowBackground(Tema.rigaGruppo)

            Section {
                NavigationLink(destination: SchermataDiagnostica()) {
                    RigaImpostazione(titolo: Frasi.t("app_ui.diagnostica"), simbolo: "stethoscope", colore: .grigio)
                }
                NavigationLink(destination: SchermataPassword()) {
                    RigaImpostazione(titolo: Frasi.t("account.password.titolo"), simbolo: "key.fill", colore: .grigio)
                }
                NavigationLink(destination: SchermataEliminaAccount()) {
                    RigaImpostazione(titolo: Frasi.t("account.elimina.titolo"), simbolo: "trash.fill", colore: .rosso)
                }
            }
            .listRowBackground(Tema.rigaGruppo)

            Section {
                Button(role: .destructive) {
                    Task {
                        rischio = await casa.rischioDiUscire()
                        chiediConferma = true
                    }
                } label: {
                    Text(Frasi.t("dispositivi.esci_da_questo"))
                        .font(Tema.corpo())
                        .foregroundStyle(Tema.pericolo)
                        .frame(maxWidth: .infinity, minHeight: 30)
                }
            }
            .listRowBackground(Tema.rigaGruppo)
        }
        .listStyle(.insetGrouped)
        .colonnaDiElenco()
        .scrollContentBackground(.hidden)
        .background(Tema.fondoGruppi)
        .navigationTitle(Frasi.t("nav.impostazioni"))
        // Il titolo grande sta contro il bordo, lontano dai riquadri in mezzo.
        .navigationBarTitleDisplayMode(larghezza == .regular ? .inline : .large)
        .refreshable { await leggi() }
        .task { await leggi() }
        .sheet(isPresented: $modifica) {
            SchermataModificaProfilo(salvato: { Task { await leggi() } })
        }
        .alert(Frasi.t("app_ui.solo_admin.titolo"), isPresented: Binding(
            get: { avviso != nil }, set: { if !$0 { avviso = nil } }
        )) {
            Button(Frasi.t("app_ui.ho_capito"), role: .cancel) {}
        } message: {
            Text(avviso.map { persone.avviso($0.azione) } ?? "")
        }
        .confirmationDialog(
            Frasi.t(rischio == .nessuno ? "dispositivi.esci_da_questo" : "uscita.unico.titolo"),
            isPresented: $chiediConferma, titleVisibility: .visible
        ) {
            if rischio == .unicoSenzaCodice {
                Button(Frasi.t("uscita.prima_il_codice")) {
                    Task { codiceNuovo = try? await casa.creaCodiceDiRecupero() }
                }
            }
            Button(Frasi.t(rischio == .unicoSenzaCodice ? "uscita.esci_lo_stesso" : "menu.esci"), role: .destructive) {
                Task { await casa.esci() }
            }
            Button(Frasi.t("comune.annulla"), role: .cancel) {}
        } message: {
            switch rischio {
            case .nessuno: EmptyView()
            case .unicoConCodice: Text(Frasi.t("uscita.unico.con_codice"))
            case .unicoSenzaCodice: Text(Frasi.t("uscita.unico.senza_codice"))
            }
        }
        .sheet(item: Binding(get: { codiceNuovo.map(CodiceMostrato.init) }, set: { codiceNuovo = $0?.codice })) {
            FoglioCodiceNuovo(codice: $0.codice)
        }
    }

    /// Una funzione di chi amministra: per chi amministra apre la pagina, per
    /// gli altri resta visibile, spenta, e dice a chi chiedere.
    @ViewBuilder
    private func rigaAmministrazione<Destinazione: View>(
        titolo: String, simbolo: String, colore: ColoreIcona, azione: String,
        @ViewBuilder destinazione: @escaping () -> Destinazione
    ) -> some View {
        if casa.amministra {
            NavigationLink(destination: destinazione) {
                RigaImpostazione(titolo: titolo, simbolo: simbolo, colore: colore)
            }
        } else {
            Button {
                avviso = AvvisoAmministrazione(azione: azione)
            } label: {
                RigaImpostazione(titolo: titolo, simbolo: simbolo, colore: colore, spenta: true)
            }
            .buttonStyle(.plain)
            .accessibilityHint(persone.avviso(azione))
        }
    }

    private func leggi() async {
        await casa.aggiornaUtente()
        profilo = try? await casa.chiedi(MioProfilo.self, "GET", "/api/v1/profile")
        if let elenco = try? await casa.sessioniPronte().dispositivi() {
            conta(elenco)
        }
    }

    private func conta(_ elenco: [MioDispositivo]) {
        richieste = elenco.filter { !$0.questo && $0.stato == .inAttesa }.count
        inAttesa = elenco.contains { $0.questo && $0.stato == .inAttesa }
    }
}

/// Giorno, notte, o come il telefono.
enum Aspetto: String, CaseIterable, Identifiable {
    case automatico, giorno, notte

    static let chiave = "estia.aspetto"
    var id: String { rawValue }

    var nome: String {
        switch self {
        case .automatico: Frasi.t("app_ui.aspetto.automatico")
        case .giorno: Frasi.t("app_ui.aspetto.giorno")
        case .notte: Frasi.t("app_ui.aspetto.notte")
        }
    }

    var schema: ColorScheme? {
        switch self {
        case .automatico: nil
        case .giorno: .light
        case .notte: .dark
        }
    }
}

/// I colori dell'icona: la cementina di ESTIA, la stessa forma in cinque
/// combinazioni dei colori dell'app. Ardesia è l'icona principale; le altre
/// sono le icone alternative di project.yml.
enum IconaApp: String, CaseIterable, Identifiable {
    case ardesia, terracotta, bosco, ocra, notte

    var id: String { rawValue }

    /// Il nome per `setAlternateIconName`: nil è l'icona principale.
    var nomeAlternativa: String? {
        switch self {
        case .ardesia: nil
        case .terracotta: "AppIconTerracotta"
        case .bosco: "AppIconBosco"
        case .ocra: "AppIconOcra"
        case .notte: "AppIconNotte"
        }
    }

    /// L'immagine piccola da mostrare nella scelta.
    var anteprima: String { "Icona" + rawValue.prefix(1).uppercased() + rawValue.dropFirst() }

    var nome: String {
        switch self {
        case .ardesia: Frasi.t("app_ui.icona.ardesia")
        case .terracotta: Frasi.t("app_ui.icona.terracotta")
        case .bosco: Frasi.t("app_ui.icona.bosco")
        case .ocra: Frasi.t("app_ui.icona.ocra")
        case .notte: Frasi.t("app_ui.icona.notte")
        }
    }

    static var attuale: IconaApp {
        let nome = UIApplication.shared.alternateIconName
        return allCases.first { $0.nomeAlternativa == nome } ?? .ardesia
    }
}

/// Impostazioni → Icona: si tocca un colore e l'icona sulla schermata Home
/// cambia subito. iOS lo conferma con un suo avviso.
struct SchermataIcona: View {
    @State private var scelta = IconaApp.attuale
    @State private var cambio: IconaApp?
    @State private var errore = false

    private let colonne = [GridItem(.adaptive(minimum: 92), spacing: 16)]

    var body: some View {
        List {
            Section {
                LazyVGrid(columns: colonne, spacing: 20) {
                    ForEach(IconaApp.allCases) { icona in
                        bottone(icona)
                    }
                }
                .padding(.vertical, 10)
            } footer: {
                Text(Frasi.t("app_ui.icona.nota"))
            }
            .listRowBackground(Tema.rigaGruppo)
        }
        .font(Tema.corpo())
        .listStyle(.insetGrouped)
        .colonnaDiElenco()
        .scrollContentBackground(.hidden)
        .background(Tema.fondoGruppi)
        .navigationTitle(Frasi.t("app_ui.icona"))
        .navigationBarTitleDisplayMode(.inline)
        .alert(Frasi.t("app_ui.icona.errore"), isPresented: $errore) {
            Button(Frasi.t("app_ui.ho_capito"), role: .cancel) {}
        }
    }

    private func bottone(_ icona: IconaApp) -> some View {
        let accesa = scelta == icona
        return Button {
            scegli(icona)
        } label: {
            VStack(spacing: 8) {
                Image(icona.anteprima)
                    .resizable()
                    .frame(width: 64, height: 64)
                    .clipShape(RoundedRectangle(cornerRadius: 15, style: .continuous))
                    .overlay {
                        RoundedRectangle(cornerRadius: 15, style: .continuous)
                            .strokeBorder(accesa ? Tema.rete : Tema.bordo, lineWidth: accesa ? 3 : 1)
                    }
                    .overlay {
                        if cambio == icona { ProgressView() }
                    }
                Text(icona.nome)
                    .font(Tema.corpo(.footnote, peso: accesa ? .semibold : .regular))
                    .foregroundStyle(accesa ? Tema.testo : Tema.testoTenue)
            }
            .frame(maxWidth: .infinity)
        }
        .buttonStyle(.plain)
        .disabled(cambio != nil)
        .accessibilityLabel(icona.nome)
        .accessibilityAddTraits(accesa ? .isSelected : [])
    }

    private func scegli(_ icona: IconaApp) {
        guard icona != scelta, UIApplication.shared.supportsAlternateIcons else { return }
        cambio = icona
        Task { @MainActor in
            do {
                try await UIApplication.shared.setAlternateIconName(icona.nomeAlternativa)
                scelta = icona
            } catch {
                scelta = IconaApp.attuale
                errore = true
            }
            cambio = nil
        }
    }
}

/// Una funzione di chi amministra che sul telefono non c'è ancora: si fa dal
/// pannello della Casa, nel browser, sulla rete di casa.
struct PaginaDalPannello: View {
    let titolo: String

    var body: some View {
        Avviso(titolo: titolo, testo: Frasi.t("app_ui.dal_pannello"))
            .background(Tema.sfondo)
            .navigationTitle(titolo)
            .navigationBarTitleDisplayMode(.inline)
    }
}
