import type { StatoSvegliaView } from "@estia/contracts";
import { useEffect, useState } from "react";

import { api } from "../../api.js";
import { spiega } from "../../errori.js";
import { t, useT } from "../../lingua.js";
import { useSignedIn } from "../../state.js";
import { Alert, Choice } from "../../ui/index.js";
import { useDaFare } from "./da-fare.js";

/**
 * L'interruttore delle notifiche sui telefoni (ADR 0048 §5): spento all'inizio,
 * e prima di accenderlo si legge che cosa vede chi sta in mezzo.
 */
export function SvegliaDeiTelefoni(): React.ReactElement {
  useT();
  const { token } = useSignedIn();
  const { aggiorna } = useDaFare();
  const [stato, setStato] = useState<StatoSvegliaView | undefined>();
  const [salvo, setSalvo] = useState(false);
  const [errore, setErrore] = useState<string | undefined>();

  useEffect(() => {
    void api.statoSveglia(token).then(setStato, () => undefined);
  }, [token]);

  async function cambia(attiva: boolean): Promise<void> {
    setSalvo(true);
    setErrore(undefined);
    try {
      setStato(await api.attivaSveglia(token, attiva));
      void aggiorna();
    } catch (causa) {
      setErrore(spiega(causa, t("comune.non_ha_funzionato")));
    } finally {
      setSalvo(false);
    }
  }

  return (
    <div className="card">
      <h2>{t("sveglia.titolo")}</h2>
      <p className="muted">{t("sveglia.intro")}</p>
      <ul className="muted">
        <li>{t("sveglia.vede.unifiedpush")}</li>
        <li>{t("sveglia.vede.apple_google")}</li>
        <li>{t("sveglia.vede.niente")}</li>
      </ul>
      {errore !== undefined && <Alert tone="error">{errore}</Alert>}
      {stato !== undefined && (
        <>
          <Choice
            checked={!stato.attiva}
            disabled={salvo}
            name="sveglia"
            note={t("sveglia.spenta.nota")}
            onChoose={() => void cambia(false)}
            title={t("sveglia.spenta")}
          />
          <Choice
            checked={stato.attiva}
            disabled={salvo}
            name="sveglia"
            note={stato.inoltro ? t("sveglia.accesa.nota_inoltro") : t("sveglia.accesa.nota")}
            onChoose={() => void cambia(true)}
            title={t("sveglia.accesa")}
          />
        </>
      )}
    </div>
  );
}
