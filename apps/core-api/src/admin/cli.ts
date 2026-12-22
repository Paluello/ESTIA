import process from "node:process";
import readline from "node:readline/promises";
import { Writable } from "node:stream";

import {
  PASSWORD_MIN_LENGTH,
  USERNAME_PATTERN,
  createQrMatrix,
  type AccessoDaRiaprireView,
} from "@estia/contracts";
import { fraseDiErrore } from "@estia/lingue";

/**
 * Amministrare la Casa da un terminale, senza browser.
 *
 * Serve a chi la Casa la tiene su una macchina che non ha uno schermo e che
 * non sta sulla propria rete — una VPS raggiunta in SSH — e non può quindi
 * aprire il pannello. Gira dentro il container (`docker exec -it estia node
 * dist/admin/cli.js …`, o `estia invito` dalla CLI della macchina) e parla
 * con l'istanza accesa sulla stessa macchina, attraverso le stesse rotte del
 * pannello: nessun permesso in più, nessuna scorciatoia sul database. Chi non
 * conosce la password dell'amministratore qui non fa niente che non potrebbe
 * fare dal browser.
 */

const USAGE = `
ESTIA — amministrare la Casa dal terminale

  configura          Prima configurazione: nome della Casa e account amministratore.
                     Il codice di configurazione si passa in ESTIA_SETUP_TOKEN,
                     oppure viene chiesto.
  invito [usi] [ore] Crea un invito e lo disegna come QR, da inquadrare con l'app.
                     Di default vale per 1 persona e 7 giorni.
  casa               Mostra il collegamento della Casa, come QR e come testo: serve a
                     chi ha già un account ed entra da un dispositivo nuovo. Non
                     crea nessun invito.
  richieste          Mostra chi ha chiesto di entrare e ti fa approvare o rifiutare.
  accessi            Mostra chi sta provando a rientrare nel proprio account, e ti
                     fa riaprire quello di chi non ha più dispositivi né codice.
  accessi password <nome>
                     Dà una password provvisoria a chi ha dimenticato la sua.
  collega [chiave]   Senza chiave: mostra la chiave di questa Casa, le Case collegate
                     e ti fa accettare chi ha chiesto di collegarsi. Con la chiave
                     di un'altra Casa: le chiede di collegarsi.
  account            Elenca gli account della Casa e ti fa eliminare quelli che
                     non servono, uno alla volta, dopo una conferma.
  account elimina <nome>
                     Elimina subito quell'account, dopo la conferma.
  account libera <nome>
                     Il nome di un account eliminato resta fermo 30 giorni:
                     questo lo rende subito di nuovo disponibile.
`;

const BASE = `http://127.0.0.1:${process.env.ESTIA_PORT ?? "3000"}`;

interface Errore {
  code?: string;
  message?: string;
}

class ErroreCli extends Error {}

async function chiama<T>(
  metodo: "GET" | "POST" | "PUT" | "DELETE",
  percorso: string,
  corpo?: unknown,
  token?: string,
): Promise<T> {
  let risposta: Response;

  try {
    risposta = await fetch(`${BASE}${percorso}`, {
      method: metodo,
      headers: {
        ...(corpo === undefined ? {} : { "content-type": "application/json" }),
        ...(token === undefined ? {} : { authorization: `Bearer ${token}` }),
      },
      ...(corpo === undefined ? {} : { body: JSON.stringify(corpo) }),
    });
  } catch {
    throw new ErroreCli(
      `Non riesco a parlare con l'istanza su ${BASE}. È accesa? Guarda i log del container.`,
    );
  }

  if (risposta.status === 204) {
    return undefined as T;
  }

  const testo = await risposta.text();
  const dati = (testo === "" ? {} : JSON.parse(testo)) as T & Errore;

  if (!risposta.ok) {
    // Il codice è quello che si legge (ADR 0046 §3): la frase italiana, se
    // la tabella la conosce; altrimenti il messaggio che manda l'istanza.
    const ripiego = dati.message ?? `L'istanza ha risposto ${risposta.status}.`;
    throw new ErroreCli(
      dati.code === undefined
        ? ripiego
        : fraseDiErrore("it", { code: dati.code, message: ripiego }),
    );
  }

  return dati;
}

/**
 * Un'interfaccia sola per tutto il comando, con le righe in coda: con l'input
 * incollato o da pipe arrivano tutte insieme, e una riga letta prima che ci
 * sia una domanda non deve andare persa. Le domande segrete passano dalla
 * stessa, con l'eco spento.
 */
let muto = false;
const uscita = new Writable({
  write(pezzo: Buffer | string, _codifica, fatto) {
    if (!muto) {
      process.stdout.write(pezzo);
    }

    fatto();
  },
});
let interfaccia: readline.Interface | undefined;
const righe: string[] = [];
const inAttesa: { risolvi: (riga: string) => void; rifiuta: (errore: Error) => void }[] = [];
let finito = false;

function rl(): readline.Interface {
  if (interfaccia === undefined) {
    interfaccia = readline.createInterface({
      input: process.stdin,
      output: uscita,
      terminal: process.stdin.isTTY,
    });
    interfaccia.on("line", (riga) => {
      const chi = inAttesa.shift();

      if (chi === undefined) {
        righe.push(riga);
      } else {
        if (!process.stdin.isTTY) {
          uscita.write("\n");
        }

        chi.risolvi(riga);
      }
    });
    interfaccia.on("close", () => {
      finito = true;

      for (const chi of inAttesa.splice(0)) {
        chi.rifiuta(new ErroreCli("Interrotto."));
      }
    });
  }

  return interfaccia;
}

function chiedi(domanda: string): Promise<string> {
  rl();
  uscita.write(domanda);

  const pronta = righe.shift();

  if (pronta !== undefined) {
    if (!process.stdin.isTTY) {
      uscita.write("\n");
    }

    return Promise.resolve(pronta);
  }

  if (finito) {
    return Promise.reject(new ErroreCli("Interrotto."));
  }

  return new Promise((risolvi, rifiuta) => {
    inAttesa.push({ risolvi, rifiuta });
  });
}

/** Come `chiedi`, ma quello che si scrive non compare a video. */
async function chiediSegreto(domanda: string): Promise<string> {
  const domandaFatta = chiedi(domanda);

  muto = true;

  try {
    return await domandaFatta;
  } finally {
    muto = false;

    if (process.stdin.isTTY) {
      process.stdout.write("\n");
    }
  }
}

/**
 * Il QR coi mezzi blocchi: due righe di moduli per riga di testo, così resta
 * quadrato in un terminale normale. I moduli scuri sono spazi su fondo nero,
 * quelli chiari blocchi bianchi: scuro su chiaro, il verso che ogni lettore
 * conosce.
 */
export function qrPerTerminale(testo: string): string {
  const matrice = createQrMatrix(testo);
  const margine = 2;
  const lato = matrice.length + margine * 2;
  const scuro = (riga: number, colonna: number): boolean =>
    matrice[riga - margine]?.[colonna - margine] === true;

  const righe: string[] = [];

  for (let r = 0; r < lato; r += 2) {
    let riga = "";

    for (let c = 0; c < lato; c++) {
      const sopra = scuro(r, c);
      const sotto = r + 1 < lato && scuro(r + 1, c);

      riga += sopra ? (sotto ? " " : "▄") : sotto ? "▀" : "█";
    }

    // Colori espliciti, bianco su nero: il QR resta nel verso giusto anche in
    // un terminale a fondo chiaro.
    righe.push(`\x1b[97;40m${riga}\x1b[0m`);
  }

  return righe.join("\n");
}

async function accedi(): Promise<string> {
  const username = (await chiedi("Nome utente dell'amministratore: ")).trim();
  const password = await chiediSegreto("Password: ");
  const { token } = await chiama<{ token: string }>("POST", "/api/v1/auth/login", {
    username,
    password,
    deviceLabel: "Terminale",
  });

  return token;
}

/** Il motivo per cui la Casa rifiuterebbe questo nome utente, se lo rifiuterebbe. */
export function erroreUsername(valore: string): string | undefined {
  if (new RegExp(USERNAME_PATTERN).test(valore)) {
    return undefined;
  }

  if (valore !== valore.toLowerCase()) {
    return `Solo minuscole: per esempio «${valore.toLowerCase().replace(/^[^a-z0-9]+|[^a-z0-9]+$/g, "")}».`;
  }

  if (valore.length < 3 || valore.length > 32) {
    return "Fra 3 e 32 caratteri.";
  }

  return "Solo minuscole, numeri e . _ -, e deve iniziare e finire con una lettera o un numero.";
}

async function chiediFinché(
  domanda: string,
  errore: (valore: string) => string | undefined,
): Promise<string> {
  for (;;) {
    const valore = (await chiedi(domanda)).trim();
    const motivo = errore(valore);

    if (motivo === undefined) {
      return valore;
    }

    process.stdout.write(`${motivo}\n`);
  }
}

async function configura(): Promise<void> {
  const { state } = await chiama<{ state: string }>("GET", "/api/v1/instance");

  if (state !== "unconfigured") {
    throw new ErroreCli("Questa Casa è già configurata.");
  }

  const dallAmbiente = process.env.ESTIA_SETUP_TOKEN?.trim();
  const setupToken =
    dallAmbiente === undefined || dallAmbiente === ""
      ? (await chiedi("Codice di configurazione (è nei log del container): ")).trim()
      : dallAmbiente;

  await chiama("POST", "/api/v1/instance/setup/verify", { setupToken });

  // Si controlla qui quello che la Casa rifiuterebbe, e si richiede subito:
  // scoprirlo dopo la password ripetuta vuol dire rifare tutto.
  const name = await chiediFinché("Nome della Casa: ", (valore) =>
    valore === ""
      ? "Serve un nome."
      : valore.length > 100
        ? "Al massimo 100 caratteri."
        : undefined,
  );
  const adminUsername = await chiediFinché(
    "Il tuo nome utente (minuscole e numeri, anche . _ -): ",
    erroreUsername,
  );
  const adminDisplayName = (await chiedi("Come ti chiami (facoltativo): ")).trim();
  let adminPassword = "";

  for (;;) {
    adminPassword = await chiediSegreto(`Password (almeno ${PASSWORD_MIN_LENGTH} caratteri): `);

    if ([...adminPassword].length < PASSWORD_MIN_LENGTH) {
      process.stdout.write(`Troppo corta: servono almeno ${PASSWORD_MIN_LENGTH} caratteri.\n`);
      continue;
    }

    const ancora = await chiediSegreto("Ripetila: ");

    if (adminPassword === ancora) {
      break;
    }

    process.stdout.write("Non coincidono, riprova.\n");
  }

  const risposta = await chiediFinché(
    "Accendo EstiaNet, così l'app trova la Casa anche da fuori?\n" +
      "Usa i server pubblici di iroh, che vedono chiavi e indirizzi, mai i contenuti. [S/n] ",
    (valore) => (/^(s|si|sì|y|yes|n|no)?$/i.test(valore) ? undefined : "Rispondi s oppure n."),
  );
  const estiaNet = !/^n/i.test(risposta);

  const { recoveryCode } = await chiama<{ recoveryCode: string }>(
    "POST",
    "/api/v1/instance/setup",
    {
      name,
      setupToken,
      adminUsername,
      adminPassword,
      estiaNet,
      ...(adminDisplayName === "" ? {} : { adminDisplayName }),
    },
  );

  process.stdout.write(
    [
      "",
      "La Casa è configurata.",
      "",
      "Il codice del proprietario della Casa. Compare una volta sola: trascrivilo e tienilo",
      "fuori da questa macchina. Con questo e la password non perdi la Casa.",
      "",
      `    ${recoveryCode}`,
      "",
      "Adesso: estia invito",
      "",
    ].join("\n"),
  );
}

function numero(valore: string | undefined, predefinito: number): number {
  if (valore === undefined) {
    return predefinito;
  }

  const n = Number.parseInt(valore, 10);

  if (!Number.isInteger(n) || n < 1) {
    throw new ErroreCli(`«${valore}» non è un numero valido.`);
  }

  return n;
}

async function invito(usi: string | undefined, ore: string | undefined): Promise<void> {
  const token = await accedi();
  const maxUses = numero(usi, 1);
  const expiresInHours = numero(ore, 24 * 7);
  const crea = (): Promise<{ invite: { id: string }; qr?: string }> =>
    chiama(
      "POST",
      "/api/v1/admin/invites",
      { label: "Dal terminale", maxUses, expiresInHours },
      token,
    );
  const ritira = (id: string): Promise<void> =>
    chiama("DELETE", `/api/v1/admin/invites/${id}`, undefined, token);

  let creato = await crea();

  if (creato.qr === undefined) {
    // Senza la rete della Casa l'app non ha a chi bussare, e la rete parte
    // spenta (ADR 0018): la si accende qui, come dal pannello, chiedendolo.
    // L'invito senza QR si ritira, per non lasciarne in giro uno inutile.
    await ritira(creato.invite.id);

    const risposta = (
      await chiedi("\nLa rete della Casa è spenta, e senza l'app non la trova. La accendo? [S/n] ")
    ).trim();

    if (/^n/i.test(risposta)) {
      process.stdout.write("Va bene. Senza rete l'invito con il QR non si può fare.\n");
      return;
    }

    await chiama("PUT", "/api/v1/admin/network/settings", { mode: "internet" }, token);
    process.stdout.write("Accendo la rete…\n");

    for (let tentativo = 0; tentativo < 10; tentativo++) {
      creato = await crea();

      if (creato.qr !== undefined) {
        break;
      }

      await ritira(creato.invite.id);
      await new Promise((risolvi) => setTimeout(risolvi, 3000));
    }

    if (creato.qr === undefined) {
      throw new ErroreCli(
        "La rete non si è accesa entro mezzo minuto. Guarda i log del container (estia logs) e riprova.",
      );
    }
  }

  process.stdout.write(
    [
      "",
      qrPerTerminale(creato.qr),
      "",
      "Inquadralo con l'app ESTIA (entra con un invito), oppure incolla questo:",
      "",
      creato.qr,
      "",
      `Vale per ${maxUses === 1 ? "una persona" : `${maxUses} persone`} e ${expiresInHours} ore.`,
      "Quando qualcuno chiede di entrare: estia richieste",
      "",
    ].join("\n"),
  );
}

interface Richiesta {
  id: string;
  username: string;
  displayName: string;
  message: string;
  createdAt: string;
}

async function richieste(): Promise<void> {
  const token = await accedi();
  const { requests } = await chiama<{ requests: Richiesta[] }>(
    "GET",
    "/api/v1/admin/join-requests?status=pending",
    undefined,
    token,
  );

  if (requests.length === 0) {
    process.stdout.write("\nNessuna richiesta in attesa.\n");
    return;
  }

  for (const richiesta of requests) {
    const nome = richiesta.displayName === "" ? "" : ` (${richiesta.displayName})`;

    process.stdout.write(`\n@${richiesta.username}${nome}, ${richiesta.createdAt}\n`);

    if (richiesta.message !== "") {
      process.stdout.write(`  «${richiesta.message}»\n`);
    }

    const risposta = (await chiedi("  Approvi? [s = sì, n = rifiuta, invio = salta] ")).trim();

    if (/^s/i.test(risposta)) {
      await chiama("POST", `/api/v1/admin/join-requests/${richiesta.id}/approve`, {}, token);
      process.stdout.write("  Approvata: il dispositivo è dentro.\n");
    } else if (/^n/i.test(risposta)) {
      await chiama("POST", `/api/v1/admin/join-requests/${richiesta.id}/reject`, {}, token);
      process.stdout.write("  Rifiutata.\n");
    }
  }
}

interface CasaCollegata {
  publicKey: string;
  declaredName: string;
  state: string;
  lastSeenAt: string | null;
}

interface VistaRete {
  instances: CasaCollegata[];
  endpointId?: string;
  networkOn: boolean;
}

const STATI: Record<string, string> = {
  collegata: "collegata",
  richiesta_inviata: "aspetta che l'altra Casa accetti",
  richiesta_ricevuta: "ti ha chiesto di collegarsi",
  bloccata: "bloccata",
};

/**
 * Il collegamento fra Case (ADR 0020), come dalla sezione EstiaNet del
 * pannello: è una decisione in due, quindi da qui o si chiede o si accetta.
 */
async function collega(chiave: string | undefined): Promise<void> {
  const token = await accedi();
  let vista = await chiama<VistaRete>("GET", "/api/v1/federation", undefined, token);

  if (!vista.networkOn) {
    const risposta = (
      await chiedi(
        "\nLa rete della Casa è spenta, e senza le Case non si parlano. La accendo? [S/n] ",
      )
    ).trim();

    if (/^n/i.test(risposta)) {
      process.stdout.write("Va bene. Senza rete non ci si collega.\n");
      return;
    }

    await chiama("PUT", "/api/v1/admin/network/settings", { mode: "internet" }, token);
    vista = await chiama<VistaRete>("GET", "/api/v1/federation", undefined, token);
  }

  if (chiave !== undefined) {
    process.stdout.write("Chiedo il collegamento… può volerci qualche secondo.\n");
    vista = await chiama<VistaRete>(
      "POST",
      "/api/v1/federation/connections",
      { publicKey: chiave.trim() },
      token,
    );
    const casa = vista.instances.find((voce) => voce.publicKey === chiave.trim());

    process.stdout.write(
      casa?.state === "collegata"
        ? "Fatto: le due Case sono collegate.\n"
        : "Richiesta mandata. Il collegamento parte quando dall'altra Casa dicono di sì.\n",
    );
    return;
  }

  process.stdout.write(
    [
      "",
      "La chiave di questa Casa, da incollare nell'altra (pannello → EstiaNet →",
      "«Collega un'altra casa», oppure estia collega <chiave> dall'altra parte):",
      "",
      `    ${vista.endpointId ?? "(non ancora pronta: riprova fra un minuto)"}`,
      "",
    ].join("\n"),
  );

  if (vista.instances.length === 0) {
    process.stdout.write("\nNessuna Casa collegata, per ora.\n");
    return;
  }

  for (const casa of vista.instances) {
    const nome = casa.declaredName === "" ? "(senza nome)" : casa.declaredName;

    process.stdout.write(`\n${nome}: ${STATI[casa.state] ?? casa.state}\n  ${casa.publicKey}\n`);

    if (casa.state === "richiesta_ricevuta") {
      const risposta = (await chiedi("  Accetti? [s = sì, invio = non ora] ")).trim();

      if (/^s/i.test(risposta)) {
        await chiama(
          "POST",
          "/api/v1/federation/connections/accept",
          { publicKey: casa.publicKey },
          token,
        );
        process.stdout.write("  Collegate: adesso le due Case si parlano.\n");
      }
    }
  }
}

/**
 * Il collegamento della Casa (ADR 0054 §6): dice all'app dove bussare e
 * nient'altro. Non è un invito: da solo non fa entrare nessuno.
 */
async function casa(): Promise<void> {
  const token = await accedi();
  // La rete spenta si legge dalle impostazioni, non da un errore: così un
  // guasto vero resta un errore e non diventa «la accendo?».
  const accesa = async (): Promise<boolean> =>
    (await chiama<VistaRete>("GET", "/api/v1/federation", undefined, token)).networkOn;

  if (!(await accesa())) {
    const risposta = (
      await chiedi("\nLa rete della Casa è spenta, e l'app non la trova. La accendo? [S/n] ")
    ).trim();

    if (/^n/i.test(risposta)) {
      process.stdout.write("Va bene. Senza rete il collegamento non serve a niente.\n");
      return;
    }

    await chiama("PUT", "/api/v1/admin/network/settings", { mode: "internet" }, token);
    process.stdout.write("Accendo la rete…\n");

    for (let tentativo = 0; tentativo < 10 && !(await accesa()); tentativo++) {
      await new Promise((risolvi) => setTimeout(risolvi, 3000));
    }
  }

  const { qr } = await chiama<{ qr: string }>("GET", "/api/v1/dispositivi/casa", undefined, token);

  process.stdout.write(
    [
      "",
      qrPerTerminale(qr),
      "",
      "Nell'app ESTIA scegli «Ho già un account» e inquadralo, oppure incolla questo:",
      "",
      qr,
      "",
      "Poi scrivi nome utente e password. Non è un invito: chi non ha un account non entra.",
      "Se l'app chiede una conferma che non puoi dare: estia accessi",
      "",
    ].join("\n"),
  );
}

/** La password di un membro che l'ha dimenticata (ADR 0058). */
async function passwordProvvisoria(nome: string | undefined): Promise<void> {
  const cercato = nome?.trim().replace(/^@/, "").toLowerCase() ?? "";
  if (cercato === "") {
    throw new ErroreCli("Manca il nome: estia accessi password <nome>");
  }

  const token = await accedi();
  const { accounts } = await chiama<{ accounts: Account[] }>(
    "GET",
    "/api/v1/admin/accounts",
    undefined,
    token,
  );
  const chi = accounts.find((a) => a.username === cercato);
  if (chi === undefined) {
    throw new ErroreCli(`Su questa Casa non c'è nessun account @${cercato}.`);
  }

  process.stdout.write(
    [
      "",
      `La password di adesso di @${chi.username} smette di valere. I suoi dispositivi approvati`,
      "restano dentro, i browser entrati con la sola password escono.",
      "",
    ].join("\n"),
  );
  const conferma = (await chiedi(`Per continuare scrivi il nome (${chi.username}): `)).trim();
  if (conferma.replace(/^@/, "").toLowerCase() !== chi.username) {
    process.stdout.write("Il nome non coincide: non ho cambiato niente.\n");
    return;
  }

  const { password } = await chiama<{ password: string }>(
    "POST",
    `/api/v1/admin/accounts/${encodeURIComponent(chi.id)}/password`,
    undefined,
    token,
  );
  process.stdout.write(
    [
      "",
      `Password provvisoria di @${chi.username}, compare solo adesso:`,
      "",
      `  ${password}`,
      "",
      "Dagliela a voce o di persona, e digli di cambiarla appena entra.",
      "Se non ha più nessun dispositivo né il codice di recupero: «Ho già un account» nell'app,",
      "nome e questa password, poi estia accessi per riaprire l'account.",
      "",
    ].join("\n"),
  );
}

/**
 * Riaprire l'account a chi non ha più niente (ADR 0054 §4). Come per
 * l'eliminazione si riscrive il nome: escono tutti i dispositivi di prima, e
 * non si torna indietro.
 */
async function accessi(azione: string | undefined, nome: string | undefined): Promise<void> {
  if (azione !== undefined) {
    if (azione !== "password") {
      throw new ErroreCli(`«${azione}» non lo conosco. Si usa: estia accessi [password <nome>]`);
    }
    return passwordProvvisoria(nome);
  }

  const token = await accedi();
  const io = await chiama<{ username: string }>("GET", "/api/v1/auth/me", undefined, token);
  const elenco = await chiama<{ accessi: AccessoDaRiaprireView[] }>(
    "GET",
    "/api/v1/admin/accessi",
    undefined,
    token,
  );

  if (elenco.accessi.length === 0) {
    process.stdout.write(
      [
        "",
        "Nessuno sta provando a rientrare.",
        "",
        "Dal dispositivo nuovo: «Ho già un account», il collegamento della Casa (estia casa),",
        "nome utente e password. Quando l'app chiede la conferma, lasciala aperta e rilancia",
        "estia accessi entro dieci minuti.",
        "",
        "Se l'app è già dentro ma nei Messaggi aspetta il sì, non serve uscire: apri i",
        "Messaggi e rilancia estia accessi.",
        "",
        "Se qualcuno ha dimenticato la password: estia accessi password <nome>",
        "",
      ].join("\n"),
    );
    return;
  }

  process.stdout.write(
    [
      "",
      "Chi aspetta un sì per rientrare nel proprio account. Chi ha ancora un dispositivo dentro",
      "conferma da lì, e chi ha il codice di recupero usa quello: qui si riapre l'account",
      "solo a chi non ha più niente, e solo se sei sicuro che sia davvero quella persona.",
      "Un'app cancellata senza uscire risulta ancora fra i dispositivi, ma non può più",
      "confermare: riaprire l'account toglie anche quella.",
      "",
    ].join("\n"),
  );

  // Riaprire il proprio account chiude anche questa sessione: lo si fa per ultimo.
  const inOrdine = [...elenco.accessi].sort(
    (a, b) => Number(a.username === io.username) - Number(b.username === io.username),
  );

  for (const accesso of inOrdine) {
    const nome = accesso.displayName === "" ? "" : ` (${accesso.displayName})`;
    const stato =
      accesso.scadeIl === undefined
        ? "già dentro, aspetta il sì per le chat"
        : `scade fra ${Math.max(1, Math.ceil((Date.parse(accesso.scadeIl) - Date.now()) / 60_000))} min`;

    process.stdout.write(
      [
        "",
        `@${accesso.username}${nome}, da «${accesso.etichetta}», ${stato}`,
        "  Se riapri l'account:",
        "  - escono tutti i dispositivi di prima, e si chiudono tutte le sessioni;",
        "  - le chat ripartono da capo, finché un contatto non fa rientrare questa persona.",
        "",
      ].join("\n"),
    );

    const conferma = (
      await chiedi(`  Per riaprirlo scrivi il nome (${accesso.username}), invio = salta: `)
    ).trim();

    if (conferma === "") {
      continue;
    }

    if (conferma.replace(/^@/, "").toLowerCase() !== accesso.username) {
      process.stdout.write("  Il nome non coincide: non ho riaperto niente.\n");
      continue;
    }

    await chiama(
      "POST",
      `/api/v1/admin/accessi/${encodeURIComponent(accesso.id)}/riapri`,
      undefined,
      token,
    );
    process.stdout.write(
      [
        accesso.scadeIl === undefined
          ? `  Riaperto: «${accesso.etichetta}» è approvato. Chiudi del tutto l'app e riaprila.`
          : `  Riaperto: «${accesso.etichetta}» entra da solo fra qualche secondo.`,
        "  Poi, nell'app: Impostazioni → Dispositivi → Crea il codice di recupero.",
        "",
      ].join("\n"),
    );
  }
}

interface Account {
  id: string;
  username: string;
  displayName: string;
  role: string;
  createdAt: string;
  lastSeenAt?: string;
}

const RUOLI: Record<string, string> = {
  instance_admin: "amministratore",
  instance_moderator: "moderatore",
  member: "membro",
};

/** Solo il giorno: per riconoscere un account di prova basta quello. */
function giorno(iso: string | undefined): string {
  return iso === undefined ? "mai" : iso.slice(0, 10);
}

/**
 * Eliminare un account (ADR 0056). Si chiede di riscrivere il nome: è un
 * gesto che non si annulla, e un «s» dato di riflesso non basta.
 */
async function eliminaUno(token: string, chi: Account): Promise<boolean> {
  process.stdout.write(
    [
      "",
      `Stai per eliminare @${chi.username}. Non si torna indietro:`,
      "  - spariscono i suoi post, commenti, foto, messaggi e dispositivi;",
      "  - esce da tutti i gruppi, che continuano senza quell'account;",
      "  - il nome resta fermo per 30 giorni (estia account libera <nome> per liberarlo prima).",
      "",
    ].join("\n"),
  );

  const conferma = (await chiedi(`Per confermare scrivi il nome (${chi.username}): `)).trim();

  if (conferma.toLowerCase() !== chi.username) {
    process.stdout.write("Il nome non coincide: non ho eliminato niente.\n");
    return false;
  }

  const esito = await chiama<{ username: string; gruppiNonRaggiunti: number }>(
    "POST",
    `/api/v1/admin/accounts/${encodeURIComponent(chi.id)}/elimina`,
    { username: chi.username },
    token,
  );

  process.stdout.write(`Eliminato: @${esito.username}.\n`);

  if (esito.gruppiNonRaggiunti > 0) {
    process.stdout.write(
      `${esito.gruppiNonRaggiunti === 1 ? "Un gruppo" : `${esito.gruppiNonRaggiunti} gruppi`} di altre Case non ha risposto: lo scopriranno da sé quando chiedono chi c'è.\n`,
    );
  }

  return true;
}

async function account(azione: string | undefined, nome: string | undefined): Promise<void> {
  if (azione !== undefined && azione !== "elimina" && azione !== "libera") {
    throw new ErroreCli(
      `«${azione}» non lo conosco. Si usa: estia account [elimina <nome> | libera <nome>]`,
    );
  }

  if (azione !== undefined && (nome === undefined || nome.trim() === "")) {
    throw new ErroreCli(`Manca il nome: estia account ${azione} <nome>`);
  }

  const token = await accedi();

  if (azione === "libera" && nome !== undefined) {
    const cercato = nome.trim().replace(/^@/, "").toLowerCase();
    await chiama(
      "POST",
      `/api/v1/admin/accounts/nomi/${encodeURIComponent(cercato)}/libera`,
      undefined,
      token,
    );
    process.stdout.write(`Il nome ${cercato} è di nuovo libero.\n`);
    return;
  }

  const { accounts, nomiFermi } = await chiama<{
    accounts: Account[];
    nomiFermi: { username: string; liberoDal: string }[];
  }>("GET", "/api/v1/admin/accounts", undefined, token);

  if (nome !== undefined) {
    const cercato = nome.trim().replace(/^@/, "").toLowerCase();
    const chi = accounts.find((a) => a.username === cercato);

    if (chi === undefined) {
      throw new ErroreCli(`Su questa Casa non c'è nessun account @${cercato}.`);
    }

    await eliminaUno(token, chi);
    return;
  }

  process.stdout.write(`\nGli account di questa Casa (${accounts.length}):\n\n`);
  accounts.forEach((a, i) => {
    const nomeVisibile = a.displayName === a.username ? "" : ` (${a.displayName})`;
    process.stdout.write(
      `  ${String(i + 1).padStart(2)}. @${a.username}${nomeVisibile}, ${RUOLI[a.role] ?? a.role}, dal ${giorno(a.createdAt)}, ultimo accesso ${giorno(a.lastSeenAt)}\n`,
    );
  });

  if (nomiFermi.length > 0) {
    process.stdout.write("\nNomi di account eliminati, fermi per ora:\n\n");
    for (const fermo of nomiFermi) {
      process.stdout.write(`      ${fermo.username}, libero dal ${giorno(fermo.liberoDal)}\n`);
    }
    process.stdout.write("\n  Per liberarne uno subito: estia account libera <nome>\n");
  }

  for (;;) {
    const risposta = (
      await chiedi("\nQuale vuoi eliminare? [numero o nome, invio = nessuno] ")
    ).trim();

    if (risposta === "") {
      return;
    }

    const numero = Number.parseInt(risposta, 10);
    const chi =
      String(numero) === risposta
        ? accounts[numero - 1]
        : accounts.find((a) => a.username === risposta.replace(/^@/, "").toLowerCase());

    if (chi === undefined) {
      process.stdout.write("Non lo trovo nell'elenco.\n");
      continue;
    }

    try {
      if (await eliminaUno(token, chi)) {
        accounts.splice(accounts.indexOf(chi), 1);
      }
    } catch (errore) {
      if (!(errore instanceof ErroreCli)) {
        throw errore;
      }
      process.stdout.write(`${errore.message}\n`);
    }

    if (accounts.length === 0) {
      return;
    }
  }
}

async function main(argomenti: string[]): Promise<void> {
  const [comando, ...resto] = argomenti;

  switch (comando) {
    case "configura":
      return configura();
    case "invito":
      return invito(resto[0], resto[1]);
    case "casa":
      return casa();
    case "accessi":
      return accessi(resto[0], resto[1]);
    case "richieste":
      return richieste();
    case "collega":
      return collega(resto[0]);
    case "account":
      return account(resto[0], resto[1]);
    default:
      process.stdout.write(USAGE);
  }
}

if (process.argv[1]?.endsWith("cli.js") === true) {
  main(process.argv.slice(2))
    .catch((error: unknown) => {
      process.stderr.write(
        `\n${error instanceof ErroreCli ? error.message : "Qualcosa è andato storto."}\n`,
      );
      process.exitCode = 1;
    })
    .finally(() => interfaccia?.close());
}
