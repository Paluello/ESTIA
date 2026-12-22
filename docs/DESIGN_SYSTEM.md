# Sistema di design

Questo documento descrive come è fatta l'interfaccia di ESTIA: i valori da cui
dipende, i componenti che esistono, le regole che valgono per tutti e i vincoli
che non vengono dal gusto ma dall'istanza.

Serve a due cose. La prima: non ridecidere ogni volta un raggio, un grigio o
l'altezza di un pulsante. La seconda, che conta di più: **rendere difficile
sbagliare le cose che qui costano care** — un contrasto insufficiente, un
bersaglio troppo piccolo per un pollice, un colore scritto a mano che il giorno
dopo non segue il tema scuro.

## I quattro file, in quest'ordine

`apps/web/src/styles.css` non contiene regole: importa e basta.

| File             | Che cosa c'è                                                     |
| ---------------- | ---------------------------------------------------------------- |
| `tokens.css`     | I valori. Nessuna regola che disegni qualcosa                    |
| `base.css`       | Il documento: azzeramenti, tipografia, fuoco, salto al contenuto |
| `layout.css`     | Dove stanno le cose alle quattro larghezze                       |
| `components.css` | I componenti, uno per blocco                                     |

C'è stato un quinto file, `legacy.css`, che ha tenuto in piedi le schermate non
ancora rifatte mentre il rifacimento procedeva una fase per volta. È nato
dichiarato in scadenza ed è stato **cancellato** quando l'ultima è passata al
sistema, che era la condizione scritta il giorno in cui è comparso.

## I token

### Il colore, e il contrasto misurato

I nomi dicono **il ruolo, non il colore**: `--accent` resta `--accent` il giorno
che smette di essere terracotta, mentre `--arancione` andrebbe rinominato in
quaranta file.

Ogni coppia che porta testo ha il suo rapporto di contrasto verificato e scritto
accanto, in `tokens.css`. Le soglie sono quelle di WCAG 2.1 AA: **4.5:1** per il
testo normale, **3:1** per il testo grande e per i bordi dei controlli e le
grafiche che veicolano informazione (criterio 1.4.11).

Due conseguenze che si vedono nei nomi:

- **`--accent-text` è separato da `--accent`.** L'accento pieno su sfondo dà
  4.54:1: passa e non avanza niente, quindi per i link e il testo esiste una
  variante più scura a 6.1:1. `--accent` resta il fondo dei pulsanti.
- **`--on-accent` cambia verso fra chiaro e scuro.** Sul terracotta chiaro il
  testo bianco dà 4.9:1 e va bene; sull'arancione del tema scuro crolla a 2.8:1,
  quindi lì il testo sopra l'accento è **scuro**. Un pulsante che si scrive
  `color: white` è un pulsante che in tema scuro non si legge.
- **`--border` non basta a delimitare un campo.** Serve `--border-strong`, che è
  a 3.8:1 sulla superficie: è il bordo di input, textarea e select.

### Preferenze personali (ADR 0024)

Come la persona **vede** ESTIA non è un tema dell'istanza e non è il profilo
pubblico. Tre assi a catalogo chiuso, salvati sull'account:

1. **`aspetto`** — sistema / chiaro / scuro (`data-aspetto`)
2. **`contrasto`** — normale / alto (`data-contrasto`): bordi più forti, testo
   più netto
3. **`palette`** — id da un elenco fissato (`data-palette`): ogni voce è una
   **coppia** Istanza/Rete già misurata. Non esiste un color picker e non si
   spedisce CSS.

Il client applica gli attributi sulla radice; dopo il login vince il server.
Aggiungere una palette costa un blocco in `tokens.css`, la sua coppia di
campioni `--sw-*` per chiaro e per scuro, e una voce nel contratto — di
proposito.

I campioni sono token e non colori scritti accanto alla card per una ragione
che si vede solo di notte: **la palette cambia con il tema**, e un campione
fermo al valore chiaro farebbe scegliere su un'anteprima falsa.

### Lo spazio, la scala, la forma

- **Spazio** — base 4, da `--s-1` (4px) a `--s-16` (64px). Non esistono valori
  fuori scala.
- **Tipografia** — otto misure, da `--t-xs` a `--t-3xl`, in `rem`, così l'utente
  che ingrandisce il testo di sistema ottiene un'interfaccia più grande.
  Interlinea 1.5 per il corpo, 1.15 per i titoli. Due caratteri, serviti dalla
  Casa (`apps/web/src/fonts`, SIL OFL 1.1, compatibile con AGPL-3.0): **Besley**
  per i titoli (`--font-display`, solo da 17 px e peso 600) e **Atkinson
  Hyperlegible Next** per tutto il resto (`--font`). Nessuna richiesta a terzi.
- **Colore** — l'accento è l'ocra, chiaro: come **fondo** usa `--accent` con
  sopra `--on-accent`; come **segno** (bordi, barre, icone, anelli) usa
  `--accent-strong`, perché l'ocra su chiaro non arriva a 3:1. La colonna del
  PC sta su `--chrome`.
- **Forma** — raggi da `--radius-xs` a `--radius-xl` (le persone tonde, le Case
  quadrate con `--radius-casa`) e due sole ombre. Se serve una terza ombra, quasi
  sempre serviva un bordo.
- **Movimento** — due durate e una sola curva. Sotto
  `prefers-reduced-motion: reduce` diventano zero, e le animazioni si fermano.

### I punti di rottura

**Uno solo conta per la struttura**, ed è `600`: sotto, top bar (menù · lente · cerca) e tab in
basso; da 600px, sidebar in overlay — non occupa una colonna del
layout, così il contenuto resta centrato sullo schermo. Da 600px a 1200px (iPad / tablet)
la sidebar è in modalità compatta (rail da 56px, solo icone, giustificata a sinistra);
dai 1200px (desktop) si espande a 240px con le etichette di testo visibili.

Gli altri due sono locali e si dichiarano qui perché non se ne inventino altri:
`840` apre il doppio riquadro dei messaggi (lista a sinistra, dettaglio a
destra) e `480` manda la griglia delle palette su due colonne. Nel CSS non
esistono altre larghezze.

## La modalità, e perché ridipinge tutto da sola

ESTIA ha due superfici sociali sulla stessa identità
([ADR 0018](adr/0018-federazione-fra-istanze-estia.md)): l'**istanza**, che non
esce di casa, e la **rete**, che raggiunge chi ti segue. L'interfaccia le
distingue con una lente, non con due account.

L'implementazione è una riga:

```css
[data-modo="rete"] {
  --accent: var(--accent-rete);
  --accent-text: var(--accent-rete-text);
  /* … */
}
```

Un attributo sulla radice e **ogni componente che usa `--accent` si sposta senza
saperlo**. È esattamente il motivo per cui nessun componente ha il permesso di
scrivere un colore: il giorno che serve una terza modalità — il Fediverso, che
ADR 0018 prevede — costa un altro blocco come questo e nient'altro.

**Nelle impostazioni la lente non c'entra** — nemmeno su Aspetto, che resta una
sezione come le altre. Non si mostra il toggle Istanza/Rete, e `data-neutro`
riporta `--accent` al contrasto del testo: terracotta e petrolio restano alle
superfici sociali, dove sbagliare la lente ha un prezzo. I campioni della
palette portano i propri colori dedicati (`--sw-*`) e restano leggibili anche a
pagina neutra.

La variazione cromatica non è decorazione. Una modalità è il difetto di
usabilità classico: si dimentica in quale si è, e qui sbagliare significa
pubblicare al pubblico sbagliato. Il colore è la difesa che agisce prima della
lettura; le altre due — la destinazione ripetuta a parole sotto il composer, e
l'etichetta che il post si porta addosso — agiscono dopo.

Quella di mezzo è **testo visibile**, per esteso, sopra il piede del composer.
Non un `title`: il tooltip non compare sul telefono e non compare per chi
arriva con la tastiera, cioè manca esattamente dove servirebbe. Nel piede resta
il nome corto — è l'ancora visiva, non la spiegazione.

## I componenti

Stanno in `apps/web/src/ui/` e si importano da `apps/web/src/ui/index.ts`.

| Componente                   | Quando                                                                      |
| ---------------------------- | --------------------------------------------------------------------------- |
| `Button`, `IconButton`       | Ogni azione. `IconButton` **pretende** una `label`: senza, non si sa cos'è  |
| `TextField`, `TextAreaField` | Campi con etichetta, aiuto ed errore già legati con `aria-describedby`      |
| `Choice`                     | Una scelta con la sua **conseguenza** scritta sotto, non la sua ripetizione |
| `Avatar`                     | La faccia di una persona: iniziali, con lo slot per l'immagine già pronto   |
| `Alert`, `Badge`             | Un avviso, un'etichetta di stato                                            |
| `Live`                       | Da dove si annuncia lo stato di un'operazione a chi non guarda lo schermo   |
| `EmptyState`                 | Un vuoto che dice che cosa si può fare adesso (classe `.empty`)             |
| —                            | Un commento eliminato che regge risposte è una **lapide**: `.thread-lapide` |
| —                            | Messaggio corto in una lista: `.empty-inline`, non `.empty`                 |
| `SkeletonPost`               | L'attesa di qualcosa la cui struttura è nota                                |
| `ListRow`                    | La riga di un elenco. È la primitiva delle impostazioni                     |
| `SegmentedControl`, `Tabs`   | Scegliere fra due o tre cose che stanno tutte a schermo                     |
| `Sheet`                      | Pannello overlay a tre `variant`: `pieno`, `piccolo` (ancorato), `centrato` |
| `Icon`                       | I tracciati, disegnati qui, senza nessuna dipendenza                        |
| `QrCode`                     | Generatore vettoriale di codici QR in TypeScript puro per lo scambio chiavi |
| `MenuAzioni`                 | Le azioni su una cosa, dietro il burger. Un solo aspetto di voce ovunque    |

Tre note che valgono più delle altre.

**`ListRow` cambia elemento in base a che cosa fa.** Con `to` è un link, e il
browser sa aprirlo in una scheda nuova; con `onClick` è un pulsante, e la
tastiera lo attiva con Invio e con la barra; senza nessuno dei due è una riga di
sola lettura e resta fuori dal percorso del Tab. Non è una sottigliezza: una
riga cliccabile fatta con un `<div>` è invisibile a chi non usa il mouse.

**`Sheet` esiste perché `<dialog>` porta con sé quattro comportamenti** — il
livello più alto, la trappola del fuoco, l'inerzia del resto della pagina e la
chiusura con Esc — che riscritti a mano si sbagliano quasi sempre. La forma la
sceglie chi lo apre: `pieno` (nuovo messaggio sul telefono), `piccolo` con
`anchorRef` (burger, menu ⋯), `centrato` (elenchi follower; e nuovo messaggio
sul desktop).

**`Tabs` implementa le frecce.** Se un elemento si dichiara `role="tab"`, chi
usa la tastiera si aspetta che le frecce spostino la selezione. Dichiarare il
ruolo senza il comportamento è dire una cosa non vera.

**Il burger è uno solo, e i due usi si distinguono per posto e per nome.** Non
esistono i «tre puntini»: `more` è uscita dal set apposta, così `icon="more"`
non compila più. Il burger **globale** sta all'inizio della barra in alto del
telefono, si chiama «Altro» e c'è solo per chi amministra, che ha due posti fra
cui scegliere (chi non amministra trova lì l'ingranaggio); il burger **di un oggetto** sta sempre
in coda a quell'oggetto — una riga, l'intestazione di un post — e la sua
etichetta **lo nomina**: «Azioni su Via Milano», mai «Menu». È quella coppia,
posizione più nome, a tenerli distinti: il disegno da solo non lo fa, e un
`label="Menu"` su una riga rimetterebbe le due cose sullo stesso piano.

Per la stessa ragione di `Tabs`, un menu **non** si dichiara `role="menu"`:
quel ruolo promette frecce, Home/End e typeahead, e cancella la semantica di
link — con essa la possibilità di aprire una voce in una scheda nuova. Sotto
c'è un `<dialog>` vero, quindi `aria-haspopup="dialog"` è la sola cosa esatta
da scrivere.

## Il simbolo

Il simbolo di ESTIA è una **cementina**: una piastrella quadrata col disco
terracotta al centro e, in ogni angolo, un quarto di sole ocra abbracciato da
un anello. Messe una accanto all'altra, le piastrelle fanno un pavimento: gli
angoli si uniscono in soli interi, come nei pavimenti di casa.

- Proporzioni su 256 unità: disco centrale 44 (punto 16), sole 70, spazio 18,
  anello 24. I sorgenti stanno in `apps/ios/Estia/Risorse/Assets.xcassets`
  come PNG; i vettori nel launcher Android
  (`apps/android/app/src/main/res/drawable/ic_launcher_*.xml`).
- Cinque colori, stessa forma: **Ardesia** (celeste, anelli ardesia: è
  l'icona principale), Terracotta, Bosco, Ocra, Notte. Su iPhone si scelgono
  in Impostazioni → Icona.
- La Piastrella della Casa (`Aspetto/Piastrella.swift`) resta un'altra cosa:
  è generata dalla chiave di ogni Casa e la riconosce, il simbolo riconosce
  ESTIA.

## Le icone

I tracciati stanno in `apps/web/src/ui/icons/Icon.tsx`, disegnati qui. Quanti
siano lo dice `IconName` e non questa riga: un numero scritto in prosa accanto
a un elenco che cresce è stantio per costruzione, e infatti lo era.

**Nessuna libreria**, e la ragione è in `AGENTS.md`: ogni dipendenza nuova va
verificata compatibile con AGPL-3.0 prima di entrare, e va poi aggiornata per
sempre. Una trentina di tracciati non valgono quel prezzo.

Tutte sulla griglia da 24, tratto e non riempimento, `currentColor` ovunque —
così un'icona prende il colore del testo accanto e la modalità la ridipinge da
sé. Sono **decorative**: `aria-hidden`, perché il significato sta nel testo o
nell'`aria-label` di chi le contiene. Un'icona che si annuncia da sola raddoppia
ogni voce di menu per chi ascolta la pagina.

## Le regole che valgono per tutti

- **Bersaglio tattile ≥ 44px.** Dove una riga sembra più bassa, è l'area
  cliccabile a restare alta.
- **Icona con etichetta.** Nella barra di navigazione la parola sta sotto
  l'icona, piccola ma presente. `aria-label` in ogni caso. Vale anche per la
  lente: due icone astratte per il controllo che decide chi leggerà quello che
  scrivi sono una difesa che bisogna già conoscere per riconoscerla.
- **Lo stato attivo non è solo colore.** Nella barra in basso la voce corrente ha
  anche un fondo, perché chi non distingue i colori deve comunque sapere dov'è.
  È il criterio 1.4.1 di WCAG, e nella barra in basso è l'unico posto dove
  sbagliarlo lascia senza nessun'altra indicazione.
- **`:focus-visible`, mai `:focus`.** Chi arriva col mouse non ha bisogno
  dell'anello; chi arriva col Tab non può farne a meno.
- **Un salto al contenuto** come primo elemento focalizzabile del documento.
  Nascosto con `clip-path`, non con un `translate` fuori viewport: altrimenti
  l'overscroll elastico lo riporta in vista.
- **`100dvh`, mai `100vh`.** Sul telefono la barra del browser compare e sparisce,
  e `100vh` mente. Nello shell autenticato la top bar (con la lente) è in
  overlay su `.app__main`: il feed scorre sotto, la lente resta ferma sopra.
- **`env(safe-area-inset-bottom)`** sotto la barra di navigazione. Funziona solo
  perché `index.html` dichiara `viewport-fit=cover`: senza, l'inset vale zero.
- **Scheletro, non rotella,** dove la struttura è nota.
- **Stato federato esplicito (`FeedProgress`).** Nella lente «Rete», la provenienza dei contenuti dalle varie case collegate e lo stato della connessione (in contatto, pronta o spenta/irraggiungibile) è visibile permanentemente in cima al feed, e i cambi di stato passano sempre dal componente `Live` per gli screen reader.

## Come è fatta una pagina di Impostazioni e di La Casa

Dieci sezioni, dieci forme. Due schermate mescolavano `<h2>` nudo e
`<h2 class="gruppo">` **nella stessa pagina**; quattro forme diverse di
paragrafo introduttivo convivevano; cinque duplicavano `<Sezione>` per intero
solo per scrivere «Carico…», e in quella copia il titolo era una stringa
battuta a mano. Nessuna di quelle differenze voleva dire niente: erano dieci
volte la stessa decisione presa da capo. Qui si prende una volta.

**Il titolo viene dal registro, non dalla pagina.** `<Sezione chiave="rete">`
lo va a prendere da `sezioni.ts`. Una schermata che scrive il proprio titolo a
mano lo scrive due volte — una nella nav, una nella pagina — e il giorno che
cambia ne cambia una sola. Vale già per le rotte e per gli allarmi: il titolo
era l'ultimo pezzo rimasto fuori.

**Sotto il titolo, una frase che dice a che serve la pagina.** È la prop `scopo`
ed è **obbligatoria**: senza, non compila. Non è la `nota` del registro, che
risponde a «quale sezione voglio?» mentre si scorre l'elenco; questa risponde a
«che cosa posso fare qui?» a chi è già arrivato. Una frase, al presente, senza
gergo di protocollo.

**Le schede sono compiti, e non hanno numeri.** Una scheda per cosa che si fa.
I numeri erano comparsi in una pagina sola e dicevano una cosa falsa — che
l'ordine fosse obbligato — e si sfalsavano da soli appena una scheda spariva,
come succede a EstiaNet quando la rete è spenta. L'ordine dall'alto in basso lo
dice già la pagina.

**`card` dove dentro c'è prosa, `card--flush` dove dentro c'è un elenco di
righe.** Una `.row` dentro una scheda con padding lascia due margini bianchi ai
lati e l'evidenziazione al passaggio si stacca dal bordo; una prosa dentro una
scheda flush tocca il bordo. Non c'è un terzo caso. E **una scheda non sta
dentro un'altra scheda**: due bordi concentrici non aggiungono informazione,
tolgono solo larghezza.

**Il titolo di una scheda è `<h2 class="gruppo">`, sempre.** Il foglio di stile
lo dà già per fatto: `.split-layout__section .card:not(.card--flush) > .gruppo`
esiste apposta per farlo sembrare un titolo normale dentro una scheda con
padding. Un `<h2>` nudo scavalca quella regola e ottiene un titolo diverso
dagli altri nove. Dentro una scheda, un gruppo di righe si intesta con
`<h3 class="gruppo">`: i livelli non saltano, e sopra c'è sempre l'`<h1>` che
mette `Sezione`.

**Un solo paragrafo introduttivo: `<p class="muted">`, subito dopo il titolo
della scheda.** `empty-inline` è la riga che dice che un elenco è vuoto, non
un'introduzione; `chiavi__testo` è una misura di riga e non un ruolo. Se
servissero tutti e due, servivano due schede.

**`Live` per primo, poi `Alert`, e li mette `Parte`.** Le props sono `lavoro`
— un'operazione in corso — e `avviso` — com'è andata. Finché `lavoro` c'è vince
lui: un esito vecchio accanto a un'operazione in corso è la cosa che confonde
di più. I toast di `useAvvisi` restano fuori dalle impostazioni: un messaggio
che sparisce da solo va bene per un cuore, non per «la chiave non è stata
accettata».

**L'attesa non duplica la cornice.** `<Parte caricamento>` sostituisce il solo pezzo che
aspetta: titolo, scopo e ritorno restano nella `Sezione`. Scrivere un secondo `<Sezione>`
per l'attesa significa scrivere il titolo due volte nello stesso file, ed è la
copia che diverge per prima.

**Le azioni gravi stanno in fondo, in una scheda staccata, e dicono che cosa
costano.** Spegnere, cancellare, revocare. **In fondo**, perché la prima cosa
che si legge aprendo una pagina non deve essere come disfarla. **Staccate** —
`card--grave`, che è soltanto spazio in più sopra — perché non sono
un'impostazione fra le altre e non vanno sfiorate scorrendo. **Col prezzo
scritto prima del pulsante**: che cosa si perde, che cosa resta, che cosa serve
per tornare indietro. È quella frase, non l'etichetta del pulsante, a rendere
reversibile una scelta nella testa di chi la fa.

**Una nota sul colore, dentro le impostazioni.** Qui `AppShell` mette
`data-neutro`, e `--accent` diventa `--text`. Restano quindi **tre** colori di
stato — `--text-soft`, `--ok`, `--danger` — più il testo pieno. Un codice a
quattro colori non esiste senza un token nuovo, misurato su due temi, contrasto
alto e quattro palette: la quarta distinzione la porta la **forma** di
un'icona, che si legge anche in bianco e nero.

## Il permesso di leggere, e dove vive

Un post `local` è di tutta l'istanza; uno `followers` è di chi lo scrive e di chi
lui ha **accettato**. Quella condizione sta in **un posto solo** — `leggibileDa`
in `feed/repository.ts` — e la usano sia il feed sia la lettura di un post per
indirizzo.

Il motivo per cui vive in un posto solo è che per un giorno è vissuta in due: il
feed filtrava e `GET /posts/:id` no, quindi un post di rete si leggeva, si
commentava e si metteva mi piace aprendone l'indirizzo. Chi non ha il permesso
riceve **404 e non 403**: distinguere «non esiste» da «non puoi» direbbe a
chiunque, un indirizzo per volta, chi ha scritto che cosa.

Chi modera passa comunque, per una porta separata e dichiarata: altrimenti la
superficie di rete non sarebbe moderabile affatto.

## I vincoli che vengono dall'istanza

Non sono preferenze. Vengono dalla policy che l'istanza serve con la propria
interfaccia (`apps/core-api/src/web/static.ts`).

**Niente attributi `style` nel markup.** La policy è `style-src 'self'` senza
`unsafe-inline`, e un attributo `style` **scritto nell'HTML** ricade sotto
quella direttiva: il browser lo scarta.

Il confine, detto con precisione perché la differenza si vede solo in
produzione: la CSP non guarda il CSSOM. Quello che React fa con `style={{…}}` e
quello che si fa a mano con `elemento.style.setProperty()` passano di lì, e
funzionano anche sotto questa policy. Non è un permesso generale: **resta la
regola che un componente non scrive colori**, e ogni valore statico sta nei
token. L'unica eccezione viva è `Sheet` con `variant="piccolo"`, che deve
misurare a runtime dove sta il pulsante che lo apre — una posizione non è un
valore di design e non può stare in un foglio di stile. Le due esigenze che
sembrerebbero chiedere lo stesso trattamento **non** lo ottengono, perché per
loro esiste una risposta migliore:

- **un colore per persona** — una classe fra sei, scelta con un hash dello
  username (`Avatar`);
- **le proporzioni di un'immagine** — gli attributi `width` e `height`
  sull'`<img>`, da cui il browser deriva `aspect-ratio` da solo; e per un
  segnaposto un `<svg>` vuoto con `viewBox`, che è un attributo e non stile
  (`MediaImage`).

**Niente font esterni.** `font-src 'self'`: i due caratteri sono file dentro la
build, mai un foglio di Google. Sulla rete di casa lo stack di sistema è anche il più veloce.

**Niente dipendenze di stile.** Nessuna libreria di CSS, di componenti o di
icone: `AGENTS.md` chiede una verifica di licenza per ognuna, e nessuna di queste
la ripaga.

## Come si aggiunge qualcosa

1. **Prima si cerca.** Quasi tutto è una composizione di `card`, `row`, `cluster`
   e `stack`.
2. **Nessun valore fuori dai token.** Niente `#hex`, niente `12px`, niente
   `0.7rem` scritti dentro un componente.
3. **Si verifica il contrasto**, e si scrive il numero accanto al token, come già
   fanno tutti gli altri.
4. **Si prova con la sola tastiera** prima di considerarlo finito.
5. **Si prova alle tre larghezze** — 375, 768, 1440 — e nei due temi.
6. **Si guarda la console** cercando violazioni della policy: è il modo in cui si
   scopre un attributo `style` sfuggito.
7. **Lo stato di un'operazione passa da `Live`**, mai da un `aria-live` messo su
   un componente. Un attributo JSX con il trattino non viene controllato da
   TypeScript: `<Alert aria-live="polite">` compila, non fa niente, e sembra
   giusto per sempre. È già successo, in due schermate.
8. **Si controllano tutte le euristiche** della sezione sotto. Non un sottoinsieme:
   se manca la n. 1 (stato del sistema) o la n. 9 (errori in linguaggio chiaro),
   l'incremento non è finito — anche se «funziona».

## Euristiche di usabilità

Sono le dieci di Nielsen, scritte come vincoli di ESTIA. **Valgono tutte, sempre**,
per ogni pezzo di interfaccia nuovo o modificato. `AGENTS.md` le rende obbligatorie
per i coding agent; questa sezione è il testo normativo.

1. **Visibilità dello stato del sistema.** Ogni azione che non è istantanea dice
   che sta lavorando (etichetta del controllo + messaggio `aria-live`), e dice
   com'è andata quando finisce. Un click su «Chiedi il collegamento» che non
   cambia nulla finché la rete non risponde è un difetto, non un'attesa accettabile.
2. **Corrispondenza col mondo reale.** Parole di chi usa l'istanza, non del
   protocollo: «Accetta», non «upsert»; «Ti hanno chiesto», non
   `richiesta_ricevuta`.
3. **Controllo e libertà.** Ogni azione reversibile ha una via d'uscita nello
   stesso posto (Rifiuta accanto ad Accetta, Dimentica accanto a Blocca). Niente
   vicoli ciechi che richiedono di «sapere dove andare».
4. **Coerenza e standard.** Lo stesso gesto ha lo stesso aspetto ovunque: come
   «Inviti» fa entrare, EstiaNet Accetta. Login, Join e Recover già cambiano
   l'etichetta del pulsante mentre lavorano — le altre schermate fanno lo stesso.
5. **Prevenzione degli errori.** Meglio impedire il gesto sbagliato che
   scusarsene dopo: controlli disabilitati quando manca l'input, conferma dove
   una cancellazione costa cara, niente stati ambigui che sembrano pronti e non
   lo sono.
6. **Riconoscere piuttosto che ricordare.** Opzioni e stato visibili: se una
   richiesta è in arrivo, si vede senza ricordarsi di aprire la sezione giusta
   (allarme in lista, sezione propria).
7. **Flessibilità ed efficienza.** Scorciatoie per chi torna, percorso chiaro
   per chi arriva la prima volta. Non obbligare i secondi a passare dalle
   scorciatoie dei primi.
8. **Design estetico e minimale.** Una sezione, un lavoro. Niente controlli
   diagnostici mescolati all'azione primaria (Accetta non sta in mezzo a Prova /
   Blocca / Dimentica).
9. **Aiuto a riconoscere, diagnosticare e recuperare dagli errori.** Messaggi in
   italiano, causa e prossima mossa quando si conoscono; mai stack trace o codici
   grezzi come unico esito.
10. **Aiuto e documentazione.** Dove un concetto non è ovvio (chiave vs codice,
    rete di casa vs da fuori), la spiegazione sta **sulla schermata**, non in una
    guida da cercare. La documentazione lunga resta per l'installazione, non per
    il gesto quotidiano.

## Il palazzo

Il sito servito dalla Casa ha una scena sola: un palazzo illustrato, disegnato
in `apps/web/src/palazzo/` ([ADR 0057](adr/0057-il-sito-serve-a-gestire-la-casa.md)).
Non è una decorazione, è l'indice. Ogni parte del disegno dice una cosa vera
sulla Casa e porta alla pagina che la governa.

| Nella scena        | Che cosa dice                                         | Dove porta           |
| ------------------ | ----------------------------------------------------- | -------------------- |
| Le finestre aperte | Una per chi abita la Casa                             | `/casa/persone`      |
| Chi bussa          | Una richiesta di entrare; la porta si apre se dici sì | `/casa/persone`      |
| L'orizzonte        | Le altre Case collegate                               | `/casa/rete`         |
| La cantina         | I backup: la lampadina è accesa se sono attivi        | `/casa/copie`        |
| Il tetto           | Manutenzione                                          | `/casa/manutenzione` |
| La tua finestra    | Il tuo account                                        | `/impostazioni`      |

Le regole:

- **Niente di inventato.** Se la Casa non sa una cosa, la scena non la mostra.
  Prima dell'accesso le finestre dicono solo quante persone ci sono, senza nomi.
- **Il disegno non è mai l'unica strada.** Tutto l'SVG è `aria-hidden`: lo stesso
  stato è scritto nella frase sotto il nome della Casa, e le stesse pagine sono
  nel menu in basso.
- **I colori dell'illustrazione stanno in `palazzo.css`** (`--p-*`), non nei
  token. È l'unica eccezione, e finisce al bordo della scena: dentro il pannello
  valgono i token di sempre, tema e contrasto compresi. La luce segue l'ora di
  chi guarda.
- **Il movimento risponde a qualcosa**: ci si avvicina a ciò che si apre, chi è
  accolto entra. Con `prefers-reduced-motion` la scena sta ferma.

## Le schermate, e dove stanno

Nell'app per computer. Il sito servito dalla Casa ha solo `/`, che è il palazzo,
le pagine di Impostazioni e di La Casa, e quelle fuori dalla cornice.

| Percorso                                  | Che cos'è                                                                                                                                              |
| ----------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------ |
| `/`                                       | La bacheca, nella lente corrente                                                                                                                       |
| `/cerca`                                  | La ricerca, nell'ambito della lente corrente                                                                                                           |
| `/p/<id>`, `/p/<id>/c/<id>`               | Un post, e il fuoco su una sua risposta                                                                                                                |
| `/notifiche`                              | L'attività: cuori, risposte e richieste di follow, in un mini-feed, nella lente corrente ([ADR 0025])                                                  |
| `/messaggi`                               | I messaggi privati, end-to-end con MLS                                                                                                                 |
| `/scrivi`                                 | Pubblicare un post                                                                                                                                     |
| `/modifica-profilo`                       | Nome e bio: non è una voce delle impostazioni                                                                                                          |
| `/@nome`                                  | La pagina di una persona di questa istanza                                                                                                             |
| `/r/:istanza/:nome`                       | La pagina di una persona di un'altra istanza                                                                                                           |
| `/profilo`                                | Reindirizza al proprio `/@nome`                                                                                                                        |
| `/impostazioni`, `/impostazioni/<pagina>` | Ciò che riguarda chi guarda, uguale per tutti: profilo e visibilità, dispositivi e chat, aspetto e lingua, account                                     |
| `/casa`, `/casa/<pagina>`                 | Ciò che si decide per tutti, solo per chi amministra: cose da fare, persone, altre Case, copie, manutenzione. Chi modera ci trova solo le segnalazioni |
| `/accedi`, `/entra`, `/recupera`          | Fuori dalla cornice: non c'è ancora una sessione                                                                                                       |

Le due cose non si mescolano (22/12/2026): una pagina di Impostazioni non cambia
contenuto secondo il ruolo, e ciò che vale per la Casa sta in La Casa. Le pagine
sono dichiarate in `screens/impostazioni/registro.ts`, da cui escono gli elenchi,
le rotte e i permessi (`ruoli`). Gli indirizzi di prima portano alla pagina nuova
(`VECCHI_INDIRIZZI`).

Una pagina è una `Sezione` che tiene insieme più `Parte`: ogni parte carica e
lavora per conto suo, senza una cornice propria.

## Che cosa non c'è

- **Le foto profilo.** Non esistono nello schema né nelle API. `Avatar` ha già lo
  slot; il resto è un incremento a sé.
- **La terza modalità (Fediverso).** Prevista da ADR 0018, richiede un dominio.
  Il componente regge _n_ modalità e oggi ne rende due.
- **Una scheda «Foto» sul profilo.** Filtrerebbe solo la pagina già caricata, e
  un elenco che vale per un pezzo solo dei dati è peggio di una scheda che
  manca. Serve un filtro sul server.
- **Una copertura di test dell'interfaccia.** Ce n'è qualcuno — `ui/Feedback.test.tsx`
  gira in jsdom, e i moduli di sola logica (`errori`, `feed-memoria`,
  `raggiungibilita`, `chat-impedimento`) hanno i loro — ma non è una rete: quasi
  tutto si verifica ancora facendo girare l'istanza, con la lista qui sopra. Da
  jsdom in particolare **non** si vede ciò per cui `Sheet` esiste: livello più
  alto, trappola del fuoco, inerzia della pagina ed Esc.
