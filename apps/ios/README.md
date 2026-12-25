# ESTIA per iPhone

L'app iPhone in SwiftUI ([ADR 0051](../../docs/adr/0051-le-app-del-telefono-sono-native.md)). Si appoggia al nucleo Rust di [`apps/nucleo`](../nucleo/README.md) per il collegamento con la Casa e per MLS. Barre, schede e fogli sono quelli di sistema, quindi su iOS 26 sono Liquid Glass senza imitazioni.

Collega il telefono alla Casa con il codice del QR, inquadrato dalla fotocamera (`estia://ingresso`) o incollato. L'ingresso va un passo alla volta (`Schermate/Ingresso.swift`): «Ho un invito» chiede nome, password e due righe di presentazione, «Ho già un account» chiede il QR della Casa e poi le credenziali; `Schermate/Attesa.swift` tiene l'attesa della Casa e il numero da toccare. Dentro, la barra ha solo icone: **Home**, **Messaggi**, **+**, **Notifiche** e **Profilo**. Il + sta al centro, scrive un post da qualunque scheda, ed è giallo in Casa e ardesia in Rete (`Schermate/Dentro.swift`). Una conversazione nuova comincia dalla matita in cima ai Messaggi. In cima alla bacheca c'è l'interruttore **Casa / Rete**; la prima riga sotto porta alla pagina della Casa, o alle Case vicine.

La parte sociale sta in `Schermate/Sociale/` ed è quella del web, rotta per rotta:

- la bacheca con la lente **Casa / Rete** in alto (`feed=locale` o `feed=seguiti`, con le altre case che rispondono ciascuna per conto suo e, se non rispondono, si dicono per nome); i post nella forma di Threads (`Filo.swift` ha le misure): avatar nella sua colonna, nome, ora, testo e foto a destra, una foto alle sue proporzioni e più d'una in una striscia che scorre fino ai bordi; un tocco ovunque apre il post, sulla foto la apre a tutto schermo con lo zoom, sul fumetto apre il post con la tastiera pronta; cuore subito e corretto dopo, uguale in ogni pagina che mostra quel post (`NovitaPost`), pagine successive scorrendo;
- il post aperto (`PaginaPost.swift`): il post a tutta larghezza, le risposte in evidenza o più recenti, sotto ognuna le prime due che le rispondono, legate da una linea; toccando una risposta la pagina si apre su di lei, con sopra ciò a cui risponde;
- il compositore: testo, fino a quattro foto dalla libreria (rimpicciolite a 1600 e ricodificate in JPEG senza metadati, come fa il web per ADR 0011), descrizione di ogni foto, e a chi va detto per esteso;
- la ricerca delle persone in Casa o nelle istanze collegate, con il pulsante per seguire;
- il profilo sociale, il proprio con «Modifica profilo» (nome e biografia) e «Chi ti trova, chi ti segue» (privato o pubblico, dentro o fuori da EstiaNet, richieste e seguiti); i post, o le sole foto in una griglia di tre colonne.

Le immagini passano dal filo come ogni altra richiesta (`/api/v1/media/…`, ADR 0012): si rimpiccioliscono alla misura in cui si mostrano e restano in memoria finché si è dentro, mai sul disco (`App/Immagini.swift`).

Dall'ingranaggio del Profilo si aprono le impostazioni e i propri dispositivi ([ADR 0040](../../docs/adr/0040-un-membro-ha-piu-di-un-dispositivo.md), `Schermate/Dispositivi.swift`): chi ha il sì, chi lo aspetta con il codice da confrontare, chi è stato revocato; il sì, il no e la revoca con conferma. Finché questo iPhone aspetta il sì, i messaggi mostrano il suo codice al posto dell'elenco.

I messaggi (`Schermate/Chat/`) arrivano con un'attesa lunga sola per tutta l'app (`App/Ascolto.swift`, `novita` del nucleo), accesa solo in primo piano: la conversazione aperta fa un giro appena la Casa dice che è cambiata, l'elenco si rilegge e fa i giri delle altre in sottofondo, e ogni minuto si rilegge tutto comunque. Ciò che si scrive compare subito con l'orologio, poi una spunta quando è nell'archivio della propria casa, due quando l'ha letto qualcuno della stessa casa (il cursore di lettura non attraversa le case); se non parte resta lì con il punto esclamativo, da riprovare o scartare.

| Cartella           | Che cosa c'è                                                                                                                                  |
| ------------------ | --------------------------------------------------------------------------------------------------------------------------------------------- |
| `Estia/App`        | L'avvio e lo stato: se il telefono è entrato in una Casa, e il collegamento con cui le parla                                                  |
| `Estia/Cassaforte` | Il `Deposito` del nucleo: una chiave nel Keychain (`ThisDeviceOnly`), file sigillati ed esclusi dal backup                                    |
| `Estia/Lingue`     | Le frasi di `packages/lingue`, con le stesse regole del web                                                                                   |
| `Estia/Aspetto`    | Colori, caratteri (Atkinson Hyperlegible Next ovunque, Besley solo sulla targa della Casa; OFL 1.1) e i segni: bollino, piastrella, pavimento |
| `Estia/Schermate`  | Ingresso, bacheca, profilo, messaggi (`Chat/`), la parte sociale (`Sociale/`)                                                                 |

## Come si apre sul Mac

Servono Xcode, Rust (`rustup`) e Node. La prima volta:

```sh
cd apps/ios
./scripts/prepara.sh --debug   # nucleo per iPhone e simulatore, frasi, progetto Xcode
./scripts/simulatore.sh        # costruisce e apre l'app nel simulatore
```

Per guardare le schermate senza una Casa, dopo `simulatore.sh --solo-build` c'è `./scripts/anteprime.sh`: apre l'app con la Casa finta di `Estia/App/Demo.swift` (solo nelle build di prova) e mette una foto per schermata in `build/anteprime`. In CI le stesse foto sono l'allegato `estia-ios-anteprime`.

`prepara.sh` installa XcodeGen con Homebrew se manca. Il progetto `Estia.xcodeproj` si genera da `project.yml` e non sta in git; va rigenerato con `prepara.sh` quando si aggiungono file.

Se il repository sta su un disco esterno (exFAT), vale quello che dice [`apps/app/README.md`](../app/README.md) sui file `._`: la build va tenuta sul disco interno.

## Su un iPhone vero

Il modo più semplice, anche senza Mac, è il file `estia-iphone.ipa` della release «iphone» installato con Sideloadly: lo spiega il [README](../../README.md#scarica-le-app). Chi ha il Mac con il repository può installarla da Xcode:

1. `./scripts/prepara.sh` (come sopra), poi apri `Estia.xcodeproj` in Xcode.
2. In Xcode → Settings → Accounts aggiungi il tuo Apple ID; nel target **Estia** → Signing & Capabilities scegli quel team.
3. Collega l'iPhone (via cavo, o in Wi-Fi sulla stessa rete dopo il primo collegamento), sceglilo in alto come destinazione e premi Run.
4. La prima volta, sull'iPhone: Impostazioni → Generali → VPN e gestione dispositivi → fidati dello sviluppatore; e attiva la Modalità sviluppatore se iOS la chiede.

Con un Apple ID gratuito l'installazione vale 7 giorni: poi l'app non si apre più e va rifatto il passo 3.

## Regole

- Nessuna frase scritta nel codice: `Frasi.t("chiave")`, e `scripts/controlla-frasi.mjs` fallisce in CI se una chiave non è nella tabella.
- Nessuna chiave nell'interfaccia: l'app chiede al nucleo, e il nucleo non esporta segreti.
