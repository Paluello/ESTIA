# ADR 0054 — «Ho già un account»: la password apre l'account, il secondo fattore apre le chat

- Stato: **Accepted**. Il proprietario ha approvato lo studio («Entrare da un nuovo dispositivo», con mockup) e ha scelto sulle quattro schede il 2026-11-29
- Data: 2026-11-29
- Proprietario: progetto ESTIA
- Dipende da: [ADR 0040](0040-un-membro-ha-piu-di-un-dispositivo.md), [ADR 0044](0044-il-dispositivo-e-l-app.md) §5, [ADR 0037](0037-la-cronologia-e-un-archivio-non-una-chiave.md), [ADR 0050](0050-il-numero-di-sicurezza.md)
- Modifica: [ADR 0040](0040-un-membro-ha-piu-di-un-dispositivo.md) nel gesto, non nella regola. Il sì lo dice ancora un dispositivo che si possiede; ora si parte dal dispositivo nuovo. La «frase segreta» della via di riserva diventa il codice di recupero di §3
- Dal 22 dicembre 2026 vale anche per il QR da un dispositivo già dentro («Aggiungi un dispositivo», ADR 0044 §5): vedi §7
- Non tocca: il primo ingresso con un invito (PR #55, #56), il codice di recupero dell'amministratore (ADR 0009), che è un'altra cosa

## Contesto

Chi installa ESTIA su un telefono nuovo, o un genitore che vuole usarla anche sul tablet, un account ce l'ha già. Oggi per entrare deve prendere il telefono vecchio e aprire «Aggiungi un dispositivo». Senza telefono vecchio non entra. Il proprietario ha chiesto la strada che ogni app ha: la Casa, poi nome e password.

Il limite è quello che ADR 0040 ha già scritto. Se basta la password, chi la conosce si aggiunge a tutte le tue conversazioni: è la strada C, rifiutata apposta. Lo stesso vale per chi ospita la Casa, che una password la può cambiare.

## Decisione

**La password dice di chi è il dispositivo nuovo, non lo fa entrare.** Con la sola password la chiave di rete del dispositivo non apre niente, nemmeno la bacheca (scelta 1 del proprietario). Entra quando arriva uno di questi tre sì.

### 1. Il numero, da un dispositivo che hai già

Il dispositivo nuovo manda nome e password su `estia/ingresso/1`. La Casa crea un accesso in attesa, che dura dieci minuti, con un numero da 10 a 99. Il dispositivo nuovo mostra il numero. I dispositivi già approvati vedono «Nuovo accesso al tuo account» con tre numeri, e quello che tocca il numero giusto fa entrare il nuovo.

Si sceglie il numero invece di premere «sì». Così chi ha la password non strappa una conferma mandando richieste finché qualcuno, per farle smettere, accetta. Un numero sbagliato chiude la domanda, quindi chi tira a indovinare ha una possibilità su tre, una volta sola. «Non sono io» la chiude anche lui.

Se la chiave che bussa apriva ancora una sessione di prima (chi esce dall'app tiene la chiave di rete), quella sessione si chiude: anche lei aspetta il sì.

Solo un dispositivo approvato vede e conferma gli accessi: un dispositivo che aspetta ancora il sì non fa entrare nessuno.

### 2. Il dispositivo confermato entra già approvato

La sessione che nasce dal sì è **preapprovata**: la prima chiave di firma che registra entra nel registro senza un secondo sì. Il sì di ADR 0040 l'ha già detto il numero.

### 3. Il codice di recupero, per chi non ha più nessun dispositivo

Ha 24 caratteri da un alfabeto di 32, senza I, O, 0 e 1, quindi 120 bit, in sei gruppi da quattro (scelta 2). Sul dispositivo diventa una chiave Ed25519 (HKDF-SHA256). **Alla Casa va solo la metà pubblica**, e il codice non lascia mai il telefono. Chi rientra firma `ESTIA-recupero-v1\n<chiave di rete>\n<username>` e manda la firma insieme alla password. Con firma e password giuste entra subito, già approvato.

Il codice è lungo apposta. La metà pubblica sta sul NAS, e con un PIN corto chi ospita la Casa troverebbe il codice provando. Signal usa un PIN perché lo protegge con un server sicuro altrove, che ESTIA non ha.

Il codice si propone dopo il primo ingresso e si può rimandare (scelta 3). Il promemoria resta in Impostazioni → Dispositivi, e c'è anche nell'avviso su «Esci» quando quello è l'unico dispositivo. La disinstallazione l'app non la vede, quindi «Esci» è l'ultimo momento in cui si può dire. Quando l'app lo richiede dopo il primo ingresso lo dice [ADR 0058](0058-la-password-si-cambia.md) §6.

### 4. Senza niente: chi amministra riapre l'account

Chi non ha dispositivi né codice bussa con la password, e chi amministra vede la richiesta nel pannello (Persone → «Accessi da riaprire») o dal terminale (`estia accessi`). Riaprire l'account toglie **tutti** i dispositivi di prima e chiude tutte le sessioni. Il nuovo dispositivo entra con una chiave nuova, e le chat ripartono da capo (scelta 4). Chi scrive a quella persona vede il numero di sicurezza cambiare (ADR 0050).

**Anche senza uscire (22 dicembre 2026).** Un'app già dentro la Casa che aspetta il sì compare nello stesso elenco, perché chi ha cancellato l'app di prima non ha più nessuno che lo dica. Riaprire l'account da lì ha lo stesso effetto: escono tutti gli altri dispositivi e le altre sessioni, la riapertura si ricorda, e quell'app resta e viene approvata. L'ha chiesto il proprietario, che da amministratore non deve restare bloccato.

**I contatti riaccolgono.** Nelle conversazioni in cui la persona c'era già prima della riapertura, il dispositivo nuovo non rientra da sé. La sua Casa ricorda la riapertura (tabella `riaperture`) e non gli dà il punto di rientro di quelle chat, quindi il dispositivo resta in attesa di un invito. Gli altri vedono «X ha un dispositivo nuovo e non legge più questa chat» con il pulsante «Fai rientrare». Il client lo capisce da sé: X ha nell'albero solo foglie che il suo registro non riconosce più, e nel registro chiavi che nell'albero non ci sono. Chi preme il pulsante fa entrare la chiave nuova con un invito, e quella vecchia esce nello stesso commit. Senza questo, il dispositivo nuovo rientrava dal punto di rientro, e il primo contatto che applicava il commit gli riavvolgeva anche la cronologia. Così chi convince l'amministratore a riaprire un account non legge niente finché un contatto non lo fa rientrare.

Questo vale contro chi inganna l'amministratore, non contro un amministratore che mente: la Casa custodisce il registro, e chi la controlla può aggiungere una chiave senza passare dalla riapertura. Contro di lui resta il numero di sicurezza.

### 5. Il primo dispositivo

Un account che non ha mai avuto un dispositivo approvato, per esempio uno creato dal pannello e mai usato, entra con la sola password. È la regola del primo dispositivo di ADR 0040: non c'è niente da proteggere, e nessuno a cui chiedere.

### 6. La Casa da un QR

La Casa si riconosce dalla sua chiave, che è troppo lunga da scrivere. C'è un QR della Casa senza codice, `estia://casa?casa=…[&ticket=…]`, mostrato in Impostazioni → Dispositivi di ogni membro (`GET /api/v1/dispositivi/casa`) e dal terminale con `estia casa`. Per «Ho già un account» vale anche un QR d'invito o d'ingresso, perché portano la stessa chiave.

### 7. Mai a metà (22 dicembre 2026)

Fino a qui il QR «Aggiungi un dispositivo» faceva entrare subito nella Casa, e le chat aspettavano un secondo sì. Il risultato era un telefono dentro ma muto, che nessuno capiva: «una volta che sono entrato nel dispositivo, che altro dovrei fare?». Il proprietario ha scelto su una scheda «QR più il numero da toccare».

**Dopo il QR si resta fuori.** Il codice dice di chi è il dispositivo, come la password, e come la password non basta: si emette anche da un browser che nessuno ha approvato. L'app mostra il numero di §1, e quando lo si tocca entra con le chat. Il primo dispositivo di un account entra subito, come in §5.

**Il browser è diverso, e resta dentro.** Con la password si apre il pannello, perché è da lì che chi amministra riapre un account, anche il proprio. Le chat no: al loro posto c'è «Sblocca le chat», che mostra il numero da toccare. È lo stesso pulsante di un'app entrata col QR prima di questa regola. Nell'app offre anche il codice di recupero, e a chi non ha più niente dice di chiedere la riapertura.

**Anche il browser conferma.** Un browser approvato mostra la richiesta con i tre numeri sopra qualunque schermata, come l'app.

**Le app di prima** non sanno leggere «in attesa» dopo un QR. Chi sa aspettare lo dichiara nella domanda (`attesa: true`); le altre entrano come prima, e trovano il numero solo aggiornandosi. Un'app vecchia modificata apposta può quindi ancora entrare senza numero, ma ottiene quello che otteneva prima: la bacheca, non le chat.

## Chi potrebbe farsi un dispositivo a nome tuo

| Chi                       | Che cosa ottiene                                                                                                                   |
| ------------------------- | ---------------------------------------------------------------------------------------------------------------------------------- |
| Chi ruba la password      | Niente: serve il numero sul tuo dispositivo, o il codice                                                                           |
| Chi ospita la Casa        | Può cambiare la password e riaprire l'account, ma così butta fuori i tuoi dispositivi, e i tuoi contatti vedono la chiave cambiare |
| Chi ruba il NAS           | Una chiave pubblica di recupero, che a 120 bit non si inverte                                                                      |
| Una Casa finta (QR falso) | La password, se la scrivi lì. Il numero compare solo sui dispositivi che parlano con la Casa vera                                  |
| Password e codice         | Entra. Va detto quando si dà il codice                                                                                             |

## Quello che resta da fare

- **La sveglia** (ADR 0048). Senza push, il dispositivo vecchio si accorge del nuovo rileggendo ogni quindici secondi mentre l'app è aperta.
- **La Casa trovata sul wifi di casa**, senza QR: ADR 0003 lo permette, e non è costruito.
- **Il QR della Casa nel pannello web.**

## Come si verifica

`apps/core-api/src/dispositivi/accessi.test.ts` copre questi casi: il primo dispositivo con la sola password, la password sbagliata, l'attesa che non apre niente finché non arriva il numero giusto, la chiave di firma preapprovata, il numero sbagliato che chiude, il dispositivo in attesa che non conferma, il codice di recupero con firma giusta e sbagliata, la riapertura da parte di chi amministra. `apps/nucleo/src/recupero.rs` prova il codice e la firma. Il riaccogliere lo provano `accessi.test.ts` (il punto di rientro che sparisce), `conversazione.test.ts` nel web e `sessione/prove.rs` nel nucleo (il dispositivo nuovo che aspetta, il contatto che lo fa rientrare, e chi ha ancora un dispositivo che non va riaccolto).
