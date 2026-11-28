/**
 * I due versi del confine fra i messaggi e la rete ([ADR 0042](../../../../docs/adr/0042-come-mls-attraversa.md)),
 * e la regola di chi può scrivere a chi ([ADR 0030](../../../../docs/adr/0030-chi-puo-scrivere-a-chi.md)).
 *
 * `direttorioMessaggi` è ciò che questa casa **risponde** quando un'altra le
 * chiede qualcosa di una conversazione; `reteFraCase` è ciò che questa casa
 * **chiede** alle altre. Stanno qui, e non dentro `buildApp`, per una ragione
 * trovata il 2026-11-27: fino a quel giorno `buildApp` collegava soltanto il
 * prelievo dei KeyPackage e il registro delle chiavi. Coda, stato, segnaposto
 * e archivio erano costruiti, provati operazione per operazione — e **mai
 * collegati**: un'istanza vera rispondeva `richiesta_sconosciuta` a ognuna, e
 * una chat fra due case non funzionava. Le prove non lo vedevano perché
 * sostituivano il filo con chiamate dirette al servizio.
 *
 * Con il collegamento in una funzione sola, una prova può chiedere che ci sia
 * tutto: `direttorioMessaggi` ritorna `Required<MessaggiDirectory>`, quindi
 * un'operazione nuova che qui manca **non compila**; e
 * [`due-case-sul-filo.test.ts`](due-case-sul-filo.test.ts) fa parlare due
 * istanze intere attraverso il protocollo.
 */
import type { DispositiviService } from "../dispositivi/service.js";
import type { RemoteState } from "../federation/repository.js";
import {
  TIMEOUT_BATTITO_MS,
  type FederationService,
  type MessaggiDirectory,
} from "../federation/service.js";

import {
  eMotivoDiRifiuto,
  type ChiPuoScrivere,
  type MessaggiService,
  type ReteFraCase,
} from "./service.js";

/** Quello che questa casa risponde alle altre sulle conversazioni. */
export function direttorioMessaggi(
  messaggi: MessaggiService,
  dispositivi: DispositiviService,
): Required<MessaggiDirectory> {
  return {
    cambiaMembri: (richiesta) => messaggi.cambiaMembriRemoto(richiesta),
    chiaviDiFirmaDi: (username) => dispositivi.chiaviDiFirmaDi(username).chiavi,
    composizionePerCasa: (conversazioneId, remoteKey) =>
      messaggi.composizionePerCasa(conversazioneId, remoteKey),
    depositaHandshake: (record) => messaggi.depositaHandshakeRemoto(record),
    depositaStato: (conversazioneId, remoteKey, tipo, stato) =>
      messaggi.depositaStatoRemoto(conversazioneId, remoteKey, tipo, stato),
    manoStretta: (remoteKey, da, destinatario) =>
      messaggi.manoStretta(remoteKey, da, destinatario),
    getKeyPackages(username, tutti) {
      if (tutti === true) {
        return dispositivi
          .claimKeyPackagesPerNome(username)
          .map((preso) => ({ blob: preso.keyPackage, id: preso.deviceId }));
      }

      const preso = dispositivi.claimKeyPackagePerNome(username);
      return preso === null ? [] : [{ blob: preso.keyPackage, id: preso.deviceId }];
    },
    handshakeDa: (conversazioneId, remoteKey, options) =>
      messaggi.handshakeRemoti(conversazioneId, remoteKey, options),
    partecipa: (remoteKey) => messaggi.casaPartecipa(remoteKey),
    riceviComposizione: (conversazioneId, remoteKey, composizione) =>
      messaggi.riceviComposizione(conversazioneId, remoteKey, composizione),
    riceviSegnapostiSpinti: (spinta) => messaggi.riceviSegnapostiSpinti(spinta),
    segnapostiPerCasa: (conversazioneId, remoteKey, dopo) =>
      messaggi.segnapostiPerCasa(conversazioneId, remoteKey, dopo),
    stato: (conversazioneId, remoteKey, tipo) =>
      messaggi.statoRemoto(conversazioneId, remoteKey, tipo),
    vociPerCasa: (conversazioneId, remoteKey, ids) =>
      messaggi.vociPerCasa(conversazioneId, remoteKey, ids),
  };
}

/** Quello che questa casa chiede alle altre. `casa` è la sua chiave (ADR 0042 §0). */
export function reteFraCase(federation: FederationService, casa: string): ReteFraCase {
  return {
    annunciaComposizione: (altra, conversazioneId, composizione) =>
      federation.annunciaComposizioneA(altra, conversazioneId, composizione),
    async cambiaMembri(altra, conversazioneId, richiesta) {
      const esito = await federation.cambiaMembriPresso(altra, conversazioneId, richiesta);
      if (esito.esito !== "negato") {
        return esito;
      }

      // Un motivo che questa casa non conosce non diventa una frase inventata:
      // resta un rifiuto.
      return eMotivoDiRifiuto(esito.motivo)
        ? { esito: "negato", motivo: esito.motivo }
        : { esito: "rifiutato" };
    },
    casa,
    composizione: (altra, conversazioneId) => federation.composizionePresso(altra, conversazioneId),
    coda: (altra, conversazioneId, dopo) => federation.fetchHandshake(altra, conversazioneId, dopo),
    deposita: (altra, conversazioneId, busta) =>
      federation.depositaHandshakePresso(altra, conversazioneId, busta),
    depositaStato: (altra, conversazioneId, tipo, stato) =>
      federation.depositaStatoPresso(altra, conversazioneId, tipo, stato),
    leggiStato: (altra, conversazioneId, tipo) =>
      federation.leggiStatoPresso(altra, conversazioneId, tipo),
    // Il tetto del battito, non quello di una domanda ordinaria: è la stessa
    // domanda — «ci sei?» — e chi trasloca la fa a più case insieme.
    risponde: async (altra) => (await federation.ping(altra, TIMEOUT_BATTITO_MS)).reached,
    segnapostiDa: (altra, conversazioneId, dopo) =>
      federation.segnapostiDaPresso(altra, conversazioneId, dopo),
    spingiSegnaposti: (altra, spinta) => federation.spingiSegnapostiA(altra, spinta),
    ultimoContatto: (altra) =>
      federation.list().find((r) => r.publicKey === altra)?.lastSeenAt ?? undefined,
    visitaArchivio: (altra, conversazioneId, ids) =>
      federation.visitaArchivioPresso(altra, conversazioneId, ids),
  };
}

/**
 * Chi, da un'altra casa, può aprire una conversazione con qualcuno di qui, e
 * ricevere le sue chiavi.
 *
 * Una strada sola dal 2026-11-28 ([ADR 0053] §4): **la mano stretta** fra le
 * due persone, guardata nelle righe di qui. Prima c'erano due strade (ADR 0030
 * §1): un follow accettato, oppure due case collegate con la persona di qui
 * presente in rete. Un follow è un gesto a senso unico, e un collegamento lo
 * decide chi amministra, non le due persone: nessuno dei due diceva «sì, puoi
 * scrivermi».
 *
 * Una casa bloccata non passa mai. `da` è un campo del messaggio e non una
 * prova: per questo la stretta vale solo come permesso di **quella casa**
 * verso **quella persona** — un nome inventato non trova nessuna stretta.
 *
 * [ADR 0053]: ../../../../docs/adr/0053-la-stretta-di-mano.md
 */
export function chiPuoScrivere(dipendenze: {
  /** Lo stato del rapporto con una casa, o `undefined` se non la si è mai vista. */
  statoDi: (casa: string) => RemoteState | undefined;
  strette: { sonoStretti(userId: string, casa: string, username: string): boolean };
}): ChiPuoScrivere {
  const manoStretta: NonNullable<ChiPuoScrivere["manoStretta"]> = (casa, da, destinatario) =>
    dipendenze.statoDi(casa) !== "bloccata" &&
    dipendenze.strette.sonoStretti(destinatario.id, casa, da);

  return { manoStretta, puoAprire: manoStretta };
}
