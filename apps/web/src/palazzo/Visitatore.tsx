import { impronta, scegli } from "./impronta.js";

/**
 * Chi bussa alla porta.
 *
 * L'aspetto viene dal nome utente solo per distinguere due persone in attesa:
 * cappotto, cappello e quello che portano sono scelti a caso, e non dicono
 * niente di chi c'è davvero dall'altra parte.
 *
 * Le misure: i piedi stanno in 0,0 e la testa verso -108. Guarda a sinistra,
 * dove c'è la porta.
 */

type Tris = readonly [string, string, string];

/** Cappotto, la sua ombra, e lana di sciarpa e guanti. */
const CAPPOTTI: readonly [Tris, ...Tris[]] = [
  ["#C4452D", "#A33521", "#F3E3C3"],
  ["#2F6480", "#244F66", "#EDB650"],
  ["#73364B", "#5B2839", "#E9C9B4"],
  ["#D08F2B", "#AF7420", "#2F4F6E"],
  ["#3B6E57", "#2C5643", "#E8D2C6"],
];
/** Pelle, la sua ombra, e il rossore delle guance. */
const PELLI: readonly [Tris, ...Tris[]] = [
  ["#F1C6A3", "#E3A98A", "#E8917A"],
  ["#D99F74", "#C48259", "#CC7358"],
  ["#A96E48", "#8F5735", "#B4573F"],
  ["#744830", "#5D3622", "#97503B"],
];
const CAPELLI = ["#2B1B14", "#5A3420", "#8C5327", "#B9B1A6", "#1E1A1C"] as const;
const COPRICAPI = ["berretto", "basco", "niente"] as const;
const DONI = ["pianta", "torta", "valigia"] as const;

function Dono({ cosa }: { cosa: (typeof DONI)[number] }): React.ReactElement {
  if (cosa === "pianta") {
    return (
      <g>
        <path
          d="M17-46q-13-3-13-17 12 1 14 14M18-46q-5-14 3-24 8 10 1 24M20-46q1-13 14-15 0 13-12 16"
          fill="#4E8A5E"
        />
        <path
          d="M18-47q-3-10 2-18M17-47q-6-3-9-11M21-47q4-3 9-10"
          fill="none"
          stroke="#2F6446"
          strokeWidth="1"
        />
        <path d="M9-46h20l-3 15q0 2-2 2H14q-2 0-2-2z" fill="#C9683C" />
        <path d="M8-48h22v5H8z" fill="#DB7C4C" />
      </g>
    );
  }

  if (cosa === "torta") {
    return (
      <g>
        <path d="M5-48h27v15H5z" fill="#FBF3DF" />
        <path d="M24-48h8v15h-8z" fill="#E6D8B8" />
        <path d="M3-52h31v5H3z" fill="#fff" />
        <path d="M16-52h4v19h-4z" fill="#C4452D" />
        <path d="M18-52q-9-1-8-6 5-3 8 6 3-9 8-6 1 5-8 6z" fill="#C4452D" />
      </g>
    );
  }

  return (
    <g>
      <path d="M11-36v-5q0-3 3-3h6q3 0 3 3v5" fill="none" stroke="#5B3A22" strokeWidth="2.4" />
      <rect fill="#A86B3C" height="26" rx="3" width="32" x="1" y="-36" />
      <path d="M25-36h5q3 0 3 3v20q0 3-3 3h-5z" fill="#8E5830" />
      <path d="M8-36h3.500v26H8zM22-36h3.500v26H22z" fill="#5B3A22" />
      <path d="M8.400-25h2.700v3.600H8.400zM22.400-25h2.700v3.600h-2.700z" fill="#EDB650" />
    </g>
  );
}

function Copricapo({
  quale,
  lana,
  ombra,
  capelli,
}: {
  quale: (typeof COPRICAPI)[number];
  lana: string;
  ombra: string;
  capelli: string;
}): React.ReactElement {
  if (quale === "berretto") {
    return (
      <g transform="translate(0 -3)">
        <circle cx="3" cy="-112" fill={ombra} r="4.600" />
        <path d="M-11.500-94q-1.500-16 13-16.500 14.500.500 13 16.500z" fill={lana} />
        <path d="M7-109.500q8.500 3.500 7.500 15.500H8q2-9-1-15.500z" fill={ombra} />
        <rect fill={ombra} height="6.400" rx="3" width="28.500" x="-13" y="-97.500" />
        <path
          d="M-8-96.500v4.400M-3.500-96.500v4.400M1-96.500v4.400M5.500-96.500v4.400M10-96.500v4.400"
          stroke={lana}
          strokeLinecap="round"
          strokeWidth="1.300"
        />
      </g>
    );
  }

  if (quale === "basco") {
    return (
      <g>
        <path d="M-12-95q-4-11 12-12.500 18-1 18.500 7.500 0 5-6 5z" fill={lana} />
        <path d="M-12-95q12-3 24.500 0 6 0 6-5-9 5-20 3-7-1-11.500-2 0 2 1 4z" fill={ombra} />
        <path d="M3-107l1.500-4" stroke={ombra} strokeLinecap="round" strokeWidth="2.200" />
      </g>
    );
  }

  return (
    <g fill={capelli}>
      <circle cx="9" cy="-106" r="6" />
      <path d="M-11.500-90q-3-14 10-16 16-1 16.500 13-1 5-4 8-1-8-5-11-8 1-13-1-3 2-4.500 7z" />
    </g>
  );
}

export function Visitatore({
  seme,
  bussa = true,
}: {
  /** Da che cosa si sceglie l'aspetto: il nome utente. */
  seme: string;
  /** Chi è in fila aspetta con la mano giù. */
  bussa?: boolean;
}): React.ReactElement {
  const n = impronta(seme);
  const [cappotto, ombra, sciarpa] = scegli(CAPPOTTI, n, 1);
  const [pelle, ombraPelle, guancia] = scegli(PELLI, n, 2);
  const capelli = scegli(CAPELLI, n, 3);
  const testa = scegli(COPRICAPI, n, 4);
  const dono = scegli(DONI, n, 5);

  return (
    <g className="visitatore">
      <ellipse cx="1" cy="1" fill="#000" opacity=".16" rx="22" ry="3" />

      {/* Le gambe, una per volta: quando entra, camminano. */}
      <g className="visitatore__gamba visitatore__gamba--dietro">
        <path d="M2-34h9l-1 28H3z" fill="#1F2A38" />
        <path d="M2-9h9v8q0 1-1 1H-3q-2 0-1-3 1-2.500 6-3.500z" fill="#3A241A" />
      </g>
      <g className="visitatore__gamba">
        <path d="M-9-34H1L0-6h-7z" fill="#2B394B" />
        <path d="M-8-9h9v8q0 1-1 1h-13q-2 0-1-3 1-2.500 6-3.500z" fill="#54362A" />
      </g>

      <g className="visitatore__busto">
        {/* La coda della sciarpa, dietro. */}
        <path
          className="visitatore__sciarpa"
          d="M8-78q9 3 11 11 2 8 7 13l-7 4q-6-6-8-14-1-6-6-8z"
          fill={sciarpa}
        />

        {/* Il cappotto, più largo in fondo. */}
        <path
          d="M-5-79q-6 2-7.500 12-3.500 17-5 38 0 2 2 2.500 16 4 32 0 2-.500 2-2.500-1-22-5-38-2-10-8-12z"
          fill={cappotto}
        />
        <path
          d="M5-79q-1 24 4 54.500 4-.300 7.500-1 2-.500 2-2.500-1-22-5-38-2-10-8.500-13z"
          fill={ombra}
        />
        <path d="M-7-73q-3 24-3 47.600" fill="none" stroke={ombra} strokeWidth="1.400" />
        <g fill={sciarpa}>
          <circle cx="-4.500" cy="-61" r="1.500" />
          <circle cx="-5" cy="-51" r="1.500" />
          <circle cx="-5.300" cy="-41" r="1.500" />
        </g>

        {/* La testa. */}
        <g className="visitatore__testa">
          <path d="M-4-84h10v9H-4z" fill={ombraPelle} />
          {testa !== "niente" && <path d="M-3-101q19-3 18 13 0 9-5 11-6 1-6-6z" fill={capelli} />}
          <path
            d="M-11-92q0-11 11.500-11T12-91q0 12-11 13-9.500 0-11-8l-2.600-1.600q-1.200-.900.200-2.100z"
            fill={pelle}
          />
          {testa !== "niente" && (
            <path
              d="M-1-99q3 6 5 6.500 2 1 1.500 4-.500 6 3 10.500 5-3 4.500-11 0-8-3-10z"
              fill={capelli}
            />
          )}
          <ellipse cx="6" cy="-88" fill={ombraPelle} rx="2" ry="2.700" />
          <circle cx="-5" cy="-85.500" fill={guancia} opacity=".75" r="2.400" />
          <ellipse
            className="visitatore__occhio"
            cx="-6.200"
            cy="-90"
            fill="#22181A"
            rx="1.150"
            ry="1.700"
          />
          <path
            d="M-9-82.500q2.400 2.200 5 .600"
            fill="none"
            stroke="#6B2F26"
            strokeLinecap="round"
            strokeWidth="1.200"
          />
          <Copricapo
            capelli={capelli}
            lana={sciarpa}
            ombra={sciarpa === "#2F4F6E" ? "#233B53" : "#C98F2E"}
            quale={testa}
          />
        </g>

        {/* La sciarpa, davanti. */}
        <path
          d="M-9.500-80q9 5 19.500 0 2.500 2.500 1 6.500-10.500 5-21.500 0-1.500-4 1-6.500z"
          fill={sciarpa}
        />
        <path
          d="M-8-75.500q9 3.500 17.500 0"
          fill="none"
          opacity=".18"
          stroke="#000"
          strokeLinecap="round"
          strokeWidth="1.300"
        />

        {/* Il braccio che porta qualcosa. */}
        <g className="visitatore__dono">
          <Dono cosa={dono} />
        </g>
        <path
          d={dono === "valigia" ? "M9-70q6 9 7 24" : "M9-70q7 9 4 19-2 6-1 9"}
          fill="none"
          stroke={cappotto}
          strokeLinecap="round"
          strokeWidth="8.500"
        />
        <circle
          cx={dono === "valigia" ? 16.5 : 12}
          cy={dono === "valigia" ? -43 : -41}
          fill={sciarpa}
          r="4"
        />

        {/* Il braccio che bussa. */}
        {bussa ? (
          <g className="visitatore__braccio">
            <path
              d="M-7-69q-4 9-11 10-4-3-6-12"
              fill="none"
              stroke={cappotto}
              strokeLinecap="round"
              strokeLinejoin="round"
              strokeWidth="7.800"
            />
            <circle cx="-24.700" cy="-76" fill={sciarpa} r="4.200" />
            <path
              d="M-28.500-73.500h7.500"
              stroke={ombra}
              strokeLinecap="round"
              strokeWidth="2.400"
            />
          </g>
        ) : (
          <g>
            <path
              d="M-6.500-70q-5 10-5.500 25"
              fill="none"
              stroke={ombra}
              strokeLinecap="round"
              strokeWidth="7.800"
            />
            <circle cx="-12" cy="-40" fill={sciarpa} r="4" />
          </g>
        )}
      </g>
    </g>
  );
}
