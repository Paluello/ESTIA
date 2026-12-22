/**
 * Come si chiamano le pagine di Impostazioni e di La Casa, in un posto solo.
 *
 * Sta qui e non in `registro.ts` per una ragione meccanica: `registro.ts`
 * importa le schermate, ogni schermata importa `Sezione`, e se `Sezione`
 * andasse a leggere il registro si chiuderebbe un cerchio. Questo file non
 * importa altro che la tabella delle frasi, quindi non può chiuderne nessuno.
 */

import { t } from "../../lingua.js";

export type Chiave =
  | "impostazioni"
  | "profilo"
  | "dispositivi"
  | "aspetto"
  | "account"
  | "casa"
  | "persone"
  | "rete"
  | "copie"
  | "manutenzione";

/** Le pagine che valgono per tutta la Casa, e non per chi guarda. */
const DELLA_CASA: ReadonlySet<Chiave> = new Set([
  "casa",
  "persone",
  "rete",
  "copie",
  "manutenzione",
]);

export function inCasa(chiave: Chiave): boolean {
  return DELLA_CASA.has(chiave);
}

/** Si legge nella lingua di chi guarda nel momento in cui lo si chiede. */
export const TITOLI: Readonly<Record<Chiave, string>> = {
  get account(): string {
    return t("sezioni.account");
  },
  get aspetto(): string {
    return t("sezioni.aspetto");
  },
  get casa(): string {
    return t("nav.casa");
  },
  get copie(): string {
    return t("sezioni.copie");
  },
  get dispositivi(): string {
    return t("sezioni.dispositivi");
  },
  get impostazioni(): string {
    return t("nav.impostazioni");
  },
  get manutenzione(): string {
    return t("sezioni.manutenzione");
  },
  get persone(): string {
    return t("sezioni.persone");
  },
  get profilo(): string {
    return t("sezioni.profilo");
  },
  get rete(): string {
    return t("sezioni.rete");
  },
};
