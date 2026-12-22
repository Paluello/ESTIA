// La pagina della Casa: si apre toccando la piastrella. In cima il suo
// pavimento con la targa; sotto chi ci abita, le Case vicine e, per chi
// amministra, gli inviti e chi aspetta alla porta.

import SwiftUI

struct SchermataCasa: View {
    @EnvironmentObject private var casa: Casa
    @EnvironmentObject private var persone: PersoneDellaCasa
    @State private var avviso = false
    @State private var tutte = false
    @State private var vicine: [CasaVicina] = []

    /// Quante persone si vedono prima di «Mostra tutte».
    private static let prime = 5

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                TestataCasa(nome: casa.nomeIstanza, chiave: casa.istanza?.publicKey)
                VStack(alignment: .leading, spacing: 28) {
                    if let descrizione = casa.istanza?.description, !descrizione.isEmpty {
                        Text(descrizione)
                            .font(Tema.misura(19))
                            .lineSpacing(4)
                            .foregroundStyle(Tema.testo)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    invita
                    abitanti
                    if !vicine.isEmpty { caseVicine }
                }
                .padding(.horizontal, 16)
                .padding(.top, 22)
                .padding(.bottom, 40)
                .colonna()
            }
        }
        .ignoresSafeArea(edges: .top)
        .background(Tema.sfondo)
        .navigationTitle(casa.nomeIstanza)
        .navigationBarTitleDisplayMode(.inline)
        .soloIndietro()
        .refreshable { await carica() }
        .task { await carica() }
        .alert(Frasi.t("app_ui.solo_admin.titolo"), isPresented: $avviso) {
            Button(Frasi.t("app_ui.ho_capito"), role: .cancel) {}
        } message: {
            Text(persone.avviso(Frasi.t("app_ui.solo_admin.invitare")))
        }
    }

    private func carica() async {
        async let elenco: Void = persone.carica(casa)
        vicine = await CaseVicine.leggi(casa)
        await elenco
    }

    @ViewBuilder
    private var invita: some View {
        if casa.amministra {
            VStack(spacing: 10) {
                NavigationLink(value: PaginaEstia.invito) {
                    Text(Frasi.t("app_ui.invita"))
                }
                .buttonStyle(PulsanteLargoScuro())
                NavigationLink {
                    SchermataRichieste()
                } label: {
                    Text(Frasi.t("inviti.chi_ha_chiesto"))
                }
                .buttonStyle(PulsanteLargoTenue())
            }
        } else {
            Button {
                avviso = true
            } label: {
                Label(Frasi.t("app_ui.invita"), systemImage: "lock.fill")
            }
            .buttonStyle(PulsanteLargoTenue())
            .accessibilityHint(persone.avviso(Frasi.t("app_ui.solo_admin.invitare")))
        }
    }

    private var abitanti: some View {
        VStack(alignment: .leading, spacing: 6) {
            TitoloSezione(persone.persone.isEmpty
                ? Frasi.t("app_ui.casa.chi_abita")
                : Frasi.n("app_ui.persone", persone.persone.count))
            if persone.persone.isEmpty && !persone.letto {
                ProgressView().frame(maxWidth: .infinity)
            }
            if persone.daAggiornare {
                Text(Frasi.t("app_ui.casa.da_aggiornare"))
                    .font(Tema.corpo(.subheadline))
                    .foregroundStyle(Tema.testoTenue)
            }
            ForEach(tutte ? persone.persone : Array(persone.persone.prefix(Self.prime))) { p in
                RigaDiPersona(
                    chi: RiferimentoPersona(username: p.username, instanceKey: nil),
                    nome: p.displayName, foto: p.avatarId,
                    nota: p.amministra ? Frasi.t("app_ui.ruolo.admin")
                        : p.modera ? Frasi.t("app_ui.ruolo.moderatore") : nil
                )
            }
            if persone.persone.count > Self.prime {
                Button(tutte ? Frasi.t("app_ui.mostra_meno") : Frasi.t("app_ui.mostra_tutte")) {
                    withAnimation(.snappy(duration: 0.25)) { tutte.toggle() }
                }
                .buttonStyle(.plain)
                .font(Tema.corpo(.callout, peso: .bold))
                .foregroundStyle(Tema.testo)
                .frame(minHeight: 50)
            }
        }
    }

    private var caseVicine: some View {
        VStack(alignment: .leading, spacing: 12) {
            TitoloSezione(Frasi.t("app_ui.case_vicine"))
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 12, alignment: .top), count: 4), spacing: 16) {
                ForEach(vicine) { v in
                    NavigationLink(value: PaginaEstia.vicina(v)) {
                        VStack(alignment: .leading, spacing: 7) {
                            Color.clear
                                .aspectRatio(1, contentMode: .fit)
                                .overlay {
                                    GeometryReader { spazio in
                                        Piastrella(chiave: v.chiave, lato: spazio.size.width)
                                    }
                                }
                            Text(v.nome)
                                .font(Tema.misura(14.5, relativo: .subheadline))
                                .foregroundStyle(Tema.testo)
                                .multilineTextAlignment(.leading)
                                .lineLimit(2)
                        }
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }
}

/// Una persona in un elenco piano: si apre il suo profilo.
struct RigaDiPersona: View {
    let chi: RiferimentoPersona
    let nome: String
    var foto: String?
    var nota: String?

    var body: some View {
        NavigationLink(value: chi) {
            VStack(spacing: 0) {
                HStack(spacing: 12) {
                    Avatar(nome: nome, chiave: chi.username, lato: 40, foto: foto)
                    Text(nome)
                        .font(Tema.corpo())
                        .foregroundStyle(Tema.testo)
                        .lineLimit(1)
                    Spacer(minLength: 8)
                    if let nota {
                        Text(nota)
                            .font(Tema.corpo(.subheadline))
                            .foregroundStyle(Tema.testoTenue)
                            .lineLimit(1)
                    }
                    Freccetta()
                }
                .padding(.vertical, 9)
                Divider().overlay(Tema.bordo)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

extension View {
    /// La barra in alto resta, trasparente, col solo pulsante per tornare: il
    /// pavimento le passa sotto.
    func soloIndietro() -> some View {
        toolbarBackground(.hidden, for: .navigationBar)
            .toolbar {
                ToolbarItem(placement: .principal) { Color.clear.frame(width: 1, height: 1) }
            }
    }
}

/// Un invito nuovo, per chi amministra: il QR da inquadrare con l'app (a
/// rete accesa) e il link da mandare. Vale una volta e per una settimana.
struct SchermataInvito: View {
    @EnvironmentObject private var casa: Casa
    @State private var invito: InvitoCreato?
    @State private var errore: String?
    @State private var lavoro = false
    @State private var copiato = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                TestataCasa(nome: casa.nomeIstanza, chiave: casa.istanza?.publicKey, altezza: 280)
                VStack(alignment: .leading, spacing: 16) {
                    Text(Frasi.t("app_ui.invito.titolo"))
                        .font(Tema.titolo(31, relativo: .largeTitle))
                        .tracking(-0.5)
                        .foregroundStyle(Tema.testo)
                        .fixedSize(horizontal: false, vertical: true)
                    Text(Frasi.t("app_ui.invito.spiega") + " " + Frasi.t("app_ui.invito.vale"))
                        .font(Tema.misura(18))
                        .lineSpacing(3)
                        .foregroundStyle(Tema.testo)
                        .fixedSize(horizontal: false, vertical: true)
                    if let invito {
                        fatto(invito)
                    } else {
                        Button(lavoro ? Frasi.t("app_ui.invito.creo") : Frasi.t("app_ui.invito.crea")) {
                            Task { await crea() }
                        }
                        .buttonStyle(PulsanteLargoScuro())
                        .disabled(lavoro)
                    }
                    if let errore {
                        Nota(testo: errore, guasto: true)
                    }
                }
                .padding(.horizontal, 16)
                .padding(.top, 26)
                .padding(.bottom, 40)
                .colonna()
            }
        }
        .ignoresSafeArea(edges: .top)
        .background(Tema.sfondo)
        .navigationTitle(Frasi.t("app_ui.invita"))
        .navigationBarTitleDisplayMode(.inline)
        .soloIndietro()
    }

    /// Il QR d'invito (`estia://invito?...`) ha la chiave della Casa e funziona
    /// da ovunque. Il link web porta all'indirizzo con cui il filo ha raggiunto
    /// la Casa, che dall'app è sempre «localhost»: resta solo per quando il QR
    /// manca.
    @ViewBuilder
    private func fatto(_ invito: InvitoCreato) -> some View {
        let codice = invito.qr ?? invito.joinUrl
        if let qr = invito.qr, let immagine = CodiceQR.immagine(qr) {
            Image(uiImage: immagine)
                .interpolation(.none)
                .resizable()
                .scaledToFit()
                .frame(maxWidth: 220)
                .padding(18)
                // Il QR vuole il suo bianco anche di notte.
                .background(Color.white, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
                .frame(maxWidth: .infinity)
                .accessibilityLabel(Frasi.t("app_ui.invito.qr"))
        }
        Text(codice)
            .font(Tema.corpo(.callout, peso: .bold))
            .foregroundStyle(Tema.testo)
            .lineLimit(1)
            .truncationMode(.middle)
            .textSelection(.enabled)
            .padding(16)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Tema.superficie2, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            .accessibilityLabel(Frasi.t("app_ui.invito.codice"))
        Text(Frasi.t("app_ui.invito.come"))
            .font(Tema.corpo(.subheadline))
            .foregroundStyle(Tema.testoTenue)
            .fixedSize(horizontal: false, vertical: true)
        ShareLink(item: Frasi.t("app_ui.invito.messaggio", ["codice": codice])) {
            Text(Frasi.t("app_ui.invito.manda"))
        }
        .buttonStyle(PulsanteLargoScuro())
        Button(copiato ? Frasi.t("comune.copiato_breve") : Frasi.t("comune.copia")) {
            UIPasteboard.general.string = codice
            copiato = true
        }
        .buttonStyle(PulsanteLargoTenue())
    }

    private func crea() async {
        lavoro = true
        defer { lavoro = false }
        do {
            invito = try await casa.chiedi(
                InvitoCreato.self, "POST", "/api/v1/admin/invites",
                corpo: NuovoInvito(maxUses: 1, expiresInHours: 24 * 7)
            )
            errore = nil
        } catch {
            errore = Frasi.errore(error, ripiego: Frasi.t("comune.non_ha_funzionato"))
        }
    }
}

/// Chi ha aperto un invito e aspetta di entrare: solo chi amministra lo vede,
/// e decide qui. Un invito non fa entrare nessuno da solo.
struct RichiesteDiIngresso: View {
    @EnvironmentObject private var casa: Casa
    @EnvironmentObject private var persone: PersoneDellaCasa
    @State private var richieste: [RichiestaIngresso] = []
    @State private var letto = false
    @State private var lavoro: String?
    @State private var esito: String?
    @State private var guasto = false

    var body: some View {
        Section {
            if let esito {
                Text(esito)
                    .font(Tema.corpo(.subheadline))
                    .foregroundStyle(guasto ? Tema.pericolo : Tema.bene)
            }
            if richieste.isEmpty {
                if letto {
                    Text(Frasi.t("inviti.nessuno_aspetta"))
                        .font(Tema.corpo(.subheadline))
                        .foregroundStyle(Tema.testoTenue)
                } else {
                    ProgressView().frame(maxWidth: .infinity)
                }
            }
            ForEach(richieste) { r in
                VStack(alignment: .leading, spacing: 8) {
                    HStack(spacing: 12) {
                        Avatar(nome: r.displayName, chiave: r.username, lato: 40)
                        VStack(alignment: .leading, spacing: 1) {
                            Text(r.displayName)
                                .font(Tema.corpo(.body, peso: .semibold))
                                .foregroundStyle(Tema.testo)
                            Text("@\(r.username), " + Frasi.t("inviti.ha_chiesto", ["quando": QuandoPost.breve(r.createdAt)]))
                                .font(Tema.corpo(.footnote))
                                .foregroundStyle(Tema.testoTenue)
                        }
                    }
                    if !r.message.isEmpty {
                        Text("«\(r.message)»")
                            .font(Tema.corpo(.subheadline))
                            .foregroundStyle(Tema.testo)
                    }
                    HStack(spacing: 8) {
                        Button(lavoro == "si:" + r.id ? Frasi.t("inviti.apro") : Frasi.t("inviti.fai_entrare")) {
                            Task { await decidi(r, si: true) }
                        }
                        .modifier(PulsantePieno())
                        Button(lavoro == "no:" + r.id ? Frasi.t("inviti.rifiuto_richiesta") : Frasi.t("profilo.rifiuta")) {
                            Task { await decidi(r, si: false) }
                        }
                        .modifier(PulsanteChiaro())
                    }
                    .font(Tema.corpo(.footnote, peso: .semibold))
                    .controlSize(.regular)
                    .disabled(lavoro != nil)
                }
                .padding(.vertical, 4)
            }
        } header: {
            Text(Frasi.t("inviti.chi_ha_chiesto"))
        }
        .listRowBackground(Tema.superficie)
        .task { await leggi() }
    }

    private func leggi() async {
        if let lette = try? await casa.chiedi(RichiesteIngresso.self, "GET", "/api/v1/admin/join-requests?status=pending") {
            richieste = lette.requests
        }
        letto = true
    }

    private func decidi(_ r: RichiestaIngresso, si: Bool) async {
        lavoro = (si ? "si:" : "no:") + r.id
        defer { lavoro = nil }
        let azione = si ? "approve" : "reject"
        do {
            try await casa.esegui("POST", "/api/v1/admin/join-requests/\(Percorso.pezzo(r.id))/\(azione)")
            esito = si ? Frasi.t("inviti.entrato", ["nome": r.displayName]) : Frasi.t("inviti.rifiutata")
            guasto = false
            richieste.removeAll { $0.id == r.id }
            await persone.carica(casa)
        } catch {
            esito = Frasi.errore(error, ripiego: Frasi.t("inviti.non_ha_funzionato"))
            guasto = true
        }
    }
}

/// Le richieste d'ingresso in una pagina sola, dalle Impostazioni.
struct SchermataRichieste: View {
    var body: some View {
        List {
            RichiesteDiIngresso()
        }
        .listStyle(.plain)
        .colonnaDiElenco()
        .scrollContentBackground(.hidden)
        .background(Tema.sfondo)
        .navigationTitle(Frasi.t("inviti.chi_ha_chiesto"))
        .navigationBarTitleDisplayMode(.inline)
    }
}
