import type { UserRole } from "@estia/contracts";

import type { Vista } from "../palazzo/scena.js";
import {
  CASA,
  IMPOSTAZIONI,
  puoVedere,
  VECCHI_INDIRIZZI,
} from "../screens/impostazioni/registro.js";

/**
 * Dove porta ogni indirizzo del sito servito dalla Casa.
 *
 * Il sito è un posto solo, il palazzo, e ogni pagina è una parte che si guarda
 * da vicino. Sta in una funzione perché le regole sono poche ma si sbagliano in
 * silenzio: chi può aprire che cosa, e dove finisce un segnalibro della bacheca
 * adesso che la bacheca sta nelle app.
 */

export type Rotta = { vista: Vista } | { vai: string };

const VISTE: Readonly<Record<string, Vista>> = {
  "/casa/copie": "copie",
  "/casa/manutenzione": "cura",
  "/casa/persone": "persone",
  "/casa/rete": "case",
};

/** Le pagine di chi non è ancora entrato. */
const SOGLIA: ReadonlySet<string> = new Set(["/accedi", "/entra", "/recupera"]);

export function rottaDelSito(pathname: string, ruolo: UserRole | undefined): Rotta {
  const dove = pathname.length > 1 ? pathname.replace(/\/+$/u, "") : pathname;

  if (ruolo === undefined) {
    return SOGLIA.has(dove) ? { vista: "soglia" } : { vai: "/accedi" };
  }

  if (dove === "/" || dove === "") {
    return { vista: "fuori" };
  }

  // Un invito o un recupero si aprono anche da dentro: chi ha il collegamento
  // in mano deve vedere quella pagina, non la propria Casa.
  if (dove === "/entra" || dove === "/recupera") {
    return { vista: "soglia" };
  }

  if (dove === "/impostazioni" || dove === "/modifica-profilo") {
    return { vista: "tu" };
  }

  if (IMPOSTAZIONI.some((voce) => voce.to === dove)) {
    return { vista: "tu" };
  }

  const voce = CASA.find((pagina) => pagina.to === dove);

  if (voce !== undefined) {
    return puoVedere(voce, ruolo) ? { vista: VISTE[dove] ?? "fuori" } : { vai: "/" };
  }

  const nuovo = VECCHI_INDIRIZZI[dove];

  if (nuovo !== undefined) {
    return { vai: nuovo === "/casa" ? "/" : nuovo };
  }

  // Il proprio profilo, che nel sito è solo il modulo per cambiarlo.
  if (dove === "/profilo" || dove.startsWith("/@")) {
    return { vai: "/impostazioni/profilo" };
  }

  return { vai: dove.startsWith("/impostazioni/") ? "/impostazioni" : "/" };
}
