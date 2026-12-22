import { randomInt, randomUUID } from "node:crypto";
import type { DatabaseSync } from "node:sqlite";

import type {
  AuthenticatedUser,
  PasswordProvvisoriaView,
  StatoPasswordView,
} from "@estia/contracts";

import type { AuditRepository } from "../admission/repository.js";
import type { Transactor } from "../db/database.js";
import { DomainError } from "../errors.js";
import { hashPassword } from "../identity/password.js";
import type { IdentityService } from "../identity/service.js";

/**
 * La password di un account ([ADR 0058](../../../../docs/adr/0058-la-password-si-cambia.md)):
 * la cambia la persona, oppure chi amministra ne dà una provvisoria a chi l'ha
 * dimenticata.
 *
 * Nessuna delle due apre le chat a nessuno: per un dispositivo nuovo serve
 * ancora una delle prove di ADR 0054.
 */

/** Senza `l`, `o`, `0` e `1`: si detta a voce. */
const LETTERE = "abcdefghijkmnpqrstuvwxyz23456789";

/** Quattro gruppi da quattro, 80 bit: più dei 12 caratteri richiesti. */
function nuovaPassword(): string {
  const gruppo = (): string =>
    Array.from({ length: 4 }, () => LETTERE[randomInt(LETTERE.length)]).join("");
  return Array.from({ length: 4 }, gruppo).join("-");
}

export class PasswordService {
  readonly #db: DatabaseSync;
  readonly #transaction: Transactor;
  readonly #identity: IdentityService;
  readonly #audit: AuditRepository;
  readonly #now: () => Date;

  public constructor(options: {
    database: DatabaseSync;
    transaction: Transactor;
    identity: IdentityService;
    audit: AuditRepository;
    now?: () => Date;
  }) {
    this.#db = options.database;
    this.#transaction = options.transaction;
    this.#identity = options.identity;
    this.#audit = options.audit;
    this.#now = options.now ?? ((): Date => new Date());
  }

  public stato(utente: AuthenticatedUser, sessionId: string): StatoPasswordView {
    return {
      provvisoria:
        this.#db.prepare("SELECT 1 FROM password_provvisorie WHERE user_id = ?").get(utente.id) !==
        undefined,
      serveAttuale: this.#serveAttuale(utente, sessionId),
    };
  }

  /**
   * La cambia la persona. Quella attuale si può saltare solo da un dispositivo
   * approvato, che legge già le chat: è chi ha dimenticato la password ma ha
   * il telefono in mano. Chi amministra la scrive sempre, perché il suo
   * account governa la Casa, e ha il codice del proprietario se la dimentica.
   */
  public async cambia(
    utente: AuthenticatedUser,
    sessionId: string,
    input: { attuale?: string; nuova: string },
  ): Promise<{ sessioniChiuse: number }> {
    if (input.attuale === undefined) {
      if (this.#serveAttuale(utente, sessionId)) {
        throw new DomainError("password_attuale_richiesta", 403);
      }
    } else if (!(await this.#identity.confirmPassword(utente.id, input.attuale))) {
      throw new DomainError("password_sbagliata", 403);
    }

    const hash = await hashPassword(input.nuova);
    return this.#transaction(() => {
      this.#db.prepare("DELETE FROM password_provvisorie WHERE user_id = ?").run(utente.id);
      return { sessioniChiuse: this.#metti(utente.id, hash, sessionId) };
    });
  }

  /**
   * Chi amministra ne dà una provvisoria a un membro. Si vede una volta, qui.
   * Un altro amministratore no: per lui c'è il codice del proprietario.
   */
  public async provvisoria(userId: string, attoreId: string): Promise<PasswordProvvisoriaView> {
    const riga = this.#db
      .prepare("SELECT username, role FROM users WHERE id = ? AND deleted_at IS NULL")
      .get(userId) as { username: string; role: string } | undefined;
    if (riga === undefined) {
      throw new DomainError("user_not_found", 404);
    }

    if (riga.role === "instance_admin") {
      throw new DomainError("password_di_chi_amministra", 409);
    }

    const password = nuovaPassword();
    const hash = await hashPassword(password);
    const adesso = this.#now().toISOString();
    this.#transaction(() => {
      this.#metti(userId, hash);
      this.#db
        .prepare(
          `INSERT INTO password_provvisorie (user_id, creata_il) VALUES (?, ?)
           ON CONFLICT (user_id) DO UPDATE SET creata_il = excluded.creata_il`,
        )
        .run(userId, adesso);
      this.#audit.record({
        action: "password_provvisoria",
        actorUserId: attoreId,
        createdAt: adesso,
        id: randomUUID(),
        subject: riga.username,
      });
    });

    return { password, username: riga.username };
  }

  /**
   * Scrive l'impronta nuova, e toglie quello che la password vecchia teneva
   * aperto: gli accessi che aspettano, e le sessioni che nessuno ha approvato.
   * I dispositivi approvati restano: loro non sono entrati con la password.
   */
  #metti(userId: string, hash: string, sessioneMia?: string): number {
    this.#db.prepare("UPDATE users SET password_hash = ? WHERE id = ?").run(hash, userId);
    this.#db.prepare("DELETE FROM accessi_in_attesa WHERE user_id = ?").run(userId);

    const daChiudere = (
      this.#db
        .prepare(
          `SELECT s.id FROM sessions s
            WHERE s.user_id = ? AND s.revoked_at IS NULL AND s.expires_at > ?
              AND NOT EXISTS (
                SELECT 1 FROM device_keys k
                 WHERE k.session_id = s.id AND k.approvato_il IS NOT NULL AND k.revoked_at IS NULL)
              AND NOT EXISTS (
                SELECT 1 FROM sessioni_preapprovate p WHERE p.session_id = s.id)`,
        )
        .all(userId, this.#now().toISOString()) as { id: string }[]
    ).filter(({ id }) => id !== sessioneMia);

    for (const { id } of daChiudere) {
      this.#identity.revokeSessionAndKeys(userId, id);
    }
    return daChiudere.length;
  }

  #serveAttuale(utente: AuthenticatedUser, sessionId: string): boolean {
    return (
      utente.role === "instance_admin" ||
      this.#db
        .prepare(
          `SELECT 1 FROM device_keys
            WHERE session_id = ? AND approvato_il IS NOT NULL AND revoked_at IS NULL`,
        )
        .get(sessionId) === undefined
    );
  }
}
