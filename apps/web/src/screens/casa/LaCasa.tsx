import type { JoinRequestView } from "@estia/contracts";
import { useState } from "react";
import { Link } from "react-router-dom";

import { api } from "../../api.js";
import { useAvvisi } from "../../avvisi.js";
import { t, useT } from "../../lingua.js";
import { useSignedIn } from "../../state.js";
import { Button, ListRow } from "../../ui/index.js";
import { CASA, puoVedere } from "../impostazioni/registro.js";
import { Sezione } from "../impostazioni/Sezione.js";
import { useDaFare } from "./da-fare.js";

/**
 * La Casa: ciò che si decide per tutti. Prima le cose da fare, poi le pagine.
 */
export function LaCasa(): React.ReactElement {
  useT();
  const { refreshInstance, token, user } = useSignedIn();
  const { errore, successo } = useAvvisi();
  const { aggiorna, caricato, faccende, richieste } = useDaFare();
  const [lavoro, setLavoro] = useState(false);
  const amministra = user.role === "instance_admin";

  const decidi = async (richiesta: JoinRequestView, entra: boolean): Promise<void> => {
    const nome = richiesta.displayName === "" ? richiesta.username : richiesta.displayName;

    setLavoro(true);
    try {
      await (entra ? api.approve(token, richiesta.id) : api.reject(token, richiesta.id));
      successo(entra ? t("inviti.entrato", { nome }) : t("inviti.rifiutata"));
      await Promise.all([aggiorna(), refreshInstance()]);
    } catch (causa) {
      errore(causa, t("inviti.non_ha_funzionato"));
    } finally {
      setLavoro(false);
    }
  };

  const vuoto = richieste.length === 0 && faccende.length === 0;

  return (
    <Sezione chiave="casa" scopo={t("casa.scopo")}>
      {amministra && caricato && (
        <div className={`card card--flush${vuoto ? "" : " card--da-fare"}`}>
          <h2 className="gruppo">{t("casa.da_fare")}</h2>
          {vuoto && <p className="empty-inline">{t("casa.niente_da_fare")}</p>}

          {richieste.map((richiesta) => (
            <div className="row row--stack" key={richiesta.id}>
              <span className="row__body">
                <span className="row__title">
                  {t("casa.fare.entrare", {
                    nome: richiesta.displayName === "" ? richiesta.username : richiesta.displayName,
                  })}
                </span>
                <span className="row__note">
                  @{richiesta.username}
                  {richiesta.message !== "" && <> · «{richiesta.message}»</>}
                </span>
              </span>
              <span className="row__end row__end--actions">
                <Button disabled={lavoro} onClick={() => void decidi(richiesta, true)}>
                  {t("inviti.fai_entrare")}
                </Button>
                <Button
                  disabled={lavoro}
                  onClick={() => void decidi(richiesta, false)}
                  variant="secondary"
                >
                  {t("presenza.rifiuta")}
                </Button>
              </span>
            </div>
          ))}

          {faccende.map((faccenda) => (
            <div className="row row--stack" key={faccenda.id}>
              <span className="row__body">
                <span className="row__title">{faccenda.titolo}</span>
                <span className="row__note">{faccenda.nota}</span>
              </span>
              <span className="row__end row__end--actions">
                <Link className="btn btn--secondary" to={faccenda.to}>
                  {faccenda.azione}
                </Link>
              </span>
            </div>
          ))}
        </div>
      )}

      <div className="card card--flush">
        {CASA.filter((voce) => puoVedere(voce, user.role)).map((voce) => (
          <ListRow
            icon={voce.icona}
            key={voce.chiave}
            note={voce.nota}
            title={voce.titolo}
            to={voce.to}
          />
        ))}
      </div>
    </Sezione>
  );
}
