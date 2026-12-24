// Cercare le persone: in Casa la domanda non esce di casa; in Rete parte
// adesso verso ogni istanza collegata, e ogni risultato dice tramite chi è
// stato trovato (ADR 0018, `Cerca.tsx`). Non c'è nessun indice: chi è spento
// non risponde.

import SwiftUI

struct SchermataCerca: View {
    @EnvironmentObject private var casa: Casa
    @EnvironmentObject private var sociale: Sociale
    /// Parte da quella della Home e poi è sua: cambiando dove si cerca la
    /// bacheca, che sta sotto, non si muove.
    @State private var lente = Lente.ricordata

    @State private var termine = ""
    /// Le risposte già avute, per lente e parola: passando da Casa a Rete e
    /// ritorno non si chiede due volte. Finiscono chiudendo la pagina.
    @State private var avuti: [String: RisultatiRicerca] = [:]
    /// Mentre arriva la risposta nuova resta quella di prima, della stessa lente.
    @State private var mostrata: (lente: Lente, risultati: RisultatiRicerca)?
    @State private var cercando = false
    @State private var istanze: [IstanzeCollegate.Istanza] = []
    @State private var nota: String?
    @State private var lavoro: String?
    @State private var suggeritiPer: [Lente: RisultatiRicerca] = [:]
    @State private var errore = false

    private static let minimo = 2

    private var cercabile: String { termine.trimmingCharacters(in: .whitespacesAndNewlines) }
    private var domanda: String { "\(lente.rawValue)|\(cercabile)" }
    private var suggeriti: RisultatiRicerca? { suggeritiPer[lente] }
    private var risultati: RisultatiRicerca? {
        if let gia = avuti[domanda] { return gia }
        // Un «nessuno» di prima non vale per la parola nuova.
        guard let mostrata, mostrata.lente == lente,
              !mostrata.risultati.locali.isEmpty || !mostrata.risultati.remoti.isEmpty
        else { return nil }
        return mostrata.risultati
    }

    var body: some View {
            List {
                Section {
                    Text(lente == .istanza ? Frasi.t("cerca.aiuto.istanza") : Frasi.t("cerca.aiuto.rete"))
                        .font(Tema.corpo(.footnote))
                        .foregroundStyle(Tema.testoTenue)
                        .listRowBackground(Color.clear)
                        .listRowSeparator(.hidden)
                    if let nota {
                        Nota(testo: nota)
                            .listRowBackground(Color.clear)
                            .listRowSeparator(.hidden)
                    }
                }
                if cercabile.count < Self.minimo {
                    primaDiCercare
                } else if errore && !cercando {
                    Section {
                        Nota(testo: Frasi.t("cerca.errore"), guasto: true)
                            .listRowBackground(Color.clear)
                            .listRowSeparator(.hidden)
                    }
                } else if let risultati {
                    if cercando { attesa(Frasi.t("cerca.cerco")) }
                    trovati(risultati)
                } else {
                    attesa(Frasi.t("cerca.cerco"))
                }
            }
            .listStyle(.insetGrouped)
            // Sotto il campo, dove iOS mette gli ambiti di una ricerca.
            .safeAreaInset(edge: .top) {
                InterruttoreLente(lente: $lente)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 8)
                    .colonna()
            }
            .colonnaDiElenco()
            .scrollContentBackground(.hidden)
            .background(Tema.sfondo)
            .navigationTitle(Frasi.t("nav.cerca"))
            .toolbarTitleDisplayMode(.large)
            .searchable(
                text: $termine,
                placement: .navigationBarDrawer(displayMode: .always),
                prompt: lente == .istanza
                    ? Frasi.t("cerca.etichetta.istanza", ["istanza": casa.nomeIstanza])
                    : Frasi.t("cerca.etichetta.rete")
            )
            .autocorrectionDisabled()
            .textInputAutocapitalization(.never)
            .task {
                await sociale.caricaRelazioni(casa)
                if let lette = try? await casa.chiedi(IstanzeCollegate.self, "GET", "/api/v1/instances") {
                    istanze = lette.instances
                }
            }
            // I suggeriti, prima di scrivere: in Casa i vicini, in Rete chi ha
            // scelto di comparire nelle Case collegate.
            .task(id: lente) {
                guard suggeritiPer[lente] == nil else { return }
                let percorso = Percorso.con("/api/v1/profiles/suggeriti", [("ambito", lente.ambito)])
                if let letti = try? await casa.chiedi(RisultatiRicerca.self, "GET", percorso), !Task.isCancelled {
                    suggeritiPer[lente] = letti
                }
            }
            // Si aspetta che smetta di scrivere, poi si chiede; una domanda
            // nuova cancella quella vecchia.
            .task(id: domanda) {
                errore = false
                guard cercabile.count >= Self.minimo else {
                    mostrata = nil
                    cercando = false
                    return
                }
                let domanda = self.domanda, lente = self.lente
                if let gia = avuti[domanda] {
                    mostrata = (lente, gia)
                    cercando = false
                    return
                }
                try? await Task.sleep(for: .milliseconds(300))
                guard !Task.isCancelled else { return }
                cercando = true
                nota = nil
                let percorso = Percorso.con("/api/v1/profiles", [("q", cercabile), ("ambito", lente.ambito)])
                do {
                    let trovati = try await casa.chiedi(RisultatiRicerca.self, "GET", percorso)
                    guard !Task.isCancelled else { return }
                    avuti[domanda] = trovati
                    mostrata = (lente, trovati)
                } catch {
                    // Prima l'errore spariva e restava una schermata vuota,
                    // che sembrava «nessuno».
                    guard !Task.isCancelled else { return }
                    errore = true
                }
                cercando = false
            }
    }

    private func attesa(_ testo: String) -> some View {
        HStack {
            Spacer()
            ProgressView(testo).font(Tema.corpo())
            Spacer()
        }
        .listRowBackground(Color.clear)
        .listRowSeparator(.hidden)
    }

    @ViewBuilder
    private var primaDiCercare: some View {
        if lente == .istanza {
            Section {
                VStack(spacing: 10) {
                    Image(systemName: "person.2")
                        .font(.system(size: 36))
                        .foregroundStyle(Tema.testoAccento)
                    Text(Frasi.t("cerca.chi_abita", ["istanza": casa.nomeIstanza]))
                        .font(Tema.titolo(20, relativo: .title3))
                        .foregroundStyle(Tema.testo)
                    Text(Frasi.t("cerca.scrivi_nome") + (casa.istanza.map { " " + Frasi.n("cerca.membri", $0.memberCount) } ?? ""))
                        .font(Tema.corpo(.subheadline))
                        .foregroundStyle(Tema.testoTenue)
                }
                .multilineTextAlignment(.center)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 24)
                .listRowBackground(Color.clear)
            }
            if let suggeriti, !suggeriti.locali.isEmpty {
                Section {
                    ForEach(suggeriti.locali, id: \.username) { p in
                        RigaPersona(
                            chi: RiferimentoPersona(username: p.username, instanceKey: nil),
                            nome: p.displayName,
                            sotto: p.bio.isEmpty ? "@\(p.username)" : "@\(p.username) · \(p.bio)",
                            lavoro: $lavoro, nota: $nota
                        )
                    }
                } header: {
                    Text(Frasi.t("cerca.suggeriti.istanza")).font(Tema.corpo(.footnote, peso: .semibold))
                }
                .listRowBackground(Tema.superficie)
            }
        } else {
            Section {
                if istanze.isEmpty {
                    Text(Frasi.t("cerca.nessun_collegamento", ["amministrazione": Frasi.t("cerca.amministrazione")]))
                        .font(Tema.corpo(.subheadline))
                        .foregroundStyle(Tema.testoTenue)
                } else {
                    ForEach(istanze, id: \.declaredName) { i in
                        Label(i.declaredName.isEmpty ? Frasi.t("cerca.senza_nome") : i.declaredName,
                              systemImage: "house.and.flag")
                            .font(Tema.corpo())
                            .foregroundStyle(Tema.testo)
                    }
                }
            } header: {
                Text(Frasi.t("cerca.dove")).font(Tema.corpo(.footnote, peso: .semibold))
            } footer: {
                if !istanze.isEmpty {
                    Text(Frasi.t("cerca.nomi_dichiarati")).font(Tema.corpo(.footnote))
                }
            }
            .listRowBackground(Tema.superficie)
            if !istanze.isEmpty, let suggeriti {
                Section {
                    if suggeriti.remoti.isEmpty {
                        Text(perche(suggeriti.rete, ripiego: Frasi.t("cerca.suggeriti.vuoto")))
                            .font(Tema.corpo(.subheadline))
                            .foregroundStyle(Tema.testoTenue)
                    } else {
                        ForEach(suggeriti.remoti) { p in
                            RigaPersona(
                                chi: RiferimentoPersona(username: p.username, instanceKey: p.instanceKey),
                                nome: p.displayName,
                                sotto: "@\(p.username) · " + Frasi.t("cerca.trovato_tramite", [
                                    "casa": p.tramite.isEmpty ? Frasi.t("cerca.senza_nome_minuscolo") : p.tramite,
                                ]),
                                lavoro: $lavoro, nota: $nota
                            )
                        }
                    }
                } header: {
                    Text(Frasi.t("cerca.suggeriti.rete")).font(Tema.corpo(.footnote, peso: .semibold))
                }
                .listRowBackground(Tema.superficie)
            }
        }
    }

    /// Perché la rete non ha dato nessuno: nessun collegamento, una Casa che
    /// non ha risposto, o persone che non hanno scelto di comparire.
    /// `ripiego` vale per una Casa più vecchia, che l'esito non lo manda.
    private func perche(_ esito: RisultatiRicerca.EsitoRete?, ripiego: String) -> String {
        guard let esito else { return ripiego }
        if esito.collegate == 0 { return Frasi.t("cerca.nessuno.nessuna_collegata") }
        if !esito.senzaRisposta.isEmpty {
            let nomi = esito.senzaRisposta
                .map { $0.isEmpty ? Frasi.t("cerca.senza_nome_minuscolo") : $0 }
                .joined(separator: ", ")
            return Frasi.t("cerca.nessuno.senza_risposta", ["case": nomi])
        }
        return Frasi.t("cerca.nessuno.invisibili")
    }

    @ViewBuilder
    private func trovati(_ r: RisultatiRicerca) -> some View {
        if !r.locali.isEmpty {
            Section {
                ForEach(r.locali, id: \.username) { p in
                    RigaPersona(
                        chi: RiferimentoPersona(username: p.username, instanceKey: nil),
                        nome: p.displayName,
                        sotto: p.bio.isEmpty ? "@\(p.username)" : "@\(p.username) · \(p.bio)",
                        lavoro: $lavoro, nota: $nota
                    )
                }
            } header: {
                Text(lente == .istanza ? Frasi.t("cerca.qui") : Frasi.t("cerca.qui_e_rete"))
                    .font(Tema.corpo(.footnote, peso: .semibold))
            }
            .listRowBackground(Tema.superficie)
        }
        if lente == .rete && !r.remoti.isEmpty {
            Section {
                ForEach(r.remoti) { p in
                    RigaPersona(
                        chi: RiferimentoPersona(username: p.username, instanceKey: p.instanceKey),
                        nome: p.displayName,
                        sotto: "@\(p.username) · " + Frasi.t("cerca.trovato_tramite", [
                            "casa": p.tramite.isEmpty ? Frasi.t("cerca.senza_nome_minuscolo") : p.tramite,
                        ]),
                        lavoro: $lavoro, nota: $nota
                    )
                }
            } header: {
                Text(Frasi.t("cerca.altre_istanze")).font(Tema.corpo(.footnote, peso: .semibold))
            }
            .listRowBackground(Tema.superficie)
        }
        if r.locali.isEmpty && (lente == .istanza || r.remoti.isEmpty) {
            Section {
                VStack(spacing: 8) {
                    Text(Frasi.t("cerca.nessuno.titolo"))
                        .font(Tema.titolo(20, relativo: .title3))
                        .foregroundStyle(Tema.testo)
                    Text(lente == .istanza
                        ? Frasi.t("cerca.nessuno.istanza", ["rete": Frasi.t("cerca.nessuno.rete_lente")])
                        : perche(r.rete, ripiego: Frasi.t("cerca.nessuno.rete")))
                        .font(Tema.corpo(.subheadline))
                        .foregroundStyle(Tema.testoTenue)
                }
                .multilineTextAlignment(.center)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 20)
                .listRowBackground(Color.clear)
            }
        }
    }
}

/// Una persona trovata: si apre il suo profilo, o si segue da qui.
private struct RigaPersona: View {
    @EnvironmentObject private var casa: Casa
    @EnvironmentObject private var sociale: Sociale
    let chi: RiferimentoPersona
    let nome: String
    let sotto: String
    @Binding var lavoro: String?
    @Binding var nota: String?

    private var chiave: String { "\(chi.chiaveFollow)/\(chi.username)" }

    var body: some View {
        HStack(spacing: 12) {
            NavigationLink(value: chi) {
                HStack(spacing: 12) {
                    Avatar(nome: nome, chiave: chi.username, lato: 44)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(nome)
                            .font(Tema.corpo(.body, peso: .semibold))
                            .foregroundStyle(Tema.testo)
                            .lineLimit(1)
                        Text(sotto)
                            .font(Tema.corpo(.footnote))
                            .foregroundStyle(Tema.testoTenue)
                            .lineLimit(2)
                    }
                }
            }
            if chi.username != casa.utente?.username || chi.instanceKey != nil {
                azione
            }
        }
        .padding(.vertical, 2)
    }

    @ViewBuilder
    private var azione: some View {
        let riga = sociale.relazioni?.seguito(chi)
        if lavoro == chiave {
            ProgressView()
        } else if riga?.state == "accettato" && riga?.leggibile == true {
            Text(Frasi.t("cerca.lo_segui"))
                .font(Tema.corpo(.footnote))
                .foregroundStyle(Tema.testoTenue)
        } else {
            let testo = riga?.state == "accettato" ? Frasi.t("cerca.attiva_lettura")
                : riga?.state == "in_attesa" ? Frasi.t("cerca.in_attesa")
                : Frasi.t("profilo.segui")
            if riga == nil {
                pulsante(testo).modifier(PulsantePieno())
            } else {
                pulsante(testo).modifier(PulsanteChiaro())
            }
        }
    }

    private func pulsante(_ testo: String) -> some View {
        Button {
            Task { await segui() }
        } label: {
            Text(testo)
                .font(Tema.corpo(.footnote, peso: .semibold))
                .lineLimit(1)
        }
        .buttonBorderShape(.capsule)
        .controlSize(.small)
        .disabled(lavoro != nil)
    }

    private func segui() async {
        lavoro = chiave
        nota = nil
        defer { lavoro = nil }
        do {
            nota = try await sociale.segui(chi, casa: casa)
        } catch {
            nota = Frasi.errore(error, ripiego: Frasi.t("cerca.errore_segui"))
        }
    }
}
