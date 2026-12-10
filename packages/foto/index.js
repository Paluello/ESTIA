import { createRequire } from "node:module";

/**
 * Il modulo Rust delle miniature (ADR 0057), se c'è.
 *
 * Non c'è in un clone appena fatto finché nessuno lancia `build:nativo`, e
 * non c'è in un'installazione senza l'immagine Docker: in quel caso la Casa usa
 * i codec WebAssembly di ADR 0011. Chi lo carica riceve anche il motivo
 * dell'assenza, da scrivere nel registro invece di tacerlo.
 */
export function caricaFoto() {
  try {
    return { modulo: createRequire(import.meta.url)("./estia-foto.node") };
  } catch (errore) {
    return { motivo: errore instanceof Error ? errore.message : String(errore) };
  }
}
