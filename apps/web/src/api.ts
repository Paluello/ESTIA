import type {
  AccessoDaRiaprireView,
  AccessoInAttesaView,
  AttesaDelSiView,
  AccountDeletionResult,
  AccountView,
  CambiaPasswordRequest,
  ChiaveDiRecuperoView,
  DeleteOwnAccountRequest,
  PasswordProvvisoriaView,
  QrDellaCasaView,
  StatoPasswordView,
  NomeFermoView,
  AdminDiagnostics,
  AdoptCommunityRelay,
  CommunityRelaysView,
  ErrorResponse,
  IngressoEmessoView,
  BackupArchiveView,
  ConnectedInstanceView,
  ConnectionView,
  BackupKeyPairResponse,
  BackupSettingsView,
  UpdateBackupSettings,
  CommentView,
  CreateCommentRequest,
  CreatePostRequest,
  FeedKind,
  FeedSourcesResponse,
  LikeResponse,
  MediaView,
  StatoSvegliaView,
  PersonView,
  PostView,
  TimelinePage,
  AuditEventView,
  AuthenticatedUser,
  CreateInviteRequest,
  CreateInviteResponse,
  InstancePublicView,
  InstanceSetupRequest,
  InstanceSetupResponse,
  InviteView,
  NetworkProbeReport,
  NotificaFiltro,
  NotificaLente,
  NotifichePage,
  NotificheNuove,
  FederationPingResult,
  CasaView,
  CronologiaPage,
  KeyPackageMlsView,
  KeyPackagesMlsView,
  MieiKeyPackagesRequest,
  FederationView,
  FollowRequest,
  FollowsView,
  StrettaRequest,
  StrettaView,
  StretteView,
  ProfileSearchResult,
  ProfileView,
  UpdateProfileRequest,
  NetworkProbeResult,
  JoinRequestStatus,
  JoinRequestSubmission,
  JoinRequestView,
  LoginRequest,
  LoginResponse,
  RecoveryRequest,
  UiPreferences,
  RecoveryResponse,
  SearchScope,
  SessionView,
  UpdateCheckResult,
  DispositiviResponse,
  DeviceKeyView,
  KeyBackupView,
  PublishKeyPackagesRequest,
  RegisterDeviceKeyRequest,
  RegisterDeviceKeyResponse,
  SfidaView,
  SaveKeyBackupRequest,
  ArchivioPage,
  ChiaviDiFirmaView,
  ConversazioneView,
  CreaGruppoRequest,
  TraslocaGruppoRequest,
  CreateConversazioneRequest,
  MembroGruppoInput,
  RuoloGruppo,
  DepositaArchivioRequest,
  DepositaHandshakeRequest,
  GroupInfoView,
  HandshakePage,
  MazzoArchivioView,
  SaveGroupInfoRequest,
  SaveMazzoArchivioRequest,
  AvvisoView,
  CreaSegnalazioneRequest,
  ReplicaView,
  SegnalazioneView,
  VerdettoView,
} from "@estia/contracts";
import { fraseDiErrore } from "@estia/lingue";

import { linguaCorrente } from "./lingua.js";
import { t } from "./lingua.js";
import { chiedi } from "./piattaforma/app.js";

/**
 * Carries the machine-readable code, so screens can react to the cause.
 *
 * The message is what a person reads: the phrase of the code in the language
 * of the interface (ADR 0046), not the English the instance sends along.
 */
export class ApiError extends Error {
  public constructor(
    public readonly code: string,
    message: string,
    public readonly status: number,
  ) {
    super(message);
    this.name = "ApiError";
  }
}

function erroreDaRisposta(payload: unknown, ripiego: string, status: number): ApiError {
  const error = payload as Partial<ErrorResponse> | undefined;
  const code = error?.code ?? "unknown_error";
  const message = fraseDiErrore(linguaCorrente(), {
    code,
    message: error?.message ?? ripiego,
    ...(error?.params === undefined ? {} : { params: error.params }),
  });

  return new ApiError(code, message, status);
}

export interface RequestOptions {
  method?: string;
  body?: unknown;
  token?: string | undefined;
  /** Per annullare una richiesta superata da una più recente. */
  signal?: AbortSignal;
}

async function request<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const headers: Record<string, string> = {};

  if (options.body !== undefined) {
    headers["content-type"] = "application/json";
  }

  if (options.token !== undefined) {
    headers.authorization = `Bearer ${options.token}`;
  }

  const response = await chiedi(path, {
    headers,
    method: options.method ?? "GET",
    ...(options.signal === undefined ? {} : { signal: options.signal }),
    ...(options.body === undefined ? {} : { body: JSON.stringify(options.body) }),
  });

  if (response.status === 204) {
    return undefined as T;
  }

  const text = await response.text();
  const payload: unknown = text.length === 0 ? undefined : JSON.parse(text);

  if (!response.ok) {
    throw erroreDaRisposta(payload, t("comune.qualcosa_non_ha_funzionato"), response.status);
  }

  return payload as T;
}

export const api = {
  instance: (): Promise<InstancePublicView> => request("/api/v1/instance"),

  /** What the caller is arriving through. Says nothing about the instance. */
  connection: (): Promise<ConnectionView> => request("/api/v1/connection"),

  /** Dice solo se il codice è quello giusto. Non configura e non concede niente. */
  verifySetupToken: (setupToken: string): Promise<void> =>
    request("/api/v1/instance/setup/verify", { body: { setupToken }, method: "POST" }),

  setup: (body: InstanceSetupRequest): Promise<InstanceSetupResponse> =>
    request("/api/v1/instance/setup", { body, method: "POST" }),

  login: (body: LoginRequest): Promise<LoginResponse> =>
    request("/api/v1/auth/login", { body, method: "POST" }),

  recover: (body: RecoveryRequest): Promise<RecoveryResponse> =>
    request("/api/v1/auth/recover", { body, method: "POST" }),

  me: (token: string): Promise<AuthenticatedUser> => request("/api/v1/auth/me", { token }),

  updateAppearance: (token: string, body: UiPreferences): Promise<UiPreferences> =>
    request("/api/v1/me/appearance", { body, method: "PUT", token }),

  logout: (token: string): Promise<void> =>
    request("/api/v1/auth/logout", { method: "POST", token }),

  sessions: (token: string): Promise<{ sessions: SessionView[] }> =>
    request("/api/v1/auth/sessions", { token }),

  /** Un codice d'ingresso e il QR per collegare un'app nuova a questo account (ADR 0044 §5). */
  emettiIngresso: (token: string): Promise<IngressoEmessoView> =>
    request("/api/v1/dispositivi/ingressi", { method: "POST", token }),

  /** Chi sta entrando nel proprio account: solo da un dispositivo approvato (ADR 0054). */
  accessiInAttesa: (token: string): Promise<{ accessi: AccessoInAttesaView[] }> =>
    request("/api/v1/dispositivi/accessi", { token }),

  confermaAccesso: (token: string, id: string, numero: number): Promise<{ ok: true }> =>
    request(`/api/v1/dispositivi/accessi/${encodeURIComponent(id)}/conferma`, {
      body: { numero },
      method: "POST",
      token,
    }),

  rifiutaAccesso: (token: string, id: string): Promise<{ ok: true }> =>
    request(`/api/v1/dispositivi/accessi/${encodeURIComponent(id)}/rifiuta`, {
      method: "POST",
      token,
    }),

  /** Il numero per questo dispositivo, che è dentro e aspetta il sì per le chat. */
  chiediIlSi: (token: string): Promise<AttesaDelSiView> =>
    request("/api/v1/dispositivi/accessi", { method: "POST", token }),

  /** Il QR della Casa, per chi ha già un account e un telefono nuovo (ADR 0054 §6). */
  qrDellaCasa: (token: string): Promise<QrDellaCasaView> =>
    request("/api/v1/dispositivi/casa", { token }),

  /** Se l'account ha un codice di recupero delle chat, e da quando. */
  statoRecupero: (token: string): Promise<ChiaveDiRecuperoView> =>
    request("/api/v1/dispositivi/recupero", { token }),

  /** La propria password (ADR 0058). */
  statoPassword: (token: string): Promise<StatoPasswordView> =>
    request("/api/v1/account/password", { token }),

  cambiaPassword: (
    token: string,
    body: CambiaPasswordRequest,
  ): Promise<{ sessioniChiuse: number }> =>
    request("/api/v1/account/password", { body, method: "POST", token }),

  /** Chi amministra ne dà una provvisoria a un membro. Si vede una volta. */
  passwordProvvisoria: (token: string, id: string): Promise<PasswordProvvisoriaView> =>
    request(`/api/v1/admin/accounts/${encodeURIComponent(id)}/password`, {
      method: "POST",
      token,
    }),

  /** Eliminare il proprio account, con la password (ADR 0056). */
  eliminaMioAccount: (
    token: string,
    body: DeleteOwnAccountRequest,
  ): Promise<AccountDeletionResult> =>
    request("/api/v1/account/elimina", { body, method: "POST", token }),

  /** Gli account della Casa, per chi amministra. */
  accounts: (token: string): Promise<{ accounts: AccountView[]; nomiFermi: NomeFermoView[] }> =>
    request("/api/v1/admin/accounts", { token }),

  /** Il nome di un account eliminato torna libero subito, invece che dopo 30 giorni. */
  liberaNome: (token: string, username: string): Promise<void> =>
    request(`/api/v1/admin/accounts/nomi/${encodeURIComponent(username)}/libera`, {
      method: "POST",
      token,
    }),

  /** Chi amministra elimina un account, riscrivendone il nome. */
  eliminaAccount: (token: string, id: string, username: string): Promise<AccountDeletionResult> =>
    request(`/api/v1/admin/accounts/${encodeURIComponent(id)}/elimina`, {
      body: { username },
      method: "POST",
      token,
    }),

  revokeSession: (token: string, id: string): Promise<void> =>
    request(`/api/v1/auth/sessions/${id}`, { method: "DELETE", token }),

  join: (body: JoinRequestSubmission): Promise<JoinRequestView> =>
    request("/api/v1/join/request", { body, method: "POST" }),

  /**
   * The image goes up as the body of the request, already compressed by the
   * browser (ADR 0011). No file name is sent, and none would be used: the
   * instance builds the path from an identifier of its own.
   */
  uploadMedia: async (token: string, blob: Blob): Promise<MediaView> => {
    const response = await chiedi("/api/v1/media", {
      body: blob,
      headers: { authorization: `Bearer ${token}`, "content-type": blob.type },
      method: "POST",
    });

    const payload: unknown = await response.json();

    if (!response.ok) {
      throw erroreDaRisposta(payload, t("api.immagine_non_caricata"), response.status);
    }

    return payload as MediaView;
  },

  /** La sveglia dei telefoni (ADR 0048): lo stato visto da questa sessione. */
  statoSveglia: (token: string): Promise<StatoSvegliaView> =>
    request("/api/v1/dispositivi/sveglia", { token }),

  attivaSveglia: (token: string, attiva: boolean): Promise<StatoSvegliaView> =>
    request("/api/v1/admin/sveglia", { body: { attiva }, method: "PUT", token }),

  /** La foto del profilo (ADR 0055): un'immagine appena caricata con `uploadMedia`. */
  setAvatar: (token: string, mediaId: string): Promise<{ avatarId: string }> =>
    request("/api/v1/profile/avatar", { body: { mediaId }, method: "PUT", token }),

  removeAvatar: (token: string): Promise<void> =>
    request("/api/v1/profile/avatar", { method: "DELETE", token }),

  /**
   * Uno dei due feed. Non un filtro sopra un elenco unico: un post sta
   * nell'istanza oppure nella rete, mai in tutti e due (ADR 0018).
   */
  timeline: (
    token: string,
    options: {
      feed: FeedKind;
      cursor?: string;
      source?: string;
      instanceKey?: string;
    },
    signal?: AbortSignal,
  ): Promise<TimelinePage> => {
    const query = new URLSearchParams({ feed: options.feed });

    if (options.cursor !== undefined) {
      query.set("cursor", options.cursor);
    }
    if (options.source !== undefined) {
      query.set("source", options.source);
    }
    if (options.instanceKey !== undefined) {
      query.set("instanceKey", options.instanceKey);
    }

    return request(`/api/v1/posts?${query.toString()}`, {
      ...(signal !== undefined ? { signal } : {}),
      token,
    });
  },

  feedSources: (
    token: string,
    options?: { feed?: FeedKind },
    signal?: AbortSignal,
  ): Promise<FeedSourcesResponse> => {
    const query = new URLSearchParams();
    if (options?.feed !== undefined) {
      query.set("feed", options.feed);
    }
    const qs = query.toString();
    return request(`/api/v1/posts/sources${qs ? `?${qs}` : ""}`, {
      ...(signal !== undefined ? { signal } : {}),
      token,
    });
  },

  createPost: (token: string, body: CreatePostRequest): Promise<PostView> =>
    request("/api/v1/posts", { body, method: "POST", token }),

  deletePost: (token: string, id: string): Promise<void> =>
    request(`/api/v1/posts/${id}`, { method: "DELETE", token }),

  setPostHidden: (token: string, id: string, hidden: boolean): Promise<PostView> =>
    request(`/api/v1/posts/${id}/hidden`, { body: { hidden }, method: "POST", token }),

  setLike: (token: string, id: string, liked: boolean): Promise<LikeResponse> =>
    request(`/api/v1/posts/${id}/like`, { method: liked ? "PUT" : "DELETE", token }),

  getPost: (token: string, id: string): Promise<PostView> =>
    request(`/api/v1/posts/${id}`, { token }),

  comments: (token: string, id: string): Promise<{ comments: CommentView[] }> =>
    request(`/api/v1/posts/${id}/comments`, { token }),

  addComment: (token: string, id: string, body: CreateCommentRequest): Promise<CommentView> =>
    request(`/api/v1/posts/${id}/comments`, { body, method: "POST", token }),

  updateComment: (token: string, id: string, body: string): Promise<CommentView> =>
    request(`/api/v1/comments/${id}`, { body: { body }, method: "PATCH", token }),

  setCommentHidden: (token: string, id: string, hidden: boolean): Promise<CommentView> =>
    request(`/api/v1/comments/${id}/hidden`, { body: { hidden }, method: "POST", token }),

  setCommentLike: (token: string, id: string, liked: boolean): Promise<LikeResponse> =>
    request(`/api/v1/comments/${id}/like`, { method: liked ? "PUT" : "DELETE", token }),

  deleteComment: (token: string, id: string): Promise<void> =>
    request(`/api/v1/comments/${id}`, { method: "DELETE", token }),

  diagnostics: (token: string): Promise<AdminDiagnostics> =>
    request("/api/v1/admin/diagnostics", { token }),

  checkUpdates: (token: string): Promise<UpdateCheckResult> =>
    request("/api/v1/admin/updates/check", { method: "POST", token }),

  setNetworkProbe: (
    token: string,
    mode: "off" | "local" | "internet",
  ): Promise<NetworkProbeReport> =>
    request("/api/v1/admin/network/settings", { body: { mode }, method: "PUT", token }),

  probeNetwork: (token: string, ticket: string): Promise<NetworkProbeResult> =>
    request("/api/v1/admin/network/probe", { body: { ticket }, method: "POST", token }),

  // I relay della comunità (ADR 0045 §3): ogni azione rende la vista intera,
  // con il controllo già rifatto.
  communityRelays: (token: string): Promise<CommunityRelaysView> =>
    request("/api/v1/admin/network/relays", { token }),

  adoptCommunityRelay: (token: string, body: AdoptCommunityRelay): Promise<CommunityRelaysView> =>
    request("/api/v1/admin/network/relays", { body, method: "POST", token }),

  removeCommunityRelay: (token: string, url: string): Promise<CommunityRelaysView> =>
    request("/api/v1/admin/network/relays/remove", { body: { url }, method: "POST", token }),

  // Le connessioni fra istanze (ADR 0021). Ogni azione restituisce la vista
  // intera invece di una riga: lo stato di un collegamento cambia anche
  // dall'altra parte, e una risposta parziale mostrerebbe metà verità.
  profile: (token: string): Promise<ProfileView> => request("/api/v1/profile", { token }),

  updateProfile: (token: string, body: UpdateProfileRequest): Promise<ProfileView> =>
    request("/api/v1/profile", { body, method: "PUT", token }),

  // Una ricerca chiede in casa e alle istanze collegate, e aspetta la più
  // lenta. Non c'è nessun indice: ADR 0018 l'ha tolto il 2026-08-20 perché una
  // riga d'indice è una copia che sopravvive a chi nomina.
  searchProfiles: (
    token: string,
    term: string,
    ambito: SearchScope,
    signal?: AbortSignal,
  ): Promise<ProfileSearchResult> =>
    request(`/api/v1/profiles?q=${encodeURIComponent(term)}&ambito=${ambito}`, {
      token,
      ...(signal === undefined ? {} : { signal }),
    }),

  /** Dove si sta cercando, quando si cerca nella rete. Solo i nomi dichiarati. */
  connectedInstances: (token: string): Promise<{ instances: ConnectedInstanceView[] }> =>
    request("/api/v1/instances", { token }),

  /** La pagina di una persona: chi è, e che rapporto hai con lei. */
  person: (token: string, username: string): Promise<PersonView> =>
    request(`/api/v1/profiles/${encodeURIComponent(username)}`, { token }),

  /** Una persona di un'altra istanza: visita `profilo` sul protocollo. */
  remotePerson: (token: string, instanceKey: string, username: string): Promise<PersonView> =>
    request(`/api/v1/remote/${encodeURIComponent(instanceKey)}/${encodeURIComponent(username)}`, {
      token,
    }),

  /** I suoi post, nella lente in cui si sta guardando. */
  personPosts: (
    token: string,
    username: string,
    options: { feed: FeedKind; cursor?: string },
  ): Promise<TimelinePage> => {
    const query = new URLSearchParams({ feed: options.feed });

    if (options.cursor !== undefined) {
      query.set("cursor", options.cursor);
    }

    return request(`/api/v1/profiles/${encodeURIComponent(username)}/posts?${query.toString()}`, {
      token,
    });
  },

  /** I post di una persona remota: la stessa bacheca, per un nome solo. */
  remotePersonPosts: (
    token: string,
    instanceKey: string,
    username: string,
    options: { cursor?: string } = {},
  ): Promise<TimelinePage> => {
    const query = new URLSearchParams();

    if (options.cursor !== undefined) {
      query.set("cursor", options.cursor);
    }

    const coda = query.size === 0 ? "" : `?${query.toString()}`;

    return request(
      `/api/v1/remote/${encodeURIComponent(instanceKey)}/${encodeURIComponent(username)}/posts${coda}`,
      { token },
    );
  },

  /**
   * Un cuore su un post di un'altra casa ([ADR 0025]).
   *
   * Separato da `setLike` e non un suo parametro: l'indirizzo è diverso, la
   * cosa che può andare storta è diversa — quella casa può essere spenta — e
   * chi chiama deve trattare il fallimento invece di ignorarlo.
   */
  setRemoteLike: (
    token: string,
    origine: { instanceKey: string; username: string },
    id: string,
    liked: boolean,
  ): Promise<LikeResponse> =>
    request(
      `/api/v1/remote/${encodeURIComponent(origine.instanceKey)}/${encodeURIComponent(
        origine.username,
      )}/posts/${encodeURIComponent(id)}/cuore`,
      { method: liked ? "PUT" : "DELETE", token },
    ),

  addRemoteComment: (
    token: string,
    origine: { instanceKey: string; username: string },
    postId: string,
    body: CreateCommentRequest,
  ): Promise<CommentView> =>
    request(
      `/api/v1/remote/${encodeURIComponent(origine.instanceKey)}/${encodeURIComponent(
        origine.username,
      )}/posts/${encodeURIComponent(postId)}/comments`,
      { method: "POST", body, token },
    ),

  getRemotePost: (
    token: string,
    origine: { instanceKey: string; username: string },
    id: string,
  ): Promise<PostView> =>
    request(
      `/api/v1/remote/${encodeURIComponent(origine.instanceKey)}/${encodeURIComponent(
        origine.username,
      )}/posts/${encodeURIComponent(id)}`,
      { token },
    ),

  remoteComments: (
    token: string,
    origine: { instanceKey: string; username: string },
    id: string,
  ): Promise<{ comments: CommentView[] }> =>
    request(
      `/api/v1/remote/${encodeURIComponent(origine.instanceKey)}/${encodeURIComponent(
        origine.username,
      )}/posts/${encodeURIComponent(id)}/comments`,
      { token },
    ),

  getPublicComment: (
    token: string,
    _instanceKey: string,
    commentId: string,
  ): Promise<{ body: string }> =>
    request<{ body: string }>(`/api/v1/public/comments/${encodeURIComponent(commentId)}`, {
      token,
    }),

  notifiche: (
    token: string,
    options: { filtro: NotificaFiltro; lente: NotificaLente; cursor?: string },
  ): Promise<NotifichePage> => {
    const query = new URLSearchParams({ filtro: options.filtro, lente: options.lente });

    if (options.cursor !== undefined) {
      query.set("cursor", options.cursor);
    }

    return request(`/api/v1/notifiche?${query.toString()}`, { token });
  },

  notificheNuove: (token: string, signal?: AbortSignal): Promise<NotificheNuove> =>
    request("/api/v1/notifiche/nuove", { token, ...(signal === undefined ? {} : { signal }) }),

  segnaNotificheViste: (token: string, lente: NotificaLente): Promise<NotificheNuove> =>
    request("/api/v1/notifiche/viste", { body: { lente }, method: "POST", token }),

  /** Le mie strette di mano fuori dalla base ([ADR 0053]). Le vedo solo io. */
  strette: (token: string): Promise<StretteView> => request("/api/v1/strette", { token }),

  tendiLaMano: (token: string, body: StrettaRequest): Promise<StrettaView> =>
    request("/api/v1/strette", { body, method: "POST", token }),

  sciogliLaStretta: (token: string, body: StrettaRequest): Promise<StrettaView> =>
    request("/api/v1/strette/sciogli", { body, method: "POST", token }),

  follows: (token: string): Promise<FollowsView> => request("/api/v1/profile/follows", { token }),

  follow: (token: string, body: FollowRequest): Promise<void> =>
    request("/api/v1/profile/follows", { body, method: "POST", token }),

  unfollow: (token: string, id: string): Promise<void> =>
    request(`/api/v1/profile/follows/${id}`, { method: "DELETE", token }),

  acceptFollower: (token: string, id: string): Promise<void> =>
    request(`/api/v1/profile/followers/${id}/accetta`, { method: "POST", token }),

  removeFollower: (token: string, id: string): Promise<void> =>
    request(`/api/v1/profile/followers/${id}`, { method: "DELETE", token }),

  federation: (token: string): Promise<FederationView> => request("/api/v1/federation", { token }),

  connectInstance: (token: string, publicKey: string): Promise<FederationView> =>
    request("/api/v1/federation/connections", { body: { publicKey }, method: "POST", token }),

  acceptInstance: (token: string, publicKey: string): Promise<FederationView> =>
    request("/api/v1/federation/connections/accept", {
      body: { publicKey },
      method: "POST",
      token,
    }),

  blockInstance: (token: string, publicKey: string): Promise<FederationView> =>
    request("/api/v1/federation/connections/block", { body: { publicKey }, method: "POST", token }),

  forgetInstance: (token: string, publicKey: string): Promise<FederationView> =>
    request("/api/v1/federation/connections/forget", {
      body: { publicKey },
      method: "POST",
      token,
    }),

  pingInstance: (token: string, publicKey: string): Promise<FederationPingResult> =>
    request("/api/v1/federation/connections/ping", { body: { publicKey }, method: "POST", token }),

  invites: (token: string): Promise<{ invites: InviteView[] }> =>
    request("/api/v1/admin/invites", { token }),

  createInvite: (token: string, body: CreateInviteRequest): Promise<CreateInviteResponse> =>
    request("/api/v1/admin/invites", { body, method: "POST", token }),

  revokeInvite: (token: string, id: string): Promise<void> =>
    request(`/api/v1/admin/invites/${id}`, { method: "DELETE", token }),

  joinRequests: (
    token: string,
    status: JoinRequestStatus = "pending",
  ): Promise<{ requests: JoinRequestView[] }> =>
    request(`/api/v1/admin/join-requests?status=${status}`, { token }),

  approve: (token: string, id: string): Promise<JoinRequestView> =>
    request(`/api/v1/admin/join-requests/${id}/approve`, { method: "POST", token }),

  reject: (token: string, id: string): Promise<JoinRequestView> =>
    request(`/api/v1/admin/join-requests/${id}/reject`, { method: "POST", token }),

  /** «Ho già un account» senza nessuno che confermi (ADR 0054). */
  accessiDaRiaprire: (token: string): Promise<{ accessi: AccessoDaRiaprireView[] }> =>
    request("/api/v1/admin/accessi", { token }),

  riapriAccesso: (token: string, id: string): Promise<{ ok: true }> =>
    request(`/api/v1/admin/accessi/${id}/riapri`, { method: "POST", token }),

  audit: (token: string): Promise<{ events: AuditEventView[] }> =>
    request("/api/v1/admin/audit", { token }),

  backupSettings: (token: string): Promise<BackupSettingsView> =>
    request("/api/v1/admin/backups/settings", { token }),

  saveBackupSettings: (token: string, body: UpdateBackupSettings): Promise<BackupSettingsView> =>
    request("/api/v1/admin/backups/settings", { body, method: "PUT", token }),

  /** The private half comes back once and is never stored (ADR 0016). */
  createBackupKeys: (token: string): Promise<BackupKeyPairResponse> =>
    request("/api/v1/admin/backups/keys", { method: "POST", token }),

  backupArchives: (token: string): Promise<{ archives: BackupArchiveView[] }> =>
    request("/api/v1/admin/backups", { token }),

  runBackup: (token: string): Promise<BackupArchiveView> =>
    request("/api/v1/admin/backups", { method: "POST", token }),

  /**
   * Downloading needs the session header, which a plain link cannot carry — the
   * same reason images are fetched rather than linked (ADR 0012). The bytes
   * become a `blob:` URL that the browser saves.
   */
  downloadBackup: async (token: string, name: string): Promise<Blob> => {
    const response = await fetch(`/api/v1/admin/backups/${encodeURIComponent(name)}`, {
      headers: { authorization: `Bearer ${token}` },
    });

    if (!response.ok) {
      throw new ApiError(
        "download_failed",
        "Non sono riuscito a scaricare l'archivio.",
        response.status,
      );
    }

    return response.blob();
  },

  sfidaDispositivo: (token: string): Promise<SfidaView> =>
    request("/api/v1/dispositivi/sfida", { method: "POST", token }),

  registerDeviceKey: (
    token: string,
    body: RegisterDeviceKeyRequest,
  ): Promise<RegisterDeviceKeyResponse> =>
    request("/api/v1/dispositivi/chiave", { body, method: "POST", token }),

  getMyDeviceKey: (token: string): Promise<{ device: DeviceKeyView | null }> =>
    request("/api/v1/dispositivi/chiave/me", { token }),

  /* ---- L'autorizzazione di un dispositivo (ADR 0040) ---- */

  /** I propri dispositivi, **quelli in attesa compresi**: è da qui che si vede una richiesta. */
  dispositivi: (token: string): Promise<DispositiviResponse> =>
    request("/api/v1/dispositivi", { token }),

  approvaDispositivo: (token: string, deviceId: string): Promise<RegisterDeviceKeyResponse> =>
    request(`/api/v1/dispositivi/${encodeURIComponent(deviceId)}/approva`, {
      method: "POST",
      token,
    }),

  rifiutaDispositivo: (token: string, deviceId: string): Promise<{ ok: true }> =>
    request(`/api/v1/dispositivi/${encodeURIComponent(deviceId)}/rifiuta`, {
      method: "POST",
      token,
    }),

  publishKeyPackages: (
    token: string,
    body: PublishKeyPackagesRequest,
  ): Promise<{ count: number }> =>
    request("/api/v1/dispositivi/key-packages", { body, method: "POST", token }),

  saveKeyBackup: (token: string, body: SaveKeyBackupRequest): Promise<KeyBackupView> =>
    request("/api/v1/dispositivi/backup", { body, method: "PUT", token }),

  getKeyBackup: async (token: string): Promise<KeyBackupView | undefined> => {
    try {
      return await request("/api/v1/dispositivi/backup", { token });
    } catch (e) {
      if (e instanceof ApiError && e.status === 404) {
        return undefined;
      }
      throw e;
    }
  },

  conversazioni: (token: string): Promise<{ conversazioni: ConversazioneView[] }> =>
    request("/api/v1/conversazioni", { token }),

  createConversazione: (
    token: string,
    body: CreateConversazioneRequest,
  ): Promise<{ conversazione: ConversazioneView }> =>
    request("/api/v1/conversazioni", { body, method: "POST", token }),

  getConversazione: (token: string, id: string): Promise<{ conversazione: ConversazioneView }> =>
    request(`/api/v1/conversazioni/${encodeURIComponent(id)}`, { token }),

  /* ---- MLS: il punto da cui si rientra, gli handshake, l'archivio (ADR 0038) ---- */

  /** Il registro su cui poggia l'AuthenticationService (spike S4). */
  /** La chiave di questa casa, che ogni credenziale MLS porta con sé (ADR 0042 §0). */
  casa: (token: string): Promise<CasaView> => request("/api/v1/mls/casa", { token }),

  /**
   * Il registro delle chiavi di firma di un membro, di qualunque casa
   * (ADR 0042 §1). L'istanza instrada: casa sua → registro locale; casa
   * d'altri → la domanda a quella casa. Un 503 vuol dire «non ha risposto», e
   * non «quella persona non ha chiavi».
   */
  chiaviDiFirmaDiCasa: (
    token: string,
    casa: string,
    username: string,
  ): Promise<ChiaviDiFirmaView> =>
    request(`/api/v1/mls/chiavi/${encodeURIComponent(casa)}/${encodeURIComponent(username)}`, {
      token,
    }),

  chiaviDiFirmaDi: (token: string, username: string): Promise<ChiaviDiFirmaView> =>
    request(`/api/v1/dispositivi/di/${encodeURIComponent(username)}/chiavi`, { token }),

  getGroupInfo: (token: string, id: string): Promise<GroupInfoView> =>
    request(`/api/v1/conversazioni/${encodeURIComponent(id)}/group-info`, { token }),

  saveGroupInfo: (token: string, id: string, body: SaveGroupInfoRequest): Promise<GroupInfoView> =>
    request(`/api/v1/conversazioni/${encodeURIComponent(id)}/group-info`, {
      body,
      method: "PUT",
      token,
    }),

  handshake: (token: string, id: string, dopo?: string): Promise<HandshakePage> => {
    const coda = dopo === undefined ? "" : `?dopo=${encodeURIComponent(dopo)}`;
    return request(`/api/v1/conversazioni/${encodeURIComponent(id)}/handshake${coda}`, { token });
  },

  depositaHandshake: (
    token: string,
    id: string,
    body: DepositaHandshakeRequest,
  ): Promise<{ id: string }> =>
    request(`/api/v1/conversazioni/${encodeURIComponent(id)}/handshake`, {
      body,
      method: "POST",
      token,
    }),

  getMazzoArchivio: (token: string, id: string): Promise<MazzoArchivioView> =>
    request(`/api/v1/conversazioni/${encodeURIComponent(id)}/archivio/chiavi`, { token }),

  saveMazzoArchivio: (
    token: string,
    id: string,
    body: SaveMazzoArchivioRequest,
  ): Promise<MazzoArchivioView> =>
    request(`/api/v1/conversazioni/${encodeURIComponent(id)}/archivio/chiavi`, {
      body,
      method: "PUT",
      token,
    }),

  /**
   * La cronologia ricomposta dalle custodie (ADR 0043 §2), dalla pagina più
   * recente. Il contenuto di altre case attraversa l'istanza e non si scrive.
   */
  cronologia: (token: string, id: string, prima?: string): Promise<CronologiaPage> => {
    const coda = prima === undefined ? "" : `?prima=${encodeURIComponent(prima)}`;
    return request(`/api/v1/conversazioni/${encodeURIComponent(id)}/cronologia${coda}`, { token });
  },

  /** Il ritiro: via la propria voce dalla propria casa (ADR 0043 §2). */
  ritiraVoce: (token: string, id: string, voce: string): Promise<void> =>
    request(
      `/api/v1/conversazioni/${encodeURIComponent(id)}/archivio/${encodeURIComponent(voce)}`,
      { method: "DELETE", token },
    ),

  /** Un KeyPackage MLS di un membro, di qualunque casa: monouso. */
  keyPackageMls: (token: string, casa: string, username: string): Promise<KeyPackageMlsView> =>
    request(`/api/v1/mls/key-package/${encodeURIComponent(casa)}/${encodeURIComponent(username)}`, {
      token,
    }),

  /** Un KeyPackage MLS per ciascun dispositivo di un membro, di qualunque casa: monouso. */
  keyPackagesMls: (token: string, casa: string, username: string): Promise<KeyPackagesMlsView> =>
    request(
      `/api/v1/mls/key-packages/${encodeURIComponent(casa)}/${encodeURIComponent(username)}`,
      { token },
    ),

  /** I KeyPackage di altri dispositivi propri, per chiave di firma (ADR 0040). */
  mieiKeyPackages: (token: string, body: MieiKeyPackagesRequest): Promise<KeyPackagesMlsView> =>
    request("/api/v1/dispositivi/miei/key-packages", { body, method: "POST", token }),

  getArchivio: (token: string, id: string, dopo?: string): Promise<ArchivioPage> => {
    const coda = dopo === undefined ? "" : `?dopo=${encodeURIComponent(dopo)}`;
    return request(`/api/v1/conversazioni/${encodeURIComponent(id)}/archivio${coda}`, { token });
  },

  depositaArchivio: (
    token: string,
    id: string,
    body: DepositaArchivioRequest,
  ): Promise<{ scritte: number }> =>
    request(`/api/v1/conversazioni/${encodeURIComponent(id)}/archivio`, {
      body,
      method: "POST",
      token,
    }),

  segnaConversazioneLetta: (token: string, id: string, finoA: string): Promise<{ ok: true }> =>
    request(`/api/v1/conversazioni/${encodeURIComponent(id)}/visto`, {
      body: { finoA },
      method: "POST",
      token,
    }),

  deleteConversazione: (token: string, id: string): Promise<{ ok: true }> =>
    request(`/api/v1/conversazioni/${encodeURIComponent(id)}`, {
      method: "DELETE",
      token,
    }),

  // --- Gruppi (M8) --------------------------------------------------------
  //
  // Queste rotte cambiano **chi è nel gruppo per la casa che ordina**. Chi è
  // nel gruppo cifrato lo cambia il client, con un commit MLS: le due cose si
  // fanno una dopo l'altra, e [`conversazione.ts`](./mls/conversazione.ts)
  // rimette d'accordo la seconda con la prima se la scheda si chiude in mezzo.

  creaGruppo: (
    token: string,
    body: CreaGruppoRequest,
  ): Promise<{ conversazione: ConversazioneView }> =>
    request("/api/v1/gruppi", { body, method: "POST", token }),

  aggiungiAlGruppo: (
    token: string,
    id: string,
    body: MembroGruppoInput,
  ): Promise<{ conversazione: ConversazioneView }> =>
    request(`/api/v1/conversazioni/${encodeURIComponent(id)}/membri`, {
      body,
      method: "POST",
      token,
    }),

  togliDalGruppo: (
    token: string,
    id: string,
    membroId: string,
  ): Promise<{ conversazione: ConversazioneView }> =>
    request(
      `/api/v1/conversazioni/${encodeURIComponent(id)}/membri/${encodeURIComponent(membroId)}`,
      { method: "DELETE", token },
    ),

  cambiaRuoloNelGruppo: (
    token: string,
    id: string,
    membroId: string,
    ruolo: Exclude<RuoloGruppo, "creatore">,
  ): Promise<{ conversazione: ConversazioneView }> =>
    request(
      `/api/v1/conversazioni/${encodeURIComponent(id)}/membri/${encodeURIComponent(membroId)}/ruolo`,
      { body: { ruolo }, method: "PUT", token },
    ),

  /** Il trasloco (ADR 0042 §3): risponde con il gruppo che continua questo. */
  traslocaGruppo: (
    token: string,
    id: string,
    body: TraslocaGruppoRequest,
  ): Promise<{ conversazione: ConversazioneView }> =>
    request(`/api/v1/conversazioni/${encodeURIComponent(id)}/trasloco`, {
      body,
      method: "POST",
      token,
    }),

  esciDalGruppo: (token: string, id: string): Promise<void> =>
    request(`/api/v1/conversazioni/${encodeURIComponent(id)}/uscita`, { method: "POST", token }),

  // --- Segnalazioni (ADR 0047, ADR 0049) ---------------------------------

  segnala: (token: string, body: CreaSegnalazioneRequest): Promise<SegnalazioneView> =>
    request("/api/v1/segnalazioni", { body, method: "POST", token }),

  mieSegnalazioni: (token: string): Promise<{ segnalazioni: SegnalazioneView[] }> =>
    request("/api/v1/segnalazioni/mie", { token }),

  segnalazioniDiQui: (token: string): Promise<{ segnalazioni: SegnalazioneView[] }> =>
    request("/api/v1/segnalazioni", { token }),

  ritiraSegnalazione: (token: string, id: string): Promise<void> =>
    request(`/api/v1/segnalazioni/${encodeURIComponent(id)}`, { method: "DELETE", token }),

  avvisoIstanza: (token: string, chiave: string): Promise<AvvisoView> =>
    request(`/api/v1/istanze/${encodeURIComponent(chiave)}/avviso`, { token }),

  replicaSegnalazioni: (token: string): Promise<{ replica: ReplicaView | null }> =>
    request("/api/v1/segnalazioni/replica", { token }),

  scriviReplica: (token: string, testo: string): Promise<{ replica: ReplicaView | null }> =>
    request("/api/v1/segnalazioni/replica", { body: { testo }, method: "PUT", token }),

  togliReplica: (token: string): Promise<void> =>
    request("/api/v1/segnalazioni/replica", { method: "DELETE", token }),

  decidiVerdetto: (
    token: string,
    chiave: string,
    body: { ignora: boolean; nota: string },
  ): Promise<VerdettoView> =>
    request(`/api/v1/verdetti/${encodeURIComponent(chiave)}`, { body, method: "PUT", token }),

  revocaVerdetto: (token: string, chiave: string): Promise<void> =>
    request(`/api/v1/verdetti/${encodeURIComponent(chiave)}`, { method: "DELETE", token }),
};
