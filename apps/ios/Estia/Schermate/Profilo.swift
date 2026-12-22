// La scheda Profilo: il proprio profilo, come lo vedono gli altri. Le
// impostazioni non stanno più qui: si aprono dal ≡ in alto a sinistra, da
// ogni scheda, e sono pagine vere una dentro l'altra (studio del 28/11/2026).

import SwiftUI

struct Profilo: View {
    @EnvironmentObject private var casa: Casa
    @EnvironmentObject private var attivita: ContoNotifiche

    var body: some View {
        NavigationStack {
            Group {
                if let io = casa.utente {
                    SchermataPersona(chi: RiferimentoPersona(username: io.username, instanceKey: nil), radice: true)
                } else if casa.irraggiungibile {
                    // Con la Casa spenta si resta qui, con il ≡ in alto per
                    // le impostazioni e l'uscita.
                    VStack(spacing: 16) {
                        Avviso(titolo: Frasi.t("feed.errore_lettura"), testo: Frasi.t("comune.istanza_irraggiungibile"))
                            .frame(maxHeight: 260)
                        Button(Frasi.t("app_chat.riprova")) {
                            Task { await casa.aggiornaUtente() }
                        }
                        .font(Tema.corpo(peso: .semibold))
                    }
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
            .barraEstia(nuove: attivita.nuove)
            .destinazioniEstia()
        }
    }
}

/// Le impostazioni: un elenco a gruppi con le icone colorate, poche voci, il
/// valore attuale a destra. Ogni riga apre una pagina.
struct SchermataImpostazioni: View {
    @EnvironmentObject private var casa: Casa
    @EnvironmentObject private var persone: PersoneDellaCasa
    @AppStorage(InAlto.chiave) private var inAlto: InAlto = .cerca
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
                            Avatar(nome: utente.displayName, chiave: utente.username, lato: 52, foto: utente.avatarId)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(utente.displayName)
                                    .font(Tema.titolo(20, relativo: .title3))
                                    .foregroundStyle(Tema.testo)
                                Text(Frasi.t("app_ui.impostazioni.profilo"))
                                    .font(Tema.corpo(.footnote))
                                    .foregroundStyle(Tema.testoTenue)
                            }
                            Spacer(minLength: 0)
                            Image(systemName: "chevron.right")
                                .font(.footnote.weight(.semibold))
                                .foregroundStyle(Tema.testoTenue)
                        }
                        .padding(.vertical, 4)
                    }
                    .buttonStyle(.plain)
                }
                .listRowBackground(Tema.superficie)
            }

            Section(Frasi.t("app_ui.impostazioni.tu")) {
                NavigationLink {
                    SchermataPresenza()
                } label: {
                    RigaImpostazione(titolo: Frasi.t("sezioni.presenza"), simbolo: "lock.fill", colore: Tema.rete,
                                     valore: profilo?.presence.breve)
                }
                NavigationLink {
                    ElencoDispositivi(cambiato: { conta($0) })
                } label: {
                    RigaImpostazione(titolo: Frasi.t("app_dispositivi.titolo"), simbolo: "key.fill", colore: Tema.bene,
                                     valore: inAttesa ? Frasi.t("chiavi.in_attesa.titolo")
                                         : richieste > 0 ? "\(richieste)" : nil)
                }
            }
            .listRowBackground(Tema.superficie)

            Section(Frasi.t("app_ui.impostazioni.casa")) {
                NavigationLink(value: PaginaEstia.casa) {
                    HStack(spacing: 12) {
                        if let chiave = casa.istanza?.publicKey {
                            Piastrella(chiave: chiave, lato: 30)
                        }
                        Text(casa.nomeIstanza)
                            .font(Tema.corpo())
                            .foregroundStyle(Tema.testo)
                        Spacer(minLength: 8)
                        if let n = casa.istanza?.memberCount {
                            Text(Frasi.n("app_ui.persone", n))
                                .font(Tema.corpo(.subheadline))
                                .foregroundStyle(Tema.testoTenue)
                        }
                    }
                }
                rigaAmministrazione(
                    titolo: Frasi.t("app_ui.invita"), simbolo: "person.badge.plus", colore: Tema.accentoForte,
                    azione: Frasi.t("app_ui.solo_admin.invitare")
                ) {
                    SchermataInvito()
                }
                rigaAmministrazione(
                    titolo: Frasi.t("inviti.chi_ha_chiesto"), simbolo: "person.crop.circle.badge.questionmark",
                    colore: Tema.bene, azione: Frasi.t("app_ui.solo_admin.accogliere")
                ) {
                    SchermataRichieste()
                }
                rigaAmministrazione(
                    titolo: Frasi.t("app_ui.rete_estia"), simbolo: "point.3.connected.trianglepath.dotted",
                    colore: Tema.testoRete, azione: Frasi.t("app_ui.solo_admin.rete")
                ) {
                    PaginaDalPannello(titolo: Frasi.t("app_ui.rete_estia"))
                }
                rigaAmministrazione(
                    titolo: Frasi.t("app_ui.backup"), simbolo: "externaldrive.fill", colore: Tema.testoTenue,
                    azione: Frasi.t("app_ui.solo_admin.backup")
                ) {
                    PaginaDalPannello(titolo: Frasi.t("app_ui.backup"))
                }
            }
            .listRowBackground(Tema.superficie)

            Section(Frasi.t("app_ui.impostazioni.app")) {
                NavigationLink(value: PaginaEstia.navigazione) {
                    RigaImpostazione(titolo: Frasi.t("app_ui.navigazione"), simbolo: "dock.rectangle", colore: Tema.testoTenue,
                                     valore: inAlto == .cerca ? Frasi.t("nav.cerca") : Frasi.t("nav.notifiche"))
                }
                NavigationLink(value: PaginaEstia.icona) {
                    RigaImpostazione(titolo: Frasi.t("app_ui.icona"), simbolo: "app.fill", colore: Tema.rete,
                                     valore: IconaApp.attuale.nome)
                }
                NavigationLink(destination: SchermataDiagnostica()) {
                    RigaImpostazione(titolo: Frasi.t("app_ui.diagnostica"), simbolo: "stethoscope", colore: Tema.testoTenue)
                }
            }
            .listRowBackground(Tema.superficie)

            Section {
                NavigationLink(destination: SchermataPassword()) {
                    RigaImpostazione(titolo: Frasi.t("account.password.titolo"), simbolo: "key", colore: Tema.testoTenue)
                }
                NavigationLink(destination: SchermataEliminaAccount()) {
                    RigaImpostazione(titolo: Frasi.t("account.elimina.titolo"), simbolo: "person.crop.circle.badge.xmark", colore: Tema.pericolo)
                }
            }
            .listRowBackground(Tema.superficie)

            Section {
                Button(Frasi.t("dispositivi.esci_da_questo"), role: .destructive) {
                    Task {
                        rischio = await casa.rischioDiUscire()
                        chiediConferma = true
                    }
                }
                .font(Tema.corpo())
            }
            .listRowBackground(Tema.superficie)
        }
        .listStyle(.insetGrouped)
        .scrollContentBackground(.hidden)
        .background(Tema.sfondo)
        .navigationTitle(Frasi.t("nav.impostazioni"))
        .navigationBarTitleDisplayMode(.large)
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
        titolo: String, simbolo: String, colore: Color, azione: String,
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

/// Impostazioni → Navigazione: che cosa sta in alto a destra, e i gesti della
/// bacheca. L'anteprima mostra subito dove va la voce che non sta in alto.
struct SchermataNavigazione: View {
    @AppStorage(InAlto.chiave) private var inAlto: InAlto = .cerca
    @AppStorage(PreferenzeNavigazione.scorriLente) private var scorriLente = true
    @AppStorage(Lente.chiave) private var lente: Lente = .istanza

    var body: some View {
        List {
            Section {
                Picker(selection: $inAlto) {
                    Label(Frasi.t("nav.cerca"), systemImage: "magnifyingglass").tag(InAlto.cerca)
                    Label(Frasi.t("nav.notifiche"), systemImage: "bell").tag(InAlto.notifiche)
                } label: {
                    EmptyView()
                }
                .pickerStyle(.inline)
                .labelsHidden()
            } header: {
                Text(Frasi.t("app_ui.navigazione.in_alto"))
            } footer: {
                VStack(alignment: .leading, spacing: 12) {
                    anteprima
                    Text(Frasi.t("app_ui.navigazione.in_alto.nota"))
                }
                .padding(.top, 8)
            }
            Section(Frasi.t("app_ui.navigazione.bacheca")) {
                Toggle(Frasi.t("app_ui.navigazione.scorri"), isOn: $scorriLente)
                    .tint(Tema.bene)
            }
        }
        .font(Tema.corpo())
        .listStyle(.insetGrouped)
        .scrollContentBackground(.hidden)
        .background(Tema.sfondo)
        .navigationTitle(Frasi.t("app_ui.navigazione"))
        .navigationBarTitleDisplayMode(.inline)
    }

    /// La barra in alto e quella in basso, in piccolo.
    private var anteprima: some View {
        VStack(spacing: 10) {
            HStack {
                Image(systemName: "line.3.horizontal")
                Spacer()
                Text("\(Frasi.t("app_ui.casa")) | \(Frasi.t("app_ui.rete"))")
                    .font(Tema.corpo(.caption, peso: .semibold))
                Spacer()
                Image(systemName: inAlto == .cerca ? "magnifyingglass" : "bell")
                    .foregroundStyle(Tema.segno(lente))
            }
            HStack {
                Image(systemName: "house")
                Spacer()
                Image(systemName: "paperplane")
                Spacer()
                Image(systemName: "plus")
                Spacer()
                Image(systemName: inAlto == .cerca ? "bell" : "magnifyingglass")
                    .foregroundStyle(Tema.segno(lente))
                Spacer()
                Image(systemName: "person")
            }
            .padding(.horizontal, 18)
            .frame(height: 44)
            .background(Tema.superficie, in: Capsule())
        }
        .font(.body)
        .foregroundStyle(Tema.testo)
        .padding(14)
        .background(Tema.superficie2, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .accessibilityHidden(true)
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
        }
        .font(Tema.corpo())
        .listStyle(.insetGrouped)
        .scrollContentBackground(.hidden)
        .background(Tema.sfondo)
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
