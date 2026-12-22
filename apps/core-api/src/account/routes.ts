import {
  accountDeletionResultSchema,
  accountListSchema,
  cambiaPasswordRequestSchema,
  deleteAccountRequestSchema,
  deleteOwnAccountRequestSchema,
  errorResponseSchema,
  passwordProvvisoriaViewSchema,
  statoPasswordViewSchema,
  type AccountDeletionResult,
  type AccountView,
  type CambiaPasswordRequest,
  type DeleteAccountRequest,
  type DeleteOwnAccountRequest,
  type NomeFermoView,
  type PasswordProvvisoriaView,
  type StatoPasswordView,
} from "@estia/contracts";
import type { FastifyInstance } from "fastify";

import { DomainError } from "../errors.js";
import { requireAuth, requireRole } from "../identity/auth.js";
import type { IdentityService } from "../identity/service.js";
import type { PasswordService } from "./password.js";
import type { AccountService } from "./service.js";

/**
 * Le rotte per eliminare un account (ADR 0056). Sono POST e non DELETE con un
 * corpo, perché non tutti i client del telefono sanno mandare un corpo con
 * DELETE, e qui il corpo serve: la password, o il nome scritto per conferma.
 */
export function registerAccountRoutes(
  app: FastifyInstance,
  services: { account: AccountService; identity: IdentityService; password: PasswordService },
): void {
  const authenticated = requireAuth(services.identity);
  const asAdmin = [authenticated, requireRole("instance_admin")];

  app.post<{ Body: DeleteOwnAccountRequest; Reply: AccountDeletionResult }>(
    "/api/v1/account/elimina",
    {
      config: {
        // Chiede una password: lo stesso freno del login.
        rateLimit: { max: 10, timeWindow: "1 minute" },
      },
      preHandler: authenticated,
      schema: {
        body: deleteOwnAccountRequestSchema,
        response: {
          200: accountDeletionResultSchema,
          403: errorResponseSchema,
          409: errorResponseSchema,
        },
        tags: ["identity"],
      },
    },
    async (request) => {
      const io = request.caller!.user.id;

      if (!(await services.identity.confirmPassword(io, request.body.password))) {
        throw new DomainError("password_sbagliata", 403);
      }

      return services.account.elimina(io, io);
    },
  );

  /** Se la password è provvisoria, e se per cambiarla serve quella attuale (ADR 0058). */
  app.get<{ Reply: StatoPasswordView }>(
    "/api/v1/account/password",
    {
      preHandler: authenticated,
      schema: { response: { 200: statoPasswordViewSchema }, tags: ["identity"] },
    },
    async (request) => services.password.stato(request.caller!.user, request.caller!.sessionId),
  );

  app.post<{ Body: CambiaPasswordRequest }>(
    "/api/v1/account/password",
    {
      config: { rateLimit: { max: 10, timeWindow: "1 minute" } },
      preHandler: authenticated,
      schema: {
        body: cambiaPasswordRequestSchema,
        response: { 403: errorResponseSchema },
        tags: ["identity"],
      },
    },
    async (request) =>
      services.password.cambia(request.caller!.user, request.caller!.sessionId, request.body),
  );

  app.post<{ Params: { id: string }; Reply: PasswordProvvisoriaView }>(
    "/api/v1/admin/accounts/:id/password",
    {
      preHandler: asAdmin,
      schema: {
        params: {
          type: "object",
          required: ["id"],
          properties: { id: { type: "string", maxLength: 64 } },
        },
        response: {
          200: passwordProvvisoriaViewSchema,
          404: errorResponseSchema,
          409: errorResponseSchema,
        },
        tags: ["admin"],
      },
    },
    async (request) => services.password.provvisoria(request.params.id, request.caller!.user.id),
  );

  app.get<{ Reply: { accounts: AccountView[]; nomiFermi: NomeFermoView[] } }>(
    "/api/v1/admin/accounts",
    {
      preHandler: asAdmin,
      schema: { response: { 200: accountListSchema }, tags: ["admin"] },
    },
    async () => ({ accounts: services.account.elenca(), nomiFermi: services.account.nomiFermi() }),
  );

  app.post<{ Params: { username: string } }>(
    "/api/v1/admin/accounts/nomi/:username/libera",
    {
      preHandler: asAdmin,
      schema: {
        params: {
          type: "object",
          required: ["username"],
          properties: { username: { type: "string", maxLength: 64 } },
        },
        response: { 404: errorResponseSchema },
        tags: ["admin"],
      },
    },
    async (request, reply) => {
      services.account.liberaNome(request.params.username, request.caller!.user.id);
      return reply.status(204).send();
    },
  );

  app.post<{ Params: { id: string }; Body: DeleteAccountRequest; Reply: AccountDeletionResult }>(
    "/api/v1/admin/accounts/:id/elimina",
    {
      preHandler: asAdmin,
      schema: {
        params: {
          type: "object",
          required: ["id"],
          properties: { id: { type: "string", maxLength: 64 } },
        },
        body: deleteAccountRequestSchema,
        response: {
          200: accountDeletionResultSchema,
          400: errorResponseSchema,
          404: errorResponseSchema,
          409: errorResponseSchema,
        },
        tags: ["admin"],
      },
    },
    async (request) => {
      const chi = services.identity.descrivi(request.params.id);

      if (chi === undefined) {
        throw new DomainError("user_not_found", 404);
      }

      if (chi.username !== request.body.username.trim().toLowerCase()) {
        throw new DomainError("nome_diverso", 400);
      }

      return services.account.elimina(request.params.id, request.caller!.user.id);
    },
  );
}
