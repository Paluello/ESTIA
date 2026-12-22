import { useEffect, useRef, useState } from "react";

import { impronta } from "./impronta.js";
import {
  crescita,
  finestreDi,
  type CasaVicina,
  type Finestra,
  type Ora,
  type Ospite,
  type StatoPalazzo,
  type Vista,
} from "./scena.js";
import { Visitatore } from "./Visitatore.js";
import "./palazzo.css";

/**
 * Il palazzo: la Casa vista da fuori, disegnata con i suoi dati.
 *
 * Ogni cosa che si muove dice qualcosa di vero: chi bussa ha chiesto di
 * entrare, una finestra aperta è una persona, le casse in cantina sono le
 * copie, i fili sono EstiaNet, le onde dell'antenna gli avvisi ai telefoni.
 *
 * **Per chi non vede è muto** (`aria-hidden`): le stesse cose le dicono la
 * frase in alto e il menu, che sono testo e pulsanti veri. Toccare il disegno
 * è una scorciatoia, mai l'unica strada.
 *
 * I colori che cambiano con l'ora sono variabili in `palazzo.css`; quelli
 * scritti qui sono di oggetti che a ogni ora restano uguali.
 */

export type Parte = "persone" | "case" | "copie" | "cura" | "tu";

export interface PalazzoProps {
  stato: StatoPalazzo;
  ora: Ora;
  vista: Vista;
  /** Il `transform` della vista: lo calcola chi sa quanto spazio c'è. */
  inquadratura: string;
  /** Ferma il primo movimento: la scena nasce già inquadrata. */
  ferma?: boolean;
  /** Che cosa si può toccare. */
  toccabili?: ReadonlySet<Parte>;
  onTocca?: (parte: Parte) => void;
}

const SUOLO = 772;

const v = (nome: string): string => `var(--p-${nome})`;

/** Un nome che stia in un cartellino. */
function corto(nome: string, massimo: number): string {
  return nome.length <= massimo ? nome : `${nome.slice(0, massimo - 1).trimEnd()}…`;
}

/* ------------------------------- lo sfondo ------------------------------- */

const ASTRO: Readonly<Record<Ora, readonly [number, number]>> = {
  alba: [350, 500],
  giorno: [1240, 70],
  notte: [1210, 90],
  sera: [1330, 500],
};

const STELLE = Array.from({ length: 80 }, (_, i) => ({
  r: 1 + (i % 3) * 0.6,
  ritardo: -((i * 1.37) % 4),
  x: ((i * 733) % 2700) - 500,
  y: ((i * 397) % 760) - 400,
}));

const NUVOLE = [
  { ritardo: 0, scala: 1, y: 70 },
  { ritardo: -34, scala: 0.7, y: 180 },
  { ritardo: -61, scala: 1.25, y: -70 },
] as const;

function Cielo({ ora }: { ora: Ora }): React.ReactElement {
  const [x, y] = ASTRO[ora];

  return (
    <>
      <rect fill="url(#p-cielo)" height="2600" width="10000" x="-4000" y="-1800" />
      <g className="palazzo__stelle" fill="#fff">
        {STELLE.map((s) => (
          <circle
            className="palazzo__stella"
            cx={s.x}
            cy={s.y}
            key={`${String(s.x)}-${String(s.y)}`}
            r={s.r}
            style={{ animationDelay: `${String(s.ritardo)}s` }}
          />
        ))}
      </g>
      <g
        className="palazzo__astro"
        style={{ transform: `translate(${String(x)}px, ${String(y)}px)` }}
      >
        <circle fill={v("sole")} opacity=".18" r="78" />
        <circle fill={v("sole")} r="46" />
        <g className="palazzo__crateri" fill="#000">
          <circle cx="-14" cy="-10" r="9" />
          <circle cx="12" cy="10" r="13" />
          <circle cx="16" cy="-20" r="5" />
          <circle cx="-16" cy="20" r="5" />
        </g>
      </g>
      <g fill={v("nube")} opacity=".88">
        {NUVOLE.map((n) => (
          <g
            className="palazzo__nube"
            key={n.y}
            style={{ animationDelay: `${String(n.ritardo)}s` }}
          >
            <path
              d="M0 60q-34 0-34-24t32-24q8-32 44-28 24-26 54-4 44-4 44 32 32 2 32 24t-34 24z"
              transform={`translate(0 ${String(n.y)}) scale(${String(n.scala)})`}
            />
          </g>
        ))}
      </g>
      <path
        d="M-4000 800V600Q-600 520 0 610T700 570 1300 600 2000 540 6000 600V800z"
        fill={v("colle")}
      />
      <path
        d="M-4000 800V680Q-300 610 260 690T1100 640 1900 680 6000 660V800z"
        fill={v("colle2")}
      />
      {/* Campi e filari, che danno la distanza. */}
      <g fill="none" stroke={v("colle")} strokeWidth="3" opacity=".7">
        <path d="M-300 690Q-60 650 150 700M-320 710Q-60 672 120 722M-330 730Q-60 694 90 744" />
        <path d="M1420 700Q1640 660 1980 706M1440 722Q1660 684 1990 728" />
      </g>
      <g fill={v("prato")}>
        {[-60, -36, -12, 400, 420, 1420, 1440, 1460, 1640].map((cx, i) => (
          <ellipse cx={cx} cy={672 + (i % 3) * 5} key={cx} rx="7" ry={24 + (i % 2) * 6} />
        ))}
      </g>
    </>
  );
}

/** Un albero a chiome tonde, con la luce da sinistra. */
function Albero({ x, s }: { x: number; s: number }): React.ReactElement {
  return (
    <g transform={`translate(${String(x)} ${String(SUOLO + 4)}) scale(${String(s)})`}>
      <path
        d="M-6 0q3-34 1-70h9q-1 36 3 70zM0-52l-20-24M3-60l18-22"
        fill="#5E402C"
        stroke="#5E402C"
        strokeWidth="4"
      />
      <g className="palazzo__chioma">
        <path
          d="M-2-172q26-4 34 20 24 4 22 30 12 22-10 36-20 14-46 8-30 8-48-10-18-20-4-38-4-28 22-32 8-14 30-14z"
          fill={v("chioma")}
        />
        <path
          d="M32-152q24 4 22 30 12 22-10 36-20 14-46 8 38-6 44-32 6-24-10-42z"
          fill={v("chioma2")}
        />
        <g fill={v("chioma3")}>
          <circle cx="-22" cy="-138" r="5" />
          <circle cx="-34" cy="-112" r="4" />
          <circle cx="-8" cy="-116" r="4" />
          <circle cx="4" cy="-150" r="4" />
          <circle cx="12" cy="-98" r="4" />
        </g>
      </g>
    </g>
  );
}

/* ----------------------------- le altre Case ----------------------------- */

/** Dove stanno all'orizzonte, e quale forma hanno: tre, che si ripetono. */
const VICINATO = [
  { forma: "officina", x: 150 },
  { forma: "villetta", x: 1200 },
  { forma: "torre", x: 1450 },
  { forma: "villetta", x: -70 },
] as const;

function Vicina({
  casa,
  forma,
  x,
}: {
  casa: CasaVicina;
  forma: (typeof VICINATO)[number]["forma"];
  x: number;
}): React.ReactElement {
  const sveglia = casa.stato === "risponde";
  const luce = sveglia ? v("luce") : v("vetro");
  const largo = forma === "officina" ? 230 : forma === "villetta" ? 200 : 104;

  return (
    <g
      className={`palazzo__vicina palazzo__vicina--${casa.stato}`}
      transform={`translate(${String(x)} 0)`}
    >
      {forma === "officina" && (
        <>
          <path d="M34 664V558h18v106z" fill={v("lontano2")} />
          <path d="M31 552h24v9H31z" fill={v("tetto2")} />
          <path d="M0 660h230v114H0z" fill={v("lontano")} />
          <path d="M0 662v-48l58 48v-48l58 48v-48l58 48v-48l56 48z" fill={v("tetto")} />
          <path
            d="M8 660v-29l36 29zM66 660v-29l36 29zM124 660v-29l36 29zM182 660v-29l34 29z"
            fill={luce}
            opacity=".8"
          />
          <path d="M18 690h42v36H18zM74 690h42v36H74z" fill={luce} />
          <path
            d="M39 690v36M18 708h42M95 690v36M74 708h42"
            stroke={v("lontano")}
            strokeWidth="3"
          />
          <path d="M146 698h62v76h-62z" fill={v("lontano2")} />
          <path
            d="M146 712h62M146 727h62M146 742h62M146 757h62"
            stroke={v("lontano")}
            strokeWidth="1.500"
            opacity=".5"
          />
        </>
      )}
      {forma === "villetta" && (
        <>
          <path d="M142 640v-42h18v56z" fill={v("lontano2")} />
          <path d="M14 676h172v98H14z" fill={v("lontano")} />
          <path d="M0 682 100 608l100 74z" fill={v("tetto")} />
          <path d="M100 608l100 74h-34z" fill={v("tetto2")} />
          <circle cx="100" cy="656" fill={luce} r="9" />
          <path d="M34 700h32v34H34zM136 700h32v34h-32z" fill={luce} />
          <path
            d="M50 700v34M34 716h32M152 700v34M136 716h32"
            stroke={v("lontano")}
            strokeWidth="3"
          />
          <path d="M84 774v-46q0-16 16-16t16 16v46z" fill={v("lontano2")} />
        </>
      )}
      {forma === "torre" && (
        <>
          <path d="M8 566h88v208H8z" fill={v("lontano")} />
          <path d="M74 566h22v208H74z" fill="#000" opacity=".1" />
          <path d="M0 568 52 510l52 58z" fill={v("tetto")} />
          <path d="M52 510l52 58H78z" fill={v("tetto2")} />
          <path
            d="M22 590h20v30H22zM54 590h20v30H54zM22 642h20v30H22zM54 642h20v30H54zM22 694h20v30H22z"
            fill={luce}
          />
          <path d="M52 774v-50q0-12 12-12t12 12v50z" fill={v("lontano2")} />
        </>
      )}
      <g className="palazzo__cartello" transform={`translate(${String(largo / 2)} 806)`}>
        <rect fill="#fff" height="30" rx="4" width="196" x="-98" y="-15" />
        <circle cx="-80" cy="0" fill={sveglia ? "#2E7D55" : "#A3988A"} r="6" />
        <text fill="#1B2A25" fontSize="18" fontWeight="700" x="-66" y="6.500">
          {corto(casa.nome, 17)}
        </text>
      </g>
    </g>
  );
}

/* ------------------------------ le finestre ------------------------------ */

const TINTE = ["#A8432A", "#2F6480", "#73364B", "#B67A14", "#3B6E57"] as const;
const DENTRO = ["gatto", "lampada", "tende", "pianta", "libri", "tenda"] as const;

/** Che cosa si vede da una finestra aperta: una cosa a testa, sempre la stessa. */
function Dentro({ x, y, seme }: { x: number; y: number; seme: number }): React.ReactElement {
  const tinta = TINTE[(seme >>> 5) % TINTE.length] ?? TINTE[0];

  switch (DENTRO[seme % DENTRO.length]) {
    case "gatto":
      return (
        <g fill="#2A2422">
          <path
            className="palazzo__coda"
            d={`M${String(x + 25)} ${String(y + 60)}q12 2 8 20`}
            fill="none"
            stroke="#2A2422"
            strokeLinecap="round"
            strokeWidth="4"
          />
          <path d={`M${String(x + 7)} ${String(y + 66)}q-1-16 9-18 11 1 11 18z`} />
          <path
            d={`M${String(x + 8)} ${String(y + 46)}l-.5-11 5.500 4.500h7l5.500-4.500-.5 11q-1 8-8.500 8t-8.500-8z`}
          />
          <g className="palazzo__occhi" fill="#FFE08A">
            <circle cx={x + 13} cy={y + 45} r="1.700" />
            <circle cx={x + 20} cy={y + 45} r="1.700" />
          </g>
        </g>
      );
    case "lampada":
      return (
        <g>
          <path d={`M${String(x + 19)} ${String(y)}v13`} stroke="#3A2B22" strokeWidth="1.500" />
          <path d={`M${String(x + 8)} ${String(y + 24)}q1-12 11-12t11 12z`} fill={tinta} />
          <ellipse cx={x + 19} cy={y + 24.5} fill="#FFF3C4" rx="7" ry="2" />
        </g>
      );
    case "tende":
      return (
        <g>
          <path
            d={`M${String(x)} ${String(y)}h15q1 30-9 44l-6 4zM${String(x + 38)} ${String(y)}h-15q-1 30 9 44l6 4z`}
            fill="#fff"
            opacity=".9"
          />
          <path
            d={`M${String(x + 5)} ${String(y)}q1 26-3 42M${String(x + 33)} ${String(y)}q-1 26 3 42`}
            fill="none"
            opacity=".12"
            stroke="#000"
            strokeWidth="1.500"
          />
        </g>
      );
    case "pianta":
      return (
        <g>
          <path
            d={`M${String(x + 14)} ${String(y + 54)}q-12-6-11-20 11 3 12 18 0-18 7-26 8 10 0 27 5-14 13-14 0 13-13 16z`}
            fill="#4E8A5E"
          />
          <path
            d={`M${String(x + 11)} ${String(y + 53)}h16l-2 13H${String(x + 13)}z`}
            fill="#C9683C"
          />
        </g>
      );
    case "libri":
      return (
        <g>
          <path d={`M${String(x)} ${String(y + 46)}h38v3H${String(x)}z`} fill="#8A5B2C" />
          <path
            d={`M${String(x + 4)} ${String(y + 30)}h5v16h-5zM${String(x + 21)} ${String(y + 32)}h5v14h-5z`}
            fill={tinta}
          />
          <path d={`M${String(x + 9)} ${String(y + 27)}h4v19h-4z`} fill="#2F6480" />
          <path d={`M${String(x + 13)} ${String(y + 31)}h6v15h-6z`} fill="#D99C36" />
          <path d={`M${String(x + 28)} ${String(y + 33)}l4-1 3 13-4 1z`} fill="#3B6E57" />
        </g>
      );
    default:
      return (
        <g>
          <path
            d={`M${String(x)} ${String(y)}h38v11q-4.700 6-9.500 0-4.700 6-9.500 0-4.700 6-9.500 0-4.700 6-9.500 0z`}
            fill={tinta}
          />
          <path
            d={`M${String(x + 9.5)} ${String(y)}v11M${String(x + 28.5)} ${String(y)}v11`}
            opacity=".25"
            stroke="#000"
            strokeWidth="1"
          />
        </g>
      );
  }
}

/** I posti che hanno un balcone: sono muri, non dipendono da chi ci abita. */
const BALCONI: ReadonlySet<number> = new Set([5, 0, 11, 14, 17, 20]);

function Balcone({ x, y }: { x: number; y: number }): React.ReactElement {
  return (
    <g>
      <path d={`M${String(x - 25)} ${String(y + 79)}h88l-6 7h-76z`} fill="#000" opacity=".16" />
      <path
        d={`M${String(x - 17)} ${String(y + 56)}q-7-15 5-15 3-11 11-3 11-3 6 18zM${String(x + 36)} ${String(y + 56)}q-4-18 8-14 11-7 12 14z`}
        fill="#4E8A5E"
      />
      <g fill="#E0654A">
        <circle cx={x - 9} cy={y + 43} r="3.200" />
        <circle cx={x + 1} cy={y + 45} r="3.200" />
        <circle cx={x + 47} cy={y + 42} r="3.200" />
        <circle cx={x + 40} cy={y + 47} r="2.600" />
      </g>
      <path
        d={`M${String(x - 20)} ${String(y + 55)}h27v8h-24zM${String(x + 31)} ${String(y + 55)}h27l-3 8h-24z`}
        fill="#C9683C"
      />
      <path d={`M${String(x - 25)} ${String(y + 49)}h88`} stroke={v("ferro")} strokeWidth="3" />
      <path
        d={Array.from(
          { length: 12 },
          (_, k) => `M${String(x - 24 + k * 7.8)} ${String(y + 49)}v24`,
        ).join("")}
        stroke={v("ferro")}
        strokeWidth="1.500"
      />
      <rect fill={v("pietra")} height="7" rx="1" width="94" x={x - 28} y={y + 72} />
    </g>
  );
}

function Infisso({ finestra }: { finestra: Finestra }): React.ReactElement {
  const { chi, posto, x, y } = finestra;

  return (
    <g
      className={
        chi === undefined ? "palazzo__finestra palazzo__finestra--chiusa" : "palazzo__finestra"
      }
    >
      <path d={`M${String(x - 7)} ${String(y - 6)}h52l3-6h-58z`} fill={v("pietra")} />
      <rect fill={v("cornice")} height="76" width="48" x={x - 5} y={y - 6} />
      <rect fill={v("luce")} height="66" width="38" x={x} y={y} />
      {chi !== undefined && <Dentro seme={impronta(chi.id)} x={x} y={y} />}
      <path d={`M${String(x)} ${String(y)}h38v4H${String(x)}z`} fill="#000" opacity=".13" />
      <path
        d={`M${String(x + 19)} ${String(y)}v66M${String(x)} ${String(y + 25)}h38`}
        stroke={v("cornice")}
        strokeWidth="2.600"
      />
      {[true, false].map((sinistra) => (
        <g
          className={`palazzo__imposta palazzo__imposta--${sinistra ? "sx" : "dx"}`}
          key={String(sinistra)}
        >
          <rect
            fill={v("persiana")}
            height="70"
            width="16"
            x={sinistra ? x - 19 : x + 41}
            y={y - 2}
          />
          <path
            d={Array.from(
              { length: 11 },
              (_, k) =>
                `M${String((sinistra ? x - 19 : x + 41) + 2.5)} ${String(y + 3 + k * 6)}h11`,
            ).join("")}
            stroke={v("persiana2")}
            strokeWidth="1.700"
          />
        </g>
      ))}
      <rect fill={v("pietra")} height="6" width="54" x={x - 8} y={y + 66} />
      <path d={`M${String(x - 6)} ${String(y + 72)}h50v3h-48z`} fill="#000" opacity=".1" />
      {BALCONI.has(posto) && <Balcone x={x} y={y} />}
    </g>
  );
}

/** Il cartellino col nome, sopra a tutto: si legge quando ci si avvicina. */
function Cartellino({ finestra }: { finestra: Finestra }): React.ReactElement | null {
  const { chi, x, y } = finestra;

  return chi === undefined || chi.nome === "" ? null : (
    <g className={chi.io === true ? "palazzo__nome palazzo__nome--mio" : "palazzo__nome"}>
      <rect fill="#fff" height="15" rx="3" width="66" x={x - 14} y={y + 70} />
      <text
        fill="#1B2A25"
        fontSize="9.600"
        fontWeight="700"
        textAnchor="middle"
        x={x + 19}
        y={y + 80.7}
      >
        {corto(chi.nome, 11)}
      </text>
    </g>
  );
}

/* ------------------------------- il palazzo ------------------------------ */

function Tetto({ antenna }: { antenna: boolean }): React.ReactElement {
  return (
    <>
      <g>
        <path d="M886 176h38v60h-38z" fill={v("tetto2")} />
        <path d="M912 176h12v60h-12z" fill="#000" opacity=".14" />
        <path d="M886 190h38M886 204h38" opacity=".18" stroke="#000" strokeWidth="1.500" />
        <path d="M881 166h48v11h-48z" fill={v("pietra")} />
        <path d="M892 156h9v11h-9zM909 156h9v11h-9z" fill={v("tetto")} />
        <g className="palazzo__fumo" fill={v("nube")}>
          {[0, 2, 4].map((d) => (
            <circle cx="905" cy="150" key={d} r="14" style={{ animationDelay: `-${String(d)}s` }} />
          ))}
        </g>
      </g>
      <g className="palazzo__antenna">
        <path
          d="M680 244v-94M656 160h48M662 175h36M668 190h24"
          fill="none"
          stroke={v("ferro")}
          strokeLinecap="round"
          strokeWidth="3.500"
        />
        {antenna && (
          <g fill="none" stroke="#EDB03A" strokeWidth="4">
            {[0, 0.8, 1.6].map((d) => (
              <circle
                className="palazzo__onda"
                cx="680"
                cy="158"
                key={d}
                r="42"
                style={{ animationDelay: `${String(d)}s` }}
              />
            ))}
          </g>
        )}
      </g>
      <path d="M586 262 634 212H966L1014 262z" fill={v("tetto")} />
      <path d="M800 212h166l48 50H800z" fill={v("tetto2")} opacity=".4" />
      {/* I coppi: tre file sfalsate. */}
      <g fill="none" opacity=".5" stroke={v("tetto2")} strokeWidth="1.800">
        {[0, 1, 2].map((fila) => {
          const y = 224 + fila * 14;
          const dx = (y - 212) * 0.96;
          const x = 634 - dx;
          const quanti = Math.floor((332 + dx * 2) / 14);

          return (
            <path
              d={`M${String(x + (fila % 2) * 3)} ${String(y)}${"q7 6 14 0".repeat(quanti)}`}
              key={fila}
            />
          );
        })}
      </g>
      {/* L'abbaino, con la sua finestrella. */}
      <path d="M770 240v-32l30-22 30 22v32z" fill={v("muro")} />
      <path d="M762 212l38-29 38 29-4 5-34-26-34 26z" fill={v("tetto2")} />
      <circle cx="800" cy="220" fill={v("cornice")} r="12" />
      <circle cx="800" cy="220" fill={v("luce")} r="9" />
      <path d="M800 211v18M791 220h18" stroke={v("cornice")} strokeWidth="2" />
      <path d="M583 259h434v7H583z" fill={v("pietra")} />
    </>
  );
}

function PianoTerra({ nome }: { nome: string }): React.ReactElement {
  const testo = corto(nome, 26);

  return (
    <>
      <path d="M606 593h388v180H606z" fill={v("zoccolo")} />
      <path
        d="M606 622h388M606 652h388M606 682h388M606 712h388M606 742h388M650 593v29M740 593v29M836 593v29M944 593v29M620 622v30M716 622v30M850 622v30M974 622v30M716 682v30M850 682v30M974 682v30M620 682v30M716 742v30M850 742v30M974 742v30M620 742v30"
        stroke={v("zoccolo2")}
        strokeWidth="2"
      />
      <path d="M960 593h34v180h-34z" fill="#000" opacity=".08" />
      <path d="M598 581h404v13H598z" fill={v("cornice")} />
      <path d="M600 594h400v5H600z" fill="#000" opacity=".12" />

      {[634, 896].map((x) => (
        <g key={x}>
          <path d={`M${String(x)} 730v-66q0-33 33-33t33 33v66z`} fill={v("cornice")} />
          <path d={`M${String(x + 6)} 724v-60q0-27 27-27t27 27v60z`} fill={v("luce")} />
          <path
            d={`M${String(x + 6)} 700q14-12 27 0 14-12 27 0v24H${String(x + 6)}z`}
            fill="#fff"
            opacity=".75"
          />
          <path
            d={`M${String(x + 33)} 637v87M${String(x + 6)} 676h54`}
            stroke={v("cornice")}
            strokeWidth="3"
          />
          <path d={`M${String(x - 4)} 730h74v7h-74z`} fill={v("pietra")} />
          <path d={`M${String(x + 29)} 626h8l2 12h-12z`} fill={v("pietra")} />
        </g>
      ))}

      {/* La porta, con l'atrio illuminato dietro. */}
      <path d="M740 772V664q0-44 44-44t44 44v108z" fill={v("cornice")} />
      <path d="M749 772V666q0-36 35-36t35 36v106z" fill="#FFD572" />
      <path d="M749 772l14-26h42l14 26z" fill="#E0A640" />
      <path d="M784 630v22" stroke="#7A4A1E" strokeWidth="1.500" />
      <path d="M776 662q0-10 8-10t8 10z" fill="#A8432A" />
      <g className="palazzo__anta">
        <path d="M749 772V666q0-36 35-36t35 36v106z" fill={v("persiana")} />
        <path d="M757 668q1-28 24-30v30zM787 668v-30q23 2 24 30z" fill={v("luce")} opacity=".85" />
        <path
          d="M757 678h24v34h-24zM787 678h24v34h-24zM757 720h24v42h-24zM787 720h24v42h-24z"
          fill={v("persiana2")}
        />
        <path d="M784 632v140" stroke={v("persiana2")} strokeWidth="1.800" />
        <circle cx="791" cy="716" fill="#EDB03A" r="3.400" />
        <circle cx="777" cy="716" fill="#EDB03A" r="3.400" />
        <path d="M811 700h5v7h-5z" fill="#EDB03A" />
      </g>
      <path d="M732 768h104v8H732z" fill={v("pietra")} />
      <path d="M722 775h124v7H722z" fill={v("zoccolo2")} />

      {/* L'insegna: smalto bianco e blu, come i numeri civici. */}
      {testo !== "" && (
        <g>
          <path d="M716 596h136v20H716z" fill="#000" opacity=".16" transform="translate(1.500 2)" />
          <rect fill="#fff" height="20" rx="3" width="136" x="716" y="596" />
          <rect
            fill="none"
            height="16"
            rx="2"
            stroke="#2F4F6E"
            strokeWidth="1.400"
            width="132"
            x="718"
            y="598"
          />
          <text
            className="palazzo__insegna"
            fill="#2F4F6E"
            fontSize={testo.length > 18 ? 8.5 : 11}
            fontWeight="700"
            textAnchor="middle"
            x="784"
            y={testo.length > 18 ? 609 : 610}
          >
            {testo}
          </text>
        </g>
      )}

      {/* Il lampione a muro. */}
      <g className="palazzo__lume">
        <circle cx="712" cy="664" fill="url(#p-alone)" r="74" />
      </g>
      <path d="M724 640h-12v8" fill="none" stroke={v("ferro")} strokeWidth="2.600" />
      <path d="M704 650h16l3 20h-22z" fill={v("ferro")} />
      <path d="M707 653h10l2 14h-14z" fill="#FFE08A" />

      {/* Le due piante ai lati della porta. */}
      {[724, 612].map((x) => (
        <g key={x} transform={`translate(${String(x)} 772)`}>
          <ellipse cx="0" cy="-42" fill={v("chioma2")} rx="10" ry="27" />
          <ellipse cx="-3" cy="-44" fill={v("chioma")} rx="6" ry="22" />
          <path d="M-10-18h20l-3 18H-7z" fill="#C9683C" />
          <path d="M-12-21h24v5h-24z" fill="#DB7C4C" />
        </g>
      ))}
    </>
  );
}

function Bicicletta(): React.ReactElement {
  return (
    <g
      fill="none"
      stroke="#2F6480"
      strokeLinecap="round"
      strokeWidth="2.800"
      transform="translate(538 777)"
    >
      <g stroke={v("ferro")} strokeWidth="2.400">
        <circle cx="0" cy="-15" r="14.500" />
        <circle cx="46" cy="-15" r="14.500" />
        <path
          d="M0-29.500v29M-14.500-15h29M46-29.500v29M31.500-15h29"
          opacity=".5"
          strokeWidth=".8"
        />
      </g>
      <path d="M0-15l12-20h24l10 20M12-35l9 20 15-20M0-15h21M9-41l3 6M36-35l-2-9h-7" />
      <path d="M4-42h11" stroke="#5B3A22" strokeWidth="4" />
      <path d="M38-34h15v-10H36z" fill="#C49A62" stroke="#8A5B2C" strokeWidth="1.500" />
    </g>
  );
}

/** I panni stesi fra il palazzo e l'albero. */
function Panni(): React.ReactElement {
  return (
    <g className="palazzo__panni">
      <path d="M606 558q-56 26-122 22" fill="none" stroke={v("ferro")} strokeWidth="1.500" />
      <path d="M568 571h22l3 14-6-1v21h-16v-21l-6 1z" fill="#C6472F" />
      <path d="M532 579h26v27h-26z" fill="#fff" style={{ animationDelay: "-1s" }} />
      <path
        d="M501 581h22l-1 38h-8l-2-22-2 22h-8z"
        fill="#2F6480"
        style={{ animationDelay: "-2s" }}
      />
    </g>
  );
}

/* ------------------------------- la cantina ------------------------------ */

const SASSI = Array.from({ length: 46 }, (_, i) => ({
  rx: 10 + (i % 4) * 6,
  ry: 6 + (i % 3) * 3,
  x: ((i * 311) % 2700) - 500,
  y: 850 + ((i * 89) % 320),
}));

const BOTTIGLIE = ["#1F5A45", "#73364B", "#1F5A45", "#A8432A"] as const;

function Cantina({ accese, quante }: { accese: boolean; quante: number }): React.ReactElement {
  return (
    <>
      <path d="M632 972V840q0-40 40-40h256q40 0 40 40v132z" fill={v("mattone2")} />
      <path d="M642 962V842q0-32 32-32h252q32 0 32 32v120z" fill={v("cantina")} />
      <g opacity=".28" stroke={v("mattone2")} strokeWidth="1.500">
        <path d="M646 834h308M642 856h316M642 878h316M642 900h316M642 922h316M642 944h316" />
        <path d="M690 812v22M770 812v22M850 812v22M930 812v22M660 834v22M730 834v22M880 834v22M700 856v22M780 878v22M840 856v22M930 856v22M900 878v22M940 900v22" />
      </g>
      <g className="palazzo__lampadina" data-accesa={accese}>
        <circle cx="800" cy="850" fill="url(#p-alone)" r="92" />
      </g>
      <path d="M800 810v22" stroke="#3B2A20" strokeWidth="2.500" />
      <path d="M795 830h10v6h-10z" fill="#3B2A20" />
      <circle cx="800" cy="842" fill={accese ? "#FFE08A" : "#7A6552"} r="7.500" />

      {/* Lo scaffale: bottiglie e barattoli. */}
      <path d="M652 846v116M776 846v116" stroke="#6F523E" strokeWidth="6" />
      <path d="M650 886h128M650 934h128" stroke="#6F523E" strokeWidth="6" />
      {BOTTIGLIE.map((colore, i) => (
        <path
          d={`M${String(664 + i * 26)} 931v-24q0-4 4-6v-9h8v9q4 2 4 6v24z`}
          fill={colore}
          key={`${colore}-${String(i)}`}
        />
      ))}
      <path
        d="M662 883v-18h22v18zM690 883v-24h20v24zM716 883v-15h24v15zM746 883v-21h18v21z"
        fill="#D9853B"
      />
      <path
        d="M661 861h24v5h-24zM689 855h22v5h-22zM715 864h26v5h-26zM745 858h20v5h-20z"
        fill="#E9DDC2"
      />
      <path d="M642 958h316v8H642z" fill="#6F523E" />

      {Array.from({ length: Math.min(7, quante) }, (_, i) => {
        const fila = i < 3 ? 0 : i < 5 ? 1 : 2;
        const nella = i < 3 ? i : i < 5 ? i - 3 : i - 5;
        const x = 806 + nella * 48 + (fila === 0 ? 0 : 24);
        const y = 922 - fila * 38;

        return (
          <g className="palazzo__cassa" key={i}>
            <rect
              fill="#DDAA63"
              height="35"
              stroke="#8A5B2C"
              strokeWidth="2.600"
              width="44"
              x={x}
              y={y}
            />
            <path
              d={`M${String(x)} ${String(y + 12)}h44M${String(x)} ${String(y + 23.5)}h44`}
              stroke="#8A5B2C"
              strokeWidth="1.800"
            />
            <path
              d={`M${String(x + 3)} ${String(y + 2)}h4v31h-4zM${String(x + 37)} ${String(y + 2)}h4v31h-4z`}
              fill="#C08B46"
            />
            <circle cx={x + 22} cy={y + 17.5} fill="#A8432A" r="6" />
            <path
              d={`M${String(x + 19)} ${String(y + 17.5)}l2.200 2.400 4-4.600`}
              fill="none"
              stroke="#fff"
              strokeWidth="1.600"
            />
          </g>
        );
      })}
    </>
  );
}

/* ------------------------------ chi bussa -------------------------------- */

type Uscita = "entra" | "via";

interface Congedo {
  ospite: Ospite;
  come: Uscita;
}

/** Quanto ci mette chi se ne va a uscire dalla scena. */
const CONGEDO_MS = { entra: 2_600, via: 4_000 } as const;

/**
 * Chi era alla porta e non c'è più: o è entrato, e allora abita qui, o se n'è
 * andato. Si guarda la differenza fra uno stato e il successivo, così
 * l'animazione è giusta anche quando la decisione è stata presa altrove, per
 * esempio dal terminale.
 */
function useCongedo(stato: StatoPalazzo): Congedo | undefined {
  const prima = useRef(stato);
  const [congedo, setCongedo] = useState<Congedo | undefined>();

  useEffect(() => {
    const vecchio = prima.current;
    prima.current = stato;

    const ospite = vecchio.ospiti.find((o) => !stato.ospiti.some((altro) => altro.id === o.id));

    if (ospite !== undefined) {
      setCongedo({
        come: stato.abitanti.length > vecchio.abitanti.length ? "entra" : "via",
        ospite,
      });
    }
  }, [stato]);

  useEffect(() => {
    if (congedo === undefined) {
      return;
    }

    const timer = setTimeout(() => setCongedo(undefined), CONGEDO_MS[congedo.come]);
    return () => clearTimeout(timer);
  }, [congedo]);

  return congedo;
}

const FILA = [
  { s: 1, x: 850 },
  { s: 0.97, x: 918 },
  { s: 1.03, x: 982 },
] as const;

function AllaPorta({
  congedo,
  ospiti,
}: {
  congedo: Congedo | undefined;
  ospiti: readonly Ospite[];
}): React.ReactElement {
  return (
    <>
      {/* Dal fondo della fila: chi bussa sta davanti. */}
      {FILA.map((posto, i) => ({ i, ospite: ospiti[i], posto }))
        .reverse()
        .map(
          ({ i, ospite, posto }) =>
            ospite !== undefined && (
              <g
                className="palazzo__ospite"
                key={ospite.id}
                style={{
                  transform: `translate(${String(posto.x)}px, ${String(SUOLO + 5)}px) scale(${String(posto.s)})`,
                }}
              >
                <Visitatore bussa={i === 0 && congedo === undefined} seme={ospite.username} />
              </g>
            ),
        )}
      {congedo !== undefined && (
        <g style={{ transform: `translate(850px, ${String(SUOLO + 5)}px)` }}>
          <g className={`palazzo__congedo palazzo__congedo--${congedo.come}`}>
            <Visitatore bussa={false} seme={congedo.ospite.username} />
          </g>
        </g>
      )}
      {ospiti.length > 0 && congedo === undefined && (
        <g
          className="palazzo__toc"
          fill="none"
          stroke={v("segno")}
          strokeLinecap="round"
          strokeWidth="3"
        >
          <path d="M813 690l-8-6M811 700h-10M819 682l-4-9" />
        </g>
      )}
    </>
  );
}

/* -------------------------------- la scena ------------------------------- */

export function Palazzo({
  stato,
  ora,
  vista,
  inquadratura,
  ferma = false,
  toccabili,
  onTocca,
}: PalazzoProps): React.ReactElement {
  const su = crescita(stato.abitanti.length);
  const finestre = finestreDi(stato.abitanti);
  const congedo = useCongedo(stato);
  const tetto = 262 - su;
  const vicine = stato.vicine.slice(0, VICINATO.length);

  /** Una parte che si tocca. Il fuoco e la tastiera stanno sul menu. */
  const tocca = (parte: Parte): React.SVGProps<SVGGElement> =>
    toccabili?.has(parte) === true && onTocca !== undefined
      ? { className: "palazzo__tocca", onClick: () => onTocca(parte) }
      : {};

  return (
    <svg
      aria-hidden="true"
      className={`palazzo${ferma ? " palazzo--ferma" : ""}`}
      data-congedo={congedo?.come}
      data-ora={ora}
      data-vista={vista}
      focusable="false"
    >
      <defs>
        <linearGradient id="p-cielo" x2="0" y2="1">
          <stop className="palazzo__cielo1" offset=".62" />
          <stop className="palazzo__cielo2" offset=".84" />
          <stop className="palazzo__cielo3" offset=".96" />
        </linearGradient>
        <linearGradient id="p-muro" x2="1" y2="0">
          <stop offset="0" stopColor="#fff" stopOpacity=".16" />
          <stop offset=".35" stopColor="#fff" stopOpacity="0" />
          <stop offset=".8" stopColor="#000" stopOpacity="0" />
          <stop offset="1" stopColor="#000" stopOpacity=".16" />
        </linearGradient>
        <radialGradient id="p-alone">
          <stop stopColor="#FFD166" stopOpacity=".8" />
          <stop offset="1" stopColor="#FFD166" stopOpacity="0" />
        </radialGradient>
      </defs>

      <g className="palazzo__camera" style={{ transform: inquadratura }}>
        <Cielo ora={ora} />

        <g {...tocca("case")}>
          {stato.rete && vicine.length > 0 && (
            <g className="palazzo__fili">
              {vicine.map((casa, i) => {
                const { forma, x } = VICINATO[i] ?? VICINATO[0];
                const arrivo = x + (forma === "torre" ? 52 : forma === "villetta" ? 100 : 43);
                const quota = forma === "torre" ? 510 : forma === "villetta" ? 608 : 552;
                const partenza = 160 - su;
                const mezzo = (680 + arrivo) / 2;
                const curva = `M680 ${String(partenza)}Q${String(mezzo)} ${String((partenza + quota) / 2 + 150)} ${String(arrivo)} ${String(quota)}`;

                return (
                  <g key={casa.id}>
                    <path d={curva} fill="none" opacity=".55" stroke={v("filo")} strokeWidth="2" />
                    {casa.stato === "risponde" &&
                      [0, 1].map((k) => (
                        <circle
                          className="palazzo__messaggio"
                          fill="#FFE08A"
                          key={k}
                          r="6"
                          stroke="#C6472F"
                          strokeWidth="2.500"
                        >
                          <animateMotion
                            begin={`-${String(k * 2.3 + i)}s`}
                            calcMode="linear"
                            dur={`${String(4.6 + i * 0.5)}s`}
                            keyPoints={k === 0 ? "0;1" : "1;0"}
                            keyTimes="0;1"
                            path={curva}
                            repeatCount="indefinite"
                          />
                        </circle>
                      ))}
                  </g>
                );
              })}
            </g>
          )}
          {vicine.map((casa, i) => {
            const { forma, x } = VICINATO[i] ?? VICINATO[0];
            return <Vicina casa={casa} forma={forma} key={casa.id} x={x} />;
          })}
        </g>

        <g className="palazzo__rondine">
          <path d="M1180 520q12-14 22-2 10-12 22 2-14-4-22 6-8-10-22-6z" fill={v("segno")} />
        </g>
        <g className="palazzo__rondine" style={{ animationDelay: "-7s" }}>
          <path d="M1220 480q9-11 17-2 8-9 17 2-11-3-17 5-6-8-17-5z" fill={v("segno")} />
        </g>

        <Albero s={1.45} x={420} />
        <Albero s={1.05} x={1108} />
        <Albero s={0.9} x={70} />

        <rect fill={v("prato")} height="22" width="10000" x="-4000" y="768" />
        <path d="M504 774h580v12H504z" fill={v("selciato")} />
        <path
          d="M540 774v12M576 774v12M612 774v12M648 774v12M684 774v12M860 774v12M896 774v12M932 774v12M968 774v12M1004 774v12M1040 774v12"
          opacity=".25"
          stroke="#000"
          strokeWidth="1.500"
        />
        <rect fill={v("terra")} height="2600" width="10000" x="-4000" y="786" />
        <g fill={v("terra2")}>
          {SASSI.map((s) => (
            <ellipse cx={s.x} cy={s.y} key={`${String(s.x)}-${String(s.y)}`} rx={s.rx} ry={s.ry} />
          ))}
        </g>

        <g {...tocca("copie")}>
          <Cantina accese={stato.copie.accese} quante={stato.copie.quante} />
        </g>

        <g {...tocca("cura")}>
          <g className="palazzo__tetto" style={{ transform: `translateY(${String(-su)}px)` }}>
            <Tetto antenna={stato.antenna} />
          </g>
        </g>

        <g {...tocca("persone")}>
          <path
            d={`M606 ${String(tetto + 4)}h388v${String(SUOLO - tetto - 4)}H606z`}
            fill={v("muro")}
          />
          <path
            d={`M606 ${String(tetto + 4)}h388v${String(590 - tetto - 4)}H606z`}
            fill="url(#p-muro)"
          />
          <path d={`M606 ${String(tetto + 4)}h388v10H606z`} fill="#000" opacity=".14" />
          {/* Le pietre d'angolo. */}
          <path
            d={Array.from({ length: Math.floor((SUOLO - 190 - tetto) / 24) }, (_, k) => {
              const y = 560 - k * 24;
              const l = k % 2 === 0 ? 20 : 13;
              return y < tetto + 12
                ? ""
                : `M606 ${String(y)}h${String(l)}v20h-${String(l)}zM${String(994 - l)} ${String(y)}h${String(l)}v20h-${String(l)}z`;
            }).join("")}
            fill={v("cornice")}
            opacity=".7"
          />
          <PianoTerra nome={stato.nome} />
          {/* Dall'alto in basso: un balcone copre la finestra che ha sotto. */}
          {[...finestre].reverse().map((finestra) => (
            <Infisso finestra={finestra} key={finestra.posto} />
          ))}
          {finestre.map((finestra) => (
            <Cartellino finestra={finestra} key={finestra.posto} />
          ))}
        </g>

        <Panni />
        <Bicicletta />

        <g {...tocca("persone")}>
          <AllaPorta congedo={congedo} ospiti={stato.ospiti} />
        </g>
      </g>
    </svg>
  );
}
