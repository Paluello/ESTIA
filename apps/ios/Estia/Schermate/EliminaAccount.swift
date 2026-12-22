import SwiftUI

/// Eliminare il proprio account (ADR 0056), dalle Impostazioni.
///
/// La password qui, poi una conferma che dice che cosa sparisce. La Casa fa
/// il resto: esce dai gruppi, ritira i messaggi, chiude le sessioni. Dopo si
/// esce come da «Esci», e l'app torna all'ingresso senza chiavi né gruppi.
struct SchermataEliminaAccount: View {
    @EnvironmentObject private var casa: Casa
    @State private var password = ""
    @State private var conferma = false
    @State private var lavoro = false
    @State private var errore: String?

    var body: some View {
        Form {
            Section {
                Text(Frasi.t("account.elimina.testo"))
                    .font(Tema.corpo())
                    .foregroundStyle(Tema.testo)
            }
            .listRowBackground(Tema.rigaGruppo)

            Section {
                SecureField(Frasi.t("account.elimina.password"), text: $password)
                    .textContentType(.password)
            }
            .listRowBackground(Tema.rigaGruppo)

            if let errore {
                Section {
                    Text(errore).foregroundStyle(Tema.pericolo)
                }
                .listRowBackground(Tema.rigaGruppo)
            }

            Section {
                Button(role: .destructive) {
                    conferma = true
                } label: {
                    if lavoro {
                        ProgressView()
                    } else {
                        Text(Frasi.t("account.elimina.pulsante"))
                    }
                }
                .disabled(password.isEmpty || lavoro)
            }
            .listRowBackground(Tema.rigaGruppo)
        }
        .colonnaDiElenco()
        .scrollContentBackground(.hidden)
        .background(Tema.fondoGruppi)
        .navigationTitle(Frasi.t("account.elimina.titolo"))
        .navigationBarTitleDisplayMode(.inline)
        .confirmationDialog(
            Frasi.t("account.elimina.conferma.titolo"),
            isPresented: $conferma, titleVisibility: .visible
        ) {
            Button(Frasi.t("account.elimina.conferma.si"), role: .destructive) {
                Task { await elimina() }
            }
            Button(Frasi.t("comune.annulla"), role: .cancel) {}
        } message: {
            Text(Frasi.t("account.elimina.conferma.testo"))
        }
    }

    private func elimina() async {
        lavoro = true
        errore = nil
        defer { lavoro = false }
        do {
            try await casa.esegui("POST", "/api/v1/account/elimina", corpo: ["password": password])
            password = ""
            await casa.esci()
        } catch {
            errore = Frasi.errore(error, ripiego: Frasi.t("account.elimina.errore"))
        }
    }
}
