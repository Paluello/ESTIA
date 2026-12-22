import { describe, expect, it } from "vitest";

import { crescita, finestreDi, inquadra, oraDi, pianiPer, riquadroDi } from "./scena.js";

const gente = (n: number): { id: string; nome: string }[] =>
  Array.from({ length: n }, (_, i) => ({ id: `u${String(i)}`, nome: `Persona ${String(i)}` }));

describe("le finestre", () => {
  it("dà una finestra a ognuno, e mai la stessa a due persone", () => {
    for (const n of [0, 1, 5, 12, 13, 17, 24]) {
      const finestre = finestreDi(gente(n));
      const abitate = finestre.filter((f) => f.chi !== undefined);

      expect(abitate).toHaveLength(n);
      expect(new Set(finestre.map((f) => `${String(f.x)},${String(f.y)}`)).size).toBe(
        finestre.length,
      );
    }
  });

  it("aggiunge piani quando servono, e poi si ferma", () => {
    expect(pianiPer(0)).toBe(3);
    expect(pianiPer(12)).toBe(3);
    expect(pianiPer(13)).toBe(4);
    expect(pianiPer(300)).toBe(6);
    expect(crescita(12)).toBe(0);
    expect(crescita(13)).toBe(100);
  });

  it("accende tutte le finestre quando la gente è più dei posti", () => {
    expect(finestreDi(gente(80)).every((f) => f.chi !== undefined)).toBe(true);
  });

  it("chi c'è già resta alla sua finestra quando entra qualcuno", () => {
    const dove = (n: number): Map<string, string> =>
      new Map(
        finestreDi(gente(n)).flatMap((f) =>
          f.chi === undefined ? [] : [[f.chi.id, `${String(f.x)},${String(f.y)}`]],
        ),
      );
    const prima = dove(12);
    const dopo = dove(13);

    for (const [id, posto] of prima) {
      expect(dopo.get(id)).toBe(posto);
    }
  });
});

describe("la vista", () => {
  it("mette il centro del riquadro al centro dello spazio libero", () => {
    expect(
      inquadra(
        { alto: 0, basso: 100, destra: 200, sinistra: 0 },
        { h: 100, w: 100, x: 500, y: 500 },
      ),
    ).toBe("translate(100px, 50px) scale(1) translate(-550px, -550px)");
  });

  it("segue la finestra di chi guarda", () => {
    const [mia] = finestreDi(gente(1)).filter((f) => f.chi !== undefined);
    const riquadro = riquadroDi("tu", 0, mia);

    expect(riquadro.x).toBeLessThan(mia?.x ?? 0);
    expect(riquadro.x + riquadro.w).toBeGreaterThan((mia?.x ?? 0) + 38);
  });
});

it("ogni ora ha la sua luce", () => {
  const alle = (h: number): string => oraDi(new Date(2026, 11, 22, h));

  expect([alle(3), alle(7), alle(12), alle(18), alle(22)]).toEqual([
    "notte",
    "alba",
    "giorno",
    "sera",
    "notte",
  ]);
});
