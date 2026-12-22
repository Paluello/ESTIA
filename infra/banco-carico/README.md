# Banco di carico della Casa

Misure ripetibili di quanto pesa la Casa sotto carico, da rifare prima e dopo
ogni tappa del piano «Rust nelle parti pesanti».

## Foto

```sh
pnpm run build
pnpm --filter @estia/foto build:nativo   # facoltativo: senza, solo WebAssembly
ESTIA_MEDIA_ENGINE=wasm node infra/banco-carico/foto.mjs 1.92 8
ESTIA_MEDIA_ENGINE=rust node infra/banco-carico/foto.mjs 1.92 8
```

Argomenti: megapixel della foto (1,92 è 1600×1200, ciò che i client caricano;
12 è il tetto predefinito) e quante foto in parallelo. Per ogni giro dice il
tempo totale e **quanto il filo principale è rimasto fermo**: è il tempo in cui
la Casa non risponde a nessuno, federazione compresa. I numeri del 2026-12-10
sono in [ADR 0057](../../docs/adr/0057-le-foto-in-rust.md).

Non scrive niente su disco e non tocca nessuna Casa vera: lavora sulla
funzione `makeThumbnail` di `apps/core-api/dist`.

## Federazione

```sh
pnpm run build
node infra/banco-carico/federazione.mjs 40 100
```

Accende una Casa «centro» e N Case vicine nello stesso processo, vere ma legate
da `FiloFinto` invece che da iroh: misura il lavoro di ESTIA (buste JSON,
controlli, limiti, SQLite), non la rete, che è già Rust. Le due parti di ogni
domanda stanno nello stesso filo, quindi il tempo per domanda è un tetto.

Misura del 2026-12-10 (amd64, 4 core):

| Prova                                   | Risultato                              |
| --------------------------------------- | -------------------------------------- |
| 40 vicine × 100 profili verso il centro | 3.200 domande al secondo, 0,3 ms l'una |
| Il centro cerca fra 40 Case insieme     | 16 ms per ricerca                      |

Il budget di una Casa collegata è 120 domande al minuto: 40 Case al massimo
del budget sono 80 al secondo, circa il 2,5% di ciò che il centro regge qui.
Oggi la logica della federazione in TypeScript **non** è il collo di
bottiglia; il banco serve a riaccorgersene quando lo diventa. Il filo fermo
che si legge nella raffica (oltre un secondo) viene dal filo finto, che non
cede mai il passo perché non fa vero I/O: non è un dato della Casa vera.
