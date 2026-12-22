import { createPublicKey, randomInt, randomUUID, verify } from "node:crypto";
import type { DatabaseSync } from "node:sqlite";

import {
  ACCESSO_DURATA_MS,
  messaggioDiRecupero,
  type AccessoDaRiaprireView,
  type AccessoInAttesaView,
  type AttesaDelSiView,
  type ChiaveDiRecuperoView,
  type DomandaDiAccesso,
  type EsitoDiAccesso,
  type EsitoDiIngresso,
} from "@estia/contracts";

import type { Transactor } from "../db/database.js";
import { DomainError } from "../errors.js";
import type { IdentityService } from "../identity/service.js";
import { hashSessionToken } from "../identity/tokens.js";

import { ETICHETTA_MAX, type SqliteAccessoRepository } from "./accesso.js";

/**
 * «Ho già un account» ([ADR 0054](../../../../docs/adr/0054-ho-gia-un-account.md)).
 *
 * Nome e password dicono **di chi** è il dispositivo nuovo, non che può
 * entrare: la sua chiave di rete resta fuori — niente bacheca, niente di
 * niente — finché non arriva uno di tre sì.
 *
 * 1. Un dispositivo già approvato sceglie il numero giusto fra tre: è il sì di
 *    [ADR 0040](../../../../docs/adr/0040-un-membro-ha-piu-di-un-dispositivo.md), detto
 *    partendo dal dispositivo nuovo invece che dal vecchio.
 * 2. La firma della chiave di recupero, che il codice genera sul dispositivo
 *    e che non passa mai di qui.
 * 3. Chi amministra riapre l'account: tutti i dispositivi di prima escono, e
 *    il nuovo è una chiave nuova che i contatti vedono cambiare.
 *
 * Per la stessa porta passa chi arriva col QR «Aggiungi un dispositivo»: il
 * codice prende il posto di nome e password, e anche lì si entra col numero.
 * E chi è già dentro senza il sì, come un browser, può chiederlo da dentro.
 *
 * Un account che non ha mai avuto un dispositivo approvato non ha niente da
 * proteggere, ed entra con la password: è la regola del primo dispositivo.
 */

/** Il prefisso DER di una chiave pubblica Ed25519 grezza (RFC 8410). */
const SPKI_ED25519 = Buffer.from("302a300506032b6570032100", "hex");

function firmaEd25519Valida(chiave: string, messaggio: string, firma: string): boolean {
  try {
    const grezza = Buffer.from(chiave, "base64");
    if (grezza.length !== 32) {
      return false;
    }

    return verify(
      null,
      Buffer.from(messaggio, "utf8"),
      createPublicKey({ format: "der", key: Buffer.concat([SPKI_ED25519, grezza]), type: "spki" }),
      Buffer.from(firma, "base64"),
    );
  } catch {
    return false;
  }
}

interface RigaAccesso {
  id: string;
  chiave: string;
  user_id: string;
  etichetta: string;
  numero: number;
  scelte: string;
  creato_il: string;
  scade_il: string;
}

/**
 * Chi chiede il numero da dentro non ha per forza una chiave di rete (un
 * browser non ce l'ha): al suo posto, nella stessa colonna, c'è la sessione.
 * Una chiave di rete è esadecimale e non comincia mai così.
 */
const DA_DENTRO = "sessione:";

const sessioneDaDentro = (riga: { chiave: string }): string | undefined =>
  riga.chiave.startsWith(DA_DENTRO) ? riga.chiave.slice(DA_DENTRO.length) : undefined;

/** Un dispositivo già dentro la Casa che aspetta il sì per le chat. */
interface AppInAttesa {
  id: string;
  user_id: string;
  session_id: string;
  etichetta: string;
  creato_il: string;
}

export class SqliteAccessiRepository {
  public constructor(private readonly db: DatabaseSync) {}

  public pulisci(adesso: string): void {
    this.db
      .prepare(`DELETE FROM accessi_in_attesa WHERE scade_il <= ? OR esito IS NOT NULL`)
      .run(adesso);
  }

  /** Una chiave, un accesso: chi riprova sostituisce la domanda di prima. */
  public salva(riga: RigaAccesso): void {
    this.db.prepare(`DELETE FROM accessi_in_attesa WHERE chiave = ?`).run(riga.chiave);
    this.db
      .prepare(
        `INSERT INTO accessi_in_attesa
           (id, chiave, user_id, etichetta, numero, scelte, creato_il, scade_il, esito)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, NULL)`,
      )
      .run(
        riga.id,
        riga.chiave,
        riga.user_id,
        riga.etichetta,
        riga.numero,
        riga.scelte,
        riga.creato_il,
        riga.scade_il,
      );
  }

  public aperto(id: string, adesso: string): RigaAccesso | undefined {
    return this.db
      .prepare(
        `SELECT id, chiave, user_id, etichetta, numero, scelte, creato_il, scade_il
         FROM accessi_in_attesa WHERE id = ? AND esito IS NULL AND scade_il > ?`,
      )
      .get(id, adesso) as RigaAccesso | undefined;
  }

  public aperti(adesso: string, userId?: string): RigaAccesso[] {
    const sql = `SELECT id, chiave, user_id, etichetta, numero, scelte, creato_il, scade_il
       FROM accessi_in_attesa WHERE esito IS NULL AND scade_il > ?`;

    return (userId === undefined
      ? this.db.prepare(`${sql} ORDER BY creato_il`).all(adesso)
      : this.db
          .prepare(`${sql} AND user_id = ? ORDER BY creato_il`)
          .all(adesso, userId)) as unknown as RigaAccesso[];
  }

  public chiudi(id: string, esito: "approvato" | "rifiutato"): void {
    this.db.prepare(`UPDATE accessi_in_attesa SET esito = ? WHERE id = ?`).run(esito, id);
  }

  public preapprova(sessionId: string, adesso: string): void {
    this.db
      .prepare(
        `INSERT INTO sessioni_preapprovate (session_id, creato_il) VALUES (?, ?)
         ON CONFLICT (session_id) DO NOTHING`,
      )
      .run(sessionId, adesso);
  }

  /** Se la sessione ha un dispositivo approvato e ancora valido. */
  public approvata(sessionId: string): boolean {
    return (
      this.db
        .prepare(
          `SELECT 1 FROM device_keys
           WHERE session_id = ? AND approvato_il IS NOT NULL AND revoked_at IS NULL LIMIT 1`,
        )
        .get(sessionId) !== undefined
    );
  }

  /** Se l'account ha mai avuto un dispositivo approvato: dopo, la password non basta più. */
  public haMaiAvutoDispositivi(userId: string): boolean {
    return (
      this.db
        .prepare(`SELECT 1 FROM device_keys WHERE user_id = ? AND approvato_il IS NOT NULL LIMIT 1`)
        .get(userId) !== undefined
    );
  }

  /** I nomi dei dispositivi che possono confermare adesso. */
  public chiPuoConfermare(userId: string): string[] {
    const righe = this.db
      .prepare(
        `SELECT DISTINCT s.device_label AS etichetta FROM device_keys k
         JOIN sessions s ON s.id = k.session_id
         WHERE k.user_id = ? AND k.approvato_il IS NOT NULL AND k.revoked_at IS NULL
           AND s.revoked_at IS NULL`,
      )
      .all(userId) as { etichetta: string }[];

    return righe.map((r) => r.etichetta || "App ESTIA");
  }

  /** Tutti i dispositivi di prima escono dal registro: chi amministra riapre l'account. */
  public revocaTutteLeChiavi(userId: string, adesso: string): void {
    this.db
      .prepare(`UPDATE device_keys SET revoked_at = ? WHERE user_id = ? AND revoked_at IS NULL`)
      .run(adesso, userId);
  }

  /**
   * Le app già dentro la Casa che aspettano ancora il sì per le chat: hanno
   * una chiave di rete, una sessione viva e una chiave di firma mai approvata.
   */
  public appInAttesa(adesso: string): AppInAttesa[] {
    return this.db
      .prepare(
        `SELECT k.id, k.user_id, k.session_id, k.created_at AS creato_il, s.device_label AS etichetta
         FROM device_keys k
         JOIN sessions s ON s.id = k.session_id
         JOIN chiavi_di_rete r ON r.session_id = k.session_id
         WHERE k.approvato_il IS NULL AND k.revoked_at IS NULL
           AND s.revoked_at IS NULL AND s.expires_at > ?
         ORDER BY k.created_at`,
      )
      .all(adesso) as unknown as AppInAttesa[];
  }

  /** Il dispositivo di `sessionId`, se è dentro e aspetta ancora il sì. */
  public inAttesaNellaSessione(sessionId: string, adesso: string): AppInAttesa | undefined {
    return this.db
      .prepare(
        `SELECT k.id, k.user_id, k.session_id, k.created_at AS creato_il, s.device_label AS etichetta
         FROM device_keys k
         JOIN sessions s ON s.id = k.session_id
         WHERE k.session_id = ? AND k.approvato_il IS NULL AND k.revoked_at IS NULL
           AND s.revoked_at IS NULL AND s.expires_at > ?`,
      )
      .get(sessionId, adesso) as AppInAttesa | undefined;
  }

  public approva(deviceId: string, adesso: string): void {
    this.db
      .prepare(`UPDATE device_keys SET approvato_il = ? WHERE id = ? AND approvato_il IS NULL`)
      .run(adesso, deviceId);
  }

  /** Il sì di una riapertura a un'app già dentro, tolte tutte le altre chiavi. */
  public approvaSolo(app: AppInAttesa, adesso: string): void {
    this.db
      .prepare(
        `UPDATE device_keys SET revoked_at = ? WHERE user_id = ? AND id <> ? AND revoked_at IS NULL`,
      )
      .run(adesso, app.user_id, app.id);
    this.db.prepare(`UPDATE device_keys SET approvato_il = ? WHERE id = ?`).run(adesso, app.id);
  }

  /** Ricorda la riapertura: è da lì che il punto di rientro si chiude. */
  public segnaRiapertura(userId: string, adesso: string): void {
    this.db
      .prepare(
        `INSERT INTO riaperture (user_id, riaperto_il) VALUES (?, ?)
         ON CONFLICT (user_id) DO UPDATE SET riaperto_il = excluded.riaperto_il`,
      )
      .run(userId, adesso);
  }

  public chiaveDiRecupero(userId: string): { chiave: string; creata_il: string } | undefined {
    return this.db
      .prepare(`SELECT chiave, creata_il FROM chiavi_di_recupero WHERE user_id = ?`)
      .get(userId) as { chiave: string; creata_il: string } | undefined;
  }

  public salvaChiaveDiRecupero(userId: string, chiave: string, adesso: string): void {
    this.db
      .prepare(
        `INSERT INTO chiavi_di_recupero (user_id, chiave, creata_il) VALUES (?, ?, ?)
         ON CONFLICT (user_id) DO UPDATE SET chiave = excluded.chiave, creata_il = excluded.creata_il`,
      )
      .run(userId, chiave, adesso);
  }
}

/**
 * Le domande con la password che una Casa accetta in dieci minuti, da tutte le
 * chiavi insieme: come per gli inviti, ognuna costa un hash.
 */
const ACCESSI_MAX = 20;
const ACCESSI_FINESTRA_MS = 10 * 60 * 1000;

const etichettaDi = (etichetta: string): string =>
  etichetta.trim().slice(0, ETICHETTA_MAX) || "App ESTIA";

/** Tre numeri diversi da 10 a 99, in ordine sparso: uno è quello giusto. */
function treNumeri(giusto: number): number[] {
  const scelte = new Set([giusto]);
  while (scelte.size < 3) {
    scelte.add(randomInt(10, 100));
  }

  const lista = [...scelte];
  for (let i = lista.length - 1; i > 0; i -= 1) {
    const j = randomInt(0, i + 1);
    [lista[i], lista[j]] = [lista[j]!, lista[i]!];
  }

  return lista;
}

export class AccessiConPassword {
  readonly #repo: SqliteAccessiRepository;
  readonly #chiavi: SqliteAccessoRepository;
  readonly #identity: IdentityService;
  readonly #transaction: Transactor;
  readonly #now: () => Date;
  #recenti: number[] = [];

  public constructor(options: {
    repository: SqliteAccessiRepository;
    chiavi: SqliteAccessoRepository;
    identity: IdentityService;
    transaction: Transactor;
    now?: () => Date;
  }) {
    this.#repo = options.repository;
    this.#chiavi = options.chiavi;
    this.#identity = options.identity;
    this.#transaction = options.transaction;
    this.#now = options.now ?? ((): Date => new Date());
  }

  /**
   * La domanda dal dispositivo nuovo, su `estia/ingresso/1`. `undefined` —
   * nessuna risposta — solo oltre il tetto: una password sbagliata riceve il
   * suo no, perché chi la sbaglia è quasi sempre il proprietario.
   */
  public async accedi(
    chiave: string,
    domanda: DomandaDiAccesso,
  ): Promise<EsitoDiAccesso | undefined> {
    const adesso = this.#now();
    const ms = adesso.getTime();
    this.#recenti = this.#recenti.filter((t) => t > ms - ACCESSI_FINESTRA_MS);
    if (this.#recenti.length >= ACCESSI_MAX) {
      return undefined;
    }
    this.#recenti.push(ms);

    const { username, password, recupero } = domanda.accedi;
    const utente = await this.#identity.verificaCredenziali(username, password);
    if (utente === undefined) {
      return { codice: "invalid_credentials", esito: "rifiutata" };
    }

    const etichetta = etichettaDi(domanda.etichetta);

    // Niente da proteggere: è il primo dispositivo, come in ADR 0040.
    if (!this.#repo.haMaiAvutoDispositivi(utente.id)) {
      return this.#transaction(() => this.#apri(utente.id, chiave, etichetta));
    }

    if (recupero !== undefined) {
      const salvata = this.#repo.chiaveDiRecupero(utente.id);
      if (
        salvata === undefined ||
        salvata.chiave !== recupero.chiave ||
        !firmaEd25519Valida(
          recupero.chiave,
          messaggioDiRecupero(chiave, utente.username),
          recupero.firma,
        )
      ) {
        return { codice: "invalid_recovery_code", esito: "rifiutata" };
      }

      return this.#transaction(() => this.#apri(utente.id, chiave, etichetta));
    }

    return this.#transaction(() => this.#attendi(utente.id, chiave, etichetta));
  }

  /**
   * Il QR «Aggiungi un dispositivo», da un'app che sa aspettare. Il codice dice
   * di chi è il dispositivo, come la password, e come la password non basta: si
   * emette anche da un browser che nessuno ha approvato. `undefined` per un
   * codice che non vale, senza dire perché.
   */
  public conCodice(
    chiave: string,
    codice: string,
    etichetta: string,
  ): Exclude<EsitoDiAccesso, { esito: "rifiutata" }> | undefined {
    return this.#transaction(() => {
      const userId = this.#chiavi.consumaIngresso(
        hashSessionToken(codice),
        this.#now().toISOString(),
      );
      if (userId === undefined) {
        return undefined;
      }

      return this.#repo.haMaiAvutoDispositivi(userId)
        ? this.#attendi(userId, chiave, etichettaDi(etichetta))
        : this.#apri(userId, chiave, etichettaDi(etichetta));
    });
  }

  /**
   * Il numero per chi è già dentro e aspetta il sì: un browser entrato con la
   * password, o un'app entrata col QR prima che il QR chiedesse il numero.
   * Resta dove è; quando qualcuno tocca il numero si aprono le chat.
   */
  public chiediIlSi(userId: string, sessionId: string): AttesaDelSiView {
    const dispositivo = this.#repo.inAttesaNellaSessione(sessionId, this.#now().toISOString());
    if (dispositivo === undefined) {
      throw new DomainError("accesso_non_trovato", 404);
    }

    const { numero, scadeIl } = this.#domanda(
      userId,
      `${DA_DENTRO}${sessionId}`,
      etichettaDi(dispositivo.etichetta),
    );
    return { ...this.#chiPuoAiutare(userId), numero, scadeIl };
  }

  /** La chiave aspetta il sì, e intanto non apre niente. */
  #attendi(
    userId: string,
    chiave: string,
    etichetta: string,
  ): Extract<EsitoDiAccesso, { esito: "in_attesa" }> {
    // Chi esce dall'app tiene la chiave di rete, e la sua sessione resta viva:
    // senza chiuderla l'attesa si aprirebbe da sola, e il telefono sarebbe
    // dentro senza che nessuno abbia detto di sì.
    const precedente = this.sessioneDi(chiave);
    if (precedente !== undefined) {
      this.#identity.revokeSession(precedente.userId, precedente.sessionId);
    }

    const { numero } = this.#domanda(userId, chiave, etichetta);
    return { ...this.#chiPuoAiutare(userId), esito: "in_attesa", numero };
  }

  #domanda(userId: string, chiave: string, etichetta: string): { numero: number; scadeIl: string } {
    const adesso = this.#now();
    const scadeIl = new Date(adesso.getTime() + ACCESSO_DURATA_MS).toISOString();
    const numero = randomInt(10, 100);
    this.#repo.pulisci(adesso.toISOString());
    this.#repo.salva({
      chiave,
      creato_il: adesso.toISOString(),
      etichetta,
      id: randomUUID(),
      numero,
      scade_il: scadeIl,
      scelte: JSON.stringify(treNumeri(numero)),
      user_id: userId,
    });

    return { numero, scadeIl };
  }

  #chiPuoAiutare(userId: string): { dispositivi: string[]; recupero: boolean } {
    return {
      dispositivi: this.#repo.chiPuoConfermare(userId),
      recupero: this.#repo.chiaveDiRecupero(userId) !== undefined,
    };
  }

  /** Gli accessi che aspettano, per chi può confermarli: un dispositivo approvato. */
  public inAttesa(userId: string, sessionId: string): AccessoInAttesaView[] {
    this.#richiediApprovata(sessionId);

    return this.#repo.aperti(this.#now().toISOString(), userId).map((r) => ({
      creatoIl: r.creato_il,
      etichetta: r.etichetta,
      id: r.id,
      scadeIl: r.scade_il,
      scelte: JSON.parse(r.scelte) as number[],
    }));
  }

  /**
   * Il sì, con il numero. Un numero sbagliato chiude la domanda: chi tira a
   * indovinare ha una possibilità su tre, una volta.
   */
  public conferma(userId: string, sessionId: string, id: string, numero: number): void {
    this.#richiediApprovata(sessionId);
    const riga = this.#repo.aperto(id, this.#now().toISOString());
    if (riga === undefined || riga.user_id !== userId) {
      throw new DomainError("accesso_non_trovato", 404);
    }

    if (riga.numero !== numero) {
      this.#repo.chiudi(id, "rifiutato");
      throw new DomainError("numero_sbagliato", 409);
    }

    this.#transaction(() => {
      const daDentro = sessioneDaDentro(riga);
      if (daDentro === undefined) {
        this.#apri(userId, riga.chiave, riga.etichetta);
      } else {
        const adesso = this.#now().toISOString();
        const dispositivo = this.#repo.inAttesaNellaSessione(daDentro, adesso);
        if (dispositivo === undefined) {
          throw new DomainError("accesso_non_trovato", 404);
        }
        this.#repo.approva(dispositivo.id, adesso);
      }
      this.#repo.chiudi(id, "approvato");
    });
  }

  public rifiuta(userId: string, sessionId: string, id: string): void {
    this.#richiediApprovata(sessionId);
    const riga = this.#repo.aperto(id, this.#now().toISOString());
    if (riga === undefined || riga.user_id !== userId) {
      throw new DomainError("accesso_non_trovato", 404);
    }

    this.#repo.chiudi(id, "rifiutato");
  }

  /**
   * Per chi amministra: chi sta bussando con la password, senza i numeri, e
   * le app già dentro che aspettano un sì che forse nessuno può più dare.
   */
  public daRiaprire(): AccessoDaRiaprireView[] {
    const adesso = this.#now().toISOString();
    const app = this.#repo.appInAttesa(adesso);
    // Un'app dentro che ha chiesto il numero c'è già fra le app: una riga sola.
    const gia = new Set(app.map((a) => a.session_id));
    const righe: (Omit<AppInAttesa, "session_id"> & { scade_il?: string })[] = [
      ...this.#repo.aperti(adesso).filter((r) => !gia.has(sessioneDaDentro(r) ?? "")),
      ...app,
    ];

    return righe.flatMap((r) => {
      const utente = this.#identity.descrivi(r.user_id);
      return utente === undefined
        ? []
        : [
            {
              creatoIl: r.creato_il,
              displayName: utente.displayName,
              etichetta: r.etichetta,
              id: r.id,
              ...(r.scade_il === undefined ? {} : { scadeIl: r.scade_il }),
              username: utente.username,
            },
          ];
    });
  }

  /**
   * Chi amministra riapre l'account a chi non ha più niente: tutti i
   * dispositivi di prima escono, sessioni comprese, e il nuovo entra con una
   * chiave nuova. Non apre le chat di prima: nelle conversazioni in cui
   * c'era già, il nuovo dispositivo aspetta che un contatto lo faccia
   * rientrare, e chi ci scrive vede la chiave cambiare (ADR 0050).
   */
  public riapri(id: string): void {
    const adesso = this.#now().toISOString();
    const riga = this.#repo.aperto(id, adesso);
    const daDentro = riga === undefined ? undefined : sessioneDaDentro(riga);
    if (riga === undefined || daDentro !== undefined) {
      this.#riapriSu(
        daDentro === undefined
          ? this.#repo.appInAttesa(adesso).find((a) => a.id === id)
          : this.#repo.inAttesaNellaSessione(daDentro, adesso),
        adesso,
      );
      this.#repo.chiudi(id, "approvato");
      return;
    }

    this.#transaction(() => {
      this.#repo.revocaTutteLeChiavi(riga.user_id, adesso);
      this.#repo.segnaRiapertura(riga.user_id, adesso);
      this.#identity.revokeAllSessions(riga.user_id);
      this.#apri(riga.user_id, riga.chiave, riga.etichetta);
      this.#repo.chiudi(id, "approvato");
    });
  }

  /**
   * La stessa riapertura per un'app che è già dentro e aspetta il sì: esce
   * tutto il resto, lei resta e viene approvata. Chi ha cancellato l'app di
   * prima così non deve uscire e bussare di nuovo.
   */
  #riapriSu(app: AppInAttesa | undefined, adesso: string): void {
    if (app === undefined) {
      throw new DomainError("accesso_non_trovato", 404);
    }

    this.#transaction(() => {
      this.#repo.approvaSolo(app, adesso);
      this.#repo.segnaRiapertura(app.user_id, adesso);
      for (const { id: sessione } of this.#identity.listSessions(app.user_id, app.session_id)) {
        if (sessione !== app.session_id) {
          this.#identity.revokeSession(app.user_id, sessione);
        }
      }
    });
  }

  public statoRecupero(userId: string): ChiaveDiRecuperoView {
    const salvata = this.#repo.chiaveDiRecupero(userId);
    return salvata === undefined
      ? { impostata: false }
      : { creataIl: salvata.creata_il, impostata: true };
  }

  /**
   * La metà pubblica di un codice di recupero nuovo. Solo da un dispositivo
   * approvato: chi aspetta ancora il sì non si fabbrica una via d'ingresso.
   */
  public impostaRecupero(userId: string, sessionId: string, chiave: string): ChiaveDiRecuperoView {
    this.#richiediApprovata(sessionId);
    if (Buffer.from(chiave, "base64").length !== 32) {
      throw new DomainError("chiave_di_recupero_non_valida", 400);
    }

    this.#repo.salvaChiaveDiRecupero(userId, chiave, this.#now().toISOString());
    return this.statoRecupero(userId);
  }

  /** La sessione che `chiave` apre adesso, con di chi è: `undefined` finché resta fuori. */
  public sessioneDi(chiave: string): { sessionId: string; userId: string } | undefined {
    const legame = this.#chiavi.perChiave(chiave);
    return legame !== undefined && this.#identity.isSessionLive(legame.sessionId)
      ? { sessionId: legame.sessionId, userId: legame.userId }
      : undefined;
  }

  #richiediApprovata(sessionId: string): void {
    if (!this.#repo.approvata(sessionId)) {
      throw new DomainError("device_not_approved", 403);
    }
  }

  /** La chiave entra: sessione nuova, legata alla chiave, già approvata. */
  #apri(userId: string, chiave: string, etichetta: string): EsitoDiIngresso {
    const adesso = this.#now().toISOString();
    const precedente = this.#chiavi.perChiave(chiave);
    if (precedente !== undefined) {
      this.#identity.revokeSession(precedente.userId, precedente.sessionId);
    }

    const caller = this.#identity.openDeviceSession(userId, etichetta);
    this.#chiavi.legaChiave({ chiave, creatoIl: adesso, sessionId: caller.sessionId, userId });
    this.#repo.preapprova(caller.sessionId, adesso);

    return {
      esito: "ammesso",
      sessionId: caller.sessionId,
      utente: {
        displayName: caller.user.displayName,
        id: caller.user.id,
        username: caller.user.username,
      },
    };
  }
}
