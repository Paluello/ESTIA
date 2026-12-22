import type { AttesaDelSiView } from "@estia/contracts";
import { useEffect, useState } from "react";

import { api } from "../api.js";
import { spiega } from "../errori.js";
import { useT } from "../lingua.js";
import { Alert, Button } from "../ui/index.js";
import { AttesaDelNumero } from "./AttesaDelNumero.js";

/**
 * Per chi è già dentro ma non legge le chat: un pulsante solo, e poi il numero
 * da toccare su un dispositivo che le legge già (ADR 0054). Chi non ne ha più
 * trova qui le altre strade, invece di restare a metà senza sapere perché.
 *
 * `ricontrolla` si chiama finché il numero è in vista: quando il sì arriva è
 * chi ospita questo riquadro a toglierlo.
 */
export function SbloccaLeChat({
  ricontrolla,
  token,
}: {
  ricontrolla: () => Promise<void>;
  token: string;
}): React.ReactElement {
  const { t } = useT();
  const [attesa, setAttesa] = useState<AttesaDelSiView | undefined>();
  const [errore, setErrore] = useState<string | undefined>();
  const [occupato, setOccupato] = useState(false);

  useEffect(() => {
    if (attesa === undefined) {
      return;
    }
    const timer = window.setInterval(() => {
      if (Date.parse(attesa.scadeIl) <= Date.now()) {
        setAttesa(undefined);
        setErrore(t("sblocca_chat.scaduto"));
        return;
      }
      void ricontrolla();
    }, 4000);
    return () => window.clearInterval(timer);
  }, [attesa, ricontrolla, t]);

  const chiedi = async (): Promise<void> => {
    setOccupato(true);
    setErrore(undefined);
    try {
      setAttesa(await api.chiediIlSi(token));
    } catch (causa: unknown) {
      setErrore(spiega(causa, t("sblocca_chat.errore")));
      // Forse il sì è già arrivato da un'altra parte.
      await ricontrolla();
    } finally {
      setOccupato(false);
    }
  };

  return (
    <div className="card stack">
      <h2 className="gruppo">{t("sblocca_chat.titolo")}</h2>
      <p className="muted chiavi__testo">{t("sblocca_chat.testo")}</p>
      {attesa === undefined ? (
        <Button disabled={occupato} onClick={() => void chiedi()} variant="primary">
          {occupato ? t("comune.un_momento") : t("sblocca_chat.pulsante")}
        </Button>
      ) : (
        <>
          <AttesaDelNumero dispositivi={attesa.dispositivi} numero={attesa.numero} />
          {attesa.recupero && (
            <p className="muted chiavi__testo">{t("sblocca_chat.codice_dall_app")}</p>
          )}
          <p className="muted chiavi__testo">{t("ingresso_app.conferma.amministratore")}</p>
        </>
      )}
      {errore !== undefined && <Alert tone="error">{errore}</Alert>}
    </div>
  );
}
