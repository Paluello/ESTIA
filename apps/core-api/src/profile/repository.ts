import type { DatabaseSync } from "node:sqlite";

/**
 * The profiles of this instance's own members, and of nobody else.
 *
 * The absence is the design. Until 2026-08-20 [ADR 0018] had every instance
 * keeping the public profiles of the instances it was connected to; that index
 * was removed, because an index row is a small copy that outlives the person it
 * names — somebody who leaves the network keeps existing in twenty databases —
 * and because it bought latency, not reach: the instances an index would cover
 * are exactly the ones a forwarded search asks.
 *
 * So a search goes out and its answers are used and dropped. Nothing about a
 * person hosted elsewhere is ever written here.
 */

export type Presence = "non_presente" | "presente_privato" | "presente_pubblico";

export interface ProfileRecord {
  userId: string;
  username: string;
  displayName: string;
  bio: string;
  presence: Presence;
  /**
   * Se i follow entrano senza chiedere.
   *
   * Distinto dalla presenza, e non vanno fusi: la presenza dice **se e come ti
   * si trova**, questo dice **che cosa succede quando chi ti ha trovato preme
   * il pulsante**. Pubblico e chiuso è una combinazione sensata — sono
   * trovabile, e scelgo chi mi legge — e un interruttore solo la renderebbe
   * impossibile. Default chiuso (ADR 0022 §3).
   */
  openFollows: boolean;
  updatedAt: string;
  /** Da quando questa persona abita qui. È la data dell'account, non del profilo. */
  createdAt: string;
  /** La foto del profilo (ADR 0055). */
  avatarId?: string;
}

export interface ProfileRepository {
  find(userId: string): ProfileRecord | undefined;
  findByUsername(username: string): ProfileRecord | undefined;
  save(input: {
    userId: string;
    bio: string;
    presence: Presence;
    openFollows: boolean;
    updatedAt: string;
  }): void;
  /**
   * Chi è in EstiaNet, privati e pubblici: è ciò che si può elencare a
   * un'istanza collegata (ADR 0020, rilettura del 2026-08-21). Privato o
   * pubblico decide che cosa si vede sul profilo, non se il nome compare.
   */
  searchPublic(term: string, limit: number): ProfileRecord[];
  /**
   * Members of this instance, whatever their presence.
   *
   * Presence governs who exists **outside**; inside, the people who share an
   * instance can find each other, and a neighbour who never opened the network
   * screen has not thereby hidden from their own neighbours.
   */
  searchMembers(term: string, limit: number): ProfileRecord[];
  /** Chi abita la Casa con il suo ruolo: prima chi amministra, poi chi modera. */
  listMembers(
    limit: number,
  ): Array<{ username: string; displayName: string; role: string; avatarId?: string }>;
}

type Row = {
  user_id: string;
  username: string;
  display_name: string;
  bio: string;
  presence: string;
  open_follows: number;
  updated_at: string;
  created_at: string;
  avatar_id: string | null;
};

/**
 * A member without a row has never opened the screen, and the honest reading of
 * that is `non_presente` — the default that keeps somebody who decided nothing
 * out of the network entirely.
 */
const SELECT = `
  SELECT u.id AS user_id,
         u.username AS username,
         u.display_name AS display_name,
         COALESCE(p.bio, '') AS bio,
         COALESCE(p.presence, 'non_presente') AS presence,
         COALESCE(p.open_follows, 0) AS open_follows,
         COALESCE(p.updated_at, u.created_at) AS updated_at,
         u.created_at AS created_at,
         u.avatar_id AS avatar_id
    FROM users u
    LEFT JOIN profiles p ON p.user_id = u.id
   WHERE u.deleted_at IS NULL`;

function toRecord(row: Row): ProfileRecord {
  return {
    ...(row.avatar_id === null ? {} : { avatarId: row.avatar_id }),
    bio: row.bio,
    createdAt: row.created_at,
    displayName: row.display_name,
    openFollows: row.open_follows === 1,
    presence: row.presence as Presence,
    updatedAt: row.updated_at,
    userId: row.user_id,
    username: row.username,
  };
}

/**
 * Il termine cercato come pezzo di nome: `%` e `_` lì dentro sono lettere da
 * trovare, non «qualunque cosa». Un nome con il trattino basso si cerca così.
 */
function contiene(term: string): string {
  return `%${term
    .trim()
    .toLowerCase()
    .replace(/[\\%_]/g, (c) => `\\${c}`)}%`;
}

export class SqliteProfileRepository implements ProfileRepository {
  public constructor(private readonly database: DatabaseSync) {}

  public find(userId: string): ProfileRecord | undefined {
    const row = this.database.prepare(`${SELECT} AND u.id = ?`).get(userId) as Row | undefined;

    return row === undefined ? undefined : toRecord(row);
  }

  public findByUsername(username: string): ProfileRecord | undefined {
    const row = this.database
      .prepare(`${SELECT} AND u.username = ?`)
      .get(username.trim().toLowerCase()) as Row | undefined;

    return row === undefined ? undefined : toRecord(row);
  }

  public save(input: {
    userId: string;
    bio: string;
    presence: Presence;
    openFollows: boolean;
    updatedAt: string;
  }): void {
    this.database
      .prepare(
        `INSERT INTO profiles (user_id, bio, presence, open_follows, updated_at)
         VALUES (?, ?, ?, ?, ?)
         ON CONFLICT (user_id) DO UPDATE SET bio = excluded.bio,
                                             presence = excluded.presence,
                                             open_follows = excluded.open_follows,
                                             updated_at = excluded.updated_at`,
      )
      .run(input.userId, input.bio, input.presence, input.openFollows ? 1 : 0, input.updatedAt);
  }

  public searchMembers(term: string, limit: number): ProfileRecord[] {
    const like = contiene(term);
    const rows = this.database
      .prepare(
        `${SELECT} AND (LOWER(u.username) LIKE ? ESCAPE '\\' OR LOWER(u.display_name) LIKE ? ESCAPE '\\')
         ORDER BY u.username LIMIT ?`,
      )
      .all(like, like, limit) as Row[];

    return rows.map(toRecord);
  }

  public listMembers(
    limit: number,
  ): Array<{ username: string; displayName: string; role: string; avatarId?: string }> {
    const rows = this.database
      .prepare(
        `SELECT username, display_name, role, avatar_id FROM users
          WHERE deleted_at IS NULL
          ORDER BY CASE role WHEN 'instance_admin' THEN 0 WHEN 'instance_moderator' THEN 1 ELSE 2 END,
                   LOWER(display_name), username
          LIMIT ?`,
      )
      .all(limit) as Array<{
      username: string;
      display_name: string;
      role: string;
      avatar_id: string | null;
    }>;

    return rows.map((r) => ({
      displayName: r.display_name,
      role: r.role,
      username: r.username,
      ...(r.avatar_id === null ? {} : { avatarId: r.avatar_id }),
    }));
  }

  public searchPublic(term: string, limit: number): ProfileRecord[] {
    // Chi è in EstiaNet compare in ricerca; privato/pubblico decide i post sul
    // profilo, non l'elenco (ADR 0018).
    const like = contiene(term);
    const rows = this.database
      .prepare(
        `${SELECT} AND p.presence IN ('presente_privato', 'presente_pubblico')
                   AND (LOWER(u.username) LIKE ? ESCAPE '\\' OR LOWER(u.display_name) LIKE ? ESCAPE '\\')
         ORDER BY u.username LIMIT ?`,
      )
      .all(like, like, limit) as Row[];

    return rows.map(toRecord);
  }
}
