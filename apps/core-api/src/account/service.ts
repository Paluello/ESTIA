import { randomUUID } from "node:crypto";
import type { DatabaseSync } from "node:sqlite";

import type { AccountDeletionResult, AccountView, NomeFermoView, UserRole } from "@estia/contracts";

import type { AuditRepository } from "../admission/repository.js";
import type { Transactor } from "../db/database.js";
import { DomainError } from "../errors.js";

/**
 * Eliminare un account ([ADR 0056](../../../../docs/adr/0056-un-account-si-elimina.md)).
 *
 * Lo fa la persona stessa, con la password, o chi amministra la Casa, dal
 * pannello o dal terminale. In tutti e due i casi succede la stessa cosa, in
 * quest'ordine:
 *
 * 1. esce da ogni gruppo, come farebbe da sé: chi resta toglie le sue foglie
 *    MLS e la chiave ruota;
 * 2. smette di seguire e di essere seguito, e lo si dice alle altre Case
 *    dove serve;
 * 3. le sue parole si ritirano (ADR 0043) e le sue immagini si cancellano,
 *    file compresi;
 * 4. la riga in `users` se ne va, e con lei per `ON DELETE CASCADE` sessioni,
 *    chiavi dei dispositivi, post, commenti, profilo, follow, sveglie; resta
 *    soltanto il nome in `account_eliminati`, fermo per 30 giorni.
 *
 * I primi tre passi parlano con il resto del mondo e possono andare male a
 * metà: l'ultimo è una transazione sola, ed è quello che conta. Un account
 * eliminato non può più entrare in nessun modo, anche se una Casa lontana non
 * ha ancora saputo niente.
 */

interface Utenti {
  findById(id: string): { id: string; username: string; role: UserRole } | undefined;
}

interface Messaggi {
  esciDaTutti(userId: string): Promise<number>;
  ritiraTutto(userId: string): void;
}

interface Follow {
  listFollowing(userId: string): Array<{ id: string }>;
  listFollowers(userId: string): Array<{ id: string }>;
  unfollow(userId: string, username: string, id: string): Promise<void>;
  removeFollower(userId: string, id: string): void;
}

interface Immagini {
  forgetOwner(ownerId: string): Promise<void>;
}

export interface AccountServiceOptions {
  database: DatabaseSync;
  transaction: Transactor;
  users: Utenti;
  messaggi: Messaggi;
  follows: Follow;
  media: Immagini;
  audit: AuditRepository;
  now?: () => Date;
}

/** Quanto resta fermo il nome di un account eliminato (ADR 0056 §3). */
export const NOME_FERMO_MS = 30 * 24 * 60 * 60 * 1000;

export class AccountService {
  readonly #db: DatabaseSync;
  readonly #transaction: Transactor;
  readonly #users: Utenti;
  readonly #messaggi: Messaggi;
  readonly #follows: Follow;
  readonly #media: Immagini;
  readonly #audit: AuditRepository;
  readonly #now: () => Date;

  public constructor(options: AccountServiceOptions) {
    this.#db = options.database;
    this.#transaction = options.transaction;
    this.#users = options.users;
    this.#messaggi = options.messaggi;
    this.#follows = options.follows;
    this.#media = options.media;
    this.#audit = options.audit;
    this.#now = options.now ?? ((): Date => new Date());
  }

  /** Gli account della Casa, dal più vecchio: quello che vede chi amministra. */
  public elenca(): AccountView[] {
    const righe = this.#db
      .prepare(
        `SELECT u.id, u.username, u.display_name, u.role, u.created_at,
                (SELECT MAX(s.last_seen_at) FROM sessions s WHERE s.user_id = u.id) AS visto
           FROM users u
          WHERE u.deleted_at IS NULL
          ORDER BY u.created_at ASC`,
      )
      .all() as Array<{
      id: string;
      username: string;
      display_name: string;
      role: UserRole;
      created_at: string;
      visto: string | null;
    }>;

    return righe.map((r) => ({
      createdAt: r.created_at,
      displayName: r.display_name,
      id: r.id,
      role: r.role,
      username: r.username,
      ...(r.visto === null ? {} : { lastSeenAt: r.visto }),
    }));
  }

  /** I nomi di account eliminati che non sono ancora tornati liberi. */
  public nomiFermi(): NomeFermoView[] {
    const righe = this.#db
      .prepare(
        `SELECT username, eliminato_il, libero_dal FROM account_eliminati
          WHERE libero_dal > ? ORDER BY eliminato_il ASC`,
      )
      .all(this.#now().toISOString()) as Array<{
      username: string;
      eliminato_il: string;
      libero_dal: string;
    }>;

    return righe.map((r) => ({
      eliminatoIl: r.eliminato_il,
      liberoDal: r.libero_dal,
      username: r.username,
    }));
  }

  /**
   * Chi amministra libera subito un nome fermo: per gli account di prova, o
   * quando sa che nessun'altra Casa conosceva quella persona.
   */
  public liberaNome(username: string, attoreId: string): void {
    const adesso = this.#now().toISOString();
    const nome = username.trim().toLowerCase();
    const esito = this.#db
      .prepare("UPDATE account_eliminati SET libero_dal = ? WHERE username = ? AND libero_dal > ?")
      .run(adesso, nome, adesso);

    if (Number(esito.changes) === 0) {
      throw new DomainError("nome_non_fermo", 404);
    }

    this.#audit.record({
      action: "nome_liberato",
      actorUserId: attoreId,
      createdAt: adesso,
      id: randomUUID(),
      subject: nome,
    });
  }

  /**
   * Elimina un account. `attoreId` è chi lo chiede: la persona stessa o chi
   * amministra. Il controllo dei diritti sta nelle rotte; qui c'è quello che
   * vale per tutti, cioè che la Casa non resti senza amministratori.
   */
  public async elimina(userId: string, attoreId: string): Promise<AccountDeletionResult> {
    const utente = this.#users.findById(userId);
    if (utente === undefined) {
      throw new DomainError("user_not_found", 404);
    }

    if (utente.role === "instance_admin" && this.#quantiAmministratori() <= 1) {
      throw new DomainError("ultimo_amministratore", 409);
    }

    // 1. Fuori dai gruppi, finché il nome si sa ancora dire.
    const gruppiNonRaggiunti = await this.#messaggi.esciDaTutti(userId);

    // 2. I follow, nei due versi. Un'altra Casa che non risponde non ferma
    // niente: chi seguiva da là lo scopre alla prossima visita.
    for (const seguito of this.#follows.listFollowing(userId)) {
      await this.#follows.unfollow(userId, utente.username, seguito.id).catch(() => undefined);
    }
    for (const chi of this.#follows.listFollowers(userId)) {
      try {
        this.#follows.removeFollower(userId, chi.id);
      } catch {
        // Già tolto nel frattempo.
      }
    }

    // 3. Le parole e le immagini.
    this.#messaggi.ritiraTutto(userId);
    await this.#media.forgetOwner(userId);

    // 4. L'account. Tutto o niente.
    const ora = this.#now();
    const adesso = ora.toISOString();
    const liberoDal = new Date(ora.getTime() + NOME_FERMO_MS).toISOString();
    this.#transaction(() => {
      // Le voci scritte nel frattempo, fra il passo 3 e questo.
      this.#db.prepare("DELETE FROM archivio_voci WHERE autore_id = ?").run(userId);
      this.#db
        .prepare(
          `INSERT INTO account_eliminati (user_id, username, eliminato_il, libero_dal)
           VALUES (?, ?, ?, ?) ON CONFLICT (user_id) DO NOTHING`,
        )
        .run(userId, utente.username, adesso, liberoDal);
      this.#db.prepare("DELETE FROM users WHERE id = ?").run(userId);
      this.#audit.record({
        action: attoreId === userId ? "account_eliminato_da_se" : "account_eliminato",
        // Il nome, non l'id: l'id non porta più a nessuno.
        actorUserId: attoreId === userId ? null : attoreId,
        createdAt: adesso,
        id: randomUUID(),
        subject: utente.username,
      });
    });

    return { gruppiNonRaggiunti, username: utente.username };
  }

  #quantiAmministratori(): number {
    const riga = this.#db
      .prepare(
        "SELECT COUNT(*) AS n FROM users WHERE role = 'instance_admin' AND deleted_at IS NULL",
      )
      .get() as { n: number };

    return Number(riga.n);
  }
}
