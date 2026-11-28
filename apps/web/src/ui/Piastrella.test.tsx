import { describe, expect, it } from "vitest";
import { renderToStaticMarkup } from "react-dom/server";

import { CHIARI, disegnoDi, Piastrella, SCURI } from "./Piastrella.js";

describe("Piastrella", () => {
  it("la stessa chiave dà lo stesso disegno", () => {
    const chiave = "jS562ugnIqtfgzJhC0XD914ZN5LB6Fnvt1-dPIpPlXA";
    expect(renderToStaticMarkup(<Piastrella chiave={chiave} />)).toBe(
      renderToStaticMarkup(<Piastrella chiave={chiave} />),
    );
  });

  it("chiavi diverse danno quasi sempre disegni diversi", () => {
    const disegni = new Set(
      Array.from({ length: 200 }, (_, i) => JSON.stringify(disegnoDi(`casa-${i}`))),
    );
    expect(disegni.size).toBeGreaterThan(150);
  });

  it("fondo e motivo grande non stanno mai nello stesso gruppo di luce", () => {
    for (let i = 0; i < 200; i++) {
      const d = disegnoDi(`casa-${i}`);
      const fondoChiaro = (CHIARI as readonly string[]).includes(d.fondo);
      expect((fondoChiaro ? SCURI : CHIARI) as readonly string[]).toContain(d.grande);
      expect(d.piccolo).not.toBe(d.grande);
    }
  });

  it("non si legge: è sempre nascosta ai lettori di schermo", () => {
    expect(renderToStaticMarkup(<Piastrella chiave="x" />)).toContain('aria-hidden="true"');
  });
});
