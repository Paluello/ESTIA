/**
 * Il solo indirizzo che una persona può far chiamare alla propria Casa: il
 * punto d'arrivo del suo distributore UnifiedPush (ADR 0048 §2).
 *
 * È un URL scelto da fuori, e una Casa che lo chiamasse com'è diventerebbe un
 * modo per arrivare dove chi lo sceglie non arriva: il router di casa, il NAS,
 * un servizio che ascolta solo in locale. Quindi:
 *
 * - solo `https:`, sulla porta 443, senza credenziali nell'URL;
 * - il nome si risolve **nel momento della chiamata**, e ogni indirizzo che
 *   torna deve essere pubblico: niente loopback, reti private, link-local,
 *   CGNAT, multicast, riservati. Controllarlo solo alla registrazione non
 *   basterebbe, perché un nome può cambiare indirizzo dopo;
 * - la connessione usa l'indirizzo controllato, non una seconda risoluzione;
 * - nessun reindirizzamento, una risposta letta solo per lo stato, un tempo
 *   massimo breve.
 */
import { BlockList, isIP } from "node:net";
import { lookup as risolvi, type LookupAddress } from "node:dns";
import { request } from "node:https";

export const LUNGHEZZA_MASSIMA = 2048;
const TEMPO_MASSIMO_MS = 10_000;

const vietati = new BlockList();
for (const [rete, prefisso] of [
  ["0.0.0.0", 8],
  ["10.0.0.0", 8],
  ["100.64.0.0", 10],
  ["127.0.0.0", 8],
  ["169.254.0.0", 16],
  ["172.16.0.0", 12],
  ["192.0.0.0", 24],
  ["192.0.2.0", 24],
  ["192.88.99.0", 24],
  ["192.168.0.0", 16],
  ["198.18.0.0", 15],
  ["198.51.100.0", 24],
  ["203.0.113.0", 24],
  ["224.0.0.0", 4],
  ["240.0.0.0", 4],
] as const) {
  vietati.addSubnet(rete, prefisso, "ipv4");
}
for (const [rete, prefisso] of [
  ["::", 128],
  ["::1", 128],
  ["64:ff9b::", 96],
  ["64:ff9b:1::", 48],
  ["100::", 64],
  ["2001::", 23],
  ["2001:db8::", 32],
  ["2002::", 16],
  ["fc00::", 7],
  ["fe80::", 10],
  ["ff00::", 8],
] as const) {
  vietati.addSubnet(rete, prefisso, "ipv6");
}

/** Se un indirizzo IP si può chiamare da una Casa. */
export function indirizzoPubblico(ip: string): boolean {
  const famiglia = isIP(ip);
  if (famiglia === 0) {
    return false;
  }
  // Un IPv4 scritto come IPv6 («::ffff:10.0.0.1») vale per il suo IPv4. Non si
  // mette `::ffff:0:0/96` nella lista: `BlockList` vi farebbe ricadere ogni IPv4.
  const mappato = /^::ffff:(\d+\.\d+\.\d+\.\d+)$/i.exec(ip)?.[1];
  if (mappato !== undefined) {
    return indirizzoPubblico(mappato);
  }
  if (famiglia === 6 && /^::ffff:/i.test(ip)) {
    return false;
  }
  return !vietati.check(ip, famiglia === 4 ? "ipv4" : "ipv6");
}

/**
 * La forma dell'URL, prima di salvarlo. Un IP scritto nell'URL si controlla
 * subito; un nome si controlla a ogni chiamata.
 */
export function endpointValido(testo: string): URL | undefined {
  if (testo.length === 0 || testo.length > LUNGHEZZA_MASSIMA) {
    return undefined;
  }
  let url: URL;
  try {
    url = new URL(testo);
  } catch {
    return undefined;
  }
  if (
    url.protocol !== "https:" ||
    url.username !== "" ||
    url.password !== "" ||
    (url.port !== "" && url.port !== "443") ||
    url.hash !== ""
  ) {
    return undefined;
  }
  const nome = url.hostname.replace(/^\[|\]$/g, "");
  if (isIP(nome) !== 0) {
    return indirizzoPubblico(nome) ? url : undefined;
  }
  // Un nome senza punto è della rete locale («nas», «router»).
  if (!nome.includes(".") || nome.endsWith(".local") || nome.endsWith(".localhost")) {
    return undefined;
  }
  return url;
}

export type EsitoChiamata = "consegnata" | "sparita" | "rifiutata";

/**
 * La `lookup` che `https.request` usa al posto di quella di sistema: risolve,
 * e risponde con un errore se anche un solo indirizzo non è pubblico.
 */
function lookupPubblica(
  nome: string,
  opzioni: object,
  fatto: (errore: Error | null, indirizzo: string | LookupAddress[], famiglia?: number) => void,
): void {
  risolvi(nome, { all: true, verbatim: true }, (errore, indirizzi) => {
    if (errore !== null) {
      fatto(errore, []);
      return;
    }
    if (indirizzi.length === 0 || !indirizzi.every((a) => indirizzoPubblico(a.address))) {
      fatto(new Error("indirizzo non pubblico"), []);
      return;
    }
    const tutti = (opzioni as { all?: boolean }).all === true;
    if (tutti) {
      fatto(null, indirizzi);
    } else {
      const primo = indirizzi[0]!;
      fatto(null, primo.address, primo.family);
    }
  });
}

/**
 * Manda la sveglia al distributore: un corpo di un byte, senza niente dentro
 * che dica chi, cosa o da quale conversazione. `sparita` vuol dire che il
 * distributore non conosce più quell'indirizzo (404 o 410): la riga si toglie.
 */
export function chiamaEndpoint(testo: string): Promise<EsitoChiamata> {
  const url = endpointValido(testo);
  if (url === undefined) {
    return Promise.resolve("rifiutata");
  }
  return new Promise((resolve) => {
    const corpo = Buffer.from("1");
    const richiesta = request(
      url,
      {
        headers: {
          "content-length": String(corpo.byteLength),
          "content-type": "application/octet-stream",
          ttl: "300",
          urgency: "high",
        },
        lookup: lookupPubblica as never,
        method: "POST",
        timeout: TEMPO_MASSIMO_MS,
      },
      (risposta) => {
        const stato = risposta.statusCode ?? 0;
        risposta.resume();
        resolve(
          stato >= 200 && stato < 300
            ? "consegnata"
            : stato === 404 || stato === 410
              ? "sparita"
              : "rifiutata",
        );
      },
    );
    richiesta.on("timeout", () => richiesta.destroy(new Error("tempo scaduto")));
    richiesta.on("error", () => resolve("rifiutata"));
    richiesta.end(corpo);
  });
}
