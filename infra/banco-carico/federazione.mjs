// Banco di carico della federazione: quanto regge una Casa con molte Case
// collegate, e quanto resta fermo il suo filo principale.
//
// Accende in questo processo una Casa «centro» e N Case vicine, tutte vere
// (buildApp, SQLite su una cartella temporanea), legate da FiloFinto al posto
// di iroh: si misura il lavoro di ESTIA, non la rete. Poi:
//
//   1. ogni vicina chiede al centro il profilo di un suo membro, a raffica;
//   2. il centro cerca un nome fra tutte le collegate insieme.
//
//   pnpm run build && node infra/banco-carico/federazione.mjs [vicine] [domande per vicina]
//
// Le due parti del filo stanno nello stesso processo, quindi il tempo per
// domanda conta chi chiede e chi risponde insieme: è un tetto, non il costo
// del solo centro.

import { mkdtempSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { performance } from "node:perf_hooks";
import { fileURLToPath, pathToFileURL } from "node:url";

const radice = join(fileURLToPath(new URL(".", import.meta.url)), "../..");
const vicine = Number(process.argv[2] ?? 30);
const domande = Number(process.argv[3] ?? 60);
const TOKEN = "token-del-banco-di-carico";

const importa = (percorso) => import(pathToFileURL(join(radice, percorso)).href);
const { buildApp } = await importa("apps/core-api/dist/app.js");
const { FiloFinto } = await importa("apps/core-api/dist/federation/filo-finto.js");
const { loadConfig } = await importa("packages/config/dist/index.js");

const cartella = mkdtempSync(join(tmpdir(), "estia-banco-"));
const filo = new FiloFinto();

async function accendi(nome) {
  const app = await buildApp(
    loadConfig({
      ESTIA_DATA_DIR: join(cartella, nome),
      ESTIA_HOST: "127.0.0.1",
      ESTIA_LOG_LEVEL: "silent",
    }),
    { createEndpoint: filo.endpoint, setupToken: TOKEN },
  );
  const password = "password-lunga-del-banco";
  await app.inject({
    method: "POST",
    payload: { adminPassword: password, adminUsername: "custode", name: nome, setupToken: TOKEN },
    url: "/api/v1/instance/setup",
  });
  const { token } = await app.identityService.login({ password, username: "custode" });
  const letta = await app.inject({
    headers: { authorization: `Bearer ${token}` },
    method: "GET",
    url: "/api/v1/mls/casa",
  });
  // Un profilo che le altre Case possono leggere e trovare.
  await app.inject({
    headers: { authorization: `Bearer ${token}`, "content-type": "application/json" },
    method: "PUT",
    payload: { bio: "", openFollows: true, presence: "presente_pubblico" },
    url: "/api/v1/profile",
  });
  return { app, chiave: JSON.parse(letta.body).casa };
}

/** Un battito ogni 5 ms: quanto arriva in ritardo è quanto il filo è fermo. */
function guardaFilo() {
  const ritardi = [];
  let atteso = performance.now() + 5;
  const battito = setInterval(() => {
    const ora = performance.now();
    ritardi.push(Math.max(0, ora - atteso));
    atteso = ora + 5;
  }, 5);
  return () => {
    clearInterval(battito);
    ritardi.push(Math.max(0, performance.now() - atteso));
    ritardi.sort((a, b) => a - b);
    return {
      filo_fermo_max_ms: Math.round(ritardi.at(-1)),
      filo_fermo_p99_ms: Math.round(ritardi[Math.floor(ritardi.length * 0.99)]),
    };
  };
}

const inizioAccensione = performance.now();
const centro = await accendi("centro");
const altre = [];
for (let i = 0; i < vicine; i++) {
  const vicina = await accendi(`vicina-${i}`);
  await vicina.app.federationService.requestConnection(centro.chiave);
  await centro.app.federationService.accept(vicina.chiave);
  altre.push(vicina);
}
console.log(
  `${vicine} vicine collegate al centro in ${Math.round(performance.now() - inizioAccensione)} ms`,
);

// 1. Raffica di profili verso il centro: dentro il budget di 120 al minuto per Casa.
{
  const ferma = guardaFilo();
  const inizio = performance.now();
  let riuscite = 0;
  await Promise.all(
    altre.map(async (vicina) => {
      for (let i = 0; i < domande; i++) {
        const profilo = await vicina.app.federationService.remoteProfile(centro.chiave, "custode");
        if (profilo !== undefined) riuscite += 1;
      }
    }),
  );
  const tempo = performance.now() - inizio;
  console.log(
    "profili al centro",
    JSON.stringify({
      domande: vicine * domande,
      riuscite,
      al_secondo: Math.round((vicine * domande * 1000) / tempo),
      ms_per_domanda: +(tempo / (vicine * domande)).toFixed(2),
      ...ferma(),
    }),
  );
}

// 2. Il centro cerca fra tutte le collegate insieme, dieci volte.
{
  const ferma = guardaFilo();
  const inizio = performance.now();
  let trovati = 0;
  for (let i = 0; i < 10; i++) {
    const esito = await centro.app.federationService.searchConnected("custode");
    trovati = Array.isArray(esito) ? esito.length : (esito?.risultati?.length ?? trovati);
  }
  const tempo = performance.now() - inizio;
  console.log(
    "ricerca dal centro",
    JSON.stringify({
      case_interrogate: vicine,
      trovati_per_ricerca: trovati,
      ms_per_ricerca: Math.round(tempo / 10),
      ...ferma(),
    }),
  );
}

await Promise.all([centro, ...altre].map(({ app }) => app.close()));
rmSync(cartella, { force: true, recursive: true });
