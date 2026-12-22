/**
 * A sentence of the phrase table, sent by its key (ADR 0046): the client reads
 * it in the language of whoever is looking, and the `detail` next to it stays
 * as the English fallback for a client that does not know the key yet. A
 * value named `n` picks the plural form, when the key has them.
 */
export interface Frase {
  chiave: string;
  valori?: Record<string, string | number>;
}

export const fraseSchema = {
  type: "object",
  additionalProperties: false,
  required: ["chiave"],
  properties: {
    chiave: { type: "string" },
    valori: {
      type: "object",
      additionalProperties: { anyOf: [{ type: "string" }, { type: "number" }] },
    },
  },
} as const;

/** One or more sentences of the table, read one after the other. */
export const frasiSchema = { type: "array", items: fraseSchema } as const;

export interface HealthResponse {
  status: "ok";
}

export const healthResponseSchema = {
  type: "object",
  additionalProperties: false,
  required: ["status"],
  properties: {
    status: {
      type: "string",
      const: "ok",
    },
  },
} as const;

/**
 * An instance is `unconfigured` until an administrator completes the first-run
 * setup. The identity keypair exists from the very first boot regardless.
 */
export type InstanceState = "unconfigured" | "configured";

/**
 * Whether the data directory survives the next image update.
 *
 * Two of the four say the data is at risk, and the difference between them is
 * only how long it takes.
 *
 * `ephemeral` is the immediate one: data in the container's writable layer
 * works perfectly and is gone the moment the container is recreated, which is
 * exactly what updating does.
 *
 * `anonymous` is the one that took two incidents to see. `VOLUME /data` in the
 * image means an instance started without any mapping gets a volume Docker
 * named itself — durable **only if whoever recreates the container carries the
 * old mounts over**. Compose does. A NAS panel updating a container built by
 * hand does not, and neither do Portainer's recreate, Watchtower, or
 * `docker run` after a `docker rm`: each of them hands the new container a
 * fresh, empty anonymous volume and leaves the old one orphaned on the disk.
 * The instance comes back `unconfigured` with a new key, update after update.
 *
 * Both cost the instance private key, which is not replaceable.
 */
export type DataDurability = "persistent" | "anonymous" | "ephemeral" | "unknown";

export const DATA_DURABILITIES: readonly DataDurability[] = [
  "persistent",
  "anonymous",
  "ephemeral",
  "unknown",
];

/**
 * Whether data placed here would be at risk of vanishing on an update. The
 * instance refuses to be configured on these (ADR 0019).
 */
export function dataAtRisk(durability: DataDurability): boolean {
  return durability === "ephemeral" || durability === "anonymous";
}

/** Public description of an instance. Safe to show to a prospective member. */
export interface InstancePublicView {
  state: InstanceState;
  /** Absent while the instance is still unconfigured. */
  name?: string;
  description?: string;
  /** Base64url-encoded Ed25519 public key. Stable for the life of the instance. */
  publicKey: string;
  memberCount: number;
  /**
   * The language of the home (ADR 0046 §5), chosen at installation: what the
   * pages before sign-in speak, and what a member who has not chosen reads.
   */
  lingua: string;
  /**
   * Present only while the instance is still `unconfigured`, when the only
   * person looking is whoever is setting it up — and warning them before they
   * put a community's data in is worth far more than after.
   */
  dataDurability?: DataDurability;
}

export const instancePublicViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["state", "publicKey", "memberCount", "lingua"],
  properties: {
    state: { type: "string", enum: ["unconfigured", "configured"] },
    name: { type: "string" },
    description: { type: "string" },
    publicKey: { type: "string" },
    memberCount: { type: "integer", minimum: 0 },
    lingua: { type: "string", minLength: 2, maxLength: 35 },
    dataDurability: { type: "string", enum: DATA_DURABILITIES },
  },
} as const;

/** Usernames are lower-cased and restricted to a shape that reads unambiguously. */
export const USERNAME_PATTERN = "^[a-z0-9](?:[a-z0-9_.-]{1,30}[a-z0-9])$";

/** Long enough to matter; the real work is done by Argon2id (ADR 0008). */
export const PASSWORD_MIN_LENGTH = 12;

export type UserRole = "instance_admin" | "instance_moderator" | "member";

export const USER_ROLES: readonly UserRole[] = ["instance_admin", "instance_moderator", "member"];

export interface InstanceSetupRequest {
  name: string;
  description?: string;
  setupToken: string;
  /** The first account, which is always the instance administrator. */
  adminUsername: string;
  adminPassword: string;
  adminDisplayName?: string;
  /**
   * Se accendere EstiaNet subito. Assente vuol dire no: non si apre la rete a
   * chi non ha risposto alla domanda (ADR 0018, aggiornamento del 2026-12-22).
   */
  estiaNet?: boolean;
}

export const instanceSetupRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["name", "setupToken", "adminUsername", "adminPassword"],
  properties: {
    name: { type: "string", minLength: 1, maxLength: 100 },
    description: { type: "string", maxLength: 500 },
    setupToken: { type: "string", minLength: 1, maxLength: 200 },
    adminUsername: { type: "string", pattern: USERNAME_PATTERN },
    adminPassword: { type: "string", minLength: PASSWORD_MIN_LENGTH, maxLength: 200 },
    adminDisplayName: { type: "string", maxLength: 100 },
    estiaNet: { type: "boolean" },
  },
} as const;

/**
 * Setup answers with the recovery code **once**. It is never retrievable
 * afterwards: the administrator writes it down and keeps it off the instance
 * (ADR 0009).
 */
/**
 * La verifica del solo codice di configurazione.
 *
 * Esiste perché il codice era l'ultima cosa controllata e la prima da scrivere:
 * si compilavano sei campi, si premeva, e solo allora si scopriva che il codice
 * era sbagliato — e cambia a ogni riavvio dell'istanza, quindi sbagliarlo è
 * facile. Prevenire l'errore vale più che segnalarlo.
 *
 * **Non autorizza niente.** `setup` continua a verificare il codice per conto
 * proprio: questa rotta è comodità, non controllo d'accesso, e ha la stessa
 * limitazione di frequenza e lo stesso confronto a tempo costante — indovinare
 * un codice non deve costare meno di prima solo perché c'è una porta in più.
 */
export interface VerifySetupTokenRequest {
  setupToken: string;
}

export const verifySetupTokenRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["setupToken"],
  properties: {
    setupToken: { type: "string", minLength: 1, maxLength: 200 },
  },
} as const;

export interface InstanceSetupResponse {
  instance: InstancePublicView;
  recoveryCode: string;
}

export const instanceSetupResponseSchema = {
  type: "object",
  additionalProperties: false,
  required: ["instance", "recoveryCode"],
  properties: {
    instance: instancePublicViewSchema,
    recoveryCode: { type: "string" },
  },
} as const;

export interface RecoveryRequest {
  username: string;
  recoveryCode: string;
  newPassword: string;
}

export const recoveryRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["username", "recoveryCode", "newPassword"],
  properties: {
    username: { type: "string", minLength: 1, maxLength: 64 },
    recoveryCode: { type: "string", minLength: 1, maxLength: 64 },
    newPassword: { type: "string", minLength: PASSWORD_MIN_LENGTH, maxLength: 200 },
  },
} as const;

/** Using a code spends it, so a fresh one is issued and shown once. */
export interface RecoveryResponse {
  recoveryCode: string;
  revokedSessions: number;
}

export const recoveryResponseSchema = {
  type: "object",
  additionalProperties: false,
  required: ["recoveryCode", "revokedSessions"],
  properties: {
    recoveryCode: { type: "string" },
    revokedSessions: { type: "integer", minimum: 0 },
  },
} as const;

/**
 * Come la persona vede ESTIA (ADR 0024).
 *
 * Tre assi a catalogo chiuso: non è un tema libero e non è un'impostazione
 * dell'istanza. Non entra in ProfileView / PersonView.
 */
export const ASPETTI = ["sistema", "chiaro", "scuro"] as const;
export type Aspetto = (typeof ASPETTI)[number];

export const CONTRASTI = ["normale", "alto"] as const;
export type Contrasto = (typeof CONTRASTI)[number];

export const PALETTE = ["terracotta", "ambra-acqua", "rosso-petrolio", "neutro"] as const;
export type Palette = (typeof PALETTE)[number];

export interface UiPreferences {
  aspetto: Aspetto;
  contrasto: Contrasto;
  palette: Palette;
  /**
   * La lingua dell'interfaccia (ADR 0046), un codice della tabella delle
   * frasi. Assente vuol dire quella della Casa.
   */
  lingua?: string;
}

export const DEFAULT_UI_PREFERENCES: UiPreferences = {
  aspetto: "sistema",
  contrasto: "normale",
  palette: "terracotta",
};

export const uiPreferencesSchema = {
  type: "object",
  additionalProperties: false,
  required: ["aspetto", "contrasto", "palette"],
  properties: {
    aspetto: { type: "string", enum: ASPETTI },
    contrasto: { type: "string", enum: CONTRASTI },
    palette: { type: "string", enum: PALETTE },
    lingua: { type: "string", minLength: 2, maxLength: 35 },
  },
} as const;

/** The caller's own identity. Never includes credential material. */
export interface AuthenticatedUser {
  id: string;
  username: string;
  displayName: string;
  role: UserRole;
  /** Preferenze UI personali: come vedi ESTIA, non come ti vedono gli altri. */
  appearance: UiPreferences;
  /** La foto del profilo, se c'è: si legge da `/api/v1/media/:id/thumb` (ADR 0055). */
  avatarId?: string;
}

export const authenticatedUserSchema = {
  type: "object",
  additionalProperties: false,
  required: ["id", "username", "displayName", "role", "appearance"],
  properties: {
    id: { type: "string" },
    username: { type: "string" },
    displayName: { type: "string" },
    role: { type: "string", enum: USER_ROLES },
    appearance: uiPreferencesSchema,
    avatarId: { type: "string" },
  },
} as const;

export interface LoginRequest {
  username: string;
  password: string;
  /** Free-form label shown in the device list, e.g. "Portatile di casa". */
  deviceLabel?: string;
  /** Identificativo univoco persistente del dispositivo/browser (se presente). */
  deviceId?: string;
}

export const loginRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["username", "password"],
  properties: {
    username: { type: "string", minLength: 1, maxLength: 64 },
    password: { type: "string", minLength: 1, maxLength: 200 },
    deviceLabel: { type: "string", maxLength: 100 },
    deviceId: { type: "string", maxLength: 100 },
  },
} as const;

export interface LoginResponse {
  /** Returned once, at login. The instance stores only its hash. */
  token: string;
  expiresAt: string;
  user: AuthenticatedUser;
}

export const loginResponseSchema = {
  type: "object",
  additionalProperties: false,
  required: ["token", "expiresAt", "user"],
  properties: {
    token: { type: "string" },
    expiresAt: { type: "string" },
    user: authenticatedUserSchema,
  },
} as const;

/**
 * Where a content is allowed to go. The absence of a value means `local`,
 * never `public` (PROJECT_SPEC §6).
 */
export type ContentScope = "local" | "followers" | "public";

export const CONTENT_SCOPES: readonly ContentScope[] = ["local", "followers", "public"];

/**
 * Quale dei due feed si sta leggendo.
 *
 * Non è un filtro sopra un elenco unico: sono le due superfici di
 * [ADR 0018] — l'istanza, che non esce di casa, e la rete, che raggiunge chi
 * segue — e **i post non si sovrappongono**. Un post sta in uno o nell'altro,
 * mai in tutti e due, ed è ciò che rende vero per costruzione l'invariante di
 * `PROJECT_SPEC` §3: se un post locale non compare fra quelli di rete, il feed
 * locale non può essere federato per errore.
 *
 * `locale` è il default per la stessa ragione per cui lo è `local` fra gli
 * scope: niente esce di casa perché qualcuno non ha deciso.
 */
export const FEED_KINDS = ["locale", "seguiti"] as const;

export type FeedKind = (typeof FEED_KINDS)[number];

export const FEED_PREDEFINITO: FeedKind = "locale";

/** Lo scope che un post assume quando viene scritto da dentro un feed. */
export function scopeDelFeed(feed: FeedKind): ContentScope {
  return feed === "locale" ? "local" : "followers";
}

export const POST_MAX_LENGTH = 5000;
export const COMMENT_MAX_LENGTH = 2000;

/** Author as the feed shows it. Never carries anything but public identity. */
export interface AuthorView {
  id: string;
  username: string;
  displayName: string;
  /** La foto del profilo, se c'è: si legge da `/api/v1/media/:id/thumb` (ADR 0055). */
  avatarId?: string;
  /** L'account non c'è più (ADR 0056): resta il nome, per dire con chi si parlava. */
  eliminato?: boolean;
}

export const authorViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["id", "username", "displayName"],
  properties: {
    id: { type: "string" },
    username: { type: "string" },
    displayName: { type: "string" },
    avatarId: { type: "string" },
    eliminato: { type: "boolean" },
  },
} as const;

/**
 * How many images one post may carry, and how long a description of one may
 * be. Both are product limits rather than technical ones: a neighbourhood post
 * with a dozen photos is a gallery, and this is a board.
 */
export const MEDIA_MAX_PER_POST = 4;
export const MEDIA_ALT_TEXT_MAX_LENGTH = 300;

/** Mettere una foto del profilo: un'immagine appena caricata con `POST /api/v1/media`. */
export interface AvatarRequest {
  mediaId: string;
}

export const avatarRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["mediaId"],
  properties: {
    mediaId: { type: "string", minLength: 1, maxLength: 64 },
  },
} as const;

/** Answer to an upload. The bytes live behind an authenticated route (ADR 0012). */
export interface MediaView {
  id: string;
  width: number;
  height: number;
  byteSize: number;
  thumbWidth: number;
  thumbHeight: number;
}

export const mediaViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["id", "width", "height", "byteSize", "thumbWidth", "thumbHeight"],
  properties: {
    id: { type: "string" },
    width: { type: "integer", minimum: 1 },
    height: { type: "integer", minimum: 1 },
    byteSize: { type: "integer", minimum: 1 },
    thumbWidth: { type: "integer", minimum: 1 },
    thumbHeight: { type: "integer", minimum: 1 },
  },
} as const;

/** An image as the feed shows it, with the dimensions needed to reserve its space. */
export interface PostImageView {
  id: string;
  width: number;
  height: number;
  thumbWidth: number;
  thumbHeight: number;
  altText: string;
}

export const postImageViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["id", "width", "height", "thumbWidth", "thumbHeight", "altText"],
  properties: {
    id: { type: "string" },
    width: { type: "integer", minimum: 1 },
    height: { type: "integer", minimum: 1 },
    thumbWidth: { type: "integer", minimum: 1 },
    thumbHeight: { type: "integer", minimum: 1 },
    altText: { type: "string" },
  },
} as const;

/** An already uploaded image, claimed by the post being written. */
export interface PostMediaInput {
  id: string;
  altText?: string;
}

export const postMediaInputSchema = {
  type: "object",
  additionalProperties: false,
  required: ["id"],
  properties: {
    id: { type: "string", minLength: 1, maxLength: 64 },
    altText: { type: "string", maxLength: MEDIA_ALT_TEXT_MAX_LENGTH },
  },
} as const;

export interface CommentView {
  id: string;
  postId: string;
  /** Null for a top-level comment; otherwise the comment being answered (immediate parent). */
  parentId: string | null;
  author: AuthorView;
  body: string;
  createdAt: string;
  editedAt: string | null;
  /** True when moderation hid it; the body is emptied for everyone but its author. */
  hidden: boolean;
  /**
   * Una lapide: il commento è stato eliminato, ma teneva su delle risposte.
   *
   * Senza di essa quelle risposte sparirebbero dall'albero pur restando nel
   * database e nel conteggio — irraggiungibili anche da chi modera. Il corpo è
   * vuoto e non c'è niente da fare su di essa: esiste solo per non spezzare il
   * ramo che regge.
   */
  deleted: boolean;
  likeCount: number;
  liked: boolean;
  /** Whether the caller may edit the body. */
  canEdit: boolean;
  /** Whether the caller may delete it. */
  canDelete: boolean;
  /** Whether the caller may hide it. */
  canModerate: boolean;
  remoteInstanceKey?: string;
  remoteCommentId?: string;
  remoteUsername?: string;
}

export const commentViewSchema = {
  type: "object",
  additionalProperties: false,
  required: [
    "id",
    "postId",
    "parentId",
    "author",
    "body",
    "createdAt",
    "editedAt",
    "hidden",
    "deleted",
    "likeCount",
    "liked",
    "canEdit",
    "canDelete",
    "canModerate",
  ],
  properties: {
    id: { type: "string" },
    postId: { type: "string" },
    parentId: { type: ["string", "null"] },
    author: authorViewSchema,
    body: { type: "string" },
    createdAt: { type: "string" },
    editedAt: { type: ["string", "null"] },
    hidden: { type: "boolean" },
    deleted: { type: "boolean" },
    likeCount: { type: "integer", minimum: 0 },
    liked: { type: "boolean" },
    canEdit: { type: "boolean" },
    canDelete: { type: "boolean" },
    canModerate: { type: "boolean" },
    remoteInstanceKey: { type: "string" },
    remoteCommentId: { type: "string" },
    remoteUsername: { type: "string" },
  },
} as const;

export interface PostView {
  id: string;
  author: AuthorView;
  body: string;
  scope: ContentScope;
  createdAt: string;
  editedAt: string | null;
  hidden: boolean;
  likeCount: number;
  /** Whether the caller has liked it. */
  liked: boolean;
  commentCount: number;
  canDelete: boolean;
  canModerate: boolean;
  /** Empty for a post with no images; hidden posts lose theirs like the body. */
  images: PostImageView[];
  /**
   * Presente solo per un post che **arriva da un'altra istanza** ([ADR 0023]).
   *
   * La sua assenza vuol dire «di casa», che è il caso normale. Quando c'è,
   * dice tre cose che l'interfaccia non deve tacere: da quale casa arriva, con
   * quale nome quella casa si presenta — dichiarato da lei, mai verificato
   * (ADR 0020 §5) — e quante fotografie ha il post. I byte delle fotografie
   * arrivano a parte, in proxy sotto la sessione di chi legge ([ADR 0023] §4).
   *
   * Porta anche il perché di ciò che manca, e dal 2026-08-21 le due assenze
   * non sono più la stessa: il **cuore attraversa** ([ADR 0025]), la
   * **risposta no**. Un cuore è un fatto di una riga e si revoca cancellandola;
   * una risposta sono parole di qualcunə che non è membro di questa istanza,
   * ospitate qui, e apre la moderazione federata. Un pulsante che manca accanto
   * a uno che funziona si legge come una scelta; due che mancano si leggevano
   * come una funzione rotta.
   */
  remoto?: RemoteOrigin;
}

export interface RemoteOrigin {
  /** La chiave pubblica dell'istanza: l'unica cosa verificata di lei. */
  instanceKey: string;
  /** Come quell'istanza chiama sé stessa. Dichiarato, mai verificato. */
  istanza: string;
  /** Quante immagini ha il post. I byte arrivano a parte. */
  immagini: number;
  /**
   * Se questa casa sa ricevere un cuore ([ADR 0025] §1).
   *
   * Falso quando l'istanza parla una versione del protocollo che non conosce
   * il messaggio `cuore`, e allora il cuore **non si disegna**: un pulsante
   * che non farebbe niente è peggio di un pulsante che manca, ed è la stessa
   * regola per cui su un post remoto non c'è la risposta.
   */
  cuoriDisponibili: boolean;
}

export const remoteOriginSchema = {
  type: "object",
  additionalProperties: false,
  required: ["instanceKey", "istanza", "immagini", "cuoriDisponibili"],
  properties: {
    instanceKey: { type: "string" },
    istanza: { type: "string" },
    immagini: { type: "integer", minimum: 0 },
    cuoriDisponibili: { type: "boolean" },
  },
} as const;

export const postViewSchema = {
  type: "object",
  additionalProperties: false,
  required: [
    "id",
    "author",
    "body",
    "scope",
    "createdAt",
    "editedAt",
    "hidden",
    "likeCount",
    "liked",
    "commentCount",
    "canDelete",
    "canModerate",
    "images",
  ],
  properties: {
    id: { type: "string" },
    author: authorViewSchema,
    body: { type: "string" },
    scope: { type: "string", enum: CONTENT_SCOPES },
    createdAt: { type: "string" },
    editedAt: { type: ["string", "null"] },
    hidden: { type: "boolean" },
    likeCount: { type: "integer", minimum: 0 },
    liked: { type: "boolean" },
    commentCount: { type: "integer", minimum: 0 },
    canDelete: { type: "boolean" },
    canModerate: { type: "boolean" },
    images: { type: "array", items: postImageViewSchema },
    remoto: remoteOriginSchema,
  },
} as const;

export interface CreatePostRequest {
  /** May be empty when the post carries images: a photo is something to say. */
  body: string;
  /** Omitting it means `local`. Nothing ever defaults to `public`. */
  scope?: ContentScope;
  /** Images already uploaded by the caller, in the order they should appear. */
  media?: PostMediaInput[];
}

export const createPostRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["body"],
  properties: {
    body: { type: "string", maxLength: POST_MAX_LENGTH },
    scope: { type: "string", enum: CONTENT_SCOPES },
    media: { type: "array", maxItems: MEDIA_MAX_PER_POST, items: postMediaInputSchema },
  },
} as const;

export interface CreateCommentRequest {
  body: string;
  /** Answer another comment on the same post; omitted for a top-level comment. */
  parentId?: string;
}

export const createCommentRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["body"],
  properties: {
    body: { type: "string", minLength: 1, maxLength: COMMENT_MAX_LENGTH },
    parentId: { type: "string", minLength: 1, maxLength: 128 },
  },
} as const;

export interface UpdateCommentRequest {
  body: string;
}

export const updateCommentRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["body"],
  properties: {
    body: { type: "string", minLength: 1, maxLength: COMMENT_MAX_LENGTH },
  },
} as const;

export interface TimelinePage {
  posts: PostView[];
  /** Opaque cursor for the next page; absent when the timeline ends. */
  nextCursor?: string;
  /**
   * Le case che non hanno risposto, quando ce ne sono ([ADR 0023] §5).
   *
   * Un'istanza spenta rende il feed **incompleto e non rotto**, e il modo di
   * non ingannare nessuno è dire quale parte manca. Assente vuol dire che
   * hanno risposto tutte — non che non ce ne fossero.
   */
  mancanti?: MissingSource[];
}

export interface MissingSource {
  instanceKey: string;
  /** Il nome che quell'istanza si dà, o vuoto se non lo ha mai dichiarato. */
  istanza: string;
}

export const missingSourceSchema = {
  type: "object",
  additionalProperties: false,
  required: ["instanceKey", "istanza"],
  properties: {
    instanceKey: { type: "string" },
    istanza: { type: "string" },
  },
} as const;

export const timelinePageSchema = {
  type: "object",
  additionalProperties: false,
  required: ["posts"],
  properties: {
    posts: { type: "array", items: postViewSchema },
    nextCursor: { type: "string" },
    mancanti: { type: "array", items: missingSourceSchema },
  },
} as const;

export interface FeedSourceRemote {
  instanceKey: string;
  istanza: string;
  count: number;
}

export interface FeedSourcesResponse {
  local: { name: string; count: number };
  remotes: FeedSourceRemote[];
}

export const feedSourceRemoteSchema = {
  type: "object",
  additionalProperties: false,
  required: ["instanceKey", "istanza", "count"],
  properties: {
    instanceKey: { type: "string" },
    istanza: { type: "string" },
    count: { type: "integer", minimum: 0 },
  },
} as const;

export const feedSourcesResponseSchema = {
  type: "object",
  additionalProperties: false,
  required: ["local", "remotes"],
  properties: {
    local: {
      type: "object",
      additionalProperties: false,
      required: ["name", "count"],
      properties: {
        name: { type: "string" },
        count: { type: "integer", minimum: 0 },
      },
    },
    remotes: { type: "array", items: feedSourceRemoteSchema },
  },
} as const;

export const commentListSchema = {
  type: "object",
  additionalProperties: false,
  required: ["comments"],
  properties: { comments: { type: "array", items: commentViewSchema } },
} as const;

export interface LikeResponse {
  likeCount: number;
  liked: boolean;
}

export const likeResponseSchema = {
  type: "object",
  additionalProperties: false,
  required: ["likeCount", "liked"],
  properties: {
    likeCount: { type: "integer", minimum: 0 },
    liked: { type: "boolean" },
  },
} as const;

export interface CreateInviteRequest {
  /** Free-form note for the administrator, e.g. "Scala B". Never shown to the invitee. */
  label?: string;
  /** 1 means single use. Reusable invites carry more risk and are opt-in. */
  maxUses?: number;
  expiresInHours?: number;
}

export const createInviteRequestSchema = {
  type: "object",
  additionalProperties: false,
  properties: {
    label: { type: "string", maxLength: 100 },
    maxUses: { type: "integer", minimum: 1, maximum: 100 },
    expiresInHours: { type: "integer", minimum: 1, maximum: 8760 },
  },
} as const;

export interface InviteView {
  id: string;
  label: string;
  maxUses: number;
  usedCount: number;
  createdAt: string;
  expiresAt: string;
  /** False once revoked, expired or exhausted. */
  usable: boolean;
}

export const inviteViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["id", "label", "maxUses", "usedCount", "createdAt", "expiresAt", "usable"],
  properties: {
    id: { type: "string" },
    label: { type: "string" },
    maxUses: { type: "integer" },
    usedCount: { type: "integer" },
    createdAt: { type: "string" },
    expiresAt: { type: "string" },
    usable: { type: "boolean" },
  },
} as const;

/** The code is returned once, at creation. Only its hash is stored. */
export interface CreateInviteResponse {
  code: string;
  invite: InviteView;
  /**
   * Link completo da mandare, costruito dall'indirizzo con cui l'amministratore
   * ha raggiunto **l'istanza** (l'Host della richiesta API), non dalla barra
   * del browser del client di sviluppo. Così un invito creato da Vite su
   * localhost porta comunque all'IP del NAS.
   */
  joinUrl: string;
  /**
   * Il testo del QR d'invito per l'app (`estia://invito?...`), con la chiave
   * della Casa: c'è solo a rete accesa. Chi lo legge con l'app chiede di
   * entrare via iroh, senza nessuna porta web.
   */
  qr?: string;
}

export const createInviteResponseSchema = {
  type: "object",
  additionalProperties: false,
  required: ["code", "invite", "joinUrl"],
  properties: {
    code: { type: "string" },
    invite: inviteViewSchema,
    joinUrl: { type: "string", minLength: 1 },
    qr: { type: "string", minLength: 1 },
  },
} as const;

export const inviteListSchema = {
  type: "object",
  additionalProperties: false,
  required: ["invites"],
  properties: { invites: { type: "array", items: inviteViewSchema } },
} as const;

export interface JoinRequestSubmission {
  inviteCode: string;
  username: string;
  password: string;
  displayName?: string;
  /** Free-form note to the administrator: "sono del secondo piano". */
  message?: string;
}

export const joinRequestSubmissionSchema = {
  type: "object",
  additionalProperties: false,
  required: ["inviteCode", "username", "password"],
  properties: {
    inviteCode: { type: "string", minLength: 1, maxLength: 64 },
    username: { type: "string", pattern: USERNAME_PATTERN },
    password: { type: "string", minLength: PASSWORD_MIN_LENGTH, maxLength: 200 },
    displayName: { type: "string", maxLength: 100 },
    message: { type: "string", maxLength: 500 },
  },
} as const;

export type JoinRequestStatus = "pending" | "approved" | "rejected";

export interface JoinRequestView {
  id: string;
  username: string;
  displayName: string;
  message: string;
  status: JoinRequestStatus;
  createdAt: string;
}

export const joinRequestViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["id", "username", "displayName", "message", "status", "createdAt"],
  properties: {
    id: { type: "string" },
    username: { type: "string" },
    displayName: { type: "string" },
    message: { type: "string" },
    status: { type: "string", enum: ["pending", "approved", "rejected"] },
    createdAt: { type: "string" },
  },
} as const;

export const joinRequestListSchema = {
  type: "object",
  additionalProperties: false,
  required: ["requests"],
  properties: { requests: { type: "array", items: joinRequestViewSchema } },
} as const;

/** Never carries credential material: only what happened, and to whom. */
export interface AuditEventView {
  id: string;
  action: string;
  subject: string;
  actorUsername: string | null;
  createdAt: string;
}

export const auditListSchema = {
  type: "object",
  additionalProperties: false,
  required: ["events"],
  properties: {
    events: {
      type: "array",
      items: {
        type: "object",
        additionalProperties: false,
        required: ["id", "action", "subject", "actorUsername", "createdAt"],
        properties: {
          id: { type: "string" },
          action: { type: "string" },
          subject: { type: "string" },
          actorUsername: { type: ["string", "null"] },
          createdAt: { type: "string" },
        },
      },
    },
  },
} as const;

/**
 * ADR 0007 requires the instance to report the truth about at-rest protection.
 * `unknown` is a first-class value: claiming `active` without verifying would
 * be exactly the false assurance the decision forbids.
 */
export type AtRestEncryptionState = "unknown" | "active" | "inactive";

/**
 * What the administrator says they set up. The instance can see **that** a
 * volume is encrypted, never **how it is unlocked**: a passphrase typed by a
 * person and a key file on the disk produce the same device. So the level is
 * declared, and the instance checks it against what it can observe.
 */
export type AtRestDeclaredLevel = "passphrase" | "automatic" | "none" | "unspecified";

export const AT_REST_DECLARED_LEVELS: readonly AtRestDeclaredLevel[] = [
  "passphrase",
  "automatic",
  "none",
  "unspecified",
];

export interface AtRestReport {
  /** What the instance could observe on its own. */
  detected: AtRestEncryptionState;
  /** The same thing in a sentence an administrator can act on. */
  detail: string;
  /** `detail` by its keys, for the client to read in its own language. */
  detailFrasi?: Frase[];
  declared: AtRestDeclaredLevel;
  /**
   * False when the declaration claims a protection the instance cannot see.
   * That case is the whole point of ADR 0007 requirement 2.
   */
  consistent: boolean;
}

export const atRestReportSchema = {
  type: "object",
  additionalProperties: false,
  required: ["detected", "detail", "declared", "consistent"],
  properties: {
    detected: { type: "string", enum: ["unknown", "active", "inactive"] },
    detail: { type: "string" },
    detailFrasi: frasiSchema,
    declared: { type: "string", enum: AT_REST_DECLARED_LEVELS },
    consistent: { type: "boolean" },
  },
} as const;

/**
 * Whether a backup preceded the migrations of an upgrade (ADR 0014).
 *
 * `not_configured` and `failed` are told apart on purpose, and not only for
 * precision: one is an administrator being reminded of something they chose,
 * the other is an administrator who believes they are protected and is not.
 */
export type SchemaBackupStatus = "created" | "not_configured" | "failed";

/** The last time this instance moved its schema forward, and how it went. */
export interface SchemaUpgradeView {
  appliedAt: string;
  fromVersion: number;
  toVersion: number;
  migrationCount: number;
  backupStatus: SchemaBackupStatus;
  /** File name of the archive written just before, when there is one. */
  backupName?: string;
  /** The same thing in a sentence an administrator can act on. */
  detail: string;
  /** `detail` by its keys, for the client to read in its own language. */
  detailFrasi?: Frase[];
}

export const schemaUpgradeViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["appliedAt", "fromVersion", "toVersion", "migrationCount", "backupStatus", "detail"],
  properties: {
    appliedAt: { type: "string" },
    fromVersion: { type: "integer", minimum: 0 },
    toVersion: { type: "integer", minimum: 0 },
    migrationCount: { type: "integer", minimum: 1 },
    backupStatus: { type: "string", enum: ["created", "not_configured", "failed"] },
    backupName: { type: "string" },
    detail: { type: "string" },
    detailFrasi: frasiSchema,
  },
} as const;

/**
 * How the scheduled backups are actually doing (ADR 0013).
 *
 * `not_configured` is a choice the administrator made; `missing` and `stale`
 * are backups they believe in that are not happening. The two are told apart
 * because a protection believed and absent is worse than one absent and known.
 */
export type BackupHealth = "not_configured" | "waiting" | "healthy" | "stale" | "missing";

export interface BackupArchiveView {
  name: string;
  byteSize: number;
  modifiedAt: string;
}

export interface BackupReport {
  health: BackupHealth;
  /** The same thing in a sentence an administrator can act on. */
  detail: string;
  /** `detail` by its keys, for the client to read in its own language. */
  detailFrasi?: Frase[];
  intervalHours?: number;
  keep?: number;
  /** Newest periodic archive. */
  last?: BackupArchiveView;
  /** Newest archive written just before a migration (ADR 0014). */
  lastUpgradeArchive?: BackupArchiveView;
  /**
   * Present only when the container's memory limit is measurably too small for
   * the data this instance holds. An archive is encrypted whole in memory
   * (ADR 0013), so that failure is a kill without a log line — worth predicting
   * rather than discovering.
   */
  memoryWarning?: string;
  /** `memoryWarning` by its keys. */
  memoryWarningFrasi?: Frase[];
}

const backupArchiveViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["name", "byteSize", "modifiedAt"],
  properties: {
    name: { type: "string" },
    byteSize: { type: "integer", minimum: 0 },
    modifiedAt: { type: "string" },
  },
} as const;

export const backupReportSchema = {
  type: "object",
  additionalProperties: false,
  required: ["health", "detail"],
  properties: {
    health: {
      type: "string",
      enum: ["not_configured", "waiting", "healthy", "stale", "missing"],
    },
    detail: { type: "string" },
    detailFrasi: frasiSchema,
    intervalHours: { type: "integer", minimum: 1 },
    keep: { type: "integer", minimum: 1 },
    last: backupArchiveViewSchema,
    lastUpgradeArchive: backupArchiveViewSchema,
    memoryWarning: { type: "string" },
    memoryWarningFrasi: frasiSchema,
  },
} as const;

/**
 * Backup settings as the panel sees them (ADR 0016).
 *
 * `editable` is false where the environment carries the configuration: two
 * sources of truth that can disagree in silence are worse than one inconvenient
 * one, so the panel shows the value and says where it comes from rather than
 * offering an edit the next restart would undo.
 */
export interface BackupSettingsView {
  configured: boolean;
  editable: boolean;
  source: "environment" | "panel";
  /** Where archives are written. Never settable from here. */
  directory: string;
  /** True when that directory sits beside the data, which is half a backup. */
  directoryIsBesideData: boolean;
  /** Absent until one is set. Only ever the public half. */
  publicKey?: string;
  intervalHours: number;
  keep: number;
}

export const backupSettingsViewSchema = {
  type: "object",
  additionalProperties: false,
  required: [
    "configured",
    "editable",
    "source",
    "directory",
    "directoryIsBesideData",
    "intervalHours",
    "keep",
  ],
  properties: {
    configured: { type: "boolean" },
    editable: { type: "boolean" },
    source: { type: "string", enum: ["environment", "panel"] },
    directory: { type: "string" },
    directoryIsBesideData: { type: "boolean" },
    publicKey: { type: "string" },
    intervalHours: { type: "integer", minimum: 1, maximum: 720 },
    keep: { type: "integer", minimum: 1, maximum: 365 },
  },
} as const;

export interface UpdateBackupSettings {
  /** Empty or absent turns scheduled backups off. */
  publicKey?: string;
  intervalHours: number;
  keep: number;
  /**
   * The administrator's own password, needed to change or remove a key that
   * is already set: whoever holds a session alone must not be able to point
   * the archives — database and instance key — at a key of theirs.
   */
  password?: string;
}

export const updateBackupSettingsSchema = {
  type: "object",
  additionalProperties: false,
  required: ["intervalHours", "keep"],
  properties: {
    publicKey: { type: "string", maxLength: 200 },
    intervalHours: { type: "integer", minimum: 1, maximum: 720 },
    keep: { type: "integer", minimum: 1, maximum: 365 },
    password: { type: "string", maxLength: 1024 },
  },
} as const;

/** Returned once, at creation. The private half never touches the database. */
export interface BackupKeyPairResponse {
  publicKey: string;
  privateKey: string;
}

export const backupKeyPairResponseSchema = {
  type: "object",
  additionalProperties: false,
  required: ["publicKey", "privateKey"],
  properties: {
    publicKey: { type: "string" },
    privateKey: { type: "string" },
  },
} as const;

export const backupArchiveListSchema = {
  type: "object",
  additionalProperties: false,
  required: ["archives"],
  properties: {
    archives: {
      type: "array",
      items: {
        type: "object",
        additionalProperties: false,
        required: ["name", "byteSize", "modifiedAt"],
        properties: {
          name: { type: "string" },
          byteSize: { type: "integer", minimum: 0 },
          modifiedAt: { type: "string" },
        },
      },
    },
  },
} as const;

/**
 * Which kind of network a connection arrived from (M4, ADR 0004).
 *
 * `overlay` is the shared address space a mesh VPN hands out — and also what an
 * ISP uses for carrier-grade NAT. The instance cannot tell those apart from the
 * socket, so it does not pretend to.
 */
export type ConnectionOrigin = "loopback" | "local" | "overlay" | "public" | "dispositivo";

/**
 * `dispositivo`: la richiesta è arrivata da un'app ammessa, su
 * `estia/dispositivo/1`. L'indirizzo, lì, è quello di `app.inject()`, e non
 * dice da dove viene davvero.
 */
export const CONNECTION_ORIGINS: readonly ConnectionOrigin[] = [
  "loopback",
  "local",
  "overlay",
  "public",
  "dispositivo",
];

/** Counts and last-seen only. No address is kept anywhere. */
export interface OriginSighting {
  origin: ConnectionOrigin;
  count: number;
  lastAt: string;
}

const originSightingSchema = {
  type: "object",
  additionalProperties: false,
  required: ["origin", "count", "lastAt"],
  properties: {
    origin: { type: "string", enum: CONNECTION_ORIGINS },
    count: { type: "integer", minimum: 0 },
    lastAt: { type: "string" },
  },
} as const;

/** What the caller is arriving through, so the interface can say it. */
export interface ConnectionView {
  origin: ConnectionOrigin;
  detail: string;
  /** `detail` by its keys, for the client to read in its own language. */
  detailFrasi?: Frase[];
}

export const connectionViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["origin", "detail"],
  properties: {
    origin: { type: "string", enum: CONNECTION_ORIGINS },
    detail: { type: "string" },
    detailFrasi: frasiSchema,
  },
} as const;

/**
 * The network probe of ADR 0018, which measures and carries nothing else.
 *
 * `unavailable` is a first-class value: the transport is a compiled module, and
 * an instance that cannot load it has to say so and keep working, rather than
 * refuse to start.
 */
export type NetworkProbeState = "off" | "unavailable" | "ready";

export type NetworkProbeMode = "off" | "local" | "internet";

export const NETWORK_PROBE_MODES: readonly NetworkProbeMode[] = ["off", "local", "internet"];

export interface NetworkProbeReport {
  state: NetworkProbeState;
  /** The same thing in a sentence an administrator can act on. */
  detail: string;
  /** `detail` by its keys, for the client to read in its own language. */
  detailFrasi?: Frase[];
  /** What it is set to, which is not the same as how it turned out. */
  mode: NetworkProbeMode;
  /**
   * False while `ESTIA_NETWORK_PROBE` carries the setting: then the panel shows
   * the value and says where it comes from, instead of offering a change the
   * next restart would undo. Same rule as the backups (ADR 0016).
   */
  editable: boolean;
  /**
   * This instance's network identity: an ed25519 public key.
   *
   * Fixed for the life of the instance, and the only thing ADR 0018 asks two
   * administrators to exchange. It does not expire and it does not say where
   * the instance lives.
   */
  endpointId?: string;
  /**
   * The key plus the addresses where it can be found right now.
   *
   * Needed only where nothing can look a key up — see `reachableByKey`. It goes
   * stale when the addresses change, which is why it is not the thing to share.
   */
  ticket?: string;
  /** Whether public infrastructure is used to be found. */
  usesPublicInfrastructure?: boolean;
  /** Whether the key alone is enough for another instance to get here. */
  reachableByKey?: boolean;
}

export const networkProbeReportSchema = {
  type: "object",
  additionalProperties: false,
  required: ["state", "detail", "mode", "editable"],
  properties: {
    state: { type: "string", enum: ["off", "unavailable", "ready"] },
    detail: { type: "string" },
    detailFrasi: frasiSchema,
    mode: { type: "string", enum: NETWORK_PROBE_MODES },
    editable: { type: "boolean" },
    endpointId: { type: "string" },
    ticket: { type: "string" },
    usesPublicInfrastructure: { type: "boolean" },
    reachableByKey: { type: "boolean" },
  },
} as const;

export interface UpdateNetworkProbe {
  mode: NetworkProbeMode;
}

export const updateNetworkProbeSchema = {
  type: "object",
  additionalProperties: false,
  required: ["mode"],
  properties: { mode: { type: "string", enum: NETWORK_PROBE_MODES } },
} as const;

export interface NetworkProbeRequest {
  /** The other instance's ticket, as its own panel shows it. */
  ticket: string;
}

export const networkProbeRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["ticket"],
  properties: { ticket: { type: "string", minLength: 1, maxLength: 4096 } },
} as const;

export interface NetworkProbeResult {
  reached: boolean;
  detail: string;
  /** `detail` by its keys, for the client to read in its own language. */
  detailFrasi?: Frase[];
  elapsedMs?: number;
  /** False when the packets went straight there, true when a relay carried them. */
  viaRelay?: boolean;
  pathRttMs?: number;
  remoteEndpointId?: string;
}

export const networkProbeResultSchema = {
  type: "object",
  additionalProperties: false,
  required: ["reached", "detail"],
  properties: {
    reached: { type: "boolean" },
    detail: { type: "string" },
    detailFrasi: frasiSchema,
    elapsedMs: { type: "number", minimum: 0 },
    viaRelay: { type: "boolean" },
    pathRttMs: { type: "number", minimum: 0 },
    remoteEndpointId: { type: "string" },
  },
} as const;

export interface AdminDiagnostics {
  instanceState: InstanceState;
  memberCount: number;
  atRest: AtRestReport;
  backups: BackupReport;
  /**
   * False when the data directory could not be tightened to 0700 — a network
   * share that refuses `chmod`, a bind mount on a filesystem without modes.
   * It was only ever a log line, and a permission nobody applied is exactly the
   * kind of thing that has to be visible (SECURITY_BASELINE §4).
   */
  dataDirectorySecure: boolean;
  /** Whether the data will still be there after the next update. */
  dataDurability: DataDurability;
  /** The same thing in a sentence an administrator can act on. */
  dataDurabilityDetail: string;
  /** `dataDurabilityDetail` by its keys. */
  dataDurabilityFrasi?: Frase[];
  /** Which kinds of network have reached this instance since it started. */
  connections: OriginSighting[];
  /** The measurement rig of ADR 0018: off unless asked for. */
  network: NetworkProbeReport;
  /** Absent on an instance whose schema has never moved after its first boot. */
  lastUpgrade?: SchemaUpgradeView;
}

export const adminDiagnosticsSchema = {
  type: "object",
  additionalProperties: false,
  required: [
    "instanceState",
    "memberCount",
    "atRest",
    "backups",
    "dataDirectorySecure",
    "dataDurability",
    "dataDurabilityDetail",
    "connections",
    "network",
  ],
  properties: {
    instanceState: { type: "string", enum: ["unconfigured", "configured"] },
    memberCount: { type: "integer", minimum: 0 },
    atRest: atRestReportSchema,
    backups: backupReportSchema,
    dataDirectorySecure: { type: "boolean" },
    dataDurability: { type: "string", enum: DATA_DURABILITIES },
    dataDurabilityDetail: { type: "string" },
    dataDurabilityFrasi: frasiSchema,
    connections: { type: "array", items: originSightingSchema },
    network: networkProbeReportSchema,
    lastUpgrade: schemaUpgradeViewSchema,
  },
} as const;

/**
 * What «Verifica aggiornamenti» returns. The panel only shows the terminal
 * commands when `status` is `available` — updating is a host gesture, not an
 * in-app button that pretends to talk to Docker.
 */
export type UpdateCheckStatus = "up_to_date" | "available" | "unknown";

/**
 * Un comando da dare sul terminale della macchina che ospita l'istanza.
 *
 * L'istanza non parla con Docker e non lo farà: il socket le darebbe il
 * controllo del NAS. Può però scrivere il comando giusto **per sé** — con il
 * proprio id di container dentro — invece di elencare le possibilità e lasciar
 * indovinare.
 */
export interface UpdateCommand {
  /** Che cosa fa, in una riga. */
  title: string;
  /** `title` by its key, for the client to read in its own language. */
  titleFrase?: Frase;
  command: string;
  /** L'avvertenza che rende il comando sicuro, quando ce n'è una. */
  note?: string;
  /** `note` by its keys. */
  noteFrasi?: Frase[];
}

export const updateCommandSchema = {
  type: "object",
  additionalProperties: false,
  required: ["title", "command"],
  properties: {
    title: { type: "string" },
    titleFrase: fraseSchema,
    command: { type: "string" },
    note: { type: "string" },
    noteFrasi: frasiSchema,
  },
} as const;

export interface UpdateCheckResult {
  status: UpdateCheckStatus;
  /** One sentence an administrator can act on. */
  detail: string;
  /** `detail` by its keys, for the client to read in its own language. */
  detailFrasi?: Frase[];
  /** Image ref compared against, e.g. `ghcr.io/paluello/estia:latest`. */
  channel: string;
  /** Commit this instance was built from, when the image declares it. */
  currentRevision?: string;
  /** Commit published on the channel, when the registry answers. */
  latestRevision?: string;
  checkedAt: string;
  /**
   * How to update *this* installation, in order. Present whatever the status:
   * an instance that cannot compare revisions is the one that most needs to be
   * told how to update.
   */
  commands: UpdateCommand[];
  /** How this instance turns out to be installed, as far as it can tell. */
  installation?: string;
}

export const updateCheckResultSchema = {
  type: "object",
  additionalProperties: false,
  required: ["status", "detail", "channel", "checkedAt", "commands"],
  properties: {
    status: { type: "string", enum: ["up_to_date", "available", "unknown"] },
    detail: { type: "string" },
    detailFrasi: frasiSchema,
    channel: { type: "string" },
    currentRevision: { type: "string", minLength: 7, maxLength: 40 },
    latestRevision: { type: "string", minLength: 7, maxLength: 40 },
    checkedAt: { type: "string", format: "date-time" },
    commands: { type: "array", items: updateCommandSchema },
    installation: { type: "string" },
  },
} as const;

export interface SessionView {
  id: string;
  deviceLabel: string;
  createdAt: string;
  lastSeenAt: string;
  expiresAt: string;
  /** True for the session making the request. */
  current: boolean;
  /**
   * La chiave di rete dell'app legata a questa sessione ([ADR 0044](../../../docs/adr/0044-il-dispositivo-e-l-app.md) §4),
   * quando la sessione è un Dispositivo entrato con il QR. Assente per un
   * browser. Revocare la sessione chiude la porta a quella chiave.
   */
  chiaveDiRete?: string;
}

/**
 * Un account della Casa, come lo vede chi amministra quando ne elimina uno
 * ([ADR 0056](../../../docs/adr/0056-un-account-si-elimina.md)).
 */
export interface AccountView {
  id: string;
  username: string;
  displayName: string;
  role: UserRole;
  createdAt: string;
  /** L'ultima volta che una sua sessione si è fatta vedere; assente se mai. */
  lastSeenAt?: string;
}

/**
 * Il nome di un account eliminato da poco: fermo fino a `liberoDal`, perché le
 * altre Case facciano in tempo a sapere dell'uscita (ADR 0056 §3).
 */
export interface NomeFermoView {
  username: string;
  eliminatoIl: string;
  liberoDal: string;
}

export const accountListSchema = {
  type: "object",
  additionalProperties: false,
  required: ["accounts", "nomiFermi"],
  properties: {
    nomiFermi: {
      type: "array",
      items: {
        type: "object",
        additionalProperties: false,
        required: ["username", "eliminatoIl", "liberoDal"],
        properties: {
          username: { type: "string" },
          eliminatoIl: { type: "string" },
          liberoDal: { type: "string" },
        },
      },
    },
    accounts: {
      type: "array",
      items: {
        type: "object",
        additionalProperties: false,
        required: ["id", "username", "displayName", "role", "createdAt"],
        properties: {
          id: { type: "string" },
          username: { type: "string" },
          displayName: { type: "string" },
          role: { type: "string", enum: ["instance_admin", "instance_moderator", "member"] },
          createdAt: { type: "string" },
          lastSeenAt: { type: "string" },
        },
      },
    },
  },
} as const;

/**
 * Eliminare il proprio account: la password si chiede di nuovo, perché una
 * sessione rubata non deve poterlo fare da sola.
 */
export interface DeleteOwnAccountRequest {
  password: string;
}

export const deleteOwnAccountRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["password"],
  properties: {
    password: { type: "string", minLength: 1, maxLength: 1024 },
  },
} as const;

/** Cambiare la propria password (ADR 0058). */
export interface CambiaPasswordRequest {
  /** Si può omettere solo se {@link StatoPasswordView.serveAttuale} è falso. */
  attuale?: string;
  nuova: string;
}

export const cambiaPasswordRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["nuova"],
  properties: {
    attuale: { type: "string", minLength: 1, maxLength: 1024 },
    nuova: { type: "string", minLength: PASSWORD_MIN_LENGTH, maxLength: 200 },
  },
} as const;

export interface StatoPasswordView {
  /** L'ha data chi amministra: va cambiata. */
  provvisoria: boolean;
  /** Falso solo da un dispositivo approvato di un membro. */
  serveAttuale: boolean;
}

export const statoPasswordViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["provvisoria", "serveAttuale"],
  properties: { provvisoria: { type: "boolean" }, serveAttuale: { type: "boolean" } },
} as const;

/** La password provvisoria, che si vede una volta sola. */
export interface PasswordProvvisoriaView {
  username: string;
  password: string;
}

export const passwordProvvisoriaViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["username", "password"],
  properties: { username: { type: "string" }, password: { type: "string" } },
} as const;

/**
 * Chi amministra elimina un account: scrive di nuovo il nome utente, così un
 * id sbagliato incollato non cancella la persona sbagliata.
 */
export interface DeleteAccountRequest {
  username: string;
}

export const deleteAccountRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["username"],
  properties: {
    username: { type: "string", minLength: 1, maxLength: 64 },
  },
} as const;

/** Com'è andata: quanti gruppi ordinati da un'altra Casa non hanno risposto. */
export interface AccountDeletionResult {
  username: string;
  gruppiNonRaggiunti: number;
}

export const accountDeletionResultSchema = {
  type: "object",
  additionalProperties: false,
  required: ["username", "gruppiNonRaggiunti"],
  properties: {
    username: { type: "string" },
    gruppiNonRaggiunti: { type: "integer", minimum: 0 },
  },
} as const;

export const sessionListSchema = {
  type: "object",
  additionalProperties: false,
  required: ["sessions"],
  properties: {
    sessions: {
      type: "array",
      items: {
        type: "object",
        additionalProperties: false,
        required: ["id", "deviceLabel", "createdAt", "lastSeenAt", "expiresAt", "current"],
        properties: {
          id: { type: "string" },
          deviceLabel: { type: "string" },
          createdAt: { type: "string" },
          lastSeenAt: { type: "string" },
          expiresAt: { type: "string" },
          current: { type: "boolean" },
          chiaveDiRete: { type: "string" },
        },
      },
    },
  },
} as const;

export interface ErrorResponse {
  /** Stable machine-readable code. Safe to branch on. */
  code: string;
  /**
   * The English phrase for `code`, never containing secrets. Clients show the
   * phrase of the code in their own language (ADR 0046) and fall back to this.
   */
  message: string;
  /** The values the phrase is filled with, such as a length limit. */
  params?: Record<string, string | number>;
}

export const errorResponseSchema = {
  type: "object",
  additionalProperties: false,
  required: ["code", "message"],
  properties: {
    code: { type: "string" },
    message: { type: "string" },
    params: {
      type: "object",
      additionalProperties: { anyOf: [{ type: "string" }, { type: "number" }] },
    },
  },
} as const;

/**
 * The instances this one has a relationship with (ADR 0020, ADR 0021).
 *
 * A **relationship**, never a log of traffic: an instance that merely knocked
 * is not here and is not anywhere else either. What a row means is that
 * somebody decided something — asked, was asked, accepted, or refused.
 */
export const FEDERATION_STATES = [
  "richiesta_inviata",
  "richiesta_ricevuta",
  "collegata",
  "bloccata",
] as const;

export type FederationState = (typeof FEDERATION_STATES)[number];

export interface FederatedInstanceView {
  /** The other instance's ed25519 public key: fixed, and its address. */
  publicKey: string;
  /**
   * What it calls itself.
   *
   * **Declared, never verified** (ADR 0020 §5): an instance can say anything
   * about who it hosts, and a signature proves who is speaking, not that they
   * are telling the truth. The interface must present this as something the
   * other instance says about itself — no check marks, no «verified».
   */
  declaredName: string;
  state: FederationState;
  createdAt: string;
  /** Null until it has ever answered. */
  lastSeenAt: string | null;
  /** How the last exchange travelled, which is worth seeing rather than assuming. */
  lastReachedVia: "diretto" | "relay" | null;
  /**
   * Che cosa il battito di [ADR 0041] crede **adesso** di questa casa.
   *
   * `lastSeenAt` dice quando è stata vista l'ultima volta, che è una storia;
   * questo dice se risponde ora, che è un'altra domanda e quella che chi
   * amministra sta facendo davvero quando apre la pagina.
   *
   * **Assente per tre ragioni diverse, e nessuna significa «spenta»**: il
   * battito guarda solo le istanze `collegata`, quindi una richiesta in attesa
   * o una bloccata non ne hanno mai uno; e anche per una collegata resta
   * assente finché il primo giro non ha chiesto. «Non lo so ancora» e «non
   * risponde» non vanno mostrati con le stesse parole.
   */
  battito?: {
    raggiungibile: boolean;
    /** Quando l'istanza tornerà a chiedere: è l'arretramento, reso visibile. */
    prossimoTentativo: string;
  };
  /**
   * La strada dell'ultima risposta e quanto ci mette un'andata e ritorno.
   * Assente finché, da quando l'istanza è accesa, quella casa non ha risposto.
   */
  collegamento?: { via: "diretto" | "relay"; ritardoMs: number };
}

export const federatedInstanceSchema = {
  type: "object",
  additionalProperties: false,
  required: ["publicKey", "declaredName", "state", "createdAt", "lastSeenAt", "lastReachedVia"],
  properties: {
    battito: {
      type: "object",
      additionalProperties: false,
      required: ["raggiungibile", "prossimoTentativo"],
      properties: {
        raggiungibile: { type: "boolean" },
        prossimoTentativo: { type: "string" },
      },
    },
    collegamento: {
      type: "object",
      additionalProperties: false,
      required: ["via", "ritardoMs"],
      properties: {
        via: { type: "string", enum: ["diretto", "relay"] },
        ritardoMs: { type: "integer", minimum: 0 },
      },
    },
    publicKey: { type: "string" },
    declaredName: { type: "string" },
    state: { type: "string", enum: FEDERATION_STATES },
    createdAt: { type: "string" },
    lastSeenAt: { type: ["string", "null"] },
    lastReachedVia: { type: ["string", "null"], enum: ["diretto", "relay", null] },
  },
} as const;

export interface FederationView {
  instances: FederatedInstanceView[];
  /** This instance's own key: the one thing to hand to somebody else. */
  endpointId?: string;
  /** False where nothing resolves keys, and then a key alone is not enough. */
  reachableByKey: boolean;
  /** False while the network is off, which is the default. */
  networkOn: boolean;
}

export const federationViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["instances", "reachableByKey", "networkOn"],
  properties: {
    instances: { type: "array", items: federatedInstanceSchema },
    endpointId: { type: "string" },
    reachableByKey: { type: "boolean" },
    networkOn: { type: "boolean" },
  },
} as const;

/**
 * Le istanze collegate, come le vede un **membro**.
 *
 * Il pannello di amministrazione ne mostra la chiave pubblica, quando sono
 * state viste l'ultima volta e per quale strada; qui non c'è niente di tutto
 * questo. Resta il nome che ognuna **dichiara di sé** — non verificato, mai con
 * una spunta (ADR 0020 §5) — perché serve a rispondere a una domanda sola:
 * «quando cerco nella rete, dove sto cercando?».
 *
 * Non allarga nessun confine: quei nomi arrivano già ai membri dentro il campo
 * `tramite` dei risultati di una ricerca. Collegare, bloccare e dimenticare
 * restano di chi amministra.
 */
export interface ConnectedInstanceView {
  declaredName: string;
  /**
   * The Home's key, as people of that Home carry it (`username@key`): lets
   * the app say «Casa Rossi» next to a name instead of «another Home». The
   * same pair already reaches members in search results (`instanceKey`,
   * `tramite`).
   */
  instanceKey: string;
}

export const connectedInstanceViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["declaredName", "instanceKey"],
  properties: {
    declaredName: { type: "string" },
    instanceKey: { type: "string" },
  },
} as const;

export const connectedInstanceListSchema = {
  type: "object",
  additionalProperties: false,
  required: ["instances"],
  properties: { instances: { type: "array", items: connectedInstanceViewSchema } },
} as const;

export interface FederationKeyRequest {
  publicKey: string;
}

export const federationKeyRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["publicKey"],
  properties: { publicKey: { type: "string", minLength: 1, maxLength: 512 } },
} as const;

export interface FederationPingResult {
  reached: boolean;
  detail: string;
  /** `detail` by its keys, for the client to read in its own language. */
  detailFrasi?: Frase[];
  declaredName?: string;
  via?: "diretto" | "relay";
}

export const federationPingResultSchema = {
  type: "object",
  additionalProperties: false,
  required: ["reached", "detail"],
  properties: {
    reached: { type: "boolean" },
    detail: { type: "string" },
    detailFrasi: frasiSchema,
    declaredName: { type: "string" },
    via: { type: "string", enum: ["diretto", "relay"] },
  },
} as const;

/**
 * The profile, and how far it reaches (ADR 0018 §«La presenza è una scelta
 * della persona»).
 *
 * Three states, narrowest first, and the narrowest is the default: nothing
 * becomes visible outside the instance because somebody did not decide.
 */
export const PRESENCE_STATES = ["non_presente", "presente_privato", "presente_pubblico"] as const;

export type Presence = (typeof PRESENCE_STATES)[number];

export interface ProfileView {
  username: string;
  displayName: string;
  bio: string;
  presence: Presence;
  /**
   * Se i follow entrano senza chiedere.
   *
   * Distinto dalla presenza: quella dice se ti si trova, questo dice che cosa
   * succede quando chi ti ha trovato preme il pulsante. Default chiuso.
   */
  openFollows: boolean;
  /** La foto del profilo, se c'è: si legge da `/api/v1/media/:id/thumb` (ADR 0055). */
  avatarId?: string;
}

export const profileViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["username", "displayName", "bio", "presence", "openFollows"],
  properties: {
    username: { type: "string" },
    displayName: { type: "string" },
    bio: { type: "string" },
    presence: { type: "string", enum: PRESENCE_STATES },
    openFollows: { type: "boolean" },
    avatarId: { type: "string" },
  },
} as const;

/**
 * Che rapporto ha chi guarda con la persona guardata.
 *
 * Serve a un pulsante solo, ma decide quale: seguire, aspettare, smettere, o
 * niente perché sei tu. Il calcolo sta sull'istanza e non nel browser, perché
 * la risposta dipende da una lista — quella dei follower — che il browser non
 * ha e non deve avere.
 */
export const RELAZIONI = ["sei_tu", "nessuna", "in_attesa", "seguito"] as const;

export type Relazione = (typeof RELAZIONI)[number];

/**
 * Una persona, come la vede chi apre il suo profilo.
 *
 * Distinta da `ProfileView`, che è il **proprio** profilo visto dalle
 * impostazioni: là ci sono le scelte, qui c'è la persona. Presenza e follow
 * aperti compaiono solo sul proprio, perché sono decisioni di chi le prende e
 * non fatti su di lui.
 *
 * Non c'è nessun conteggio dei post, ed è deliberato: i post di una persona si
 * dividono fra le due superfici, e un numero solo mentirebbe su tutte e due.
 */
export interface PersonView {
  username: string;
  displayName: string;
  bio: string;
  createdAt: string;
  followerCount: number;
  followingCount: number;
  relazione: Relazione;
  /** Solo sul proprio profilo. */
  presence?: Presence;
  openFollows?: boolean;
  /**
   * Se i post si vedono aprendo il profilo, senza dover seguire prima.
   * Assente sul proprio (lì bastano presence / openFollows).
   */
  pubblico?: boolean;
  /**
   * Presente se la persona abita un'altra istanza.
   *
   * I conteggi e la data di ingresso non attraversano: restano a zero / vuoti,
   * e l'interfaccia non li mostra. `istanza` è il nome che quella casa dà a sé
   * stessa — dichiarato, mai verificato (ADR 0020 §5).
   */
  remoto?: { instanceKey: string; istanza: string };
  /**
   * Solo su un profilo remoto già seguito: se la prova della lettura c'è.
   * Senza, si segue ma non si leggono i post — e l'interfaccia lo dice.
   */
  leggibile?: boolean;
  /** La stretta di mano con chi guarda ([ADR 0053]). Assente sul proprio profilo. */
  stretta?: StrettaView;
  /** La foto del profilo, se c'è: si legge da `/api/v1/media/:id/thumb` (ADR 0055). */
  avatarId?: string;
}

export const personViewSchema = {
  type: "object",
  additionalProperties: false,
  required: [
    "username",
    "displayName",
    "bio",
    "createdAt",
    "followerCount",
    "followingCount",
    "relazione",
  ],
  properties: {
    username: { type: "string" },
    displayName: { type: "string" },
    bio: { type: "string" },
    createdAt: { type: "string" },
    followerCount: { type: "integer", minimum: 0 },
    followingCount: { type: "integer", minimum: 0 },
    relazione: { type: "string", enum: RELAZIONI },
    presence: { type: "string", enum: PRESENCE_STATES },
    openFollows: { type: "boolean" },
    pubblico: { type: "boolean" },
    remoto: {
      type: "object",
      additionalProperties: false,
      required: ["instanceKey", "istanza"],
      properties: {
        instanceKey: { type: "string" },
        istanza: { type: "string" },
      },
    },
    leggibile: { type: "boolean" },
    avatarId: { type: "string" },
    stretta: {
      type: "object",
      additionalProperties: false,
      required: ["stato"],
      properties: {
        stato: { type: "string", enum: ["nessuna", "possibile", "tesa", "ricevuta", "stretta"] },
        base: { type: "boolean" },
        il: { type: "string" },
        diPersona: { type: "boolean" },
      },
    },
  },
} as const;

/** Quanto può essere lungo il nome che si mostra. Lo stesso limite dell'ingresso. */
export const DISPLAY_NAME_MAX_LENGTH = 100;

export interface UpdateProfileRequest {
  bio: string;
  presence: Presence;
  openFollows: boolean;
  /**
   * Il nome che si mostra, distinto dal nome utente.
   *
   * Lo `username` non cambia mai — è l'identità con cui una persona è
   * conosciuta qui e altrove, e rinominarla romperebbe ogni follow che la
   * nomina. Il nome visibile invece è come si vuole essere chiamati, e
   * cambiarlo non rompe niente. Assente vuol dire «lascialo com'è».
   */
  displayName?: string;
}

export const updateProfileRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["bio", "presence", "openFollows"],
  properties: {
    bio: { type: "string", maxLength: 500 },
    presence: { type: "string", enum: PRESENCE_STATES },
    openFollows: { type: "boolean" },
    displayName: { type: "string", maxLength: DISPLAY_NAME_MAX_LENGTH },
  },
} as const;

/**
 * A profile found somewhere else.
 *
 * `tramite` is the instance that answered, and it is shown rather than hidden:
 * ADR 0018 asks that a find say through whom it was found, and a name without a
 * house is not an identity. Both it and `displayName` are **declared** by that
 * instance — no check marks (ADR 0020 §5).
 */
export interface RemoteProfileHit {
  username: string;
  displayName: string;
  instanceKey: string;
  tramite: string;
}

export const remoteProfileHitSchema = {
  type: "object",
  additionalProperties: false,
  required: ["username", "displayName", "instanceKey", "tramite"],
  properties: {
    username: { type: "string" },
    displayName: { type: "string" },
    instanceKey: { type: "string" },
    tramite: { type: "string" },
  },
} as const;

/**
 * Dove si sta cercando.
 *
 * Le due modalità dell'interfaccia non cambiano solo che cosa si guarda: in
 * `istanza` **il termine di ricerca non esce di casa**, perché nessuno ha
 * chiesto che uscisse. Fino al 2026-08-20 ogni singola ricerca — anche quella
 * per trovare il vicino di sotto — partiva verso tutte le istanze collegate.
 *
 * `istanza` è il default, per la stessa ragione per cui lo è `local` fra gli
 * scope: niente esce dall'istanza per omissione.
 */
export const SEARCH_SCOPES = ["istanza", "rete"] as const;

export type SearchScope = (typeof SEARCH_SCOPES)[number];

export const SEARCH_SCOPE_PREDEFINITO: SearchScope = "istanza";

export interface ProfileSearchResult {
  /** People on this instance. */
  locali: ProfileView[];
  /**
   * People on connected instances, asked at the moment and **not archived**:
   * ADR 0018 removed the stored index on 2026-08-20 because an index row is a
   * copy that outlives the person it names.
   */
  remoti: RemoteProfileHit[];
  /**
   * Solo nell'ambito `rete`: com'è andata la domanda alle Case collegate, per
   * poter dire perché non ha trovato nessuno invece di mostrare il vuoto.
   */
  rete?: EsitoRicercaInRete;
}

export interface EsitoRicercaInRete {
  /** Quante Case collegate sono state interrogate (0: nessun collegamento). */
  collegate: number;
  /** I nomi dichiarati delle Case che non hanno risposto in tempo. */
  senzaRisposta: string[];
}

export const esitoRicercaInReteSchema = {
  type: "object",
  additionalProperties: false,
  required: ["collegate", "senzaRisposta"],
  properties: {
    collegate: { type: "integer", minimum: 0 },
    senzaRisposta: { type: "array", items: { type: "string" } },
  },
} as const;

export const profileSearchResultSchema = {
  type: "object",
  additionalProperties: false,
  required: ["locali", "remoti"],
  properties: {
    locali: { type: "array", items: profileViewSchema },
    remoti: { type: "array", items: remoteProfileHitSchema },
    rete: esitoRicercaInReteSchema,
  },
} as const;

/**
 * Chi abita la Casa, visto da chi ci abita: il nome e il ruolo.
 *
 * Serve alle app per la pagina della Casa e per dire a un membro a chi
 * chiedere quando una funzione è di chi amministra («Per invitare qualcunə
 * chiedi a…»). Solo per chi è entrato: fuori casa l'elenco non esce, e la
 * presenza in EstiaNet non c'entra, perché è lo sguardo dei vicini.
 */
export interface PersonaDiCasa {
  username: string;
  displayName: string;
  role: UserRole;
  /** La foto del profilo, se c'è: si legge da `/api/v1/media/:id/thumb` (ADR 0055). */
  avatarId?: string;
}

export const personaDiCasaSchema = {
  type: "object",
  additionalProperties: false,
  required: ["username", "displayName", "role"],
  properties: {
    username: { type: "string" },
    displayName: { type: "string" },
    role: { type: "string", enum: USER_ROLES },
    avatarId: { type: "string" },
  },
} as const;

/**
 * La stretta di mano fra chi guarda e la persona guardata ([ADR 0053]).
 *
 * - `nessuna`: niente, e non si può ancora tendere la mano (serve il follow
 *   reciproco, fuori casa);
 * - `possibile`: vi seguite a vicenda, o abitate la stessa Casa;
 * - `tesa`: la tua mano è tesa, la sua non ancora;
 * - `ricevuta`: la sua mano è tesa verso di te;
 * - `stretta`: tutte e due.
 *
 * `base` dice che abitate la stessa Casa: la stretta di base c'è già, qualunque
 * sia lo stato, e apre la chat e i gruppi come una stretta vera.
 *
 * [ADR 0053]: ../../../docs/adr/0053-la-stretta-di-mano.md
 */
export const STRETTA_STATI = ["nessuna", "possibile", "tesa", "ricevuta", "stretta"] as const;

export type StrettaStato = (typeof STRETTA_STATI)[number];

export interface StrettaView {
  stato: StrettaStato;
  base?: boolean;
  /** Quando la stretta è avvenuta. Solo con `stretta`. */
  il?: string;
  /** Fatta di persona, inquadrandosi a vicenda. Non ancora possibile (ADR 0053 §6). */
  diPersona?: boolean;
}

export const strettaViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["stato"],
  properties: {
    stato: { type: "string", enum: STRETTA_STATI },
    base: { type: "boolean" },
    il: { type: "string" },
    diPersona: { type: "boolean" },
  },
} as const;

/** Tendere o ritirare la mano. `instanceKey` assente o «locale» per chi abita qui. */
export interface StrettaRequest {
  username: string;
  instanceKey?: string;
}

export const strettaRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["username"],
  properties: {
    username: { type: "string", minLength: 1, maxLength: 120 },
    instanceKey: { type: "string", minLength: 1, maxLength: 128 },
  },
} as const;

/** Una persona con cui hai la mano stretta, fuori dalla base. Le vedi solo tu. */
export interface StrettaPersona {
  username: string;
  displayName: string;
  /** Assente per chi abita la tua Casa. */
  instanceKey?: string;
  /** Il nome che quella Casa dichiara per sé. */
  istanza?: string;
  il?: string;
  diPersona?: boolean;
}

export const strettaPersonaSchema = {
  type: "object",
  additionalProperties: false,
  required: ["username", "displayName"],
  properties: {
    username: { type: "string" },
    displayName: { type: "string" },
    instanceKey: { type: "string" },
    istanza: { type: "string" },
    il: { type: "string" },
    diPersona: { type: "boolean" },
  },
} as const;

export interface StretteView {
  strette: StrettaPersona[];
}

export const stretteViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["strette"],
  properties: { strette: { type: "array", items: strettaPersonaSchema } },
} as const;

export interface PersoneDiCasa {
  /** Prima chi amministra, poi chi modera, poi gli altri; per nome. */
  persone: PersonaDiCasa[];
}

export const personeDiCasaSchema = {
  type: "object",
  additionalProperties: false,
  required: ["persone"],
  properties: { persone: { type: "array", items: personaDiCasaSchema } },
} as const;

/**
 * Un follow, visto da chi amministra il proprio profilo.
 *
 * `instanceKey` c'è sempre e non è un dettaglio tecnico: un nome remoto senza
 * la casa da cui viene non è un'identità, e ADR 0022 §4 dice che quel nome lo
 * dichiara l'istanza — l'interfaccia non deve mostrarlo come verificato.
 */
export interface FollowerView {
  id: string;
  username: string;
  instanceKey: string;
  state: "in_attesa" | "accettato";
  createdAt: string;
}

export const followerViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["id", "username", "instanceKey", "state", "createdAt"],
  properties: {
    id: { type: "string" },
    username: { type: "string" },
    instanceKey: { type: "string" },
    state: { type: "string", enum: ["in_attesa", "accettato"] },
    createdAt: { type: "string" },
  },
} as const;

export interface FollowingView {
  id: string;
  username: string;
  instanceKey: string;
  state: "in_attesa" | "accettato";
  createdAt: string;
  /**
   * Se la prova per leggere quella persona è in mano ([ADR 0023] §2).
   *
   * Mai il segreto, che nel browser non ha niente da fare: solo se c'è. Un
   * follow accettato senza prova è una relazione vera che non apre ancora
   * niente — capita a chi era già accettato prima che le prove esistessero, e
   * si rimedia richiedendo. Sempre `true` in casa, dove non serve una prova.
   */
  leggibile: boolean;
}

export const followingViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["id", "username", "instanceKey", "state", "createdAt", "leggibile"],
  properties: {
    id: { type: "string" },
    username: { type: "string" },
    instanceKey: { type: "string" },
    state: { type: "string", enum: ["in_attesa", "accettato"] },
    createdAt: { type: "string" },
    leggibile: { type: "boolean" },
  },
} as const;

export interface FollowsView {
  followers: FollowerView[];
  following: FollowingView[];
}

export const followsViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["followers", "following"],
  properties: {
    followers: { type: "array", items: followerViewSchema },
    following: { type: "array", items: followingViewSchema },
  },
} as const;

export interface FollowRequest {
  instanceKey: string;
  username: string;
}

export const followRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["instanceKey", "username"],
  properties: {
    // «locale» per un vicino di casa: seguire qualcuno della propria istanza
    // non passa dalla rete, e non deve dipendere dal fatto che sia accesa.
    instanceKey: { type: "string", minLength: 1, maxLength: 512 },
    username: { type: "string", minLength: 1, maxLength: 120 },
  },
} as const;

/**
 * Le notifiche, che sono una **lettura** e non un registro ([ADR 0025] §4).
 *
 * Niente qui viene da una tabella di eventi, perché quella tabella non esiste:
 * ogni voce è dedotta dal fatto che l'ha causata — un cuore, una risposta, una
 * riga di `followers` — e sparisce quando quel fatto sparisce. Da cui la
 * proprietà che rende il modello sostenibile su un NAS di casa: non c'è niente
 * da ripulire, mai.
 */
export const NOTIFICA_TIPI = [
  "cuore_post",
  "cuore_commento",
  "risposta_post",
  "risposta_commento",
  "follow_richiesta",
  "follow_nuovo",
  // ADR 0053: una mano tesa verso di te, e la stretta che chi aveva teso per
  // primo scopre fatta.
  "stretta_tesa",
  "stretta_fatta",
] as const;

export type NotificaTipo = (typeof NOTIFICA_TIPI)[number];

/** I filtri della schermata. `tutte` non è un filtro: è l'assenza di filtro. */
export const NOTIFICA_FILTRI = ["tutte", "follow", "risposte", "cuori"] as const;

export type NotificaFiltro = (typeof NOTIFICA_FILTRI)[number];

/**
 * La lente, che vale anche qui ([ADR 0025] §4).
 *
 * **Non è un filtro come i precedenti**, ed è la ragione per cui è un
 * parametro suo: i filtri restringono un elenco, la lente decide *quale*
 * elenco. È la stessa separazione del feed — ADR 0018 §«un pulsante per feed,
 * e i post non si sovrappongono» — applicata a ciò che succede ai post invece
 * che ai post.
 *
 * Una notizia sta nella lente in cui sta **la cosa di cui parla**: un cuore o
 * una risposta seguono lo scope del post (`local` → istanza, `followers` →
 * rete), un follow segue la casa di chi lo ha chiesto. Non seguono la casa di
 * chi agisce: un vicino che mette un cuore a un post scritto per i follower ha
 * toccato una cosa della rete, e cercarla in casa non la troverebbe.
 */
export const NOTIFICA_LENTI = ["istanza", "rete"] as const;

export type NotificaLente = (typeof NOTIFICA_LENTI)[number];

/**
 * Chi ha fatto la cosa.
 *
 * `istanza` assente vuol dire «di casa», ed è la sola differenza che
 * l'interfaccia deve mostrare: una persona di un'altra casa si nomina con la
 * sua casa accanto, perché due `marco` su due istanze sono due persone.
 */
export interface NotificaAttore {
  username: string;
  displayName: string;
  /** Assente per chi è di questa istanza. */
  istanza?: MissingSource;
}

export const notificaAttoreSchema = {
  type: "object",
  additionalProperties: false,
  required: ["username", "displayName"],
  properties: {
    username: { type: "string" },
    displayName: { type: "string" },
    istanza: missingSourceSchema,
  },
} as const;

export interface NotificaView {
  /**
   * Derivato dal fatto, non generato: `cuore_post:<postId>` raggruppa, e una
   * risposta è `risposta_post:<commentId>`. Serve a React e a niente altro —
   * non è un identificatore che qualcuno possa richiedere.
   */
  id: string;
  tipo: NotificaTipo;
  /** La più recente del gruppo, che è la posizione della voce nell'elenco. */
  quando: string;
  /** Chi, dalla più recente. Raggruppati per i cuori sullo stesso oggetto. */
  attori: NotificaAttore[];
  /** Quante persone oltre a quelle elencate in `attori`. Zero quasi sempre. */
  altri: number;
  /**
   * Che cosa l'ha causata; assente per i follow.
   *
   * `anteprima` è **la tua** cosa — il post a cui hanno messo un cuore, il
   * commento a cui hanno risposto — e `risposta` sono le parole nuove, quando
   * ce ne sono. Le due si disegnano una sopra l'altra e con due pesi diversi:
   * ciò che c'era già è il contesto, ciò che è arrivato è la notizia.
   */
  oggetto?: {
    postId: string;
    commentId?: string;
    /** L'inizio del testo, per riconoscerlo senza aprirlo. */
    anteprima: string;
    /** Le parole di chi ha risposto. Assente per un cuore: non ne porta. */
    risposta?: string;
  };
  /** Solo per `follow_richiesta`: la riga da accettare, senza cercarla altrove. */
  followerId?: string;
  /** Successiva a `vistoFinoA`: non ancora guardata. */
  nuova: boolean;
}

export const notificaViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["id", "tipo", "quando", "attori", "altri", "nuova"],
  properties: {
    id: { type: "string" },
    tipo: { type: "string", enum: [...NOTIFICA_TIPI] },
    quando: { type: "string" },
    attori: { type: "array", items: notificaAttoreSchema },
    altri: { type: "integer", minimum: 0 },
    oggetto: {
      type: "object",
      additionalProperties: false,
      required: ["postId", "anteprima"],
      properties: {
        postId: { type: "string" },
        commentId: { type: "string" },
        anteprima: { type: "string" },
        risposta: { type: "string" },
      },
    },
    followerId: { type: "string" },
    nuova: { type: "boolean" },
  },
} as const;

export interface NotifichePage {
  notifiche: NotificaView[];
  /** Quante non viste **in questa lente**, non in questa pagina. */
  nuove: number;
  /**
   * Quante non viste **nell'altra lente**.
   *
   * Esiste perché una divisione taciuta è indistinguibile da una perdita: chi
   * guarda l'istanza e non sa che nella rete c'è dell'altro non ha nessun modo
   * di scoprirlo, e conclude che quelle notizie non sono mai arrivate. È lo
   * stesso principio della riga sotto il composer e dello stato vuoto del feed
   * di rete, applicato alla terza superficie che si divide in due.
   */
  altrove: number;
  /** Fin dove si era già guardato **in questa lente**, o `null` alla prima volta. */
  vistoFinoA: string | null;
  nextCursor?: string;
}

export const notifichePageSchema = {
  type: "object",
  additionalProperties: false,
  required: ["notifiche", "nuove", "altrove", "vistoFinoA"],
  properties: {
    notifiche: { type: "array", items: notificaViewSchema },
    nuove: { type: "integer", minimum: 0 },
    altrove: { type: "integer", minimum: 0 },
    vistoFinoA: { type: ["string", "null"] },
    nextCursor: { type: "string" },
  },
} as const;

/**
 * Il conteggio da solo, per il pallino sulla campanella.
 *
 * Esiste separato dalla pagina perché si chiede a intervalli da ogni scheda
 * aperta, e far costruire una pagina intera per disegnare un numero sarebbe
 * lavoro chiesto a una macchina domestica trenta volte all'ora.
 */
export interface NotificheNuove {
  /**
   * Il totale, e **non** il conto della lente corrente.
   *
   * La campanella è una sola e sta in tutte e due le lenti: se contasse solo
   * quella in cui ti trovi, girare la lente farebbe apparire delle novità che
   * c'erano da ore, e restando in una non sapresti mai dell'altra. Il pallino
   * dice «è successo qualcosa»; **dove** lo dice la schermata.
   */
  nuove: number;
  istanza: number;
  rete: number;
}

export const notificheNuoveSchema = {
  type: "object",
  additionalProperties: false,
  required: ["nuove", "istanza", "rete"],
  properties: {
    nuove: { type: "integer", minimum: 0 },
    istanza: { type: "integer", minimum: 0 },
    rete: { type: "integer", minimum: 0 },
  },
} as const;

/**
 * Identità crittografica del dispositivo per la messaggistica E2E (ADR 0028).
 */
/**
 * Le chiavi di firma che l'istanza riconosce per un membro.
 *
 * È il registro su cui poggia l'`AuthenticationService` di MLS
 * ([ADR 0038](../../../docs/adr/0038-mls-si-adotta-e-si-comincia-dal-web.md)):
 * senza, lo spike [S4](../../../docs/spike/S4-autenticare-chi-entra.md) ha
 * misurato che chiunque ottenga un `GroupInfo` entra come chi vuole.
 *
 * **Porta le chiavi e nient'altro**: non l'id del dispositivo, non quello della
 * sessione, non quando è nato. Per decidere se una credenziale è di quella
 * persona serve la chiave, e il resto sarebbe esposizione senza scopo.
 */
export interface ChiaviDiFirmaView {
  chiavi: { publicKey: string; algorithm: string }[];
}

export const chiaviDiFirmaViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["chiavi"],
  properties: {
    chiavi: {
      type: "array",
      items: {
        type: "object",
        additionalProperties: false,
        required: ["publicKey", "algorithm"],
        properties: {
          publicKey: { type: "string" },
          algorithm: { type: "string" },
        },
      },
    },
  },
} as const;

/**
 * La casa: la chiave di questa istanza, che ogni credenziale MLS porta con sé.
 *
 * [ADR 0042](../../../docs/adr/0042-come-mls-attraversa.md) §0 — dentro un
 * albero di una casa sola i nomi bastano; fra due case no, perché `anna` a
 * Milano e `anna` a Torino sono due persone e la stessa credenziale, e
 * l'`AuthenticationService` andrebbe a cercare la chiave nel registro sbagliato.
 *
 * Non è un segreto: è la stringa che si dà a chi vuole collegarsi. È qui perché
 * il client la deve conoscere **prima** di creare un gruppo, e anche quando la
 * rete è spenta.
 */
export interface CasaView {
  casa: string;
}

export const casaViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["casa"],
  properties: { casa: { type: "string" } },
} as const;

export interface DeviceKeyView {
  id: string;
  sessionId: string;
  userId: string;
  publicKey: string;
  algorithm: string;
  createdAt: string;
  revokedAt: string | null;
  /**
   * Quando qualcuno ha detto di sì ([ADR 0040](../../../docs/adr/0040-un-membro-ha-piu-di-un-dispositivo.md)).
   *
   * `null` vuol dire che **aspetta**: non compare nel registro delle chiavi di
   * firma, e nessuno può scrivergli. Il primo dispositivo di una persona si
   * approva da solo — non c'è ancora niente da proteggere — e così una chiave
   * già approvata che si ripresenta, cioè chi ha rimesso le proprie chiavi con
   * la frase segreta.
   */
  approvatoIl: string | null;
}

export const deviceKeyViewSchema = {
  type: "object",
  additionalProperties: false,
  required: [
    "id",
    "sessionId",
    "userId",
    "publicKey",
    "algorithm",
    "createdAt",
    "revokedAt",
    "approvatoIl",
  ],
  properties: {
    id: { type: "string" },
    sessionId: { type: "string" },
    userId: { type: "string" },
    publicKey: { type: "string" },
    algorithm: { type: "string" },
    createdAt: { type: "string" },
    revokedAt: { type: ["string", "null"] },
    approvatoIl: { type: ["string", "null"] },
  },
} as const;

export interface RegisterDeviceKeyRequest {
  publicKey: string;
  algorithm: string;
  keyPackages?: string[];
  /**
   * La prova di possesso della chiave ([ADR 0040](../../../docs/adr/0040-un-membro-ha-piu-di-un-dispositivo.md)):
   * la firma, in base64, di `messaggioDiProvaChiave(sfida, publicKey)` con la
   * chiave privata, sulla sfida chiesta da questa sessione a
   * `POST /api/v1/dispositivi/sfida`. Serve **solo** a chi ripresenta una
   * chiave già approvata — il rientro con la frase segreta — e senza, quella
   * chiave aspetta il sì come ogni altra.
   */
  prova?: string;
}

/** Quanti KeyPackage al massimo in una richiesta, e quanto lungo ognuno. */
export const KEY_PACKAGE_MAX_PER_RICHIESTA = 100;
export const KEY_PACKAGE_MAX_LUNGHEZZA = 16 * 1024;

/**
 * Il testo che il dispositivo firma per provare di avere la chiave privata.
 * Porta la sfida, che lo lega a questa sessione e a questo momento, e la
 * chiave, che lo lega a questa chiave: non si riusa altrove.
 */
export function messaggioDiProvaChiave(sfida: string, publicKey: string): string {
  return `ESTIA-prova-chiave-v1\n${sfida}\n${publicKey}`;
}

export interface SfidaView {
  sfida: string;
  scadeIl: string;
}

export const sfidaViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["sfida", "scadeIl"],
  properties: { sfida: { type: "string" }, scadeIl: { type: "string" } },
} as const;

export const registerDeviceKeyRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["publicKey", "algorithm"],
  properties: {
    publicKey: { type: "string", minLength: 1, maxLength: 1024 },
    algorithm: { type: "string", minLength: 1, maxLength: 64 },
    keyPackages: {
      type: "array",
      maxItems: KEY_PACKAGE_MAX_PER_RICHIESTA,
      items: { type: "string", minLength: 1, maxLength: KEY_PACKAGE_MAX_LUNGHEZZA },
    },
    prova: { type: "string", minLength: 1, maxLength: 512 },
  },
} as const;

export interface RegisterDeviceKeyResponse {
  device: DeviceKeyView;
}

export const registerDeviceKeyResponseSchema = {
  type: "object",
  additionalProperties: false,
  required: ["device"],
  properties: {
    device: deviceKeyViewSchema,
  },
} as const;

/**
 * L'elenco dei dispositivi di chi chiede, quelli in attesa compresi.
 *
 * È da qui che una richiesta di autorizzazione si **vede**
 * ([ADR 0040](../../../docs/adr/0040-un-membro-ha-piu-di-un-dispositivo.md)):
 * una richiesta che non si vede non è una richiesta. Porta la chiave pubblica
 * perché **il codice da confrontare lo calcola il client**, non l'istanza —
 * chiedere all'istanza di dire come si chiama la chiave che l'istanza stessa
 * conserva vanificherebbe il confronto.
 */
export interface DispositiviResponse {
  dispositivi: DeviceKeyView[];
}

export const dispositiviResponseSchema = {
  type: "object",
  additionalProperties: false,
  required: ["dispositivi"],
  properties: {
    dispositivi: { type: "array", items: deviceKeyViewSchema },
  },
} as const;

export interface PublishKeyPackagesRequest {
  keyPackages: string[];
}

export const publishKeyPackagesRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["keyPackages"],
  properties: {
    keyPackages: {
      type: "array",
      maxItems: KEY_PACKAGE_MAX_PER_RICHIESTA,
      items: { type: "string", minLength: 1, maxLength: KEY_PACKAGE_MAX_LUNGHEZZA },
    },
  },
} as const;

export interface SaveKeyBackupRequest {
  encryptedBlob: string;
  algorithm: string;
  salt: string;
  iterations: number;
}

export const saveKeyBackupRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["encryptedBlob", "algorithm", "salt", "iterations"],
  properties: {
    encryptedBlob: { type: "string", minLength: 1, maxLength: 64 * 1024 },
    algorithm: { type: "string", minLength: 1, maxLength: 64 },
    salt: { type: "string", minLength: 1, maxLength: 256 },
    iterations: { type: "integer", minimum: 1000, maximum: 100_000_000 },
  },
} as const;

export interface KeyBackupView {
  encryptedBlob: string;
  algorithm: string;
  salt: string;
  iterations: number;
  updatedAt: string;
}

export const keyBackupViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["encryptedBlob", "algorithm", "salt", "iterations", "updatedAt"],
  properties: {
    encryptedBlob: { type: "string" },
    algorithm: { type: "string" },
    salt: { type: "string" },
    iterations: { type: "integer", minimum: 1000 },
    updatedAt: { type: "string" },
  },
} as const;

/**
 * Il `GroupInfo` di una conversazione ([ADR 0038](../../../docs/adr/0038-mls-si-adotta-e-si-comincia-dal-web.md)).
 *
 * È ciò da cui un dispositivo nuovo riparte per rientrare nel gruppo MLS senza
 * che nessun altro sia online — lo spike
 * [S3](../../../docs/spike/S3-il-rientro-di-un-dispositivo.md) ha misurato che
 * senza questo l'ingresso esterno non ha da dove cominciare.
 *
 * **Per l'istanza è un blob opaco.** Non lo apre, non lo interpreta, non lo
 * verifica: lo conserva e lo restituisce a chi ha diritto di leggerlo. L'`epoch`
 * viaggia a parte proprio perché il server possa ordinare le versioni senza
 * dover capire il contenuto.
 */
/**
 * Quanto può pesare un `GroupInfo`.
 *
 * Cresce con l'albero del gruppo: lo spike
 * [S3](../../../docs/spike/S3-il-rientro-di-un-dispositivo.md) ne ha misurati
 * **1143 byte per un gruppo da due**, e su gruppi grandi non è stato misurato.
 * 256 kB in Base64 sono larghi con abbondanza per una casa, e restano un tetto:
 * senza, un membro potrebbe riempire il disco dell'istanza un `PUT` alla volta.
 */
export const MAX_GROUP_INFO_CHARS = 256 * 1024;

export interface SaveGroupInfoRequest {
  /** Il `GroupInfo` MLS, in Base64. Opaco per l'istanza. */
  groupInfo: string;
  /** L'epoch a cui appartiene, dichiarata dal client: serve a non tornare indietro. */
  epoch: number;
}

export const saveGroupInfoRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["groupInfo", "epoch"],
  properties: {
    groupInfo: { type: "string", minLength: 1, maxLength: MAX_GROUP_INFO_CHARS },
    epoch: { type: "integer", minimum: 0 },
  },
} as const;

export interface GroupInfoView {
  groupInfo: string;
  epoch: number;
  updatedAt: string;
}

export const groupInfoViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["groupInfo", "epoch", "updatedAt"],
  properties: {
    groupInfo: { type: "string" },
    epoch: { type: "integer", minimum: 0 },
    updatedAt: { type: "string" },
  },
} as const;

/**
 * L'archivio di una conversazione ([ADR 0037](../../../docs/adr/0037-la-cronologia-e-un-archivio-non-una-chiave.md)).
 *
 * Il trasporto ha la forward secrecy e distrugge le chiavi vecchie; la
 * cronologia sopravvive perché il client, dopo aver decifrato, **ricifra il
 * testo** con una chiave d'archivio e deposita quello. Sono due garanzie
 * diverse, entrambe dichiarate, e l'archivio è precisamente il posto dove la
 * forward secrecy si rinuncia — è ciò che lo rende recuperabile.
 *
 * Per l'istanza sono blob opachi, come le buste dei messaggi.
 */

/**
 * Quanto può pesare il mazzo delle chiavi d'archivio.
 *
 * Cresce di una chiave a ogni rimozione dal gruppo: lo spike
 * [S2](../../../docs/spike/S2-la-chiave-d-archivio.md) ne ha misurati **123 byte
 * con due chiavi**. 64 kB reggono centinaia di rotazioni e restano un tetto.
 */
export const MAX_MAZZO_CHARS = 64 * 1024;

/** Quanto può pesare una voce d'archivio. Stesso ordine di una busta. */
export const MAX_VOCE_ARCHIVIO_CHARS = 65536;

/** Quante voci si possono depositare in un colpo solo. */
export const MAX_VOCI_PER_DEPOSITO = 200;

/**
 * Il mazzo delle chiavi d'archivio, avvolto sotto la chiave dell'epoch corrente.
 *
 * [S2](../../../docs/spike/S2-la-chiave-d-archivio.md) ha misurato perché è una
 * **catena** e non una chiave sola: con una chiave immortale chi viene rimosso
 * dal gruppo leggerebbe anche il futuro dell'archivio, non solo il pregresso.
 */
export interface SaveMazzoArchivioRequest {
  /** Il mazzo `{A₁…Aₙ}` avvolto, in Base64. Opaco per l'istanza. */
  mazzo: string;
  /** L'epoch sotto cui è avvolto: serve a non tornare indietro. */
  epoch: number;
}

export const saveMazzoArchivioRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["mazzo", "epoch"],
  properties: {
    mazzo: { type: "string", minLength: 1, maxLength: MAX_MAZZO_CHARS },
    epoch: { type: "integer", minimum: 0 },
  },
} as const;

export interface MazzoArchivioView {
  mazzo: string;
  epoch: number;
  updatedAt: string;
}

export const mazzoArchivioViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["mazzo", "epoch", "updatedAt"],
  properties: {
    mazzo: { type: "string" },
    epoch: { type: "integer", minimum: 0 },
    updatedAt: { type: "string" },
  },
} as const;

/**
 * Una voce d'archivio: il testo ricifrato con la chiave numero `chiaveN` della
 * catena. `id` lo sceglie il client — di solito quello del messaggio — e serve
 * a rendere il deposito **ripetibile senza duplicare**.
 */
export interface VoceArchivioInput {
  id: string;
  chiaveN: number;
  busta: string;
  createdAt: string;
}

export const voceArchivioInputSchema = {
  type: "object",
  additionalProperties: false,
  required: ["id", "chiaveN", "busta", "createdAt"],
  properties: {
    id: { type: "string", minLength: 1, maxLength: 128 },
    chiaveN: { type: "integer", minimum: 1 },
    busta: { type: "string", minLength: 1, maxLength: MAX_VOCE_ARCHIVIO_CHARS },
    createdAt: { type: "string", minLength: 1, maxLength: 64 },
  },
} as const;

export interface DepositaArchivioRequest {
  voci: VoceArchivioInput[];
}

export const depositaArchivioRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["voci"],
  properties: {
    voci: {
      type: "array",
      minItems: 1,
      maxItems: MAX_VOCI_PER_DEPOSITO,
      items: voceArchivioInputSchema,
    },
  },
} as const;

export interface VoceArchivioView {
  /** Account locale autenticato al deposito; null per il pregresso non attribuito. */
  autoreId: string | null;
  id: string;
  chiaveN: number;
  busta: string;
  createdAt: string;
}

export const voceArchivioViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["id", "chiaveN", "busta", "createdAt", "autoreId"],
  properties: {
    autoreId: { type: ["string", "null"] },
    id: { type: "string" },
    chiaveN: { type: "integer", minimum: 1 },
    busta: { type: "string" },
    createdAt: { type: "string" },
  },
} as const;

export interface ArchivioPage {
  voci: VoceArchivioView[];
  /** Il `createdAt` da cui ripartire, se la pagina non ha esaurito l'archivio. */
  prossimo?: string;
}

export const archivioPageSchema = {
  type: "object",
  additionalProperties: false,
  required: ["voci"],
  properties: {
    voci: { type: "array", items: voceArchivioViewSchema },
    prossimo: { type: "string" },
  },
} as const;

/**
 * Una riga della cronologia di una conversazione, ricomposta dalle custodie
 * ([ADR 0043](../../../docs/adr/0043-custodia-lato-mittente.md) §2).
 *
 * La cronologia è l'unione delle custodie: le voci di chi abita qui, e i
 * segnaposto di chi abita altrove, il cui contenuto si **visita** alla casa
 * dell'autore e arriva qui soltanto per questa risposta. Niente di quello che
 * viene da fuori viene scritto dall'istanza.
 */
export interface RigaCronologiaView {
  id: string;
  /**
   * `username@casa`, la forma della credenziale MLS. `null` per il pregresso
   * senza autore attestato (migrazione 28): non si inventa chi l'ha scritto.
   */
  mittente: string | null;
  createdAt: string;
  /** La casa che custodisce la voce. */
  casa: string;
  /**
   * `disponibile` con la voce cifrata; `non-disponibile` quando la casa che la
   * custodisce non risponde. Restano il mittente e l'orario, e il contenuto
   * torna quando torna lei.
   */
  stato: "disponibile" | "non-disponibile";
  voce?: { chiaveN: number; busta: string };
}

export const rigaCronologiaViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["id", "mittente", "createdAt", "casa", "stato"],
  properties: {
    id: { type: "string" },
    mittente: { type: ["string", "null"] },
    createdAt: { type: "string" },
    casa: { type: "string" },
    stato: { type: "string", enum: ["disponibile", "non-disponibile"] },
    voce: {
      type: "object",
      additionalProperties: false,
      required: ["chiaveN", "busta"],
      properties: { chiaveN: { type: "integer" }, busta: { type: "string" } },
    },
  },
} as const;

export interface CronologiaPage {
  /** Le righe di questa pagina, dalla più vecchia. */
  righe: RigaCronologiaView[];
  /** Da passare come `prima` per la pagina precedente, se ce n'è una. */
  prima?: string;
  /** Le case che non hanno risposto: i loro contenuti sono `non-disponibile`. */
  nonRispondono: string[];
}

export const cronologiaPageSchema = {
  type: "object",
  additionalProperties: false,
  required: ["righe", "nonRispondono"],
  properties: {
    righe: { type: "array", items: rigaCronologiaViewSchema },
    prima: { type: "string" },
    nonRispondono: { type: "array", items: { type: "string" } },
  },
} as const;

/**
 * Il canale di handshake MLS ([ADR 0038](../../../docs/adr/0038-mls-si-adotta-e-si-comincia-dal-web.md) punto 4).
 *
 * I messaggi applicativi vanno per la loro strada; **commit** e **Welcome** sono
 * un'altra cosa. Un commit deve raggiungere tutti i membri; un Welcome soltanto
 * chi viene aggiunto — e chi viene aggiunto non è ancora nel gruppo
 * crittografico, quindi non potrebbe decifrare niente che passi dal canale dei
 * membri. Per l'istanza restano buste opache.
 */
export const HANDSHAKE_TIPI = ["commit", "welcome"] as const;
export type HandshakeTipo = (typeof HANDSHAKE_TIPI)[number];

/** Un handshake e' piu' pesante di un messaggio: porta l'albero, non una frase. */
export const MAX_HANDSHAKE_CHARS = 256 * 1024;

export interface DepositaHandshakeRequest {
  tipo: HandshakeTipo;
  epoch: number;
  busta: string;
  /** Assente per un commit (va a tutti); l'id di chi entra per un Welcome. */
  destinatario?: string;
}

export const depositaHandshakeRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["tipo", "epoch", "busta"],
  properties: {
    tipo: { type: "string", enum: HANDSHAKE_TIPI },
    epoch: { type: "integer", minimum: 0 },
    busta: { type: "string", minLength: 1, maxLength: MAX_HANDSHAKE_CHARS },
    destinatario: { type: "string", minLength: 1, maxLength: 512 },
  },
} as const;

export interface HandshakeView {
  id: string;
  tipo: HandshakeTipo;
  epoch: number;
  busta: string;
  createdAt: string;
}

export const handshakeViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["id", "tipo", "epoch", "busta", "createdAt"],
  properties: {
    id: { type: "string" },
    tipo: { type: "string", enum: HANDSHAKE_TIPI },
    epoch: { type: "integer", minimum: 0 },
    busta: { type: "string" },
    createdAt: { type: "string" },
  },
} as const;

export interface HandshakePage {
  handshake: HandshakeView[];
  /** Il `createdAt` da cui ripartire, se ce n'e' ancora. */
  prossimo?: string;
}

export const handshakePageSchema = {
  type: "object",
  additionalProperties: false,
  required: ["handshake"],
  properties: {
    handshake: { type: "array", items: handshakeViewSchema },
    prossimo: { type: "string" },
  },
} as const;

/**
 * Conversazioni E2E (ADR 0006, ADR 0038): il contenuto sta nell'archivio della
 * casa di chi scrive, e le altre case ne hanno il segnaposto (ADR 0043).
 */
export const CONVERSAZIONE_TIPI = ["diretta", "gruppo"] as const;
export type ConversazioneTipo = (typeof CONVERSAZIONE_TIPI)[number];

export interface ConversazioneView {
  id: string;
  tipo: ConversazioneTipo;
  membri: AuthorView[];
  ultimoMessaggio?:
    | {
        id: string;
        senderUserId: string;
        createdAt: string;
      }
    | undefined;
  nonLetti: number;
  createdAt: string;
  /**
   * La conversazione la ordina **questa** casa ([ADR 0042](../../../docs/adr/0042-come-mls-attraversa.md) §3)?
   *
   * Il client ne ha bisogno per una decisione sola: il gruppo MLS lo crea
   * soltanto chi sta nella casa che ordina. Chi sta altrove aspetta il proprio
   * Welcome, perché un gruppo creato da due parti è una corsa che uno dei due
   * perde.
   */
  ordinataQui: boolean;
  /**
   * Fin dove ha letto l'altra persona, in una conversazione diretta con
   * qualcuno di questa casa; in un gruppo, il più avanti fra gli altri membri
   * di questa casa. `null` se non ha ancora letto nessuno, o se abita
   * altrove: il cursore di lettura sta nella casa di chi legge, e non
   * attraversa.
   */
  peerVistoFinoA?: string | null;
  /** Il nome del gruppo. Assente in una conversazione diretta. */
  nome?: string;
  /**
   * Chi fa che cosa in un gruppo, per id del membro. Assente in una
   * conversazione diretta, dove non c'è niente da amministrare.
   */
  ruoli?: Record<string, RuoloGruppo>;
  /**
   * Chi è stato tolto dal gruppo o ne è uscito, come `username@casa`. Assente
   * in una conversazione diretta.
   *
   * Serve al client per una cosa sola: la foglia MLS di chi esce non può
   * toglierla lui, la toglie il primo dispositivo che se ne accorge — e per
   * farlo deve **sapere** che è uscito, non dedurlo dal fatto che non lo vede
   * fra i membri ([ADR 0052](../../../docs/adr/0052-l-archivio-dei-gruppi.md) §3).
   */
  rimossi?: string[];
  /**
   * Da quando la casa che ordina questo gruppo non risponde, se è **persa**:
   * oltre la soglia di [ADR 0042](../../../docs/adr/0042-come-mls-attraversa.md)
   * §3 «Il trasloco». Assente finché non lo è — un fine settimana di silenzio
   * non è una scomparsa — e sempre assente in un gruppo che ordina questa casa.
   */
  casaPersaDal?: string;
  /**
   * Chi guarda può traslocare questo gruppo: la casa che lo ordina è persa, e
   * lui lo amministra — o nessun amministratore ha una casa viva.
   */
  puoTraslocare?: boolean;
  /**
   * Il gruppo è congelato: qualcuno l'ha traslocato, e qui si legge soltanto.
   * La cronologia delle case ancora vive si continua a visitare.
   */
  congelata?: boolean;
  /** I gruppi che continuano questo. Più d'uno se due persone hanno traslocato. */
  successori?: SuccessoreView[];
  /** Questo gruppo ne continua un altro, e lo dichiara. */
  continua?: ContinuaView;
}

/** Un gruppo nato da un trasloco, visto dal gruppo di prima. */
export interface SuccessoreView {
  /** L'id del successore. Chi non ci è entrato non lo trova fra le sue conversazioni. */
  id: string;
  /** Chi ha traslocato, come `username@casa`. */
  da: string;
  il: string;
}

/**
 * Ciò che un successore dichiara di sé ([ADR 0042](../../../docs/adr/0042-come-mls-attraversa.md)
 * §3 «Il trasloco», punto 4): quale gruppo continua, fin dove chi ha
 * traslocato l'aveva visto, chi è stato e quando. Lo dice la casa di chi ha
 * traslocato: è una dichiarazione firmata con un nome, non una prova.
 */
export interface ContinuaView {
  conversazioneId: string;
  /** Il nome che il gruppo di prima aveva. */
  nome: string;
  /** L'ultima epoch MLS che chi ha traslocato aveva visto nel gruppo di prima. */
  epoch: number;
  /** Chi ha traslocato, come `username@casa`. */
  da: string;
  il: string;
  /** Da quando la casa che ordinava non rispondeva, per la casa di chi ha traslocato. */
  casaPersaDal: string;
}

/** Il trasloco di un gruppo: l'ultima epoch che il dispositivo di chi trasloca ha visto. */
export interface TraslocaGruppoRequest {
  epoch: number;
}

export const traslocaGruppoRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["epoch"],
  properties: { epoch: { type: "integer", minimum: 0 } },
} as const;

/**
 * I gruppi (M8). Le risposte del proprietario del 2026-09-17:
 *
 * - **aggiungono e tolgono membri il creatore e gli amministratori che
 *   nomina**; chiunque può uscire da solo;
 * - il tetto è **50 foglie**, e ogni dispositivo è una foglia
 *   ([S5](../../../docs/spike/S5-quanto-pesa-un-albero.md)).
 *
 * La composizione la sa **la casa che ordina**
 * ([ADR 0042](../../../docs/adr/0042-come-mls-attraversa.md) §3): le altre
 * case la chiedono a lei.
 */
export const RUOLI_GRUPPO = ["creatore", "amministratore", "membro"] as const;
export type RuoloGruppo = (typeof RUOLI_GRUPPO)[number];

/**
 * Il tetto di un gruppo per la 1.0, in **foglie**.
 *
 * L'istanza non vede l'albero — le buste sono opache — quindi conta i membri:
 * ogni membro ha almeno una foglia, e più di 50 membri sono di sicuro più di
 * 50 foglie. Il conto esatto, dispositivo per dispositivo, lo fa il client
 * prima di un commit.
 */
export const MAX_FOGLIE_GRUPPO = 50;

/** Sotto tre persone non è un gruppo: è la conversazione diretta, che c'è già. */
export const MIN_MEMBRI_GRUPPO = 3;

export const MAX_NOME_GRUPPO = 80;

/** Una persona da mettere in un gruppo: il nome, e la casa se non è questa. */
export interface MembroGruppoInput {
  username: string;
  /** La chiave della sua casa. Assente = questa casa. */
  casa?: string;
}

export const membroGruppoInputSchema = {
  type: "object",
  additionalProperties: false,
  required: ["username"],
  properties: {
    username: { type: "string", minLength: 1, maxLength: 120 },
    casa: { type: "string", minLength: 1, maxLength: 120 },
  },
} as const;

export interface CreaGruppoRequest {
  nome: string;
  /** Gli altri: chi crea c'è già, ed è il creatore. */
  membri: MembroGruppoInput[];
}

export const creaGruppoRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["nome", "membri"],
  properties: {
    nome: { type: "string", minLength: 1, maxLength: MAX_NOME_GRUPPO },
    membri: {
      type: "array",
      minItems: MIN_MEMBRI_GRUPPO - 1,
      maxItems: MAX_FOGLIE_GRUPPO - 1,
      items: membroGruppoInputSchema,
    },
  },
} as const;

/** Si nomina un amministratore, o gli si toglie l'incarico. Il creatore non si nomina. */
export interface CambiaRuoloRequest {
  ruolo: Exclude<RuoloGruppo, "creatore">;
}

export const cambiaRuoloRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["ruolo"],
  properties: {
    ruolo: { type: "string", enum: ["amministratore", "membro"] },
  },
} as const;

export const conversazioneViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["id", "tipo", "membri", "nonLetti", "createdAt", "ordinataQui"],
  properties: {
    id: { type: "string" },
    tipo: { type: "string", enum: [...CONVERSAZIONE_TIPI] },
    membri: { type: "array", items: authorViewSchema },
    ultimoMessaggio: {
      type: "object",
      additionalProperties: false,
      required: ["id", "senderUserId", "createdAt"],
      properties: {
        id: { type: "string" },
        senderUserId: { type: "string" },
        createdAt: { type: "string" },
      },
    },
    nonLetti: { type: "integer", minimum: 0 },
    createdAt: { type: "string" },
    ordinataQui: { type: "boolean" },
    peerVistoFinoA: { type: ["string", "null"] },
    nome: { type: "string" },
    ruoli: {
      type: "object",
      additionalProperties: { type: "string", enum: [...RUOLI_GRUPPO] },
    },
    rimossi: { type: "array", items: { type: "string" } },
    casaPersaDal: { type: "string" },
    puoTraslocare: { type: "boolean" },
    congelata: { type: "boolean" },
    successori: {
      type: "array",
      items: {
        type: "object",
        additionalProperties: false,
        required: ["id", "da", "il"],
        properties: { id: { type: "string" }, da: { type: "string" }, il: { type: "string" } },
      },
    },
    continua: {
      type: "object",
      additionalProperties: false,
      required: ["conversazioneId", "nome", "epoch", "da", "il", "casaPersaDal"],
      properties: {
        conversazioneId: { type: "string" },
        nome: { type: "string" },
        epoch: { type: "integer", minimum: 0 },
        da: { type: "string" },
        il: { type: "string" },
        casaPersaDal: { type: "string" },
      },
    },
  },
} as const;

/**
 * Un `KeyPackage` MLS prelevato per far entrare qualcuno in una conversazione.
 *
 * Monouso: l'istanza che lo custodisce lo consuma quando lo consegna.
 */
export interface KeyPackageMlsView {
  deviceId: string;
  keyPackage: string;
}

export const keyPackageMlsViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["deviceId", "keyPackage"],
  properties: { deviceId: { type: "string" }, keyPackage: { type: "string" } },
} as const;

/**
 * Un `KeyPackage` per ciascun dispositivo di un membro, per farlo entrare con
 * tutte le sue foglie ([ADR 0040](../../../docs/adr/0040-un-membro-ha-piu-di-un-dispositivo.md)).
 */
export interface KeyPackagesMlsView {
  keyPackages: KeyPackageMlsView[];
}

/** Quali dei propri dispositivi far entrare, per chiave di firma (Base64). */
export interface MieiKeyPackagesRequest {
  chiaviDiFirma: string[];
}

export const mieiKeyPackagesRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["chiaviDiFirma"],
  properties: {
    chiaviDiFirma: {
      type: "array",
      minItems: 1,
      maxItems: 10,
      items: { type: "string", minLength: 1, maxLength: 256 },
    },
  },
} as const;

export const keyPackagesMlsViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["keyPackages"],
  properties: { keyPackages: { type: "array", items: keyPackageMlsViewSchema } },
} as const;

export interface CreateConversazioneRequest {
  recipientUserId?: string;
  recipientUsername?: string;
  remoteInstanceKey?: string;
}

export const createConversazioneRequestSchema = {
  type: "object",
  additionalProperties: false,
  properties: {
    recipientUserId: { type: "string", minLength: 1, maxLength: 128 },
    recipientUsername: { type: "string", minLength: 1, maxLength: 128 },
    remoteInstanceKey: { type: "string", minLength: 1, maxLength: 128 },
  },
} as const;

export interface SegnaConversazioneLettaRequest {
  finoA: string;
}

export const segnaConversazioneLettaRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["finoA"],
  properties: {
    finoA: { type: "string", minLength: 1, maxLength: 128 },
  },
} as const;

// --- Segnalazioni fra istanze (ADR 0047, forma in ADR 0049) -----------------

/** Le due categorie, che non si mescolano mai (ADR 0047 Decisione 2). */
export type CategoriaSegnalazione = "non_autentica" | "non_gradita";

export const CATEGORIE_SEGNALAZIONE: readonly CategoriaSegnalazione[] = [
  "non_autentica",
  "non_gradita",
];

export interface CreaSegnalazioneRequest {
  /** La chiave dell'istanza segnalata. */
  istanza: string;
  categoria: CategoriaSegnalazione;
  motivo: string;
}

export const creaSegnalazioneRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["istanza", "categoria", "motivo"],
  properties: {
    istanza: { type: "string", minLength: 1, maxLength: 512 },
    categoria: { type: "string", enum: ["non_autentica", "non_gradita"] },
    motivo: { type: "string", minLength: 1, maxLength: 2000 },
  },
} as const;

/**
 * Una segnalazione scritta qui. `autore` c'è solo per chi modera, che ne
 * risponde; a chi l'ha scritta non serve.
 */
export interface SegnalazioneView {
  id: string;
  istanza: string;
  /** Il nome che l'istanza dichiara di sé, se questa casa la conosce. */
  nomeIstanza?: string;
  categoria: CategoriaSegnalazione;
  motivo: string;
  creataIl: string;
  autore?: string;
}

export const segnalazioneViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["id", "istanza", "categoria", "motivo", "creataIl"],
  properties: {
    id: { type: "string" },
    istanza: { type: "string" },
    nomeIstanza: { type: "string" },
    categoria: { type: "string", enum: ["non_autentica", "non_gradita"] },
    motivo: { type: "string" },
    creataIl: { type: "string" },
    autore: { type: "string" },
  },
} as const;

export const segnalazioneListSchema = {
  type: "object",
  additionalProperties: false,
  required: ["segnalazioni"],
  properties: { segnalazioni: { type: "array", items: segnalazioneViewSchema } },
} as const;

/** Da dove arriva una categoria di segnalazioni: un'istanza, mai un numero di persone. */
export interface ProvenienzaView {
  /** Il nome che l'istanza **dichiara di sé**: non è verificato (ADR 0020 §5). */
  tramite: string;
  motivi: Array<{ motivo: string; mese: string }>;
}

const provenienzaSchema = {
  type: "object",
  additionalProperties: false,
  required: ["tramite", "motivi"],
  properties: {
    tramite: { type: "string" },
    motivi: {
      type: "array",
      items: {
        type: "object",
        additionalProperties: false,
        required: ["motivo", "mese"],
        properties: { motivo: { type: "string" }, mese: { type: "string" } },
      },
    },
  },
} as const;

export interface ReplicaAvvisoView {
  /** `non_disponibile`: l'istanza non è collegata, o non ha risposto (ADR 0049 Decisione 4). */
  stato: "disponibile" | "assente" | "non_disponibile";
  testo?: string;
  mese?: string;
}

/**
 * Ciò che le istanze collegate dicono di un'altra, ricomposto al momento e
 * mai archiviato (ADR 0047 Decisione 4). Un avviso, non un verdetto.
 */
export interface AvvisoView {
  istanza: string;
  ignorate: boolean;
  interpellate: number;
  senzaRisposta: number;
  nonAutentica: ProvenienzaView[];
  nonGradita: ProvenienzaView[];
  replica: ReplicaAvvisoView;
  /** Solo per chi amministra. */
  verdetto?: VerdettoView;
}

export interface VerdettoView {
  istanza: string;
  ignora: boolean;
  nota: string;
  autore: string | null;
  decisoIl: string;
}

export const verdettoViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["istanza", "ignora", "nota", "autore", "decisoIl"],
  properties: {
    istanza: { type: "string" },
    ignora: { type: "boolean" },
    nota: { type: "string" },
    autore: { type: ["string", "null"] },
    decisoIl: { type: "string" },
  },
} as const;

export const avvisoViewSchema = {
  type: "object",
  additionalProperties: false,
  required: [
    "istanza",
    "ignorate",
    "interpellate",
    "senzaRisposta",
    "nonAutentica",
    "nonGradita",
    "replica",
  ],
  properties: {
    istanza: { type: "string" },
    ignorate: { type: "boolean" },
    interpellate: { type: "integer" },
    senzaRisposta: { type: "integer" },
    nonAutentica: { type: "array", items: provenienzaSchema },
    nonGradita: { type: "array", items: provenienzaSchema },
    replica: {
      type: "object",
      additionalProperties: false,
      required: ["stato"],
      properties: {
        stato: { type: "string", enum: ["disponibile", "assente", "non_disponibile"] },
        testo: { type: "string" },
        mese: { type: "string" },
      },
    },
    verdetto: verdettoViewSchema,
  },
} as const;

export interface DecidiVerdettoRequest {
  ignora: boolean;
  nota: string;
}

export const decidiVerdettoRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["ignora", "nota"],
  properties: { ignora: { type: "boolean" }, nota: { type: "string", maxLength: 4000 } },
} as const;

export const verdettoListSchema = {
  type: "object",
  additionalProperties: false,
  required: ["verdetti"],
  properties: { verdetti: { type: "array", items: verdettoViewSchema } },
} as const;

/** La replica di questa istanza alle segnalazioni su di sé. */
export interface ReplicaView {
  testo: string;
  aggiornataIl: string;
}

export const replicaViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["replica"],
  properties: {
    replica: {
      anyOf: [
        {
          type: "object",
          additionalProperties: false,
          required: ["testo", "aggiornataIl"],
          properties: { testo: { type: "string" }, aggiornataIl: { type: "string" } },
        },
        { type: "null" },
      ],
    },
  },
} as const;

export const scriviReplicaRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["testo"],
  properties: { testo: { type: "string", minLength: 1, maxLength: 4000 } },
} as const;
// ---------------------------------------------------------------------------
// L'accesso del Dispositivo (ADR 0044 §4–§5). Il filo è descritto per intero in
// docs/ACCESSO_DEL_DISPOSITIVO.md; qui c'è quello che client e Casa devono
// scrivere e leggere allo stesso modo.
// ---------------------------------------------------------------------------

/** L'ALPN su cui un Dispositivo registrato parla l'API dei membri. */
export const ALPN_DISPOSITIVO = "estia/dispositivo/1";

/**
 * L'ALPN su cui una chiave **non ancora registrata** presenta il codice del QR.
 * È separato perché su `ALPN_DISPOSITIVO` una chiave sconosciuta non riceve
 * niente, nemmeno la schermata d'ingresso (ADR 0044 §4).
 */
export const ALPN_INGRESSO = "estia/ingresso/1";

/** Tetto dell'intestazione JSON di un frame, in byte. */
export const FRAME_MAX_INTESTAZIONE = 64 * 1024;

/** Tetto del corpo di una richiesta su stream, in byte. */
export const FRAME_MAX_CORPO_RICHIESTA = 32 * 1024 * 1024;

/** Quanto vive un codice d'ingresso, in millisecondi. */
export const INGRESSO_DURATA_MS = 10 * 60 * 1000;

export interface RichiestaSuStream {
  metodo: string;
  /** Percorso più query, per esempio `/api/v1/feed?limit=20`. Sempre sotto `/api/`. */
  percorso: string;
  intestazioni: Record<string, string>;
}

export interface RispostaSuStream {
  stato: number;
  intestazioni: Record<string, string>;
}

const frameEncoder = new TextEncoder();
const frameDecoder = new TextDecoder("utf-8", { fatal: true });

/**
 * Un frame: 4 byte big-endian con la lunghezza dell'intestazione JSON, poi
 * l'intestazione, poi il corpo grezzo fino alla fine dello stream.
 */
export function codificaFrame(
  intestazione: RichiestaSuStream | RispostaSuStream,
  corpo: Uint8Array = new Uint8Array(),
): Uint8Array {
  const json = frameEncoder.encode(JSON.stringify(intestazione));

  if (json.length > FRAME_MAX_INTESTAZIONE) {
    throw new Error("Intestazione del frame troppo lunga.");
  }

  const frame = new Uint8Array(4 + json.length + corpo.length);
  new DataView(frame.buffer).setUint32(0, json.length, false);
  frame.set(json, 4);
  frame.set(corpo, 4 + json.length);

  return frame;
}

/** L'inverso di `codificaFrame`. Lancia su un frame malformato. */
export function decodificaFrame(frame: Uint8Array): {
  intestazione: unknown;
  corpo: Uint8Array;
} {
  if (frame.length < 4) {
    throw new Error("Frame troppo corto.");
  }

  const lunghezza = new DataView(frame.buffer, frame.byteOffset, frame.byteLength).getUint32(
    0,
    false,
  );

  if (lunghezza > FRAME_MAX_INTESTAZIONE || 4 + lunghezza > frame.length) {
    throw new Error("Lunghezza dell'intestazione non valida.");
  }

  return {
    corpo: frame.subarray(4 + lunghezza),
    intestazione: JSON.parse(frameDecoder.decode(frame.subarray(4, 4 + lunghezza))) as unknown,
  };
}

/** Che cosa la chiave nuova manda su `ALPN_INGRESSO`, in JSON, e poi chiude. */
export interface DomandaDiIngresso {
  codice: string;
  /** Come il membro riconoscerà questo dispositivo nell'elenco, per esempio «iPhone di Anna». */
  etichetta: string;
  /**
   * L'app sa aspettare: la risposta può essere `in_attesa`, con il numero da
   * toccare su un dispositivo già approvato (ADR 0054). Senza, è un'app di
   * prima, che entra subito e aspetta da dentro il sì per le chat.
   */
  attesa?: boolean;
}

/**
 * La domanda di chi non è ancora membro e ha un invito: è la richiesta di
 * `POST /api/v1/join/request`, mandata da una chiave nuova su `ALPN_INGRESSO`.
 * Se l'amministratore approva, **quella chiave** è il primo dispositivo del
 * nuovo account: l'app è dentro senza un secondo QR.
 */
export interface DomandaConInvito {
  invito: {
    codice: string;
    username: string;
    password: string;
    displayName?: string;
    message?: string;
  };
  etichetta: string;
}

/**
 * La risposta a una domanda con invito. Un invito che non vale non riceve
 * niente, come un codice d'ingresso sbagliato; uno che vale riceve la ragione
 * del no, come dalla rotta HTTP (`username_taken`, `invite_requests_full`).
 */
export type EsitoDiRichiesta =
  { esito: "richiesta"; richiestaId: string } | { esito: "rifiutata"; codice: string };

/** Il contenuto del QR d'invito: come quello d'ingresso, con il codice dell'invito. */
export type QrDiInvito = QrDiIngresso;

export function formattaQrDiInvito(qr: QrDiInvito): string {
  return formattaQrDiIngresso(qr).replace("estia://ingresso?", "estia://invito?");
}

/** `undefined` per tutto ciò che non è un QR d'invito di ESTIA. */
export function leggiQrDiInvito(testo: string): QrDiInvito | undefined {
  const prefisso = "estia://invito?";

  return testo.startsWith(prefisso)
    ? leggiQrDiIngresso(`estia://ingresso?${testo.slice(prefisso.length)}`)
    : undefined;
}

/** La sola risposta che una domanda valida riceve. Una non valida non riceve niente. */
export interface EsitoDiIngresso {
  esito: "ammesso";
  utente: { id: string; username: string; displayName: string };
  /** La sessione legata alla chiave, quella che il membro vede e può revocare. */
  sessionId: string;
}

/** Il contenuto del QR (ADR 0044 §5). */
export interface QrDiIngresso {
  /** La chiave pubblica della Casa: l'unica identità di cui l'app si fiderà. */
  casa: string;
  codice: string;
  /** Gli indirizzi, solo dove la scoperta non c'è (rete su «local»). */
  ticket?: string;
}

export function formattaQrDiIngresso(qr: QrDiIngresso): string {
  const parametri = new URLSearchParams({ casa: qr.casa, codice: qr.codice });

  if (qr.ticket !== undefined) {
    parametri.set("ticket", qr.ticket);
  }

  return `estia://ingresso?${parametri.toString()}`;
}

/** `undefined` per tutto ciò che non è un QR d'ingresso di ESTIA. */
export function leggiQrDiIngresso(testo: string): QrDiIngresso | undefined {
  const prefisso = "estia://ingresso?";

  if (!testo.startsWith(prefisso)) {
    return undefined;
  }

  const parametri = new URLSearchParams(testo.slice(prefisso.length));
  const casa = parametri.get("casa");
  const codice = parametri.get("codice");
  const ticket = parametri.get("ticket");

  if (casa === null || casa === "" || codice === null || codice === "") {
    return undefined;
  }

  return ticket === null || ticket === "" ? { casa, codice } : { casa, codice, ticket };
}

/**
 * «Ho già un account» (ADR 0054): chi ha un account entra da un dispositivo
 * nuovo con nome e password, su `ALPN_INGRESSO`. La password **non basta**:
 * la chiave resta fuori finché un dispositivo già approvato non sceglie il
 * numero giusto, o finché non arriva la firma della chiave di recupero.
 */
export interface DomandaDiAccesso {
  accedi: {
    username: string;
    password: string;
    /** Il codice di recupero, che non viaggia mai: viaggia la sua firma. */
    recupero?: { chiave: string; firma: string };
  };
  etichetta: string;
}

/**
 * La risposta a «Ho già un account». `in_attesa` porta il numero da mostrare
 * sul dispositivo nuovo e i nomi di quelli che possono confermare; `ammesso`
 * arriva subito solo con la firma di recupero.
 */
export type EsitoDiAccesso =
  | { esito: "in_attesa"; numero: number; dispositivi: string[]; recupero: boolean }
  | EsitoDiIngresso
  | { esito: "rifiutata"; codice: string };

/**
 * Che cosa firma la chiave di recupero: la chiave di rete che deve entrare e
 * il nome dell'account. Ripeterla non serve a niente senza la privata di
 * quella chiave di rete, che QUIC chiede a ogni connessione.
 */
export function messaggioDiRecupero(chiaveDiRete: string, username: string): string {
  return `ESTIA-recupero-v1\n${chiaveDiRete}\n${username.trim().toLowerCase()}`;
}

/** Quanto aspetta un accesso con la password prima di scadere. */
export const ACCESSO_DURATA_MS = 10 * 60 * 1000;

/** Il numero da mostrare su un dispositivo già dentro che aspetta il sì per le chat. */
export interface AttesaDelSiView {
  numero: number;
  scadeIl: string;
  /** I nomi dei dispositivi che possono toccarlo. Vuoto: non ce n'è. */
  dispositivi: string[];
  /** Se l'account ha un codice di recupero. */
  recupero: boolean;
}

export const attesaDelSiViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["numero", "scadeIl", "dispositivi", "recupero"],
  properties: {
    numero: { type: "integer" },
    scadeIl: { type: "string" },
    dispositivi: { type: "array", items: { type: "string" } },
    recupero: { type: "boolean" },
  },
} as const;

/** Un accesso che aspetta la conferma, visto da un dispositivo già approvato. */
export interface AccessoInAttesaView {
  id: string;
  etichetta: string;
  creatoIl: string;
  scadeIl: string;
  /** Tre numeri: uno è quello che mostra il dispositivo nuovo. */
  scelte: number[];
}

export const accessoInAttesaViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["id", "etichetta", "creatoIl", "scadeIl", "scelte"],
  properties: {
    id: { type: "string" },
    etichetta: { type: "string" },
    creatoIl: { type: "string" },
    scadeIl: { type: "string" },
    scelte: { type: "array", items: { type: "integer" } },
  },
} as const;

/** Lo stesso, per chi amministra: senza numeri, con di chi è l'account. */
export interface AccessoDaRiaprireView {
  id: string;
  username: string;
  displayName: string;
  etichetta: string;
  creatoIl: string;
  /** Assente per un'app già dentro che aspetta il sì: quella non scade. */
  scadeIl?: string;
}

export const accessoDaRiaprireViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["id", "username", "displayName", "etichetta", "creatoIl"],
  properties: {
    id: { type: "string" },
    username: { type: "string" },
    displayName: { type: "string" },
    etichetta: { type: "string" },
    creatoIl: { type: "string" },
    scadeIl: { type: "string" },
  },
} as const;

/** Se l'account ha una chiave di recupero, senza mai dire quale. */
export interface ChiaveDiRecuperoView {
  impostata: boolean;
  creataIl?: string;
}

export const chiaveDiRecuperoViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["impostata"],
  properties: { impostata: { type: "boolean" }, creataIl: { type: "string" } },
} as const;

/** Il QR della Casa senza nessun codice: dice soltanto dove bussare (ADR 0054). */
export interface QrDellaCasa {
  casa: string;
  ticket?: string;
}

export function formattaQrDellaCasa(qr: QrDellaCasa): string {
  const parametri = new URLSearchParams({ casa: qr.casa });

  if (qr.ticket !== undefined) {
    parametri.set("ticket", qr.ticket);
  }

  return `estia://casa?${parametri.toString()}`;
}

/**
 * La Casa da un QR di ESTIA qualunque: quello della Casa, ma anche un invito o
 * un ingresso, che la portano tutti e due. `undefined` per il resto.
 */
export function leggiQrDellaCasa(testo: string): QrDellaCasa | undefined {
  const prefisso = ["estia://casa?", "estia://invito?", "estia://ingresso?"].find((p) =>
    testo.startsWith(p),
  );

  if (prefisso === undefined) {
    return undefined;
  }

  const parametri = new URLSearchParams(testo.slice(prefisso.length));
  const casa = parametri.get("casa");
  const ticket = parametri.get("ticket");

  if (casa === null || casa === "") {
    return undefined;
  }

  return ticket === null || ticket === "" ? { casa } : { casa, ticket };
}

export interface QrDellaCasaView {
  casa: string;
  ticket?: string;
  qr: string;
}

export const qrDellaCasaViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["casa", "qr"],
  properties: { casa: { type: "string" }, ticket: { type: "string" }, qr: { type: "string" } },
} as const;

export interface IngressoEmessoView {
  codice: string;
  casa: string;
  ticket?: string;
  /** Il testo da mettere nel QR, già formattato. */
  qr: string;
  scadeIl: string;
}

export const ingressoEmessoViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["codice", "casa", "qr", "scadeIl"],
  properties: {
    codice: { type: "string" },
    casa: { type: "string" },
    ticket: { type: "string" },
    qr: { type: "string" },
    scadeIl: { type: "string" },
  },
} as const;

/**
 * I relay della comunità che una Casa ha adottato (ADR 0045 §2-3).
 *
 * Solo per chi amministra. Nessun elenco di chi parla con chi: il relay lo
 * vede, questa vista no (§5).
 */
export interface CommunityRelayView {
  /** Forma canonica, `https://host[:porta]/`. */
  url: string;
  /** Chi lo gestisce, come l'ha scritto chi l'ha adottato. */
  gestore: string;
  adottatoIl: string;
  /** All'ultimo controllo; assente finché non è stato controllato. */
  risponde?: boolean;
  controllatoIl?: string;
}

export interface CommunityRelaySuggestion {
  url: string;
  gestore: string;
  /** Il nome che la Casa amica dà a sé stessa: dichiarato, mai verificato. */
  casa: string;
}

export interface CommunityRelaysView {
  /** False quando la rete non è su «internet»: lì non si usano relay. */
  attivi: boolean;
  relays: CommunityRelayView[];
  /**
   * I relay che le Case collegate dicono di usare, e che questa non ha ancora
   * adottato (ADR 0045 §3). Si adottano con un gesto, mai da soli.
   */
  suggeriti: CommunityRelaySuggestion[];
  /**
   * La porta aperta (ADR 0045 §6, livello 2). La guida per aprire una porta
   * UDP si offre solo con `viaRelay`, e dice la porta se `ESTIA_UDP_PORT` c'è.
   */
  portaAperta: {
    viaRelay: boolean;
    porta?: number;
    inUso?: boolean;
    rifiutata?: string;
  };
  /** Il relay attraverso cui la Casa si fa trovare adesso, se c'è. */
  inUso?: string;
  /** True quando nessun adottato risponde e la Casa sta usando n0. */
  ripiegoSuN0: boolean;
  massimo: number;
}

const communityRelaySchema = {
  type: "object",
  additionalProperties: false,
  required: ["url", "gestore", "adottatoIl"],
  properties: {
    url: { type: "string" },
    gestore: { type: "string" },
    adottatoIl: { type: "string" },
    risponde: { type: "boolean" },
    controllatoIl: { type: "string" },
  },
} as const;

export const communityRelaysViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["attivi", "relays", "suggeriti", "portaAperta", "ripiegoSuN0", "massimo"],
  properties: {
    attivi: { type: "boolean" },
    relays: { type: "array", items: communityRelaySchema },
    suggeriti: {
      type: "array",
      items: {
        type: "object",
        additionalProperties: false,
        required: ["url", "gestore", "casa"],
        properties: {
          url: { type: "string" },
          gestore: { type: "string" },
          casa: { type: "string" },
        },
      },
    },
    portaAperta: {
      type: "object",
      additionalProperties: false,
      required: ["viaRelay"],
      properties: {
        viaRelay: { type: "boolean" },
        porta: { type: "integer", minimum: 1, maximum: 65535 },
        inUso: { type: "boolean" },
        rifiutata: { type: "string" },
      },
    },
    inUso: { type: "string" },
    ripiegoSuN0: { type: "boolean" },
    massimo: { type: "integer", minimum: 1 },
  },
} as const;

export interface AdoptCommunityRelay {
  url: string;
  gestore: string;
}

export const adoptCommunityRelaySchema = {
  type: "object",
  additionalProperties: false,
  required: ["url", "gestore"],
  properties: {
    url: { type: "string", minLength: 1, maxLength: 512 },
    gestore: { type: "string", maxLength: 120 },
  },
} as const;

export interface RemoveCommunityRelay {
  url: string;
}

export const removeCommunityRelaySchema = {
  type: "object",
  additionalProperties: false,
  required: ["url"],
  properties: { url: { type: "string", minLength: 1, maxLength: 512 } },
} as const;

/**
 * La sveglia del telefono ([ADR 0048]): dove la Casa manda un «svegliati»
 * vuoto quando arriva qualcosa. Una per dispositivo, legata alla sua sessione.
 */
export const TIPI_SVEGLIA = ["unifiedpush", "apns", "fcm"] as const;

export type TipoSveglia = (typeof TIPI_SVEGLIA)[number];

export interface SvegliaRequest {
  tipo: TipoSveglia;
  /** L'URL del distributore UnifiedPush, o il token di APNs / FCM. */
  destinazione: string;
}

export const svegliaRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["tipo", "destinazione"],
  properties: {
    tipo: { type: "string", enum: TIPI_SVEGLIA },
    destinazione: { type: "string", minLength: 1, maxLength: 4096 },
  },
} as const;

export interface StatoSvegliaView {
  /** Se la Casa sveglia i telefoni: lo decide chi amministra, ed è spento all'inizio. */
  attiva: boolean;
  /** Se la Casa sa dov'è `estia-sveglia`: senza, APNs e FCM non partono. */
  inoltro: boolean;
  /** La sveglia di questo dispositivo, se ne ha una. */
  mia?: { tipo: TipoSveglia };
}

export const statoSvegliaViewSchema = {
  type: "object",
  additionalProperties: false,
  required: ["attiva", "inoltro"],
  properties: {
    attiva: { type: "boolean" },
    inoltro: { type: "boolean" },
    mia: {
      type: "object",
      additionalProperties: false,
      required: ["tipo"],
      properties: { tipo: { type: "string", enum: TIPI_SVEGLIA } },
    },
  },
} as const;

export interface AttivaSvegliaRequest {
  attiva: boolean;
}

export const attivaSvegliaRequestSchema = {
  type: "object",
  additionalProperties: false,
  required: ["attiva"],
  properties: { attiva: { type: "boolean" } },
} as const;
export * from "./qr.js";
