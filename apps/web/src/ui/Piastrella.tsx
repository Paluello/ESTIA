import { sha256 } from "@noble/hashes/sha2.js";
import { utf8ToBytes } from "@noble/hashes/utils.js";

/**
 * La piastrella della Casa: un disegno di graniglia ricavato dalla sua chiave
 * pubblica, così la stessa Casa ha lo stesso segno ovunque compaia.
 *
 * **Non è una verifica.** Le combinazioni sono qualche migliaio: due Case
 * possono averla uguale, e chi vuole imitarne una può cercare una chiave che la
 * produca. Per fidarsi restano le otto cifre. Per questo è sempre
 * `aria-hidden` e non sostituisce mai il nome, che sta scritto accanto.
 *
 * I colori sono fissi e non seguono tema né palette: la piastrella deve
 * essere la stessa per tutti.
 */

/** Quattro toni chiari e quattro scuri, come le graniglie delle case vecchie. */
export const CHIARI = ["#f3ead8", "#e9d3a6", "#d9e4dc", "#e8d2c6"] as const;
export const SCURI = ["#1f3a30", "#7a3b2a", "#2f4f6e", "#8a6418"] as const;

export interface DisegnoPiastrella {
  fondo: string;
  grande: string;
  piccolo: string;
  motivoGrande: number;
  motivoPiccolo: number;
}

/** Il disegno, deciso dai primi sei byte dello SHA-256 della chiave. */
export function disegnoDi(chiave: string): DisegnoPiastrella {
  const b = sha256(utf8ToBytes(chiave));
  const byte = (i: number): number => b[i] ?? 0;
  const fondoChiaro = byte(0) % 2 === 0;
  const gruppoFondo = fondoChiaro ? CHIARI : SCURI;
  const gruppoMotivo = fondoChiaro ? SCURI : CHIARI;
  const grandeI = byte(2) % 4;
  const restanti = gruppoMotivo.filter((_, i) => i !== grandeI);
  return {
    fondo: gruppoFondo[byte(1) % 4] ?? gruppoFondo[0],
    grande: gruppoMotivo[grandeI] ?? gruppoMotivo[0],
    piccolo: restanti[byte(3) % restanti.length] ?? gruppoMotivo[1],
    motivoGrande: byte(4) % 6,
    motivoPiccolo: byte(5) % 5,
  };
}

/** Un quadrante 50×50, poi specchiato in quattro. */
function quadrante(d: DisegnoPiastrella): React.ReactElement[] {
  const grandi: React.ReactElement[] = [
    <circle cx="50" cy="50" fill={d.grande} key="g" r="30" />,
    <path d="M50 14 L86 50 L50 86 L14 50 Z" fill={d.grande} key="g" />,
    <path d="M0 0 Q50 0 50 50 Q0 50 0 0 Z" fill={d.grande} key="g" />,
    <path d="M50 18 L58 42 L82 50 L58 58 L50 82 L42 58 L18 50 L42 42 Z" fill={d.grande} key="g" />,
    <rect fill={d.grande} height="34" key="g" width="34" x="16" y="16" />,
    <path d="M0 50 A50 50 0 0 1 50 0 L50 18 A32 32 0 0 0 18 50 Z" fill={d.grande} key="g" />,
  ];
  const piccoli: React.ReactElement[] = [
    <circle cx="12" cy="12" fill={d.piccolo} key="p" r="7" />,
    <rect
      fill={d.piccolo}
      height="10"
      key="p"
      transform="rotate(45 12 12)"
      width="10"
      x="7"
      y="7"
    />,
    <path d="M0 0 L22 0 L0 22 Z" fill={d.piccolo} key="p" />,
    <circle cx="50" cy="50" fill={d.piccolo} key="p" r="8" />,
    <path d="M0 50 L50 50 L50 46 L0 46 Z" fill={d.piccolo} key="p" />,
  ];
  return [grandi[d.motivoGrande] ?? grandi[0]!, piccoli[d.motivoPiccolo] ?? piccoli[0]!];
}

export interface PiastrellaProps {
  /** La chiave pubblica della Casa. */
  chiave: string;
  size?: number;
  className?: string;
}

export function Piastrella({ chiave, size = 40, className }: PiastrellaProps): React.ReactElement {
  const d = disegnoDi(chiave);
  const q = quadrante(d);
  const clip = `piastrella-${chiave.slice(0, 12).replace(/[^a-zA-Z0-9]/g, "")}`;
  return (
    <svg
      aria-hidden="true"
      className={["piastrella", className ?? ""].filter((p) => p !== "").join(" ")}
      focusable="false"
      height={size}
      viewBox="0 0 100 100"
      width={size}
    >
      <defs>
        <clipPath id={clip}>
          <rect height="50" width="50" />
        </clipPath>
      </defs>
      <rect fill={d.fondo} height="100" width="100" />
      {[
        "",
        "translate(100 0) scale(-1 1)",
        "translate(0 100) scale(1 -1)",
        "translate(100 100) scale(-1 -1)",
      ].map((t) => (
        <g clipPath={`url(#${clip})`} key={t} transform={t || undefined}>
          {q}
        </g>
      ))}
    </svg>
  );
}
