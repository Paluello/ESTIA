/**
 * La sveglia dei telefoni ([ADR 0048]): quando in una conversazione arriva
 * qualcosa, i dispositivi delle persone che ne fanno parte ricevono un
 * «svegliati» vuoto, e l'app va a leggere con le rotte di sempre.
 *
 * - **Spenta per default.** Chi amministra la accende dal pannello, che dice
 *   prima che cosa vede chi sta in mezzo (§5).
 * - **Una per sessione.** Il dispositivo revocato non si sveglia più, perché
 *   la sua sessione non vale più.
 * - **Al più una al minuto** per dispositivo: quello che arriva nel frattempo
 *   parte insieme, alla fine del minuto (§4).
 * - **UnifiedPush** va diretta al distributore della persona. **APNs e FCM**
 *   passano da `estia-sveglia`, se la Casa sa dov'è; altrimenti non partono.
 *
 * Nessuna di queste chiamate porta il mittente, la conversazione o il testo.
 */
import type { DatabaseSync } from "node:sqlite";

import { DomainError } from "../errors.js";
import type { SettingsRepository } from "../backup/settings.js";
import { chiamaEndpoint, endpointValido, type EsitoChiamata } from "./indirizzo.js";

export const TIPI_SVEGLIA = ["unifiedpush", "apns", "fcm"] as const;
export type TipoSveglia = (typeof TIPI_SVEGLIA)[number];

const CHIAVE_ATTIVA = "sveglia.attiva";
const INTERVALLO_MS = 60_000;
const TOKEN_MASSIMO = 4096;

export interface Sveglia {
  sessionId: string;
  userId: string;
  tipo: TipoSveglia;
  destinazione: string;
}

export interface StatoSveglia {
  /** Se la Casa sveglia i telefoni. */
  attiva: boolean;
  /** Se la Casa sa dov'è `estia-sveglia`: senza, APNs e FCM non partono. */
  inoltro: boolean;
  /** La sveglia di questo dispositivo, se ne ha una. */
  mia?: { tipo: TipoSveglia };
}

export type Consegna = (sveglia: Sveglia) => Promise<EsitoChiamata>;

export interface SvegliatoreOptions {
  database: DatabaseSync;
  settings: SettingsRepository;
  svegliaUrl?: string | undefined;
  now?: () => Date;
  /** Per le prove: al posto della chiamata vera. */
  consegna?: Consegna;
}

export class Svegliatore {
  readonly #db: DatabaseSync;
  readonly #settings: SettingsRepository;
  readonly #svegliaUrl: string | undefined;
  readonly #now: () => Date;
  readonly #consegna: Consegna;
  /** Quando è partita l'ultima, per sessione. Solo in memoria: un riavvio al più ne anticipa una. */
  readonly #ultima = new Map<string, number>();
  readonly #inCoda = new Map<string, ReturnType<typeof setTimeout>>();

  public constructor(options: SvegliatoreOptions) {
    this.#db = options.database;
    this.#settings = options.settings;
    this.#svegliaUrl = options.svegliaUrl;
    this.#now = options.now ?? (() => new Date());
    this.#consegna = options.consegna ?? ((s) => this.#consegnaVera(s));
  }

  public attiva(): boolean {
    return this.#settings.read(CHIAVE_ATTIVA) === "1";
  }

  public impostaAttiva(attiva: boolean): boolean {
    if (attiva) {
      this.#settings.write(CHIAVE_ATTIVA, "1", this.#now().toISOString());
    } else {
      this.#settings.clear(CHIAVE_ATTIVA);
      for (const timer of this.#inCoda.values()) {
        clearTimeout(timer);
      }
      this.#inCoda.clear();
    }
    return this.attiva();
  }

  public stato(sessionId: string): StatoSveglia {
    const riga = this.#db
      .prepare("SELECT tipo FROM sveglie WHERE session_id = ?")
      .get(sessionId) as { tipo: TipoSveglia } | undefined;
    return {
      attiva: this.attiva(),
      inoltro: this.#svegliaUrl !== undefined,
      ...(riga === undefined ? {} : { mia: { tipo: riga.tipo } }),
    };
  }

  public registra(
    caller: { userId: string; sessionId: string },
    tipo: TipoSveglia,
    destinazione: string,
  ): void {
    if (!this.attiva()) {
      throw new DomainError("sveglia_spenta", 409);
    }
    const pulita = destinazione.trim();
    if (tipo === "unifiedpush") {
      if (endpointValido(pulita) === undefined) {
        throw new DomainError("sveglia_indirizzo_non_valido", 400);
      }
    } else if (!/^[A-Za-z0-9_:\-.]{8,4096}$/.test(pulita) || pulita.length > TOKEN_MASSIMO) {
      throw new DomainError("sveglia_indirizzo_non_valido", 400);
    }
    this.#db
      .prepare(
        `INSERT INTO sveglie (session_id, user_id, tipo, destinazione, creata_il)
         VALUES (?, ?, ?, ?, ?)
         ON CONFLICT (session_id) DO UPDATE SET tipo = excluded.tipo,
                                                destinazione = excluded.destinazione,
                                                creata_il = excluded.creata_il`,
      )
      .run(caller.sessionId, caller.userId, tipo, pulita, this.#now().toISOString());
  }

  public togli(sessionId: string): void {
    this.#db.prepare("DELETE FROM sveglie WHERE session_id = ?").run(sessionId);
    this.#ultima.delete(sessionId);
    const timer = this.#inCoda.get(sessionId);
    if (timer !== undefined) {
      clearTimeout(timer);
      this.#inCoda.delete(sessionId);
    }
  }

  /**
   * Qualcosa è arrivato in `conversazioneId`. Si svegliano i dispositivi delle
   * persone di questa Casa che ne fanno parte, tranne chi l'ha appena scritto.
   */
  public sveglia(conversazioneId: string, tranne?: string): void {
    if (!this.attiva()) {
      return;
    }
    const adesso = this.#now();
    const righe = this.#db
      .prepare(
        `SELECT s.session_id, s.user_id, s.tipo, s.destinazione
           FROM sveglie s
           JOIN conversazione_membri m ON m.user_id = s.user_id
           JOIN sessions se ON se.id = s.session_id
          WHERE m.conversazione_id = ?
            AND s.user_id != ?
            AND se.revoked_at IS NULL
            AND se.expires_at > ?`,
      )
      .all(conversazioneId, tranne ?? "", adesso.toISOString()) as Array<{
      session_id: string;
      user_id: string;
      tipo: TipoSveglia;
      destinazione: string;
    }>;

    for (const r of righe) {
      this.#programma({
        destinazione: r.destinazione,
        sessionId: r.session_id,
        tipo: r.tipo,
        userId: r.user_id,
      });
    }
  }

  /** Quante sono in attesa della fine del minuto: per le prove. */
  public get inCoda(): number {
    return this.#inCoda.size;
  }

  /** Allo spegnimento della Casa. */
  public chiudi(): void {
    for (const timer of this.#inCoda.values()) {
      clearTimeout(timer);
    }
    this.#inCoda.clear();
  }

  #programma(sveglia: Sveglia): void {
    if (this.#inCoda.has(sveglia.sessionId)) {
      // Partirà alla fine del minuto, e porterà anche questa.
      return;
    }
    const adesso = this.#now().getTime();
    const ultima = this.#ultima.get(sveglia.sessionId);
    const attesa = ultima === undefined ? 0 : ultima + INTERVALLO_MS - adesso;
    if (attesa <= 0) {
      void this.#parti(sveglia);
      return;
    }
    const timer = setTimeout(() => {
      this.#inCoda.delete(sveglia.sessionId);
      void this.#parti(sveglia);
    }, attesa);
    timer.unref?.();
    this.#inCoda.set(sveglia.sessionId, timer);
  }

  async #parti(sveglia: Sveglia): Promise<void> {
    this.#ultima.set(sveglia.sessionId, this.#now().getTime());
    let esito: EsitoChiamata;
    try {
      esito = await this.#consegna(sveglia);
    } catch {
      esito = "rifiutata";
    }
    if (esito === "sparita") {
      // Il distributore non conosce più questo indirizzo: l'app ne chiederà
      // uno nuovo la prossima volta che si apre.
      this.#db
        .prepare("DELETE FROM sveglie WHERE session_id = ? AND destinazione = ?")
        .run(sveglia.sessionId, sveglia.destinazione);
    }
  }

  async #consegnaVera(sveglia: Sveglia): Promise<EsitoChiamata> {
    if (sveglia.tipo === "unifiedpush") {
      return chiamaEndpoint(sveglia.destinazione);
    }
    if (this.#svegliaUrl === undefined) {
      return "rifiutata";
    }
    // Il servizio riceve il tipo e il token, e nient'altro (ADR 0048 §1).
    const risposta = await fetch(`${this.#svegliaUrl}/v1/sveglia`, {
      body: JSON.stringify({ tipo: sveglia.tipo, token: sveglia.destinazione }),
      headers: { "content-type": "application/json" },
      method: "POST",
      redirect: "error",
      signal: AbortSignal.timeout(10_000),
    });
    return risposta.ok ? "consegnata" : risposta.status === 410 ? "sparita" : "rifiutata";
  }
}
