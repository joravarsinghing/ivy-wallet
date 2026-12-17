import { once } from 'node:events';
import { randomBytes } from 'node:crypto';
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createRelay } from './server.mjs';

test('pairs once, isolates wallets, enforces revisions and revocation', async () => {
  const registrationKey = randomBytes(32).toString('base64url');
  const retirementKey = randomBytes(32).toString('base64url');
  let now = 100;
  const relay = createRelay(':memory:', { registrationKey, retirementKey, origin: 'https://wallet.example', now: () => now });
  relay.listen(0, '127.0.0.1');
  await once(relay, 'listening');
  const base = `http://127.0.0.1:${relay.address().port}/v1/`;
  async function call(path, { body, method = body ? 'POST' : 'GET', secret, origin } = {}) {
    const response = await fetch(base + path, { method, body: body && JSON.stringify(body),
      headers: { ...(body ? { 'Content-Type': 'application/json' } : {}),
        ...(secret ? { Authorization: 'Bearer ' + secret } : {}), ...(origin ? { Origin: origin } : {}) } });
    return { status: response.status, data: await response.json() };
  }
  try {
    assert.equal((await call('wallet', { body: { name: 'Phone' } })).status, 403);
    const owner = (await call('wallet', { body: { name: 'Phone' }, secret: registrationKey })).data;
    assert.equal((await call('enrollment', { method: 'POST', secret: owner.secret })).status, 403);
    const enrollment = (await call('enrollment', { method: 'POST', secret: registrationKey })).data;
    const registerBrowser = () => call('wallet', { body: { name: 'Other browser' }, secret: enrollment.code });
    const registrations = await Promise.all([registerBrowser(), registerBrowser()]);
    assert.deepEqual(registrations.map(item => item.status).sort(), [200, 403]);
    const other = registrations.find(item => item.status === 200).data;
    const expiredEnrollment = (await call('enrollment', { method: 'POST', secret: registrationKey })).data;
    now += 86_400_000;
    assert.equal((await call('wallet', { body: { name: 'Late browser' }, secret: expiredEnrollment.code })).status, 403);
    const invitation = () => call('invite', { method: 'POST', secret: owner.secret });
    const expired = (await invitation()).data;
    now += 301_000;
    assert.equal((await call('link', { body: { code: expired.code, name: 'Browser' } })).status, 404);
    const code = (await invitation()).data.code;
    const body = { code, name: 'Browser' };
    const attempts = await Promise.all([call('link', { body }), call('link', { body })]);
    assert.deepEqual(attempts.map(item => item.status).sort(), [200, 404]);
    const linked = attempts.find(item => item.status === 200).data;
    assert.equal(linked.wallet, owner.wallet);
    assert.equal((await call('devices', { secret: linked.secret })).status, 403);
    const write = secret => call('snapshot', { secret, method: 'PUT', body: { revision: 0, ciphertext: 'a'.repeat(50) } });
    assert.deepEqual((await Promise.all([write(owner.secret), write(linked.secret)])).map(item => item.status).sort(),
      [200, 409]);
    assert.equal((await call('snapshot', { secret: linked.secret })).data.revision, 1);
    assert.equal((await call('snapshot', { secret: other.secret })).data.revision, 0);
    const operationId = randomBytes(32).toString('base64url');
    const upload = { revision: 1, ciphertext: 'b'.repeat(50), operationId };
    const put = (secret, body) => call('snapshot', { method: 'PUT', secret, body });
    assert.equal((await put(owner.secret, upload)).status, 200); // Treat this response as lost.
    assert.equal((await put(linked.secret, { revision: 2, ciphertext: 'c'.repeat(50) })).status, 200);
    assert.deepEqual(await put(owner.secret, upload), { status: 200, data: { revision: 2 } });
    assert.equal((await put(owner.secret, { ...upload, ciphertext: 'd'.repeat(50) })).status, 422);
    assert.equal((await call('snapshot', { secret: owner.secret })).data.revision, 3);
    assert.equal((await call('snapshot', { secret: linked.secret, origin: 'https://different.example' })).status, 403);
    assert.equal((await call('devices/' + linked.id, { method: 'DELETE', secret: owner.secret })).status, 200);
    assert.equal((await call('snapshot', { secret: linked.secret })).status, 401);
    const newPeer = (await call('link', { body: { name: 'Survivor', code: (await invitation()).data.code } })).data;
    const retire = secret => call('retire/' + owner.wallet, { method: 'DELETE', secret });
    assert.equal((await retire(registrationKey)).status, 403);
    assert.equal((await retire(retirementKey)).status, 200);
    assert.equal((await call('snapshot', { secret: owner.secret })).status, 401);
    assert.equal((await write(newPeer.secret)).status, 401);
    assert.equal((await call('snapshot', { secret: other.secret })).status, 200);
  } finally {
    await new Promise(resolve => relay.close(resolve));
  }
});
