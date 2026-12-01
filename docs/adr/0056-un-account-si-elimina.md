# ADR 0056 — Un account si elimina

- Stato: **Accepted**. Il proprietario l'ha chiesto il 2026-12-01: chi amministra deve poter eliminare un profilo (per esempio quelli di prova), e ognuno deve poter eliminare il proprio
- Data: 2026-12-01
- Proprietario: progetto ESTIA
- Dipende da: [ADR 0031](0031-cli-di-gestione-locale-estia.md), [ADR 0040](0040-un-membro-ha-piu-di-un-dispositivo.md), [ADR 0042](0042-come-mls-attraversa.md), [ADR 0043](0043-custodia-lato-mittente.md), [ADR 0054](0054-ho-gia-un-account.md)
- Non tocca: il protocollo fra le Case (nessuna operazione nuova), il formato dei gruppi MLS

## Contesto

Fino a oggi un account di ESTIA non si poteva eliminare in nessun modo: né dal pannello, né dal terminale, né dall'app. La colonna `users.deleted_at` esisteva dalla migrazione 2, ma nessuno la scriveva. Le schede degli store dicevano «l'account lo cancella l'amministratore», senza un comando per farlo, e Apple e Google chiedono che l'account si possa eliminare dall'app.

Un account non sta solo nella sua Casa. È membro di gruppi MLS che altre Case ordinano, ha foglie negli alberi di quei gruppi, ha scritto messaggi di cui la sua Casa è l'unica custode (ADR 0043), segue e viene seguito da persone di altre Case. Eliminarlo vuol dire decidere che cosa succede in ognuno di questi posti.

## Decisione

### 1. Chi può farlo

- **La persona stessa**, dalle Impostazioni di web, iPhone e Android: `POST /api/v1/account/elimina { password }`. La password si chiede di nuovo, come per la chiave dei backup: una sessione rubata non basta.
- **Chi amministra la Casa**, dal pannello (Impostazioni → Account della Casa) o dal terminale (`estia account`, `estia account elimina <nome>`): `GET /api/v1/admin/accounts` e `POST /api/v1/admin/accounts/:id/elimina { username }`. Il nome va riscritto per conferma, così un id incollato male non cancella la persona sbagliata. Il terminale passa dalle stesse rotte del pannello, con la stessa password, come vuole ADR 0031.
- **L'unico amministratore non si elimina** (`ultimo_amministratore`), né da sé né da un altro: la Casa resterebbe senza nessuno che la gestisce.

Le rotte sono `POST` e non `DELETE` con un corpo, perché non tutti i client del telefono mandano un corpo con `DELETE`.

### 2. Che cosa succede, in ordine

1. **Esce da ogni gruppo**, con la stessa operazione `esci` che farebbe da sé. Se il gruppo lo ordina un'altra Casa, glielo si chiede.
2. **I follow, nei due versi.** Chi seguiva: si manda l'unfollow, come dal pulsante. Chi lo seguiva: la riga si toglie, e in casa anche la metà di chi seguiva.
3. **Le parole si ritirano** (ADR 0043 §2): tutte le voci d'archivio di cui era autore si cancellano dalla sua Casa, che ne era l'unica custode. **Le immagini si cancellano**, file compresi.
4. **La riga in `users` se ne va**, in una transazione. Con lei, per `ON DELETE CASCADE`, vanno sessioni, chiavi dei dispositivi, key package, copia delle chiavi, post, commenti, mi piace, profilo, follow, sveglie, richieste di accesso. Il registro di chi amministra annota `account_eliminato` (o `account_eliminato_da_se`) con il nome.

I primi tre passi parlano con il resto del mondo e possono fallire a metà. Il quarto è quello che conta: dopo, l'account non può più entrare in nessun modo.

### 3. Il nome resta fermo 30 giorni, poi torna libero

Resta una sola riga, in `account_eliminati (user_id, username, eliminato_il, libero_dal)`, che della persona non dice niente tranne il nome. Per 30 giorni nessun account nuovo può prendere quel nome. Poi torna libero, come un numero di telefono che il gestore ridà a qualcun altro dopo un periodo di quarantena. Chi amministra può liberarlo prima (`estia account libera <nome>`, o «Libera ora» nel pannello), per esempio per un account di prova. Il proprietario ha scelto così il 2026-12-01, invece di tenere il nome per sempre.

L'attesa serve perché le altre Case riconoscono le persone per `nome@casa` (ADR 0042 §0). Se il nome tornasse libero subito, un account nuovo con lo stesso nome avrebbe nel registro chiavi che negli alberi dei gruppi non ci sono, mentre le foglie vecchie non sarebbero più riconosciute. È lo stesso segnale con cui il client propone «Fai rientrare» dopo una riapertura (ADR 0054 §4). In 30 giorni le Case collegate fanno in tempo a chiedere chi c'è nei gruppi (lo stesso tempo dopo cui ADR 0042 §3 considera persa una Casa che tace): a quel punto la persona vecchia è fra i `rimossi`, e il «Fai rientrare» non la propone più, perché riguarda solo chi è ancora membro. Resta un rischio dichiarato, che chi amministra si prende quando libera un nome prima: chi aveva una chat a due con la persona vecchia da un'altra Casa la ritrova con il nome nuovo, e vede cambiare il numero di sicurezza (ADR 0050).

Le conversazioni a due di questa Casa non si confondono mai: si legano all'id dell'account, non al nome, e quello nuovo ha un id nuovo. Lì la persona che se n'è andata compare come «nome (account eliminato)».

La stessa riga serve alle composizioni dei gruppi: chi è uscito va ancora nominato fra i `rimossi`, e senza la riga in `users` la Casa non saprebbe più dire come si chiamava.

### 4. In MLS

L'account esce dai gruppi come chiunque esca: la composizione lo dà fra i tolti, e **il primo dispositivo di chi resta toglie le sue foglie e fa ruotare la chiave** (`allinea`, la stessa strada di ADR 0042 §2). Non serve niente di nuovo nel client.

Le sue chiavi private non servono più a nessuno: le sessioni sono chiuse e le chiavi dei dispositivi sono cancellate, quindi un telefono che le avesse ancora in memoria non riceve più niente dalla Casa. Chi elimina da sé, in più, esce dall'app come con «Esci», e l'app cancella identità e stato dei gruppi.

Le conversazioni a due restano all'altra persona, con il nome di chi se n'è andato segnato come account eliminato, e senza le sue parole. Non si può più scrivere a quell'account: non ci sono chiavi d'ingresso da prendere.

### 5. In federazione

- **Gruppi ordinati da un'altra Casa.** Se risponde, l'uscita è immediata. Se è spenta, l'account sparisce lo stesso e chi l'ha eliminato lo sa («N gruppi di altre Case non hanno risposto»). Quella Casa continua a vederlo fra i membri finché non chiede chi c'è. Il registro della sua Casa per lui non ha più chiavi, quindi nessun client lo fa rientrare, e senza chiavi non legge niente. È lo stesso costo dichiarato di ADR 0042 §3 per una Casa che non risponde, ed è il motivo per cui non si aspetta: una Casa spenta per mesi non deve tenere in vita un account che il suo proprietario ha chiuso.
- **I segnaposto altrove.** Le altre Case tengono solo segnaposto delle sue parole (ADR 0043). Alla prossima riconciliazione la finestra di `segnaposto-da` non li elenca più, e chi riceve li cancella. È il ritiro come già funziona, solo per tutte le voci insieme.
- **Chi lo seguiva da un'altra Casa** lo scopre alla prossima visita: la bacheca non c'è più. Chi accetta un follow non spedisce niente a nessuno (ADR 0022), e non si comincia ora.
- **Nessuna operazione nuova sul filo.** Tutto passa da operazioni che esistono già: `cambia-membri`, `composizione`, `segnaposto-da`, l'unfollow.

## Conseguenze

- Le schede degli store e la privacy policy possono dire che l'account si elimina dall'app.
- Un account eliminato non si recupera, nemmeno da chi amministra. Un backup fatto prima lo contiene ancora: ripristinarlo lo riporta, come riporta tutto il resto di quel giorno.
- Il nome di un account eliminato torna libero dopo 30 giorni, o subito se chi amministra lo libera.
- Il ritiro delle parole vale anche per i messaggi che altri hanno già letto: chi resta nel gruppo vede le sue righe sparire, come per un ritiro fatto a mano.
