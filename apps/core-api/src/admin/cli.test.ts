import { describe, expect, it } from "vitest";

import { createQrMatrix } from "@estia/contracts";

import { qrPerTerminale } from "./cli.js";

const INVITO = "estia://invito?casa=" + "a".repeat(64) + "&codice=ABCD-EFGH-IJKL";

describe("il QR nel terminale", () => {
  it("ha una riga di testo ogni due di moduli, margine compreso", () => {
    const lato = createQrMatrix(INVITO).length + 4;
    const righe = qrPerTerminale(INVITO).split("\n");

    expect(righe).toHaveLength(Math.ceil(lato / 2));

    for (const riga of righe) {
      // Bianco su nero espliciti, poi il ritorno ai colori del terminale.
      expect(riga.startsWith("\x1b[97;40m")).toBe(true);
      expect(riga.endsWith("\x1b[0m")).toBe(true);
      expect([...riga.slice(8, -4)]).toHaveLength(lato);
    }
  });

  it("ha il margine chiaro tutto attorno", () => {
    const righe = qrPerTerminale(INVITO).split("\n");

    expect(righe[0]?.slice(8, -4)).toMatch(/^█+$/);
    expect(righe.at(-1)?.slice(8, -4)).toMatch(/^[█▀]+$/);
  });
});
