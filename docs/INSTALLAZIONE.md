# Installare una Casa ESTIA

Serve una macchina che resti accesa: un NAS, un mini-PC, un vecchio portatile con Linux, un server. Non servono dominio, certificati o porte aperte sul router.

Scegli **una** delle due strade. Se qualcosa non va, o vuoi fare tutto a mano, c'è la [guida dettagliata](INSTALLAZIONE_DETTAGLI.md).

## Su un server o un PC con Linux

```sh
curl -fsSL https://raw.githubusercontent.com/Paluello/ESTIA/main/install.sh | sh
```

Se manca Docker, te lo propone e lo installa. Alla fine stampa l'indirizzo a cui aprire la Casa.

## Su un NAS

1. Dal centro applicazioni installa Docker: si chiama Container Manager su Synology, Container Station su QNAP, Docker su UGREEN.
2. Crea un **progetto** (o «applicazione») e incolla [questo file](../infra/nas/docker-compose.yml). L'unica riga da guardare è `ESTIA_LINGUA`: `it` o `en`.
3. Avvialo.

Su Unraid c'è un [modello](../infra/nas/estia-unraid.xml) da caricare.

## Prima configurazione

1. Apri `http://nome-della-macchina.local:3000` da un telefono o un computer sulla stessa rete.
2. Scrivi il **codice di configurazione**: è in cima ai log del container. Sul server lo vedi con `docker logs estia | head -20`, sul NAS nella scheda Log.
3. Dai un nome alla Casa, decidi se accendere **EstiaNet** (serve all'app per trovare la Casa da fuori) e crea il tuo account.
4. **Trascrivi il codice del proprietario della Casa.** Compare una volta sola: senza quello e senza password la Casa non si riapre.

Senza browser, sul server: `estia configura`.

## Subito dopo

- **I backup.** Impostazioni → Backup: genera la coppia di chiavi, conserva la privata fuori da questa macchina, salva. Poi scarica un archivio e mettilo altrove.
- **Le persone.** Impostazioni → Inviti, oppure `estia invito`. Chi riceve l'invito chiede di entrare, e tu approvi.
- **Il disco.** Le foto sono in chiaro se il volume della macchina non è cifrato: [che cosa scegliere](INSTALLAZIONE_DETTAGLI.md#11-la-cifratura-del-disco-e-la-scelta-che-devi-fare-tu).

## Aggiornare

Prima controlla che un backup esista: il database va solo in avanti.

| Dove   | Come                                                                   |
| ------ | ---------------------------------------------------------------------- |
| Server | `estia aggiorna`                                                       |
| NAS    | Dal pannello: scarica la nuova immagine di ESTIA e riavvia il progetto |

I dati restano dove sono. Se sul NAS hai creato il container **a mano** e non da un progetto, leggi prima [come si aggiorna](INSTALLAZIONE_DETTAGLI.md#12-aggiornare).

## La porta

Ce n'è una sola da ricordare, la **3000**. In TCP serve al pannello, in UDP al collegamento diretto con le app e le altre Case. Se la 3000 è occupata, `install.sh` prende la prima libera e te lo dice.

Sul router non si apre niente. Se la Diagnostica dell'app dice sempre «relay» e vuoi più velocità, puoi inoltrare la sola porta **UDP**: [perché](ACCESSO_DA_FUORI.md#se-va-lento).

## Se qualcosa non va

- [Tabella dei problemi](INSTALLAZIONE_DETTAGLI.md#quando-qualcosa-non-va)
- [Ho perso la configurazione a un aggiornamento](INSTALLAZIONE_DETTAGLI.md#ho-perso-la-configurazione-a-un-aggiornamento)
- [Ripristinare un backup](INSTALLAZIONE_DETTAGLI.md#13-ripristinare)
