import type { AdminDiagnostics, FederationView, JoinRequestView } from "@estia/contracts";
import { createContext, useCallback, useContext, useEffect, useMemo, useState } from "react";

import { api } from "../../api.js";
import { t, tn, useT } from "../../lingua.js";
import { useApp } from "../../state.js";

/**
 * Le cose che aspettano chi amministra.
 *
 * Prima il segnale stava in fondo all'elenco delle impostazioni: chi non le
 * apriva non sapeva che qualcuno aspettava alla porta. Adesso il numero sta
 * nel menu, e la pagina «La Casa» comincia da qui.
 */
export interface Faccenda {
  id: string;
  titolo: string;
  nota: string;
  /** La pagina dove si sistema. */
  to: string;
  azione: string;
}

export interface DaFare {
  richieste: readonly JoinRequestView[];
  faccende: readonly Faccenda[];
}

const NIENTE: DaFare = { faccende: [], richieste: [] };

/** Dalle risposte del server alle faccende. Senza rete, per poterla provare. */
export function faccendeDi(
  d: AdminDiagnostics,
  federazione: Pick<FederationView, "instances">,
): Faccenda[] {
  const faccende: Faccenda[] = [];
  const manutenzione = (id: string, titolo: string, nota: string): void => {
    faccende.push({ azione: t("casa.guarda"), id, nota, titolo, to: "/casa/manutenzione" });
  };

  if (d.dataDurability === "anonymous" || d.dataDurability === "ephemeral") {
    manutenzione("dati", t("casa.fare.dati"), t("casa.fare.dati.nota"));
  }

  const inArrivo = federazione.instances.filter((c) => c.state === "richiesta_ricevuta").length;

  if (inArrivo > 0) {
    faccende.push({
      azione: t("casa.guarda"),
      id: "case",
      nota: t("casa.fare.case.nota"),
      titolo: tn("casa.fare.case", inArrivo),
      to: "/casa/rete",
    });
  }

  if (d.backups.health === "missing" || d.backups.health === "stale") {
    faccende.push({
      azione: t("casa.guarda"),
      id: "backup",
      nota: t("casa.fare.backup_fermi.nota"),
      titolo: t("casa.fare.backup_fermi"),
      to: "/casa/copie",
    });
  } else if (d.backups.health === "not_configured") {
    faccende.push({
      azione: t("casa.accendi"),
      id: "backup",
      nota: t("casa.fare.backup_spenti.nota"),
      titolo: t("casa.fare.backup_spenti"),
      to: "/casa/copie",
    });
  }

  if (d.connections.some((visto) => visto.origin === "public")) {
    manutenzione("pubblico", t("casa.fare.pubblico"), t("casa.fare.pubblico.nota"));
  }

  if (!d.atRest.consistent) {
    manutenzione("cifratura", t("casa.fare.cifratura"), t("casa.fare.cifratura.nota"));
  }

  if (d.lastUpgrade?.backupStatus === "failed") {
    manutenzione("aggiornamento", t("casa.fare.aggiornamento"), t("casa.fare.aggiornamento.nota"));
  }

  return faccende;
}

/** Le risposte del server da cui escono le faccende, lette nello stesso momento. */
export interface Risposte {
  d: AdminDiagnostics;
  f: FederationView;
  richieste: readonly JoinRequestView[];
}

interface StatoDaFare extends DaFare {
  risposte: Risposte | undefined;
  quante: number;
  caricato: boolean;
  aggiorna: () => Promise<void>;
}

const FUORI: StatoDaFare = {
  ...NIENTE,
  aggiorna: async () => undefined,
  caricato: false,
  quante: 0,
  risposte: undefined,
};

const DaFareContext = createContext<StatoDaFare>(FUORI);

/** Un minuto, come le notifiche: chi bussa non deve aspettare un'ora. */
const INTERVALLO = 60_000;

export function DaFareProvider({ children }: { children: React.ReactNode }): React.ReactElement {
  const { lingua } = useT();
  const { token, user } = useApp();
  const amministra = user?.role === "instance_admin";
  const [risposte, setRisposte] = useState<Risposte | undefined>();

  const aggiorna = useCallback(async (): Promise<void> => {
    if (token === undefined || !amministra) {
      setRisposte(undefined);
      return;
    }

    try {
      const [d, f, r] = await Promise.all([
        api.diagnostics(token),
        api.federation(token),
        api.joinRequests(token),
      ]);
      setRisposte({ d, f, richieste: r.requests });
    } catch {
      // Un sondaggio che non arriva non è una notizia: si riproverà.
    }
  }, [amministra, token]);

  useEffect(() => {
    void aggiorna();

    const seVisibile = (): void => {
      if (document.visibilityState === "visible") {
        void aggiorna();
      }
    };
    const timer = globalThis.setInterval(seVisibile, INTERVALLO);

    document.addEventListener("visibilitychange", seVisibile);

    return () => {
      globalThis.clearInterval(timer);
      document.removeEventListener("visibilitychange", seVisibile);
    };
  }, [aggiorna]);

  const stato = useMemo<StatoDaFare>(() => {
    const faccende = risposte === undefined ? [] : faccendeDi(risposte.d, risposte.f);
    const richieste = risposte?.richieste ?? [];

    return {
      aggiorna,
      caricato: risposte !== undefined,
      faccende,
      quante: faccende.length + richieste.length,
      richieste,
      risposte,
    };
    // `lingua`: i titoli si scrivono qui, e cambiano con lei.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [aggiorna, lingua, risposte]);

  return <DaFareContext.Provider value={stato}>{children}</DaFareContext.Provider>;
}

export function useDaFare(): StatoDaFare {
  return useContext(DaFareContext);
}
