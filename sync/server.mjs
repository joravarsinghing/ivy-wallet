import { createServer } from 'node:http';
import { createHash, randomBytes } from 'node:crypto';
import { DatabaseSync } from 'node:sqlite';
import { pathToFileURL } from 'node:url';

const token = () => randomBytes(32).toString('base64url');
const hash = value => createHash('sha256').update(value).digest('hex');
const validToken = value => typeof value === 'string' && /^[a-zA-Z0-9_-]{43}$/.test(value);
const limit = 16 * 1024 * 1024;
const linkLifetime = 5 * 60_000;
const setupLifetime = 24 * 60 * 60_000;

class HttpError extends Error {
  constructor(status, message) {
    super(message);
    this.status = status;
  }
}

async function readBody(request) {
  if (request.headers['content-type']?.split(';')[0] !== 'application/json') throw new HttpError(415, 'Expected JSON.');
  const chunks = [];
  let size = 0;
  for await (const chunk of request) {
    size += chunk.length;
    if (size > limit) throw new HttpError(413, 'Wallet exceeds the sync size limit.');
    chunks.push(chunk);
  }
  try {
    const body = JSON.parse(Buffer.concat(chunks).toString());
    if (body && typeof body === 'object' && !Array.isArray(body)) return body;
  } catch { /* Reject invalid JSON below. */ }
  throw new HttpError(400, 'Invalid JSON.');
}

export function createRelay(filename, { registrationKey, retirementKey, origin, now = Date.now } = {}) {
  if (!validToken(registrationKey)) throw new Error('Set JVY_SYNC_REGISTRATION_KEY to a random 32-byte base64url value.');
  if (retirementKey !== undefined && (!validToken(retirementKey) || retirementKey === registrationKey)) {
    throw new Error('Set a separate random 32-byte base64url retirement key.');
  }
  const db = new DatabaseSync(filename);
  db.exec(`
    PRAGMA foreign_keys = ON;
    PRAGMA journal_mode = WAL;
    CREATE TABLE IF NOT EXISTS wallets (id TEXT PRIMARY KEY, revision INTEGER NOT NULL DEFAULT 0, ciphertext TEXT);
    CREATE TABLE IF NOT EXISTS devices (
      id TEXT PRIMARY KEY, wallet TEXT NOT NULL REFERENCES wallets(id), secret TEXT NOT NULL UNIQUE,
      name TEXT NOT NULL, owner INTEGER NOT NULL
    );
    CREATE TABLE IF NOT EXISTS invites (
      secret TEXT PRIMARY KEY, wallet TEXT NOT NULL REFERENCES wallets(id), expires INTEGER NOT NULL
    );
    CREATE TABLE IF NOT EXISTS upload_receipts (
      device TEXT PRIMARY KEY REFERENCES devices(id) ON DELETE CASCADE,
      operation TEXT NOT NULL, digest TEXT NOT NULL, revision INTEGER NOT NULL
    );
    CREATE TABLE IF NOT EXISTS enrollment (secret TEXT PRIMARY KEY, expires INTEGER NOT NULL);
    CREATE INDEX IF NOT EXISTS devices_wallet ON devices(wallet);
  `);
  const run = (sql, ...params) => db.prepare(sql).run(...params);
  const get = (sql, ...params) => db.prepare(sql).get(...params);
  const all = (sql, ...params) => db.prepare(sql).all(...params);
  function transaction(block) {
    db.exec('BEGIN IMMEDIATE');
    try {
      const result = block();
      db.exec('COMMIT');
      return result;
    } catch (error) {
      db.exec('ROLLBACK');
      throw error;
    }
  }
  function addDevice(wallet, name, owner) {
    const id = token();
    const secret = token();
    run('INSERT INTO devices VALUES (?, ?, ?, ?, ?)', id, wallet, hash(secret), name, owner ? 1 : 0);
    return { wallet, id, secret };
  }
  function deviceName(body) {
    if (typeof body.name !== 'string' || !body.name.trim() || body.name.length > 80) throw new HttpError(400, 'Invalid device name.');
    return body.name.trim();
  }
  function authenticate(request) {
    const secret = request.headers.authorization?.startsWith('Bearer ') && request.headers.authorization.slice(7);
    const device = validToken(secret) && get('SELECT id, wallet, owner FROM devices WHERE secret = ?', hash(secret));
    if (!device) throw new HttpError(401, 'Device needs to be linked again.');
    return device;
  }
  function ownerOnly(device) {
    if (!device.owner) throw new HttpError(403, 'Manage devices from the owner device.');
  }

  const server = createServer(async (request, response) => {
    const requestOrigin = request.headers.origin;
    response.setHeader('Cache-Control', 'no-store');
    response.setHeader('X-Content-Type-Options', 'nosniff');
    response.setHeader('Content-Type', 'application/json; charset=utf-8');
    try {
      if (requestOrigin) {
        if (!origin || requestOrigin !== origin) throw new HttpError(403, 'Origin is not authorized.');
        response.setHeader('Access-Control-Allow-Origin', origin);
        response.setHeader('Vary', 'Origin');
      }
      if (request.method === 'OPTIONS') {
        response.setHeader('Access-Control-Allow-Methods', 'GET, POST, PUT, DELETE');
        response.setHeader('Access-Control-Allow-Headers', 'Authorization, Content-Type');
        response.writeHead(204).end();
        return;
      }
      const path = new URL(request.url, 'http://localhost').pathname;
      const method = request.method;
      let result;
      if (method === 'GET' && path === '/v1/capabilities') {
        result = { uploadReceipts: true };
      } else if (method === 'DELETE' && /^\/v1\/retire\/[a-zA-Z0-9_-]{43}$/.test(path)) {
        if (!retirementKey || request.headers.authorization !== 'Bearer ' + retirementKey) {
          throw new HttpError(403, 'Wallet retirement requires the operator retirement key.');
        }
        const wallet = path.split('/').at(-1);
        result = transaction(() => {
          run('DELETE FROM invites WHERE wallet = ?', wallet);
          run('DELETE FROM devices WHERE wallet = ?', wallet);
          run('DELETE FROM wallets WHERE id = ?', wallet);
          return {};
        });
      } else if (method === 'POST' && path === '/v1/enrollment') {
        if (request.headers.authorization !== 'Bearer ' + registrationKey) throw new HttpError(403, 'Operator key is invalid.');
        result = transaction(() => {
          const code = token();
          const expires = now() + setupLifetime;
          run('DELETE FROM enrollment WHERE expires <= ?', now());
          run('INSERT INTO enrollment VALUES (?, ?)', hash(code), expires);
          return { code, expires };
        });
      } else if (method === 'POST' && path === '/v1/wallet') {
        const setup = request.headers.authorization?.startsWith('Bearer ') && request.headers.authorization.slice(7);
        if (!validToken(setup)) throw new HttpError(403, 'Wallet setup code is invalid.');
        const name = deviceName(await readBody(request));
        result = transaction(() => {
          if (setup !== registrationKey &&
              !run('DELETE FROM enrollment WHERE secret = ? AND expires > ?', hash(setup), now()).changes) {
            throw new HttpError(403, 'Wallet setup code is invalid or already used.');
          }
          const wallet = token();
          run('INSERT INTO wallets (id) VALUES (?)', wallet);
          return addDevice(wallet, name, true);
        });
      } else if (method === 'POST' && path === '/v1/link') {
        const body = await readBody(request);
        const name = deviceName(body);
        if (!validToken(body.code)) throw new HttpError(400, 'Invalid link code.');
        result = transaction(() => {
          const key = hash(body.code);
          const invite = get('SELECT wallet, expires FROM invites WHERE secret = ?', key);
          if (!invite || invite.expires <= now()) throw new HttpError(404, 'Link code expired or already used.');
          if (get('SELECT count(*) AS count FROM devices WHERE wallet = ?', invite.wallet).count >= 10) {
            throw new HttpError(409, 'Remove a linked device first.');
          }
          run('DELETE FROM invites WHERE secret = ?', key);
          return addDevice(invite.wallet, name, false);
        });
      } else {
        const authenticated = authenticate(request);
        // Check again after a write body arrives so revocation cannot race a slow upload.
        const body = method === 'PUT' ? await readBody(request) : null;
        const device = body ? authenticate(request) : authenticated;
        if (method === 'POST' && path === '/v1/invite') {
          ownerOnly(device);
          result = transaction(() => {
            const code = token();
            const expires = now() + linkLifetime;
            run('DELETE FROM invites WHERE wallet = ? OR expires <= ?', device.wallet, now());
            run('INSERT INTO invites VALUES (?, ?, ?)', hash(code), device.wallet, expires);
            return { code, expires };
          });
        } else if (method === 'GET' && path === '/v1/devices') {
          ownerOnly(device);
          result = all('SELECT id, name, owner FROM devices WHERE wallet = ? ORDER BY owner DESC, name', device.wallet);
        } else if (method === 'DELETE' && /^\/v1\/devices\/[a-zA-Z0-9_-]{43}$/.test(path)) {
          ownerOnly(device);
          run('DELETE FROM devices WHERE wallet = ? AND owner = 0 AND id = ?', device.wallet, path.split('/').at(-1));
          result = {};
        } else if (method === 'GET' && path === '/v1/snapshot') {
          result = get('SELECT revision, ciphertext FROM wallets WHERE id = ?', device.wallet);
        } else if (method === 'PUT' && path === '/v1/snapshot') {
          const { revision, ciphertext, operationId } = body;
          if (!Number.isSafeInteger(revision) || revision < 0 || typeof ciphertext !== 'string' ||
              ciphertext.length < 39 || !/^[a-zA-Z0-9_-]+$/.test(ciphertext)) throw new HttpError(400, 'Invalid encrypted snapshot.');
          if (operationId != null && !validToken(operationId)) throw new HttpError(400, 'Invalid upload operation.');
          const digest = operationId ? hash(revision + ':' + ciphertext) : null;
          result = transaction(() => {
            if (operationId) {
              const receipt = get('SELECT operation, digest, revision FROM upload_receipts WHERE device = ?', device.id);
              if (receipt?.operation === operationId) {
                if (receipt.digest !== digest) throw new HttpError(422, 'The upload operation contents changed.');
                return { revision: receipt.revision };
              }
            }
            const updated = run('UPDATE wallets SET revision = revision + 1, ciphertext = ? WHERE id = ? AND revision = ?',
              ciphertext, device.wallet, revision);
            if (!updated.changes) throw new HttpError(409, 'Another device changed the wallet.');
            if (operationId) run('INSERT OR REPLACE INTO upload_receipts VALUES (?, ?, ?, ?)',
              device.id, operationId, digest, revision + 1);
            return { revision: revision + 1 };
          });
        } else throw new HttpError(404, 'Unknown sync endpoint.');
      }
      response.end(JSON.stringify(result));
    } catch (error) {
      response.writeHead(error instanceof HttpError ? error.status : 500);
      response.end(JSON.stringify({ error: error instanceof HttpError ? error.message : 'Sync service unavailable.' }));
    }
  });
  server.requestTimeout = 30_000;
  server.headersTimeout = 10_000;
  server.on('close', () => db.close());
  return server;
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  process.umask(0o077);
  const { JVY_SYNC_REGISTRATION_KEY, JVY_SYNC_RETIREMENT_KEY, JVY_SYNC_ORIGIN, JVY_SYNC_DB, JVY_SYNC_PORT } = process.env;
  if (!JVY_SYNC_DB || !JVY_SYNC_ORIGIN || new URL(JVY_SYNC_ORIGIN).origin !== JVY_SYNC_ORIGIN) {
    throw new Error('Set JVY_SYNC_DB and JVY_SYNC_ORIGIN before starting the relay.');
  }
  createRelay(JVY_SYNC_DB, { registrationKey: JVY_SYNC_REGISTRATION_KEY, retirementKey: JVY_SYNC_RETIREMENT_KEY, origin: JVY_SYNC_ORIGIN })
    .listen(Number(JVY_SYNC_PORT ?? 8787), '127.0.0.1');
}
