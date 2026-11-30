/**
 * Quello che la schermata chiede.
 *
 * Il caso che conta di più è il secondo: un dispositivo che **non ha niente in
 * locale** e trova solo un Welcome sul canale. È la situazione di chiunque apra
 * una conversazione per la prima volta, e finché il Welcome non portava l'albero
 * con sé non funzionava — nei test glielo passavo io, che è il modo migliore per
 * non accorgersene.
 */
import { describe, expect, it, vi } from "vitest";

import { CASA, depositoFinto, istanzaFinta, portachiaviFinto } from "./finte.js";
import {
  annuncia,
  apriConversazione,
  daRiaccogliere,
  faiEntrare,
  leggi,
  manda,
  type Invito,
} from "./conversazione.js";
import { foglie } from "./gruppo.js";
import { ChiaveDiUnAltro, riprendi, type Contesto } from "./sessione.js";
import type { KeyPackage } from "ts-mls";

const ID_ANNA = "u-anna";
const ID_BRUNO = "u-bruno";

/** Anna e Bruno su un'istanza sola, ciascuno con il suo deposito e le sue chiavi. */
async function dueCase(): Promise<{
  anna: Contesto;
  bruno: Contesto;
  pacchettoBruno: KeyPackage;
  invitaBruno: Invito;
}> {
  const istanza = istanzaFinta();
  const chiaviAnna = await portachiaviFinto("anna");
  const chiaviBruno = await portachiaviFinto("bruno");
  istanza.ammetti("anna", chiaviAnna.chiaveDiFirma);
  istanza.ammetti("bruno", chiaviBruno.chiaveDiFirma);
  const pacchettoBruno = await chiaviBruno.pubblica();

  return {
    anna: { deposito: depositoFinto(), io: chiaviAnna, istanza: istanza.per(ID_ANNA) },
    bruno: { deposito: depositoFinto(), io: chiaviBruno, istanza: istanza.per(ID_BRUNO) },
    invitaBruno: () =>
      Promise.resolve({
        idDiChiEntra: ID_BRUNO,
        keyPackage: pacchettoBruno,
        membro: { casa: CASA, username: "bruno" },
      }),
    pacchettoBruno,
  };
}

const QUI = { id: "conv-1", ordinataQui: true };
const ALTROVE = { id: "conv-1", ordinataQui: false };
const nessunInvito: Invito = () => Promise.reject(new Error("Non si doveva invitare nessuno"));

describe("aprire una conversazione", () => {
  it("chi sta nella casa che ordina crea il gruppo e invita", async () => {
    const { anna, invitaBruno } = await dueCase();

    const apertura = await apriConversazione(anna, QUI, invitaBruno);

    expect(apertura.kind).toBe("pronta");
  });

  it("una chiave d'ingresso che nomina un altro resta fuori, e chi ne ha una buona entra", async () => {
    const { anna, pacchettoBruno } = await dueCase();
    const invito: Invito = () =>
      Promise.resolve([
        // La casa di Carla ha mandato, per lei, una chiave di Bruno.
        {
          idDiChiEntra: "u-carla",
          keyPackage: pacchettoBruno,
          membro: { casa: CASA, username: "carla" },
        },
        {
          idDiChiEntra: ID_BRUNO,
          keyPackage: pacchettoBruno,
          membro: { casa: CASA, username: "bruno" },
        },
      ]);

    const apertura = await apriConversazione(anna, QUI, invito);

    expect(apertura.kind).toBe("pronta");
    const inviti = (await anna.istanza.handshakeDopo("conv-1")).handshake;
    expect(inviti.map((h) => h.tipo)).toEqual(["commit"]);
    expect(apertura.kind === "pronta" && foglie(apertura.sessione.stato)).toHaveLength(2);
  });

  it("se tutte le chiavi nominano un altro, il gruppo non nasce", async () => {
    const { anna, pacchettoBruno } = await dueCase();
    const invito: Invito = () =>
      Promise.resolve({
        idDiChiEntra: "u-carla",
        keyPackage: pacchettoBruno,
        membro: { casa: CASA, username: "carla" },
      });

    await expect(apriConversazione(anna, QUI, invito)).rejects.toBeInstanceOf(ChiaveDiUnAltro);
    expect((await anna.istanza.handshakeDopo("conv-1")).handshake).toHaveLength(0);
  });

  it("un dispositivo senza niente in locale entra dal solo Welcome", async () => {
    const { anna, bruno, invitaBruno } = await dueCase();
    await apriConversazione(anna, QUI, invitaBruno);

    // Bruno non ha MAI aperto questa conversazione: deposito vuoto, e nessuno
    // gli passa l'albero. Deve bastargli il Welcome — e non deve invitare.
    expect((await apriConversazione(bruno, ALTROVE, nessunInvito)).kind).toBe("pronta");
  });

  it("riaprendo si riprende quella di prima, senza invitare di nuovo", async () => {
    const { anna, invitaBruno } = await dueCase();
    const invito = vi.fn(invitaBruno);

    await apriConversazione(anna, QUI, invito);
    await apriConversazione(anna, QUI, invito);

    expect(invito).toHaveBeenCalledTimes(1);
  });

  it("due dispositivi di chi crea fanno la corsa: il secondo non fallisce, entra nel gruppo del primo", async () => {
    const istanza = istanzaFinta();
    const telefono = await portachiaviFinto("anna");
    const browser = await portachiaviFinto("anna");
    const chiaviBruno = await portachiaviFinto("bruno");
    istanza.ammetti("anna", telefono.chiaveDiFirma);
    istanza.ammetti("anna", browser.chiaveDiFirma);
    istanza.ammetti("bruno", chiaviBruno.chiaveDiFirma);
    const pacchettoBruno = await chiaviBruno.pubblica();
    const invitaBruno: Invito = () =>
      Promise.resolve({
        idDiChiEntra: ID_BRUNO,
        keyPackage: pacchettoBruno,
        membro: { casa: CASA, username: "bruno" },
      });
    const dalTelefono: Contesto = {
      deposito: depositoFinto(),
      io: telefono,
      istanza: istanza.per(ID_ANNA),
    };
    const dalBrowser: Contesto = {
      deposito: depositoFinto(),
      io: browser,
      istanza: istanza.per(ID_ANNA),
    };

    // Il browser chiede l'invito, e mentre aspetta il telefono crea il gruppo.
    const inRitardo: Invito = async () => {
      await apriConversazione(dalTelefono, QUI, invitaBruno);
      return invitaBruno();
    };
    const apertura = await apriConversazione(dalBrowser, QUI, inRitardo);

    expect(apertura.kind).toBe("pronta");
    // Un gruppo solo: il primo commit è quello del telefono.
    const fila = (await dalBrowser.istanza.handshakeDopo("conv-1")).handshake;
    expect(fila.filter((h) => h.tipo === "commit" && h.epoch === 1)).toHaveLength(1);
  });

  it("chi sta altrove e non ha ancora un Welcome aspetta, e non crea un secondo gruppo", async () => {
    // Un gruppo creato da due parti è una corsa che uno dei due perde (§3).
    const { bruno } = await dueCase();

    expect(await apriConversazione(bruno, ALTROVE, nessunInvito)).toEqual({ kind: "in-attesa" });
  });

  it("un browser svuotato rientra dal punto di rientro, invece di creare un altro gruppo", async () => {
    const { anna, bruno, invitaBruno } = await dueCase();
    await apriConversazione(anna, QUI, invitaBruno);
    await apriConversazione(bruno, ALTROVE, nessunInvito);

    // Anna perde lo stato del gruppo. La conversazione la ordina la sua casa,
    // ma il gruppo esiste già: creare un gruppo nuovo sarebbe spaccarlo.
    const annaSvuotata: Contesto = { ...anna, deposito: depositoFinto() };
    const invito = vi.fn(invitaBruno);
    const apertura = await apriConversazione(annaSvuotata, QUI, invito);

    expect(apertura.kind).toBe("pronta");
    expect(invito).not.toHaveBeenCalled();
  });
});

describe("il giro completo che la schermata fa", () => {
  it("porta una riga da Anna a Bruno, con la risposta dentro la voce", async () => {
    const { anna, bruno, invitaBruno } = await dueCase();

    const perAnna = await apriConversazione(anna, QUI, invitaBruno);
    const perBruno = await apriConversazione(bruno, ALTROVE, nessunInvito);
    if (perAnna.kind !== "pronta" || perBruno.kind !== "pronta") {
      throw new Error("Le due sessioni dovevano essere pronte");
    }

    await manda(
      anna,
      perAnna.sessione,
      { testo: "ci vediamo alle 8" },
      "m1",
      "2026-08-26T10:00:00.000Z",
    );
    await manda(
      bruno,
      perBruno.sessione,
      { risponde: "m1", testo: "va bene" },
      "m2",
      "2026-08-26T10:01:00.000Z",
    );

    const letta = await leggi(bruno, perBruno.sessione);

    expect(letta.righe.map((r) => [r.id, r.testo, r.risponde])).toEqual([
      ["m1", "ci vediamo alle 8", undefined],
      ["m2", "va bene", "m1"],
    ]);
    expect(letta.nonRispondono).toEqual([]);
  });

  it("una voce aperta ma in una forma che non conosce non si mostra come testo", async () => {
    const { anna, invitaBruno } = await dueCase();
    const apertura = await apriConversazione(anna, QUI, invitaBruno);
    if (apertura.kind !== "pronta") {
      throw new Error("La sessione doveva essere pronta");
    }

    // Una voce cifrata correttamente ma non nella forma versionata: arriva da
    // un client di un'altra versione, o da uno sbagliato.
    const { invia } = await import("./sessione.js");
    await invia(anna, apertura.sessione, "testo nudo", "m1", "2026-08-26T10:00:00.000Z");

    const letta = await leggi(anna, apertura.sessione);
    expect(letta.righe[0]).toMatchObject({ id: "m1", stato: "non-si-apre" });
    expect(letta.righe[0]?.testo).toBeUndefined();
  });

  it("ciò che succede al gruppo si legge come un evento, non come una frase", async () => {
    const { anna, bruno, invitaBruno } = await dueCase();
    const apertura = await apriConversazione(anna, QUI, invitaBruno);
    const diBruno = await apriConversazione(bruno, ALTROVE, nessunInvito);
    if (apertura.kind !== "pronta" || diBruno.kind !== "pronta") {
      throw new Error("Le sessioni dovevano essere pronte");
    }

    await annuncia(
      anna,
      apertura.sessione,
      { chi: "carla@casa-di-prova", tipo: "ingresso" },
      "e1",
      "2026-08-26T10:00:00.000Z",
    );

    const letta = await leggi(bruno, diBruno.sessione);
    // Lo dice Anna, sigillato come una sua riga: è lei che l'ha fatta entrare.
    expect(letta.righe).toEqual([
      {
        attestata: true,
        createdAt: "2026-08-26T10:00:00.000Z",
        evento: { chi: "carla@casa-di-prova", tipo: "ingresso" },
        id: "e1",
        mittente: "anna@casa-di-prova",
        stato: "letta",
        testo: "",
      },
    ]);
  });

  it("in un gruppo crea solo chi deve: gli altri della stessa casa aspettano", async () => {
    const { anna, bruno, invitaBruno } = await dueCase();

    // Bruno sta nella casa che ordina, ma il gruppo non l'ha creato lui.
    expect(await apriConversazione(bruno, { ...QUI, creaQui: false }, nessunInvito)).toEqual({
      kind: "in-attesa",
    });

    // Anna sì, e invita tutti quelli che hanno una chiave: qui uno.
    const invitaTutti: Invito = async () => [await invitaBruno()].flat();
    expect((await apriConversazione(anna, { ...QUI, creaQui: true }, invitaTutti)).kind).toBe(
      "pronta",
    );
    expect((await apriConversazione(bruno, { ...QUI, creaQui: false }, nessunInvito)).kind).toBe(
      "pronta",
    );
  });
});

describe("un gruppo congelato (ADR 0042 §3, «Il trasloco»)", () => {
  /** La casa che ordinava è persa: la coda, il mazzo e il punto di rientro stavano lì. */
  const senzaChiOrdina = (ctx: Contesto): Contesto => {
    const persa = (): Promise<never> =>
      Promise.reject(new Error("La casa che ordina non risponde"));
    return {
      ...ctx,
      istanza: { ...ctx.istanza, handshakeDopo: persa, mazzo: persa, puntoDiRientro: persa },
    };
  };

  it("si riapre con ciò che il dispositivo aveva tenuto, senza chiedere niente a chi lo ordinava", async () => {
    const { anna, bruno, invitaBruno } = await dueCase();
    const perAnna = await apriConversazione(anna, QUI, invitaBruno);
    const perBruno = await apriConversazione(bruno, ALTROVE, nessunInvito);
    if (perAnna.kind !== "pronta" || perBruno.kind !== "pronta") {
      throw new Error("Le sessioni dovevano essere pronte");
    }
    await manda(anna, perAnna.sessione, { testo: "prima" }, "m1", "2026-08-26T10:00:00.000Z");

    // Come dopo aver ricaricato la pagina: in mano c'è solo il deposito.
    const dopo = senzaChiOrdina(bruno);
    await expect(apriConversazione(dopo, ALTROVE, nessunInvito)).rejects.toThrow(
      "La casa che ordina non risponde",
    );

    const riaperta = await apriConversazione(dopo, { ...ALTROVE, congelata: true }, nessunInvito);
    if (riaperta.kind !== "pronta") {
      throw new Error("Il gruppo congelato doveva riaprirsi");
    }
    expect(riaperta.sessione.catena).toEqual(perBruno.sessione.catena);

    const letta = await leggi(dopo, riaperta.sessione, undefined, undefined, { congelata: true });
    expect(letta.righe.map((r) => [r.stato, r.testo])).toEqual([["letta", "prima"]]);
  });

  it("un dispositivo che nel gruppo non c'era non lo apre, e non prova a entrarci", async () => {
    const { anna, bruno, invitaBruno } = await dueCase();
    await apriConversazione(anna, QUI, invitaBruno);

    // Bruno non l'ha mai aperto da qui: un Welcome ci sarebbe, ma il gruppo è
    // fermo e chi arriva dopo lo vede come lo vede un estraneo.
    expect(
      await apriConversazione(senzaChiOrdina(bruno), { ...ALTROVE, congelata: true }, nessunInvito),
    ).toEqual({ kind: "in-attesa" });
  });
});

describe("riaccogliere chi è stato riaperto (ADR 0054 §4)", () => {
  it("il dispositivo nuovo non rientra da sé: lo fa rientrare un contatto, e allora legge", async () => {
    const istanza = istanzaFinta();
    const chiaviAnna = await portachiaviFinto("anna");
    const vecchioBruno = await portachiaviFinto("bruno");
    istanza.ammetti("anna", chiaviAnna.chiaveDiFirma);
    istanza.ammetti("bruno", vecchioBruno.chiaveDiFirma);
    const pacchetto = await vecchioBruno.pubblica();
    const bruno = { casa: CASA, username: "bruno" };
    const anna: Contesto = {
      deposito: depositoFinto(),
      io: chiaviAnna,
      istanza: istanza.per(ID_ANNA),
    };
    const prima: Contesto = {
      deposito: depositoFinto(),
      io: vecchioBruno,
      istanza: istanza.per(ID_BRUNO),
    };
    await apriConversazione(anna, QUI, () =>
      Promise.resolve({ idDiChiEntra: ID_BRUNO, keyPackage: pacchetto, membro: bruno }),
    );
    expect((await apriConversazione(prima, ALTROVE, nessunInvito)).kind).toBe("pronta");

    // Chi amministra riapre l'account di Bruno: entra un telefono nuovo.
    istanza.riapri("bruno");
    const nuovoBruno = await portachiaviFinto("bruno");
    istanza.ammetti("bruno", nuovoBruno.chiaveDiFirma);
    const telefono: Contesto = {
      deposito: depositoFinto(),
      io: nuovoBruno,
      istanza: istanza.per(ID_BRUNO),
    };

    // Il telefono nuovo aspetta, e Anna vede che c'è da decidere.
    expect(await apriConversazione(telefono, ALTROVE, nessunInvito)).toEqual({
      kind: "in-attesa",
    });
    const sessione = (await riprendi(anna, "conv-1"))!;
    expect(await daRiaccogliere(anna, sessione, [bruno])).toEqual([bruno]);

    // Anna lo fa rientrare: la foglia vecchia esce nello stesso commit.
    const dopo = await faiEntrare(anna, sessione, { id: ID_BRUNO, membro: bruno }, [
      await nuovoBruno.pubblica(),
    ]);
    expect(await daRiaccogliere(anna, dopo, [bruno])).toEqual([]);
    expect((await apriConversazione(telefono, ALTROVE, nessunInvito)).kind).toBe("pronta");
  });

  it("chi ha ancora un dispositivo nel gruppo non va riaccolto: il nuovo lo fa entrare quello", async () => {
    const { anna, bruno, invitaBruno } = await dueCase();
    await apriConversazione(anna, QUI, invitaBruno);
    await apriConversazione(bruno, ALTROVE, nessunInvito);

    const sessione = (await riprendi(anna, "conv-1"))!;
    expect(await daRiaccogliere(anna, sessione, [{ casa: CASA, username: "bruno" }])).toEqual([]);
  });
});
