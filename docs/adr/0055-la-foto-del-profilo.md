# ADR 0055 — La foto del profilo

- Stato: **Accepted**. Il proprietario l'ha chiesta il 2026-11-29 fra le voci di chiusura tecnica («avatar senza campo»)
- Data: 2026-11-30
- Proprietario: progetto ESTIA
- Dipende da: [ADR 0011](0011-immagini-in-webassembly.md), [ADR 0012](0012-immagini-autenticate-non-indovinabili.md), [ADR 0018](0018-federazione-fra-istanze-estia.md)
- Non tocca: il protocollo fra le Case, i post e le loro immagini, le conversazioni

## Contesto

Ogni interfaccia di ESTIA aveva già il posto per la faccia di una persona, ma mostrava solo le iniziali su un fondo colorato: nello schema e nelle API una foto del profilo non c'era.

## Decisione

### 1. È un'immagine come le altre

La foto si carica con la stessa rotta delle immagini dei post (`POST /api/v1/media`). Passa quindi per gli stessi controlli: tipo letto dai byte, limiti di byte e di pixel, quota, decodifica, metadati tolti. Poi `PUT /api/v1/profile/avatar { mediaId }` la mette come foto del profilo.

La Casa accetta solo un'immagine di chi chiama, ancora non usata. Quella messa come foto resta segnata come usata (`attached_at`), e per questo:

- la raccolta degli orfani non la tocca;
- non si può attaccare a un post;
- una foto già in un post non diventa la foto del profilo.

`users.avatar_id` la nomina (migrazione 41).

Il client la ritaglia prima di caricarla: il quadrato centrale, al più 512 punti. Lo fanno il web, l'iPhone e Android. È una comodità, non un controllo, come la compressione dell'ADR 0011.

### 2. Cambiarla dimentica quella di prima

Quando la foto cambia, e quando si toglie (`DELETE /api/v1/profile/avatar`), quella di prima si dimentica con i suoi file. Niente altro la nomina, e tenerla consumerebbe la quota senza che nessuno la possa raggiungere.

### 3. Si legge con la sessione

`avatarId` compare dove compare la persona:

- chi sei (`/auth/me`);
- l'autore di post e commenti;
- il proprio profilo e quello di una persona della Casa;
- la ricerca in casa;
- le persone della Casa;
- i membri di una conversazione.

I byte si leggono come ogni altra immagine, da `/api/v1/media/:id/thumb` sotto la sessione (ADR 0012). Fino a quando non arrivano, si vedono le iniziali, e restano anche se la foto non arriva.

### 4. Per ora non esce di casa

La foto non attraversa le Case. Chi guarda da un'altra Casa vede le iniziali, come prima. Farla viaggiare chiede una decisione propria: a chi la si mostra, con quale presenza (ADR 0018) e attraverso quale proxy. Per questo resta fuori da qui.

## Prove

- `apps/core-api/src/media/media.test.ts`, «la foto del profilo (ADR 0055)»:
  - la foto compare in chi sei, nei post e nel profilo;
  - si mette solo con un'immagine propria e libera;
  - cambiarla o toglierla libera i file;
  - la raccolta degli orfani non la prende.
