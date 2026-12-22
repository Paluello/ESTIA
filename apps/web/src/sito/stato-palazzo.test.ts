import type { AccountView, FederatedInstanceView, JoinRequestView } from "@estia/contracts";
import { describe, expect, it } from "vitest";

import { abitantiAnonimi, type Fotografia, palazzoDi } from "./stato-palazzo.js";

const account = (id: string, createdAt: string, displayName = ""): AccountView => ({
  createdAt,
  displayName,
  id,
  role: "member",
  username: id,
});

const casa = (
  publicKey: string,
  state: FederatedInstanceView["state"],
  raggiungibile?: boolean,
): FederatedInstanceView => ({
  createdAt: "2026-12-01T10:00:00.000Z",
  declaredName: publicKey,
  lastReachedVia: null,
  lastSeenAt: null,
  publicKey,
  state,
  ...(raggiungibile === undefined
    ? {}
    : { battito: { prossimoTentativo: "2026-12-01T10:00:00.000Z", raggiungibile } }),
});

const richiesta: JoinRequestView = {
  createdAt: "2026-12-22T10:00:00.000Z",
  displayName: "Carla Neri",
  id: "r1",
  message: "",
  status: "pending",
  username: "carla",
};

const foto = (sopra: Partial<Fotografia> = {}): Fotografia => ({
  accounts: [
    account("anna", "2026-12-03T10:00:00.000Z", "Anna"),
    account("mattia", "2026-12-01T10:00:00.000Z"),
  ],
  antenna: false,
  archivi: 0,
  copieAccese: false,
  federazione: { instances: [], networkOn: true, reachableByKey: true },
  richieste: [],
  ...sopra,
});

describe("dai dati al palazzo", () => {
  it("mette in ordine di arrivo, e segna chi guarda", () => {
    const { abitanti } = palazzoDi("Via Roma", foto(), { id: "mattia" });

    expect(abitanti).toEqual([
      { id: "mattia", io: true, nome: "mattia" },
      { id: "anna", nome: "Anna" },
    ]);
  });

  it("alla porta c'è chi ha chiesto di entrare", () => {
    expect(palazzoDi("", foto({ richieste: [richiesta] }), { id: "mattia" }).ospiti).toEqual([
      { id: "r1", nome: "Carla Neri", username: "carla" },
    ]);
  });

  it("all'orizzonte solo le Case collegate, accese se rispondono adesso", () => {
    const instances = [
      casa("sveglia", "collegata", true),
      casa("muta", "collegata", false),
      casa("nuova", "collegata"),
      casa("aspetta", "richiesta_ricevuta"),
      casa("bloccata", "bloccata"),
    ];
    const viste = (networkOn: boolean): string[] =>
      palazzoDi("", foto({ federazione: { instances, networkOn, reachableByKey: true } }), {
        id: "mattia",
      }).vicine.map((vicina) => `${vicina.id}:${vicina.stato}`);

    expect(viste(true)).toEqual(["sveglia:risponde", "muta:tace", "nuova:tace"]);
    // A rete spenta nessuna risponde, qualunque cosa dica l'ultimo battito.
    expect(viste(false)).toEqual(["sveglia:tace", "muta:tace", "nuova:tace"]);
  });

  it("chi non amministra non sa chi abita dove", () => {
    const abitanti = abitantiAnonimi(3, { displayName: "Anna", id: "anna", username: "anna" });

    expect(abitanti.map((a) => a.nome)).toEqual(["Anna", "", ""]);
    expect(abitantiAnonimi(0, undefined)).toEqual([]);
  });
});
