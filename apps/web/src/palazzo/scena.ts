/**
 * Dove sta ogni cosa nel palazzo, e che cosa inquadra la vista.
 *
 * Sta fuori dal disegno perché è la parte che si sbaglia in silenzio: chi abita
 * dietro quale finestra, quanti piani servono, che cosa entra nello schermo.
 *
 * Le unità sono quelle dell'SVG. Il suolo è a 772; i piani crescono verso
 * l'alto, quindi chi abita già in Casa non cambia finestra quando la Casa
 * cresce.
 */

/** Le ore del giorno, che danno i colori alla scena. */
export type Ora = "alba" | "giorno" | "sera" | "notte";

export function oraDi(adesso: Date): Ora {
  const h = adesso.getHours();

  if (h < 6 || h >= 21) {
    return "notte";
  }

  if (h < 8) {
    return "alba";
  }

  return h < 17 ? "giorno" : "sera";
}

export interface Abitante {
  id: string;
  /** Vuoto per chi non ha il diritto di sapere chi abita dove. */
  nome: string;
  io?: boolean;
}

export interface Ospite {
  id: string;
  username: string;
  nome: string;
}

export interface CasaVicina {
  id: string;
  nome: string;
  stato: "risponde" | "tace";
}

export interface StatoPalazzo {
  /** Il nome sull'insegna. */
  nome: string;
  abitanti: readonly Abitante[];
  ospiti: readonly Ospite[];
  vicine: readonly CasaVicina[];
  /** Se la Casa parla con le altre. */
  rete: boolean;
  /** Se l'antenna avvisa i telefoni. */
  antenna: boolean;
  /** Quante copie ci sono in cantina, e se se ne fanno. */
  copie: { accese: boolean; quante: number };
}

export const PALAZZO_VUOTO: StatoPalazzo = {
  abitanti: [],
  antenna: false,
  copie: { accese: false, quante: 0 },
  nome: "",
  ospiti: [],
  rete: false,
  vicine: [],
};

/* ------------------------------ le finestre ------------------------------ */

const COLONNE = [640, 730, 826, 916] as const;
const PIANI_MINIMI = 3;
const PIANI_MASSIMI = 6;
/** Il davanzale del piano più basso. */
const PRIMO_PIANO = 492;
export const ALTEZZA_PIANO = 100;

/**
 * In che ordine si riempiono le dodici finestre dei primi tre piani: sparse, perché cinque luci in fila sembrerebbero un errore.
 */
const ORDINE = [5, 2, 8, 3, 6, 0, 11, 9, 1, 7, 10, 4] as const;

export interface Finestra {
  x: number;
  y: number;
  /** Il posto, contato dal basso: non cambia quando si aggiungono piani. */
  posto: number;
  chi?: Abitante;
}

export function pianiPer(abitanti: number): number {
  return Math.min(PIANI_MASSIMI, Math.max(PIANI_MINIMI, Math.ceil(abitanti / COLONNE.length)));
}

/** Il posto dell'ennesima persona: sparse nei primi tre piani, poi in ordine. */
function postoDi(indice: number): number {
  return ORDINE[indice] ?? indice;
}

/** Una finestra per posto. Chi non ci sta resta nell'elenco delle persone. */
export function finestreDi(abitanti: readonly Abitante[]): Finestra[] {
  const posti = pianiPer(abitanti.length) * COLONNE.length;
  const chi = new Map<number, Abitante>();

  abitanti.slice(0, posti).forEach((abitante, i) => {
    chi.set(postoDi(i), abitante);
  });

  return Array.from({ length: posti }, (_, posto) => {
    const abitante = chi.get(posto);

    return {
      posto,
      x: COLONNE[posto % COLONNE.length] ?? COLONNE[0],
      y: PRIMO_PIANO - Math.floor(posto / COLONNE.length) * ALTEZZA_PIANO,
      ...(abitante === undefined ? {} : { chi: abitante }),
    };
  });
}

/** Di quanto sale il tetto rispetto ai tre piani di partenza. */
export function crescita(abitanti: number): number {
  return (pianiPer(abitanti) - PIANI_MINIMI) * ALTEZZA_PIANO;
}

/* ------------------------------- la vista -------------------------------- */

/** Che cosa si sta guardando. `soglia` è chi non è ancora entrato. */
export type Vista = "fuori" | "soglia" | "persone" | "case" | "copie" | "cura" | "tu";

export interface Riquadro {
  x: number;
  y: number;
  w: number;
  h: number;
}

/** Il pezzo di scena da far stare nello spazio libero. */
export function riquadroDi(vista: Vista, su: number, mia: Finestra | undefined): Riquadro {
  switch (vista) {
    case "persone":
      return { h: 540 + su, w: 440, x: 585, y: 250 - su };
    case "case":
      return { h: 690, w: 1520, x: 120, y: 150 };
    case "copie":
      return { h: 215, w: 390, x: 605, y: 768 };
    case "cura":
      return { h: 260, w: 460, x: 570, y: 55 - su };
    case "tu":
      return mia === undefined
        ? { h: 540 + su, w: 440, x: 585, y: 250 - su }
        : { h: 180, w: 160, x: mia.x - 61, y: mia.y - 50 };
    case "fuori":
    case "soglia":
      return { h: 860 + su, w: 480, x: 560, y: 120 - su };
  }
}

/** Lo spazio libero dello schermo, in pixel. */
export interface Spazio {
  sinistra: number;
  alto: number;
  destra: number;
  basso: number;
}

/** Il centro di `spazio` che inquadra tutto `riquadro`, come `transform` CSS. */
export function inquadra(spazio: Spazio, riquadro: Riquadro, centro?: number): string {
  const largo = Math.max(1, spazio.destra - spazio.sinistra);
  const alto = Math.max(1, spazio.basso - spazio.alto);
  const scala = Math.min(largo / riquadro.w, alto / riquadro.h);
  const cx = centro ?? (spazio.sinistra + spazio.destra) / 2;
  const cy = (spazio.alto + spazio.basso) / 2;
  const n = (v: number): string => String(Math.round(v * 1000) / 1000);

  return `translate(${n(cx)}px, ${n(cy)}px) scale(${n(scala)}) translate(${n(-(riquadro.x + riquadro.w / 2))}px, ${n(-(riquadro.y + riquadro.h / 2))}px)`;
}
