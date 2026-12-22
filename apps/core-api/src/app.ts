import path from "node:path";

import rateLimit from "@fastify/rate-limit";
import swagger from "@fastify/swagger";
import type { AppConfig } from "@estia/config";
import { dataAtRisk, healthResponseSchema, type HealthResponse } from "@estia/contracts";
import Fastify, { LogController, type FastifyError, type FastifyInstance } from "fastify";

import { AccountService } from "./account/service.js";
import { PasswordService } from "./account/password.js";
import { registerAccountRoutes } from "./account/routes.js";
import { registerAdminRoutes } from "./admin/routes.js";
import { readMemoryLimit } from "./backup/memory.js";
import { registerBackupRoutes } from "./backup/routes.js";
import { BackupSchedule } from "./backup/schedule.js";
import { BackupSettingsService } from "./backup/service.settings.js";
import { SqliteSettingsRepository } from "./backup/settings.js";
import { buildBackupReport } from "./backup/report.js";
import {
  SqliteAuditRepository,
  SqliteInviteRepository,
  SqliteJoinRequestRepository,
} from "./admission/repository.js";
import { registerAdmissionRoutes } from "./admission/routes.js";
import { AdmissionService } from "./admission/service.js";
import { createTransactor, secureDataDirectory } from "./db/database.js";
import { prepareDatabase } from "./db/upgrade.js";
import {
  SqliteCommentLikeRepository,
  SqliteCommentRepository,
  SqliteLikeRepository,
  SqlitePostRepository,
  SqliteRemoteLikeRepository,
  SqliteRemoteCommentRepository,
} from "./feed/repository.js";
import { BachecheServite, TimelineDiRete } from "./feed/rete.js";
import { registerFeedRoutes } from "./feed/routes.js";
import { FeedService } from "./feed/service.js";
import { SqliteNotificheRepository } from "./notifiche/repository.js";
import { registerNotificheRoutes } from "./notifiche/routes.js";
import { NotificheService } from "./notifiche/service.js";
import { AccessiConPassword, SqliteAccessiRepository } from "./dispositivi/accessi.js";
import { AccessoDispositivi, SqliteAccessoRepository } from "./dispositivi/accesso.js";
import { ServizioDispositivo, ServizioIngresso, type Iniettore } from "./dispositivi/alpn.js";
import { INTESTAZIONE_CANALE, contrassegnoDi } from "./dispositivi/canale.js";
import { SqliteDeviceKeysRepository } from "./dispositivi/repository.js";
import { registerDispositiviRoutes } from "./dispositivi/routes.js";
import { DispositiviService } from "./dispositivi/service.js";
import { chiPuoScrivere, direttorioMessaggi, reteFraCase } from "./messaggi/direttorio.js";
import { SqliteMessaggiRepository } from "./messaggi/repository.js";
import { registerMessaggiRoutes } from "./messaggi/routes.js";
import { registerSvegliaRoutes } from "./sveglia/routes.js";
import { Svegliatore, type Consegna } from "./sveglia/service.js";
import { MessaggiService } from "./messaggi/service.js";
import { DomainError, errorBody } from "./errors.js";
import {
  SqliteRecoveryCodeRepository,
  SqliteSessionRepository,
  SqliteUserRepository,
} from "./identity/repository.js";
import { SqliteUiPreferencesRepository } from "./identity/preferences.js";
import { registerIdentityRoutes } from "./identity/routes.js";
import { IdentityService } from "./identity/service.js";
import { SqliteMediaRepository } from "./media/repository.js";
import { registerMediaRoutes } from "./media/routes.js";
import { MediaService } from "./media/service.js";
import { FilesystemMediaStorage } from "./media/storage.js";
import {
  buildAtRestReport,
  detectAtRestEncryption,
  LINUX_ROOTS,
  type Detection,
} from "./instance/atrest.js";
import { ConnectionOriginLog } from "./instance/origin.js";
import { InstanceEndpoint } from "./federation/endpoint.js";
import { registerFederationRoutes } from "./federation/routes.js";
import { SqliteSegnalazioniRepository } from "./segnalazioni/repository.js";
import { registerSegnalazioniRoutes } from "./segnalazioni/routes.js";
import { SegnalazioniService } from "./segnalazioni/service.js";
import { BattitoDelleIstanze } from "./federation/battito.js";
import { registerRelayRoutes } from "./federation/relay-routes.js";
import { RelayWatch } from "./federation/relays.js";
import { SqliteRemoteInstanceRepository } from "./federation/repository.js";
import { FederationService } from "./federation/service.js";
import { NetworkProbe } from "./network/probe.js";
import { SqliteFollowRepository } from "./profile/follows.js";
import { FollowService } from "./profile/follow-service.js";
import { SqliteStretteRepository, StretteService } from "./profile/strette.js";
import { SqliteProfileRepository } from "./profile/repository.js";
import { registerProfileRoutes } from "./profile/routes.js";
import { ProfileService } from "./profile/service.js";
import {
  effectiveProbe,
  readStoredProbe,
  writeStoredProbe,
  type ProbeMode,
} from "./network/settings.js";
import { inspectDataDurability } from "./instance/persistence.js";
import { detectInstallation } from "./update/installazione.js";
import {
  createSetupToken,
  deriveNetworkPublicId,
  deriveNetworkSecretKey,
  loadOrCreateIdentity,
} from "./instance/identity.js";
import { SqliteInstanceRepository } from "./instance/repository.js";
import { registerInstanceRoutes } from "./instance/routes.js";
import { InstanceService } from "./instance/service.js";
import type { DurabilityReport } from "./instance/persistence.js";
import { registerWebClient, resolveWebRoot } from "./web/static.js";

declare module "fastify" {
  interface FastifyInstance {
    /** Owned by the app, started by the process: tests must not get timers. */
    backupSchedule: BackupSchedule;
    backupSettings: BackupSettingsService;
    instanceService: InstanceService;
    identityService: IdentityService;
    admissionService: AdmissionService;
    feedService: FeedService;
    mediaService: MediaService;
    /** Esposto come gli altri: senza, non c'è modo di verificare che una
        ricerca in casa non parta verso la rete. */
    federationService: FederationService;
    messaggiService: MessaggiService;
    dispositiviService: DispositiviService;
    /** «Ho già un account» (ADR 0054): le prove lo chiamano senza la rete. */
    accessiConPassword: AccessiConPassword;
    accessoDispositivi: AccessoDispositivi;
    battito: BattitoDelleIstanze;
    relayWatch: RelayWatch;
    svegliatore: Svegliatore;
  }
}

const healthRouteSchema = {
  tags: ["health"],
  response: {
    200: healthResponseSchema,
  },
} as const;

export interface BuildAppOptions {
  /** Injected so the process can print it once; generated when absent. */
  setupToken?: string;
  now?: () => Date;
  /**
   * Where structured logs go. Exists so that tests can assert what the
   * instance does and does not write, which is how SECURITY_BASELINE §7 stops
   * being a promise and becomes a check.
   */
  logDestination?: NodeJS.WritableStream;
  /** Where the built client lives. Resolved from the module when absent. */
  webRoot?: string;
  /**
   * Overrides what the instance observes about encryption at rest. Exists so
   * that tests can present a machine, since the real one cannot be arranged.
   */
  atRest?: Detection;
  /**
   * Overrides the container memory limit the instance reads for itself. Exists
   * so tests can present a constrained container without being run in one.
   */
  memoryLimitBytes?: number;
  /**
   * Overrides what the instance concludes about the durability of its own data.
   * Exists so tests can present a container, since the one they run in is not
   * the one under test.
   */
  durability?: DurabilityReport;
  /**
   * Overrides the SQLite driver logic. Only here so tests can replace disk
   * databases with purely in-memory connections to isolate runs.
   */
  createTransactor?: typeof createTransactor;
  /**
   * Sostituisce il trasporto fra istanze, e soltanto quello. Esiste perché una
   * prova possa mettere un filo in processo fra due istanze intere: tutto il
   * resto — il protocollo, i permessi, i limiti, il collegamento dei servizi —
   * resta quello vero, che è ciò che la prova deve vedere
   * (`federation/filo-finto.ts`).
   */
  createEndpoint?: (chiavi: { secretKey: Uint8Array; publicKey: string }) => InstanceEndpoint;
  /** Al posto della chiamata vera al distributore o a `estia-sveglia`: per le prove. */
  consegnaSveglia?: Consegna;
}

export async function buildApp(
  config: AppConfig,
  options: BuildAppOptions = {},
): Promise<FastifyInstance> {
  const fastifyOptions: Record<string, unknown> = {
    logController: new LogController({
      disableRequestLogging: true,
    }),
    logger:
      config.logLevel === "silent"
        ? false
        : {
            level: config.logLevel,
            redact: {
              paths: [
                "req.headers.authorization",
                "req.headers.cookie",
                `req.headers["${INTESTAZIONE_CANALE}"]`,
                "res.headers.set-cookie",
              ],
              remove: true,
            },
            ...(options.logDestination === undefined ? {} : { stream: options.logDestination }),
          },
  };
  const app = Fastify(fastifyOptions) as unknown as FastifyInstance;

  // Kept so that a backup directory with nothing in it can be told apart from
  // an instance that simply booted a moment ago.
  const startedAt = options.now === undefined ? new Date() : options.now();

  // Which kinds of network reach this instance. Kept in memory and forgotten on
  // restart, and it keeps four counters rather than any address: that an
  // instance is reachable from outside is the administrator's business, from
  // which address is nobody's.
  const connections = new ConnectionOriginLog();

  app.addHook("onRequest", async (request) => {
    // Una richiesta portata da uno stream iroh non ha un indirizzo: è nata qui
    // dentro con `app.inject()`, per conto di una chiave (ADR 0044 §4). Contarla
    // come «loopback» sarebbe falso, e il suo IP non dice niente.
    if (contrassegnoDi(request) !== undefined) {
      return;
    }

    const origin = connections.record(
      request.ip,
      options.now === undefined ? new Date() : options.now(),
    );

    // The assumption the whole threat model rests on is that this instance is
    // not reachable from the Internet (SECURITY_BASELINE §5, «coperto per
    // costruzione»). If that stops being true, it stops quietly — unless it is
    // said. Once per kind, so a scan does not fill the log.
    //
    // Worded as an observation rather than a verdict: a port published through
    // Docker Desktop arrives from a public address with nothing exposed, so the
    // address alone does not establish a breach.
    if (origin === "public" && connections.isFirst(origin)) {
      request.log.warn(
        { event: "reached_from_outside" },
        "Una connessione è arrivata da un indirizzo né locale né della rete privata: controlla se l'istanza è esposta a Internet o se c'è un proxy davanti",
      );
    }
  });

  // Read once: a container's memory limit does not change while it runs.
  const memoryLimit = options.memoryLimitBytes ?? readMemoryLimit();

  // Before the schema moves forward, the instance backs itself up (ADR 0014).
  // Migrations are forward-only and SECURITY_BASELINE §8 makes the rollback of
  // an update the restore from a backup, so the point of return has to be
  // written before the first DDL statement — not a minute after boot, when the
  // scheduled backup would already be photographing the new schema.
  const { database, upgrade } = await prepareDatabase({
    backup: config.backup,
    dataDir: config.dataDir,
    logger: app.log,
    ...(options.now === undefined ? {} : { now: options.now }),
  });

  // Said out loud when it is not true. A directory that other users of the
  // machine can list is not the protection SECURITY_BASELINE §4 describes, and
  // the instance must not behave as though it were.
  const dataDirectorySecure = secureDataDirectory(config.dataDir);

  if (!dataDirectorySecure) {
    app.log.warn(
      { dataDir: config.dataDir, event: "data_dir_permissions_loose" },
      "La directory dei dati non è a 0700: altri utenti della stessa macchina potrebbero elencarla",
    );
  }

  // The loudest thing this instance can find out about itself: whether its own
  // data will still be there after the next update. An instance installed
  // without a volume works perfectly and loses everything on the first update.
  const durability = options.durability ?? inspectDataDurability(config.dataDir, LINUX_ROOTS);
  // Com'è fatta questa installazione non cambia mentre gira: si guarda una
  // volta, e serve solo a scrivere i comandi di aggiornamento giusti.
  const installation = detectInstallation(config.dataDir, LINUX_ROOTS);

  if (durability.durability === "ephemeral") {
    app.log.error(
      { dataDir: config.dataDir, event: "data_dir_not_persistent" },
      "I dati stanno dentro il container e non su un volume: al prossimo aggiornamento dell'immagine spariranno",
    );
  }

  // As loud as the one above, because it ends the same way. A volume nobody
  // named is carried over by `docker compose` and by nothing else, so a panel
  // that recreates the container hands the instance an empty one (ADR 0019).
  if (durability.durability === "anonymous") {
    app.log.error(
      { dataDir: config.dataDir, event: "data_dir_anonymous_volume" },
      "I dati stanno su un volume anonimo: si perdono ogni volta che il container viene ricreato senza docker compose",
    );
  }

  // Said out loud every boot, not only at setup: the escape hatch is for a
  // trial, and a trial that turned into somebody's board should be noisy.
  if (config.allowEphemeralData && dataAtRisk(durability.durability)) {
    app.log.warn(
      { dataDir: config.dataDir, event: "ephemeral_data_allowed" },
      "ESTIA_ALLOW_EPHEMERAL_DATA è attiva: l'istanza accetta di configurarsi su dati che non sopravvivranno a un aggiornamento",
    );
  }

  // Looked at once, at startup, and said out loud when it contradicts what the
  // administrator declared: an instance must never show a protection it does
  // not have (ADR 0007, requisito 2).
  const atRestReport = buildAtRestReport(
    options.atRest ?? detectAtRestEncryption(config.dataDir),
    config.atRestEncryption,
  );

  if (!atRestReport.consistent) {
    app.log.warn(
      {
        declared: atRestReport.declared,
        detected: atRestReport.detected,
        event: "at_rest_mismatch",
      },
      "La cifratura a riposo dichiarata non corrisponde a quella rilevata",
    );
  }

  const identity = loadOrCreateIdentity(config.dataDir);
  const clock = options.now === undefined ? {} : { now: options.now };

  const identityService = new IdentityService({
    ...clock,
    preferences: new SqliteUiPreferencesRepository(database),
    recoveryCodes: new SqliteRecoveryCodeRepository(database),
    sessions: new SqliteSessionRepository(database),
    users: new SqliteUserRepository(database),
  });

  const instanceService = new InstanceService({
    ...clock,
    identity: identityService,
    publicKey: identity.publicKey,
    repository: new SqliteInstanceRepository(database),
    setupToken: options.setupToken ?? createSetupToken(),
    transaction: createTransactor(database),
    // Shown while unconfigured, when the only person looking is the one about
    // to trust this instance with a community's photographs — and, since
    // ADR 0019, what makes the instance refuse to be configured at all when
    // those photographs would not survive the next update.
    durability: durability.durability,
    allowEphemeralData: config.allowEphemeralData,
    lingua: config.lingua,
  });

  const admissionService = new AdmissionService({
    ...clock,
    audit: new SqliteAuditRepository(database),
    identity: identityService,
    invites: new SqliteInviteRepository(database),
    requests: new SqliteJoinRequestRepository(database),
    transaction: createTransactor(database),
  });

  const mediaService = new MediaService({
    ...clock,
    limits: config.media,
    repository: new SqliteMediaRepository(database),
    // Media live beside the database, inside the data directory: one directory
    // to back up, one to encrypt at rest (SECURITY_BASELINE §6).
    storage: new FilesystemMediaStorage(path.join(config.dataDir, "media")),
  });

  // Said once at startup, so that an administrator who reads the log knows
  // whether a photo can still freeze the instance (ADR 0057).
  if (mediaService.thumbnailEngine.kind === "rust") {
    app.log.info(
      { engine: "rust" },
      "Thumbnails are made by the Rust module, off the main thread.",
    );
  } else if (mediaService.thumbnailEngine.reason === "missing") {
    app.log.warn(
      { detail: mediaService.thumbnailEngine.detail, engine: "wasm" },
      "The Rust thumbnail module is missing: thumbnails use WebAssembly on the main thread.",
    );
  }

  // Una sola istanza del repository dei post: la serve il feed di casa, e la
  // servono le bacheche che escono verso le altre istanze (ADR 0023).
  const postRepository = new SqlitePostRepository(database);
  // I cuori arrivati da fuori: una sola istanza, perché li scrive il protocollo
  // e li legge sia il feed sia la revoca di un follower (ADR 0025 §3).
  const cuoriRemoti = new SqliteRemoteLikeRepository(database);
  // I commenti arrivati da fuori (puntatori)
  const commentiRemoti = new SqliteRemoteCommentRepository(database);
  const commentRepository = new SqliteCommentRepository(database);

  const feedService = new FeedService({
    ...clock,
    comments: commentRepository,
    likes: new SqliteLikeRepository(database),
    commentLikes: new SqliteCommentLikeRepository(database),
    media: mediaService,
    posts: postRepository,
    remoteComments: commentiRemoti,
    transaction: createTransactor(database),
  });

  // Settings live in the database and the environment wins over them
  // (ADR 0016). The schedule is built here so that a change from the panel can
  // re-arm it, and started by the process so that no test ends up with a
  // backup running behind it.
  const backupSchedule = new BackupSchedule(
    { dataDir: config.dataDir, logger: app.log },
    config.backup,
  );

  // Una sola tabella di impostazioni, condivisa da chi ne ha bisogno.
  const settingsRepository = new SqliteSettingsRepository(database);

  const backupSettings = new BackupSettingsService({
    dataDir: config.dataDir,
    environment: config.backup,
    repository: settingsRepository,
    schedule: backupSchedule,
    ...clock,
  });

  backupSchedule.configure(backupSettings.resolve().config);

  app.decorate("backupSchedule", backupSchedule);
  app.decorate("backupSettings", backupSettings);
  app.decorate("admissionService", admissionService);
  app.decorate("feedService", feedService);
  app.decorate("identityService", identityService);
  app.decorate("instanceService", instanceService);
  app.decorate("mediaService", mediaService);

  // A ceiling over everything, with the tighter per-route limits keeping their
  // own numbers.
  //
  // It used to be `global: false`, so that a new route would not inherit a
  // limit nobody chose. The reasoning was sound for the shape of the routes at
  // the time and wrong for the threat model: SECURITY_BASELINE §2 says a home
  // network is not a trusted network — a compromised television is an attacker
  // on it — and «no limit unless someone remembered» leaves whatever nobody
  // remembered wide open. A default that only a deliberate route can loosen is
  // the safer direction to be wrong in.
  //
  // 600 a minute is far above any real client: a page of twenty posts with four
  // images each is eighty requests, once.
  await app.register(rateLimit, {
    global: true,
    max: 600,
    timeWindow: "1 minute",
    // Liveness must not depend on the limiter. A container whose health check
    // starts failing gets restarted, which would turn a burst of traffic into
    // an outage.
    allowList: (request) => request.url.startsWith("/health/"),
    // Le richieste dei Dispositivi arrivano tutte da `app.inject()`, quindi
    // dallo stesso indirizzo finto: il conto si fa per chiave, o tutte le app
    // di una Casa dividerebbero un limite solo.
    keyGenerator: (request) => {
      const canale = contrassegnoDi(request);

      return canale === undefined ? request.ip : `dispositivo:${canale.chiave}`;
    },
  });

  await app.register(swagger, {
    openapi: {
      info: {
        title: "ESTIA Core API",
        version: "0.0.0",
      },
      openapi: "3.0.3",
    },
  });

  app.setErrorHandler(async (error: FastifyError, request, reply) => {
    if (error instanceof DomainError) {
      // The code is logged, the credential that caused it never is.
      request.log.warn({ code: error.code, event: "request_rejected" }, "Request rejected");

      return reply.status(error.status).send(errorBody(error));
    }

    // Errors raised by Fastify and its plugins carry codes of their own
    // (`FST_ERR_…`), or none at all, as the rate limiter does. Those are not in
    // the phrase table (ADR 0046), so each becomes one of ours: a person told
    // "this request is not valid" after sending too many would be misled.
    if (error.statusCode !== undefined && error.statusCode < 500) {
      const code =
        error.statusCode === 429
          ? "troppe_richieste"
          : error.statusCode === 413
            ? "richiesta_troppo_grande"
            : "bad_request";
      // The detail names the field that failed validation, never its value.
      request.log.warn(
        { code: error.code, detail: error.message, event: "request_rejected" },
        "Request rejected",
      );

      return reply
        .status(error.statusCode)
        .send(errorBody(new DomainError(code, error.statusCode)));
    }

    request.log.error({ err: error, event: "request_failed" }, "Unhandled error");

    return reply.status(500).send(errorBody(new DomainError("internal_error", 500)));
  });

  app.get<{ Reply: HealthResponse }>("/health/live", { schema: healthRouteSchema }, async () => ({
    status: "ok",
  }));

  app.get<{ Reply: HealthResponse }>("/health/ready", { schema: healthRouteSchema }, async () => ({
    status: "ok",
  }));

  // The measurement rig of ADR 0018. Off unless asked for, and its start-up
  // can only produce a sentence in the diagnostics: a compiled module that
  // fails to load must never be able to stop an instance from booting.
  //
  // The setting lives in the panel and survives a restart, with the same rule
  // as the backups (ADR 0016): where the environment carries it, the panel
  // shows the value and refuses the edit instead of losing it at the next boot.
  //
  // Its network identity is derived from the instance key rather than drawn at
  // bind time, so it is the same key after a restart, after an image update and
  // after a restore from backup: whoever saved this instance's endpoint id
  // keeps being able to reach it.
  //
  // One key, one socket: the probe and the protocol of ADR 0021 share the
  // endpoint and are told apart by ALPN. Two endpoints on the same key would
  // publish one identity at two addresses, and a remote instance resolving that
  // key could land on the socket that does not speak what it wanted.
  const networkSecretKey = deriveNetworkSecretKey(identity);
  const endpoint =
    options.createEndpoint?.({
      publicKey: deriveNetworkPublicId(identity),
      secretKey: networkSecretKey,
    }) ?? new InstanceEndpoint(networkSecretKey, { udpPort: config.udpPort });
  const networkProbe = new NetworkProbe(endpoint);
  const profileRepository = new SqliteProfileRepository(database);
  const clockOption =
    options.now === undefined ? {} : { now: () => new Date(options.now?.() ?? Date.now()) };

  const profileService = new ProfileService({ profiles: profileRepository, ...clockOption });

  // Una sola, perché il battito di ADR 0041 legge lo stesso `last_seen_at` che
  // la federazione scrive: due istanze del repository sarebbero due verità.
  const remoteInstanceRepository = new SqliteRemoteInstanceRepository(database);

  // Il follow ha bisogno della federazione per uscire, e la federazione ha
  // bisogno del follow per sapere chi è «in contatto» (ADR 0022 §1). Si
  // costruisce la seconda e le si consegna il primo appena esiste.
  const federation = new FederationService({
    endpoint,
    profiles: profileService,
    // Read per call, never cached: an instance that is renamed introduces
    // itself with the new name from the next request, not the next restart.
    // Before setup there is no name, and «senza nome» is honest — a blank one
    // would look like a bug on the far side.
    instanceName: () => instanceService.getPublicView().name ?? "senza nome",
    remotes: remoteInstanceRepository,
    ...(options.now === undefined ? {} : { now: () => new Date(options.now?.() ?? Date.now()) }),
  });

  const followRepository = new SqliteFollowRepository(database);

  const followService = new FollowService({
    cuori: cuoriRemoti,
    federation,
    follows: followRepository,
    profiles: profileRepository,
    selfKey: () => endpoint.endpointId,
    ...clockOption,
  });

  federation.useFollows(followService);

  // La stretta di mano (ADR 0053): dopo i follow, perché ne legge le righe.
  const stretteService = new StretteService({
    follows: followRepository,
    nomeDi: (key) => federation.nomeDi(key),
    profiles: profileRepository,
    rete: federation,
    selfKey: () => endpoint.endpointId,
    strette: new SqliteStretteRepository(database),
    ...clockOption,
  });

  federation.useStrette(stretteService);

  // I contenuti che attraversano, nelle due direzioni (ADR 0023). Quello che
  // esce passa dalla prova della coppia; quello che entra si compone con il
  // feed di casa in un elenco solo, e nessuna delle due sorgenti conserva
  // niente dell'altra.
  federation.useBoards(
    new BachecheServite({
      collegata: (instanceKey) =>
        federation.list().some((r) => r.publicKey === instanceKey && r.state === "collegata"),
      commenti: commentiRemoti,
      comments: commentRepository,
      cuori: cuoriRemoti,
      follows: followRepository,
      media: mediaService,
      posts: postRepository,
      profiles: profileRepository,
    }),
  );

  const timelineDiRete = new TimelineDiRete({
    collegate: () =>
      federation
        .list()
        .filter((r) => r.state === "collegata")
        .map((r) => ({ declaredName: r.declaredName, instanceKey: r.publicKey })),
    comments: commentRepository,
    follows: followRepository,
    locale: (input) =>
      feedService.timeline(input.caller, {
        feed: "seguiti",
        limit: input.limit,
        ...(input.atOrBefore === undefined ? {} : { atOrBefore: input.atOrBefore }),
      }).posts,
    nomi: { nomeDi: (key) => federation.nomeDi(key) },
    rete: federation,
  });
  // Le notifiche non hanno una tabella propria e non ne avranno (ADR 0025 §4):
  // leggono le sei sorgenti che contengono già i fatti, e l'unica cosa che
  // scrivono è fin dove una persona ha guardato.
  const notificheService = new NotificheService({
    nomi: { nomeDi: (key) => federation.nomeDi(key) },
    notifiche: new SqliteNotificheRepository(database),
    ...clockOption,
  });

  app.decorate("federationService", federation);

  // L'accesso del Dispositivo (ADR 0044 §4–§5): due ALPN in più sullo stesso
  // endpoint, perché la chiave della Casa è una sola.
  const chiaviDiRete = new SqliteAccessoRepository(database);
  const accessoDispositivi = new AccessoDispositivi({
    identity: identityService,
    repository: chiaviDiRete,
    transaction: createTransactor(database),
    ...clockOption,
  });
  // «Ho già un account» (ADR 0054): nome e password, e un sì.
  const accessiConPassword = new AccessiConPassword({
    chiavi: chiaviDiRete,
    identity: identityService,
    repository: new SqliteAccessiRepository(database),
    transaction: createTransactor(database),
    ...clockOption,
  });

  identityService.useChiaviDiRete((sessionId) => accessoDispositivi.chiaveDellaSessione(sessionId));
  accessoDispositivi.useAmmissioni(admissionService);
  /** La chiave di rete della Casa per i QR, e il ticket solo dove la scoperta non c'è. */
  const reteDellaCasa = (): { chiave: string; ticket?: string } | undefined =>
    endpoint.endpointId === undefined
      ? undefined
      : {
          chiave: endpoint.endpointId,
          ...(endpoint.reachableByKey || endpoint.ticket === undefined
            ? {}
            : { ticket: endpoint.ticket }),
        };
  admissionService.useDopoApprovazione((requestId, userId) =>
    accessoDispositivi.dopoApprovazione(requestId, userId),
  );

  endpoint.register(networkProbe);
  endpoint.register(federation);
  endpoint.register(new ServizioIngresso(accessoDispositivi, accessiConPassword));
  endpoint.register(
    new ServizioDispositivo(
      accessoDispositivi,
      app as unknown as Iniettore,
      // Il corpo più grande che una rotta accetta: quello dei media.
      Math.max(config.media.maxBytes, 1024 * 1024),
    ),
  );
  // La mappa dei relay (ADR 0045 §2): gli adottati, e n0 solo quando tacciono
  // tutti. Si riapplica a ogni apertura del socket, perché la sonda può
  // chiuderlo e riaprirlo cambiando modo.
  const relayWatch = new RelayWatch({
    settings: settingsRepository,
    target: endpoint,
    collegata: (publicKey) => remoteInstanceRepository.findByKey(publicKey)?.state === "collegata",
    // Il livello 2 di §6 si offre solo se i collegamenti passano davvero dal relay.
    viaRelay: () =>
      remoteInstanceRepository
        .list()
        .some((remote) => remote.state === "collegata" && remote.lastReachedVia === "relay"),
    ...(options.now === undefined ? {} : { now: () => new Date(options.now?.() ?? Date.now()) }),
  });
  // Le Case collegate si dicono il relay che usano con il battito (§3).
  federation.useRelays(relayWatch);
  endpoint.onOpen(() => void relayWatch.check());
  relayWatch.start();
  app.decorate("relayWatch", relayWatch);

  const startingProbe = effectiveProbe({
    environment: config.network,
    stored: readStoredProbe(settingsRepository),
  });

  await networkProbe.apply(startingProbe.mode, { editable: !startingProbe.fromEnvironment });

  const networkReport = networkProbe.report();

  if (networkReport.state === "unavailable") {
    app.log.warn({ event: "network_probe_unavailable" }, networkReport.detail);
  } else if (networkReport.state === "ready") {
    app.log.info(
      { event: "network_probe_ready", endpointId: networkReport.endpointId },
      networkReport.detail,
    );
  }

  const deviceKeysRepository = new SqliteDeviceKeysRepository(database);
  const userRepository = new SqliteUserRepository(database);
  const dispositiviService = new DispositiviService({
    repository: deviceKeysRepository,
    users: userRepository,
    ...clockOption,
  });

  identityService.useDispositivi({
    inAttesa: (sessionId) => dispositiviService.inAttesa(sessionId),
    revocataDaAltri: (sessionId) => dispositiviService.revocataDaAltri(sessionId),
  });

  const messaggiService = new MessaggiService({
    repository: new SqliteMessaggiRepository(database),
    users: userRepository,
    ...clockOption,
  });

  // Quello che questa casa risponde alle altre, **per intero**: fino al
  // 2026-11-27 qui si collegavano soltanto KeyPackage e registro, e le altre
  // operazioni di ADR 0042 rispondevano «richiesta sconosciuta» su un'istanza
  // vera. Vedi `messaggi/direttorio.ts`.
  federation.useMessaggi(direttorioMessaggi(messaggiService, dispositiviService));

  // La casa che ordina (ADR 0042 §3). Quando non è questa, la coda non si
  // duplica: si chiede a lei, e se non risponde lo si dice.
  messaggiService.useRete(reteFraCase(federation, deriveNetworkPublicId(identity)));

  // Chi può far nascere qui una conversazione con un annuncio (ADR 0030 §1).
  messaggiService.useChiPuoScrivere(
    chiPuoScrivere({
      statoDi: (casa) => remoteInstanceRepository.findByKey(casa)?.state,
      strette: stretteService,
    }),
  );

  // Il battito di ADR 0041 non ha più una coda da risvegliare: la consegna in
  // busta di `ESTIA-E2E-v1` si è ritirata con il taglio di ADR 0038, e una casa
  // che torna si rilegge alla prossima richiesta di segnaposto (ADR 0042 §4.1).
  const battito = new BattitoDelleIstanze({
    federation,
    logger: app.log,
    remotes: remoteInstanceRepository,
    ...(options.now === undefined ? {} : { now: () => (options.now?.() ?? new Date()).getTime() }),
  });

  // La sveglia dei telefoni (ADR 0048): spenta finché chi amministra non l'accende.
  const svegliatore = new Svegliatore({
    database,
    settings: settingsRepository,
    svegliaUrl: config.svegliaUrl,
    ...(options.now === undefined ? {} : { now: options.now }),
    ...(options.consegnaSveglia === undefined ? {} : { consegna: options.consegnaSveglia }),
  });
  messaggiService.useSveglia((conversazione, tranne) => svegliatore.sveglia(conversazione, tranne));
  app.decorate("svegliatore", svegliatore);

  app.decorate("messaggiService", messaggiService);
  app.decorate("dispositiviService", dispositiviService);
  app.decorate("accessiConPassword", accessiConPassword);
  app.decorate("accessoDispositivi", accessoDispositivi);
  app.decorate("battito", battito);

  registerFederationRoutes(app, { battito, endpoint, federation, identity: identityService });
  registerRelayRoutes(app, {
    identity: identityService,
    now: () => new Date(options.now?.() ?? Date.now()),
    relayWatch,
    settings: settingsRepository,
  });

  // Le segnalazioni si visitano ([ADR 0047], [ADR 0049]): quelle dei membri di
  // qui rispondono alle collegate, quelle delle altre case si chiedono al
  // momento e non toccano il disco.
  const segnalazioniService = new SegnalazioniService({
    repository: new SqliteSegnalazioniRepository(database),
    rete: {
      chiaveDiQuesta: () => endpoint.endpointId,
      collegate: () =>
        federation
          .list()
          .filter((remota) => remota.state === "collegata")
          .map(({ declaredName, publicKey }) => ({ declaredName, publicKey })),
      replicaPresso: (target) => federation.replicaPresso(target),
      segnalazioniPresso: (target, istanza) => federation.segnalazioniPresso(target, istanza),
    },
    ...(options.now === undefined ? {} : { now: () => new Date(options.now?.() ?? Date.now()) }),
  });

  federation.useSegnalazioni(segnalazioniService);
  registerSegnalazioniRoutes(app, {
    identity: identityService,
    nomeDi: (key) => federation.nomeDi(key),
    segnalazioni: segnalazioniService,
  });
  registerProfileRoutes(
    app,
    {
      federation,
      feed: feedService,
      follows: followService,
      identity: identityService,
      profiles: profileService,
      rete: timelineDiRete,
      strette: stretteService,
    },
    { maxBytes: config.media.maxBytes },
  );
  const cambiaRete = async (mode: ProbeMode): Promise<void> => {
    if (config.network.probe !== "off") {
      throw new DomainError("network_probe_from_environment", 409);
    }

    await networkProbe.apply(mode);
    writeStoredProbe(settingsRepository, mode, new Date().toISOString());
  };

  registerInstanceRoutes(app, instanceService, () => cambiaRete("internet"));
  registerIdentityRoutes(app, identityService);
  registerDispositiviRoutes(app, {
    accesso: accessoDispositivi,
    accessi: accessiConPassword,
    casa: deriveNetworkPublicId(identity),
    rete: reteDellaCasa,
    dispositivi: dispositiviService,
    federation,
    identity: identityService,
  });
  registerMessaggiRoutes(app, { identity: identityService, messaggi: messaggiService });
  registerSvegliaRoutes(app, { identity: identityService, sveglia: svegliatore });
  registerAdminRoutes(app, {
    atRest: atRestReport,
    backups: () =>
      buildBackupReport({
        config: backupSettings.resolve().config,
        memoryLimitBytes: memoryLimit,
        startedAt,
        storedBytes: () => mediaService.bytesStored(),
        ...(options.now === undefined ? {} : { now: options.now }),
      }),
    connections: () => connections.summary(),
    network: {
      probe: async (ticket) => networkProbe.probe(ticket),
      report: () => networkProbe.report(),
      update: async (mode) => {
        await cambiaRete(mode);

        return networkProbe.report();
      },
    },
    dataDirectorySecure,
    durability,
    identity: identityService,
    instance: instanceService,
    gitSha: config.gitSha,
    installation,
    ...(upgrade === undefined ? {} : { lastUpgrade: upgrade }),
  });
  registerAccountRoutes(app, {
    account: new AccountService({
      ...clock,
      audit: new SqliteAuditRepository(database),
      database,
      follows: followService,
      media: mediaService,
      messaggi: messaggiService,
      transaction: createTransactor(database),
      users: userRepository,
    }),
    identity: identityService,
    password: new PasswordService({
      ...clock,
      audit: new SqliteAuditRepository(database),
      database,
      identity: identityService,
      transaction: createTransactor(database),
    }),
  });
  registerBackupRoutes(app, { backups: backupSettings, identity: identityService });
  registerAdmissionRoutes(app, {
    admission: admissionService,
    identity: identityService,
    rete: reteDellaCasa,
  });
  registerFeedRoutes(app, {
    feed: feedService,
    identity: identityService,
    rete: timelineDiRete,
  });
  registerNotificheRoutes(app, { identity: identityService, notifiche: notificheService });
  registerMediaRoutes(
    app,
    { identity: identityService, media: mediaService },
    { maxBytes: config.media.maxBytes },
  );

  app.get("/openapi.json", { schema: { hide: true } }, async () => app.swagger());

  await registerWebClient(app, options.webRoot ?? resolveWebRoot());

  app.addHook("onClose", async (instance) => {
    battito.stop();
    svegliatore.chiudi();
    relayWatch.stop();
    federation.close();
    backupSchedule.stop();
    await networkProbe.close();
    database.close();
    instance.log.info({ event: "core_api_stopped" }, "Core API stopped");
  });

  return app;
}
