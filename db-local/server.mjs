// PostgreSQL (compiled to WebAssembly) + pgvector, reachable like a real database on port 5434.
// For development only: one query at a time. In production or CI, use compose.yaml.
import { PGlite } from '@electric-sql/pglite';
import { vector } from '@electric-sql/pglite-pgvector';
import { PGLiteSocketServer } from '@electric-sql/pglite-socket';

const port = Number(process.env.DB_PORT ?? 5434);
const dataDir = process.env.DB_DIR ?? decodeURIComponent(new URL('./data', import.meta.url).pathname);

const db = await PGlite.create({ dataDir, extensions: { vector } });
const server = new PGLiteSocketServer({ db, port, host: '127.0.0.1', maxConnections: 10 });
await server.start();
console.log(`Database ready on port ${port} (Ctrl+C to stop)`);

for (const signal of ['SIGINT', 'SIGTERM']) {
  process.on(signal, async () => {
    await server.stop();
    await db.close();
    process.exit(0);
  });
}
