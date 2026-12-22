/**
 * The wire between two ESTIA instances, as decided in [ADR 0021].
 *
 * Four properties, and each one is a decision that was written down before this
 * file existed:
 *
 * - **the version is in the ALPN** (`estia/1`). An instance advertises every
 *   major it speaks, and QUIC negotiates. Incompatibility therefore fails at
 *   the handshake, cleanly, instead of failing later as data that parses and
 *   means something else.
 * - **one request and one response per bidirectional stream.** No correlation
 *   ids, no multiplexer, no queue of requests in flight — QUIC gives streams
 *   away, so concurrency costs nothing and a slow request delays nothing else.
 * - **the cap comes before the parse.** Never allocate in proportion to what
 *   the other side decided to send. Same rule ADR 0011 applies to images.
 * - **who is asking is never in the message.** It is the authenticated remote
 *   key of the connection, and nothing else — a field would be written by the
 *   caller, which is the mistake SECURITY_BASELINE §2 forbids for headers.
 */

import { idDiVoce, indirizzoValido, istanteValido, nomeValido } from "../messaggi/forma.js";

import type { IrohStream } from "./endpoint.js";

/** The major version, on the wire. Advertise every major still spoken. */
export const PROTOCOL_ALPN = "estia/1";

export const SUPPORTED_ALPNS: readonly string[] = [PROTOCOL_ALPN];

/**
 * Control messages are small; these ceilings are deliberately far above what
 * this version sends and far below what would hurt. They are the reason an
 * unknown instance cannot make this one allocate.
 */
export const MAX_REQUEST_BYTES = 4096;
export const MAX_RESPONSE_BYTES = 16_384;

/**
 * Il tetto di `bacheca`, derivato e non scelto ([ADR 0023] §3).
 *
 * Dieci post per pagina; un corpo arriva a `POST_MAX_LENGTH` = 5000 caratteri,
 * cioè fino a 20 kB in UTF-8 nel caso peggiore, più le descrizioni delle
 * immagini e i campi brevi: dieci per ventiquattro fa 240 kB, e questo è il
 * gradino sopra. Resta separato da `MAX_RESPONSE_BYTES`, che continua a valere
 * **16 kB per i messaggi di controllo**: un tetto solo, alzato per tutti,
 * avrebbe regalato a ogni `presentazione` il diritto di far allocare un quarto
 * di megabyte.
 */
export const MAX_BACHECA_BYTES = 256 * 1024;

/**
 * Il tetto per una busta cifrata in transito ([ADR 0030] §3): un handshake,
 * un KeyPackage, una voce d'archivio. 64 kB bastano per messaggi testuali
 * lunghi con overhead MLS.
 */
export const MAX_BUSTA_BYTES = 65536;

/**
 * Il tetto di lettura di una richiesta **che porta una busta**.
 *
 * `MAX_REQUEST_BYTES` vale 4 kB, ed è giusto per i messaggi di controllo: è la
 * ragione per cui un'istanza sconosciuta non può far allocare niente. Ma una
 * busta arriva a `MAX_BUSTA_BYTES`, e un Welcome MLS a cinquanta foglie ne
 * occupa circa diciotto ([S5](../../../../docs/spike/S5-quanto-pesa-un-albero.md)):
 * con il tetto di controllo, `handshake` e `archivio` verrebbero **troncati
 * prima di essere letti**, e il guasto si vedrebbe come una richiesta malformata.
 *
 * Il tipo si sa solo dopo aver letto, quindi il tetto è uno per tutti e si
 * paga qui: la richiesta si legge fino a questo, e resta il limite di frequenza
 * a decidere quante volte. Derivato e non scelto: una busta più il resto.
 */
export const MAX_REQUEST_BYTES_CON_BUSTA = MAX_BUSTA_BYTES + MAX_REQUEST_BYTES;

/**
 * Quante buste di handshake stanno in una risposta.
 *
 * Derivato e non scelto: quattro buste al massimo più il resto stanno nello
 * stesso ordine di grandezza di `MAX_BACHECA_BYTES`, che è il gradino già
 * accettato per le risposte grandi. Chi resta indietro fa più giri, che è
 * esattamente ciò che un cursore serve a fare.
 */
export const MAX_HANDSHAKE_PER_RISPOSTA = 4;

/** Quanto spazio lasciare a una pagina di coda, dato il tetto di una busta. */
export const MAX_HANDSHAKE_BYTES = MAX_HANDSHAKE_PER_RISPOSTA * MAX_BUSTA_BYTES + MAX_REQUEST_BYTES;

/**
 * Prova sentinella: un'istanza collegata legge la bacheca di un profilo
 * **pubblico** senza un follow accettato. Non è un segreto — è un permesso
 * dichiarato dal profilo — e il lato che verifica accetta solo se la persona
 * è `presente_pubblico`.
 */
export const PROVA_PROFILO_PUBBLICO = "estia-profilo-pubblico";

/** Quanti post in una pagina, e il valore predefinito se non lo si dice. */
export const MAX_BACHECA_POSTS = 10;

/**
 * Quante persone si possono chiedere in una richiesta sola.
 *
 * Non è una soglia di prodotto: chi ne segue di più fa due richieste. È ciò che
 * tiene la richiesta dentro `MAX_REQUEST_BYTES` — sedici nomi con la loro prova
 * stanno in poco più di un chilobyte.
 */
export const MAX_BACHECA_NAMES = 16;

/** Una prova è base64url di 32 byte: 43 caratteri. Il tetto lascia margine e nient'altro. */
export const MAX_PROOF_LENGTH = 128;

/** How long a declared name may be before it is refused rather than truncated. */
export const MAX_NAME_LENGTH = 120;

/** A bio is a paragraph, not an essay, and the ceiling is what keeps it so on the wire. */
export const MAX_BIO_LENGTH = 500;

/**
 * How many profiles a search may answer with.
 *
 * Low on purpose. A search is not a way to walk somebody's membership: ADR 0020
 * allows listing only the profiles of people who asked to be findable, and a
 * generous page size would turn that permission back into the enumeration the
 * same section forbids.
 */
export const MAX_SEARCH_RESULTS = 20;

export type RequestType =
  | "presentazione"
  | "collegamento"
  | "profilo"
  | "cerca"
  | "segui"
  | "smetti"
  | "stretta"
  | "chiavi"
  | "chiavi-di-firma"
  | "handshake"
  | "handshake-da"
  | "group-info"
  | "mazzo"
  | "segnaposto"
  | "segnaposto-da"
  | "archivio"
  | "composizione"
  | "membri"
  | "bacheca"
  | "immagine"
  | "cuore"
  | "commento"
  | "segnalazioni"
  | "replica";

export interface PresentazioneRequest {
  tipo: "presentazione";
  /** What the calling instance calls itself. Declared, never verified — ADR 0020 §5. */
  nome: string;
}

export interface CollegamentoRequest {
  tipo: "collegamento";
  nome: string;
}

/** Asks for one profile **by name**, which is the only way to ask for one. */
export interface ProfiloRequest {
  tipo: "profilo";
  nome: string;
  /** The username on the far instance. Nothing here enumerates. */
  chi: string;
}

export interface CercaRequest {
  tipo: "cerca";
  nome: string;
  /** Vuoto: «chi c'è», per i suggeriti. */
  termine: string;
}

/**
 * «Una persona di qua vuole seguirne una di là.»
 *
 * `da` è il nome di chi segue **dentro l'istanza che chiede**, ed è dichiarato
 * da lei: l'handshake prova quale istanza parla, non quale persona (ADR 0022
 * §4). Rimandarlo per un follow già accettato è lecito e non cambia niente —
 * è così che chi ha chiesto scopre di essere stato accettato, senza che serva
 * una casella d'ingresso.
 */
export interface SeguiRequest {
  tipo: "segui";
  nome: string;
  /** Chi si vuole seguire, qui. */
  chi: string;
  /** Chi segue, là. */
  da: string;
}

export interface SmettiRequest {
  tipo: "smetti";
  nome: string;
  chi: string;
  da: string;
}

/**
 * «`da`, di qua, tende (o ritira) la mano a `chi`, di là» ([ADR 0053] §3).
 *
 * Come `segui`, si può rimandare senza effetti: è così che chi aveva teso per
 * primo scopre la stretta, perché la risposta dice `stretta` quando anche
 * `chi` aveva teso la sua. Senza follow reciproco la risposta è quella di una
 * persona che non esiste.
 *
 * [ADR 0053]: ../../../../docs/adr/0053-la-stretta-di-mano.md
 */
export interface StrettaRequest {
  tipo: "stretta";
  nome: string;
  chi: string;
  da: string;
  azione: "tendi" | "ritira";
}

export interface StrettaResponse {
  ok: true;
  stato: "tesa" | "stretta";
}

export interface SeguiResponse {
  ok: true;
  /** `in_attesa` per un profilo chiuso, `accettato` per uno aperto. */
  stato: "in_attesa" | "accettato";
  /**
   * La prova della coppia ([ADR 0023] §2), presente solo con `accettato`.
   *
   * Coniata mentre si risponde e conservata di qua solo come hash, quindi
   * questo è l'unico momento in cui il segreto esiste in chiaro sul filo.
   * Un'istanza più vecchia che non lo legge ignora un campo in più e resta
   * compatibile (ADR 0021 §6): perde la lettura, non il follow.
   */
  prova?: string;
}

/**
 * «Fammi leggere queste persone di casa tua.»
 *
 * Per **istanza e non per persona**, che è l'affinamento di [ADR 0023] §1: chi
 * ne segue cinque nella stessa casa fa una connessione e non cinque, e il
 * lavoro diventa proporzionale alle case che si raggiungono.
 *
 */

export interface ChiaviRequest {
  tipo: "chiavi";
  nome: string;
  da: string;
  chi: { nome: string; prova: string };
  destinatario: string;
  /**
   * L'algoritmo che chi chiede si aspetta. Dal ritiro di `ESTIA-E2E-v1`
   * ([ADR 0038](../../../../docs/adr/0038-mls-si-adotta-e-si-comincia-dal-web.md)
   * punto 4) la casa consegna **soltanto** KeyPackage `MLS-P256-v1`, con o
   * senza questo campo: resta perché chi lo manda non riceva un rifiuto.
   */
  algoritmo?: string;
  /**
   * `true`: un KeyPackage per **ciascun** dispositivo del destinatario, non uno
   * solo ([ADR 0040](../../../../docs/adr/0040-un-membro-ha-piu-di-un-dispositivo.md)).
   * Una casa che non lo conosce ne manda uno, ed è comunque una risposta giusta.
   */
  tutti?: boolean;
}

export interface ChiaviResponse {
  ok: true;
  packages: Array<{ id: string; blob: string }>;
}

/**
 * Il registro delle chiavi di firma di un membro di **questa** casa
 * ([ADR 0042](../../../../docs/adr/0042-come-mls-attraversa.md) §1).
 *
 * È la prima delle otto operazioni, e quella su cui poggia l'autenticazione
 * quando un albero MLS contiene membri di più case: chi valida chiede alla casa
 * di Bruno le chiavi di Bruno, perché è l'unica che le sa.
 *
 * **Non porta un dispositivo, non porta una sessione, non porta una data**:
 * porta le chiavi approvate e nient'altro, come la rotta locale da cui nasce.
 * Per la stessa ragione non dice mai «quella persona non esiste» in modo
 * distinguibile da «non ti rispondo» ([ADR 0020](0020-che-cosa-puo-chiedere-un-istanza-che-non-conosciamo.md) §1).
 */
export interface ChiaviDiFirmaRequest {
  tipo: "chiavi-di-firma";
  nome: string;
  /** Di chi si chiedono le chiavi, su questa casa. */
  chi: string;
}

export interface ChiaviDiFirmaResponse {
  ok: true;
  chiavi: Array<{ publicKey: string; algorithm: string }>;
}

/**
 * Una busta di handshake depositata presso la casa che ordina
 * ([ADR 0042](../../../../docs/adr/0042-come-mls-attraversa.md) §3).
 *
 * Chi deposita è la **chiave della connessione**, e non un campo qui dentro
 * ([ADR 0021](0021-la-forma-del-protocollo-fra-istanze.md) §1): è ciò che rende
 * verificabile la regola §2 — si deposita solo dove si ha un membro.
 *
 * Per chi la riceve è una busta opaca con un'epoch, come tutto il resto: mette
 * in fila, non legge.
 */
export interface HandshakeRequest {
  tipo: "handshake";
  nome: string;
  conversazione: string;
  handshake: {
    id: string;
    epoch: number;
    /** `commit` va a tutti; `welcome` soltanto a chi entra. */
    tipoBusta: "commit" | "welcome";
    destinatario?: string;
    busta: string;
    createdAt: string;
  };
}

export interface HandshakeResponse {
  ok: true;
  id: string;
}

/** La coda ordinata da un cursore in poi (ADR 0042 §3). */
export interface HandshakeDaRequest {
  tipo: "handshake-da";
  nome: string;
  conversazione: string;
  dopo?: string;
}

export interface HandshakeDaResponse {
  ok: true;
  handshake: Array<{
    id: string;
    epoch: number;
    tipoBusta: "commit" | "welcome";
    busta: string;
    createdAt: string;
  }>;
  prossimo?: string;
}

/**
 * Lo stato da cui si rientra, presso la casa che ordina
 * ([ADR 0042](../../../../docs/adr/0042-come-mls-attraversa.md) §4 e le
 * risposte del proprietario, decisione 5).
 *
 * `group-info` è il punto di rientro dell'epoch corrente; `mazzo` il mazzo
 * delle chiavi d'archivio avvolto sotto quell'epoch. Stanno **solo** sulla
 * casa che ordina, per la sola epoch corrente: le altre case li chiedono e non
 * li conservano.
 *
 * Un'operazione ciascuno e due azioni dichiarate, invece di quattro tipi: il
 * nome dice **che cosa** si tocca, `azione` dice se lo si legge o lo si
 * deposita, e le due cose non si confondono perché sono due campi.
 */
export type TipoStato = "group-info" | "mazzo";

/**
 * Due istanze dello stesso modulo, una per tipo: con un `tipo` che fosse
 * l'unione dei due, TypeScript non riuscirebbe a escludere la richiesta dagli
 * altri rami dopo averla servita, e il compilatore smetterebbe di dire se un
 * tipo è stato dimenticato.
 */
export type StatoRequest = StatoRequestDi<"group-info"> | StatoRequestDi<"mazzo">;

export interface StatoRequestDi<T extends TipoStato> {
  tipo: T;
  nome: string;
  conversazione: string;
  azione: "leggi" | "deposita";
  /** Solo per `deposita`: il blob opaco e la sua epoch. */
  blob?: string;
  epoch?: number;
}

export interface StatoResponse {
  ok: true;
  /** Assente quando la conversazione non ha ancora quello stato. */
  blob?: string;
  epoch?: number;
  updatedAt?: string;
}

/**
 * Un segnaposto sul filo: i campi che viaggiano di §4.1. `ricevuto_il` no — lo
 * scrive chi riceve — e `casa_custode` nemmeno, perché è la chiave della
 * connessione.
 */
export interface SegnapostoSulFilo {
  id: string;
  /** `username@casa`: la casa dev'essere quella di chi spinge o risponde. */
  mittente: string;
  inviatoIl: string;
  seq: number;
}

/** Quanti segnaposto in un messaggio: sono piccoli, e il cursore fa il resto. */
export const MAX_SEGNAPOSTI = 100;

/** Quante persone di una casa in una conversazione: il tetto dei gruppi e un margine. */
export const MAX_DESTINATARI = 64;

/**
 * La spinta di un segnaposto (ADR 0042 §4.1), o l'annuncio di una
 * conversazione quando l'elenco è vuoto.
 */
export interface SegnapostoRequest {
  tipo: "segnaposto";
  nome: string;
  conversazione: string;
  /** Chi ha scritto, o chi ha creato la conversazione, sulla casa che spinge. */
  da: string;
  /** I membri che abitano sulla casa che riceve. */
  destinatari: string[];
  segnaposti: SegnapostoSulFilo[];
  /**
   * `false` quando chi spinge dichiara di **non** ordinare la conversazione:
   * allora la spinta non la fa nascere presso chi la riceve. Assente vuol dire
   * «la ordino io», che era l'unico caso prima dei gruppi fra tre case.
   */
  ordina?: boolean;
}

export interface SegnapostoResponse {
  ok: true;
}

/** I segnaposto dopo un cursore, con la finestra dichiarata. */
export interface SegnapostoDaRequest {
  tipo: "segnaposto-da";
  nome: string;
  conversazione: string;
  dopo: number;
}

export interface SegnapostoDaResponse {
  ok: true;
  /** La finestra è `[da, a]`: dentro, ciò che non è elencato non esiste. */
  da: number;
  a: number;
  segnaposti: SegnapostoSulFilo[];
  prossimo?: string;
}

/**
 * La visita all'archivio della casa dell'autore (ADR 0043 §2, ADR 0042 §4).
 *
 * Chi chiede nomina le voci per id, cioè quelle di cui ha il segnaposto; chi
 * risponde verifica **adesso** che chi chiede partecipi, e dice quali non ha.
 * La risposta attraversa la casa di chi legge senza essere scritta.
 */
export interface ArchivioRequest {
  tipo: "archivio";
  nome: string;
  conversazione: string;
  ids: string[];
}

export interface ArchivioResponse {
  ok: true;
  voci: Array<{ id: string; chiaveN: number; busta: string; createdAt: string }>;
  /** Ritirate, o mai esistite: chi riceve cancella il segnaposto. */
  assenti: string[];
}

/**
 * La composizione di una conversazione sul filo (M8, [ADR 0042](../../../../docs/adr/0042-come-mls-attraversa.md) §3).
 *
 * La dichiara **la casa che ordina**, e nessun'altra: è la stessa casa che
 * mette in fila i commit, e chi c'è in un gruppo è la cosa che quei commit
 * cambiano. Le persone sono nominate come nella credenziale MLS,
 * `username@casa` (§0).
 */
export interface ComposizioneSulFilo {
  /** Cresce a ogni cambio: chi riceve tiene solo la più alta. */
  versione: number;
  tipo: "diretta" | "gruppo";
  nome: string | null;
  membri: Array<{ chi: string; ruolo: "creatore" | "amministratore" | "membro"; dal: string }>;
  /** Chi è stato tolto o è uscito. `da` è chi l'ha tolto: lui stesso, se è uscito. */
  rimossi: Array<{ chi: string; il: string; da: string }>;
  /**
   * Solo in un successore: il gruppo che continua, e chi l'ha traslocato
   * (ADR 0042 §3, «Il trasloco», punto 4). Un campo in più e non
   * un'operazione: una casa che non lo conosce lo ignora, e per lei il
   * successore è un gruppo come un altro.
   */
  continua?: {
    conversazione: string;
    nome: string;
    epoch: number;
    da: string;
    il: string;
    casaPersa: string;
    casaPersaDal: string;
  };
}

/** Quanti rimossi in una composizione: i più recenti. */
export const MAX_RIMOSSI = 256;

/**
 * `composizione`: la nona operazione.
 *
 * `leggi` la chiede una casa che custodisce qualcosa della conversazione — ha
 * dentro un membro, o ce l'aveva — alla casa che ordina. `annuncia` è la casa
 * che ordina a dirla, senza aspettare che qualcuno la chieda: alla nascita del
 * gruppo e a ogni cambio. Un'operazione e due azioni dichiarate, come
 * `group-info` e `mazzo`.
 */
export interface ComposizioneRequest {
  tipo: "composizione";
  nome: string;
  conversazione: string;
  azione: "leggi" | "annuncia";
  /** Solo per `annuncia`. */
  composizione?: ComposizioneSulFilo;
}

export interface ComposizioneResponse {
  ok: true;
  /** Solo in risposta a `leggi`. */
  composizione?: ComposizioneSulFilo;
}

/**
 * `membri`: la decima operazione. Un cambio di composizione chiesto alla casa
 * che ordina **a nome di un proprio membro**.
 *
 * Chi chiede è la chiave della connessione, e `da` è un nome **su quella
 * casa**: una casa parla per i suoi e per nessun altro (ADR 0021 §1). Che cosa
 * quel membro possa fare lo decide chi ordina, guardando il suo ruolo.
 */
export interface MembriRequest {
  tipo: "membri";
  nome: string;
  conversazione: string;
  azione: "aggiungi" | "togli" | "esci" | "nomina";
  /** Chi lo chiede, sulla casa che manda la richiesta. */
  da: string;
  /** `username@casa` di chi entra, esce di forza o cambia ruolo. Non per `esci`. */
  chi?: string;
  /** Solo per `nomina`. */
  ruolo?: "amministratore" | "membro";
}

/**
 * `fatto: false` è un no che viene **dalle regole del gruppo** — non sei
 * amministratore, il gruppo è pieno — e porta il suo motivo: lo sente soltanto
 * una casa che ha già passato §2, e le serve per dirlo a chi ha chiesto. Il
 * rifiuto di §2 resta un errore, uno solo per i tre casi.
 */
export interface MembriResponse {
  ok: true;
  fatto: boolean;
  motivo?: string;
  composizione?: ComposizioneSulFilo;
}

/** Quante voci in una visita: una pagina di chat, e la risposta sta nel tetto. */
export const MAX_VOCI_PER_VISITA = 32;

/** Il tetto di una risposta di `archivio`: le voci di una visita, con margine. */
export const MAX_ARCHIVIO_BYTES = MAX_HANDSHAKE_BYTES;

/**
 * Chiede una pagina della bacheca di un profilo ([ADR 0023] §2).
 *
 * Non enumera e non può diventarlo: si chiede **per nome**, come `profilo`, e
 * un nome che non si conosce non si può chiedere. Il permesso non viene dal
 * nome ma dalla `prova`, che si usa e non si asserisce.
 */
export interface BachecaRequest {
  tipo: "bacheca";
  nome: string;
  /** Chi legge, **là**. Dichiarato, come `da` in `segui`: non autorizza niente. */
  da: string;
  chi: { nome: string; prova: string }[];
  /** L'istante prima del quale si vogliono i post. Assente vuol dire «i più recenti». */
  prima?: string;
  quanti?: number;
}

/**
 * I metadati di una fotografia sul filo, **senza i byte**.
 *
 * I byte viaggiano in `immagine` ([ADR 0023] §4), una per volta e solo se
 * qualcuno le guarda. Mettere qui id, misure e dimensione serve a due cose:
 * disegnare il posto giusto nel feed prima che i byte arrivino, e lasciare a
 * chi legge il modo di rifiutare un originale troppo grande **prima** di
 * chiederlo — il tetto è il suo `media.maxBytes`, non quello di chi ha scritto.
 */
export interface FotoRemota {
  id: string;
  larghezza: number;
  altezza: number;
  miniaturaLarghezza: number;
  miniaturaAltezza: number;
  descrizione: string;
  /** Dimensione dell'originale in byte. */
  byte: number;
}

/**
 * Un post che attraversa.
 *
 * Porta i **metadati** delle immagini e non i byte: quelli viaggiano in un
 * messaggio loro ([ADR 0023] §4), una per volta e solo se qualcuno le guarda.
 * Dirne l'esistenza non è un dettaglio — un post che si presenta senza le
 * proprie fotografie e senza dire che ne ha sarebbe un post diverso da quello
 * scritto.
 */
export interface PostRemoto {
  id: string;
  /** Chi l'ha scritto, in casa propria. */
  utente: string;
  nome: string;
  testo: string;
  quando: string;
  modificato?: string;
  immagini: FotoRemota[];
  /**
   * Quanti cuori ha, e se c'è il tuo ([ADR 0025] §3).
   *
   * **Opzionali, e non per pigrizia**: sono i due campi che un'istanza che
   * parla una versione più vecchia non manda. In loro assenza il cuore non
   * si disegna e non si finge disegnabile — è ADR 0021 §6, un campo nuovo che
   * chi non lo conosce ignora senza rompersi.
   *
   * `mioCuore` è calcolato **contro la prova con cui si sta chiedendo**, che
   * identifica già la coppia: da cui il fatto che chi mette il cuore non deve
   * conservare niente in casa propria, e non può quindi ritrovarsi a dire una
   * cosa diversa da chi il cuore lo custodisce.
   */
  cuori?: number;
  mioCuore?: boolean;
}

export interface BachecaResponse {
  ok: true;
  post: PostRemoto[];
}

/**
 * «Dammi questa fotografia, una sola.»
 *
 * Stessa prova della bacheca ([ADR 0023] §2 e §4): si usa e non si asserisce.
 * `maxBytes` lo mette **chi legge**, col proprio limite: un'immagine più grande
 * non si scarica, e lo si dice, invece di troncarla o di fidarsi del limite
 * dell'altra casa.
 */
export interface ImmagineRequest {
  tipo: "immagine";
  nome: string;
  da: string;
  chi: { nome: string; prova: string };
  id: string;
  variante: "originale" | "miniatura";
  maxBytes: number;
}

export interface ImmagineResponse {
  ok: true;
  mediaType: string;
  /** I byte, in base64: il protocollo resta un messaggio JSON per stream. */
  contenuto: string;
}

export interface SmettiResponse {
  ok: true;
}

/**
 * «Questo post mi piace.» Oppure: «non più.»
 *
 * Il settimo messaggio ([ADR 0025] §1), e la cosa da capire per prima è che
 * **non è una notifica spinta.** È una richiesta che parte da chi ha appena
 * premuto un pulsante: una domanda, una risposta, uno stream, come tutto il
 * resto di ADR 0021. L'avviso vuoto che quel documento rimanda a una decisione
 * sua servirebbe a **svegliare** un'istanza che non sta chiedendo niente; qui
 * nessuno dorme.
 *
 * `stato` invece di due messaggi — uno per mettere e uno per togliere —
 * perché togliere è la stessa decisione al contrario, e due messaggi
 * vorrebbero due percorsi di autorizzazione da tenere allineati per sempre.
 *
 * Il permesso è la stessa `prova` della bacheca, sentinella dei profili
 * pubblici compresa ([ADR 0025] §2): chi può leggere un post può mettergli un
 * cuore, e non serve inventare un secondo permesso per la stessa relazione.
 */
export interface CuoreRequest {
  tipo: "cuore";
  nome: string;
  /** Chi mette il cuore, **là**. Dichiarato, come `da` in `segui`. */
  da: string;
  chi: { nome: string; prova: string };
  /** Il post, in casa di chi l'ha scritto. */
  post: string;
  stato: boolean;
}

/**
 * Il conteggio torna indietro, e non è cortesia: chi ha appena premuto deve
 * poter disegnare il numero giusto senza richiedere tutta la bacheca, e il
 * numero giusto lo conosce solo chi lo custodisce.
 */
export interface CuoreResponse {
  ok: true;
  cuori: number;
  mio: boolean;
}

export interface CommentoRequest {
  tipo: "commento";
  nome: string;
  da: string;
  chi: { nome: string; prova: string };
  post: string;
  commentoId: string;
  stato: boolean;
}

export interface CommentoResponse {
  ok: true;
}

export interface CommentoRemoto {
  id: string;
  utente: string;
  nome: string;
  testo: string;
  quando: string;
  parentId: string | null;
  remoteInstanceKey?: string;
  remoteCommentId?: string;
  remoteUsername?: string;
}

export interface DettaglioPostRequest {
  tipo: "dettaglio-post";
  nome: string;
  da: string;
  chi: { nome: string; prova: string };
  post: string;
}

export interface DettaglioPostResponse {
  ok: true;
  post: PostRemoto;
  commenti: CommentoRemoto[];
}

/**
 * Le due categorie di [ADR 0047] Decisione 2, che non si mescolano mai.
 * «Non autentica» afferma un fatto controllabile, «non gradita» un'opinione.
 */
export const CATEGORIE_SEGNALAZIONE = ["non_autentica", "non_gradita"] as const;

export type CategoriaSegnalazione = (typeof CATEGORIE_SEGNALAZIONE)[number];

/** Quanti motivi per categoria in una risposta ([ADR 0049] Decisione 3). */
export const MAX_MOTIVI_PER_CATEGORIA = 3;

/** Quanto è lungo un motivo, al massimo ([ADR 0049] Decisione 3). */
export const MAX_MOTIVO_LENGTH = 400;

/** Quanto è lunga la replica di un'istanza alle segnalazioni su di sé. */
export const MAX_REPLICA_LENGTH = 1000;

/**
 * «Che cosa dicono i tuoi membri di questa istanza?» ([ADR 0049] Decisione 1).
 *
 * Sempre su **una chiave** che chi chiede sa già nominare: non esiste la
 * domanda «dammi tutte le segnalazioni che hai» ([ADR 0020] §1).
 */
export interface SegnalazioniRequest {
  tipo: "segnalazioni";
  nome: string;
  /** La chiave dell'istanza di cui si chiede. */
  istanza: string;
}

/**
 * Una segnalazione come attraversa il filo: **mai chi l'ha scritta**, e la
 * data al mese ([ADR 0047] Decisione 6, [ADR 0049] Decisione 2).
 */
export interface SegnalazioneSulFilo {
  categoria: CategoriaSegnalazione;
  motivo: string;
  /** `AAAA-MM`. */
  mese: string;
}

export interface SegnalazioniResponse {
  ok: true;
  segnalazioni: SegnalazioneSulFilo[];
}

/** «Che cosa rispondi alle segnalazioni su di te?» */
export interface ReplicaRequest {
  tipo: "replica";
  nome: string;
}

export interface ReplicaResponse {
  ok: true;
  /** Assente se questa istanza non ha scritto una replica. */
  replica?: { testo: string; mese: string };
}

export type ProtocolRequest =
  | PresentazioneRequest
  | CollegamentoRequest
  | ProfiloRequest
  | CercaRequest
  | SeguiRequest
  | SmettiRequest
  | StrettaRequest
  | ChiaviRequest
  | ChiaviDiFirmaRequest
  | HandshakeRequest
  | HandshakeDaRequest
  | StatoRequest
  | SegnapostoRequest
  | SegnapostoDaRequest
  | ArchivioRequest
  | ComposizioneRequest
  | MembriRequest
  | BachecaRequest
  | ImmagineRequest
  | CuoreRequest
  | CommentoRequest
  | DettaglioPostRequest
  | SegnalazioniRequest
  | ReplicaRequest;

/**
 * A profile as it crosses the wire.
 *
 * `pubblico` is the person's own choice about showing posts on the profile
 * page (not about appearing in search — anyone on EstiaNet is searchable).
 * The far side needs it to decide whether a visit without a follow should
 * still load the board.
 */
export interface ProfiloRemoto {
  utente: string;
  nome: string;
  bio: string;
  pubblico: boolean;
}

/**
 * A search answers with names and nothing else.
 *
 * Not a size optimisation: a result list is a place where the whole membership
 * of an instance could leak a page at a time, so it carries the minimum needed
 * to click through — and the profile itself is fetched by name afterwards.
 */
export interface ProfiloSintetico {
  utente: string;
  nome: string;
}

export interface ProfiloResponse {
  ok: true;
  profilo: ProfiloRemoto;
}

export interface CercaResponse {
  ok: true;
  profili: ProfiloSintetico[];
}

/**
 * How this instance sees the other one. Sent back so the far side can show a
 * relationship instead of guessing at it.
 *
 * `bloccata` is absent on purpose: a blocked instance is refused before any
 * request is read, so there is nobody to tell.
 */
export type RelationshipView =
  "sconosciuta" | "richiesta-inviata" | "richiesta-ricevuta" | "in-contatto" | "collegata";

export interface PresentazioneResponse {
  ok: true;
  nome: string;
  stato: RelationshipView;
  /**
   * Il relay della comunità che chi risponde usa, e chi lo gestisce
   * ([ADR 0045] §3). Solo verso una Casa **collegata**, e solo se ne usa uno
   * adottato. È un suggerimento: chi lo riceve lo mostra all'amministratore e
   * non lo adotta mai da solo. Campo facoltativo, quindi `estia/1` resta
   * `estia/1`: una Casa che non lo conosce lo ignora.
   */
  relay?: { url: string; gestore: string };
}

export interface CollegamentoResponse {
  ok: true;
  stato: "in-attesa" | "collegata";
}

export interface ErrorResponse {
  ok: false;
  /** Stable, meant for the program. */
  codice: ErrorCode;
  /** A sentence, meant for a person. */
  messaggio: string;
}

/**
 * `richiesta_sconosciuta` is what makes ADR 0021 §6 work: a version that
 * gained a request type gets an orderly no from one that has not, rather than a
 * transport error.
 */
/**
 * `non_trovato` answers both «there is nobody by that name» and «there is, and
 * they are not in the network». One code for the two, deliberately: telling them
 * apart would rebuild enumeration one question at a time, which is how a rule
 * like ADR 0020 §1 actually gets walked around.
 */
export type ErrorCode =
  | "richiesta_sconosciuta"
  | "non_collegata"
  | "non_trovato"
  | "troppe_richieste"
  | "troppo_grande"
  | "malformata"
  /**
   * Chi deposita è indietro: lo stato presente ha un'epoch più alta. Non è un
   * guasto, è la regola dell'epoch che non torna indietro, e chi riceve questo
   * codice si aggiorna e riprova.
   */
  | "epoch_superata"
  | "interna";

export type ProtocolResponse =
  | PresentazioneResponse
  | CollegamentoResponse
  | ProfiloResponse
  | CercaResponse
  | SeguiResponse
  | SmettiResponse
  | StrettaResponse
  | ChiaviResponse
  | ChiaviDiFirmaResponse
  | HandshakeResponse
  | HandshakeDaResponse
  | StatoResponse
  | SegnapostoResponse
  | SegnapostoDaResponse
  | ArchivioResponse
  | ComposizioneResponse
  | MembriResponse
  | BachecaResponse
  | ImmagineResponse
  | CuoreResponse
  | CommentoResponse
  | DettaglioPostResponse
  | SegnalazioniResponse
  | ReplicaResponse
  | ErrorResponse;

const encoder = new TextEncoder();
const decoder = new TextDecoder();

export function errorResponse(codice: ErrorCode, messaggio: string): ErrorResponse {
  return { codice, messaggio, ok: false };
}

/** Writes one message and closes the writing half, which is what ends a request. */
export async function writeMessage(stream: IrohStream, message: unknown): Promise<void> {
  await stream.send.writeAll(Array.from(encoder.encode(JSON.stringify(message))));
  await stream.send.finish();
}

/**
 * Reads at most `limit` bytes and only then tries to make sense of them.
 *
 * Returns `undefined` rather than throwing on anything malformed: a caller
 * deciding what to do about a bad message should not also be handling
 * exceptions from three different layers.
 */
export async function readMessage(stream: IrohStream, limit: number): Promise<unknown | undefined> {
  try {
    const bytes = await stream.recv.readToEnd(limit);

    return JSON.parse(decoder.decode(Uint8Array.from(bytes)));
  } catch {
    return undefined;
  }
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}

/** Bounded text, or nothing. Never throws, never truncates silently. */
function readShortText(value: unknown, limit: number): string | undefined {
  if (typeof value !== "string") {
    return undefined;
  }

  const text = value.trim();

  return text.length === 0 || text.length > limit ? undefined : text;
}

/** A declared name, or nothing. Never throws, never truncates silently. */
function readName(value: unknown): string | undefined {
  if (typeof value !== "string") {
    return undefined;
  }

  const name = value.trim();

  return name.length === 0 || name.length > MAX_NAME_LENGTH ? undefined : name;
}

/**
 * Turns bytes that arrived from somebody unknown into one of the shapes this
 * version understands, or into the reason it could not.
 *
 * Unknown fields are ignored rather than refused (ADR 0021 §6): that is what
 * lets a later version add one without every house in Italy updating on the
 * same weekend.
 */
/**
 * Una richiesta di bacheca, o la ragione per cui non lo è.
 *
 * Ogni tetto viene applicato **prima** di allocare qualcosa in proporzione a
 * ciò che l'altra parte ha deciso di mandare: il numero di nomi, la lunghezza
 * di ciascuno, la dimensione della prova. È la stessa regola che ADR 0021
 * applica al messaggio intero, un piano più in basso.
 */
function parseBacheca(
  value: Record<string, unknown>,
  nome: string,
): { request?: BachecaRequest; error?: ErrorResponse } {
  const da = readShortText(value.da, MAX_NAME_LENGTH);

  if (da === undefined) {
    return { error: errorResponse("malformata", "Manca il nome di chi legge.") };
  }

  if (!Array.isArray(value.chi) || value.chi.length === 0) {
    return { error: errorResponse("malformata", "Manca l'elenco di chi si vuole leggere.") };
  }

  if (value.chi.length > MAX_BACHECA_NAMES) {
    return {
      error: errorResponse(
        "malformata",
        `Una richiesta sola non può chiedere più di ${String(MAX_BACHECA_NAMES)} persone.`,
      ),
    };
  }

  const chi: { nome: string; prova: string }[] = [];

  for (const voce of value.chi) {
    if (!isRecord(voce)) {
      return { error: errorResponse("malformata", "Un elemento dell'elenco non è un oggetto.") };
    }

    const chiNome = readShortText(voce.nome, MAX_NAME_LENGTH);
    const prova = readShortText(voce.prova, MAX_PROOF_LENGTH);

    if (chiNome === undefined || prova === undefined) {
      return { error: errorResponse("malformata", "Un elemento dell'elenco è incompleto.") };
    }

    chi.push({ nome: chiNome, prova });
  }

  const prima = readShortText(value.prima, MAX_NAME_LENGTH);
  // Un numero fuori scala non è un errore da restituire: è una preferenza che
  // non si può soddisfare, e il tetto la riporta dentro senza dire di no.
  const quanti =
    typeof value.quanti === "number" && Number.isInteger(value.quanti) && value.quanti > 0
      ? Math.min(value.quanti, MAX_BACHECA_POSTS)
      : MAX_BACHECA_POSTS;

  return {
    request: {
      chi,
      da,
      nome,
      quanti,
      tipo: "bacheca",
      ...(prima === undefined ? {} : { prima }),
    },
  };
}

/**
 * Una richiesta di immagine, o la ragione per cui non lo è.
 *
 * `maxBytes` deve essere un intero positivo: senza di esso chi risponde non
 * saprebbe dove tagliare, e mandare i byte «e basta» sarebbe fidarsi del
 * limite di un'altra macchina ([ADR 0023] §4).
 */
function parseImmagine(
  value: Record<string, unknown>,
  nome: string,
): { request?: ImmagineRequest; error?: ErrorResponse } {
  const da = readShortText(value.da, MAX_NAME_LENGTH);

  if (da === undefined) {
    return { error: errorResponse("malformata", "Manca il nome di chi legge.") };
  }

  if (!isRecord(value.chi)) {
    return { error: errorResponse("malformata", "Manca chi autorizza la lettura.") };
  }

  const chiNome = readShortText(value.chi.nome, MAX_NAME_LENGTH);
  const prova = readShortText(value.chi.prova, MAX_PROOF_LENGTH);

  if (chiNome === undefined || prova === undefined) {
    return { error: errorResponse("malformata", "La prova della lettura è incompleta.") };
  }

  const id = readShortText(value.id, MAX_NAME_LENGTH);

  if (id === undefined) {
    return { error: errorResponse("malformata", "Manca l'identificativo dell'immagine.") };
  }

  if (value.variante !== "originale" && value.variante !== "miniatura") {
    return { error: errorResponse("malformata", "La variante deve essere originale o miniatura.") };
  }

  if (
    typeof value.maxBytes !== "number" ||
    !Number.isInteger(value.maxBytes) ||
    value.maxBytes <= 0
  ) {
    return { error: errorResponse("malformata", "Manca il tetto di chi legge.") };
  }

  return {
    request: {
      chi: { nome: chiNome, prova },
      da,
      id,
      maxBytes: value.maxBytes,
      nome,
      tipo: "immagine",
      variante: value.variante,
    },
  };
}

/**
 * Un cuore, o la ragione per cui non lo è ([ADR 0025] §1).
 *
 * `stato` deve essere un booleano vero e non un valore che ci somiglia: senza
 * di lui non si saprebbe se si sta mettendo o togliendo, e indovinarlo
 * significherebbe togliere un cuore a chi voleva metterlo.
 */
function parseCuore(
  value: Record<string, unknown>,
  nome: string,
): { request?: CuoreRequest; error?: ErrorResponse } {
  const da = readShortText(value.da, MAX_NAME_LENGTH);

  if (da === undefined) {
    return { error: errorResponse("malformata", "Manca il nome di chi mette il cuore.") };
  }

  if (!isRecord(value.chi)) {
    return { error: errorResponse("malformata", "Manca chi autorizza il cuore.") };
  }

  const chiNome = readShortText(value.chi.nome, MAX_NAME_LENGTH);
  const prova = readShortText(value.chi.prova, MAX_PROOF_LENGTH);

  if (chiNome === undefined || prova === undefined) {
    return { error: errorResponse("malformata", "La prova del cuore è incompleta.") };
  }

  const post = readShortText(value.post, MAX_NAME_LENGTH);

  if (post === undefined) {
    return { error: errorResponse("malformata", "Manca l'identificativo del post.") };
  }

  if (typeof value.stato !== "boolean") {
    return { error: errorResponse("malformata", "Manca se il cuore si mette o si toglie.") };
  }

  return {
    request: { chi: { nome: chiNome, prova }, da, nome, post, stato: value.stato, tipo: "cuore" },
  };
}

function parseCommento(
  value: Record<string, unknown>,
  nome: string,
): { request?: CommentoRequest; error?: ErrorResponse } {
  const da = readShortText(value.da, MAX_NAME_LENGTH);

  if (da === undefined) {
    return { error: errorResponse("malformata", "Manca il nome di chi scrive il commento.") };
  }

  if (!isRecord(value.chi)) {
    return { error: errorResponse("malformata", "Manca chi autorizza il commento.") };
  }

  const chiNome = readShortText(value.chi.nome, MAX_NAME_LENGTH);
  const prova = readShortText(value.chi.prova, MAX_PROOF_LENGTH);

  if (chiNome === undefined || prova === undefined) {
    return { error: errorResponse("malformata", "La prova del commento è incompleta.") };
  }

  const post = readShortText(value.post, MAX_NAME_LENGTH);

  if (post === undefined) {
    return { error: errorResponse("malformata", "Manca l'identificativo del post.") };
  }

  const commentoId = readShortText(value.commentoId, MAX_NAME_LENGTH);

  if (commentoId === undefined) {
    return { error: errorResponse("malformata", "Manca l'identificativo del commento remoto.") };
  }

  if (typeof value.stato !== "boolean") {
    return {
      error: errorResponse("malformata", "Manca lo stato del commento (attivo o rimosso)."),
    };
  }

  return {
    request: {
      chi: { nome: chiNome, prova },
      da,
      nome,
      post,
      commentoId,
      stato: value.stato,
      tipo: "commento",
    },
  };
}

function parseDettaglioPost(
  value: Record<string, unknown>,
  nome: string,
): { request?: DettaglioPostRequest; error?: ErrorResponse } {
  const da = readShortText(value.da, MAX_NAME_LENGTH);

  if (da === undefined) {
    return { error: errorResponse("malformata", "Manca il nome di chi legge.") };
  }

  if (!isRecord(value.chi)) {
    return { error: errorResponse("malformata", "Manca chi autorizza la lettura.") };
  }

  const chiNome = readShortText(value.chi.nome, MAX_NAME_LENGTH);
  const prova = readShortText(value.chi.prova, MAX_PROOF_LENGTH);

  if (chiNome === undefined || prova === undefined) {
    return { error: errorResponse("malformata", "La prova della lettura è incompleta.") };
  }

  const post = readShortText(value.post, MAX_NAME_LENGTH);

  if (post === undefined) {
    return { error: errorResponse("malformata", "Manca l'identificativo del post.") };
  }

  return {
    request: {
      chi: { nome: chiNome, prova },
      da,
      nome,
      post,
      tipo: "dettaglio-post",
    },
  };
}

function parseChiavi(
  value: Record<string, unknown>,
  nome: string,
): { request?: ChiaviRequest; error?: ErrorResponse } {
  const da = readShortText(value.da, MAX_NAME_LENGTH);
  if (da === undefined) {
    return { error: errorResponse("malformata", "Manca il nome di chi richiede le chiavi.") };
  }
  if (!isRecord(value.chi)) {
    return { error: errorResponse("malformata", "Manca chi autorizza la richiesta delle chiavi.") };
  }
  const chiNome = readShortText(value.chi.nome, MAX_NAME_LENGTH);
  const prova = readShortText(value.chi.prova, MAX_PROOF_LENGTH);
  if (chiNome === undefined || prova === undefined) {
    return {
      error: errorResponse("malformata", "La prova della richiesta delle chiavi è incompleta."),
    };
  }
  const destinatario = readShortText(value.destinatario, MAX_NAME_LENGTH);
  if (destinatario === undefined) {
    return {
      error: errorResponse("malformata", "Manca il destinatario di cui richiedere le chiavi."),
    };
  }

  const algoritmo =
    value.algoritmo === undefined ? undefined : readShortText(value.algoritmo, MAX_NAME_LENGTH);

  return {
    request: {
      chi: { nome: chiNome, prova },
      da,
      destinatario,
      nome,
      tipo: "chiavi",
      ...(algoritmo === undefined ? {} : { algoritmo }),
      ...(value.tutti === true ? { tutti: true } : {}),
    },
  };
}

/** Un segnaposto sul filo, o niente. Pubblica perché la usa anche chi riceve. */
export function leggiSegnaposto(value: unknown): SegnapostoSulFilo | undefined {
  if (!isRecord(value)) {
    return undefined;
  }

  const id = readShortText(value.id, MAX_NAME_LENGTH);
  const mittente = readShortText(value.mittente, MAX_NAME_LENGTH * 4);
  const inviatoIl = readShortText(value.inviatoIl, MAX_NAME_LENGTH);
  if (id === undefined || mittente === undefined || inviatoIl === undefined) {
    return undefined;
  }

  // Sono campi che finiscono nel database di chi riceve: «un testo corto» non
  // basta ([`forma.ts`](../messaggi/forma.ts)). Un id è un id, un mittente è
  // `nome@casa`, una data è un istante.
  if (!idDiVoce(id) || !indirizzoValido(mittente) || !istanteValido(inviatoIl)) {
    return undefined;
  }

  if (typeof value.seq !== "number" || !Number.isInteger(value.seq) || value.seq < 1) {
    return undefined;
  }

  return { id, inviatoIl, mittente, seq: value.seq };
}

function parseSegnaposto(
  value: Record<string, unknown>,
  nome: string,
): { request?: SegnapostoRequest; error?: ErrorResponse } {
  const conversazione = readShortText(value.conversazione, MAX_NAME_LENGTH);
  const da = readShortText(value.da, MAX_NAME_LENGTH);
  if (conversazione === undefined || da === undefined) {
    return { error: errorResponse("malformata", "Mancano la conversazione o chi scrive.") };
  }

  if (
    !Array.isArray(value.destinatari) ||
    value.destinatari.length > MAX_DESTINATARI ||
    !Array.isArray(value.segnaposti) ||
    value.segnaposti.length > MAX_SEGNAPOSTI
  ) {
    return { error: errorResponse("malformata", "Destinatari o segnaposto non validi.") };
  }

  const destinatari = value.destinatari.map((d) => readShortText(d, MAX_NAME_LENGTH));
  const segnaposti = value.segnaposti.map(leggiSegnaposto);
  if (
    !nomeValido(da) ||
    destinatari.some((d) => d === undefined || !nomeValido(d)) ||
    segnaposti.some((v) => v === undefined)
  ) {
    return { error: errorResponse("malformata", "Destinatari o segnaposto non validi.") };
  }

  if (value.ordina !== undefined && typeof value.ordina !== "boolean") {
    return { error: errorResponse("malformata", "Chi ordina si dice con sì o no.") };
  }

  return {
    request: {
      conversazione,
      da,
      destinatari: destinatari as string[],
      nome,
      segnaposti: segnaposti as SegnapostoSulFilo[],
      tipo: "segnaposto",
      ...(value.ordina === undefined ? {} : { ordina: value.ordina }),
    },
  };
}

/** Un indirizzo `username@casa` — un nome utente e una chiave — o niente. */
function leggiIndirizzo(value: unknown): string | undefined {
  const testo = readShortText(value, MAX_NAME_LENGTH * 4);

  return testo === undefined || !indirizzoValido(testo) ? undefined : testo;
}

/** Un istante UTC che esiste, o niente. */
function leggiIstante(value: unknown): string | undefined {
  const testo = readShortText(value, MAX_NAME_LENGTH);

  return testo === undefined || !istanteValido(testo) ? undefined : testo;
}

const RUOLI_SUL_FILO = ["creatore", "amministratore", "membro"] as const;

/**
 * Una composizione sul filo, o niente. Pubblica perché la rilegge anche chi la
 * riceve in una risposta: quello che torna da un'altra casa si controlla come
 * quello che arriva.
 *
 * Tutta o niente: un membro malformato rende malformata la composizione, che
 * non si applica a metà — applicarla a metà vorrebbe dire togliere qualcuno
 * perché il suo nome era scritto male.
 */
export function leggiComposizione(value: unknown): ComposizioneSulFilo | undefined {
  if (!isRecord(value)) {
    return undefined;
  }

  if (
    typeof value.versione !== "number" ||
    !Number.isInteger(value.versione) ||
    value.versione < 1
  ) {
    return undefined;
  }

  if (value.tipo !== "diretta" && value.tipo !== "gruppo") {
    return undefined;
  }

  const nome = value.nome === null ? null : readShortText(value.nome, MAX_NAME_LENGTH);
  if (nome === undefined) {
    return undefined;
  }

  if (
    !Array.isArray(value.membri) ||
    value.membri.length > MAX_DESTINATARI ||
    !Array.isArray(value.rimossi) ||
    value.rimossi.length > MAX_RIMOSSI
  ) {
    return undefined;
  }

  const membri: ComposizioneSulFilo["membri"] = [];
  for (const voce of value.membri as unknown[]) {
    if (!isRecord(voce)) {
      return undefined;
    }

    const chi = leggiIndirizzo(voce.chi);
    const dal = leggiIstante(voce.dal);
    const ruolo = RUOLI_SUL_FILO.find((r) => r === voce.ruolo);
    if (chi === undefined || dal === undefined || ruolo === undefined) {
      return undefined;
    }

    membri.push({ chi, dal, ruolo });
  }

  const rimossi: ComposizioneSulFilo["rimossi"] = [];
  for (const voce of value.rimossi as unknown[]) {
    if (!isRecord(voce)) {
      return undefined;
    }

    const chi = leggiIndirizzo(voce.chi);
    const da = leggiIndirizzo(voce.da);
    const il = leggiIstante(voce.il);
    if (chi === undefined || da === undefined || il === undefined) {
      return undefined;
    }

    rimossi.push({ chi, da, il });
  }

  const continua = value.continua === undefined ? undefined : leggiContinua(value.continua);
  if (value.continua !== undefined && continua === undefined) {
    return undefined;
  }

  return {
    membri,
    nome,
    rimossi,
    tipo: value.tipo,
    versione: value.versione,
    ...(continua === undefined ? {} : { continua }),
  };
}

/** La dichiarazione di un successore, o niente: come il resto, tutta o niente. */
function leggiContinua(value: unknown): ComposizioneSulFilo["continua"] {
  if (!isRecord(value)) {
    return undefined;
  }

  const conversazione = readShortText(value.conversazione, MAX_NAME_LENGTH);
  // Il nome di prima può essere vuoto: si ripete com'era, non si pretende.
  const nome =
    typeof value.nome === "string" && value.nome.length <= MAX_NAME_LENGTH ? value.nome : undefined;
  const da = leggiIndirizzo(value.da);
  const il = leggiIstante(value.il);
  const casaPersaDal = leggiIstante(value.casaPersaDal);
  if (
    conversazione === undefined ||
    nome === undefined ||
    da === undefined ||
    il === undefined ||
    casaPersaDal === undefined ||
    typeof value.epoch !== "number" ||
    !Number.isSafeInteger(value.epoch) ||
    value.epoch < 0 ||
    typeof value.casaPersa !== "string" ||
    !/^[0-9a-f]{64}$/u.test(value.casaPersa)
  ) {
    return undefined;
  }

  return {
    casaPersa: value.casaPersa,
    casaPersaDal,
    conversazione,
    da,
    epoch: value.epoch,
    il,
    nome,
  };
}

function parseComposizione(
  value: Record<string, unknown>,
  nome: string,
): { request?: ComposizioneRequest; error?: ErrorResponse } {
  const conversazione = readShortText(value.conversazione, MAX_NAME_LENGTH);
  if (conversazione === undefined) {
    return { error: errorResponse("malformata", "Manca la conversazione.") };
  }

  if (value.azione === "leggi") {
    return { request: { azione: "leggi", conversazione, nome, tipo: "composizione" } };
  }

  if (value.azione !== "annuncia") {
    return { error: errorResponse("malformata", "Una composizione si legge o si annuncia.") };
  }

  const composizione = leggiComposizione(value.composizione);
  return composizione === undefined
    ? { error: errorResponse("malformata", "Composizione non valida.") }
    : { request: { azione: "annuncia", composizione, conversazione, nome, tipo: "composizione" } };
}

function parseMembri(
  value: Record<string, unknown>,
  nome: string,
): { request?: MembriRequest; error?: ErrorResponse } {
  const conversazione = readShortText(value.conversazione, MAX_NAME_LENGTH);
  const da = readShortText(value.da, MAX_NAME_LENGTH);
  if (conversazione === undefined || da === undefined || !nomeValido(da)) {
    return { error: errorResponse("malformata", "Mancano la conversazione o chi chiede.") };
  }

  const base = { conversazione, da, nome, tipo: "membri" as const };

  if (value.azione === "esci") {
    return { request: { ...base, azione: "esci" } };
  }

  const chi = leggiIndirizzo(value.chi);
  if (chi === undefined) {
    return { error: errorResponse("malformata", "Manca la persona di cui si chiede il cambio.") };
  }

  if (value.azione === "aggiungi" || value.azione === "togli") {
    return { request: { ...base, azione: value.azione, chi } };
  }

  if (value.azione === "nomina" && (value.ruolo === "amministratore" || value.ruolo === "membro")) {
    return { request: { ...base, azione: "nomina", chi, ruolo: value.ruolo } };
  }

  return { error: errorResponse("malformata", "Cambio di composizione non valido.") };
}

function parseStato(
  value: Record<string, unknown>,
  nome: string,
  tipo: TipoStato,
): { request?: StatoRequest; error?: ErrorResponse } {
  const conversazione = readShortText(value.conversazione, MAX_NAME_LENGTH);
  if (conversazione === undefined) {
    return { error: errorResponse("malformata", "Manca la conversazione.") };
  }

  if (value.azione === "leggi") {
    return { request: { azione: "leggi", conversazione, nome, tipo } as StatoRequest };
  }

  if (value.azione !== "deposita") {
    return { error: errorResponse("malformata", "L'azione è «leggi» o «deposita».") };
  }

  if (typeof value.epoch !== "number" || !Number.isInteger(value.epoch) || value.epoch < 0) {
    return { error: errorResponse("malformata", "L'epoch è un intero.") };
  }

  if (
    typeof value.blob !== "string" ||
    value.blob.length === 0 ||
    value.blob.length > MAX_BUSTA_BYTES
  ) {
    return { error: errorResponse("malformata", "Stato non valido o troppo grande.") };
  }

  return {
    request: {
      azione: "deposita",
      blob: value.blob,
      conversazione,
      epoch: value.epoch,
      nome,
      tipo,
    } as StatoRequest,
  };
}

function parseHandshake(
  value: Record<string, unknown>,
  nome: string,
): { request?: HandshakeRequest; error?: ErrorResponse } {
  const conversazione = readShortText(value.conversazione, MAX_NAME_LENGTH);
  if (conversazione === undefined) {
    return { error: errorResponse("malformata", "Manca la conversazione dell'handshake.") };
  }

  if (!isRecord(value.handshake)) {
    return { error: errorResponse("malformata", "Manca la busta di handshake.") };
  }

  const busta = value.handshake;
  const id = readShortText(busta.id, MAX_NAME_LENGTH);
  if (id === undefined) {
    return { error: errorResponse("malformata", "Manca l'identificativo dell'handshake.") };
  }

  const createdAt = readShortText(busta.createdAt, MAX_NAME_LENGTH);
  if (createdAt === undefined) {
    return { error: errorResponse("malformata", "Manca la data dell'handshake.") };
  }

  if (busta.tipoBusta !== "commit" && busta.tipoBusta !== "welcome") {
    return { error: errorResponse("malformata", "Un handshake è un commit o un Welcome.") };
  }

  // Un commit è per tutti i membri: un destinatario lo renderebbe invisibile
  // agli altri, che è il modo silenzioso di spaccare un gruppo. Un Welcome è
  // il contrario: senza destinatario finirebbe a chi non lo deve aprire.
  const destinatario =
    busta.destinatario === undefined
      ? undefined
      : readShortText(busta.destinatario, MAX_NAME_LENGTH);

  if (busta.tipoBusta === "commit" && destinatario !== undefined) {
    return { error: errorResponse("malformata", "Un commit va a tutti i membri.") };
  }

  if (busta.tipoBusta === "welcome" && destinatario === undefined) {
    return { error: errorResponse("malformata", "Un Welcome ha un destinatario.") };
  }

  if (typeof busta.epoch !== "number" || !Number.isInteger(busta.epoch) || busta.epoch < 0) {
    return { error: errorResponse("malformata", "L'epoch di un handshake è un intero.") };
  }

  if (
    typeof busta.busta !== "string" ||
    busta.busta.length === 0 ||
    busta.busta.length > MAX_BUSTA_BYTES
  ) {
    return { error: errorResponse("malformata", "Busta di handshake non valida o troppo grande.") };
  }

  return {
    request: {
      conversazione,
      handshake: {
        busta: busta.busta,
        createdAt,
        epoch: busta.epoch,
        id,
        tipoBusta: busta.tipoBusta,
        ...(destinatario === undefined ? {} : { destinatario }),
      },
      nome,
      tipo: "handshake",
    },
  };
}

export function parseRequest(value: unknown): { request?: ProtocolRequest; error?: ErrorResponse } {
  if (!isRecord(value)) {
    return { error: errorResponse("malformata", "Il messaggio non è un oggetto JSON.") };
  }

  const nome = readName(value.nome);

  if (nome === undefined) {
    return {
      error: errorResponse(
        "malformata",
        `Manca il nome dell'istanza, oppure supera ${String(MAX_NAME_LENGTH)} caratteri.`,
      ),
    };
  }

  if (value.tipo === "presentazione" || value.tipo === "collegamento") {
    return { request: { nome, tipo: value.tipo } };
  }

  if (value.tipo === "profilo") {
    const chi = readShortText(value.chi, MAX_NAME_LENGTH);

    return chi === undefined
      ? { error: errorResponse("malformata", "Manca il nome della persona cercata.") }
      : { request: { chi, nome, tipo: "profilo" } };
  }

  if (value.tipo === "segui" || value.tipo === "smetti") {
    const chi = readShortText(value.chi, MAX_NAME_LENGTH);
    const da = readShortText(value.da, MAX_NAME_LENGTH);

    return chi === undefined || da === undefined
      ? { error: errorResponse("malformata", "Mancano i nomi di chi segue o di chi è seguito.") }
      : { request: { chi, da, nome, tipo: value.tipo } };
  }

  if (value.tipo === "stretta") {
    const chi = readShortText(value.chi, MAX_NAME_LENGTH);
    const da = readShortText(value.da, MAX_NAME_LENGTH);
    const azione = value.azione === "tendi" || value.azione === "ritira" ? value.azione : undefined;

    return chi === undefined || da === undefined || azione === undefined
      ? { error: errorResponse("malformata", "Mancano i nomi o l'azione della stretta.") }
      : { request: { azione, chi, da, nome, tipo: "stretta" } };
  }

  if (value.tipo === "bacheca") {
    return parseBacheca(value, nome);
  }

  if (value.tipo === "immagine") {
    return parseImmagine(value, nome);
  }

  if (value.tipo === "cuore") {
    return parseCuore(value, nome);
  }

  if (value.tipo === "commento") {
    return parseCommento(value, nome);
  }

  if (value.tipo === "dettaglio-post") {
    return parseDettaglioPost(value, nome);
  }

  if (value.tipo === "cerca") {
    // Un termine vuoto è lecito, ed è come una Casa collegata chiede dei
    // suggeriti: le prime persone che hanno scelto di comparire in EstiaNet,
    // con lo stesso tetto di una ricerca. Non apre niente di nuovo: a una Casa
    // collegata le stesse persone le dà già una ricerca per lettera.
    const termine =
      typeof value.termine === "string" && value.termine.trim().length === 0
        ? ""
        : readShortText(value.termine, MAX_NAME_LENGTH);

    return termine === undefined
      ? { error: errorResponse("malformata", "Manca il testo da cercare.") }
      : { request: { nome, termine, tipo: "cerca" } };
  }

  if (value.tipo === "chiavi") {
    return parseChiavi(value, nome);
  }

  if (value.tipo === "handshake") {
    return parseHandshake(value, nome);
  }

  if (value.tipo === "segnaposto") {
    return parseSegnaposto(value, nome);
  }

  if (value.tipo === "composizione") {
    return parseComposizione(value, nome);
  }

  if (value.tipo === "membri") {
    return parseMembri(value, nome);
  }

  if (value.tipo === "archivio") {
    const conversazione = readShortText(value.conversazione, MAX_NAME_LENGTH);
    if (
      conversazione === undefined ||
      !Array.isArray(value.ids) ||
      value.ids.length === 0 ||
      value.ids.length > MAX_VOCI_PER_VISITA
    ) {
      return { error: errorResponse("malformata", "Visita all'archivio non valida.") };
    }

    const ids = value.ids.map((id) => readShortText(id, MAX_NAME_LENGTH));
    if (ids.some((id) => id === undefined)) {
      return { error: errorResponse("malformata", "Visita all'archivio non valida.") };
    }

    return { request: { conversazione, ids: ids as string[], nome, tipo: "archivio" } };
  }

  if (value.tipo === "segnaposto-da") {
    const conversazione = readShortText(value.conversazione, MAX_NAME_LENGTH);
    if (conversazione === undefined) {
      return { error: errorResponse("malformata", "Manca la conversazione.") };
    }

    if (typeof value.dopo !== "number" || !Number.isInteger(value.dopo) || value.dopo < 0) {
      return { error: errorResponse("malformata", "Il cursore è un intero.") };
    }

    return { request: { conversazione, dopo: value.dopo, nome, tipo: "segnaposto-da" } };
  }

  if (value.tipo === "group-info" || value.tipo === "mazzo") {
    return parseStato(value, nome, value.tipo);
  }

  if (value.tipo === "handshake-da") {
    const conversazione = readShortText(value.conversazione, MAX_NAME_LENGTH);
    if (conversazione === undefined) {
      return { error: errorResponse("malformata", "Manca la conversazione della coda.") };
    }

    const dopo = value.dopo === undefined ? undefined : readShortText(value.dopo, MAX_NAME_LENGTH);

    return {
      request: {
        conversazione,
        nome,
        tipo: "handshake-da",
        ...(dopo === undefined ? {} : { dopo }),
      },
    };
  }

  if (value.tipo === "segnalazioni") {
    const istanza = readShortText(value.istanza, MAX_NAME_LENGTH);

    return istanza === undefined
      ? { error: errorResponse("malformata", "Manca la chiave dell'istanza di cui si chiede.") }
      : { request: { istanza, nome, tipo: "segnalazioni" } };
  }

  if (value.tipo === "replica") {
    return { request: { nome, tipo: "replica" } };
  }

  if (value.tipo === "chiavi-di-firma") {
    const chi = readShortText(value.chi, MAX_NAME_LENGTH);

    return chi === undefined
      ? { error: errorResponse("malformata", "Manca il membro di cui chiedere le chiavi.") }
      : { request: { chi, nome, tipo: "chiavi-di-firma" } };
  }

  return {
    error: errorResponse(
      "richiesta_sconosciuta",
      "Questa istanza non conosce questo tipo di richiesta. Probabilmente parla una versione più vecchia del protocollo.",
    ),
  };
}

/**
 * Quanto spazio lasciare alla risposta di `immagine`, dato il tetto di chi
 * legge: i byte in base64 più il resto del JSON.
 */
export function limiteRispostaImmagine(maxBytes: number): number {
  return Math.ceil(maxBytes * (4 / 3)) + 4096;
}
