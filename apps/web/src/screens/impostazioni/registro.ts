import type { UserRole } from "@estia/contracts";

import { t } from "../../lingua.js";
import type { IconName } from "../../ui/index.js";
import { AltreCase, Copie, Manutenzione, Persone } from "../casa/pagine.js";
import { Aspetto } from "./Aspetto.js";
import { Dispositivi, PaginaAccount, ProfiloEVisibilita } from "./pagine.js";
import { TITOLI, type Chiave } from "./sezioni.js";

/**
 * Le pagine di Impostazioni e di La Casa, dichiarate una volta sola.
 *
 * Due posti e non uno (22/12/2026): in **Impostazioni** sta ciò che riguarda
 * chi guarda, ed è uguale per tutti; in **La Casa** ciò che si decide per
 * tutti, e lo vede solo chi ne ha il ruolo. Elenchi e rotte escono da qui, e
 * `ruoli` protegge entrambi: una voce non può mancare dall'elenco ed essere
 * aperta nella rotta.
 */
export interface Voce {
  chiave: Chiave;
  titolo: string;
  /** Che cosa ci si trova. */
  nota: string;
  icona: IconName;
  to: string;
  /** Chi la vede. Senza, la vedono tutti. */
  ruoli?: readonly UserRole[];
  componente: React.ComponentType;
}

export const IMPOSTAZIONI: readonly Voce[] = [
  {
    chiave: "profilo",
    componente: ProfiloEVisibilita,
    icona: "user",
    get nota(): string {
      return t("impostazioni.nota.profilo_visibilita");
    },
    get titolo(): string {
      return TITOLI.profilo;
    },
    to: "/impostazioni/profilo",
  },
  {
    chiave: "dispositivi",
    componente: Dispositivi,
    icona: "key",
    get nota(): string {
      return t("impostazioni.nota.dispositivi");
    },
    get titolo(): string {
      return TITOLI.dispositivi;
    },
    to: "/impostazioni/dispositivi",
  },
  {
    chiave: "aspetto",
    componente: Aspetto,
    icona: "eye",
    get nota(): string {
      return t("impostazioni.nota.aspetto");
    },
    get titolo(): string {
      return TITOLI.aspetto;
    },
    to: "/impostazioni/aspetto",
  },
  {
    chiave: "account",
    componente: PaginaAccount,
    icona: "shield",
    get nota(): string {
      return t("impostazioni.nota.account");
    },
    get titolo(): string {
      return TITOLI.account;
    },
    to: "/impostazioni/account",
  },
];

export const CASA: readonly Voce[] = [
  {
    chiave: "persone",
    componente: Persone,
    icona: "users",
    get nota(): string {
      return t("casa.nota.persone");
    },
    ruoli: ["instance_admin"],
    get titolo(): string {
      return TITOLI.persone;
    },
    to: "/casa/persone",
  },
  {
    chiave: "rete",
    componente: AltreCase,
    icona: "globe",
    get nota(): string {
      return t("casa.nota.rete");
    },
    // Chi modera ci arriva per le segnalazioni, che è il suo lavoro.
    ruoli: ["instance_admin", "instance_moderator"],
    get titolo(): string {
      return TITOLI.rete;
    },
    to: "/casa/rete",
  },
  {
    chiave: "copie",
    componente: Copie,
    icona: "download",
    get nota(): string {
      return t("casa.nota.copie");
    },
    ruoli: ["instance_admin"],
    get titolo(): string {
      return TITOLI.copie;
    },
    to: "/casa/copie",
  },
  {
    chiave: "manutenzione",
    componente: Manutenzione,
    icona: "settings",
    get nota(): string {
      return t("casa.nota.manutenzione");
    },
    ruoli: ["instance_admin"],
    get titolo(): string {
      return TITOLI.manutenzione;
    },
    to: "/casa/manutenzione",
  },
];

export function puoVedere(voce: Voce, ruolo: UserRole): boolean {
  return voce.ruoli === undefined || voce.ruoli.includes(ruolo);
}

/** Se per questo ruolo «La Casa» esiste. */
export function haLaCasa(ruolo: UserRole): boolean {
  return CASA.some((voce) => puoVedere(voce, ruolo));
}

/**
 * Gli indirizzi di prima. Un segnalibro non deve rompersi perché le pagine si
 * sono unite.
 */
export const VECCHI_INDIRIZZI: Readonly<Record<string, string>> = {
  "/amministrazione": "/casa",
  "/dispositivi": "/impostazioni/dispositivi",
  "/impostazioni/amministrazione/backup": "/casa/copie",
  "/impostazioni/amministrazione/collegate": "/casa/rete",
  "/impostazioni/amministrazione/estianet": "/casa/rete",
  "/impostazioni/amministrazione/inviti": "/casa/persone",
  "/impostazioni/amministrazione/persone": "/casa/persone",
  "/impostazioni/amministrazione/registro": "/casa/manutenzione",
  "/impostazioni/amministrazione/rete": "/casa/rete",
  "/impostazioni/amministrazione/stato": "/casa/manutenzione",
  "/impostazioni/chat": "/impostazioni/dispositivi#chiavi",
  "/impostazioni/informazioni": "/impostazioni/account",
  "/impostazioni/istanza": "/impostazioni/account",
  "/impostazioni/presenza": "/impostazioni/profilo",
  "/impostazioni/segnalazioni": "/impostazioni/account",
};
