/**
 * Il campanello delle conversazioni: dice a chi aspetta **che** qualcosa è
 * cambiato, e in quale conversazione. Mai che cosa: il contenuto resta dove
 * sta, e l'app lo va a leggere con le rotte di sempre.
 *
 * Serve all'attesa lunga di `GET /api/v1/conversazioni/novita`: invece di
 * rileggere ogni dieci secondi, l'app chiede «svegliami quando cambia
 * qualcosa», e la risposta parte nel momento in cui una voce viene depositata,
 * arriva un segnaposto da un'altra casa, passa un handshake o qualcuno legge.
 *
 * Tutto in memoria, e va bene così: il cursore porta l'avvio del processo, e
 * dopo un riavvio chi aspettava riceve `tutte`, cioè «rileggi l'elenco».
 */

import { randomBytes } from "node:crypto";

/** Quanti suoni si ricordano: oltre, chi è rimasto indietro rilegge tutto. */
const TENUTI = 2_000;

export interface Novita {
  /** Da ripassare come `dopo` alla domanda seguente. */
  cursore: string;
  /** Le conversazioni che hanno suonato dopo il cursore, senza ripetizioni. */
  conversazioni: string[];
  /** Il cursore non vale più (riavvio, o troppo indietro): si rilegge tutto. */
  tutte: boolean;
}

interface Suono {
  seq: number;
  conversazione: string;
}

export class Campanello {
  readonly #avvio = randomBytes(4).toString("hex");
  #seq = 0;
  readonly #suoni: Suono[] = [];
  readonly #attese = new Set<() => void>();

  /** Qualcosa è cambiato in questa conversazione. */
  suona(conversazione: string): void {
    this.#seq += 1;
    this.#suoni.push({ seq: this.#seq, conversazione });
    if (this.#suoni.length > TENUTI) {
      this.#suoni.splice(0, this.#suoni.length - TENUTI);
    }
    for (const sveglia of [...this.#attese]) {
      sveglia();
    }
  }

  /** Il cursore di adesso. */
  cursore(): string {
    return `${this.#avvio}.${this.#seq}`;
  }

  /**
   * Ciò che è suonato dopo `dopo`, filtrato da `vede`. Senza niente di nuovo
   * aspetta fino a `ms`; un cursore assente o di un altro avvio risponde
   * subito con `tutte`.
   */
  async attendi(
    dopo: string | undefined,
    vede: (conversazione: string) => boolean,
    ms: number,
  ): Promise<Novita> {
    const da = this.#da(dopo);
    if (da === undefined) {
      return { cursore: this.cursore(), conversazioni: [], tutte: true };
    }

    const subito = this.#dopo(da, vede);
    if (subito.tutte || subito.conversazioni.length > 0 || ms <= 0) {
      return subito;
    }

    return new Promise<Novita>((resolve) => {
      let finita = false;
      const fine = (novita: Novita): void => {
        if (finita) return;
        finita = true;
        clearTimeout(timer);
        this.#attese.delete(sveglia);
        resolve(novita);
      };
      const sveglia = (): void => {
        const ora = this.#dopo(da, vede);
        // Un suono di una conversazione che chi aspetta non vede non lo
        // sveglia: continua ad aspettare.
        if (ora.tutte || ora.conversazioni.length > 0) {
          fine(ora);
        }
      };
      const timer = setTimeout(() => fine(this.#dopo(da, vede)), ms);
      timer.unref?.();
      this.#attese.add(sveglia);
    });
  }

  /** Quanti aspettano adesso: per le prove. */
  get inAttesa(): number {
    return this.#attese.size;
  }

  #da(dopo: string | undefined): number | undefined {
    if (dopo === undefined) return undefined;
    const [avvio, seq] = dopo.split(".");
    if (avvio !== this.#avvio || seq === undefined || !/^\d{1,15}$/.test(seq)) {
      return undefined;
    }
    const n = Number(seq);
    return n > this.#seq ? undefined : n;
  }

  #dopo(da: number, vede: (conversazione: string) => boolean): Novita {
    const cursore = this.cursore();
    const primo = this.#suoni[0];
    // Qualcosa fra il cursore e il più vecchio ricordato è andato perso.
    if (primo !== undefined && da < primo.seq - 1) {
      return { cursore, conversazioni: [], tutte: true };
    }
    const viste = new Set<string>();
    for (const suono of this.#suoni) {
      if (suono.seq > da && !viste.has(suono.conversazione) && vede(suono.conversazione)) {
        viste.add(suono.conversazione);
      }
    }
    return { cursore, conversazioni: [...viste], tutte: false };
  }
}
