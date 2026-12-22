/**
 * Eliminare un account ([ADR 0056](../../../../docs/adr/0056-un-account-si-elimina.md)):
 * da sé con la password, o da chi amministra scrivendo di nuovo il nome.
 */
import { generateKeyPairSync } from "node:crypto";

import { loadConfig } from "@estia/config";
import { withTempDataDir } from "@estia/testing";
import type { FastifyInstance } from "fastify";
import { describe, expect, it } from "vitest";

import { buildApp } from "../app.js";
import { openDatabase } from "../db/database.js";

const SETUP_TOKEN = "token-di-prova";
const ADMIN = { password: "una-password-lunga", username: "palu" };
const PROVA = { password: "password-di-prova", username: "prova" };

function bearer(token: string): Record<string, string> {
  return { authorization: `Bearer ${token}` };
}

function login(app: FastifyInstance, who: { username: string; password: string }) {
  return app.inject({
    method: "POST",
    payload: { password: who.password, username: who.username },
    url: "/api/v1/auth/login",
  });
}

async function invito(app: FastifyInstance, admin: string): Promise<string> {
  const creato = await app.inject({
    headers: { ...bearer(admin), host: "192.168.1.50:3000" },
    method: "POST",
    payload: {},
    url: "/api/v1/admin/invites",
  });
  return creato.json().code as string;
}

/** Fa entrare qualcuno con un invito e restituisce il suo token. */
async function entra(
  app: FastifyInstance,
  admin: string,
  who: { username: string; password: string },
): Promise<{ token: string; id: string }> {
  const chiesta = await app.inject({
    method: "POST",
    payload: { inviteCode: await invito(app, admin), message: "", ...who },
    url: "/api/v1/join/request",
  });
  await app.inject({
    headers: bearer(admin),
    method: "POST",
    url: `/api/v1/admin/join-requests/${chiesta.json().id}/approve`,
  });
  const sessione = (await login(app, who)).json();
  return { id: sessione.user.id, token: sessione.token };
}

async function withInstance(
  use: (context: { app: FastifyInstance; dataDir: string; admin: string }) => Promise<void>,
): Promise<void> {
  await withTempDataDir(async (dataDir) => {
    const app = await buildApp(
      loadConfig({ ESTIA_DATA_DIR: dataDir, ESTIA_HOST: "127.0.0.1", ESTIA_LOG_LEVEL: "silent" }),
      { setupToken: SETUP_TOKEN },
    );

    try {
      await app.inject({
        method: "POST",
        payload: {
          adminPassword: ADMIN.password,
          adminUsername: ADMIN.username,
          name: "Via Roma",
          setupToken: SETUP_TOKEN,
        },
        url: "/api/v1/instance/setup",
      });
      await use({ admin: (await login(app, ADMIN)).json().token, app, dataDir });
    } finally {
      await app.close();
    }
  });
}

describe("eliminare il proprio account", () => {
  it("chiede la password, poi cancella tutto e il nome non torna libero", async () => {
    await withInstance(async ({ app, admin, dataDir }) => {
      const prova = await entra(app, admin, PROVA);
      await app.inject({
        headers: bearer(prova.token),
        method: "POST",
        payload: { body: "Un post di prova" },
        url: "/api/v1/posts",
      });

      const sbagliata = await app.inject({
        headers: bearer(prova.token),
        method: "POST",
        payload: { password: "non-e-questa" },
        url: "/api/v1/account/elimina",
      });
      expect(sbagliata.statusCode).toBe(403);
      expect(sbagliata.json().code).toBe("password_sbagliata");

      const fatta = await app.inject({
        headers: bearer(prova.token),
        method: "POST",
        payload: { password: PROVA.password },
        url: "/api/v1/account/elimina",
      });
      expect(fatta.statusCode).toBe(200);
      expect(fatta.json()).toEqual({ gruppiNonRaggiunti: 0, username: "prova" });

      // La sessione non vale più, e non se ne apre un'altra.
      const dopo = await app.inject({ headers: bearer(prova.token), url: "/api/v1/auth/me" });
      expect(dopo.statusCode).toBe(401);
      expect((await login(app, PROVA)).statusCode).toBe(401);

      // Il nome resta fermo per 30 giorni: chi chiede di entrare con quel nome non passa.
      const stessoNome = await app.inject({
        method: "POST",
        payload: { inviteCode: await invito(app, admin), message: "", ...PROVA },
        url: "/api/v1/join/request",
      });
      expect(stessoNome.statusCode).toBe(409);
      expect(stessoNome.json().code).toBe("username_taken");

      // Chi amministra lo vede fra i nomi fermi, e lo può liberare subito.
      const elenco = await app.inject({ headers: bearer(admin), url: "/api/v1/admin/accounts" });
      expect(elenco.json().nomiFermi).toMatchObject([{ username: "prova" }]);
      const liberato = await app.inject({
        headers: bearer(admin),
        method: "POST",
        url: "/api/v1/admin/accounts/nomi/prova/libera",
      });
      expect(liberato.statusCode).toBe(204);
      const ancora = await app.inject({
        headers: bearer(admin),
        method: "POST",
        url: "/api/v1/admin/accounts/nomi/prova/libera",
      });
      expect(ancora.statusCode).toBe(404);

      // Il nome è di nuovo libero, e il nuovo account è un'altra persona.
      const nuova = await entra(app, admin, PROVA);
      expect(nuova.id).not.toBe(prova.id);

      const database = openDatabase(dataDir);
      try {
        expect(
          database.prepare("SELECT COUNT(*) AS n FROM users WHERE id = ?").get(prova.id),
        ).toEqual({ n: 0 });
        expect(database.prepare("SELECT COUNT(*) AS n FROM posts").get()).toEqual({ n: 0 });
        expect(
          database.prepare("SELECT COUNT(*) AS n FROM sessions WHERE user_id = ?").get(prova.id),
        ).toEqual({ n: 0 });
        expect(database.prepare("SELECT username FROM account_eliminati").all()).toEqual([
          { username: "prova" },
        ]);
      } finally {
        database.close();
      }
    });
  });

  it("l'unico amministratore non può eliminarsi", async () => {
    await withInstance(async ({ app, admin }) => {
      const risposta = await app.inject({
        headers: bearer(admin),
        method: "POST",
        payload: { password: ADMIN.password },
        url: "/api/v1/account/elimina",
      });
      expect(risposta.statusCode).toBe(409);
      expect(risposta.json().code).toBe("ultimo_amministratore");
    });
  });
});

describe("chi amministra elimina un account", () => {
  it("li elenca, chiede il nome per conferma, e non lo lascia fare a un membro", async () => {
    await withInstance(async ({ app, admin }) => {
      const prova = await entra(app, admin, PROVA);

      const elenco = await app.inject({ headers: bearer(admin), url: "/api/v1/admin/accounts" });
      expect(elenco.statusCode).toBe(200);
      expect(elenco.json().accounts.map((a: { username: string }) => a.username)).toEqual([
        "palu",
        "prova",
      ]);

      const daMembro = await app.inject({
        headers: bearer(prova.token),
        url: "/api/v1/admin/accounts",
      });
      expect(daMembro.statusCode).toBe(403);

      const nomeSbagliato = await app.inject({
        headers: bearer(admin),
        method: "POST",
        payload: { username: "palu" },
        url: `/api/v1/admin/accounts/${prova.id}/elimina`,
      });
      expect(nomeSbagliato.statusCode).toBe(400);
      expect(nomeSbagliato.json().code).toBe("nome_diverso");

      const fatta = await app.inject({
        headers: bearer(admin),
        method: "POST",
        payload: { username: "Prova" },
        url: `/api/v1/admin/accounts/${prova.id}/elimina`,
      });
      expect(fatta.statusCode).toBe(200);
      expect((await login(app, PROVA)).statusCode).toBe(401);

      const registro = await app.inject({ headers: bearer(admin), url: "/api/v1/admin/audit" });
      expect(registro.json().events[0]).toMatchObject({
        action: "account_eliminato",
        subject: "prova",
      });

      const ancora = await app.inject({
        headers: bearer(admin),
        method: "POST",
        payload: { username: "prova" },
        url: `/api/v1/admin/accounts/${prova.id}/elimina`,
      });
      expect(ancora.statusCode).toBe(404);
    });
  });
});

describe("la password di un account (ADR 0058)", () => {
  const registra = async (app: FastifyInstance, token: string): Promise<void> => {
    const { publicKey } = generateKeyPairSync("ec", { namedCurve: "P-256" });
    const jwk = publicKey.export({ format: "jwk" });
    const risposta = await app.inject({
      headers: bearer(token),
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
    expect(risposta.statusCode).toBe(200);
  };

  const cambia = (
    app: FastifyInstance,
    token: string,
    payload: { attuale?: string; nuova: string },
  ) =>
    app.inject({
      headers: bearer(token),
      method: "POST",
      payload,
      url: "/api/v1/account/password",
    });

  const stato = async (app: FastifyInstance, token: string) =>
    (
      await app.inject({
        headers: bearer(token),
        method: "GET",
        url: "/api/v1/account/password",
      })
    ).json();

  const NUOVA = "una-password-nuova";

  it("da un browser serve quella attuale, e gli altri entrati con la sola password escono", async () => {
    await withInstance(async ({ admin, app }) => {
      const { token } = await entra(app, admin, PROVA);
      const altro = (await login(app, PROVA)).json().token as string;
      expect(await stato(app, token)).toEqual({ provvisoria: false, serveAttuale: true });

      expect((await cambia(app, token, { nuova: NUOVA })).json().code).toBe(
        "password_attuale_richiesta",
      );
      expect((await cambia(app, token, { attuale: "sbagliata", nuova: NUOVA })).json().code).toBe(
        "password_sbagliata",
      );
      expect(
        (await cambia(app, token, { attuale: PROVA.password, nuova: "corta" })).statusCode,
      ).toBe(400);

      const fatto = await cambia(app, token, { attuale: PROVA.password, nuova: NUOVA });
      expect(fatto.statusCode).toBe(200);
      expect(fatto.json()).toEqual({ sessioniChiuse: 1 });
      expect(app.identityService.authenticate(token)).toBeDefined();
      expect(app.identityService.authenticate(altro)).toBeUndefined();
      expect((await login(app, PROVA)).statusCode).toBe(401);
      expect((await login(app, { ...PROVA, password: NUOVA })).statusCode).toBe(200);
    });
  });

  it("chi l'ha dimenticata la cambia da un dispositivo approvato, chi amministra no", async () => {
    await withInstance(async ({ admin, app }) => {
      const { token } = await entra(app, admin, PROVA);
      await registra(app, token);
      expect((await stato(app, token)).serveAttuale).toBe(false);
      expect((await cambia(app, token, { nuova: NUOVA })).statusCode).toBe(200);

      await registra(app, admin);
      expect((await stato(app, admin)).serveAttuale).toBe(true);
      expect((await cambia(app, admin, { nuova: NUOVA })).statusCode).toBe(403);
    });
  });

  it("chi amministra ne dà una provvisoria, e i dispositivi approvati restano dentro", async () => {
    await withInstance(async ({ admin, app }) => {
      const { id, token } = await entra(app, admin, PROVA);
      await registra(app, token);
      const browser = (await login(app, PROVA)).json().token as string;
      // Chi non amministra non può darla a nessuno, nemmeno a sé.
      const url = `/api/v1/admin/accounts/${id}/password`;
      expect((await app.inject({ headers: bearer(token), method: "POST", url })).statusCode).toBe(
        403,
      );

      const data = await app.inject({ headers: bearer(admin), method: "POST", url });
      expect(data.statusCode).toBe(200);
      const { password } = data.json() as { password: string };
      expect(password).toMatch(/^([a-km-np-z2-9]{4}-){3}[a-km-np-z2-9]{4}$/);
      expect((await login(app, PROVA)).statusCode).toBe(401);
      expect((await login(app, { ...PROVA, password })).statusCode).toBe(200);
      expect(app.identityService.authenticate(token)).toBeDefined();
      expect(app.identityService.authenticate(browser)).toBeUndefined();

      expect((await stato(app, token)).provvisoria).toBe(true);
      expect((await cambia(app, token, { attuale: password, nuova: NUOVA })).statusCode).toBe(200);
      expect((await stato(app, token)).provvisoria).toBe(false);
    });
  });

  it("la password di chi amministra non si dà così: ha il suo codice", async () => {
    await withInstance(async ({ admin, app }) => {
      const io = app.identityService.authenticate(admin)!.user.id;
      const risposta = await app.inject({
        headers: bearer(admin),
        method: "POST",
        url: `/api/v1/admin/accounts/${io}/password`,
      });
      expect(risposta.json().code).toBe("password_di_chi_amministra");
      expect((await login(app, ADMIN)).statusCode).toBe(200);
    });
  });
});
