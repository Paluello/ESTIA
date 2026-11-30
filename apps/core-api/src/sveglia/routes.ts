import {
  attivaSvegliaRequestSchema,
  errorResponseSchema,
  statoSvegliaViewSchema,
  svegliaRequestSchema,
  type AttivaSvegliaRequest,
  type StatoSvegliaView,
  type SvegliaRequest,
} from "@estia/contracts";
import type { FastifyInstance } from "fastify";

import { requireAuth, requireRole } from "../identity/auth.js";
import type { IdentityService } from "../identity/service.js";
import type { Svegliatore } from "./service.js";

/** La sveglia di questo dispositivo, e l'interruttore di chi amministra (ADR 0048). */
export function registerSvegliaRoutes(
  app: FastifyInstance,
  services: { identity: IdentityService; sveglia: Svegliatore },
): void {
  const asMember = requireAuth(services.identity);

  app.get<{ Reply: StatoSvegliaView }>(
    "/api/v1/dispositivi/sveglia",
    {
      preHandler: asMember,
      schema: { response: { 200: statoSvegliaViewSchema }, tags: ["dispositivi"] },
    },
    (request) => services.sveglia.stato(request.caller!.sessionId),
  );

  app.put<{ Body: SvegliaRequest }>(
    "/api/v1/dispositivi/sveglia",
    {
      preHandler: asMember,
      config: { rateLimit: { max: 20, timeWindow: "1 minute" } },
      schema: {
        body: svegliaRequestSchema,
        response: { 400: errorResponseSchema, 409: errorResponseSchema },
        tags: ["dispositivi"],
      },
    },
    async (request, reply) => {
      const caller = request.caller!;
      services.sveglia.registra(
        { sessionId: caller.sessionId, userId: caller.user.id },
        request.body.tipo,
        request.body.destinazione,
      );
      return reply.status(204).send();
    },
  );

  app.delete(
    "/api/v1/dispositivi/sveglia",
    { preHandler: asMember, schema: { tags: ["dispositivi"] } },
    async (request, reply) => {
      services.sveglia.togli(request.caller!.sessionId);
      return reply.status(204).send();
    },
  );

  app.put<{ Body: AttivaSvegliaRequest; Reply: StatoSvegliaView }>(
    "/api/v1/admin/sveglia",
    {
      preHandler: [asMember, requireRole("instance_admin")],
      schema: {
        body: attivaSvegliaRequestSchema,
        response: { 200: statoSvegliaViewSchema },
        tags: ["admin"],
      },
    },
    (request) => {
      services.sveglia.impostaAttiva(request.body.attiva);
      return services.sveglia.stato(request.caller!.sessionId);
    },
  );
}
