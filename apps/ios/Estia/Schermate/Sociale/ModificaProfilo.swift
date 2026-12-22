// Modificare il proprio profilo (`ModificaProfilo.tsx`): il nome che si
// mostra e la biografia. Il nome utente non cambia mai: è l'identità con cui
// ti conoscono qui e sulle altre istanze. Fin dove arrivi — dentro o fuori da
// EstiaNet, privato o pubblico — sta in «Chi ti trova, chi ti segue»
// (`impostazioni/Presenza.tsx`), raggiungibile da qui e dalle impostazioni.

import PhotosUI
import SwiftUI

struct SchermataModificaProfilo: View {
    @EnvironmentObject private var casa: Casa
    @Environment(\.dismiss) private var chiudi
    var salvato: () -> Void = {}

    static let massimoBio = 500
    static let massimoNome = 100

    @State private var profilo: MioProfilo?
    @State private var nome = ""
    @State private var bio = ""
    @State private var errore: String?
    @State private var salvo = false
    @State private var sceltaFoto: PhotosPickerItem?
    @State private var cambioFoto = false

    private var cambiato: Bool {
        guard let profilo else { return false }
        return nome != profilo.displayName || bio != profilo.bio
    }

    var body: some View {
        NavigationStack {
            Form {
                if let profilo {
                    Section {
                        VStack(spacing: 8) {
                            Avatar(nome: nome.isEmpty ? profilo.displayName : nome, chiave: profilo.username,
                                   lato: 88, foto: profilo.avatarId)
                            HStack(spacing: 16) {
                                PhotosPicker(selection: $sceltaFoto, matching: .images) {
                                    Text(cambioFoto ? "…" : profilo.avatarId == nil
                                        ? Frasi.t("modifica.foto.aggiungi") : Frasi.t("modifica.foto.cambia"))
                                        .font(Tema.corpo(.subheadline, peso: .semibold))
                                        .foregroundStyle(Tema.testo)
                                }
                                .buttonStyle(.borderless)
                                .disabled(cambioFoto)
                                if profilo.avatarId != nil {
                                    Button(Frasi.t("modifica.foto.togli"), role: .destructive) {
                                        Task { await togliFoto() }
                                    }
                                    .font(Tema.corpo(.subheadline, peso: .semibold))
                                    .buttonStyle(.borderless)
                                    .disabled(cambioFoto)
                                }
                            }
                        }
                        .frame(maxWidth: .infinity)
                        .listRowBackground(Color.clear)
                        .onChange(of: sceltaFoto) { _, scelta in
                            guard let scelta else { return }
                            sceltaFoto = nil
                            Task { await cambiaFoto(scelta) }
                        }
                    }
                    if let errore {
                        Section {
                            Text(errore)
                                .font(Tema.corpo(.subheadline))
                                .foregroundStyle(Tema.pericolo)
                        }
                        .listRowBackground(Tema.sfondoPericolo)
                    }
                    Section {
                        TextField(Frasi.t("modifica.nome"), text: $nome)
                            .font(Tema.corpo())
                            .textContentType(.name)
                            .onChange(of: nome) { _, nuovo in
                                if nuovo.count > Self.massimoNome { nome = String(nuovo.prefix(Self.massimoNome)) }
                            }
                    } header: {
                        Text(Frasi.t("modifica.nome")).font(Tema.corpo(.footnote, peso: .semibold))
                    }
                    .listRowBackground(Tema.rigaGruppo)
                    Section {
                        Text("@\(profilo.username)")
                            .font(Tema.corpo())
                            .foregroundStyle(Tema.testoTenue)
                    } header: {
                        Text(Frasi.t("comune.nome_utente")).font(Tema.corpo(.footnote, peso: .semibold))
                    } footer: {
                        Text(Frasi.t("modifica.utente_aiuto")).font(Tema.corpo(.footnote))
                    }
                    .listRowBackground(Tema.rigaGruppo)
                    Section {
                        TextField(Frasi.t("modifica.bio"), text: $bio, axis: .vertical)
                            .font(Tema.corpo())
                            .lineLimit(3...8)
                            .onChange(of: bio) { _, nuovo in
                                if nuovo.count > Self.massimoBio { bio = String(nuovo.prefix(Self.massimoBio)) }
                            }
                    } header: {
                        Text(Frasi.t("modifica.bio")).font(Tema.corpo(.footnote, peso: .semibold))
                    } footer: {
                        Text(Frasi.t("modifica.bio_rimasti", ["n": "\(Self.massimoBio - bio.count)"]))
                            .font(Tema.corpo(.footnote))
                    }
                    .listRowBackground(Tema.rigaGruppo)
                    Section {
                        NavigationLink {
                            SchermataPresenza()
                        } label: {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(Frasi.t("sezioni.presenza"))
                                    .font(Tema.corpo())
                                Text(profilo.presence.breve)
                                    .font(Tema.corpo(.footnote))
                                    .foregroundStyle(Tema.testoTenue)
                            }
                        }
                    } footer: {
                        Text(Frasi.t("modifica.presenza.nota")).font(Tema.corpo(.footnote))
                    }
                    .listRowBackground(Tema.rigaGruppo)
                } else if let errore {
                    Text(errore)
                        .font(Tema.corpo())
                        .foregroundStyle(Tema.pericolo)
                } else {
                    ProgressView(Frasi.t("comune.carico"))
                        .font(Tema.corpo())
                        .frame(maxWidth: .infinity)
                        .listRowBackground(Color.clear)
                }
            }
            .colonnaDiElenco()
            .scrollContentBackground(.hidden)
            .background(Tema.fondoGruppi)
            .navigationTitle(Frasi.t("modifica.titolo"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(Frasi.t("comune.annulla")) { chiudi() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button {
                        Task { await salva() }
                    } label: {
                        if salvo {
                            ProgressView()
                        } else {
                            Text(Frasi.t("modifica.fine")).font(Tema.corpo(.body, peso: .semibold))
                        }
                    }
                    .modifier(PulsantePieno())
                    .disabled(!cambiato || salvo)
                }
            }
            .task { await carica() }
        }
        .interactiveDismissDisabled(cambiato)
    }

    private func carica() async {
        do {
            let mio = try await casa.chiedi(MioProfilo.self, "GET", "/api/v1/profile")
            profilo = mio
            nome = mio.displayName
            bio = mio.bio
            errore = nil
        } catch {
            errore = Frasi.errore(error, ripiego: Frasi.t("comune.non_ha_funzionato"))
        }
    }

    /// La foto si cambia subito, non con «Fine»: è un file, non un campo.
    private func cambiaFoto(_ scelta: PhotosPickerItem) async {
        cambioFoto = true
        errore = nil
        defer { cambioFoto = false }
        do {
            guard let grezzi = try await scelta.loadTransferable(type: Data.self),
                  let pronta = Immagini.preparaQuadrata(grezzi)
            else {
                errore = Frasi.t("modifica.foto.errore")
                return
            }
            let caricata = try await casa.caricaImmagine(pronta, tipo: "image/jpeg")
            let messa = try await casa.chiedi(
                AvatarMesso.self, "PUT", "/api/v1/profile/avatar", corpo: CambioAvatar(mediaId: caricata.id)
            )
            profilo?.avatarId = messa.avatarId
            await casa.aggiornaUtente()
        } catch {
            errore = Frasi.errore(error, ripiego: Frasi.t("modifica.foto.errore"))
        }
    }

    private func togliFoto() async {
        cambioFoto = true
        errore = nil
        defer { cambioFoto = false }
        do {
            try await casa.esegui("DELETE", "/api/v1/profile/avatar")
            profilo?.avatarId = nil
            await casa.aggiornaUtente()
        } catch {
            errore = Frasi.errore(error, ripiego: Frasi.t("modifica.foto.errore"))
        }
    }

    private func salva() async {
        guard let profilo else { return }
        salvo = true
        errore = nil
        defer { salvo = false }
        do {
            // Presenza e follow aperti si rimandano com'erano: qui non si toccano.
            _ = try await casa.chiedi(
                MioProfilo.self, "PUT", "/api/v1/profile",
                corpo: CambioProfilo(bio: bio, presence: profilo.presence, openFollows: profilo.openFollows,
                                     displayName: nome.trimmingCharacters(in: .whitespacesAndNewlines))
            )
            await casa.aggiornaUtente()
            salvato()
            chiudi()
        } catch {
            errore = Frasi.errore(error, ripiego: Frasi.t("modifica.errore"))
        }
    }
}

/// Chi ti trova e chi ti segue: il profilo sulla Casa (privato o pubblico),
/// il profilo di rete, l'ingresso in EstiaNet, chi segui.
struct SchermataPresenza: View {
    @EnvironmentObject private var casa: Casa
    @EnvironmentObject private var sociale: Sociale

    enum Visibilita: String, CaseIterable, Identifiable {
        case privato, pubblico
        var id: String { rawValue }
    }

    @State private var profilo: MioProfilo?
    @State private var retePreferita: Visibilita = .privato
    @State private var lavoro: String?
    @State private var errore: String?
    @State private var esito: String?

    var body: some View {
        Form {
            if let errore {
                Section { Text(errore).font(Tema.corpo(.subheadline)).foregroundStyle(Tema.pericolo) }
                    .listRowBackground(Tema.sfondoPericolo)
            }
            if let esito {
                Section { Text(esito).font(Tema.corpo(.subheadline)) }
                    .listRowBackground(Tema.rigaGruppo)
            }
            if let profilo {
                vogliono
                Section {
                    scelta(Frasi.t("presenza.privato"), nota: Frasi.t("presenza.privato.nota"),
                           scelto: !profilo.openFollows, lavoro: "istanza:privato") {
                        await salva(presenza: profilo.presence, aperti: false, "istanza:privato")
                    }
                    scelta(Frasi.t("presenza.pubblico"), nota: Frasi.t("presenza.istanza.pubblico.nota"),
                           scelto: profilo.openFollows, lavoro: "istanza:pubblico") {
                        await salva(presenza: profilo.presence, aperti: true, "istanza:pubblico")
                    }
                } header: {
                    Label(Frasi.t("modo.istanza"), systemImage: "house")
                        .font(Tema.corpo(.footnote, peso: .semibold))
                } footer: {
                    Text(Frasi.t("presenza.istanza.intro")).font(Tema.corpo(.footnote))
                }
                .listRowBackground(Tema.rigaGruppo)

                let dentro = profilo.presence.inEstiaNet
                let rete: Visibilita = dentro ? (profilo.presence == .presentePubblico ? .pubblico : .privato) : retePreferita
                Section {
                    scelta(Frasi.t("presenza.privato"), nota: Frasi.t("presenza.privato.nota"),
                           scelto: rete == .privato, lavoro: "rete:privato") {
                        retePreferita = .privato
                        if dentro { await salva(presenza: .presentePrivato, aperti: profilo.openFollows, "rete:privato") }
                    }
                    scelta(Frasi.t("presenza.pubblico"), nota: Frasi.t("presenza.rete.pubblico.nota"),
                           scelto: rete == .pubblico, lavoro: "rete:pubblico") {
                        retePreferita = .pubblico
                        if dentro { await salva(presenza: .presentePubblico, aperti: profilo.openFollows, "rete:pubblico") }
                    }
                } header: {
                    Label(Frasi.t("modo.rete"), systemImage: "globe")
                        .font(Tema.corpo(.footnote, peso: .semibold))
                } footer: {
                    Text(Frasi.t("presenza.rete.intro") + (dentro ? "" : Frasi.t("presenza.rete.solo_preferenza")))
                        .font(Tema.corpo(.footnote))
                }
                .listRowBackground(Tema.rigaGruppo)

                Section {
                    Text(dentro ? Frasi.t("presenza.estianet.dentro") : Frasi.t("presenza.estianet.fuori"))
                        .font(Tema.corpo(.subheadline))
                        .foregroundStyle(Tema.testo)
                    Button {
                        Task {
                            if dentro {
                                retePreferita = rete
                                await salva(presenza: .nonPresente, aperti: profilo.openFollows, "estianet:esci")
                            } else {
                                await salva(presenza: retePreferita == .pubblico ? .presentePubblico : .presentePrivato,
                                            aperti: profilo.openFollows, "estianet:entra")
                            }
                        }
                    } label: {
                        Text(lavoro == "estianet:esci" ? Frasi.t("presenza.esco_estianet")
                            : lavoro == "estianet:entra" ? Frasi.t("presenza.entro_estianet")
                            : dentro ? Frasi.t("presenza.esci_estianet") : Frasi.t("presenza.entra_estianet"))
                            .font(Tema.corpo(.body, peso: .semibold))
                            .foregroundStyle(dentro ? Tema.pericolo : Tema.testo)
                    }
                    .disabled(lavoro != nil)
                } header: {
                    Label(Frasi.t("sezioni.estianet"), systemImage: "network")
                        .font(Tema.corpo(.footnote, peso: .semibold))
                }
                .listRowBackground(Tema.rigaGruppo)

                seguiti
            } else {
                ProgressView(Frasi.t("comune.carico"))
                    .font(Tema.corpo())
                    .frame(maxWidth: .infinity)
                    .listRowBackground(Color.clear)
            }
        }
        .colonnaDiElenco()
        .scrollContentBackground(.hidden)
        .background(Tema.fondoGruppi)
        .navigationTitle(Frasi.t("sezioni.presenza"))
        .navigationBarTitleDisplayMode(.inline)
        .refreshable { await carica() }
        .task { await carica() }
    }

    private func scelta(
        _ titolo: String, nota: String, scelto: Bool, lavoro id: String,
        _ azione: @escaping () async -> Void
    ) -> some View {
        Button {
            guard !scelto, lavoro == nil else { return }
            Task { await azione() }
        } label: {
            HStack(alignment: .top, spacing: 12) {
                Image(systemName: scelto ? "checkmark.circle.fill" : "circle")
                    .foregroundStyle(scelto ? Tema.testo : Tema.testoTenue)
                    .font(.title3)
                VStack(alignment: .leading, spacing: 2) {
                    Text(lavoro == id ? "\(titolo)…" : titolo)
                        .font(Tema.corpo(.body, peso: .semibold))
                        .foregroundStyle(Tema.testo)
                    Text(nota)
                        .font(Tema.corpo(.footnote))
                        .foregroundStyle(Tema.testoTenue)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
        }
        .buttonStyle(.plain)
        .disabled(lavoro != nil && lavoro != id)
        .accessibilityAddTraits(scelto ? .isSelected : [])
    }

    @ViewBuilder
    private var vogliono: some View {
        let inAttesa = sociale.relazioni?.followers.filter { $0.state == "in_attesa" } ?? []
        if !inAttesa.isEmpty {
            Section {
                ForEach(inAttesa) { f in
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("@\(f.username)").font(Tema.corpo(.body, peso: .semibold))
                            Text(f.instanceKey == "locale"
                                ? Frasi.t("presenza.da_questa_istanza")
                                : Frasi.t("presenza.da_altra_istanza", ["chiave": String(f.instanceKey.prefix(16))]))
                                .font(Tema.corpo(.caption))
                                .foregroundStyle(Tema.testoTenue)
                        }
                        Spacer(minLength: 8)
                        Button(lavoro == "accetta:\(f.id)" ? Frasi.t("presenza.accetto") : Frasi.t("presenza.accetta")) {
                            Task { await decidi("accetta:\(f.id)", Frasi.t("presenza.ora_ti_segue", ["nome": f.username])) {
                                try await casa.esegui("POST", "/api/v1/profile/followers/\(Percorso.pezzo(f.id))/accetta")
                            } }
                        }
                        .modifier(PulsantePieno())
                        .controlSize(.small)
                        Button(lavoro == "rifiuta:\(f.id)" ? Frasi.t("presenza.rifiuto") : Frasi.t("presenza.rifiuta")) {
                            Task { await decidi("rifiuta:\(f.id)", Frasi.t("presenza.richiesta_rifiutata")) {
                                try await casa.esegui("DELETE", "/api/v1/profile/followers/\(Percorso.pezzo(f.id))")
                            } }
                        }
                        .modifier(PulsanteChiaro())
                        .controlSize(.small)
                    }
                    .disabled(lavoro != nil)
                }
            } header: {
                Text(Frasi.t("presenza.vogliono_seguirti")).font(Tema.corpo(.footnote, peso: .semibold))
            }
            .listRowBackground(Tema.rigaGruppo)
        }
    }

    @ViewBuilder
    private var seguiti: some View {
        let elenco = sociale.relazioni?.following ?? []
        Section {
            if elenco.isEmpty {
                Text(Frasi.t("presenza.nessuno"))
                    .font(Tema.corpo(.subheadline))
                    .foregroundStyle(Tema.testoTenue)
            }
            ForEach(elenco) { s in
                VStack(alignment: .leading, spacing: 6) {
                    Text("@\(s.username)").font(Tema.corpo(.body, peso: .semibold))
                    Text((s.instanceKey == "locale" ? Frasi.t("presenza.su_questa") : Frasi.t("presenza.su_altra"))
                        + (s.state == "in_attesa" ? Frasi.t("presenza.richiesta_in_attesa") : "")
                        + (s.state == "accettato" && !s.leggibile ? Frasi.t("presenza.manca_prova") : ""))
                        .font(Tema.corpo(.caption))
                        .foregroundStyle(Tema.testoTenue)
                    HStack {
                        if s.state == "in_attesa" || !s.leggibile {
                            Button(lavoro == "controlla:\(s.id)" ? Frasi.t("comune.controllo") : Frasi.t("presenza.controlla")) {
                                Task { await decidi("controlla:\(s.id)", Frasi.t("presenza.controllato")) {
                                    try await casa.esegui("POST", "/api/v1/profile/follows",
                                                          corpo: RichiestaFollow(instanceKey: s.instanceKey, username: s.username))
                                } }
                            }
                            .modifier(PulsanteChiaro())
                        }
                        Button(lavoro == "smetti:\(s.id)" ? Frasi.t("presenza.smetto") : Frasi.t("presenza.smetti"), role: .destructive) {
                            Task { await decidi("smetti:\(s.id)", Frasi.t("presenza.non_segui_piu", ["nome": s.username])) {
                                try await casa.esegui("DELETE", "/api/v1/profile/follows/\(Percorso.pezzo(s.id))")
                            } }
                        }
                        .modifier(PulsanteChiaro())
                    }
                    .controlSize(.small)
                    .font(Tema.corpo(.footnote, peso: .semibold))
                    .disabled(lavoro != nil)
                }
                .padding(.vertical, 2)
            }
        } header: {
            Text(Frasi.t("presenza.chi_segui")).font(Tema.corpo(.footnote, peso: .semibold))
        }
        .listRowBackground(Tema.rigaGruppo)
    }

    private func carica() async {
        async let relazioni: Void = sociale.caricaRelazioni(casa)
        do {
            let mio = try await casa.chiedi(MioProfilo.self, "GET", "/api/v1/profile")
            profilo = mio
            if mio.presence.inEstiaNet { retePreferita = mio.presence == .presentePubblico ? .pubblico : .privato }
        } catch {
            errore = Frasi.errore(error, ripiego: Frasi.t("comune.non_ha_funzionato"))
        }
        _ = await relazioni
    }

    /// Si mostra subito la scelta, e si torna indietro se la Casa dice di no.
    private func salva(presenza: Presenza, aperti: Bool, _ id: String) async {
        guard let profilo else { return }
        errore = nil
        esito = nil
        lavoro = id
        defer { lavoro = nil }
        do {
            self.profilo = try await casa.chiedi(
                MioProfilo.self, "PUT", "/api/v1/profile",
                corpo: CambioProfilo(bio: profilo.bio, presence: presenza, openFollows: aperti, displayName: nil)
            )
        } catch {
            errore = Frasi.errore(error, ripiego: Frasi.t("aspetto.errore"))
            await carica()
        }
    }

    private func decidi(_ id: String, _ detto: String, _ azione: () async throws -> Void) async {
        errore = nil
        esito = nil
        lavoro = id
        defer { lavoro = nil }
        do {
            try await azione()
            await sociale.caricaRelazioni(casa)
            esito = detto
        } catch {
            errore = Frasi.errore(error, ripiego: Frasi.t("comune.non_ha_funzionato"))
        }
    }
}
