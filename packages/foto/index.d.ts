export interface Miniatura {
  bytes: Uint8Array;
  width: number;
  height: number;
}

export interface ModuloFoto {
  /**
   * Decodifica, riduce con Lanczos3 al lato lungo chiesto e codifica in WebP a
   * qualità 75, su un filo del pool di libuv. Rifiuta con un codice
   * (`illeggibile`, `troppo-grande`, `vuota`, `formato`) ciò che non decodifica
   * o supera `maxPixel` sulle dimensioni vere.
   */
  miniatura(
    bytes: Uint8Array,
    formato: "jpeg" | "png" | "webp",
    latoMassimo: number,
    maxPixel: number,
  ): Promise<Miniatura>;
}

export function caricaFoto(): { modulo: ModuloFoto } | { motivo: string };
