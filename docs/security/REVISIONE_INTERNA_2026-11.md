# Revisione di sicurezza interna, novembre 2026

Data: 2026-11-27. Versione: `main` a quella data. Chi l'ha fatta: il manutentore con Claude, in quattro aree separate.

**Questa non è un audit indipendente.** L'ha fatta chi ha scritto il codice. Serve a togliere prima del lancio quello che si trova guardando con attenzione. Non garantisce che non resti altro. Un audit esterno è previsto **dopo** il lancio, ed è detto anche in [`SECURITY.md`](../../SECURITY.md).

## Come è stata fatta

Quattro letture indipendenti, ognuna con un perimetro e senza conoscere le conclusioni delle altre:

1. **Identità e dispositivi**: registrazione, sessioni, approvazione dei dispositivi, recupero, ammissione.
2. **Federazione**: protocollo `estia/1`, permessi per livello di rapporto, budget, MLS fra Case.
3. **Media, backup e operazioni**: decodifica delle immagini, backup e ripristino, `install.sh`, `bin/estia`, workflow di rilascio.
4. **Client web**: XSS, CSP, gestione del materiale MLS nel browser, archivio delle conversazioni.

Ogni rilievo «alto» è stato riprodotto prima di correggerlo. Ogni correzione ha un test che fallisce sul codice di prima.

## Corretti

| Gravità | Area        | Che cosa                                                                                                                        | Correzione                                       |
| ------- | ----------- | ------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------ |
| Alta    | Media       | Un JPEG costruito apposta superava il limite di pixel: un file da 60 KB bloccava l'event loop per secondi e occupava diversi GB | [#14](https://github.com/Paluello/ESTIA/pull/14) |
| Alta    | Federazione | La prova dei profili pubblici veniva accettata da qualunque Casa, anche mai collegata: lettura, cuori e commenti a nome d'altri | [#21](https://github.com/Paluello/ESTIA/pull/21) |
| Media   | Operazioni  | `estia ripristino-backup` cancellava i dati, backup compresi, prima di validare l'archivio                                      | [#19](https://github.com/Paluello/ESTIA/pull/19) |
| Media   | Operazioni  | `estia aggiorna` e il rilancio di `install.sh` perdevano porta locale, impostazioni dei backup, montaggi e limiti               | [#17](https://github.com/Paluello/ESTIA/pull/17) |
| Media   | Backup      | Una sessione da amministratore bastava a cambiare la chiave dei backup e a portarsi via il database                             | [#38](https://github.com/Paluello/ESTIA/pull/38) |
| Media   | Federazione | La chat MLS fra Case non era collegata nell'app, e alcune verifiche sugli epoch e sulle quote mancavano                         | [#20](https://github.com/Paluello/ESTIA/pull/20) |
| Bassa   | Media       | Le foto restavano un anno nella cache del browser                                                                               | [#14](https://github.com/Paluello/ESTIA/pull/14) |
| Bassa   | Federazione | Una foto si serviva anche se il suo post era solo per la Casa o nascosto                                                        | [#40](https://github.com/Paluello/ESTIA/pull/40) |
| Media   | Federazione | Una Casa sconosciuta poteva accumulare follow in attesa senza limite, e i budget non venivano mai ripuliti                      | [#41](https://github.com/Paluello/ESTIA/pull/41) |
| Media   | Federazione | Chi entrava non aveva tetti: connessioni per chiave, stream per connessione e tempo di lettura                                  | [#42](https://github.com/Paluello/ESTIA/pull/42) |
| Media   | Web         | Il materiale MLS del browser non era legato alla persona e alla Casa che l'avevano creato                                       | [#43](https://github.com/Paluello/ESTIA/pull/43) |
| Bassa   | Feed        | Il testo di un commento pubblico si leggeva per id senza sessione                                                               | [#43](https://github.com/Paluello/ESTIA/pull/43) |
| Bassa   | Federazione | Allo scadere del tempo una richiesta in uscita lasciava aperta la connessione                                                   | [#44](https://github.com/Paluello/ESTIA/pull/44) |
| Bassa   | Media       | Più caricamenti inviati insieme superavano la quota di spazio                                                                   | [#45](https://github.com/Paluello/ESTIA/pull/45) |
| Bassa   | Profili     | Nella ricerca dei membri `_` e `%` valevano «qualunque carattere»                                                               | [#45](https://github.com/Paluello/ESTIA/pull/45) |
| Bassa   | Federazione | La prova di rete accettava connessioni senza tetto né tempo massimo, anche da chi non è collegato                               | [#46](https://github.com/Paluello/ESTIA/pull/46) |
| Bassa   | Identità    | Un solo invito poteva tenere in attesa quante richieste voleva, e con loro i nomi utente                                        | [#47](https://github.com/Paluello/ESTIA/pull/47) |
| Bassa   | Backup      | Un archivio non diceva da quale istanza veniva: uno cifrato da altri con la chiave pubblica sostituiva l'istanza                | [#50](https://github.com/Paluello/ESTIA/pull/50) |
| Bassa   | Web         | La frase segreta della copia delle chiavi MLS poteva essere di 8 caratteri, e la copia si scarica con la sola password          | [#65](https://github.com/Paluello/ESTIA/pull/65) |
| Bassa   | Messaggi    | Un membro poteva tenere aperte migliaia di attese delle novità, ognuna con i suoi controlli a ogni suono                        | [#66](https://github.com/Paluello/ESTIA/pull/66) |
| Bassa   | Dispositivi | Le domande con un codice d'invito inventato consumavano il tetto dell'ingresso dall'app                                         | [#66](https://github.com/Paluello/ESTIA/pull/66) |
| Alta    | Federazione | `chiavi` dava un KeyPackage a qualunque Casa non bloccata: elenco dei membri e scorta bruciata                                  | [#67](https://github.com/Paluello/ESTIA/pull/67) |
| Bassa   | Operazioni  | Il ripristino da root seguiva link già presenti e aveva tutte le capability                                                     | [#19](https://github.com/Paluello/ESTIA/pull/19) |
| Bassa   | CI          | I workflow di verifica non limitavano i permessi del token                                                                      | [#14](https://github.com/Paluello/ESTIA/pull/14) |

## Chiusi dopo la prima stesura

I tre punti che questa sezione lasciava aperti sono chiusi. Ricontrollati sul codice il 2026-11-29.

- **Approvazione dei dispositivi.** Il primo dispositivo è quello di chi non ne ha mai avuto uno approvato, non di chi non ne ha uno attivo; una chiave già vista rientra solo con la prova di possesso; chi aspetta il sì non rientra in una conversazione da sé. La scelta sul logout l'ha fatta il proprietario con [ADR 0054](../adr/0054-ho-gia-un-account.md): la password da sola non fa vedere niente. [#22](https://github.com/Paluello/ESTIA/pull/22), [#68](https://github.com/Paluello/ESTIA/pull/68).
- **Provenienza dei messaggi nell'archivio.** Ogni voce lega mittente, id e data nei dati autenticati di AES-GCM: una Casa che li cambia la rende illeggibile. Il precondizionale di [ADR 0043](../adr/0043-custodia-lato-mittente.md) è soddisfatto. [#26](https://github.com/Paluello/ESTIA/pull/26).
- **Campi senza limite di lunghezza.** Gli ultimi otto campi delle richieste hanno un tetto: token di configurazione, id del commento a cui si risponde, destinatario di una conversazione, data di una voce d'archivio, destinatario di un handshake, punto di lettura. Un test guarda ogni schema di richiesta dei contratti, e fallisce se un campo nuovo arriva senza tetto.

E due cose trovate dopo:

- Dopo un sì o una revoca dal web, la foglia di quel dispositivo entra o esce subito da ogni chat del browser, non alla prossima lettura di ciascuna. Le app lo facevano già.
- Due dispositivi della stessa persona che creano la stessa chat insieme non danno più errore: il secondo entra nel gruppo del primo. Un'uscita le cui chiavi non si cancellano si dice, e si riprova a ogni avvio.

## Che cosa è risultato a posto

Sono stati controllati senza trovare niente:

- token di sessione e loro revoca;
- Argon2id con utente fittizio;
- SQL parametrizzato ovunque;
- schemi con `additionalProperties: false`;
- nessun SSRF dal proxy delle immagini remote;
- filtro delle voci tar e permessi dei file di backup;
- log senza credenziali;
- CSP stretta e nessun punto di iniezione HTML nel client;
- workflow senza `pull_request_target`;
- Dockerfile e Compose con utente non root, filesystem in sola lettura e nessuna capability.

E una scelta presa: `chiavi-di-firma` risponde anche alle Case non collegate. È la chiave pubblica di firma dei dispositivi, un dato pubblico che serve alle Case dei membri di un gruppo per validarsi a vicenda. Il proprietario ha deciso il 2026-11-29 di lasciarlo così.
