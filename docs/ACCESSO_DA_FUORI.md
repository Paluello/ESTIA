# Accedere da fuori casa

Da fuori casa si entra **con l'app**, sul telefono o sul PC. Non serve altro: niente dominio, niente certificati, niente porte aperte sul router, niente VPN ([ADR 0044](adr/0044-il-dispositivo-e-l-app.md)).

## Come si fa

1. Chi amministra tiene **EstiaNet acceso**. Lo chiede la prima configurazione; dopo, sta in Altre Case, nel pannello.
2. Dal pannello, in Impostazioni → Dispositivi, premi **Aggiungi un dispositivo**: compare un QR.
3. Dall'app lo inquadri. Da quel momento l'app trova la Casa da sola, in casa e fuori.

Il browser continua a funzionare sulla rete di casa. Da fuori, no: è una scelta, perché così la Casa non ha una porta su Internet.

## Che strada fa

L'app e la Casa si cercano per **chiave pubblica**, con [iroh](https://iroh.computer). Se ci riescono si parlano in diretto; se i due router non lo permettono, i pacchetti passano da un **relay**, già cifrati. Lo sceglie iroh, e la Diagnostica dell'app dice quale delle due strade sta usando.

| Chi                        | Che cosa vede                                                             | Che cosa non vede                 |
| -------------------------- | ------------------------------------------------------------------------- | --------------------------------- |
| I server di scoperta di n0 | Le chiavi pubbliche e dove si trovano adesso                              | I contenuti, i nomi delle persone |
| Il relay, quando serve     | Le chiavi pubbliche, gli indirizzi IP, chi parla con chi, quando e quanto | I contenuti: passano cifrati      |

I relay di n0 sono un terzo dichiarato e sostituibile ([ADR 0018](adr/0018-federazione-fra-istanze-estia.md)): una comunità può ospitarne uno suo, con [`NODO_PUBBLICO.md`](NODO_PUBBLICO.md).

## Se va lento

Il diretto è più veloce del relay. Con `install.sh` la porta UDP della Casa è già pubblicata da Docker, con lo stesso numero di quella del pannello. Se la Diagnostica dice sempre «relay», si può aprire quella porta **UDP** sul router, verso la macchina della Casa: è facoltativo, e non apre il pannello.

> Fino al 2026-12-22 questa pagina descriveva Tailscale, il ripiego usato prima che esistessero le app. Il testo resta nella [storia del repository](https://github.com/Paluello/ESTIA/blob/aaa69ed5e638c216ab15091a7a0082d5709f10e5/docs/ACCESSO_DA_FUORI.md).
