/**
 * Ogni campo che entra ha un tetto.
 *
 * Una stringa senza `maxLength` in una richiesta è spazio su disco regalato a
 * chiunque abbia una sessione: la revisione interna del 2026-11 ne aveva
 * trovati ancora otto. Qui si guarda ogni schema di richiesta, così il nono non
 * arriva senza che qualcuno se ne accorga.
 */
import { describe, expect, it } from "vitest";

import * as contratti from "./index.js";

type Schema = Record<string, unknown>;

function scoperti(schema: unknown, percorso: string, fuori: string[]): void {
  if (schema === null || typeof schema !== "object") {
    return;
  }
  const s = schema as Schema;
  const vincolata = "enum" in s || "const" in s || "pattern" in s || "format" in s;
  if (s.type === "string" && s.maxLength === undefined && !vincolata) {
    fuori.push(percorso);
  }
  if (s.type === "array" && s.maxItems === undefined) {
    fuori.push(`${percorso}[]`);
  }
  if (s.properties !== undefined) {
    for (const [nome, figlio] of Object.entries(s.properties as Schema)) {
      scoperti(figlio, `${percorso}.${nome}`, fuori);
    }
  }
  scoperti(s.items, `${percorso}[]`, fuori);
  for (const chiave of ["anyOf", "oneOf", "allOf"]) {
    const varianti = s[chiave];
    if (Array.isArray(varianti)) {
      varianti.forEach((v, i) => scoperti(v, `${percorso}|${i}`, fuori));
    }
  }
}

describe("i tetti delle richieste", () => {
  it("nessuna stringa né lista di una richiesta resta senza limite", () => {
    const fuori: string[] = [];
    for (const [nome, valore] of Object.entries(contratti)) {
      if (nome.endsWith("RequestSchema")) {
        scoperti(valore, nome, fuori);
      }
    }
    expect(fuori).toEqual([]);
  });
});
