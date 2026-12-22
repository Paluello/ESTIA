import type { AuthenticatedUser } from "@estia/contracts";
import { useEffect, useState } from "react";

import { useT } from "../lingua.js";
import { AttesaDelNumero } from "../components/AttesaDelNumero.js";
import { controllaIngresso, entraConCollegamento, type EsitoDelQr } from "../piattaforma/app.js";
import { Alert, Button, TextField } from "../ui/index.js";

/**
 * La prima schermata dell'app ([ADR 0044](../../../../docs/adr/0044-il-dispositivo-e-l-app.md)):
 * il dispositivo non ha ancora una Casa, e la riceve da un collegamento
 * d'ingresso con un codice monouso. Niente nome utente e password: da fuori la
 * Casa si raggiunge solo per chiave.
 */
export function IngressoApp({
  erroreCassaforte,
  onEntrato,
}: {
  erroreCassaforte: string | null;
  onEntrato: (utente: AuthenticatedUser) => void;
}): React.ReactElement {
  const { t } = useT();
  const [collegamento, setCollegamento] = useState("");
  const [errore, setErrore] = useState<string | undefined>();
  const [occupato, setOccupato] = useState(false);
  const [attesa, setAttesa] = useState<Extract<EsitoDelQr, { esito: "in_attesa" }> | undefined>();

  // Il sì arriva alla Casa, non qui: si chiede finché la chiave non apre.
  useEffect(() => {
    if (attesa === undefined) {
      return;
    }
    let vivo = true;
    let inCorso = false;
    const timer = window.setInterval(() => {
      if (inCorso) {
        return;
      }
      inCorso = true;
      void controllaIngresso()
        .then((utente) => {
          if (vivo && utente !== null) {
            onEntrato(utente);
          }
        })
        .catch(() => undefined)
        .finally(() => {
          inCorso = false;
        });
    }, 4000);
    return () => {
      vivo = false;
      window.clearInterval(timer);
    };
  }, [attesa, onEntrato]);

  const collega = async (event: React.FormEvent): Promise<void> => {
    event.preventDefault();
    setOccupato(true);
    setErrore(undefined);
    try {
      const esito = await entraConCollegamento(
        collegamento,
        navigator.userAgent.includes("Mobile")
          ? t("comune.dispositivo.telefono")
          : t("comune.dispositivo.computer"),
      );
      if (esito.esito === "in_attesa") {
        setAttesa(esito);
      } else {
        // La forma ridotta dell'ingresso: il resto lo rilegge `App`.
        onEntrato(esito.utente as AuthenticatedUser);
      }
    } catch (causa) {
      const testo = String(causa);
      setErrore(
        /non risponde|collegamento alla Casa/.test(testo)
          ? t("ingresso_app.non_raggiungibile")
          : t("ingresso_app.non_accettato"),
      );
    } finally {
      setOccupato(false);
    }
  };

  if (attesa !== undefined) {
    return (
      <main className="porta">
        <header className="porta__testa">
          <h1 className="porta__nome">{t("ingresso_app.conferma.titolo")}</h1>
        </header>
        <div className="porta__corpo stack">
          <AttesaDelNumero dispositivi={attesa.dispositivi} numero={attesa.numero} />
          <p className="muted">{t("ingresso_app.conferma.amministratore")}</p>
          <Button block onClick={() => setAttesa(undefined)} variant="quiet">
            {t("ingresso_app.attesa.annulla")}
          </Button>
        </div>
      </main>
    );
  }

  return (
    <main className="porta">
      <header className="porta__testa">
        <h1 className="porta__nome">{t("ingresso_app.titolo")}</h1>
        <p className="porta__descrizione">{t("ingresso_app.spiegazione")}</p>
      </header>
      <div className="porta__corpo">
        {erroreCassaforte !== null && (
          <Alert tone="error">{t("ingresso_app.cassaforte", { motivo: erroreCassaforte })}</Alert>
        )}
        {errore !== undefined && <Alert tone="error">{errore}</Alert>}

        <form onSubmit={(event) => void collega(event)}>
          <TextField
            autoCapitalize="none"
            autoCorrect="off"
            label={t("ingresso_app.collegamento")}
            onChange={(event) => setCollegamento(event.target.value)}
            required
            spellCheck={false}
            value={collegamento}
          />
          <Button block disabled={occupato || erroreCassaforte !== null} type="submit">
            {occupato ? t("ingresso_app.collego") : t("ingresso_app.collega")}
          </Button>
        </form>
      </div>
    </main>
  );
}
