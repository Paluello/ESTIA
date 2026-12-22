import type { MediaEngine } from "@estia/config";
import { caricaFoto, type ModuloFoto } from "@estia/foto";

/**
 * Chi fa le miniature, deciso una volta all'avvio (ADR 0057).
 *
 * Il modulo Rust lavora su un filo del pool di libuv, quindi una foto non ferma
 * più la Casa; i codec WebAssembly di ADR 0011 restano il ripiego, identici su
 * ogni architettura, per chi non ha il modulo (un clone dove nessuno l'ha
 * costruito, un'installazione fuori dall'immagine Docker) o lo spegne.
 */
export type ThumbnailEngine =
  | { kind: "rust"; module: ModuloFoto }
  | { kind: "wasm"; reason: "chosen" | "missing"; detail?: string };

export class MissingThumbnailEngineError extends Error {
  public constructor(detail: string) {
    super(`ESTIA_MEDIA_ENGINE is «rust», but the Rust thumbnail module did not load: ${detail}`);
    this.name = "MissingThumbnailEngineError";
  }
}

let loaded: ReturnType<typeof caricaFoto> | undefined;

export function resolveThumbnailEngine(engine: MediaEngine = "auto"): ThumbnailEngine {
  if (engine === "wasm") {
    return { kind: "wasm", reason: "chosen" };
  }

  loaded ??= caricaFoto();

  if ("modulo" in loaded) {
    return { kind: "rust", module: loaded.modulo };
  }

  if (engine === "rust") {
    throw new MissingThumbnailEngineError(loaded.motivo);
  }

  return { detail: loaded.motivo, kind: "wasm", reason: "missing" };
}
