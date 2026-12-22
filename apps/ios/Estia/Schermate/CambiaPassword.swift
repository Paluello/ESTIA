import SwiftUI

/// Se la password è provvisoria, e se per cambiarla serve quella attuale.
struct StatoPassword: Decodable {
    let provvisoria: Bool
    let serveAttuale: Bool
}

/// Cambiare la propria password (ADR 0058), dalle Impostazioni.
///
/// Da un dispositivo approvato di un membro quella attuale non si chiede: è il
/// caso di chi l'ha dimenticata ma ha ancora il telefono dentro.
struct SchermataPassword: View {
    /// Lo stesso minimo della Casa (`PASSWORD_MIN_LENGTH`).
    private static let minimo = 12

    @EnvironmentObject private var casa: Casa
    @Environment(\.dismiss) private var chiudi
    @State private var stato: StatoPassword?
    @State private var attuale = ""
    @State private var nuova = ""
    @State private var ripeti = ""
    @State private var lavoro = false
    @State private var fatto = false
    @State private var errore: String?

    /// Se lo stato non si legge si chiede quella attuale: vale sempre.
    private var serve: Bool { stato?.serveAttuale ?? true }
    private var pronta: Bool {
        nuova.count >= Self.minimo && ripeti == nuova && !(serve && attuale.isEmpty) && !lavoro
    }

    var body: some View {
        Form {
            Section {
                if stato?.provvisoria == true {
                    Text(Frasi.t("account.password.provvisoria.testo"))
                        .font(Tema.corpo())
                        .foregroundStyle(Tema.testo)
                }
                Text(Frasi.t(serve ? "account.password.testo" : "account.password.senza_attuale"))
                    .font(Tema.corpo(.callout))
                    .foregroundStyle(Tema.testoTenue)
            }
            .listRowBackground(Tema.rigaGruppo)

            Section {
                if serve {
                    SecureField(Frasi.t("account.password.attuale"), text: $attuale)
                        .textContentType(.password)
                }
                SecureField(Frasi.t("account.password.nuova"), text: $nuova)
                    .textContentType(.newPassword)
                SecureField(Frasi.t("account.password.ripeti"), text: $ripeti)
                    .textContentType(.newPassword)
            } footer: {
                if !ripeti.isEmpty, ripeti != nuova {
                    Text(Frasi.t("account.password.diverse")).foregroundStyle(Tema.pericolo)
                } else {
                    Text(Frasi.t("comune.password_minimo", ["n": "\(Self.minimo)"]))
                }
            }
            .listRowBackground(Tema.rigaGruppo)

            if let errore {
                Section {
                    Text(errore).foregroundStyle(Tema.pericolo)
                }
                .listRowBackground(Tema.rigaGruppo)
            }

            Section {
                Button {
                    Task { await cambia() }
                } label: {
                    if lavoro {
                        ProgressView()
                    } else {
                        Text(Frasi.t("account.password.titolo"))
                    }
                }
                .disabled(!pronta)
            }
            .listRowBackground(Tema.rigaGruppo)
        }
        .colonnaDiElenco()
        .scrollContentBackground(.hidden)
        .background(Tema.fondoGruppi)
        .navigationTitle(Frasi.t(
            stato?.provvisoria == true ? "account.password.provvisoria.titolo" : "account.password.titolo"))
        .navigationBarTitleDisplayMode(.inline)
        .task {
            stato = try? await casa.chiedi(StatoPassword.self, "GET", "/api/v1/account/password")
        }
        .alert(Frasi.t("account.password.fatto"), isPresented: $fatto) {
            Button(Frasi.t("app_ui.ho_capito")) { chiudi() }
        }
    }

    private func cambia() async {
        lavoro = true
        errore = nil
        defer { lavoro = false }
        var corpo = ["nuova": nuova]
        if serve { corpo["attuale"] = attuale }
        do {
            try await casa.esegui("POST", "/api/v1/account/password", corpo: corpo)
            attuale = ""
            nuova = ""
            ripeti = ""
            fatto = true
        } catch {
            errore = Frasi.errore(error, ripiego: Frasi.t("account.password.errore"))
        }
    }
}
