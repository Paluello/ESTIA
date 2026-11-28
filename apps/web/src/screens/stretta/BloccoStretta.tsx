import type { StrettaView } from "@estia/contracts";
import { useState } from "react";

import { api } from "../../api.js";
import { spiega } from "../../errori.js";
import { t, useT } from "../../lingua.js";
import { meseEAnno } from "../../tempo.js";
import { Button, Icon } from "../../ui/index.js";

/**
 * La stretta di mano con una persona, sulla sua pagina ([ADR 0053]).
 *
 * Tre gradini: si segue, ci si segue a vicenda, ci si stringe la mano. Solo
 * l'ultimo apre la chat fra Case diverse e i gruppi. Chi abita la stessa Casa
 * ha la stretta di base, e può comunque stringersi la mano davvero.
 *
 * [ADR 0053]: ../../../../../docs/adr/0053-la-stretta-di-mano.md
 */
export function BloccoStretta({
  token,
  username,
  displayName,
  instanceKey,
  stretta: iniziale,
}: {
  token: string;
  username: string;
  displayName: string;
  /** Assente per chi abita questa Casa. */
  instanceKey?: string | undefined;
  stretta: StrettaView;
}): React.ReactElement | null {
  useT();
  const [stretta, setStretta] = useState(iniziale);
  const [lavoro, setLavoro] = useState(false);
  const [errore, setErrore] = useState<string | undefined>();
  const corpo = { username, ...(instanceKey === undefined ? {} : { instanceKey }) };

  const fai = async (gesto: () => Promise<StrettaView>): Promise<void> => {
    setLavoro(true);
    setErrore(undefined);
    try {
      setStretta(await gesto());
    } catch (causa) {
      setErrore(spiega(causa, t("comune.non_ha_funzionato")));
    } finally {
      setLavoro(false);
    }
  };

  const tendi = (): Promise<void> => fai(() => api.tendiLaMano(token, corpo));
  const sciogli = (): Promise<void> => fai(() => api.sciogliLaStretta(token, corpo));
  const nome = { nome: displayName };

  const frase = (): string | undefined => {
    switch (stretta.stato) {
      case "stretta":
        return stretta.il === undefined
          ? t("stretta.stretta")
          : t("stretta.stretta_da", { quando: meseEAnno(stretta.il) });
      case "tesa":
        return t("stretta.tesa", nome);
      case "ricevuta":
        return t("stretta.ricevuta", nome);
      case "possibile":
        return stretta.base === true ? undefined : t("stretta.possibile");
      case "nessuna":
        return t("stretta.nessuna");
    }
  };

  const testo = frase();
  const stretti = stretta.stato === "stretta" || stretta.base === true;

  return (
    <div className={`stretta${stretti ? " stretta--fatta" : ""}`}>
      <Icon name="hand" size={20} />
      <div className="stack stack--tight grow">
        {stretta.base === true && stretta.stato !== "stretta" && (
          <strong>{t("stretta.base")}</strong>
        )}
        {testo !== undefined && <span>{testo}</span>}
        {errore !== undefined && <span className="stretta__errore">{errore}</span>}
      </div>
      {(stretta.stato === "possibile" || stretta.stato === "ricevuta") && (
        <Button
          disabled={lavoro}
          onClick={() => void tendi()}
          variant={stretta.base === true ? "secondary" : "primary"}
        >
          {lavoro ? t("comune.un_momento") : t("stretta.stringi")}
        </Button>
      )}
      {stretta.stato === "tesa" && (
        <Button disabled={lavoro} onClick={() => void sciogli()} variant="secondary">
          {lavoro ? t("comune.un_momento") : t("stretta.ritira")}
        </Button>
      )}
      {stretta.stato === "stretta" && (
        <Button disabled={lavoro} onClick={() => void sciogli()} variant="quiet">
          {lavoro ? t("comune.un_momento") : t("stretta.sciogli")}
        </Button>
      )}
    </div>
  );
}
