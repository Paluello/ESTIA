# ADR 0058 — La password si cambia

- Stato: accettato
- Data: 2026-12-22
- Decisore: il proprietario, su una scheda («Tutte e cinque»)
- Si appoggia a: [ADR 0040](0040-un-membro-ha-piu-di-un-dispositivo.md), [ADR 0054](0054-ho-gia-un-account.md)
- Precisa: [ADR 0009](0009-recupero-accesso-amministratore.md), nel nome del suo codice

## Contesto

Un membro non poteva cambiare la password, e se la dimenticava non c'era modo di dargliene un'altra. Solo chi amministra poteva reimpostare la propria, con il codice di ADR 0009. C'erano poi due codici diversi con lo stesso nome, «codice di recupero»: quello di ADR 0009 e quello delle chat di ADR 0054.

## Decisione

### 1. Da un dispositivo già dentro

«Cambia password» sta nelle Impostazioni dell'app e del sito (`POST /api/v1/account/password`). Serve la password attuale, con un'eccezione: **un dispositivo approvato di un membro può sceglierne una nuova senza scrivere quella vecchia**. È il caso di chi l'ha dimenticata ma ha il telefono in mano.

Il costo è dichiarato: chi prende un telefono sbloccato può cambiare la password di quell'account. Quel telefono però legge già le chat e può già approvare altri dispositivi, quindi non ottiene un accesso che non avesse. Chi amministra scrive sempre quella attuale, perché il suo account governa la Casa, e se la dimentica ha il suo codice.

### 2. Senza nessun dispositivo

Chi amministra dà una **password provvisoria**: da Persone nel pannello, o con `estia accessi password <nome>` (`POST /api/v1/admin/accounts/:id/password`). La genera la Casa, ha circa 80 bit, si vede una volta sola e nel registro resta solo che è stata data. Finché la persona non la cambia, app e sito glielo ricordano, perché la conosce anche qualcun altro.

La password di chi amministra non si dà così, nemmeno da un altro amministratore.

### 3. La password da sola non apre le chat

Niente cambia in ADR 0040 e 0054. Con la password provvisoria un dispositivo nuovo ha ancora bisogno del numero, del codice di recupero, o della riapertura. Quindi chi amministra non legge le chat di nessuno dando una password.

### 4. Che cosa si chiude

Quando la password cambia, in uno dei due modi, escono le sessioni che nessun dispositivo ha approvato, e gli accessi in attesa cadono: li teneva aperti la password vecchia. I dispositivi approvati restano dentro. La sessione da cui si cambia la password resta anche lei.

### 5. Due nomi per due codici

«Codice di recupero» è solo quello delle chat. Quello di ADR 0009 si chiama **codice del proprietario della Casa**. Cambiano le frasi, non il codice né le rotte.

### 6. Il codice di recupero si ricorda

L'app dice che cosa salva e quando è stato creato. Chi rimanda la creazione riceve la domanda dopo due settimane. A chi ce l'ha, l'app chiede «Hai ancora il codice di recupero?» quattro settimane dopo averlo creato, e poi ogni sei mesi. Le date stanno sul telefono, non sulla Casa. Il codice non si può rivedere, perché la Casa non lo conosce: chi non lo trova ne crea uno nuovo.

## Prove

`apps/core-api/src/account/account.test.ts` copre la password attuale, il dispositivo approvato, chi amministra, la provvisoria e le sessioni che escono. `apps/core-api/src/admin/cli-accessi.test.ts` prova il comando, `apps/web/src/components/CambiaPassword.test.tsx` il sito.
