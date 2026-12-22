import { useState } from "react";
import { Link } from "react-router-dom";

import { api } from "../../api.js";
import { t, useT } from "../../lingua.js";
import { useSignedIn } from "../../state.js";
import { Button, Sheet } from "../../ui/index.js";
import { avvisoDiUscita } from "./chiavi-stato.js";
import { useChiavi } from "./useChiavi.js";

/**
 * Uscire da questo dispositivo, che cancella le chiavi delle chat.
 *
 * Una strada sola per tutti i pulsanti «Esci»: se delle chiavi non c'è una
 * copia, prima di uscire lo si dice. Il menù «Altro» usciva senza dirlo.
 */
export function useUscita(): { chiedi: () => void; foglio: React.ReactElement } {
  useT();
  const { signOut, token } = useSignedIn();
  const [conferma, setConferma] = useState(false);
  const { stato } = useChiavi(token);
  const avviso = avvisoDiUscita(stato);

  const esci = async (): Promise<void> => {
    setConferma(false);
    try {
      await api.logout(token);
    } catch {
      // La sessione può essere già finita: lo stato locale si pulisce comunque.
    }

    signOut();
  };

  const chiedi = (): void => {
    // Finché non si sa se c'è una copia, `useChiavi` dice di no: si chiede.
    if (avviso === undefined) {
      void esci();
      return;
    }
    setConferma(true);
  };

  const foglio = (
    <Sheet
      onClose={() => setConferma(false)}
      open={conferma}
      title={t("dispositivi.senza_copia.titolo")}
      variant="centrato"
    >
      <div className="feed-pad stack" style={{ paddingBlock: "var(--s-4)" }}>
        <p className="chiavi__testo">{avviso}</p>
        <Link
          className="btn btn--block"
          onClick={() => setConferma(false)}
          to="/impostazioni/dispositivi#chiavi"
        >
          {t("dispositivi.senza_copia.crea")}
        </Link>
        <Button block onClick={() => void esci()} variant="danger">
          {t("dispositivi.senza_copia.esci")}
        </Button>
      </div>
    </Sheet>
  );

  return { chiedi, foglio };
}
