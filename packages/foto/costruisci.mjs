// Costruisce il modulo Rust delle miniature e lo mette accanto a index.js
// come `estia-foto.node`, il nome che Node carica (ADR 0057).
//
//   pnpm --filter @estia/foto build:nativo

import { spawnSync } from "node:child_process";
import { copyFileSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";

const qui = fileURLToPath(new URL(".", import.meta.url));
const esito = spawnSync("cargo", ["build", "--release", "--locked"], {
  cwd: qui,
  stdio: "inherit",
});

if (esito.status !== 0) {
  process.exit(esito.status ?? 1);
}

const libreria =
  process.platform === "darwin"
    ? "libestia_foto.dylib"
    : process.platform === "win32"
      ? "estia_foto.dll"
      : "libestia_foto.so";

copyFileSync(join(qui, "target/release", libreria), join(qui, "estia-foto.node"));
console.log("estia-foto.node pronto");
