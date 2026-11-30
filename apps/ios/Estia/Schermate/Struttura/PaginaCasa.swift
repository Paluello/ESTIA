// La pagina della Casa: si apre toccando la piastrella. Persone tonde, Case
// quadrate. Chi ci abita, chi amministra e chi modera, e il pulsante per
// invitare: acceso per chi amministra, spento con l'avviso per gli altri.

import SwiftUI

struct SchermataCasa: View {
    @EnvironmentObject private var casa: Casa
    @EnvironmentObject private var persone: PersoneDellaCasa
    @State private var avviso = false

    var body: some View {
        List {
            Section {
                VStack(spacing: 10) {
                    if let chiave = casa.istanza?.publicKey {
                        Piastrella(chiave: chiave, lato: 88)
                    }
                    Text(casa.nomeIstanza)
                        .font(Tema.titolo(26, relativo: .title))
                        .foregroundStyle(Tema.testo)
                    if let n = casa.istanza?.memberCount {
                        Text(Frasi.n("app_ui.persone", n))
                            .font(Tema.corpo(.footnote))
                            .foregroundStyle(Tema.testoTenue)
                    }
                    if let descrizione = casa.istanza?.description, !descrizione.isEmpty {
                        Text(descrizione)
                            .font(Tema.corpo(.subheadline))
                            .foregroundStyle(Tema.testo)
                    }
                    invita
                        .padding(.top, 6)
                }
                .multilineTextAlignment(.center)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 8)
                .listRowBackground(Color.clear)
            }

            if casa.amministra {
                RichiesteDiIngresso()
            }

            Section(Frasi.t("app_ui.casa.chi_abita")) {
                if persone.persone.isEmpty && !persone.letto {
                    ProgressView().frame(maxWidth: .infinity)
                }
                if persone.daAggiornare {
                    Text(Frasi.t("app_ui.casa.da_aggiornare"))
                        .font(Tema.corpo(.subheadline))
                        .foregroundStyle(Tema.testoTenue)
                }
                ForEach(persone.persone) { p in
                    NavigationLink(value: RiferimentoPersona(username: p.username, instanceKey: nil)) {
                        HStack(spacing: 12) {
                            Avatar(nome: p.displayName, chiave: p.username, lato: 40, foto: p.avatarId)
                            VStack(alignment: .leading, spacing: 1) {
                                Text(p.displayName)
                                    .font(Tema.corpo(.body, peso: .semibold))
                                    .foregroundStyle(Tema.testo)
                                Text("@\(p.username)")
                                    .font(Tema.corpo(.footnote))
                                    .foregroundStyle(Tema.testoTenue)
                            }
                            Spacer(minLength: 8)
                            if p.amministra || p.modera {
                                Text(p.amministra ? Frasi.t("app_ui.ruolo.admin") : Frasi.t("app_ui.ruolo.moderatore"))
                                    .font(Tema.corpo(.caption, peso: .semibold))
                                    .foregroundStyle(Tema.testoAccento)
                                    .padding(.horizontal, 8)
                                    .padding(.vertical, 3)
                                    .background(Tema.sfondoAccento, in: Capsule())
                            }
                        }
                    }
                }
            }
            .listRowBackground(Tema.superficie)
        }
        .listStyle(.insetGrouped)
        .scrollContentBackground(.hidden)
        .sfondoLente(.istanza)
        .navigationTitle(casa.nomeIstanza)
        .navigationBarTitleDisplayMode(.inline)
        .refreshable { await persone.carica(casa) }
        .task { await persone.carica(casa) }
        .alert(Frasi.t("app_ui.solo_admin.titolo"), isPresented: $avviso) {
            Button(Frasi.t("app_ui.ho_capito"), role: .cancel) {}
        } message: {
            Text(persone.avviso(Frasi.t("app_ui.solo_admin.invitare")))
        }
    }

    @ViewBuilder
    private var invita: some View {
        if casa.amministra {
            NavigationLink {
                SchermataInvito()
            } label: {
                Label(Frasi.t("app_ui.invita"), systemImage: "person.badge.plus")
                    .font(Tema.corpo(.subheadline, peso: .semibold))
                    .padding(.horizontal, 8)
            }
            .modifier(PulsantePieno())
        } else {
            Button {
                avviso = true
            } label: {
                Label(Frasi.t("app_ui.invita"), systemImage: "lock.fill")
                    .font(Tema.corpo(.subheadline, peso: .semibold))
                    .padding(.horizontal, 8)
            }
            .modifier(PulsanteChiaro())
            .accessibilityHint(persone.avviso(Frasi.t("app_ui.solo_admin.invitare")))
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
            VStack(spacing: 18) {
                Text(Frasi.t("app_ui.invito.spiega"))
                    .font(Tema.corpo(.subheadline))
                    .foregroundStyle(Tema.testoTenue)
                    .multilineTextAlignment(.center)
                if let invito {
                    if let qr = invito.qr, let immagine = CodiceQR.immagine(qr) {
                        Image(uiImage: immagine)
                            .interpolation(.none)
                            .resizable()
                            .scaledToFit()
                            .frame(maxWidth: 240)
                            .padding(18)
                            .background(Color.white, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
                            .accessibilityLabel(Frasi.t("app_ui.invito.qr"))
                    }
                    // Il QR d'invito (`estia://invito?...`) ha la chiave della
                    // Casa e funziona da ovunque. Il link web porta all'indirizzo
                    // con cui il filo ha raggiunto la Casa, che dall'app è sempre
                    // «localhost»: resta solo per quando il QR manca.
                    let codice = invito.qr ?? invito.joinUrl
                    VStack(alignment: .leading, spacing: 6) {
                        Text(Frasi.t("app_ui.invito.codice"))
                            .font(Tema.corpo(.caption, peso: .semibold))
                            .foregroundStyle(Tema.testoTenue)
                        Text(codice)
                            .font(Tema.corpo(.footnote))
                            .foregroundStyle(Tema.testo)
                            .textSelection(.enabled)
                        Text(Frasi.t("app_ui.invito.come"))
                            .font(Tema.corpo(.caption))
                            .foregroundStyle(Tema.testoTenue)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(14)
                    .background(Tema.superficie, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                    Button {
                        UIPasteboard.general.string = codice
                        copiato = true
                    } label: {
                        Label(
                            copiato ? Frasi.t("comune.copiato_breve") : Frasi.t("comune.copia"),
                            systemImage: copiato ? "checkmark" : "doc.on.doc"
                        )
                        .font(Tema.corpo(.body, peso: .semibold))
                    }
                    .buttonStyle(.bordered)
                    ShareLink(item: Frasi.t("app_ui.invito.messaggio", ["codice": codice])) {
                        Label(Frasi.t("app_ui.invito.manda"), systemImage: "square.and.arrow.up")
                            .font(Tema.corpo(.body, peso: .semibold))
                            .padding(.horizontal, 8)
                    }
                    .modifier(PulsantePieno())
                    Text(Frasi.t("app_ui.invito.vale"))
                        .font(Tema.corpo(.footnote))
                        .foregroundStyle(Tema.testoTenue)
                } else {
                    Button {
                        Task { await crea() }
                    } label: {
                        Text(lavoro ? Frasi.t("app_ui.invito.creo") : Frasi.t("app_ui.invito.crea"))
                            .font(Tema.corpo(.body, peso: .semibold))
                            .padding(.horizontal, 8)
                    }
                    .modifier(PulsantePieno())
                    .disabled(lavoro)
                }
                if let errore {
                    Nota(testo: errore, guasto: true)
                }
            }
            .padding(24)
            .frame(maxWidth: .infinity)
        }
        .background(Tema.sfondo)
        .navigationTitle(Frasi.t("app_ui.invita"))
        .navigationBarTitleDisplayMode(.inline)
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
                            Text("@\(r.username) · " + Frasi.t("inviti.ha_chiesto", ["quando": QuandoPost.breve(r.createdAt)]))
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
                    .controlSize(.small)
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
        .listStyle(.insetGrouped)
        .scrollContentBackground(.hidden)
        .background(Tema.sfondo)
        .navigationTitle(Frasi.t("inviti.chi_ha_chiesto"))
        .navigationBarTitleDisplayMode(.inline)
    }
}
