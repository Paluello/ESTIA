import { randomUUID } from "node:crypto";
import type { DatabaseSync } from "node:sqlite";

import type { StrettaPersona, StrettaView } from "@estia/contracts";

import { DomainError } from "../errors.js";

import type { FollowRepository } from "./follows.js";
import type { ProfileRepository } from "./repository.js";

/**
 * La stretta di mano ([ADR 0053]).
 *
 * Come il follow, sta in due metà su due macchine: ogni Casa tiene, per ogni
 * suo membro, una riga per persona con **la sua mano** (`mia`) e **quella
 * dell'altra** (`sua`, come l'ha detta la sua Casa). Stretta vuol dire tutte e
 * due. Le regole che ne dipendono — chi può annunciare una conversazione, chi
 * riceve le chiavi — si controllano sempre sulle righe di chi deve dare.
 *
 * Chi abita la stessa Casa ha la **stretta di base** senza fare niente: non è
 * una riga, è un fatto (ADR 0053 §2). Una riga per due vicini c'è solo se si
 * stringono la mano davvero, sopra la base.
 *
 * [ADR 0053]: ../../../../docs/adr/0053-la-stretta-di-mano.md
 */

/** La casa di chi abita qui, nelle righe: come nei follow. */
export const LOCALE = "locale";

export type AzioneStretta = "tendi" | "ritira";

/** Che cosa la rete deve saper fare per la stretta, e nient'altro. */
export interface StrettaNetwork {
  /** `undefined` se l'altra casa non risponde o non conosce la coppia. */
  sendStretta(
    instanceKey: string,
    chi: string,
    da: string,
    azione: AzioneStretta,
  ): Promise<"tesa" | "stretta" | undefined>;
}

/** Ciò che il protocollo chiede alla stretta, per la porta in arrivo. */
export interface StretteDirectory {
  receiveStretta(input: {
    instance: string;
    chi: string;
    da: string;
    azione: AzioneStretta;
  }): "tesa" | "stretta" | undefined;
}

interface Riga {
  id: string;
  user_id: string;
  altra_casa: string;
  altro_username: string;
  mia: number;
  sua: number;
  mia_il: string | null;
  sua_il: string | null;
  stretta_il: string | null;
  completata_da: string | null;
  di_persona: number;
}

export class SqliteStretteRepository {
  public constructor(private readonly database: DatabaseSync) {}

  public find(userId: string, casa: string, username: string): Riga | undefined {
    return this.database
      .prepare("SELECT * FROM strette WHERE user_id = ? AND altra_casa = ? AND altro_username = ?")
      .get(userId, casa, username) as Riga | undefined;
  }

  public strette(userId: string): Riga[] {
    return this.database
      .prepare(
        "SELECT * FROM strette WHERE user_id = ? AND mia = 1 AND sua = 1 ORDER BY stretta_il DESC",
      )
      .all(userId) as unknown as Riga[];
  }

  /** Scrive una mano (la mia o la sua) e ricalcola la stretta. */
  public metti(input: {
    userId: string;
    casa: string;
    username: string;
    lato: "mia" | "sua";
    valore: boolean;
    at: string;
  }): Riga {
    const prima = this.find(input.userId, input.casa, input.username);
    const mia = input.lato === "mia" ? input.valore : prima?.mia === 1;
    const sua = input.lato === "sua" ? input.valore : prima?.sua === 1;
    const eraStretta = prima?.mia === 1 && prima.sua === 1;
    const stretta = mia && sua;
    const strettaIl = stretta ? (eraStretta ? prima.stretta_il : input.at) : null;
    const completataDa = stretta ? (eraStretta ? prima.completata_da : input.lato) : null;
    const miaIl = input.lato === "mia" ? (input.valore ? input.at : null) : (prima?.mia_il ?? null);
    const suaIl = input.lato === "sua" ? (input.valore ? input.at : null) : (prima?.sua_il ?? null);

    if (prima === undefined) {
      this.database
        .prepare(
          `INSERT INTO strette (id, user_id, altra_casa, altro_username, mia, sua, mia_il, sua_il, stretta_il, completata_da)
           VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
        )
        .run(
          randomUUID(),
          input.userId,
          input.casa,
          input.username,
          mia ? 1 : 0,
          sua ? 1 : 0,
          miaIl,
          suaIl,
          strettaIl,
          completataDa,
        );
    } else {
      this.database
        .prepare(
          `UPDATE strette SET mia = ?, sua = ?, mia_il = ?, sua_il = ?, stretta_il = ?, completata_da = ?
           WHERE id = ?`,
        )
        .run(mia ? 1 : 0, sua ? 1 : 0, miaIl, suaIl, strettaIl, completataDa, prima.id);
    }

    return this.find(input.userId, input.casa, input.username)!;
  }
}

export interface StretteServiceOptions {
  strette: SqliteStretteRepository;
  follows: Pick<FollowRepository, "findFollower" | "findFollowing">;
  profiles: Pick<ProfileRepository, "find" | "findByUsername">;
  rete: StrettaNetwork;
  /** La chiave di questa casa: un follow locale può essere scritto con lei o con «locale». */
  selfKey?: () => string | undefined;
  /** Il nome che un'altra casa dichiara per sé, per l'elenco. */
  nomeDi?: (instanceKey: string) => string | undefined;
  now?: () => Date;
}

export class StretteService implements StretteDirectory {
  readonly #strette: SqliteStretteRepository;
  readonly #follows: StretteServiceOptions["follows"];
  readonly #profiles: StretteServiceOptions["profiles"];
  readonly #rete: StrettaNetwork;
  readonly #selfKey: () => string | undefined;
  readonly #nomeDi: (instanceKey: string) => string | undefined;
  readonly #now: () => Date;

  public constructor(options: StretteServiceOptions) {
    this.#strette = options.strette;
    this.#follows = options.follows;
    this.#profiles = options.profiles;
    this.#rete = options.rete;
    this.#selfKey = options.selfKey ?? (() => undefined);
    this.#nomeDi = options.nomeDi ?? (() => undefined);
    this.#now = options.now ?? (() => new Date());
  }

  #isLocal(casa: string): boolean {
    return casa === LOCALE || casa === this.#selfKey();
  }

  #casa(casa: string): string {
    return this.#isLocal(casa) ? LOCALE : casa;
  }

  /**
   * Il follow nei due versi, guardato nelle righe di qui. Per chi abita la
   * stessa Casa le righe possono portare «locale» o la chiave della casa.
   */
  #siSeguonoAVicenda(userId: string, casa: string, username: string): boolean {
    const case_ = this.#isLocal(casa)
      ? [LOCALE, this.#selfKey()].filter((c): c is string => c !== undefined)
      : [casa];
    const segue = case_.some(
      (instance) =>
        this.#follows.findFollowing({ instance, userId, username })?.state === "accettato",
    );
    const seguito = case_.some(
      (instance) =>
        this.#follows.findFollower({ instance, userId, username })?.state === "accettato",
    );

    return segue && seguito;
  }

  /** La stretta fra un membro di qui e un'altra persona, come la vede lui. */
  public stato(
    user: { id: string; username: string },
    altra: { casa: string; username: string },
  ): StrettaView {
    const casa = this.#casa(altra.casa);
    const base = casa === LOCALE;
    const riga = this.#strette.find(user.id, casa, altra.username);
    const extra = base ? { base: true } : {};

    if (riga?.mia === 1 && riga.sua === 1) {
      return {
        ...extra,
        stato: "stretta",
        ...(riga.stretta_il === null ? {} : { il: riga.stretta_il }),
        ...(riga.di_persona === 1 ? { diPersona: true } : {}),
      };
    }

    if (riga?.mia === 1) {
      return { ...extra, stato: "tesa" };
    }

    if (riga?.sua === 1) {
      return { ...extra, stato: "ricevuta" };
    }

    // In casa si può sempre stringere la mano, sopra la base: i vicini li ha
    // già accolti chi amministra. Fuori serve il follow reciproco.
    const possibile = base || this.#siSeguonoAVicenda(user.id, casa, altra.username);

    return { ...extra, stato: possibile ? "possibile" : "nessuna" };
  }

  /** Tende la mano. Se l'altra persona l'aveva già tesa, la stretta c'è. */
  public async tendi(
    user: { id: string; username: string },
    altra: { casa: string; username: string },
  ): Promise<StrettaView> {
    const casa = this.#casa(altra.casa);
    const username = altra.username.trim().toLowerCase();
    const at = this.#now().toISOString();

    if (casa === LOCALE) {
      if (username === user.username) {
        throw new DomainError("stretta_con_te_stesso", 400);
      }

      const altro = this.#profiles.findByUsername(username);

      if (altro === undefined) {
        throw new DomainError("profilo_inesistente", 404);
      }

      this.#strette.metti({ at, casa, lato: "mia", userId: user.id, username, valore: true });
      this.#strette.metti({
        at,
        casa,
        lato: "sua",
        userId: altro.userId,
        username: user.username,
        valore: true,
      });

      return this.stato(user, { casa, username });
    }

    if (!this.#siSeguonoAVicenda(user.id, casa, username)) {
      throw new DomainError("serve_follow_reciproco", 409);
    }

    // La mano si scrive prima della chiamata: una casa spenta adesso non è
    // una mano che non è stata tesa, e quando l'altra tende la sua la stretta
    // si fa da qui.
    this.#strette.metti({ at, casa, lato: "mia", userId: user.id, username, valore: true });

    const esito = await this.#rete.sendStretta(casa, username, user.username, "tendi");

    if (esito === "stretta") {
      this.#strette.metti({ at, casa, lato: "sua", userId: user.id, username, valore: true });
    }

    return this.stato(user, { casa, username });
  }

  /**
   * Ritira la mano: scioglie la stretta, o ritira una mano ancora tesa. Vale
   * subito qui; l'altra casa la si avvisa, e se è spenta non importa, perché
   * la regola si controlla in chi dà (ADR 0053 §5).
   */
  public async sciogli(
    user: { id: string; username: string },
    altra: { casa: string; username: string },
  ): Promise<StrettaView> {
    const casa = this.#casa(altra.casa);
    const username = altra.username.trim().toLowerCase();
    const at = this.#now().toISOString();

    if (this.#strette.find(user.id, casa, username) === undefined) {
      return this.stato(user, { casa, username });
    }

    this.#strette.metti({ at, casa, lato: "mia", userId: user.id, username, valore: false });

    if (casa === LOCALE) {
      const altro = this.#profiles.findByUsername(username);

      if (altro !== undefined) {
        this.#strette.metti({
          at,
          casa,
          lato: "sua",
          userId: altro.userId,
          username: user.username,
          valore: false,
        });
      }
    } else {
      await this.#rete.sendStretta(casa, username, user.username, "ritira");
    }

    return this.stato(user, { casa, username });
  }

  /**
   * Da un'altra casa: `da`, di là, tende o ritira la mano verso `chi`, di qui.
   *
   * `undefined` vale per «non esiste» e per «non vi seguite a vicenda», con
   * la stessa risposta (ADR 0020 §1): la stretta non deve diventare un modo
   * di indovinare i nomi di una casa.
   */
  public receiveStretta(input: {
    instance: string;
    chi: string;
    da: string;
    azione: AzioneStretta;
  }): "tesa" | "stretta" | undefined {
    if (this.#isLocal(input.instance)) {
      return undefined;
    }

    const persona = this.#profiles.findByUsername(input.chi);

    if (persona === undefined) {
      return undefined;
    }

    const da = input.da.trim().toLowerCase();
    const at = this.#now().toISOString();

    if (input.azione === "ritira") {
      const riga = this.#strette.find(persona.userId, input.instance, da);

      if (riga === undefined) {
        return "tesa";
      }

      this.#strette.metti({
        at,
        casa: input.instance,
        lato: "sua",
        userId: persona.userId,
        username: da,
        valore: false,
      });

      return "tesa";
    }

    if (!this.#siSeguonoAVicenda(persona.userId, input.instance, da)) {
      return undefined;
    }

    const dopo = this.#strette.metti({
      at,
      casa: input.instance,
      lato: "sua",
      userId: persona.userId,
      username: da,
      valore: true,
    });

    return dopo.mia === 1 ? "stretta" : "tesa";
  }

  /**
   * Se `username`, della casa `casa`, ha la mano stretta con il membro
   * `userId` di qui. Per chi abita la stessa Casa vale sempre: la base.
   */
  public sonoStretti(userId: string, casa: string, username: string): boolean {
    if (this.#isLocal(casa)) {
      return true;
    }

    const riga = this.#strette.find(userId, casa, username.trim().toLowerCase());
    return riga?.mia === 1 && riga.sua === 1;
  }

  /** Le strette di un membro, fuori dalla base: le vede solo lui. */
  public elenco(userId: string): StrettaPersona[] {
    return this.#strette.strette(userId).map((riga) => {
      const locale = riga.altra_casa === LOCALE;
      const vicino = locale ? this.#profiles.findByUsername(riga.altro_username) : undefined;
      const istanza = locale ? undefined : this.#nomeDi(riga.altra_casa);

      return {
        username: riga.altro_username,
        displayName: vicino?.displayName ?? riga.altro_username,
        ...(locale ? {} : { instanceKey: riga.altra_casa }),
        ...(istanza === undefined ? {} : { istanza }),
        ...(riga.stretta_il === null ? {} : { il: riga.stretta_il }),
        ...(riga.di_persona === 1 ? { diPersona: true } : {}),
      };
    });
  }
}
