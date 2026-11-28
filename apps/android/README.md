# App Android

L'app Android di ESTIA in Jetpack Compose e Material 3 ([ADR 0051](../../docs/adr/0051-le-app-del-telefono-sono-native.md)), sopra il nucleo Rust di [`apps/nucleo`](../nucleo), che vede attraverso i legami Kotlin di UniFFI.

Fa l'ingresso nella Casa con il codice del QR, i messaggi e la parte sociale. In basso cinque voci: Home, Messaggi, Scrivi al centro (apre il foglio per un post nuovo, non è una scheda), Cerca e Profilo. La bacheca, la ricerca e i post del profilo seguono la lente **Casa** o **Rete** (come `modo.ts` del web): dentro questa Casa, o fuori verso chi segui sulle altre Case, chieste una per una e mostrate man mano che rispondono.

La parte sociale sta in `schermate/sociale/`: i post con le fotografie (scendono dal filo come ogni richiesta, `Immagini.kt`, e restano solo in memoria finché si è dentro), il cuore subito sullo schermo, i commenti in un foglio dal basso, il visore a schermo intero con lo zoom; scrivere con fino a quattro foto, ridotte e ricompresse prima di salire; la ricerca delle persone; il profilo con i follow, «Modifica profilo» (nome, biografia, privato o pubblico in Casa e in Rete, dentro o fuori da EstiaNet) e, dall'ingranaggio, le impostazioni con i dispositivi e l'uscita.

I messaggi (`schermate/Messaggi.kt` e `schermate/chat/`) seguono i gesti delle chat che si usano già: l'elenco con avatar, ultima riga, ora, non letti e spunta del proprio ultimo messaggio, con la ricerca; la conversazione dal basso, con le nuvolette raggruppate per chi scrive, i giorni, la riga dei non letti, la risposta trascinando la nuvoletta o dal tocco lungo, il tasto per tornare in fondo. Un messaggio compare subito con l'orologio, poi una spunta quando la Casa l'ha preso e due quando l'ha letto qualcuno della stessa Casa; se non parte resta lì, da riprovare o scartare. Le novità non si chiedono a orologio: `Ascolto.kt` tiene un'attesa lunga sola (`novita` del nucleo) finché l'app è in primo piano, e le schermate rileggono soltanto ciò che è cambiato.

Dalle impostazioni (l'ingranaggio sul proprio profilo) si aprono i propri dispositivi ([ADR 0040](../../docs/adr/0040-un-membro-ha-piu-di-un-dispositivo.md), `schermate/Dispositivi.kt`): chi ha il sì, chi lo aspetta con il codice da confrontare, chi è stato revocato; il sì, il no e la revoca con conferma. Finché il telefono aspetta il sì, i messaggi mostrano il suo codice al posto dell'elenco.

## Che cosa c'è

- `app/src/main/java/org/estia/app/`
  - `Casa.kt`: lo stato dell'app e le richieste alla Casa, sul filo `estia/dispositivo/1` (qualunque metodo, corpo JSON, byte grezzi e caricamento delle immagini).
  - `Api.kt` e `Modelli.kt`: le rotte sociali dell'API dei membri e le loro forme, come `apps/web/src/api.ts` e `packages/contracts`.
  - `Immagini.kt`: le immagini dei post in memoria, decodificate alla misura dello schermo, e la preparazione delle foto da caricare.
  - `Ascolto.kt`: l'attesa lunga delle novità delle conversazioni e la posta in uscita.
  - `Cassaforte.kt`: il `Deposito` del nucleo. È una chiave AES nell'Android Keystore e i file sigillati in `noBackupFilesDir`.
  - `Frasi.kt`: le frasi di `packages/lingue`, con le stesse regole del web.
  - `aspetto/Tema.kt`: i colori ocra dello studio e i caratteri Besley e Atkinson Hyperlegible Next (OFL 1.1, licenze in `assets/licenze`).
  - `schermate/`: le schermate dell'ingresso, della bacheca, delle impostazioni e di dentro la Casa; `schermate/sociale/` i post, i commenti, scrivere, la ricerca e i profili.
- `scripts/prepara.sh` compila il nucleo per arm64 con l'NDK. Genera i legami Kotlin e copia le frasi. Nulla di ciò che produce va in git.
- `scripts/controlla-frasi.mjs` fallisce se l'app chiede una frase che la tabella non ha.

## Come si prova

Servono l'SDK di Android con l'NDK, Rust, Java 17 e Gradle 8.14:

```sh
cd apps/android
./scripts/prepara.sh --debug
gradle installDebug   # con un telefono collegato, o l'emulatore arm64
```

In CI il flusso `android` costruisce l'APK firmato. Su main lo aggiunge alla pre-release `app-anteprima` come `estia-android-nativa.apk`.
