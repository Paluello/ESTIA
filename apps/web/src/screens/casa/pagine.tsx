import type { AdminDiagnostics } from "@estia/contracts";
import { useEffect, useState } from "react";

import { api } from "../../api.js";
import { spiega } from "../../errori.js";
import { t, useT } from "../../lingua.js";
import { useSignedIn } from "../../state.js";
import { Alert } from "../../ui/index.js";
import { SegnalazioniDellaCasa } from "../impostazioni/Segnalazioni.js";
import { Sezione } from "../impostazioni/Sezione.js";
import { Abitanti } from "./Abitanti.js";
import { Backup } from "./Backup.js";
import { EstiaNet } from "./EstiaNet.js";
import { Inviti } from "./Inviti.js";
import { Registro } from "./Registro.js";
import { Aggiornamenti, Allarmi, DettagliTecnici } from "./Stato.js";
import { SvegliaDeiTelefoni } from "./Sveglia.js";

/** Le pagine di «La Casa», ciascuna fatta di pezzi che lavorano da soli. */

export function Persone(): React.ReactElement {
  useT();
  const { instance } = useSignedIn();

  return (
    <Sezione chiave="persone" scopo={t("persone.scopo")}>
      <Inviti>
        {/* Chi è appena entrato deve comparire: l'elenco si rilegge quando il
            numero di persone cambia. */}
        <Abitanti key={instance.memberCount} />
      </Inviti>
    </Sezione>
  );
}

export function AltreCase(): React.ReactElement {
  useT();
  const { user } = useSignedIn();

  return (
    <Sezione chiave="rete" scopo={t("estianet.scopo")}>
      {user.role === "instance_admin" && <EstiaNet />}
      <SegnalazioniDellaCasa />
    </Sezione>
  );
}

export function Copie(): React.ReactElement {
  useT();

  return (
    <Sezione chiave="copie" scopo={t("copie.scopo")}>
      <Backup />
    </Sezione>
  );
}

export function Manutenzione(): React.ReactElement {
  useT();
  const { token } = useSignedIn();
  const [d, setD] = useState<AdminDiagnostics | undefined>();
  const [errore, setErrore] = useState<string | undefined>();

  useEffect(() => {
    api.diagnostics(token).then(setD, (causa: unknown) => {
      setErrore(spiega(causa, t("comune.non_ha_funzionato")));
    });
  }, [token]);

  return (
    <Sezione chiave="manutenzione" scopo={t("manutenzione.scopo")}>
      {errore !== undefined && <Alert tone="error">{errore}</Alert>}
      {d !== undefined && <Allarmi d={d} />}
      <Aggiornamenti />
      <SvegliaDeiTelefoni />
      <details className="card dettagli">
        <summary>{t("manutenzione.dettagli")}</summary>
        {d !== undefined && <DettagliTecnici d={d} />}
        <h2 className="gruppo">{t("sezioni.registro")}</h2>
        <Registro />
      </details>
    </Sezione>
  );
}
