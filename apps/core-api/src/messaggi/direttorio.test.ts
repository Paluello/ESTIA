/**
 * Chi può aprire una conversazione con chi, e chi riceve le chiavi, da
 * un'altra casa ([ADR 0053](../../../../docs/adr/0053-la-stretta-di-mano.md)
 * §4), sui registri veri: i follow, le strette, e lo stato del rapporto fra
 * le case.
 *
 * Che la regola venga **chiesta** lo prova `segnaposti.test.ts`; che sia
 * collegata in `buildApp`, `due-case-mls.test.ts`. Qui c'è che cosa risponde.
 */
import { withTempDataDir } from "@estia/testing";
import { describe, expect, it } from "vitest";

import { openDatabase } from "../db/database.js";
import type { RemoteState } from "../federation/repository.js";
import { SqliteUserRepository } from "../identity/repository.js";
import { SqliteFollowRepository } from "../profile/follows.js";
import { SqliteProfileRepository } from "../profile/repository.js";
import { SqliteStretteRepository, StretteService, type AzioneStretta } from "../profile/strette.js";

import { chiPuoScrivere } from "./direttorio.js";
import { casaValida, idDiVoce, indirizzoValido, istanteValido, nomeValido } from "./forma.js";
import type { ChiPuoScrivere } from "./service.js";

const ORA = "2026-11-27T10:00:00.000Z";
const BORGO = "b0".repeat(32);
const CORTE = "c0".repeat(32);

interface Scena {
  regola: ChiPuoScrivere;
  strette: StretteService;
  follows: SqliteFollowRepository;
  marco: { id: string; username: string };
  lucia: { id: string; username: string };
  rapporti: Map<string, RemoteState>;
  /** Che cosa l'altra casa risponde a un `tendi` di qui. */
  risposta: { valore: "tesa" | "stretta" | undefined };
  mandate: Array<{ casa: string; chi: string; azione: AzioneStretta }>;
  /** Marco e quella persona si seguono a vicenda, follow accettati. */
  siSeguono: (casa: string, username: string) => void;
}

async function scena(use: (s: Scena) => Promise<void> | void): Promise<void> {
  await withTempDataDir(async (dataDir) => {
    const database = openDatabase(dataDir);

    try {
      const users = new SqliteUserRepository(database);
      const follows = new SqliteFollowRepository(database);
      const profiles = new SqliteProfileRepository(database);
      const rapporti = new Map<string, RemoteState>();
      const risposta: Scena["risposta"] = { valore: "tesa" };
      const mandate: Scena["mandate"] = [];
      const marco = { id: "id-di-marco", username: "marco" };
      const lucia = { id: "id-di-lucia", username: "lucia" };

      for (const persona of [marco, lucia]) {
        users.create({
          createdAt: ORA,
          deletedAt: null,
          displayName: persona.username,
          id: persona.id,
          passwordHash: "$argon2id$finto",
          role: "member",
          username: persona.username,
        });
      }

      const strette = new StretteService({
        follows,
        profiles,
        rete: {
          sendStretta: (casa, chi, _da, azione) => {
            mandate.push({ azione, casa, chi });
            return Promise.resolve(risposta.valore);
          },
        },
        strette: new SqliteStretteRepository(database),
      });

      await use({
        follows,
        lucia,
        mandate,
        marco,
        rapporti,
        regola: chiPuoScrivere({ statoDi: (casa) => rapporti.get(casa), strette }),
        risposta,
        siSeguono: (instance, username) => {
          follows.addFollowing({
            at: ORA,
            instance,
            state: "accettato",
            userId: marco.id,
            username,
          });
          follows.addFollower({
            at: ORA,
            instance,
            state: "accettato",
            userId: marco.id,
            username,
          });
        },
        strette,
      });
    } finally {
      database.close();
    }
  });
}

describe("chi può aprire una conversazione con qualcuno di qui (ADR 0053)", () => {
  it("una casa mai vista no, e nemmeno una collegata: il collegamento non basta più", async () => {
    await scena(({ regola, marco, rapporti }) => {
      expect(regola.puoAprire(BORGO, "matteo", marco)).toBe(false);

      rapporti.set(BORGO, "collegata");
      expect(regola.puoAprire(BORGO, "matteo", marco)).toBe(false);
      expect(regola.manoStretta?.(BORGO, "matteo", marco)).toBe(false);
    });
  });

  it("nemmeno un follow accettato nei due versi: serve la stretta", async () => {
    await scena(({ regola, marco, siSeguono }) => {
      siSeguono(BORGO, "matteo");

      expect(regola.puoAprire(BORGO, "matteo", marco)).toBe(false);
    });
  });

  it("senza follow reciproco la mano non si tende, e da fuori sembra un nome che non c'è", async () => {
    await scena(async ({ strette, marco, follows, mandate }) => {
      follows.addFollowing({
        at: ORA,
        instance: BORGO,
        state: "accettato",
        userId: marco.id,
        username: "matteo",
      });

      await expect(strette.tendi(marco, { casa: BORGO, username: "matteo" })).rejects.toMatchObject(
        {
          code: "serve_follow_reciproco",
        },
      );
      expect(mandate).toEqual([]);

      const daFuori = strette.receiveStretta({
        azione: "tendi",
        chi: "marco",
        da: "matteo",
        instance: BORGO,
      });
      const nessuno = strette.receiveStretta({
        azione: "tendi",
        chi: "nessuno",
        da: "matteo",
        instance: BORGO,
      });
      expect(daFuori).toBeUndefined();
      expect(nessuno).toBe(daFuori);
    });
  });

  it("chi tende per primo aspetta; quando l'altra tende la sua la stretta c'è, e apre", async () => {
    await scena(async ({ strette, regola, marco, siSeguono, mandate }) => {
      siSeguono(BORGO, "matteo");

      expect(strette.stato(marco, { casa: BORGO, username: "matteo" }).stato).toBe("possibile");
      expect((await strette.tendi(marco, { casa: BORGO, username: "matteo" })).stato).toBe("tesa");
      expect(mandate).toEqual([{ azione: "tendi", casa: BORGO, chi: "matteo" }]);
      expect(regola.puoAprire(BORGO, "matteo", marco)).toBe(false);

      // Matteo, da Borgo, tende la sua: Borgo lo dice a qui.
      expect(
        strette.receiveStretta({ azione: "tendi", chi: "marco", da: "matteo", instance: BORGO }),
      ).toBe("stretta");
      expect(strette.stato(marco, { casa: BORGO, username: "matteo" }).stato).toBe("stretta");
      expect(regola.puoAprire(BORGO, "matteo", marco)).toBe(true);
      expect(strette.elenco(marco.id).map((s) => s.username)).toEqual(["matteo"]);

      // È il permesso di quella persona da quella casa, e di nessun altro.
      expect(regola.puoAprire(BORGO, "un-altro", marco)).toBe(false);
      expect(regola.puoAprire(CORTE, "matteo", marco)).toBe(false);
    });
  });

  it("chi tende per secondo lo sa subito dalla risposta", async () => {
    await scena(async ({ strette, marco, siSeguono, risposta }) => {
      siSeguono(BORGO, "matteo");
      expect(
        strette.receiveStretta({ azione: "tendi", chi: "marco", da: "matteo", instance: BORGO }),
      ).toBe("tesa");
      expect(strette.stato(marco, { casa: BORGO, username: "matteo" }).stato).toBe("ricevuta");

      risposta.valore = "stretta";
      expect((await strette.tendi(marco, { casa: BORGO, username: "matteo" })).stato).toBe(
        "stretta",
      );
    });
  });

  it("sciogliere vale subito qui, avvisa l'altra casa, e non toglie i follow", async () => {
    await scena(async ({ strette, regola, marco, siSeguono, mandate, follows }) => {
      siSeguono(BORGO, "matteo");
      strette.receiveStretta({ azione: "tendi", chi: "marco", da: "matteo", instance: BORGO });
      await strette.tendi(marco, { casa: BORGO, username: "matteo" });
      expect(regola.puoAprire(BORGO, "matteo", marco)).toBe(true);

      expect((await strette.sciogli(marco, { casa: BORGO, username: "matteo" })).stato).toBe(
        "ricevuta",
      );
      expect(regola.puoAprire(BORGO, "matteo", marco)).toBe(false);
      expect(mandate.at(-1)).toEqual({ azione: "ritira", casa: BORGO, chi: "matteo" });
      expect(
        follows.findFollowing({ instance: BORGO, userId: marco.id, username: "matteo" })?.state,
      ).toBe("accettato");
    });
  });

  it("una casa bloccata no, nemmeno con la mano stretta", async () => {
    await scena(async ({ strette, regola, marco, siSeguono, rapporti }) => {
      siSeguono(BORGO, "matteo");
      strette.receiveStretta({ azione: "tendi", chi: "marco", da: "matteo", instance: BORGO });
      await strette.tendi(marco, { casa: BORGO, username: "matteo" });
      rapporti.set(BORGO, "bloccata");

      expect(regola.puoAprire(BORGO, "matteo", marco)).toBe(false);
    });
  });

  it("chi abita la stessa casa ha la stretta di base, e può stringere anche quella vera", async () => {
    await scena(async ({ strette, marco, lucia, mandate }) => {
      expect(strette.sonoStretti(marco.id, "locale", "lucia")).toBe(true);
      expect(strette.stato(marco, { casa: "locale", username: "lucia" })).toEqual({
        base: true,
        stato: "possibile",
      });

      expect((await strette.tendi(marco, { casa: "locale", username: "lucia" })).stato).toBe(
        "tesa",
      );
      expect(strette.stato(lucia, { casa: "locale", username: "marco" }).stato).toBe("ricevuta");
      expect((await strette.tendi(lucia, { casa: "locale", username: "marco" })).stato).toBe(
        "stretta",
      );
      // In casa non passa niente dalla rete.
      expect(mandate).toEqual([]);

      // Sciolta quella vera, la base resta.
      await strette.sciogli(marco, { casa: "locale", username: "lucia" });
      expect(strette.sonoStretti(marco.id, "locale", "lucia")).toBe(true);
    });
  });
});

describe("la forma dei campi che attraversano", () => {
  it("un nome è un nome utente di ESTIA", () => {
    expect(["anna", "anna.rossi", "a-b_c", "a1b"].map(nomeValido)).toEqual([
      true,
      true,
      true,
      true,
    ]);
    expect(
      ["", "ab", "Anna", "anna rossi", "anna@casa", ".anna", "anna\n"].map(nomeValido),
    ).toEqual([false, false, false, false, false, false, false]);
  });

  it("una casa è una chiave ed25519 in esadecimale minuscolo", () => {
    expect(casaValida(BORGO)).toBe(true);
    expect([BORGO.toUpperCase(), BORGO.slice(2), `${BORGO}00`, "casa"].map(casaValida)).toEqual([
      false,
      false,
      false,
      false,
    ]);
  });

  it("un indirizzo è nome@casa, e nient'altro", () => {
    expect(indirizzoValido(`anna@${BORGO}`)).toBe(true);
    expect(
      [`@${BORGO}`, "anna", `anna@${BORGO}@${BORGO}`, `anna @${BORGO}`].map(indirizzoValido),
    ).toEqual([false, false, false, false]);
  });

  it("un id di voce non ha spazi né segni strani, e un istante è un istante vero in UTC", () => {
    expect(["m-1", "0b7c1f0e-5a53-4c0c-9d0e-5f6f3c1a2b3c", "a.b:c_d"].map(idDiVoce)).toEqual([
      true,
      true,
      true,
    ]);
    expect(["", "m 1", "m/1", "x".repeat(121), "m\u0000"].map(idDiVoce)).toEqual([
      false,
      false,
      false,
      false,
      false,
    ]);
    expect(
      ["2026-11-27T10:00:00.000Z", "2026-11-27T10:00:00Z", "2024-02-29T00:00:00.000Z"].map(
        istanteValido,
      ),
    ).toEqual([true, true, true]);
    expect(
      ["2026-02-30T10:00:00.000Z", "2026-11-27", "2026-11-27T25:00:00.000Z", "adesso"].map(
        istanteValido,
      ),
    ).toEqual([false, false, false, false]);
  });
});
