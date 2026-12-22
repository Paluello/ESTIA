/**
 * Le connessioni che questa istanza apre verso le altre, **una per casa** e
 * riusata da tutte le domande.
 *
 * [ADR 0021](../../../../docs/adr/0021-la-forma-del-protocollo-fra-istanze.md) §3
 * ha scelto uno stream per domanda perché «QUIC regala gli stream». Fino al
 * 2026-12-22 però ogni domanda apriva anche una **connessione**, e la chiudeva
 * subito dopo: si pagava una stretta di mano ogni volta — con 150 ms fra due
 * case, 330 ms invece di 154 — e la connessione moriva prima che iroh potesse
 * spostarla dal relay alla strada diretta.
 *
 * Tre regole:
 *
 * - **nessun permesso vive qui.** Chi riceve ricalcola il rapporto a ogni
 *   domanda, dalla chiave della connessione (ADR 0021 §1). Il blocco chiude
 *   anche queste, ma non dipende da questo;
 * - **una connessione che tace si abbandona**, e le altre domande che ci sono
 *   sopra possono finire: chi arriva dopo ne apre una nuova;
 * - **non si resta collegati per sempre.** Dopo un po' di silenzio si chiude:
 *   dall'altra parte una connessione occupa un posto, e due case che non si
 *   dicono niente non hanno motivo di tenere un filo teso.
 */
import type { IrohConnection } from "./endpoint.js";

/**
 * Quanto può restare aperta senza domande. Più delle pause di una chat, meno
 * dei cinque minuti del battito (ADR 0041), che altrimenti la terrebbe aperta
 * per sempre.
 */
export const INATTIVITA_MS = 4 * 60_000;

interface Voce {
  readonly connessa: Promise<IrohConnection>;
  /** Assente finché la stretta di mano non finisce. */
  connection?: IrohConnection;
  inVolo: number;
  abbandonata: boolean;
  timer?: NodeJS.Timeout;
}

/** Una connessione in prestito per **una** domanda. */
export interface Prestito {
  readonly connessa: Promise<IrohConnection>;
  /** `true` se c'era già: può essere morta senza che lo si sappia ancora. */
  readonly riusata: boolean;
  /** La domanda è finita, comunque sia andata. Si può chiamare più volte. */
  restituisci: () => void;
  /** Non è più buona: nessuna domanda nuova ci sale sopra. */
  abbandona: () => void;
}

export function eChiusa(connection: IrohConnection): boolean {
  return (connection.closeReason?.() ?? null) !== null;
}

export class Connessioni {
  readonly #apri: (target: string) => Promise<IrohConnection>;
  readonly #inattivita: number;
  readonly #voci = new Map<string, Voce>();

  public constructor(
    apri: (target: string) => Promise<IrohConnection>,
    options: { inattivitaMs?: number } = {},
  ) {
    this.#apri = apri;
    this.#inattivita = options.inattivitaMs ?? INATTIVITA_MS;
  }

  /** `chiave` dice a chi si parla, `target` dove trovarla: una chiave o un codice lungo. */
  public prendi(chiave: string, target: string): Prestito {
    // Finita, ma l'avviso non è ancora arrivato: non ci si sale sopra.
    const prima = this.#voci.get(chiave);
    if (prima?.connection !== undefined && eChiusa(prima.connection)) {
      this.#abbandona(chiave, prima);
    }

    const esistente = this.#voci.get(chiave);
    const voce = esistente ?? this.#nuova(chiave, target);
    const riusata = esistente?.connection !== undefined;

    clearTimeout(voce.timer);
    voce.inVolo += 1;

    let restituito = false;
    return {
      abbandona: () => this.#abbandona(chiave, voce),
      connessa: voce.connessa,
      restituisci: () => {
        if (restituito) return;
        restituito = true;
        voce.inVolo -= 1;
        this.#quandoVuota(chiave, voce);
      },
      riusata,
    };
  }

  /** Chiude subito, domande in volo comprese: un blocco vale adesso. */
  public chiudi(chiave: string): void {
    const voce = this.#voci.get(chiave);
    if (voce === undefined) return;

    this.#abbandona(chiave, voce);
    this.#stacca(voce);
  }

  public chiudiTutte(): void {
    for (const chiave of [...this.#voci.keys()]) {
      this.chiudi(chiave);
    }
  }

  #nuova(chiave: string, target: string): Voce {
    const voce: Voce = { abbandonata: false, connessa: this.#apri(target), inVolo: 0 };
    this.#voci.set(chiave, voce);

    voce.connessa.then(
      (connection) => {
        voce.connection = connection;

        // Chiusa dall'altra parte, o morta: chi arriva dopo ne apre un'altra.
        const finita = (): void => this.#abbandona(chiave, voce);
        connection.closed?.().then(finita, finita);

        // Chi l'aveva chiesta può essersi stancato di aspettare.
        this.#quandoVuota(chiave, voce);
      },
      () => this.#abbandona(chiave, voce),
    );

    return voce;
  }

  #abbandona(chiave: string, voce: Voce): void {
    voce.abbandonata = true;
    if (this.#voci.get(chiave) === voce) {
      this.#voci.delete(chiave);
    }
    this.#quandoVuota(chiave, voce);
  }

  #quandoVuota(chiave: string, voce: Voce): void {
    clearTimeout(voce.timer);
    if (voce.inVolo > 0) return;

    if (voce.abbandonata) {
      this.#stacca(voce);
      return;
    }

    if (voce.connection === undefined) return;

    voce.timer = setTimeout(() => this.#abbandona(chiave, voce), this.#inattivita);
    voce.timer.unref?.();
  }

  #stacca(voce: Voce): void {
    // Anche una stretta di mano che finisse dopo: nessuno la aspetta più.
    void voce.connessa.then(
      (connection) => connection.close(0n, []),
      () => undefined,
    );
  }
}
