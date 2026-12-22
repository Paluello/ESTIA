import { useState } from "react";

import { api, ApiError } from "../api.js";
import { spiega } from "../errori.js";
import { useT } from "../lingua.js";
import { useSignedIn } from "../state.js";
import { Alert, Button, QrCode } from "../ui/index.js";

/**
 * Il QR della Casa (ADR 0054 §6), per chi ha già un account e un telefono
 * nuovo, ma non il collegamento. Non porta nessun codice: non scade, e da solo
 * non fa entrare nessuno.
 */
export function QrDellaCasa(): React.ReactElement {
  const { t } = useT();
  const { token } = useSignedIn();
  const [qr, setQr] = useState<string | undefined>();
  const [errore, setErrore] = useState<string | undefined>();
  const [copiato, setCopiato] = useState(false);

  const mostra = async (): Promise<void> => {
    setErrore(undefined);
    setCopiato(false);
    try {
      setQr((await api.qrDellaCasa(token)).qr);
    } catch (causa: unknown) {
      // Come in «Aggiungi un dispositivo»: 404 e rete_spenta sono la stessa cosa.
      const spenta =
        causa instanceof ApiError && (causa.code === "rete_spenta" || causa.status === 404);
      setErrore(
        spenta
          ? t("aggiungi_dispositivo.rete_spenta")
          : spiega(causa, t("aggiungi_dispositivo.errore")),
      );
    }
  };

  const copia = async (): Promise<void> => {
    try {
      await navigator.clipboard.writeText(qr ?? "");
      setCopiato(true);
    } catch {
      const campo = document.getElementById("casa-link");
      if (campo instanceof HTMLInputElement) {
        campo.select();
      }
    }
  };

  return (
    <section aria-labelledby="qr-della-casa" className="aggiungi card">
      <div className="aggiungi__testa">
        <h2 className="aggiungi__titolo" id="qr-della-casa">
          {t("dispositivi_app.qr_casa")}
        </h2>
        <p className="muted">{t("dispositivi_app.qr_casa.testo")}</p>
      </div>
      {qr === undefined ? (
        <Button onClick={() => void mostra()} variant="secondary">
          {t("dispositivi_app.qr_casa")}
        </Button>
      ) : (
        <div className="aggiungi__codice">
          <div className="qr-quiete">
            <QrCode size={232} title={t("dispositivi_app.qr_casa")} value={qr} />
          </div>
          <label className="field__label" htmlFor="casa-link">
            {t("aggiungi_dispositivo.link")}
          </label>
          <div className="cluster">
            <input className="input grow" id="casa-link" readOnly value={qr} />
            <Button onClick={() => void copia()} variant="secondary">
              {copiato ? t("comune.copiato_breve") : t("comune.copia")}
            </Button>
          </div>
          <Button onClick={() => setQr(undefined)} variant="quiet">
            {t("comune.chiudi")}
          </Button>
        </div>
      )}
      {errore !== undefined && <Alert tone="error">{errore}</Alert>}
    </section>
  );
}
