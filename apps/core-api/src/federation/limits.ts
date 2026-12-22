/**
 * How much work this instance is willing to do for another one (ADR 0020 §2).
 *
 * The rule that shapes this file is arithmetic, not caution: **a single global
 * ceiling turns one noisy instance into everybody else's problem.** If one
 * saturates the budget, the legitimate requests of twenty connected instances
 * are refused along with its own. So the budget is counted per key.
 *
 * And nothing here touches the disk. Counters for instances we have no
 * relationship with live in memory, with a ceiling and an expiry, and a restart
 * forgets them — because the alternative is a persistent record of everyone who
 * ever knocked, which ADR 0020 §3 refuses to build.
 */

export interface Budget {
  /** How many requests are allowed inside one window. */
  requests: number;
  /** How long the window lasts, in milliseconds. */
  windowMs: number;
}

export interface BudgetOptions {
  /**
   * An unknown instance may do exactly one thing — introduce itself — so its
   * budget only has to cover that, and being stingy here costs nobody anything.
   */
  unknown?: Budget;
  /**
   * A connected instance is one somebody said yes to, and that yes is also a
   * statement about how much work we are willing to do for them.
   */
  connected?: Budget;
  /**
   * Le richieste che portano **contenuti**, che hanno un budget loro e più
   * stretto ([ADR 0023] §3).
   *
   * La ragione è aritmetica come tutto il resto di questo file: una pagina di
   * bacheca arriva a 256 kB, e centoventi al minuto — il tetto di un'istanza
   * collegata — varrebbero **30 MB al minuto in uscita** da un NAS che sta in
   * casa di qualcuno, cioè un modo di occupargli la linea restando dentro le
   * regole. Trenta al minuto sono più di quante ne servano a leggere un feed
   * e un ordine di grandezza meno di quante ne servano a fare danno.
   */
  content?: Budget;
  /**
   * Budget dedicato per ciò che si **deposita** qui, o si consuma: buste di
   * handshake, stato dei gruppi, KeyPackage, cambi di composizione. Resta
   * stretto per proteggere lo spazio disco: una busta arriva a 64 kB, e queste
   * domande si fanno quando cambia un gruppo, non a ogni messaggio.
   */
  delivery?: Budget;
  /**
   * Le **letture** di una chat: coda, segnaposto, visite, chiavi di firma.
   *
   * Fino al 2026-12-22 stavano nei sessanta al minuto dei depositi, contati per
   * casa intera: una conversazione veloce fra due sole persone ne fa più di
   * duecento, e dal secondo minuto i messaggi arrivavano in ritardo senza che
   * nessuno lo dicesse. Una lettura costa una riga di database, non spazio.
   */
  chat?: Budget;
  /** Le spinte di segnaposto: una per messaggio scritto, e scrivono poche righe piccole. */
  push?: Budget;
  /**
   * I **byte** dell'archivio che escono verso una casa. È ciò che pesa sulla
   * linea di chi ospita, e si conta per quello che è invece che a domande.
   * `requests` qui sono byte.
   */
  archiveBytes?: Budget;
  /**
   * Quante domande si leggono da un'istanza collegata, di qualunque tipo: il
   * tipo si sa solo dopo aver letto, e leggere ha un costo anche lui.
   */
  arrivals?: Budget;
  /**
   * How many unknown keys are tracked at once. The map itself must not become
   * the way to exhaust this instance's memory.
   */
  maxTrackedUnknown?: number;
  now?: () => number;
}

const DEFAULTS = {
  archiveBytes: { requests: 16 * 1024 * 1024, windowMs: 60_000 },
  arrivals: { requests: 2400, windowMs: 60_000 },
  chat: { requests: 1200, windowMs: 60_000 },
  connected: { requests: 120, windowMs: 60_000 },
  content: { requests: 30, windowMs: 60_000 },
  delivery: { requests: 60, windowMs: 60_000 },
  maxTrackedUnknown: 1024,
  push: { requests: 300, windowMs: 60_000 },
  unknown: { requests: 5, windowMs: 60_000 },
} as const;

/** Below this many entries a map is not worth walking. */
const SWEEP_AT = 256;

interface Window {
  startedAt: number;
  count: number;
  connected: boolean;
}

/**
 * Un budget che si **ricarica di continuo**, invece di azzerarsi a finestre.
 *
 * Con una finestra fissa chi la esaurisce al decimo secondo aspetta gli altri
 * cinquanta; qui dopo un secondo ha già di nuovo posto, e riprovare una volta
 * basta. È la differenza fra una chat che rallenta e una che si ferma.
 */
class Bucket {
  readonly #levels = new Map<string, { left: number; at: number }>();
  readonly #budget: Budget;
  readonly #maxKeys: number;
  readonly #now: () => number;

  public constructor(budget: Budget, maxKeys: number, now: () => number) {
    this.#budget = budget;
    this.#maxKeys = maxKeys;
    this.#now = now;
  }

  /** `cost` zero chiede soltanto se c'è posto: il costo vero si dice con `spend`. */
  public take(key: string, cost = 1): boolean {
    const level = this.#level(key);

    if (level === undefined || level.left < Math.max(cost, 1)) {
      return false;
    }

    level.left -= cost;

    return true;
  }

  /** Il costo che si conosce solo a cose fatte. Può andare sotto zero: si aspetta di più. */
  public spend(key: string, cost: number): void {
    const level = this.#level(key);

    if (level !== undefined) {
      level.left -= cost;
    }
  }

  public forget(key: string): void {
    this.#levels.delete(key);
  }

  #level(key: string): { left: number; at: number } | undefined {
    const now = this.#now();
    const existing = this.#levels.get(key);

    if (existing !== undefined) {
      existing.left = this.#refilled(existing, now);
      existing.at = now;

      return existing;
    }

    if (!this.#room(now)) {
      return undefined;
    }

    const level = { at: now, left: this.#budget.requests };
    this.#levels.set(key, level);

    return level;
  }

  #refilled(level: { left: number; at: number }, now: number): number {
    const back = (Math.max(0, now - level.at) * this.#budget.requests) / this.#budget.windowMs;

    return Math.min(this.#budget.requests, level.left + back);
  }

  /** Come `#roomIn`: chi ha di nuovo il pieno non ha niente da ricordare. */
  #room(now: number): boolean {
    if (this.#levels.size < SWEEP_AT) {
      return true;
    }

    for (const [key, level] of this.#levels) {
      if (this.#refilled(level, now) >= this.#budget.requests) {
        this.#levels.delete(key);
      }
    }

    return this.#levels.size < this.#maxKeys;
  }
}

export type BudgetLevel = "sconosciuta" | "collegata";

export class RemoteBudgets {
  readonly #windows = new Map<string, Window>();
  readonly #contentWindows = new Map<string, Window>();
  readonly #deliveryWindows = new Map<string, Window>();
  readonly #unknown: Budget;
  readonly #connected: Budget;
  readonly #content: Budget;
  readonly #delivery: Budget;
  readonly #maxTrackedUnknown: number;
  readonly #now: () => number;
  readonly #chat: Bucket;
  readonly #push: Bucket;
  readonly #archiveBytes: Bucket;
  readonly #arrivals: Bucket;

  public constructor(options: BudgetOptions = {}) {
    this.#unknown = options.unknown ?? DEFAULTS.unknown;
    this.#connected = options.connected ?? DEFAULTS.connected;
    this.#content = options.content ?? DEFAULTS.content;
    this.#delivery = options.delivery ?? DEFAULTS.delivery;
    this.#maxTrackedUnknown = options.maxTrackedUnknown ?? DEFAULTS.maxTrackedUnknown;
    this.#now = options.now ?? Date.now;

    const bucket = (budget: Budget): Bucket =>
      new Bucket(budget, Math.max(SWEEP_AT, this.#maxTrackedUnknown * 4), this.#now);
    this.#chat = bucket(options.chat ?? DEFAULTS.chat);
    this.#push = bucket(options.push ?? DEFAULTS.push);
    this.#archiveBytes = bucket(options.archiveBytes ?? DEFAULTS.archiveBytes);
    this.#arrivals = bucket(options.arrivals ?? DEFAULTS.arrivals);
  }

  /**
   * Prima di leggere una domanda. Una sconosciuta ha il suo budget e basta;
   * una collegata ha un tetto largo qui, e quello del **tipo** dopo aver letto
   * (`allow`, `allowChat`, `allowPush`, `allowDelivery`).
   */
  public allowArrival(publicKey: string, level: BudgetLevel): boolean {
    return level === "collegata"
      ? this.#arrivals.take(publicKey)
      : this.allow(publicKey, "sconosciuta");
  }

  /** Una lettura di chat. */
  public allowChat(publicKey: string): boolean {
    return this.#chat.take(publicKey);
  }

  /** Una spinta di segnaposto. */
  public allowPush(publicKey: string): boolean {
    return this.#push.take(publicKey);
  }

  /** Una visita all'archivio: c'è ancora linea per lei? I byte si contano dopo. */
  public allowArchive(publicKey: string): boolean {
    return this.#archiveBytes.take(publicKey, 0) && this.#chat.take(publicKey);
  }

  public spendArchive(publicKey: string, bytes: number): void {
    this.#archiveBytes.spend(publicKey, bytes);
  }

  /** True when the request may proceed. Never throws, never blocks. */
  public allow(publicKey: string, level: BudgetLevel): boolean {
    const connected = level === "collegata";
    const budget = connected ? this.#connected : this.#unknown;
    const now = this.#now();
    const existing = this.#windows.get(publicKey);

    if (existing === undefined || now - existing.startedAt >= budget.windowMs) {
      if (!connected && !this.#roomForAnotherUnknown(now)) {
        // Full, and this one is a stranger: refuse rather than evict somebody
        // who is inside their budget. Failing closed here costs an unknown
        // instance a retry; failing open would make the ceiling decorative.
        return false;
      }

      this.#windows.set(publicKey, { connected, count: 1, startedAt: now });

      return true;
    }

    if (existing.count >= budget.requests) {
      return false;
    }

    existing.count += 1;
    existing.connected = connected;

    return true;
  }

  /**
   * True quando una richiesta che porta contenuti può procedere.
   *
   * Si conta **oltre** al budget generale e non al posto suo: una bacheca è
   * comunque una richiesta, e l'unica cosa che questo tetto aggiunge è che
   * costa di più. Il conto sta in una mappa sua, altrimenti le due finestre si
   * consumerebbero a vicenda e nessuno dei due tetti direbbe la verità.
   *
   * Nessuna riga nuova per chi non ha già un rapporto: qui si arriva solo con
   * una prova valida, che esiste soltanto se qualcuno di qua ha detto di sì.
   */
  public allowContent(publicKey: string): boolean {
    const now = this.#now();
    const existing = this.#contentWindows.get(publicKey);

    if (existing === undefined || now - existing.startedAt >= this.#content.windowMs) {
      if (existing === undefined && !this.#roomIn(this.#contentWindows, this.#content, now)) {
        return false;
      }

      this.#contentWindows.set(publicKey, { connected: true, count: 1, startedAt: now });

      return true;
    }

    if (existing.count >= this.#content.requests) {
      return false;
    }

    existing.count += 1;

    return true;
  }

  public allowDelivery(publicKey: string): boolean {
    const now = this.#now();
    const existing = this.#deliveryWindows.get(publicKey);

    if (existing === undefined || now - existing.startedAt >= this.#delivery.windowMs) {
      if (existing === undefined && !this.#roomIn(this.#deliveryWindows, this.#delivery, now)) {
        return false;
      }

      this.#deliveryWindows.set(publicKey, { connected: true, count: 1, startedAt: now });
      return true;
    }

    if (existing.count >= this.#delivery.requests) {
      return false;
    }

    existing.count += 1;
    return true;
  }

  /**
   * Room for a new key in the content or delivery map.
   *
   * These maps used to only grow (internal review, 2026-11-27): a key is
   * nothing but a fresh handshake, so a stranger minting keys could fill
   * memory one entry at a time. Expired windows are swept when the map is
   * large enough for it to matter, and past the ceiling a new key waits for
   * the next window, the same fail-closed rule as for unknown instances.
   */
  #roomIn(map: Map<string, Window>, budget: Budget, now: number): boolean {
    if (map.size < SWEEP_AT) {
      return true;
    }

    for (const [key, window] of map) {
      if (now - window.startedAt >= budget.windowMs) {
        map.delete(key);
      }
    }

    return map.size < Math.max(SWEEP_AT, this.#maxTrackedUnknown * 4);
  }

  #roomForAnotherUnknown(now: number): boolean {
    let tracked = 0;

    for (const [key, window] of this.#windows) {
      // Expired windows are swept here rather than on a timer: the only moment
      // this map's size matters is the moment something is being added to it.
      // A connected window is swept too once it has expired, or the entries of
      // every instance ever connected would stay for the life of the process.
      if (window.connected) {
        if (now - window.startedAt >= this.#connected.windowMs) {
          this.#windows.delete(key);
        }

        continue;
      }

      if (now - window.startedAt >= this.#unknown.windowMs) {
        this.#windows.delete(key);
        continue;
      }

      tracked += 1;
    }

    return tracked < this.#maxTrackedUnknown;
  }

  /** Lets a revoked relationship stop counting as a generous one immediately. */
  public forget(publicKey: string): void {
    this.#windows.delete(publicKey);
    this.#contentWindows.delete(publicKey);
    this.#deliveryWindows.delete(publicKey);
    this.#chat.forget(publicKey);
    this.#push.forget(publicKey);
    this.#archiveBytes.forget(publicKey);
    this.#arrivals.forget(publicKey);
  }
}
