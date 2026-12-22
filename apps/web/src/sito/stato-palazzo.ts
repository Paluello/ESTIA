import type { AccountView, AuthenticatedUser, FederationView } from "@estia/contracts";
import { useEffect, useMemo, useState } from "react";

import { api } from "../api.js";
import { type Abitante, oraDi, type Ora, type StatoPalazzo } from "../palazzo/scena.js";
import { type Risposte, useDaFare } from "../screens/casa/da-fare.js";
import { segnaleDi } from "../screens/casa/raggiungibilita.js";
import { nomeIstanza, useApp } from "../state.js";

/** Dai dati della Casa al disegno. Le regole stanno qui, il disegno non decide. */

/** Tutto quello che si legge per disegnare, preso nello stesso momento. */
export interface Fotografia extends Pick<Risposte, "richieste"> {
  accounts: readonly AccountView[];
  antenna: boolean;
  copieAccese: boolean;
  archivi: number;
  federazione: FederationView;
}

function nomeDi(chi: { displayName: string; username: string }): string {
  return chi.displayName.trim() === "" ? chi.username : chi.displayName;
}

/**
 * Chi non amministra sa quante persone ci sono, non chi: vede le finestre
 * accese e il proprio nome, perché il numero lo dice già la pagina d'ingresso.
 */
export function abitantiAnonimi(
  quanti: number,
  io: Pick<AuthenticatedUser, "displayName" | "id" | "username"> | undefined,
): Abitante[] {
  return Array.from({ length: Math.max(quanti, io === undefined ? 0 : 1) }, (_, i) =>
    i === 0 && io !== undefined
      ? { id: io.id, io: true, nome: nomeDi(io) }
      : { id: `abitante-${String(i)}`, nome: "" },
  );
}

export function palazzoDi(
  nome: string,
  foto: Fotografia,
  io: Pick<AuthenticatedUser, "id">,
): StatoPalazzo {
  return {
    // Per anzianità: chi arriva dopo prende una finestra libera, e nessuno
    // trasloca.
    abitanti: [...foto.accounts]
      .sort((a, b) => a.createdAt.localeCompare(b.createdAt))
      .map((account) => ({
        id: account.id,
        nome: nomeDi(account),
        ...(account.id === io.id ? { io: true } : {}),
      })),
    antenna: foto.antenna,
    copie: { accese: foto.copieAccese, quante: foto.archivi },
    nome,
    ospiti: foto.richieste.map((r) => ({ id: r.id, nome: nomeDi(r), username: r.username })),
    rete: foto.federazione.networkOn,
    vicine: foto.federazione.instances
      .filter((casa) => casa.state === "collegata")
      .map((casa) => ({
        id: casa.publicKey,
        nome: casa.declaredName,
        stato:
          foto.federazione.networkOn && segnaleDi(casa) === "raggiungibile" ? "risponde" : "tace",
      })),
  };
}

export function useStatoPalazzo(): StatoPalazzo {
  const { instance, token, user } = useApp();
  const { risposte } = useDaFare();
  const [foto, setFoto] = useState<Fotografia | undefined>();
  const amministra = user?.role === "instance_admin";

  useEffect(() => {
    if (token === undefined || !amministra || risposte === undefined) {
      setFoto(undefined);
      return;
    }

    let attuale = true;

    // Chi è entrato e chi non bussa più devono cambiare insieme: il disegno
    // capisce dalla differenza se una persona è entrata o se n'è andata.
    void Promise.all([
      api.accounts(token),
      api.statoSveglia(token).catch(() => undefined),
      api.backupArchives(token).catch(() => undefined),
    ]).then(
      ([elenco, sveglia, copie]) => {
        if (attuale) {
          setFoto({
            accounts: elenco.accounts,
            antenna: sveglia?.attiva === true,
            archivi: copie?.archives.length ?? 0,
            copieAccese: risposte.d.backups.health !== "not_configured",
            federazione: risposte.f,
            richieste: risposte.richieste,
          });
        }
      },
      // Un giro che non arriva lascia il disegno com'è: si riproverà.
      () => undefined,
    );

    return () => {
      attuale = false;
    };
  }, [amministra, risposte, token]);

  return useMemo<StatoPalazzo>(() => {
    const nome = instance.state === "unconfigured" ? "" : nomeIstanza(instance);

    if (foto !== undefined && user !== undefined) {
      return palazzoDi(nome, foto, user);
    }

    return {
      abitanti: abitantiAnonimi(instance.memberCount, user),
      antenna: false,
      copie: { accese: false, quante: 0 },
      nome,
      ospiti: [],
      rete: false,
      vicine: [],
    };
  }, [foto, instance, user]);
}

/** L'ora di chi guarda, che cambia da sola se la pagina resta aperta. */
export function useOra(): Ora {
  const [ora, setOra] = useState<Ora>(() => oraDi(new Date()));

  useEffect(() => {
    const timer = setInterval(() => setOra(oraDi(new Date())), 60_000);
    return () => clearInterval(timer);
  }, []);

  return ora;
}
