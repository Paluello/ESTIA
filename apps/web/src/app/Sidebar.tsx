import { Fragment } from "react";
import { NavLink } from "react-router-dom";

import { useNotifiche } from "../notifiche.js";
import { useDaFare } from "../screens/casa/da-fare.js";
import { haLaCasa } from "../screens/impostazioni/registro.js";
import { useApp } from "../state.js";
import { Icon, type IconName, Piastrella } from "../ui/index.js";
import { destinazioni } from "./destinazioni.js";
import { t, useT } from "../lingua.js";

/**
 * La navigazione desktop, stile Threads: icone ed etichette in colonna.
 *
 * Compare da 600px, in overlay fisso a sinistra (non sposta il contenuto).
 * Cerca, La Casa e impostazioni stanno qui (sul telefono sono in alto). «La
 * Casa» c'è solo per chi amministra, col numero delle cose da fare.
 *
 * La disposizione in gruppi sta qui, non nelle voci: prima il fare (bacheca,
 * pubblicare, cercare), un respiro, poi le persone (messaggi, notifiche,
 * profilo), un respiro, in fondo il sistema. Le voci restano dichiarate una
 * volta sola in `destinazioni`: qui c'è solo l'ordine e il raggruppamento.
 */
// Le voci si riconoscono dall'icona, che non cambia con la lingua.
const GRUPPI: readonly { id: string; voci: readonly IconName[] }[] = [
  { id: "fare", voci: ["home", "plus", "search"] },
  { id: "persone", voci: ["send", "bell", "user"] },
  { id: "sistema", voci: ["instance", "settings"] },
];

export function Sidebar(): React.ReactElement {
  useT();
  const { instance, user } = useApp();
  const { nuove } = useNotifiche();
  const { quante } = useDaFare();
  const conCasa = user !== undefined && haLaCasa(user.role);
  const elenco = destinazioni(user?.username ?? "", conCasa);
  const numeri: Partial<Record<IconName, number>> = { bell: nuove, instance: quante };
  const gruppi = GRUPPI.map((gruppo) => ({
    id: gruppo.id,
    voci: gruppo.voci
      .filter((nome) => nome !== "instance" || conCasa)
      .map((nome) => {
        const voce = elenco.find((d) => d.icona === nome);
        if (voce === undefined) {
          throw new Error(`La sidebar chiama una voce che non esiste più: «${nome}»`);
        }
        return voce;
      }),
  }));

  return (
    <div className="sidebar">
      <NavLink aria-label="ESTIA" className="sidebar__brand" end title="ESTIA" to="/">
        <Piastrella chiave={instance.publicKey} size={28} />
        <span className="sidebar__label">ESTIA</span>
      </NavLink>
      <div className="sidebar__instance">{instance.name}</div>

      <nav aria-label={t("nav.etichetta")} className="sidebar__nav">
        {gruppi.map((gruppo, indice) => (
          <Fragment key={gruppo.id}>
            {indice > 0 && <div aria-hidden="true" className="sidebar__stacco" />}
            {gruppo.voci.map((destinazione) => {
              const n = numeri[destinazione.icona] ?? 0;
              return (
                <NavLink
                  aria-label={
                    n > 0
                      ? t("nav.notifiche_nuove", { voce: destinazione.etichetta, n })
                      : destinazione.etichetta
                  }
                  className={`sidebar__item ${destinazione.to === "/scrivi" ? "sidebar__item--scrivi" : ""}`}
                  end={destinazione.esatta}
                  key={destinazione.to}
                  title={destinazione.etichetta}
                  to={destinazione.to}
                >
                  <span className="sidebar__icona">
                    <Icon name={destinazione.icona} size={20} />
                    {n > 0 && (
                      <span aria-hidden="true" className="pallino">
                        {n > 99 ? "99+" : n}
                      </span>
                    )}
                  </span>
                  <span className="sidebar__label">{destinazione.etichetta}</span>
                </NavLink>
              );
            })}
          </Fragment>
        ))}
      </nav>
    </div>
  );
}
