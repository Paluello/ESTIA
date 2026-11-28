# ADR 0053 — La stretta di mano: il patto fra due persone che apre chat e gruppi

- Stato: **Accepted**. Il proprietario ha approvato lo studio («La stretta di mano», con mockup) e le tre raccomandazioni il 2026-11-28, chiedendo in più la stretta di base per chi abita la stessa Casa
- Data: 2026-11-28
- Proprietario: progetto ESTIA
- Dipende da: [ADR 0020](0020-che-cosa-puo-chiedere-un-istanza-che-non-conosciamo.md) §1, [ADR 0022](0022-il-follow-attraversa-le-istanze.md), [ADR 0030](0030-chi-puo-scrivere-a-chi.md), [ADR 0050](0050-il-numero-di-sicurezza.md)
- Modifica: [ADR 0030](0030-chi-puo-scrivere-a-chi.md) §1 e il suo aggiornamento del 2026-11-27. Modifica anche la regola delle `chiavi` del 2026-11-28 (PR #67): un follow accettato non basta più, e nemmeno due Case collegate
- Non tocca: il follow e la lettura delle bacheche (ADR 0022, 0023), le conversazioni che esistono già, `chiavi-di-firma`

## Contesto

Fino a oggi fra due persone c'era solo il follow. Da quello dipendevano tre cose diverse: leggere i post, aprire una chat fra Case diverse (ADR 0030, punto 1) e farsi dare le chiavi per un gruppo (PR #67). Un follow però è un gesto a senso unico. Chi accetta un follower, accettandolo, non ha anche deciso di farsi scrivere da lui o di finire nei suoi gruppi. In più, per la persona il follow era il solo gesto possibile verso un'altra, e non diceva niente di più a nessuna delle due.

Il proprietario ha chiesto che il legame fra due persone diventi un'esperienza: una stretta di mano vera, dopo il follow reciproco, che apra la chat, i gruppi e il profilo dentro la chat.

## Decisione

### 1. Tre gradini

- **Segui**: leggi i post, come oggi. Nessun permesso nuovo.
- **Vi seguite**: il follow è accettato nei due versi. L'app propone la stretta di mano, ma questo gradino non apre niente di privato.
- **Mano stretta**: ognuno dei due ha teso la mano, e la stretta c'è quando le due mani ci sono entrambe. Apre la chat a due, la possibilità di essere aggiunti ai gruppi (la Casa dà le chiavi) e il profilo dentro la chat.

Per tendere la mano serve il follow reciproco: la Casa la rifiuta senza.

### 2. La stretta di base, per chi abita la stessa Casa

Due membri della stessa Casa hanno la mano già stretta, senza fare niente: è la **stretta di base**. Li ha già accolti tutti e due chi amministra, e dentro casa ci si scrive liberamente come prima. La stretta di base non si scioglie, perché non è un gesto di nessuno dei due.

Resta comunque possibile la stretta vera, quella che si fa da sé. Sopra la base aggiunge la data e, in futuro, il segno «di persona» (§6).

### 3. Ognuno tiene la sua metà

Come il follow (ADR 0022), la stretta non è una riga condivisa da due macchine. Ogni Casa tiene, per ogni suo membro, una riga per persona con due fatti: **la mia mano** (l'ha tesa il mio membro) e **la sua** (l'altra Casa ci ha detto che l'ha tesa la sua persona).

Fra Case diverse c'è un'operazione nuova del protocollo, `stretta`, con due azioni: `tendi` e `ritira`. La Casa di chi tende la manda alla Casa dell'altro. Quella controlla che il follow sia reciproco nel suo database, registra «la sua mano» e risponde `tesa` oppure `stretta`, se il suo membro aveva già teso la mano. Così chi stringe per secondo lo scopre subito, e chi aveva teso per primo lo scopre perché la sua Casa riceve la `stretta` dell'altro. Nessuno spinge niente a nessuno se non questa domanda, che si può ripetere senza effetti: è la stessa forma del `segui` rimandato.

Un `tendi` senza follow reciproco riceve la stessa risposta di una persona che non esiste (ADR 0020 §1).

### 4. La regola per scrivere e per le chiavi

Una sola strada, al posto delle due di ADR 0030:

- un'altra Casa può **annunciare una conversazione** (`segnaposto`) a un membro di qui solo se fra le due persone la mano è stretta;
- un'altra Casa riceve le **chiavi** (KeyPackage) di un membro di qui solo se `da` ha la mano stretta con quel membro.

Due Case collegate non bastano più, e nemmeno un follow accettato. La regola si controlla sempre **nella Casa che deve dare**, sulle sue righe: se la mia Casa ha sciolto la stretta, l'altra può credere ciò che vuole, ma da qui non riceve più niente.

Dentro la stessa Casa vale la stretta di base, e le regole di oggi non cambiano.

Il rifiuto è indistinguibile da «non esiste», come in ADR 0030 §2.

### 5. Sciogliere

Chi scioglie ritira la sua mano. Vale subito nella sua Casa, poi si avvisa l'altra con `ritira`. Se l'altra Casa è spenta, è come per lo `smetti`: lì resta una riga che non apre più niente, perché la regola si controlla in chi dà. Non arriva nessuna notifica, e le conversazioni già aperte restano leggibili.

Sciogliere non toglie i follow.

### 6. Che cosa non c'è ancora

- **La stretta di persona.** Due telefoni che si inquadrano a vicenda farebbero follow, stretta e verifica del numero di sicurezza in un gesto solo. Il proprietario l'ha approvata, ma richiede un'aggiunta ad ADR 0050, che oggi esclude il QR («Che cosa non c'è»). Si fa in un passo successivo; la colonna `di_persona` c'è già, così le strette di oggi non vanno migrate.
- **Le strette non si elencano a nessuno.** L'elenco delle proprie strette lo vede solo chi le ha. Nessun «amici in comune»: le connessioni di una Casa non escono mai (ADR 0020 §1).

## Conseguenze

- Chi oggi si scrive fra Case diverse con un follow accettato può ancora usare le conversazioni che ha. Una conversazione nuova, invece, chiede prima di stringersi la mano.
- Per aggiungere qualcuno di un'altra Casa a un gruppo serve la stretta. L'app mostra fra chi aggiungere solo chi ha la mano stretta con te, insieme a chi abita la tua Casa.
- Le notifiche guadagnano due voci: «ti tende la mano» e «vi siete stretti la mano». La seconda arriva solo a chi aveva teso per primo.
