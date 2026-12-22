/**
 * `estia casa` e `estia accessi`, come li lancia chi ha solo un terminale: il
 * comando costruito gira in un processo suo e parla con un'istanza in ascolto.
 */
import { spawn } from "node:child_process";
import { generateKeyPairSync, randomBytes } from "node:crypto";
import type { AddressInfo } from "node:net";
import path from "node:path";
import { fileURLToPath } from "node:url";

import { loadConfig } from "@estia/config";
import { leggiQrDellaCasa } from "@estia/contracts";
import { withTempDataDir } from "@estia/testing";
import type { FastifyInstance } from "fastify";
import { describe, expect, it } from "vitest";

import { buildApp } from "../app.js";
import { FiloFinto } from "../federation/filo-finto.js";

const CLI = path.join(path.dirname(fileURLToPath(import.meta.url)), "../../dist/admin/cli.js");
const SETUP_TOKEN = "setup-token-terminale";
const ADMIN = { password: "password-valida-admin", username: "admin" };
const ANNA = { password: "password-lunga-anna", username: "anna" };

/** Il comando con le risposte già scritte, una per riga. */
function estia(
  app: FastifyInstance,
  comando: string,
  risposte: string[],
): Promise<{ codice: number | null; testo: string }> {
  return new Promise((risolvi, rifiuta) => {
    const { port } = app.server.address() as AddressInfo;
    const figlio = spawn(process.execPath, [CLI, ...comando.split(" ")], {
      env: { ...process.env, ESTIA_PORT: String(port) },
    });
    let testo = "";
    figlio.stdout.on("data", (pezzo: Buffer) => (testo += pezzo.toString()));
    figlio.stderr.on("data", (pezzo: Buffer) => (testo += pezzo.toString()));
    figlio.on("error", rifiuta);
    figlio.on("close", (codice) => risolvi({ codice, testo }));
    figlio.stdin.end([ADMIN.username, ADMIN.password, ...risposte, ""].join("\n"));
  });
}

async function conLaCasa(use: (app: FastifyInstance) => Promise<void>): Promise<void> {
  await withTempDataDir(async (dataDir) => {
    const app = await buildApp(
      loadConfig({
        ESTIA_DATA_DIR: dataDir,
        ESTIA_HOST: "127.0.0.1",
        ESTIA_LOG_LEVEL: "silent",
      }),
      { createEndpoint: new FiloFinto().endpoint, setupToken: SETUP_TOKEN },
    );

    try {
      await app.inject({
        method: "POST",
        payload: {
          adminPassword: ADMIN.password,
          adminUsername: ADMIN.username,
          name: "Casa",
          setupToken: SETUP_TOKEN,
        },
        url: "/api/v1/instance/setup",
      });
      await app.identityService.createUser({ ...ANNA, role: "member" });
      await app.listen({ host: "127.0.0.1", port: 0 });
      await use(app);
    } finally {
      await app.close();
    }
  });
}

/** Un dispositivo già approvato, perché la password da sola non basti più. */
async function conUnDispositivo(app: FastifyInstance, chi: typeof ANNA): Promise<string> {
  const { token } = await app.identityService.login(chi);
  const jwk = generateKeyPairSync("ec", { namedCurve: "P-256" }).publicKey.export({
    format: "jwk",
  });
  await app.inject({
    headers: { authorization: `Bearer ${token}` },
    method: "POST",
    payload: {
      algorithm: "MLS-P256-v1",
      publicKey: Buffer.concat([
        Buffer.from([4]),
        Buffer.from(jwk.x ?? "", "base64url"),
        Buffer.from(jwk.y ?? "", "base64url"),
      ]).toString("base64"),
    },
    url: "/api/v1/dispositivi/chiave",
  });

  return token;
}

/** Il telefono nuovo bussa, e resta fuori ad aspettare. */
async function bussa(app: FastifyInstance, chi: typeof ANNA): Promise<string> {
  const chiave = randomBytes(32).toString("hex");
  const esito = await app.accessiConPassword.accedi(chiave, {
    accedi: chi,
    etichetta: `iPhone di ${chi.username}`,
  });
  expect(esito?.esito).toBe("in_attesa");

  return chiave;
}

const dentro = (app: FastifyInstance, chiave: string): boolean =>
  app.accessiConPassword.sessioneDi(chiave) !== undefined;

describe("rientrare da terminale (ADR 0054)", () => {
  it("«casa» stampa il collegamento e non crea nessun invito", async () => {
    await conLaCasa(async (app) => {
      const { codice, testo } = await estia(app, "casa", []);

      expect(codice, testo).toBe(0);
      const collegamento = /^estia:\/\/casa\?\S+$/mu.exec(testo)?.[0] ?? "";
      expect(leggiQrDellaCasa(collegamento)?.casa).toMatch(/^[0-9a-f]{64}$/u);

      const { token } = await app.identityService.login(ADMIN);
      const inviti = await app.inject({
        headers: { authorization: `Bearer ${token}` },
        url: "/api/v1/admin/invites",
      });
      expect(inviti.statusCode).toBe(200);
      expect(inviti.json().invites).toEqual([]);
    });
  });

  it("«accessi» riapre solo riscrivendo il nome", async () => {
    await conLaCasa(async (app) => {
      const vecchio = await conUnDispositivo(app, ANNA);
      const chiave = await bussa(app, ANNA);

      const saltato = await estia(app, "accessi", [""]);
      expect(saltato.codice, saltato.testo).toBe(0);
      expect(saltato.testo).toContain("«iPhone di anna»");
      const sbagliato = await estia(app, "accessi", ["s"]);
      expect(sbagliato.testo).toContain("non ho riaperto niente");
      expect(dentro(app, chiave)).toBe(false);

      const riaperto = await estia(app, "accessi", ["anna"]);
      expect(riaperto.codice, riaperto.testo).toBe(0);
      expect(riaperto.testo).toContain("Riaperto");
      expect(dentro(app, chiave)).toBe(true);

      const prima = await app.inject({
        headers: { authorization: `Bearer ${vecchio}` },
        url: "/api/v1/auth/me",
      });
      expect(prima.statusCode).toBe(401);
    });
  });

  it("chi amministra riapre anche il proprio, per ultimo, perché chiude questa sessione", async () => {
    await conLaCasa(async (app) => {
      await conUnDispositivo(app, ADMIN);
      await conUnDispositivo(app, ANNA);
      const mio = await bussa(app, ADMIN);
      const suo = await bussa(app, ANNA);

      const { codice, testo } = await estia(app, "accessi", ["anna", "admin"]);

      expect(codice, testo).toBe(0);
      expect(dentro(app, suo)).toBe(true);
      expect(dentro(app, mio)).toBe(true);
    });
  });

  it("un'app già dentro che aspetta il sì si sblocca senza uscire, e il resto esce", async () => {
    await conLaCasa(async (app) => {
      const vecchio = await conUnDispositivo(app, ANNA);
      const userId = app.identityService.authenticate(vecchio)!.user.id;
      // L'iPhone è entrato con il QR del browser: legge la Casa, non le chat.
      const { codice } = app.accessoDispositivi.emetti(userId, { chiave: "a".repeat(64) });
      const chiave = randomBytes(32).toString("hex");
      expect(app.accessoDispositivi.ammetti(chiave, codice, "iPhone")?.esito).toBe("ammesso");
      const { sessionId } = app.accessiConPassword.sessioneDi(chiave)!;
      const registra = (): string | null =>
        app.dispositiviService.registerKey(userId, sessionId, {
          algorithm: "MLS-P256-v1",
          publicKey: "BHByb3Zh",
        }).approvatoIl;
      expect(registra()).toBeNull();

      const { testo } = await estia(app, "accessi", ["anna"]);

      expect(testo).toContain("già dentro");
      expect(testo).toContain("è approvato");
      expect(dentro(app, chiave)).toBe(true);
      expect(registra()).not.toBeNull();
      expect(app.identityService.authenticate(vecchio)).toBeUndefined();
      expect(app.dispositiviService.listUserDevices(userId)).toHaveLength(1);
      expect(app.accessiConPassword.daRiaprire()).toEqual([]);
    });
  });

  it("«accessi password» dà una password provvisoria, solo riscrivendo il nome", async () => {
    await conLaCasa(async (app) => {
      const entra = (password: string): Promise<unknown> =>
        app.identityService.login({ ...ANNA, password });

      const no = await estia(app, "accessi password anna", ["bruno"]);
      expect(no.testo).toContain("non ho cambiato niente");
      await expect(entra(ANNA.password)).resolves.toBeDefined();

      const si = await estia(app, "accessi password @anna", ["anna"]);
      expect(si.codice).toBe(0);
      const password = /^ {2}((?:[a-z2-9]{4}-){3}[a-z2-9]{4})$/m.exec(si.testo)?.[1];
      expect(password).toBeDefined();
      await expect(entra(password!)).resolves.toBeDefined();
      await expect(entra(ANNA.password)).rejects.toThrow();
    });
  });

  it("senza nessuno che bussa dice come si fa", async () => {
    await conLaCasa(async (app) => {
      const { codice, testo } = await estia(app, "accessi", []);

      expect(codice, testo).toBe(0);
      expect(testo).toContain("Nessuno sta provando a rientrare");
      expect(testo).toContain("Ho già un account");
    });
  });
});
