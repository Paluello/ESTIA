# L'app ESTIA

Il Dispositivo di [ADR 0044](../../docs/adr/0044-il-dispositivo-e-l-app.md): da fuori casa la Casa si raggiunge **solo con l'app**, per chiave e via iroh. Questa è l'app **per il PC**, su [Tauri 2](https://v2.tauri.app). Il telefono ha le app native, [`apps/ios`](../ios) e [`apps/android`](../android) ([ADR 0051](../../docs/adr/0051-le-app-del-telefono-sono-native.md)); la versione Tauri per telefono è stata tolta il 2026-12-22.

| Dove                          | Che cosa c'è                                                                                                                                                                                                                                                                                                                                                         |
| ----------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `../web`                      | **L'interfaccia**: è il client web, lo stesso codice, compreso MLS. Costruito con `--mode app`, chiama la Casa con [`chiedi`](../web/src/piattaforma/app.ts) invece di `fetch`, e tiene le chiavi MLS nella cassaforte invece che in IndexedDB ([`adattatori-app.ts`](../web/src/mls/adattatori-app.ts)).                                                            |
| `src-tauri/src/cassaforte.rs` | Una chiave nella cassaforte del sistema (portachiavi di iOS e macOS, Keystore di Android, Credential Manager, Secret Service), e i segreti del dispositivo in file sigillati con quella. Reinstallare l'app dà un dispositivo nuovo, anche su iOS dove il portachiavi sopravvive.                                                                                    |
| `../nucleo`                   | **La rete e il filo**, gli stessi delle app del telefono ([ADR 0051](../../docs/adr/0051-le-app-del-telefono-sono-native.md)): iroh con la chiave del dispositivo, l'ingresso con il codice del QR (`estia/ingresso/1`), le richieste dell'API (`estia/dispositivo/1`) e il loro formato ([docs/ACCESSO_DEL_DISPOSITIVO.md](../../docs/ACCESSO_DEL_DISPOSITIVO.md)). |
| `scripts/`                    | `via-appledouble.mjs`: toglie i file `._` che macOS lascia sui dischi esterni.                                                                                                                                                                                                                                                                                       |
| `patches/netdev`              | La correzione perché iroh compili per iOS ([patches/README.md](patches/README.md)).                                                                                                                                                                                                                                                                                  |

## Costruire in locale

Prerequisiti: Rust stabile, Node e pnpm come la radice del repository, poi `corepack pnpm install` dalla radice. Per Linux le librerie della WebView (`libwebkit2gtk-4.1-dev` e le altre della [guida di Tauri](https://v2.tauri.app/start/prerequisites/)).

```bash
cd apps/app
pnpm tauri dev                 # il PC, con il client web in sviluppo
cd src-tauri && cargo test     # i test del filo
```

## La CI

[`.github/workflows/app.yml`](../../.github/workflows/app.yml), a ogni PR che tocca l'app, il client web o i pacchetti, lancia i test del lato Rust e costruisce il binario desktop su Linux.
