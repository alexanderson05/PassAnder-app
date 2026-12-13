import { readdirSync, readFileSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { DatabaseSync } from "node:sqlite";
import type { D1DatabaseCompat, D1PreparedStatementCompat } from "../../workers/src/types.ts";

const projectRoot = resolve(dirname(fileURLToPath(import.meta.url)), "../..");

export class SqliteD1Adapter implements D1DatabaseCompat {
  private readonly db: DatabaseSync;

  constructor(migrationsDirRelativePath = resolve(projectRoot, "database/migrations")) {
    this.db = new DatabaseSync(":memory:");
    const migrationsDir = resolve(process.cwd(), migrationsDirRelativePath);
    const files = readdirSync(migrationsDir)
      .filter((name) => name.endsWith(".sql"))
      .sort();
    for (const file of files) {
      const sql = readFileSync(resolve(migrationsDir, file), "utf-8");
      this.db.exec(sql);
    }
  }

  prepare(query: string): D1PreparedStatementCompat {
    const stmt = this.db.prepare(query);
    let params: unknown[] = [];

    const wrapper: D1PreparedStatementCompat & {
      runRaw(): { changes: number };
    } = {
      bind(...values: unknown[]) {
        params = values.map((v) => (v === undefined ? null : v));
        return wrapper;
      },
      async first<T = Record<string, unknown>>(colName?: string): Promise<T | null> {
        const row = stmt.get(...(params as Array<string | number | null | Uint8Array>)) as
          | Record<string, unknown>
          | undefined;
        if (!row) return null;
        if (colName) {
          return (row[colName] as T) ?? null;
        }
        return row as T;
      },
      async all<T = Record<string, unknown>>(): Promise<{ results: T[] }> {
        const rows = stmt.all(...(params as Array<string | number | null | Uint8Array>)) as T[];
        return { results: rows };
      },
      async run(): Promise<{ success: boolean; meta?: { changes?: number } }> {
        const res = stmt.run(...(params as Array<string | number | null | Uint8Array>));
        return { success: true, meta: { changes: Number(res.changes) } };
      },
      runRaw() {
        const result = stmt.run(...(params as Array<string | number | null | Uint8Array>));
        return { changes: Number(result.changes) };
      },
    };
    return wrapper;
  }

  async batch(
    statements: D1PreparedStatementCompat[]
  ): Promise<Array<{ success: boolean; meta?: { changes?: number } }>> {
    this.db.exec("BEGIN");
    try {
      const results = statements.map((statement) => {
        const result = (statement as D1PreparedStatementCompat & {
          runRaw(): { changes: number };
        }).runRaw();
        return { success: true, meta: { changes: Number(result.changes) } };
      });
      this.db.exec("COMMIT");
      return results;
    } catch (error) {
      this.db.exec("ROLLBACK");
      throw error;
    }
  }
}
