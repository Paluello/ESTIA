import type { SessionView } from "@estia/contracts";
import { useCallback, useEffect, useState } from "react";

import { api } from "../../api.js";
import { useAvvisi } from "../../avvisi.js";
import { AggiungiDispositivo } from "../../components/AggiungiDispositivo.js";
import { QrDellaCasa } from "../../components/QrDellaCasa.js";
import { t, useT } from "../../lingua.js";
import { allineaOvunque } from "../../mls/ovunque.js";
import { useSignedIn } from "../../state.js";
import { quandoMedio as quando } from "../../tempo.js";
import { Badge, Button } from "../../ui/index.js";
import { Parte } from "./Sezione.js";
import { useUscita } from "./uscita.js";

/** Aggiungere un dispositivo, vedere da dove si è entrati, disconnetterne uno. */
export function Sessioni(): React.ReactElement {
  useT();
  const { token, user } = useSignedIn();
  const { errore: mostraErrore } = useAvvisi();
  const [sessioni, setSessioni] = useState<SessionView[]>([]);
  const { chiedi, foglio } = useUscita();

  const carica = useCallback(async () => {
    try {
      setSessioni((await api.sessions(token)).sessions);
    } catch (err: unknown) {
      mostraErrore(err, t("dispositivi.errore_elenco"));
    }
  }, [mostraErrore, token]);

  useEffect(() => {
    void carica();
  }, [carica]);

  const revoca = async (sessione: SessionView): Promise<void> => {
    // Uscire da qui porta via le chiavi: si passa dalla stessa domanda.
    if (sessione.current) {
      chiedi();
      return;
    }

    await api.revokeSession(token, sessione.id);
    // La sua foglia esce subito da ogni chat, non alla prossima lettura.
    void allineaOvunque(token, { id: user.id, username: user.username }).catch(() => 0);
    await carica();
  };

  return (
    <Parte>
      <AggiungiDispositivo />
      <QrDellaCasa />

      <div className="card card--flush">
        <h2 className="gruppo">{t("dispositivi.da_dove")}</h2>
        {sessioni.length === 0 && <p className="empty-inline">{t("dispositivi.nessuno")}</p>}
        {sessioni.map((sessione) => (
          <div className="row" key={sessione.id}>
            <span className="row__body">
              <span className="row__title">
                {sessione.deviceLabel === "" ? t("dispositivi.dispositivo") : sessione.deviceLabel}{" "}
                {sessione.current && <Badge tone="on">{t("dispositivi.questo")}</Badge>}
              </span>
              <span className="row__note">
                {t("dispositivi.collegato", {
                  collegato: quando(sessione.createdAt),
                  visto: quando(sessione.lastSeenAt),
                })}
              </span>
            </span>
            <span className="row__end">
              <Button onClick={() => void revoca(sessione)} variant="danger">
                {sessione.current ? t("dispositivi.esci_da_qui") : t("dispositivi.disconnetti")}
              </Button>
            </span>
          </div>
        ))}
        <p className="muted chiavi__testo" style={{ padding: "var(--s-3) var(--s-4)" }}>
          {t("dispositivi.disconnettere")}
        </p>
      </div>

      {foglio}
    </Parte>
  );
}
