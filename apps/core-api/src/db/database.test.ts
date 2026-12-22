import { chmodSync, existsSync, mkdirSync, statSync } from "node:fs";
import path from "node:path";

import { withTempDataDir } from "@estia/testing";
import { describe, expect, it } from "vitest";

import { openDatabase, runMigrations } from "./database.js";

describe("instance database", () => {
  it("creates the schema from scratch and applies each migration once", async () => {
    await withTempDataDir(async (dataDir) => {
      const database = openDatabase(dataDir);

      try {
        const applied = database
          .prepare("SELECT version, name FROM schema_migrations ORDER BY version")
          .all() as { name: string; version: number }[];

        expect(applied).toEqual([
          { name: "instance", version: 1 },
          { name: "accounts-and-sessions", version: 2 },
          { name: "recovery-codes", version: 3 },
          { name: "admission", version: 4 },
          { name: "feed", version: 5 },
          { name: "media", version: 6 },
          { name: "schema-upgrades", version: 7 },
          { name: "settings", version: 8 },
          { name: "remote-instances", version: 9 },
          { name: "profiles", version: 10 },
          { name: "follows", version: 11 },
          { name: "comment-actions", version: 12 },
          { name: "prova-della-coppia", version: 13 },
          { name: "ui-preferences", version: 14 },
          { name: "cuori-che-attraversano", version: 15 },
          { name: "attivita-per-lente", version: 16 },
          { name: "remote-comments", version: 17 },
          { name: "relax-comment-post-foreign-key", version: 18 },
          { name: "device-keys-and-packages", version: 19 },
          { name: "key-backups", version: 20 },
          { name: "conversazioni-e-messaggi-e2e", version: 21 },
          { name: "messaggi-in-uscita", version: 22 },
          { name: "messaggi-identita-remota", version: 23 },
          { name: "conversazione-group-info", version: 24 },
          { name: "archivio-conversazione", version: 25 },
          { name: "conversazione-handshake", version: 26 },
          { name: "dispositivi-approvati", version: 27 },
          { name: "archivio-autore-locale", version: 28 },
          { name: "conversazione-casa-che-ordina", version: 29 },
          { name: "segnaposti", version: 30 },
          { name: "ritirata-estia-e2e-v1", version: 31 },
          { name: "lingua-della-persona", version: 32 },
          { name: "segnalazioni", version: 33 },
          { name: "accesso-del-dispositivo", version: 34 },
          { name: "gruppi", version: 35 },
          { name: "trasloco", version: 36 },
          { name: "ingresso-con-invito", version: 37 },
          { name: "strette-di-mano", version: 38 },
          { name: "accesso-con-password", version: 39 },
          { name: "riaperture", version: 40 },
          { name: "foto_del_profilo", version: 41 },
          { name: "sveglie", version: 42 },
          { name: "account_eliminati", version: 43 },
          { name: "password_provvisorie", version: 44 },
        ]);

        // Re-running must be a no-op rather than an error.
        expect(runMigrations(database)).toEqual([]);
      } finally {
        database.close();
      }
    });
  });

  it("enforces foreign keys on the connection", async () => {
    await withTempDataDir(async (dataDir) => {
      const database = openDatabase(dataDir);

      try {
        const pragma = database.prepare("PRAGMA foreign_keys").get() as { foreign_keys: number };
        expect(pragma.foreign_keys).toBe(1);
      } finally {
        database.close();
      }
    });
  });

  it("allows at most one instance row", async () => {
    await withTempDataDir(async (dataDir) => {
      const database = openDatabase(dataDir);

      try {
        const insert = database.prepare(
          `INSERT INTO instance (id, name, description, public_key, created_at, singleton)
           VALUES (?, ?, '', ?, ?, 1)`,
        );

        insert.run("id-1", "Prima", "chiave", new Date().toISOString());

        expect(() => {
          insert.run("id-2", "Seconda", "chiave", new Date().toISOString());
        }).toThrow();
      } finally {
        database.close();
      }
    });
  });

  it("keeps the data files readable only by the owner", async () => {
    await withTempDataDir(async (dataDir) => {
      const database = openDatabase(dataDir);

      try {
        // Writes so that the WAL file exists and inherits the permissions.
        database
          .prepare(
            `INSERT INTO instance (id, name, description, public_key, created_at, singleton)
             VALUES (?, ?, '', ?, ?, 1)`,
          )
          .run("id-1", "Quartiere", "chiave", new Date().toISOString());

        expect(statSync(dataDir).mode & 0o777).toBe(0o700);

        for (const file of ["estia.db", "estia.db-wal", "estia.db-shm"]) {
          const filePath = path.join(dataDir, file);

          if (existsSync(filePath)) {
            expect({ file, mode: statSync(filePath).mode & 0o777 }).toEqual({ file, mode: 0o600 });
          }
        }
      } finally {
        database.close();
      }
    });
  });

  /**
   * The case the test above cannot see, because a temporary directory is born
   * at 0700: under Docker the data directory **already exists**, created by the
   * image or pointed at by a bind mount, and the mode given to `mkdir` does
   * nothing to a directory that is already there.
   */
  it("tightens a data directory that already exists with looser permissions", async () => {
    await withTempDataDir(async (parent) => {
      const dataDir = path.join(parent, "data");

      mkdirSync(dataDir, { mode: 0o755 });
      chmodSync(dataDir, 0o755);
      expect(statSync(dataDir).mode & 0o777).toBe(0o755);

      const database = openDatabase(dataDir);

      try {
        expect(statSync(dataDir).mode & 0o777).toBe(0o700);
      } finally {
        database.close();
      }
    });
  });

  it("keeps the schema across reopens", async () => {
    await withTempDataDir(async (dataDir) => {
      const first = openDatabase(dataDir);
      first
        .prepare(
          `INSERT INTO instance (id, name, description, public_key, created_at, singleton)
           VALUES (?, ?, '', ?, ?, 1)`,
        )
        .run("id-1", "Quartiere", "chiave", new Date().toISOString());
      first.close();

      const second = openDatabase(dataDir);

      try {
        const row = second.prepare("SELECT name FROM instance").get() as { name: string };
        expect(row.name).toBe("Quartiere");
      } finally {
        second.close();
      }
    });
  });
});
