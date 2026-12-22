import type { ChiaveDiRecuperoView } from "@estia/contracts";
import { useEffect, useState } from "react";

import { api } from "../api.js";
import { useT } from "../lingua.js";
import { useSignedIn } from "../state.js";
import { quandoMedio as quando } from "../tempo.js";

/**
 * Se il codice di recupero delle chat c'è, e da quando. Qui si legge soltanto:
 * il codice lo crea l'app, e la Casa non lo conosce.
 */
export function StatoDelRecupero(): React.ReactElement | null {
  const { t } = useT();
  const { token } = useSignedIn();
  const [stato, setStato] = useState<ChiaveDiRecuperoView | undefined>();

  useEffect(() => {
    let vivo = true;
    api
      .statoRecupero(token)
      .then((letto) => vivo && setStato(letto))
      .catch(() => undefined);
    return () => {
      vivo = false;
    };
  }, [token]);

  if (stato === undefined) {
    return null;
  }

  return (
    <div className="card stack">
      <h2 className="gruppo">{t("recupero_chat.titolo")}</h2>
      <p>
        <strong>
          {stato.impostata ? t("recupero_chat.impostato") : t("recupero_chat.mancante")}
        </strong>
        {stato.creataIl !== undefined && (
          <> · {t("recupero_chat.creato_il", { quando: quando(stato.creataIl) })}</>
        )}
      </p>
      <p className="muted chiavi__testo">{t("recupero_chat.spiegazione")}</p>
      <p className="muted chiavi__testo">{t("recupero_chat.solo_app")}</p>
    </div>
  );
}
