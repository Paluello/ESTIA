import {
  avatarRequestSchema,
  errorResponseSchema,
  type AvatarRequest,
  mediaViewSchema,
  type ErrorResponse,
  type MediaView,
} from "@estia/contracts";
import type { FastifyInstance } from "fastify";

import { requireAuth } from "../identity/auth.js";
import type { IdentityService } from "../identity/service.js";
import { DomainError } from "../errors.js";
import type { MediaService } from "./service.js";

const idParamSchema = {
  type: "object",
  required: ["id"],
  properties: { id: { type: "string" } },
} as const;

/**
 * An image is uploaded as the body of one request, with no multipart wrapper:
 * one file per request, read as bytes, with Fastify enforcing the size limit
 * before the handler sees anything. What the header claims the type is has no
 * effect — the format is read from the content (ADR 0011).
 */
const ACCEPTED_UPLOAD_TYPES = ["application/octet-stream", "image/jpeg", "image/png", "image/webp"];

export function registerMediaRoutes(
  app: FastifyInstance,
  services: { media: MediaService; identity: IdentityService },
  limits: { maxBytes: number },
): void {
  const asMember = requireAuth(services.identity);

  for (const contentType of ACCEPTED_UPLOAD_TYPES) {
    app.addContentTypeParser(
      contentType,
      { bodyLimit: limits.maxBytes, parseAs: "buffer" },
      (_request, body, done) => {
        done(null, body);
      },
    );
  }

  app.post<{ Reply: MediaView | ErrorResponse }>(
    "/api/v1/media",
    {
      preHandler: asMember,
      config: { rateLimit: { max: 60, timeWindow: "1 minute" } },
      schema: {
        response: {
          201: mediaViewSchema,
          400: errorResponseSchema,
          413: errorResponseSchema,
          415: errorResponseSchema,
        },
        tags: ["media"],
      },
    },
    async (request, reply) => {
      const body: unknown = request.body;

      if (!Buffer.isBuffer(body) || body.byteLength === 0) {
        throw new DomainError("empty_upload", 400);
      }

      return reply.status(201).send(await services.media.upload(request.caller!.user, body));
    },
  );

  /**
   * La foto del profilo (ADR 0055): un'immagine già caricata con la rotta qui
   * sopra, che diventa la faccia di chi l'ha caricata. Si legge come ogni altra
   * immagine, sotto la sessione.
   */
  app.put<{ Body: AvatarRequest; Reply: { avatarId: string } | ErrorResponse }>(
    "/api/v1/profile/avatar",
    {
      preHandler: asMember,
      config: { rateLimit: { max: 20, timeWindow: "1 minute" } },
      schema: {
        body: avatarRequestSchema,
        response: {
          200: {
            type: "object",
            additionalProperties: false,
            required: ["avatarId"],
            properties: { avatarId: { type: "string" } },
          },
          404: errorResponseSchema,
          409: errorResponseSchema,
        },
        tags: ["media", "profile"],
      },
    },
    async (request) => ({
      avatarId: await services.media.setAvatar(request.caller!.user, request.body.mediaId),
    }),
  );

  app.delete(
    "/api/v1/profile/avatar",
    {
      preHandler: asMember,
      config: { rateLimit: { max: 20, timeWindow: "1 minute" } },
      schema: { tags: ["media", "profile"] },
    },
    async (request, reply) => {
      await services.media.clearAvatar(request.caller!.user);
      return reply.status(204).send();
    },
  );

  // Reading an image needs a live session like every other feed route: knowing
  // an identifier is not a credential (ADR 0012).
  for (const [suffix, variant] of [
    ["", "original"],
    ["/thumb", "thumbnail"],
  ] as const) {
    app.get<{ Params: { id: string } }>(
      `/api/v1/media/:id${suffix}`,
      {
        preHandler: asMember,
        schema: {
          params: idParamSchema,
          response: { 404: errorResponseSchema, 410: errorResponseSchema },
          tags: ["media"],
        },
      },
      async (request, reply) => {
        const media = await services.media.read(request.params.id, variant);

        return (
          reply
            // Not in the browser's disk cache: it outlives the session, and
            // whoever uses that browser next could read a known path with no
            // session at all (ADR 0012). The client keeps its own blob cache
            // for as long as the session lasts (revisione interna, 2026-11-27).
            .header("cache-control", "private, no-store")
            .header("content-length", media.byteSize)
            // The bytes are shown, never interpreted: no sniffing, no scripts,
            // nothing that could turn a stored file into an executed one.
            .header("content-security-policy", "default-src 'none'; sandbox")
            .header("content-type", media.mediaType)
            .header("x-content-type-options", "nosniff")
            .send(Buffer.from(media.bytes))
        );
      },
    );
  }
}
