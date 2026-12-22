// Banco di carico delle foto: quanto ferma la Casa un caricamento.
//
// Misura `makeThumbnail` della Casa vera (apps/core-api/dist) su foto della
// grandezza ammessa, una alla volta e N in parallelo, e intanto guarda il
// ritardo del filo principale: è quello che sente ogni altra richiesta, la
// federazione compresa, mentre la foto si lavora.
//
//   pnpm run build && node infra/banco-carico/foto.mjs [megapixel] [paralleli]
//
// Il motore si sceglie con ESTIA_MEDIA_ENGINE=auto|rust|wasm, come nella Casa (ADR 0057).

import { readFile } from "node:fs/promises";
import { join } from "node:path";
import { performance } from "node:perf_hooks";
import { fileURLToPath, pathToFileURL } from "node:url";

const radice = join(fileURLToPath(new URL(".", import.meta.url)), "../..");
const casa = join(radice, "apps/core-api");
const megapixel = Number(process.argv[2] ?? 12);
const paralleli = Number(process.argv[3] ?? 8);

const { makeThumbnail } = await import(pathToFileURL(join(casa, "dist/media/image.js")).href);
const { installImageData, supportsSimd } = await import(
  pathToFileURL(join(casa, "dist/media/codecs.js")).href
);
const { resolveThumbnailEngine } = await import(
  pathToFileURL(join(casa, "dist/media/motore.js")).href
);
const motore = resolveThumbnailEngine(process.env.ESTIA_MEDIA_ENGINE ?? "auto");
const miniatura = (foto) =>
  makeThumbnail(foto, "jpeg", 640, { engine: motore, maxPixels: 100_000_000 });

/** Una foto finta ma onesta: sfumatura, dettaglio fine e rumore, come una vera. */
async function fotoJpeg(larghezza, altezza) {
  installImageData();
  const jsquash = join(casa, "node_modules/@jsquash/jpeg");
  const modulo = await import(pathToFileURL(join(jsquash, "encode.js")).href);
  await modulo.init(
    new WebAssembly.Module(await readFile(join(jsquash, "codec/enc/mozjpeg_enc.wasm"))),
  );
  const data = new Uint8ClampedArray(larghezza * altezza * 4);
  let seme = 1;
  for (let y = 0; y < altezza; y++) {
    for (let x = 0; x < larghezza; x++) {
      seme = (seme * 1103515245 + 12345) & 0x7fffffff;
      const i = (y * larghezza + x) * 4;
      const rumore = (seme >> 16) & 31;
      data[i] = ((x * 255) / larghezza + rumore) & 0xff;
      data[i + 1] = ((y * 255) / altezza + rumore) & 0xff;
      data[i + 2] = ((x ^ y) + rumore) & 0xff;
      data[i + 3] = 255;
    }
  }
  return new Uint8Array(
    await modulo.default({ data, height: altezza, width: larghezza }, { quality: 85 }),
  );
}

const altezza = Math.round(Math.sqrt((megapixel * 1e6 * 3) / 4));
const larghezza = Math.round((altezza * 4) / 3);
const foto = await fotoJpeg(larghezza, altezza);
console.log(
  `foto ${larghezza}×${altezza} (${megapixel} MP), ${(foto.byteLength / 1e6).toFixed(1)} MB, ` +
    `motore ${motore.kind}, SIMD ${supportsSimd()}`,
);

// Il primo giro carica i codec: non si conta.
await miniatura(foto);

async function giro(n) {
  // Un battito ogni 5 ms: quanto arriva in ritardo è quanto il filo è fermo.
  const ritardi = [];
  let atteso = performance.now() + 5;
  const battito = setInterval(() => {
    const ora = performance.now();
    ritardi.push(Math.max(0, ora - atteso));
    atteso = ora + 5;
  }, 5);
  const inizio = performance.now();
  await Promise.all(Array.from({ length: n }, () => miniatura(foto)));
  const tempo = performance.now() - inizio;
  clearInterval(battito);
  // L'ultimo battito mancato conta: se il filo non si è mai liberato, è tutto il giro.
  ritardi.push(Math.max(0, performance.now() - atteso));
  ritardi.sort((a, b) => a - b);
  const p99 = ritardi[Math.floor(ritardi.length * 0.99)] ?? 0;
  return {
    ms_totali: Math.round(tempo),
    ms_per_foto: Math.round(tempo / n),
    filo_fermo_max_ms: Math.round(ritardi.at(-1) ?? 0),
    filo_fermo_p99_ms: Math.round(p99),
    battiti: ritardi.length,
  };
}

console.log("una foto      ", JSON.stringify(await giro(1)));
console.log(`${paralleli} in parallelo`, JSON.stringify(await giro(paralleli)));
