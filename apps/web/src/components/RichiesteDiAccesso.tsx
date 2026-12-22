import type { AccessoInAttesaView } from "@estia/contracts";
import { useCallback, useEffect, useState } from "react";

import { api, ApiError } from "../api.js";
import { useAvvisi } from "../avvisi.js";
import { useT } from "../lingua.js";
import { allineaOvunque } from "../mls/ovunque.js";
import { useSignedIn } from "../state.js";
import { quandoMedio } from "../tempo.js";
import { Button, Sheet } from "../ui/index.js";

/** Ogni quanto si guarda se qualcuno sta entrando. */
const GIRO_MS = 8_000;
/** Chi non è approvato non vede le richieste: riprova di rado. */
const GIRO_SENZA_SI_MS = 60_000;

/**
 * «Nuovo accesso al tuo account», sopra qualunque schermata: è la metà del
 * gesto che sta sul dispositivo già approvato (ADR 0054). Tre numeri, e quello
 * giusto è scritto sul dispositivo nuovo.
 */
export function RichiesteDiAccesso(): React.ReactElement | null {
  const { t } = useT();
  const { token, user } = useSignedIn();
  const { errore: mostraErrore, successo } = useAvvisi();
  const [accessi, setAccessi] = useState<readonly AccessoInAttesaView[]>([]);
  // Chiusa senza rispondere: non torna, e scade da sola.
  const [chiuse, setChiuse] = useState<readonly string[]>([]);
  const [occupato, setOccupato] = useState(false);

  useEffect(() => {
    let vivo = true;
    let timer: number | undefined;
    const giro = async (): Promise<void> => {
      let prossimo = GIRO_MS;
      if (document.visibilityState === "visible") {
        try {
          const elenco = await api.accessiInAttesa(token);
          if (vivo) {
            setAccessi(elenco.accessi);
          }
        } catch (causa: unknown) {
          if (causa instanceof ApiError && causa.status === 403) {
            prossimo = GIRO_SENZA_SI_MS;
          }
          if (vivo) {
            setAccessi([]);
          }
        }
      }
      if (vivo) {
        timer = window.setTimeout(() => void giro(), prossimo);
      }
    };
    void giro();
    return () => {
      vivo = false;
      window.clearTimeout(timer);
    };
  }, [token]);

  const aperta = accessi.find((a) => !chiuse.includes(a.id));

  const togli = useCallback((id: string) => {
    setChiuse((prima) => [...prima, id]);
  }, []);

  if (aperta === undefined) {
    return null;
  }

  const rispondi = async (gesto: () => Promise<unknown>, fatto: string): Promise<void> => {
    setOccupato(true);
    try {
      await gesto();
      successo(fatto);
      // Chi era già dentro ha la sua chiave: entra subito in ogni chat.
      void allineaOvunque(token, { id: user.id, username: user.username }).catch(() => 0);
    } catch (causa: unknown) {
      mostraErrore(causa, t("errori.accesso_non_trovato"));
    } finally {
      togli(aperta.id);
      setOccupato(false);
    }
  };

  return (
    <Sheet
      onClose={() => togli(aperta.id)}
      open
      title={t("accesso_nuovo.titolo")}
      variant="centrato"
    >
      <div className="feed-pad stack" style={{ paddingBlock: "var(--s-4)" }}>
        <p>
          <strong>{aperta.etichetta}</strong>
          <br />
          <span className="muted">{quandoMedio(aperta.creatoIl)}</span>
        </p>
        <p>{t("accesso_nuovo.scegli")}</p>
        <div className="scelte-accesso">
          {aperta.scelte.map((numero) => (
            <Button
              disabled={occupato}
              key={numero}
              onClick={() =>
                void rispondi(
                  () => api.confermaAccesso(token, aperta.id, numero),
                  t("accesso_nuovo.fatto"),
                )
              }
              variant="secondary"
            >
              {numero}
            </Button>
          ))}
        </div>
        <Button
          block
          disabled={occupato}
          onClick={() =>
            void rispondi(() => api.rifiutaAccesso(token, aperta.id), t("accesso_nuovo.bloccato"))
          }
          variant="danger"
        >
          {t("accesso_nuovo.non_sono_io")}
        </Button>
        <p className="muted">{t("accesso_nuovo.non_sono_io.nota")}</p>
      </div>
    </Sheet>
  );
}
