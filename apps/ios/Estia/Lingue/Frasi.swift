// Le frasi dell'app vengono dalla stessa tabella del web, `packages/lingue`
// (ADR 0046, ADR 0051 §5): `scripts/prepara.sh` copia i JSON nel bundle, e qui
// si leggono con le stesse regole di `packages/lingue/src/index.ts`. Una
// chiave senza frase nella lingua scelta cade sull'inglese, mai sulla chiave.

import Foundation

enum Frasi {
    static let disponibili = ["it", "en"]
    static let riferimento = "en"

    /// La prima lingua del telefono che ESTIA conosce, altrimenti l'inglese.
    static let lingua: String = {
        for preferita in Locale.preferredLanguages {
            let codice = String(preferita.prefix(2))
            if disponibili.contains(codice) { return codice }
        }
        return riferimento
    }()

    private static let tabelle: [String: [String: String]] = {
        var tabelle: [String: [String: String]] = [:]
        for codice in disponibili {
            guard let url = Bundle.main.url(forResource: "frasi-\(codice)", withExtension: "json"),
                  let dati = try? Data(contentsOf: url),
                  let tabella = try? JSONDecoder().decode([String: String].self, from: dati)
            else { continue }
            tabelle[codice] = tabella
        }
        return tabelle
    }()

    static func t(_ chiave: String, _ valori: [String: String] = [:]) -> String {
        let frase = tabelle[lingua]?[chiave] ?? tabelle[riferimento]?[chiave] ?? chiave
        guard !valori.isEmpty else { return frase }
        var risultato = frase
        for (nome, valore) in valori {
            risultato = risultato.replacingOccurrences(of: "{\(nome)}", with: valore)
        }
        return risultato
    }

    /// Se la tabella ha la chiave: per i codici d'errore della Casa, che
    /// arrivano a parte e si dicono con `errori.<codice>` solo se c'è.
    static func esiste(_ chiave: String) -> Bool {
        tabelle[riferimento]?[chiave] != nil
    }

    /// Una frase con il numero: `<base>.one` per uno, `<base>.other` per gli
    /// altri, come `tn` del web. Il numero va anche in `{n}`.
    static func n(_ base: String, _ quanti: Int, _ valori: [String: String] = [:]) -> String {
        var tutti = valori
        tutti["n"] = "\(quanti)"
        if quanti == 1, esiste("\(base).one") { return t("\(base).one", tutti) }
        return t("\(base).other", tutti)
    }

    /// Che cosa dire di un errore: la frase del codice con cui la Casa ha
    /// detto di no, se la tabella la conosce, altrimenti `ripiego`.
    static func errore(_ errore: Error, ripiego: String) -> String {
        if case let ErroreCasa.risposta(_, codice?) = errore, esiste("errori.\(codice)") {
            return t("errori.\(codice)")
        }
        if case ErroreCasa.irraggiungibile = errore {
            return t("comune.istanza_irraggiungibile")
        }
        return ripiego
    }
}
