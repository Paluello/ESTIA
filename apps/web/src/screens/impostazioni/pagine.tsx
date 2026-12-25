import { useEffect, useState } from "react";
import { useLocation } from "react-router-dom";

import { t, useT } from "../../lingua.js";
import { useSignedIn } from "../../state.js";
import { ListRow } from "../../ui/index.js";
import { Account } from "./Account.js";
import { Chat } from "./Chat.js";
import { ChiaviDaRimettere } from "./ChiaviDaRimettere.js";
import { Informazioni } from "./Informazioni.js";
import { Presenza } from "./Presenza.js";
import { SegnalazioniMie } from "./Segnalazioni.js";
import { Sessioni } from "./Sessioni.js";
import { Sezione } from "./Sezione.js";

/** Le pagine che mettono insieme più pezzi. */

export function ProfiloEVisibilita(): React.ReactElement {
  useT();

  return (
    <Sezione chiave="profilo" scopo={t("profilo_visibilita.scopo")}>
      <div className="card card--flush">
        <ListRow
          icon="user"
          note={t("profilo_visibilita.modifica.nota")}
          title={t("profilo.modifica")}
          to="/modifica-profilo"
        />
      </div>
      <Presenza />
    </Sezione>
  );
}

export function Dispositivi(): React.ReactElement {
  useT();
  const { hash } = useLocation();
  // Rimesse le chiavi, i riquadri sotto rileggono tutto da capo.
  const [giro, setGiro] = useState(0);

  // `#chiavi` è dove portano i messaggi che parlano della copia.
  useEffect(() => {
    if (hash === "#chiavi") {
      document.getElementById("chiavi")?.scrollIntoView();
    }
  }, [hash]);

  return (
    <Sezione chiave="dispositivi" scopo={t("dispositivi.scopo")}>
      <ChiaviDaRimettere onFatto={() => setGiro((n) => n + 1)} />
      <Sessioni key={`sessioni-${giro}`} />
      <Chat key={`chat-${giro}`} />
    </Sezione>
  );
}

export function PaginaAccount(): React.ReactElement {
  useT();
  const { user } = useSignedIn();

  return (
    <Sezione chiave="account" scopo={t("account.scopo", { nome: user.username })}>
      <SegnalazioniMie />
      <Account />
      <Informazioni />
    </Sezione>
  );
}
