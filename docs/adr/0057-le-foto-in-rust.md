# ADR 0057 — Le foto in Rust

- Stato: **Accepted**. Il proprietario l'ha scelto il 2026-12-10 («misura e poi foto in Rust»), primo passo del piano per portare in Rust le parti pesanti della Casa
- Data: 2026-12-10
- Proprietario: progetto ESTIA
- Aggiorna: [ADR 0011](0011-immagini-in-webassembly.md), che resta il ripiego
- Non tocca: il protocollo fra le Case, il formato delle miniature (WebP, lato lungo 640, qualità 75), l'ordine dei controlli d'ingresso

## Contesto

ADR 0011 ha scelto i codec WebAssembly di jSquash per avere un solo artefatto su ogni architettura. Quel prezzo era scritto, ma non misurato sotto carico: **i codec girano sul filo principale di Node**, e la Casa non ha nessun `worker_threads`. Ogni chiamata a un codec è sincrona, quindi mentre una foto si lavora la Casa non fa nient'altro: né API, né federazione, né battito.

Misura del 2026-12-10 (`infra/banco-carico/foto.mjs`, container Linux amd64 con 4 core, SIMD attivo), con il ritardo di un timer da 5 ms come metro di quanto il filo resta fermo:

| Foto                                       | WebAssembly: tempo | WebAssembly: Casa ferma | Rust: tempo | Rust: Casa ferma |
| ------------------------------------------ | ------------------ | ----------------------- | ----------- | ---------------- |
| 1 da 1600×1200 (ciò che i client caricano) | 165 ms             | 160 ms                  | 88 ms       | 0 ms             |
| 8 insieme da 1600×1200                     | 1334 ms            | **1329 ms**             | 171 ms      | **4 ms**         |
| 1 da 12 MP (il tetto)                      | 696 ms             | 691 ms                  | 357 ms      | 1 ms             |
| 8 insieme da 12 MP                         | 5548 ms            | **5543 ms**             | 745 ms      | **13 ms**        |

Su un NAS ARM i tempi sono più lunghi di qualche volta, e con loro il tempo in cui la Casa non risponde. Il traffico atteso fra Case collegate rende il filo principale la risorsa da difendere.

## Decisione

**Le miniature le fa un modulo Rust dentro Node, su un filo del pool di libuv.** Il pacchetto è `packages/foto` (`@estia/foto`), costruito con napi-rs come libreria condivisa `estia-foto.node`. Fa la stessa pipeline di `makeThumbnail`: decodifica JPEG, PNG o WebP, riduce con Lanczos3 senza mai ingrandire (premoltiplicando l'alfa solo dove c'è trasparenza, come in `codecs.ts`), codifica in WebP a qualità 75.

1. **Il controllo d'ingresso non cambia e resta in TypeScript**, prima del modulo: tipo letto dai byte, dimensioni dal contenitore, tetto di pixel, quota. Il modulo ripete il tetto di pixel **sulle dimensioni che il decodificatore trova davvero**, prima di allocare: una bomba sfuggita al primo controllo si ferma anche qui.
2. **Il WebAssembly resta, come ripiego.** `ESTIA_MEDIA_ENGINE` vale `auto` (il modulo se c'è, altrimenti WebAssembly, e il registro lo dice all'avvio), `rust` (la Casa non parte senza il modulo) o `wasm` (il comportamento di ADR 0011). Così la proprietà di ADR 0011 non si perde: un'installazione fuori dall'immagine Docker, o su una piattaforma per cui nessuno ha costruito il modulo, funziona come prima.
3. **L'immagine Docker costruisce il modulo per la propria architettura**, in uno stadio `rust:1.97.0-slim-bookworm` sulla stessa Debian del runtime, e **rifiuta di uscire** se il modulo non si carica. Il rilascio costruisce già amd64 e arm64 su macchine native, quindi non serve compilazione incrociata.
4. **L'uguaglianza si prova, ma non byte per byte**: due codificatori WebP non producono gli stessi byte. Le prove in `image.test.ts` chiedono le stesse dimensioni, una differenza media sotto 4 su 255 per canale (misurata: 1,1–1,3) e un file non più grande di un terzo (misurato: entro l'1%). Dove il modulo è costruito, ogni prova delle miniature gira su tutti e due i motori; la CI lo costruisce e con `ESTIA_FOTO_RICHIESTO=1` un modulo mancante è un errore, non una prova saltata.

### Dipendenze fissate e verificate il 2026-12-10

| Crate                 | Versione      | Licenza                     | Usato per                 |
| --------------------- | ------------- | --------------------------- | ------------------------- |
| `napi`, `napi-derive` | 3.17.0, 3.8.0 | MIT                         | Il legame con Node        |
| `zune-jpeg`           | 0.5.15        | MIT OR Apache-2.0 OR Zlib   | Decodifica JPEG           |
| `png`                 | 0.18.1        | MIT OR Apache-2.0           | Decodifica PNG            |
| `image-webp`          | 0.2.5         | MIT OR Apache-2.0           | Decodifica WebP           |
| `fast_image_resize`   | 6.2.0         | MIT OR Apache-2.0           | Riduzione Lanczos3        |
| `libwebp-sys`         | 0.14.5        | MIT (libwebp: BSD-3-Clause) | Codifica WebP con perdita |

Le dipendenze transitive sono tutte MIT, Apache-2.0, Zlib, ISC, Unlicense o 0BSD: compatibili con AGPL-3.0 (ADR 0015). Il modulo pesa 2,6 MB.

## Conseguenze

- Una foto non ferma più la Casa: il filo principale resta libero per API e federazione.
- Il pool di libuv ha quattro fili per difetto e li usano anche file e crittografia di Node: con molti caricamenti insieme le miniature si mettono in fila lì, non sul filo principale. Se diventasse un collo di bottiglia si alza `UV_THREADPOOL_SIZE`, senza toccare il codice.
- Chi sviluppa senza Rust non è bloccato: senza `pnpm --filter @estia/foto build:nativo` la Casa usa il WebAssembly e le prove del modulo non girano.
- È il primo codice Rust dentro la Casa. Il prossimo passo del piano, se si fa, è un modulo napi-rs per iroh costruito sullo stesso crate del nucleo delle app.
