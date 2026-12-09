#!/usr/bin/env node
// Scrive la sorgente AltStore/SideStore dell'app iPhone (altstore.json) per il
// .ipa appena costruito dalla CI. Finisce nella release «iphone» accanto al
// .ipa, e https://estia.paluello.me/altstore.json la ripubblica.
//
// La sorgente ha una versione sola, l'ultima: il .ipa sta sempre allo stesso
// link e la release «iphone» ne tiene uno. AltStore vede un aggiornamento
// quando version o buildVersion crescono, per questo la CI li fa crescere a
// ogni build (vedi .github/workflows/ios.yml).
//
// I permessi dichiarati devono coincidere con quelli dell'app, altrimenti
// AltStore rifiuta l'installazione: si leggono dall'Info.plist costruito
// (convertito in JSON), non si scrivono a mano.
//
// Uso:
//   node sorgente-altstore.mjs --info Info.json --ipa estia-iphone.ipa \
//     --url https://…/estia-iphone.ipa --commit abc1234 --out altstore.json

import fs from "node:fs";
import { parseArgs } from "node:util";

const { values: a } = parseArgs({
  options: {
    info: { type: "string" },
    ipa: { type: "string" },
    url: { type: "string" },
    commit: { type: "string", default: "" },
    out: { type: "string" },
    sito: { type: "string", default: "https://estia.paluello.me" },
  },
});

for (const chiave of ["info", "ipa", "url", "out"]) {
  if (!a[chiave]) {
    console.error(`manca --${chiave}`);
    process.exit(2);
  }
}

const info = JSON.parse(fs.readFileSync(a.info, "utf8"));
const versione = info.CFBundleShortVersionString;
const build = info.CFBundleVersion;
const bundle = info.CFBundleIdentifier;
const minOS = info.MinimumOSVersion;
if (!versione || !build || !bundle) {
  console.error("Info.plist senza versione, build o bundle id");
  process.exit(1);
}

// Solo le frasi NS…UsageDescription: sono quelle che AltStore confronta.
const privacy = Object.fromEntries(
  Object.entries(info).filter(
    ([k, v]) => /^NS\w+UsageDescription$/.test(k) && typeof v === "string",
  ),
);

const commit = a.commit.slice(0, 7);
const data = new Date().toISOString();
const sito = a.sito.replace(/\/$/, "");

const sorgente = {
  name: "ESTIA beta",
  identifier: `${bundle}.source`,
  subtitle: "Beta builds of ESTIA for iPhone.",
  description:
    "Test builds of ESTIA, the social network that lives in your home. A new build lands here every time the iPhone app changes. " +
    "Free and open source (AGPL-3.0). Early beta: expect rough edges.",
  website: sito,
  sourceURL: `${sito}/altstore.json`,
  iconURL: `${sito}/icon.png`,
  tintColor: "9A6800",
  featuredApps: [bundle],
  apps: [
    {
      name: "ESTIA",
      bundleIdentifier: bundle,
      developerName: "Mattia Paluello",
      subtitle: "A social network that lives in your home.",
      localizedDescription:
        "ESTIA is a social network whose posts, photos and chats stay on a small machine in your home or your community's space. " +
        "The app connects to that home: you need one to use it, your own or one that invites you. " +
        "No algorithm, no ads, no server run by the developers. Free and open source.\n\n" +
        "This is an early beta built automatically from the main branch.",
      iconURL: `${sito}/icon.png`,
      tintColor: "9A6800",
      category: "social",
      screenshots: [],
      versions: [
        {
          version: versione,
          buildVersion: String(build),
          date: data,
          localizedDescription:
            `Beta build ${versione} (${build})${commit ? `, from commit ${commit}` : ""}. ` +
            `Changes: https://github.com/Paluello/ESTIA/commits/main/apps/ios`,
          downloadURL: a.url,
          size: fs.statSync(a.ipa).size,
          ...(minOS ? { minOSVersion: minOS } : {}),
        },
      ],
      appPermissions: { entitlements: [], privacy },
    },
  ],
  news: [],
};

fs.writeFileSync(a.out, `${JSON.stringify(sorgente, null, 2)}\n`);
console.log(`${a.out}: ESTIA ${versione} (${build}), ${sorgente.apps[0].versions[0].size} byte`);
