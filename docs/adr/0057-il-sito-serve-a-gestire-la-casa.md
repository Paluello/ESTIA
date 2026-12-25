# ADR 0057 — Il sito servito dalla Casa serve a gestirla

- Stato: **Accepted**. Il proprietario ha approvato la direzione, con mockup, il 2026-12-22
- Data: 2026-12-22
- Proprietario: progetto ESTIA
- Dipende da: [ADR 0051](0051-le-app-del-telefono-sono-native.md), [ADR 0054](0054-ho-gia-un-account.md)
- Non tocca: l'app per computer, le API della Casa, il protocollo fra Case

## Contesto

Il sito che ogni Casa serve era l'app intera nel browser: bacheca, messaggi, profili e, in mezzo, le impostazioni di chi amministra. Chi lo apriva non capiva che cosa fosse per sé e che cosa per tutti.

Intanto sono arrivate le app. Il proprietario si aspetta che le persone usino ESTIA dal telefono, o al massimo dal computer, sempre come app. Il sito si raggiunge di solito solo dalla rete di casa, quindi non è il posto dove si legge la bacheca: è il posto dove si gestisce la Casa.

## Decisione

### 1. Che cosa c'è nel sito

- La prima configurazione, l'accesso, la richiesta di entrare con un invito, il recupero della password.
- Per chi amministra: persone, altre Case, copie, manutenzione.
- Per tutti: il proprio account, i dispositivi, l'aspetto, il profilo.

Bacheca, messaggi, notifiche, ricerca e pagine delle persone restano nell'app per computer, che usa gli stessi sorgenti (`vite --mode app`). I loro indirizzi, aperti nel sito, portano alla pagina iniziale.

### 2. Una scena sola

La pagina iniziale è un palazzo illustrato, disegnato con i dati veri della Casa. Aprire una pagina avvicina la vista alla parte che la riguarda, e la pagina entra di lato. Le regole sono in [DESIGN_SYSTEM](../DESIGN_SYSTEM.md#il-palazzo).

### 3. I backup hanno una pagina loro

«Copie» esce da Manutenzione. È la cosa che si perde più facilmente di vista e l'unica che, se manca, costa tutto.

### 4. Il browser resta un dispositivo

Il sito non mostra messaggi ma tiene la propria identità MLS. Solo un dispositivo approvato può mostrare il codice per aggiungerne un altro e confermare chi chiede di entrare (ADR 0054): per chi configura la Casa, il primo dispositivo è proprio questo browser.

Dal 25/12/2026 il sito non chiede più la frase segreta all'ingresso: qui non si leggono messaggi, e chi viene a gestire la Casa entra subito. Se il browser non ha le chiavi e sulla Casa ce n'è una copia, si rimettono da **Tu → Dispositivi e chat**, dove si possono anche creare chiavi nuove. Finché non si sceglie non nasce nessuna chiave, la copia resta com'è, e da quel browser non si approvano altri dispositivi. L'app per computer, che le chat le mostra, continua a chiederla entrando.

## Conseguenze

- Chi leggeva la bacheca dal browser deve usare l'app. È una perdita voluta, e chi entra senza amministrare lo legge subito, con il pulsante per collegare l'app.
- Le due versioni si dividono in `App.tsx` con `__ESTIA_APP__`: il codice delle schermate sociali non finisce nel pacchetto del sito.
- Una schermata nuova va messa in una delle due, scegliendo. Se serve a gestire la Casa sta nel sito e nell'app; altrimenti solo nell'app.
