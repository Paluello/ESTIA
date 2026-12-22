/**
 * «Ho già un account» ([ADR 0054](../../../../docs/adr/0054-ho-gia-un-account.md)).
 *
 * La password dice di chi è il dispositivo nuovo e non lo fa entrare: la sua
 * chiave di rete non apre niente finché un dispositivo già approvato non
 * sceglie il numero giusto, non arriva la firma della chiave di recupero, o
 * chi amministra non riapre l'account. Il servizio si chiama direttamente,
 * senza iroh: la strada su `estia/ingresso/1` la prova già `accesso.test.ts`.
 */
import { generateKeyPairSync, randomBytes, sign } from "node:crypto";

import { loadConfig, type AppConfig } from "@estia/config";
import { messaggioDiRecupero, type EsitoDiAccesso } from "@estia/contracts";
import { withTempDataDir } from "@estia/testing";
import type { FastifyInstance } from "fastify";
import { describe, expect, it } from "vitest";

import { buildApp } from "../app.js";

const SETUP_TOKEN = "setup-token-accessi";
const ALGORITMO = "MLS-P256-v1";
const PASSWORD = "password-lunga-anna";

function configFor(dataDir: string): AppConfig {
  return loadConfig({
    ESTIA_DATA_DIR: dataDir,
    ESTIA_HOST: "127.0.0.1",
    ESTIA_LOG_LEVEL: "silent",
  });
}

const bearer = (token: string): Record<string, string> => ({ authorization: `Bearer ${token}` });

/** Una chiave pubblica P-256 come la scrive `ts-mls`. */
function chiaveDiFirma(): string {
  const { publicKey } = generateKeyPairSync("ec", { namedCurve: "P-256" });
  const jwk = publicKey.export({ format: "jwk" });
  return Buffer.concat([
    Buffer.from([4]),
    Buffer.from(jwk.x ?? "", "base64url"),
    Buffer.from(jwk.y ?? "", "base64url"),
  ]).toString("base64");
}

/** Una chiave di rete qualunque: per il servizio è soltanto un nome. */
const chiaveDiRete = (): string => randomBytes(32).toString("hex");

interface Rig {
  app: FastifyInstance;
  admin: string;
  /** Un browser di Anna con un dispositivo già approvato. */
  approvato: () => Promise<string>;
  accedi: (chiave: string, recupero?: { chiave: string; firma: string }) => Promise<EsitoDiAccesso>;
}

async function conLaCasa(use: (rig: Rig) => Promise<void>): Promise<void> {
  await withTempDataDir(async (dataDir) => {
    const app = await buildApp(configFor(dataDir), { setupToken: SETUP_TOKEN });

    try {
      await app.inject({
        method: "POST",
        payload: {
          adminPassword: "password-valida-admin",
          adminUsername: "admin",
          name: "Casa",
          setupToken: SETUP_TOKEN,
        },
        url: "/api/v1/instance/setup",
      });
      await app.identityService.createUser({
        password: PASSWORD,
        role: "member",
        username: "anna",
      });
      const admin = (
        await app.identityService.login({ password: "password-valida-admin", username: "admin" })
      ).token;

      await use({
        accedi: async (chiave, recupero) =>
          (await app.accessiConPassword.accedi(chiave, {
            accedi: { password: PASSWORD, username: "Anna", ...(recupero ? { recupero } : {}) },
            etichetta: "Tablet della cucina",
          }))!,
        admin,
        app,
        approvato: async () => {
          const token = (await app.identityService.login({ password: PASSWORD, username: "anna" }))
            .token;
          const risposta = await app.inject({
            headers: bearer(token),
            method: "POST",
            payload: { algorithm: ALGORITMO, publicKey: chiaveDiFirma() },
            url: "/api/v1/dispositivi/chiave",
          });
          expect(risposta.json().device.approvatoIl).not.toBeNull();
          return token;
        },
      });
    } finally {
      await app.close();
    }
  });
}

/** Se la chiave di rete apre una sessione. */
const apre = (app: FastifyInstance, chiave: string): boolean =>
  app.accessiConPassword.sessioneDi(chiave) !== undefined;

describe("Ho già un account (ADR 0054)", () => {
  it("al primo dispositivo basta la password: non c'è niente da proteggere", async () => {
    await conLaCasa(async ({ app, accedi }) => {
      const chiave = chiaveDiRete();
      const esito = await accedi(chiave);
      expect(esito.esito).toBe("ammesso");
      expect(apre(app, chiave)).toBe(true);
    });
  });

  it("una password sbagliata riceve il suo no", async () => {
    await conLaCasa(async ({ app }) => {
      const esito = await app.accessiConPassword.accedi(chiaveDiRete(), {
        accedi: { password: "sbagliata-sbagliata", username: "anna" },
        etichetta: "x",
      });
      expect(esito).toEqual({ codice: "invalid_credentials", esito: "rifiutata" });
    });
  });

  it("con un dispositivo già approvato la password non apre niente finché non sceglie il numero", async () => {
    await conLaCasa(async ({ app, accedi, approvato }) => {
      const vecchio = await approvato();
      const chiave = chiaveDiRete();
      const esito = await accedi(chiave);

      expect(esito.esito).toBe("in_attesa");
      if (esito.esito !== "in_attesa") return;
      expect(esito.recupero).toBe(false);
      expect(esito.dispositivi.length).toBe(1);
      expect(apre(app, chiave)).toBe(false);

      const elenco = await app.inject({
        headers: bearer(vecchio),
        method: "GET",
        url: "/api/v1/dispositivi/accessi",
      });
      const [accesso] = elenco.json().accessi as { id: string; scelte: number[] }[];
      expect(accesso!.scelte).toContain(esito.numero);
      expect(accesso!.scelte).toHaveLength(3);
      expect(elenco.body).not.toContain(`"numero"`);

      const si = await app.inject({
        headers: bearer(vecchio),
        method: "POST",
        payload: { numero: esito.numero },
        url: `/api/v1/dispositivi/accessi/${accesso!.id}/conferma`,
      });
      expect(si.statusCode).toBe(200);
      expect(apre(app, chiave)).toBe(true);
    });
  });

  it("la sessione confermata registra la sua chiave di firma già approvata", async () => {
    await conLaCasa(async ({ app, accedi, approvato }) => {
      const vecchio = await approvato();
      const chiave = chiaveDiRete();
      const esito = await accedi(chiave);
      if (esito.esito !== "in_attesa") throw new Error(esito.esito);
      const [accesso] = (
        await app.inject({
          headers: bearer(vecchio),
          method: "GET",
          url: "/api/v1/dispositivi/accessi",
        })
      ).json().accessi as { id: string }[];
      app.accessiConPassword.conferma(
        (await app.identityService.login({ password: PASSWORD, username: "anna" })).user.id,
        app.identityService.authenticate(vecchio)!.sessionId,
        accesso!.id,
        esito.numero,
      );

      const { sessionId: sessione, userId: utente } = app.accessiConPassword.sessioneDi(chiave)!;
      const device = app.dispositiviService.registerKey(utente, sessione, {
        algorithm: ALGORITMO,
        publicKey: chiaveDiFirma(),
      });
      expect(device.approvatoIl).not.toBeNull();
    });
  });

  it("un numero sbagliato chiude la domanda", async () => {
    await conLaCasa(async ({ app, accedi, approvato }) => {
      const vecchio = await approvato();
      const chiave = chiaveDiRete();
      const esito = await accedi(chiave);
      if (esito.esito !== "in_attesa") throw new Error(esito.esito);
      const [accesso] = (
        await app.inject({
          headers: bearer(vecchio),
          method: "GET",
          url: "/api/v1/dispositivi/accessi",
        })
      ).json().accessi as { id: string; scelte: number[] }[];
      const sbagliato = accesso!.scelte.find((n) => n !== esito.numero)!;

      const no = await app.inject({
        headers: bearer(vecchio),
        method: "POST",
        payload: { numero: sbagliato },
        url: `/api/v1/dispositivi/accessi/${accesso!.id}/conferma`,
      });
      expect(no.statusCode).toBe(409);

      const ancora = await app.inject({
        headers: bearer(vecchio),
        method: "POST",
        payload: { numero: esito.numero },
        url: `/api/v1/dispositivi/accessi/${accesso!.id}/conferma`,
      });
      expect(ancora.statusCode).toBe(404);
      expect(apre(app, chiave)).toBe(false);
    });
  });

  it("un dispositivo che aspetta ancora non conferma nessuno", async () => {
    await conLaCasa(async ({ app, accedi, approvato }) => {
      await approvato();
      await accedi(chiaveDiRete());
      // Una sessione con la sola password, senza dispositivo approvato.
      const solaPassword = (
        await app.identityService.login({ password: PASSWORD, username: "anna" })
      ).token;
      const elenco = await app.inject({
        headers: bearer(solaPassword),
        method: "GET",
        url: "/api/v1/dispositivi/accessi",
      });
      expect(elenco.statusCode).toBe(403);
    });
  });

  it("il codice di recupero fa entrare da solo, con la sua firma", async () => {
    await conLaCasa(async ({ app, accedi, approvato }) => {
      const vecchio = await approvato();
      const { privateKey, publicKey } = generateKeyPairSync("ed25519");
      const pubblica = Buffer.from(
        publicKey.export({ format: "jwk" }).x ?? "",
        "base64url",
      ).toString("base64");

      const salvata = await app.inject({
        headers: bearer(vecchio),
        method: "PUT",
        payload: { chiave: pubblica },
        url: "/api/v1/dispositivi/recupero",
      });
      expect(salvata.json()).toMatchObject({ impostata: true });

      const chiave = chiaveDiRete();
      const firmaSbagliata = sign(null, Buffer.from("altro"), privateKey).toString("base64");
      expect((await accedi(chiave, { chiave: pubblica, firma: firmaSbagliata })).esito).toBe(
        "rifiutata",
      );

      const firma = sign(
        null,
        Buffer.from(messaggioDiRecupero(chiave, "anna")),
        privateKey,
      ).toString("base64");
      expect((await accedi(chiave, { chiave: pubblica, firma })).esito).toBe("ammesso");
      expect(apre(app, chiave)).toBe(true);
    });
  });

  it("chi amministra riapre l'account: i dispositivi di prima escono", async () => {
    await conLaCasa(async ({ app, admin, accedi, approvato }) => {
      const vecchio = await approvato();
      const chiave = chiaveDiRete();
      expect((await accedi(chiave)).esito).toBe("in_attesa");

      const elenco = await app.inject({
        headers: bearer(admin),
        method: "GET",
        url: "/api/v1/admin/accessi",
      });
      const [accesso] = elenco.json().accessi as { id: string; username: string }[];
      expect(accesso!.username).toBe("anna");

      const membro = await app.inject({
        headers: bearer(vecchio),
        method: "POST",
        url: `/api/v1/admin/accessi/${accesso!.id}/riapri`,
      });
      expect(membro.statusCode).toBe(403);

      const riapri = await app.inject({
        headers: bearer(admin),
        method: "POST",
        url: `/api/v1/admin/accessi/${accesso!.id}/riapri`,
      });
      expect(riapri.statusCode).toBe(200);
      expect(apre(app, chiave)).toBe(true);
      expect(app.identityService.authenticate(vecchio)).toBeUndefined();
    });
  });
  it("un telefono che esce e bussa di nuovo aspetta davvero, e la riapertura lo approva", async () => {
    await conLaCasa(async ({ app, admin, accedi }) => {
      // Il primo ingresso: basta la password, e la chiave di firma è approvata.
      const chiave = chiaveDiRete();
      expect((await accedi(chiave)).esito).toBe("ammesso");
      const registra = async (): Promise<boolean> => {
        const { sessionId, userId } = app.accessiConPassword.sessioneDi(chiave)!;
        return (
          app.dispositiviService.registerKey(userId, sessionId, {
            algorithm: ALGORITMO,
            publicKey: chiaveDiFirma(),
          }).approvatoIl !== null
        );
      };
      expect(await registra()).toBe(true);

      // «Esci» sul telefono dimentica la Casa ma tiene la chiave di rete: con
      // la sessione di prima ancora viva, l'attesa si aprirebbe da sola.
      expect((await accedi(chiave)).esito).toBe("in_attesa");
      expect(apre(app, chiave)).toBe(false);

      const [accesso] = (
        await app.inject({ headers: bearer(admin), method: "GET", url: "/api/v1/admin/accessi" })
      ).json().accessi as { id: string }[];
      await app.inject({
        headers: bearer(admin),
        method: "POST",
        url: `/api/v1/admin/accessi/${accesso!.id}/riapri`,
      });
      expect(apre(app, chiave)).toBe(true);
      expect(await registra()).toBe(true);
    });
  });

  it("dopo una riapertura il punto di rientro delle chat di prima non c'è più: si rientra solo se un contatto invita", async () => {
    await conLaCasa(async ({ app, admin, accedi, approvato }) => {
      const vecchio = await approvato();
      const bruno = await app.identityService.createUser({
        password: "password-lunga-bruno",
        role: "member",
        username: "bruno",
      });
      const annaId = app.identityService.authenticate(vecchio)!.user.id;

      const prima = (
        await app.inject({
          headers: bearer(vecchio),
          method: "POST",
          payload: { recipientUserId: bruno.id },
          url: "/api/v1/conversazioni",
        })
      ).json().conversazione.id as string;
      const commit = await app.inject({
        headers: bearer(vecchio),
        method: "POST",
        payload: { busta: "COMMIT_1", epoch: 1, tipo: "commit" },
        url: `/api/v1/conversazioni/${prima}/handshake`,
      });
      expect(commit.statusCode).toBe(200);
      const deposito = await app.inject({
        headers: bearer(vecchio),
        method: "PUT",
        payload: { epoch: 1, groupInfo: "Z3J1cHBv" },
        url: `/api/v1/conversazioni/${prima}/group-info`,
      });
      expect(deposito.statusCode).toBe(200);
      expect((await app.messaggiService.getGroupInfo(annaId, prima)).epoch).toBe(1);

      const chiave = chiaveDiRete();
      await accedi(chiave);
      const [accesso] = (
        await app.inject({ headers: bearer(admin), method: "GET", url: "/api/v1/admin/accessi" })
      ).json().accessi as { id: string }[];
      await app.inject({
        headers: bearer(admin),
        method: "POST",
        url: `/api/v1/admin/accessi/${accesso!.id}/riapri`,
      });

      // Anna c'era già: il suo dispositivo nuovo non rientra da sé.
      await expect(app.messaggiService.getGroupInfo(annaId, prima)).rejects.toMatchObject({
        code: "nessun_punto_di_rientro",
      });
      // Per Bruno il punto di rientro c'è ancora.
      expect((await app.messaggiService.getGroupInfo(bruno.id, prima)).epoch).toBe(1);
    });
  });

  /** Il codice di un QR «Aggiungi un dispositivo» emesso per Anna. */
  const codiceDelQr = (app: FastifyInstance, token: string): string =>
    app.accessoDispositivi.emetti(app.identityService.authenticate(token)!.user.id, {
      chiave: "casa",
    }).codice;

  const registra = async (
    app: FastifyInstance,
    token: string,
  ): Promise<{ id: string; approvatoIl: string | null }> =>
    (
      await app.inject({
        headers: bearer(token),
        method: "POST",
        payload: { algorithm: ALGORITMO, publicKey: chiaveDiFirma() },
        url: "/api/v1/dispositivi/chiave",
      })
    ).json().device;

  const accessiVisti = async (
    app: FastifyInstance,
    token: string,
  ): Promise<{ id: string; scelte: number[] }[]> =>
    (
      await app.inject({
        headers: bearer(token),
        method: "GET",
        url: "/api/v1/dispositivi/accessi",
      })
    ).json().accessi;

  const conferma = (app: FastifyInstance, token: string, id: string, numero: number) =>
    app.inject({
      headers: bearer(token),
      method: "POST",
      payload: { numero },
      url: `/api/v1/dispositivi/accessi/${id}/conferma`,
    });

  const chiediIlSi = (app: FastifyInstance, token: string) =>
    app.inject({ headers: bearer(token), method: "POST", url: "/api/v1/dispositivi/accessi" });

  it("dopo il QR si resta fuori finché non si tocca il numero, poi si entra con le chat", async () => {
    await conLaCasa(async ({ app, approvato }) => {
      const vecchio = await approvato();
      const chiave = chiaveDiRete();
      const codice = codiceDelQr(app, vecchio);
      const esito = app.accessiConPassword.conCodice(chiave, codice, "iPhone nuovo");
      if (esito?.esito !== "in_attesa") throw new Error(String(esito?.esito));
      expect(apre(app, chiave)).toBe(false);
      // Il codice vale una volta sola, anche se si aspetta ancora.
      expect(app.accessiConPassword.conCodice(chiaveDiRete(), codice, "x")).toBeUndefined();

      const [accesso] = await accessiVisti(app, vecchio);
      expect((await conferma(app, vecchio, accesso!.id, esito.numero)).statusCode).toBe(200);

      const { sessionId, userId } = app.accessiConPassword.sessioneDi(chiave)!;
      const device = app.dispositiviService.registerKey(userId, sessionId, {
        algorithm: ALGORITMO,
        publicKey: chiaveDiFirma(),
      });
      expect(device.approvatoIl).not.toBeNull();
    });
  });

  it("il QR del primo dispositivo di un account fa entrare subito, già approvato", async () => {
    await conLaCasa(async ({ app }) => {
      const { token } = await app.identityService.login({ password: PASSWORD, username: "anna" });
      const chiave = chiaveDiRete();
      const esito = app.accessiConPassword.conCodice(chiave, codiceDelQr(app, token), "iPhone");
      expect(esito?.esito).toBe("ammesso");
      expect(apre(app, chiave)).toBe(true);
    });
  });

  it("un browser già dentro chiede il numero, e quando lo si tocca legge le chat", async () => {
    await conLaCasa(async ({ app, approvato }) => {
      const vecchio = await approvato();
      const { token } = await app.identityService.login({ password: PASSWORD, username: "anna" });
      expect((await registra(app, token)).approvatoIl).toBeNull();

      const attesa = await chiediIlSi(app, token);
      expect(attesa.statusCode).toBe(200);
      expect(attesa.json()).toMatchObject({ recupero: false });
      // Chi aspetta non può vedere, né toccare, il proprio numero.
      expect((await accessiVisti(app, token)) ?? []).toHaveLength(0);

      const [accesso] = await accessiVisti(app, vecchio);
      expect((await conferma(app, token, accesso!.id, attesa.json().numero)).statusCode).toBe(403);
      expect((await conferma(app, vecchio, accesso!.id, attesa.json().numero)).statusCode).toBe(
        200,
      );
      const mio = await app.inject({
        headers: bearer(token),
        method: "GET",
        url: "/api/v1/dispositivi/chiave/me",
      });
      expect(mio.json().device.approvatoIl).not.toBeNull();
      // Chi è approvato non ha niente da chiedere.
      expect((await chiediIlSi(app, token)).statusCode).toBe(404);
    });
  });

  it("un numero sbagliato non apre le chat al browser che lo ha chiesto", async () => {
    await conLaCasa(async ({ app, approvato }) => {
      const vecchio = await approvato();
      const { token } = await app.identityService.login({ password: PASSWORD, username: "anna" });
      await registra(app, token);
      const { numero } = (await chiediIlSi(app, token)).json();
      const [accesso] = await accessiVisti(app, vecchio);
      const altro = accesso!.scelte.find((n) => n !== numero)!;
      expect((await conferma(app, vecchio, accesso!.id, altro)).statusCode).toBe(409);
      expect((await conferma(app, vecchio, accesso!.id, numero)).statusCode).toBe(404);
      expect((await chiediIlSi(app, token)).statusCode).toBe(200);
    });
  });

  it("chi amministra riapre l'account anche a un browser che ha chiesto il numero", async () => {
    await conLaCasa(async ({ app, admin, approvato }) => {
      const vecchio = await approvato();
      const { token } = await app.identityService.login({ password: PASSWORD, username: "anna" });
      await registra(app, token);
      await chiediIlSi(app, token);

      const { accessi } = (
        await app.inject({ headers: bearer(admin), method: "GET", url: "/api/v1/admin/accessi" })
      ).json() as { accessi: { id: string }[] };
      expect(accessi).toHaveLength(1);
      const riaperto = await app.inject({
        headers: bearer(admin),
        method: "POST",
        url: `/api/v1/admin/accessi/${accessi[0]!.id}/riapri`,
      });
      expect(riaperto.statusCode).toBe(200);
      // Il browser resta dentro, approvato; il dispositivo di prima esce.
      expect(app.identityService.authenticate(vecchio)).toBeUndefined();
      expect((await chiediIlSi(app, token)).statusCode).toBe(404);
      expect(await accessiVisti(app, token)).toEqual([]);
    });
  });
});
