import type { AdminDiagnostics, FederationView } from "@estia/contracts";
import { describe, expect, it } from "vitest";

import { CASA, haLaCasa, IMPOSTAZIONI, puoVedere } from "../impostazioni/registro.js";
import { faccendeDi } from "./da-fare.js";

const SANA = {
  atRest: { consistent: true },
  backups: { health: "healthy" },
  connections: [{ count: 3, origin: "local" }],
  dataDurability: "persistent",
} as unknown as AdminDiagnostics;

const NESSUNA = { instances: [] } as Pick<FederationView, "instances">;

const id = (d: Partial<AdminDiagnostics>, f = NESSUNA): string[] =>
  faccendeDi({ ...SANA, ...d } as AdminDiagnostics, f).map((faccenda) => faccenda.id);

describe("faccendeDi", () => {
  it("non inventa lavoro quando la Casa sta bene", () => {
    expect(id({})).toEqual([]);
  });

  it("dice dei backup spenti e di quelli fermi, una volta sola", () => {
    for (const health of ["not_configured", "missing", "stale"] as const) {
      expect(id({ backups: { detail: "", health } as AdminDiagnostics["backups"] })).toEqual([
        "backup",
      ]);
    }
  });

  it("mette i dati a rischio prima di tutto", () => {
    expect(
      id({
        backups: { detail: "", health: "not_configured" } as AdminDiagnostics["backups"],
        dataDurability: "ephemeral",
      }),
    ).toEqual(["dati", "backup"]);
  });

  it("conta solo le Case che aspettano una risposta da qui", () => {
    const casa = (state: string): unknown => ({ publicKey: state, state });
    const federazione = {
      instances: [casa("richiesta_inviata"), casa("collegata"), casa("bloccata")],
    } as unknown as FederationView;

    expect(id({}, federazione)).toEqual([]);
    federazione.instances.push(casa("richiesta_ricevuta") as FederationView["instances"][number]);
    expect(id({}, federazione)).toEqual(["case"]);
  });
});

describe("chi vede che cosa", () => {
  it("le Impostazioni sono uguali per tutti", () => {
    for (const ruolo of ["member", "instance_moderator", "instance_admin"] as const) {
      expect(IMPOSTAZIONI.every((voce) => puoVedere(voce, ruolo))).toBe(true);
    }
  });

  it("La Casa esiste solo per chi ha qualcosa da decidere per tutti", () => {
    const vede = (ruolo: Parameters<typeof puoVedere>[1]): string[] =>
      CASA.filter((voce) => puoVedere(voce, ruolo)).map((voce) => voce.chiave);

    expect(haLaCasa("member")).toBe(false);
    expect(vede("instance_moderator")).toEqual(["rete"]);
    expect(vede("instance_admin")).toEqual(["persone", "rete", "copie", "manutenzione"]);
  });
});
