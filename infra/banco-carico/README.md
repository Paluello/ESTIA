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
