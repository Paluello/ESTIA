import {
  cambiaRuoloRequestSchema,
  traslocaGruppoRequestSchema,
  conversazioneViewSchema,
  creaGruppoRequestSchema,
  membroGruppoInputSchema,
  type CambiaRuoloRequest,
  type TraslocaGruppoRequest,
  type CreaGruppoRequest,
  type MembroGruppoInput,
  archivioPageSchema,
  cronologiaPageSchema,
  createConversazioneRequestSchema,
  depositaArchivioRequestSchema,
  depositaHandshakeRequestSchema,
  groupInfoViewSchema,
  handshakePageSchema,
  mazzoArchivioViewSchema,
  saveGroupInfoRequestSchema,
  segnaConversazioneLettaRequestSchema,
  type ConversazioneView,
  type CreateConversazioneRequest,
  saveMazzoArchivioRequestSchema,
  type ArchivioPage,
  type CronologiaPage,
  type DepositaArchivioRequest,
  type DepositaHandshakeRequest,
  type GroupInfoView,
  type HandshakePage,
  type MazzoArchivioView,
  type SaveGroupInfoRequest,
  type SaveMazzoArchivioRequest,
  type SegnaConversazioneLettaRequest,
} from "@estia/contracts";
import type { FastifyInstance } from "fastify";

import { requireAuth } from "../identity/auth.js";
import type { IdentityService } from "../identity/service.js";
import type { MessaggiService } from "./service.js";

/**
 * Il tetto dell'attesa lunga, in secondi: sotto i 60 dell'app e i 120 del filo
 * dei dispositivi, e sotto i tempi a cui un proxy davanti al web chiude.
 */
export const ATTESA_NOVITA_MAX_S = 25;

export function registerMessaggiRoutes(
  app: FastifyInstance,
  services: { messaggi: MessaggiService; identity: IdentityService },
): void {
  const asMember = requireAuth(services.identity);

  /** Elenco delle conversazioni del membro chiamante. */
  app.get<{
    Reply: { conversazioni: ConversazioneView[] };
  }>(
    "/api/v1/conversazioni",
    {
      preHandler: asMember,
      schema: {
        response: {
          200: {
            type: "object",
            required: ["conversazioni"],
            properties: {
              conversazioni: { type: "array", items: conversazioneViewSchema },
            },
          },
        },
      },
    },
    async (request) => {
      const caller = request.caller!;
      const conversazioni = services.messaggi.listConversazioni(caller.user.id);
      return { conversazioni };
    },
  );

  /**
   * L'attesa lunga delle novità: risponde appena cambia qualcosa in una
   * conversazione di chi chiede (una voce, un segnaposto da un'altra casa, un
   * handshake, una lettura, chi c'è), o dopo `attesa` secondi con niente. Dice
   * soltanto quali conversazioni: il contenuto si legge con le rotte di sempre.
   * Senza `dopo`, o con un cursore di prima di un riavvio, risponde subito con
   * `tutte`.
   */
  app.get<{
    Querystring: { dopo?: string; attesa?: number };
    Reply: { cursore: string; conversazioni: string[]; tutte: boolean };
  }>(
    "/api/v1/conversazioni/novita",
    {
      preHandler: asMember,
      schema: {
        querystring: {
          type: "object",
          additionalProperties: false,
          properties: {
            dopo: { type: "string", maxLength: 64 },
            attesa: { type: "integer", minimum: 0, maximum: ATTESA_NOVITA_MAX_S },
          },
        },
        response: {
          200: {
            type: "object",
            required: ["cursore", "conversazioni", "tutte"],
            properties: {
              cursore: { type: "string" },
              conversazioni: { type: "array", items: { type: "string" } },
              tutte: { type: "boolean" },
            },
          },
        },
      },
    },
    async (request) =>
      services.messaggi.novita(
        request.caller!.user.id,
        request.query.dopo,
        (request.query.attesa ?? ATTESA_NOVITA_MAX_S) * 1000,
      ),
  );

  /** Crea o recupera una conversazione 1:1. */
  app.post<{
    Body: CreateConversazioneRequest;
    Reply: { conversazione: ConversazioneView };
  }>(
    "/api/v1/conversazioni",
    {
      preHandler: asMember,
      schema: {
        body: createConversazioneRequestSchema,
        response: {
          200: {
            type: "object",
            required: ["conversazione"],
            properties: {
              conversazione: conversazioneViewSchema,
            },
          },
        },
      },
    },
    async (request) => services.messaggi.getOrCreateDirect(request.caller!.user.id, request.body),
  );

  /** Dettaglio singola conversazione. */
  app.get<{
    Params: { id: string };
    Reply: { conversazione: ConversazioneView };
  }>(
    "/api/v1/conversazioni/:id",
    {
      preHandler: asMember,
      schema: {
        params: {
          type: "object",
          required: ["id"],
          properties: { id: { type: "string" } },
        },
        response: {
          200: {
            type: "object",
            required: ["conversazione"],
            properties: {
              conversazione: conversazioneViewSchema,
            },
          },
        },
      },
    },
    async (request) => {
      const caller = request.caller!;
      const conversazione = await services.messaggi.getConversazione(
        caller.user.id,
        request.params.id,
      );
      return { conversazione };
    },
  );

  /* ---------- i gruppi (M8) ---------- */

  const unaConversazione = {
    200: {
      type: "object",
      required: ["conversazione"],
      properties: { conversazione: conversazioneViewSchema },
    },
  } as const;

  const conMembro = {
    type: "object",
    required: ["id", "membro"],
    properties: { id: { type: "string" }, membro: { type: "string", minLength: 1 } },
  } as const;

  /**
   * Crea un gruppo: un nome, e almeno altre due persone — di questa casa o di
   * altre. Chi crea è il creatore, e la sua casa è quella che ordina.
   */
  app.post<{ Body: CreaGruppoRequest; Reply: { conversazione: ConversazioneView } }>(
    "/api/v1/gruppi",
    { preHandler: asMember, schema: { body: creaGruppoRequestSchema, response: unaConversazione } },
    async (request) => services.messaggi.creaGruppo(request.caller!.user.id, request.body),
  );

  /** Fa entrare qualcuno: il creatore e gli amministratori. */
  app.post<{
    Params: { id: string };
    Body: MembroGruppoInput;
    Reply: { conversazione: ConversazioneView };
  }>(
    "/api/v1/conversazioni/:id/membri",
    {
      preHandler: asMember,
      schema: {
        params: { type: "object", required: ["id"], properties: { id: { type: "string" } } },
        body: membroGruppoInputSchema,
        response: unaConversazione,
      },
    },
    async (request) =>
      services.messaggi.aggiungiMembro(request.caller!.user.id, request.params.id, request.body),
  );

  /**
   * Toglie qualcuno: il creatore e gli amministratori. `:membro` è l'id con
   * cui la conversazione lo nomina, come arriva in `membri`.
   */
  app.delete<{
    Params: { id: string; membro: string };
    Reply: { conversazione: ConversazioneView };
  }>(
    "/api/v1/conversazioni/:id/membri/:membro",
    { preHandler: asMember, schema: { params: conMembro, response: unaConversazione } },
    async (request) =>
      services.messaggi.togliMembro(
        request.caller!.user.id,
        request.params.id,
        request.params.membro,
      ),
  );

  /** Nomina un amministratore, o gli toglie l'incarico: il creatore. */
  app.put<{
    Params: { id: string; membro: string };
    Body: CambiaRuoloRequest;
    Reply: { conversazione: ConversazioneView };
  }>(
    "/api/v1/conversazioni/:id/membri/:membro/ruolo",
    {
      preHandler: asMember,
      schema: { params: conMembro, body: cambiaRuoloRequestSchema, response: unaConversazione },
    },
    async (request) =>
      services.messaggi.cambiaRuolo(
        request.caller!.user.id,
        request.params.id,
        request.params.membro,
        request.body.ruolo,
      ),
  );

  /**
   * Il trasloco (ADR 0042 §3): la casa che ordina il gruppo è persa, e chi
   * chiama ne crea da questa casa il successore dichiarato. Risponde con il
   * successore; il gruppo di prima resta, congelato.
   */
  app.post<{
    Params: { id: string };
    Body: TraslocaGruppoRequest;
    Reply: { conversazione: ConversazioneView };
  }>(
    "/api/v1/conversazioni/:id/trasloco",
    {
      preHandler: asMember,
      schema: {
        params: { type: "object", required: ["id"], properties: { id: { type: "string" } } },
        body: traslocaGruppoRequestSchema,
        response: unaConversazione,
      },
    },
    async (request) =>
      services.messaggi.trasloca(request.caller!.user.id, request.params.id, request.body),
  );

  /** Uscire da un gruppo: è un'operazione di chi esce, e non chiede permesso. */
  app.post<{ Params: { id: string } }>(
    "/api/v1/conversazioni/:id/uscita",
    {
      preHandler: asMember,
      schema: {
        params: { type: "object", required: ["id"], properties: { id: { type: "string" } } },
      },
    },
    async (request, reply) => {
      await services.messaggi.esci(request.caller!.user.id, request.params.id);
      return reply.status(204).send();
    },
  );

  /** Segna la conversazione come letta fino a un certo timestamp. */
  app.post<{
    Params: { id: string };
    Body: SegnaConversazioneLettaRequest;
    Reply: { ok: true };
  }>(
    "/api/v1/conversazioni/:id/visto",
    {
      preHandler: asMember,
      schema: {
        params: {
          type: "object",
          required: ["id"],
          properties: { id: { type: "string" } },
        },
        body: segnaConversazioneLettaRequestSchema,
        response: {
          200: {
            type: "object",
            required: ["ok"],
            properties: { ok: { type: "boolean", const: true } },
          },
        },
      },
    },
    async (request) => {
      const caller = request.caller!;
      services.messaggi.markRead(caller.user.id, request.params.id, request.body.finoA);
      return { ok: true };
    },
  );

  /** Elimina l'intera conversazione e tutti i relativi messaggi. */
  /**
   * Il punto da cui si rientra ([ADR 0038](../../../../docs/adr/0038-mls-si-adotta-e-si-comincia-dal-web.md)).
   *
   * Chi chiede non e' ancora nel gruppo MLS: e' esattamente chi ha perso il
   * telefono e sta tornando. Il diritto viene dall'essere membro della
   * conversazione, non dall'essere gia' nell'albero.
   */
  app.get<{
    Params: { id: string };
    Reply: GroupInfoView;
  }>(
    "/api/v1/conversazioni/:id/group-info",
    {
      preHandler: asMember,
      schema: {
        params: {
          type: "object",
          required: ["id"],
          properties: { id: { type: "string" } },
        },
        response: { 200: groupInfoViewSchema },
      },
    },
    async (request) => {
      const caller = request.caller!;
      return services.messaggi.getGroupInfo(caller.user.id, request.params.id);
    },
  );

  /**
   * Deposita il `GroupInfo` dell'epoch corrente, dopo un commit. Per l'istanza
   * il blob e' opaco: l'unica cosa che controlla e' che l'epoch non torni
   * indietro.
   */
  app.put<{
    Params: { id: string };
    Body: SaveGroupInfoRequest;
    Reply: GroupInfoView;
  }>(
    "/api/v1/conversazioni/:id/group-info",
    {
      preHandler: asMember,
      schema: {
        params: {
          type: "object",
          required: ["id"],
          properties: { id: { type: "string" } },
        },
        body: saveGroupInfoRequestSchema,
        response: { 200: groupInfoViewSchema },
      },
    },
    async (request) => {
      const caller = request.caller!;
      return services.messaggi.saveGroupInfo(caller.user.id, request.params.id, request.body);
    },
  );

  /**
   * Il mazzo delle chiavi d'archivio ([ADR 0037](../../../../docs/adr/0037-la-cronologia-e-un-archivio-non-una-chiave.md)).
   * L'istanza lo conserva avvolto e non sa aprirlo.
   */
  app.get<{ Params: { id: string }; Reply: MazzoArchivioView }>(
    "/api/v1/conversazioni/:id/archivio/chiavi",
    {
      preHandler: asMember,
      schema: {
        params: { type: "object", required: ["id"], properties: { id: { type: "string" } } },
        response: { 200: mazzoArchivioViewSchema },
      },
    },
    async (request) =>
      services.messaggi.getMazzoArchivio(request.caller!.user.id, request.params.id),
  );

  app.put<{ Params: { id: string }; Body: SaveMazzoArchivioRequest; Reply: MazzoArchivioView }>(
    "/api/v1/conversazioni/:id/archivio/chiavi",
    {
      preHandler: asMember,
      schema: {
        params: { type: "object", required: ["id"], properties: { id: { type: "string" } } },
        body: saveMazzoArchivioRequestSchema,
        response: { 200: mazzoArchivioViewSchema },
      },
    },
    async (request) =>
      services.messaggi.saveMazzoArchivio(request.caller!.user.id, request.params.id, request.body),
  );

  /** La cronologia ricifrata, dalla voce piu' vecchia. */
  app.get<{
    Params: { id: string };
    Querystring: { limit?: number; dopo?: string };
    Reply: ArchivioPage;
  }>(
    "/api/v1/conversazioni/:id/archivio",
    {
      preHandler: asMember,
      schema: {
        params: { type: "object", required: ["id"], properties: { id: { type: "string" } } },
        querystring: {
          type: "object",
          properties: {
            limit: { type: "integer", minimum: 1, maximum: 200 },
            dopo: { type: "string" },
          },
        },
        response: { 200: archivioPageSchema },
      },
    },
    async (request) =>
      services.messaggi.listArchivio(request.caller!.user.id, request.params.id, {
        ...(request.query.limit !== undefined ? { limit: request.query.limit } : {}),
        ...(request.query.dopo !== undefined ? { dopo: request.query.dopo } : {}),
      }),
  );

  /**
   * La cronologia ricomposta dalle custodie (ADR 0043 §2), dalla pagina più
   * recente. Il contenuto che viene da altre case attraversa questa risposta e
   * non viene scritto da nessuna parte.
   */
  app.get<{
    Params: { id: string };
    Querystring: { limite?: number; prima?: string };
    Reply: CronologiaPage;
  }>(
    "/api/v1/conversazioni/:id/cronologia",
    {
      preHandler: asMember,
      schema: {
        params: { type: "object", required: ["id"], properties: { id: { type: "string" } } },
        querystring: {
          type: "object",
          properties: {
            limite: { type: "integer", minimum: 1, maximum: 200 },
            prima: { type: "string" },
          },
        },
        response: { 200: cronologiaPageSchema },
      },
    },
    async (request) =>
      services.messaggi.cronologia(request.caller!.user.id, request.params.id, {
        ...(request.query.limite !== undefined ? { limite: request.query.limite } : {}),
        ...(request.query.prima !== undefined ? { prima: request.query.prima } : {}),
      }),
  );

  /**
   * Il ritiro (ADR 0043 §2): l'autore toglie la propria voce dalla propria casa.
   * Non ne resta un'altra copia su nessun server.
   */
  app.delete<{ Params: { id: string; voce: string } }>(
    "/api/v1/conversazioni/:id/archivio/:voce",
    {
      preHandler: asMember,
      schema: {
        params: {
          type: "object",
          required: ["id", "voce"],
          properties: { id: { type: "string" }, voce: { type: "string" } },
        },
      },
    },
    async (request, reply) => {
      services.messaggi.ritiraVoce(request.caller!.user.id, request.params.id, request.params.voce);
      return reply.status(204).send();
    },
  );

  /** Deposita voci. Ripetibile: la stessa voce due volte non duplica. */
  app.post<{
    Params: { id: string };
    Body: DepositaArchivioRequest;
    Reply: { scritte: number };
  }>(
    "/api/v1/conversazioni/:id/archivio",
    {
      preHandler: asMember,
      schema: {
        params: { type: "object", required: ["id"], properties: { id: { type: "string" } } },
        body: depositaArchivioRequestSchema,
        response: {
          200: {
            type: "object",
            required: ["scritte"],
            properties: { scritte: { type: "integer", minimum: 0 } },
          },
        },
      },
    },
    async (request) =>
      services.messaggi.depositaArchivio(
        request.caller!.user.id,
        request.params.id,
        request.body.voci,
      ),
  );

  /**
   * Il canale di handshake MLS ([ADR 0038](../../../../docs/adr/0038-mls-si-adotta-e-si-comincia-dal-web.md)).
   * Commit e Welcome: l'istanza li smista, non li legge.
   */
  app.get<{
    Params: { id: string };
    Querystring: { limit?: number; dopo?: string };
    Reply: HandshakePage;
  }>(
    "/api/v1/conversazioni/:id/handshake",
    {
      preHandler: asMember,
      schema: {
        params: { type: "object", required: ["id"], properties: { id: { type: "string" } } },
        querystring: {
          type: "object",
          properties: {
            limit: { type: "integer", minimum: 1, maximum: 200 },
            dopo: { type: "string" },
          },
        },
        response: { 200: handshakePageSchema },
      },
    },
    async (request) =>
      services.messaggi.listHandshake(request.caller!.user.id, request.params.id, {
        ...(request.query.limit !== undefined ? { limit: request.query.limit } : {}),
        ...(request.query.dopo !== undefined ? { dopo: request.query.dopo } : {}),
      }),
  );

  app.post<{
    Params: { id: string };
    Body: DepositaHandshakeRequest;
    Reply: { id: string };
  }>(
    "/api/v1/conversazioni/:id/handshake",
    {
      preHandler: asMember,
      schema: {
        params: { type: "object", required: ["id"], properties: { id: { type: "string" } } },
        body: depositaHandshakeRequestSchema,
        response: {
          200: {
            type: "object",
            required: ["id"],
            properties: { id: { type: "string" } },
          },
        },
      },
    },
    async (request) =>
      services.messaggi.depositaHandshake(request.caller!.user.id, request.params.id, request.body),
  );

  app.delete<{
    Params: { id: string };
    Reply: { ok: true };
  }>(
    "/api/v1/conversazioni/:id",
    {
      preHandler: asMember,
      schema: {
        params: {
          type: "object",
          required: ["id"],
          properties: { id: { type: "string" } },
        },
        response: {
          200: {
            type: "object",
            required: ["ok"],
            properties: { ok: { type: "boolean", const: true } },
          },
        },
      },
    },
    async (request) => {
      const caller = request.caller!;
      services.messaggi.deleteConversazione(caller.user.id, request.params.id);
      return { ok: true };
    },
  );
}
