import { randomBytes } from "node:crypto";

import { withTempDataDir } from "@estia/testing";
import { describe, expect, it, vi } from "vitest";

import { openDatabase } from "../db/database.js";
import { Connessioni } from "./connessioni.js";
import { InstanceEndpoint, type IrohConnection } from "./endpoint.js";
import { RemoteBudgets } from "./limits.js";
import { PROTOCOL_ALPN, readMessage, writeMessage } from "./protocol.js";
import { SqliteRemoteInstanceRepository } from "./repository.js";
import { FederationService } from "./service.js";

/**
 * Una connessione per casa, riusata da tutte le domande (2026-12-22). Fino a
 * quel giorno ogni domanda ne apriva una e la chiudeva, e fra due case lontane
 * il tempo di una chat era fatto soprattutto di strette di mano.
 */

class Finta {
  public ragione: string | null = null;
  #finisci: () => void = () => undefined;
  readonly #fine = new Promise<void>((resolve) => {
    this.#finisci = resolve;
  });

  public muori(): void {
    this.ragione = "chiusa";
    this.#finisci();
  }

  public come(): IrohConnection {
    return {
      acceptBi: () => Promise.reject(new Error("no")),
      close: () => this.muori(),
      closeReason: () => this.ragione,
      closed: () => this.#fine,
      openBi: () => Promise.reject(new Error("no")),
      paths: () => [],
      remoteId: () => ({ toString: () => "lei" }),
    };
  }
}

describe("le connessioni aperte da qui", () => {
  const banco = (inattivitaMs = 60_000) => {
    const aperte: Finta[] = [];
    const connessioni = new Connessioni(
      () => {
        const finta = new Finta();
        aperte.push(finta);
        return Promise.resolve(finta.come());
      },
      { inattivitaMs },
    );
    return { aperte, connessioni };
  };

  it("domande insieme aprono una connessione sola", async () => {
    const { aperte, connessioni } = banco();
    const a = connessioni.prendi("lei", "lei");
    const b = connessioni.prendi("lei", "lei");

    expect(await a.connessa).toBe(await b.connessa);
    a.restituisci();
    b.restituisci();
    expect(connessioni.prendi("lei", "lei").riusata).toBe(true);
    expect(aperte).toHaveLength(1);
  });

  it("una connessione morta non si riusa", async () => {
    const { aperte, connessioni } = banco();
    const a = connessioni.prendi("lei", "lei");
    await a.connessa;
    a.restituisci();
    aperte[0]?.muori();

    expect(connessioni.prendi("lei", "lei").riusata).toBe(false);
    expect(aperte).toHaveLength(2);
  });

  it("abbandonata, lascia finire chi ci sta sopra e poi si chiude", async () => {
    const { aperte, connessioni } = banco();
    const lenta = connessioni.prendi("lei", "lei");
    const altra = connessioni.prendi("lei", "lei");
    await lenta.connessa;

    lenta.abbandona();
    lenta.restituisci();
    lenta.restituisci(); // due volte non conta due volte
    await Promise.resolve();
    expect(aperte[0]?.ragione).toBeNull();

    altra.restituisci();
    await vi.waitFor(() => expect(aperte[0]?.ragione).toBe("chiusa"));
  });

  it("dopo un po' di silenzio si chiude da sola", async () => {
    const { aperte, connessioni } = banco(20);
    const a = connessioni.prendi("lei", "lei");
    await a.connessa;
    await new Promise((resolve) => setTimeout(resolve, 60));
    expect(aperte[0]?.ragione).toBeNull(); // ancora in uso

    a.restituisci();
    await vi.waitFor(() => expect(aperte[0]?.ragione).toBe("chiusa"));
  });

  it("chiudi vale subito, anche con una domanda in volo", async () => {
    const { aperte, connessioni } = banco();
    await connessioni.prendi("lei", "lei").connessa;
    connessioni.chiudi("lei");
    await vi.waitFor(() => expect(aperte[0]?.ragione).toBe("chiusa"));
  });

  it("una stretta di mano fallita non resta nel mazzo", async () => {
    let volte = 0;
    const connessioni = new Connessioni(() => {
      volte += 1;
      return volte === 1
        ? Promise.reject(new Error("spenta"))
        : Promise.resolve(new Finta().come());
    });
    const a = connessioni.prendi("lei", "lei");
    await expect(a.connessa).rejects.toThrow("spenta");
    a.restituisci();
    await expect(connessioni.prendi("lei", "lei").connessa).resolves.toBeDefined();
  });
});

/** Due case con iroh vero, in rete locale. */
async function dueCase(
  use: (banco: {
    a: FederationService;
    b: FederationService;
    aperte: () => number;
    chiaveA: string;
    versoB: () => string;
    riavviaB: () => Promise<void>;
  }) => Promise<void>,
  budgets?: RemoteBudgets,
): Promise<void> {
  await withTempDataDir(async (cartellaA) => {
    await withTempDataDir(async (cartellaB) => {
      const dbA = openDatabase(cartellaA);
      const dbB = openDatabase(cartellaB);
      const segretoB = new Uint8Array(randomBytes(32));
      const endpointA = new InstanceEndpoint(new Uint8Array(randomBytes(32)));
      const a = new FederationService({
        endpoint: endpointA,
        instanceName: () => "Via Roma",
        remotes: new SqliteRemoteInstanceRepository(dbA),
        timeoutMs: 5_000,
      });
      endpointA.register(a);
      await endpointA.open("local");
      const chiaveA = endpointA.endpointId ?? "";

      let aperte = 0;
      const remotesB = new SqliteRemoteInstanceRepository(dbB);
      const accendiB = async (): Promise<[InstanceEndpoint, FederationService]> => {
        const endpoint = new InstanceEndpoint(segretoB);
        const service = new FederationService({
          endpoint,
          instanceName: () => "Via Milano",
          remotes: remotesB,
          ...(budgets === undefined ? {} : { budgets }),
        });
        endpoint.register({
          alpn: service.alpn,
          serve: (connection) => {
            aperte += 1;
            return service.serve(connection);
          },
        });
        await endpoint.open("local");
        return [endpoint, service];
      };
      let [endpointB, b] = await accendiB();
      remotesB.upsertState({
        at: new Date().toISOString(),
        publicKey: chiaveA,
        state: "collegata",
      });

      try {
        await use({
          a,
          aperte: () => aperte,
          b,
          chiaveA,
          riavviaB: async () => {
            await endpointB.close();
            [endpointB, b] = await accendiB();
          },
          versoB: () => endpointB.ticket ?? "",
        });
      } finally {
        a.close();
        await endpointA.close();
        await endpointB.close();
        dbA.close();
        dbB.close();
      }
    });
  });
}

describe("fra due case, con iroh vero", () => {
  it("dieci domande, una connessione", async () => {
    await dueCase(async ({ a, aperte, versoB }) => {
      for (let i = 0; i < 5; i++) {
        expect((await a.ping(versoB())).reached).toBe(true);
      }
      await Promise.all(Array.from({ length: 5 }, () => a.ping(versoB())));
      expect(aperte()).toBe(1);
    });
  }, 30_000);

  it("se l'altra casa si riavvia, la domanda dopo riesce", async () => {
    await dueCase(async ({ a, aperte, riavviaB, versoB }) => {
      expect((await a.ping(versoB())).reached).toBe(true);
      await riavviaB();
      expect((await a.ping(versoB())).reached).toBe(true);
      expect(aperte()).toBe(2);
    });
  }, 30_000);

  it("un blocco vale anche sulla connessione già aperta", async () => {
    await dueCase(async ({ a, b, chiaveA, versoB }) => {
      expect((await a.ping(versoB())).reached).toBe(true);
      b.block(chiaveA);
      expect((await a.ping(versoB())).reached).toBe(false);
    });
  }, 30_000);
});

describe("una casa che dice «troppe richieste»", () => {
  /** Risponde di no le prime `piena` volte, poi sì. */
  async function conCasaPiena(
    piena: number,
    use: (a: FederationService, b: string, chieste: () => number) => Promise<void>,
  ): Promise<void> {
    await withTempDataDir(async (cartella) => {
      const database = openDatabase(cartella);
      const endpointA = new InstanceEndpoint(new Uint8Array(randomBytes(32)));
      const a = new FederationService({
        endpoint: endpointA,
        instanceName: () => "Via Roma",
        remotes: new SqliteRemoteInstanceRepository(database),
      });
      endpointA.register(a);
      await endpointA.open("local");

      let chieste = 0;
      const endpointB = new InstanceEndpoint(new Uint8Array(randomBytes(32)));
      endpointB.register({
        alpn: PROTOCOL_ALPN,
        serve: async (connection) => {
          for (;;) {
            const stream = await connection.acceptBi();
            await readMessage(stream, 4096);
            chieste += 1;
            await writeMessage(
              stream,
              chieste <= piena
                ? { codice: "troppe_richieste", messaggio: "Troppe.", ok: false }
                : { handshake: [], ok: true },
            );
          }
        },
      });
      await endpointB.open("local");

      try {
        await use(a, endpointB.ticket ?? "", () => chieste);
      } finally {
        a.close();
        await endpointA.close();
        await endpointB.close();
        database.close();
      }
    });
  }

  it("una lettura riprova da sola dopo un attimo", async () => {
    await conCasaPiena(1, async (a, b, chieste) => {
      expect(await a.fetchHandshake(b, "c")).toEqual({ esito: "coda", handshake: [] });
      expect(chieste()).toBe(2);
    });
  }, 30_000);

  it("se resta piena lo dice, e non lo chiama un divieto", async () => {
    await conCasaPiena(99, async (a, b, chieste) => {
      expect(await a.fetchHandshake(b, "c")).toEqual({ esito: "affollata" });
      expect(chieste()).toBe(2);
      // E una persona non risulta senza chiavi perché la sua casa è occupata.
      expect(await a.fetchChiaviDiFirma(b, "bruno")).toEqual({ esito: "irraggiungibile" });
    });
  }, 30_000);

  it("un deposito non si ripete", async () => {
    await conCasaPiena(99, async (a, b, chieste) => {
      const stato = { blob: "eA==", epoch: 1 };
      expect(await a.depositaStatoPresso(b, "c", "mazzo", stato)).toEqual({ esito: "affollata" });
      expect(chieste()).toBe(1);
    });
  }, 30_000);
});

describe("i budget della chat", () => {
  it("si ricaricano di continuo, non a finestre", () => {
    let now = 0;
    const budgets = new RemoteBudgets({ chat: { requests: 60, windowMs: 60_000 }, now: () => now });

    for (let i = 0; i < 60; i++) expect(budgets.allowChat("lei")).toBe(true);
    expect(budgets.allowChat("lei")).toBe(false);
    expect(budgets.allowChat("un'altra")).toBe(true);

    now += 1_000;
    expect(budgets.allowChat("lei")).toBe(true);
    expect(budgets.allowChat("lei")).toBe(false);
  });

  it("l'archivio si conta a byte, e chi esagera aspetta in proporzione", () => {
    let now = 0;
    const budgets = new RemoteBudgets({
      archiveBytes: { requests: 1_000, windowMs: 1_000 },
      now: () => now,
    });

    expect(budgets.allowArchive("lei")).toBe(true);
    budgets.spendArchive("lei", 3_000);
    expect(budgets.allowArchive("lei")).toBe(false);
    now += 1_500;
    expect(budgets.allowArchive("lei")).toBe(false);
    now += 1_000;
    expect(budgets.allowArchive("lei")).toBe(true);
  });

  it("una sconosciuta resta al suo budget, letture di chat comprese", () => {
    const budgets = new RemoteBudgets({ now: () => 0 });

    for (let i = 0; i < 5; i++) {
      expect(budgets.allowArrival("estranea", "sconosciuta")).toBe(true);
    }
    expect(budgets.allowArrival("estranea", "sconosciuta")).toBe(false);
  });
});
