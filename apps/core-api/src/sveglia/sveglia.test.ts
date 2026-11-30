import { loadConfig } from "@estia/config";
import { withTempDataDir } from "@estia/testing";
import type { FastifyInstance } from "fastify";
import { describe, expect, it } from "vitest";

import { buildApp } from "../app.js";
import { endpointValido, indirizzoPubblico } from "./indirizzo.js";
import type { Sveglia } from "./service.js";

const SETUP_TOKEN = "token-di-prova";
const ADMIN = { password: "una-password-lunga", username: "palu" };
const ENDPOINT = "https://ntfy.example.org/upAbc123?up=1";

function bearer(token: string): Record<string, string> {
  return { authorization: `Bearer ${token}` };
}

describe("l'indirizzo del distributore (ADR 0048)", () => {
  it("accetta un https pubblico", () => {
    expect(endpointValido(ENDPOINT)).toBeDefined();
    expect(endpointValido("https://[2606:4700::1111]/up")).toBeDefined();
    expect(endpointValido("https://1.1.1.1/up")).toBeDefined();
  });

  it("rifiuta tutto ciò che porterebbe la Casa dentro una rete che non è sua", () => {
    for (const cattivo of [
      "http://ntfy.example.org/up",
      "https://user:pass@ntfy.example.org/up",
      "https://ntfy.example.org:8443/up",
      "https://localhost/up",
      "https://nas/up",
      "https://router.local/up",
      "https://127.0.0.1/up",
      "https://10.0.0.5/up",
      "https://192.168.1.10/up",
      "https://172.20.0.1/up",
      "https://169.254.169.254/latest",
      "https://100.64.0.1/up",
      "https://[::1]/up",
      "https://[fd00::1]/up",
      "https://[fe80::1]/up",
      "https://[::ffff:127.0.0.1]/up",
      "file:///etc/passwd",
      "non un url",
      `https://ntfy.example.org/${"a".repeat(3000)}`,
    ]) {
      expect(endpointValido(cattivo), cattivo).toBeUndefined();
    }
  });

  it("riconosce gli indirizzi che non si chiamano", () => {
    expect(indirizzoPubblico("8.8.8.8")).toBe(true);
    expect(indirizzoPubblico("127.0.0.1")).toBe(false);
    expect(indirizzoPubblico("::1")).toBe(false);
    expect(indirizzoPubblico("::ffff:10.0.0.1")).toBe(false);
    expect(indirizzoPubblico("non-ip")).toBe(false);
  });
});

interface Contesto {
  app: FastifyInstance;
  admin: string;
  anna: string;
  bruno: string;
  brunoId: string;
  consegnate: Sveglia[];
}

async function conLaCasa(usa: (c: Contesto) => Promise<void>): Promise<void> {
  await withTempDataDir(async (dataDir) => {
    const consegnate: Sveglia[] = [];
    const app = await buildApp(
      loadConfig({ ESTIA_DATA_DIR: dataDir, ESTIA_HOST: "127.0.0.1", ESTIA_LOG_LEVEL: "silent" }),
      {
        consegnaSveglia: async (s) => {
          consegnate.push(s);
          return "consegnata";
        },
        setupToken: SETUP_TOKEN,
      },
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
      await app.identityService.createUser({
        password: "password-lunga-ok",
        role: "member",
        username: "anna",
      });
      const brunoUtente = await app.identityService.createUser({
        password: "password-lunga-ok",
        role: "member",
        username: "bruno",
      });
      const entra = async (username: string, password = "password-lunga-ok"): Promise<string> =>
        (
          await app.inject({
            method: "POST",
            payload: { password, username },
            url: "/api/v1/auth/login",
          })
        ).json().token as string;

      await usa({
        admin: await entra(ADMIN.username, ADMIN.password),
        anna: await entra("anna"),
        app,
        bruno: await entra("bruno"),
        brunoId: brunoUtente.id,
        consegnate,
      });
    } finally {
      await app.close();
    }
  });
}

function registra(app: FastifyInstance, token: string, destinazione = ENDPOINT) {
  return app.inject({
    headers: bearer(token),
    method: "PUT",
    payload: { destinazione, tipo: "unifiedpush" },
    url: "/api/v1/dispositivi/sveglia",
  });
}

async function scrive(
  app: FastifyInstance,
  token: string,
  conv: string,
  id: string,
): Promise<void> {
  const annaId = app.identityService.authenticate(token)!.user.id;
  app.messaggiService.depositaArchivio(annaId, conv, [
    { busta: `VOCE_${id}`, chiaveN: 0, createdAt: new Date().toISOString(), id },
  ]);
  // La consegna parte senza attendere: si lascia girare il ciclo.
  await new Promise((r) => setImmediate(r));
}

describe("la sveglia dei telefoni (ADR 0048)", () => {
  it("è spenta finché chi amministra non l'accende, e solo chi amministra può", async () => {
    await conLaCasa(async ({ app, admin, bruno }) => {
      const stato = await app.inject({
        headers: bearer(bruno),
        method: "GET",
        url: "/api/v1/dispositivi/sveglia",
      });
      expect(stato.json()).toEqual({ attiva: false, inoltro: false });
      expect((await registra(app, bruno)).statusCode).toBe(409);

      const daMembro = await app.inject({
        headers: bearer(bruno),
        method: "PUT",
        payload: { attiva: true },
        url: "/api/v1/admin/sveglia",
      });
      expect(daMembro.statusCode).toBe(403);

      const accesa = await app.inject({
        headers: bearer(admin),
        method: "PUT",
        payload: { attiva: true },
        url: "/api/v1/admin/sveglia",
      });
      expect(accesa.json()).toMatchObject({ attiva: true });
      expect((await registra(app, bruno)).statusCode).toBe(204);
      expect((await registra(app, bruno, "https://192.168.1.2/up")).statusCode).toBe(400);
    });
  });

  it("sveglia chi è nella conversazione, non chi scrive, al più una volta al minuto, e senza dire niente", async () => {
    await conLaCasa(async ({ app, admin, anna, bruno, brunoId, consegnate }) => {
      app.svegliatore.impostaAttiva(true);
      expect((await registra(app, bruno)).statusCode).toBe(204);
      expect((await registra(app, anna, "https://ntfy.example.org/upAnna")).statusCode).toBe(204);
      expect(admin).toBeDefined();

      const conv = (
        await app.inject({
          headers: bearer(anna),
          method: "POST",
          payload: { recipientUserId: brunoId },
          url: "/api/v1/conversazioni",
        })
      ).json().conversazione.id as string;

      await scrive(app, anna, conv, "v-1");
      expect(consegnate).toHaveLength(1);
      expect(consegnate[0]).toMatchObject({
        destinazione: ENDPOINT,
        tipo: "unifiedpush",
        userId: brunoId,
      });
      // Il mittente, la conversazione e il testo non sono nella sveglia.
      expect(JSON.stringify(consegnate[0])).not.toContain(conv);
      expect(JSON.stringify(consegnate[0])).not.toContain("VOCE_");

      // Il secondo messaggio entro il minuto aspetta la fine del minuto.
      await scrive(app, anna, conv, "v-2");
      await scrive(app, anna, conv, "v-3");
      expect(consegnate).toHaveLength(1);
      expect(app.svegliatore.inCoda).toBe(1);
    });
  });

  it("un dispositivo che esce non si sveglia più", async () => {
    await conLaCasa(async ({ app, anna, bruno, brunoId, consegnate }) => {
      app.svegliatore.impostaAttiva(true);
      await registra(app, bruno);
      const conv = (
        await app.inject({
          headers: bearer(anna),
          method: "POST",
          payload: { recipientUserId: brunoId },
          url: "/api/v1/conversazioni",
        })
      ).json().conversazione.id as string;

      await app.inject({ headers: bearer(bruno), method: "POST", url: "/api/v1/auth/logout" });
      await scrive(app, anna, conv, "v-1");
      expect(consegnate).toHaveLength(0);
    });
  });

  it("spenta, non manda niente anche a chi si era registrato", async () => {
    await conLaCasa(async ({ app, anna, bruno, brunoId, consegnate }) => {
      app.svegliatore.impostaAttiva(true);
      await registra(app, bruno);
      app.svegliatore.impostaAttiva(false);
      const conv = (
        await app.inject({
          headers: bearer(anna),
          method: "POST",
          payload: { recipientUserId: brunoId },
          url: "/api/v1/conversazioni",
        })
      ).json().conversazione.id as string;
      await scrive(app, anna, conv, "v-1");
      expect(consegnate).toHaveLength(0);
    });
  });
});
