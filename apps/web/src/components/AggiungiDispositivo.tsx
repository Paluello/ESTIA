import type { IngressoEmessoView } from "@estia/contracts";
import { useEffect, useState } from "react";
import { Link } from "react-router-dom";

import { api, ApiError } from "../api.js";
import { spiega } from "../errori.js";
import { useT } from "../lingua.js";
import { haIdentita } from "../mls/motore.js";
import { useSignedIn } from "../state.js";
import { Alert, Button, Live, QrCode } from "../ui/index.js";

/**
 * «Aggiungi un dispositivo»: la metà del gesto che sta sul dispositivo già
 * dentro (ADR 0044 §5). Il telefono nuovo inquadra il QR con l'app, o incolla
 * il collegamento, e diventa un dispositivo di chi lo ha chiesto.
 *
 * Il codice vale una volta sola e scade: per questo si chiede solo quando si
 * tocca il pulsante, e sparisce allo scadere invece di restare a mentire.
 */
export function AggiungiDispositivo(): React.ReactElement {
  const { t } = useT();
  const { token, user } = useSignedIn();
  const [emesso, setEmesso] = useState<IngressoEmessoView | undefined>();
  const [errore, setErrore] = useState<{ testo: string; reteSpenta: boolean } | undefined>();
  const [attesa, setAttesa] = useState(false);
  const [copiato, setCopiato] = useState(false);
  const [adesso, setAdesso] = useState(() => Date.now());

  useEffect(() => {
    if (emesso === undefined) {
      return;
    }
    const timer = window.setInterval(() => setAdesso(Date.now()), 1000);
    return () => window.clearInterval(timer);
  }, [emesso]);

  const restano = emesso === undefined ? 0 : Date.parse(emesso.scadeIl) - adesso;

  useEffect(() => {
    if (emesso !== undefined && restano <= 0) {
      setEmesso(undefined);
    }
  }, [emesso, restano]);

  const chiedi = async (): Promise<void> => {
    setAttesa(true);
    setErrore(undefined);
    setCopiato(false);
    try {
      setEmesso(await api.emettiIngresso(token));
      setAdesso(Date.now());
    } catch (causa: unknown) {
      // Senza la rete accesa la rotta non c'è (404) o risponde rete_spenta:
      // per chi guarda è la stessa cosa, e la mossa dopo è la stessa.
      const reteSpenta =
        causa instanceof ApiError && (causa.code === "rete_spenta" || causa.status === 404);
      // «Aspetta ancora il sì» vale per chi le chiavi le ha: a chi non le ha
      // si dice che mancano.
      const senzaChiavi =
        causa instanceof ApiError &&
        causa.code === "device_not_approved" &&
        !(await haIdentita().catch(() => false));
      setErrore({
        reteSpenta,
        testo: reteSpenta
          ? t("aggiungi_dispositivo.rete_spenta")
          : senzaChiavi
            ? t("aggiungi_dispositivo.senza_chiavi")
            : spiega(causa, t("aggiungi_dispositivo.errore")),
      });
    } finally {
      setAttesa(false);
    }
  };

  const copia = async (): Promise<void> => {
    if (emesso === undefined) {
      return;
    }
    try {
      await navigator.clipboard.writeText(emesso.qr);
      setCopiato(true);
    } catch {
      const campo = document.getElementById("ingresso-link");
      if (campo instanceof HTMLInputElement) {
        campo.select();
      }
    }
  };

  const minuti = Math.max(0, Math.floor(restano / 60000));
  const secondi = Math.max(0, Math.floor((restano % 60000) / 1000));
  const scadenza = `${minuti}:${String(secondi).padStart(2, "0")}`;

  return (
    <section aria-labelledby="aggiungi-dispositivo" className="aggiungi card">
      <div className="aggiungi__testa">
        <h2 className="aggiungi__titolo" id="aggiungi-dispositivo">
          {t("aggiungi_dispositivo.titolo")}
        </h2>
        <p className="muted">{t("aggiungi_dispositivo.spiegazione")}</p>
      </div>

      {emesso === undefined ? (
        <Button disabled={attesa} icon="plus" onClick={() => void chiedi()}>
          {attesa ? t("aggiungi_dispositivo.preparo") : t("aggiungi_dispositivo.mostra")}
        </Button>
      ) : (
        <div className="aggiungi__codice">
          <div className="qr-quiete">
            <QrCode size={232} title={t("aggiungi_dispositivo.qr")} value={emesso.qr} />
          </div>
          <ol className="aggiungi__passi">
            <li>{t("aggiungi_dispositivo.passo1")}</li>
            <li>{t("aggiungi_dispositivo.passo2")}</li>
            <li>{t("aggiungi_dispositivo.passo3")}</li>
          </ol>
          <p className="aggiungi__scade">{t("aggiungi_dispositivo.scade", { tempo: scadenza })}</p>
          <Live>{secondi === 0 ? t("aggiungi_dispositivo.scade", { tempo: scadenza }) : ""}</Live>
          <label className="field__label" htmlFor="ingresso-link">
            {t("aggiungi_dispositivo.link")}
          </label>
          <div className="cluster">
            <input className="input grow" id="ingresso-link" readOnly value={emesso.qr} />
            <Button onClick={() => void copia()} variant="secondary">
              {copiato ? t("comune.copiato_breve") : t("comune.copia")}
            </Button>
          </div>
          <p className="field__hint">{t("aggiungi_dispositivo.avviso")}</p>
          <Button onClick={() => setEmesso(undefined)} variant="quiet">
            {t("aggiungi_dispositivo.chiudi")}
          </Button>
        </div>
      )}

      {errore !== undefined && (
        <Alert tone="error">
          <p>{errore.testo}</p>
          {errore.reteSpenta && user.role === "instance_admin" && (
            <Link className="btn btn--secondary" to="/casa/rete">
              {t("aggiungi_dispositivo.accendi_rete")}
            </Link>
          )}
        </Alert>
      )}
    </section>
  );
}
