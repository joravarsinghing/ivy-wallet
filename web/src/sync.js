import { normalizeWallet, supportedAccountCurrency } from './wallet.js';

const fields = ['accounts', 'categories', 'transactions'];
const encoder = new TextEncoder();
const decoder = new TextDecoder('utf-8', { fatal: true });
const validToken = value => typeof value === 'string' && /^[a-zA-Z0-9_-]{43}$/.test(value);
const maximumSize = 16 * 1024 * 1024;
export const syncAvailable = location.protocol === 'https:' || location.protocol === 'http:' &&
  ['127.0.0.1', 'localhost'].includes(location.hostname);
const endpoint = () => location.origin + '/sync';

const decode = text => Uint8Array.from(atob(text.replaceAll('-', '+').replaceAll('_', '/')), char => char.charCodeAt(0));
function encode(bytes) {
  let binary = '';
  for (let start = 0; start < bytes.length; start += 8192) {
    binary += String.fromCharCode(...bytes.subarray(start, start + 8192));
  }
  return btoa(binary).replaceAll('+', '-').replaceAll('/', '_').replace(/=+$/, '');
}

export class SyncError extends Error {
  constructor(status, message) {
    super(message);
    this.status = status;
  }
}

async function request(path, { method = 'GET', secret, body } = {}) {
  const response = await fetch(endpoint() + '/v1/' + path, {
    method, body: body && JSON.stringify(body),
    headers: { ...(body ? { 'Content-Type': 'application/json' } : {}), ...(secret ? { Authorization: 'Bearer ' + secret } : {}) },
    redirect: 'error', cache: 'no-store', signal: AbortSignal.timeout(12000),
  });
  if (!response.ok) throw new SyncError(response.status, response.status === 401 ?
    'This browser’s link was revoked. Its saved wallet is still available.' :
    response.status === 403 && path === 'wallet' ? 'The wallet setup code is invalid, expired, or already used.' :
      response.status === 404 && path === 'link' ? 'The link code expired or was already used.' :
      response.status === 409 ? 'Another device changed the wallet. Sync will retry.' : 'Couldn’t reach the sync service.');
  const text = await response.text();
  if (text.length > maximumSize) throw new Error('The sync response is too large.');
  return JSON.parse(text);
}

export async function registerBrowser(code, name) {
  const setup = code.trim();
  if (!validToken(setup)) throw new Error('Enter your wallet setup code.');
  const key = await crypto.subtle.generateKey({ name: 'AES-GCM', length: 256 }, true, ['encrypt', 'decrypt']);
  const result = await request('wallet', { method: 'POST', secret: setup, body: { name } });
  if (![result.wallet, result.id, result.secret].every(validToken)) throw new Error('The relay returned an invalid device link.');
  return { wallet: result.wallet, id: result.id, secret: result.secret, key, owner: true, webOwned: true, revision: 0, base: null };
}

export async function browserInvite(state) {
  const invite = await request('invite', { method: 'POST', secret: state.secret });
  const key = encode(new Uint8Array(await crypto.subtle.exportKey('raw', state.key)));
  return encode(encoder.encode(JSON.stringify({ endpoint: endpoint(), wallet: state.wallet, code: invite.code, key, webOwned: true })));
}

export const linkedDevices = state => request('devices', state);
export function revokeBrowser(state, id) {
  if (!validToken(id)) throw new Error('Invalid device.');
  return request('devices/' + id, { method: 'DELETE', secret: state.secret });
}

export async function linkBrowser(code, name) {
  const text = code.trim();
  if (text.length > 2048 || !/^[a-zA-Z0-9_-]+$/.test(text)) throw new Error('Enter the code from your linked device.');
  let invite;
  try { invite = JSON.parse(decoder.decode(decode(text))); } catch { throw new Error('Enter the code from your linked device.'); }
  if (invite?.endpoint !== endpoint()) throw new Error('Open the web app at the HTTPS address used by the owner device.');
  if (![invite.key, invite.wallet, invite.code].every(validToken)) throw new Error('Enter the code from your linked device.');
  const result = await request('link', { method: 'POST', body: { code: invite.code, name } });
  if (result.wallet !== invite.wallet || !validToken(result.id) || !validToken(result.secret)) {
    throw new Error('The relay returned an invalid device link.');
  }
  const key = await crypto.subtle.importKey('raw', decode(invite.key), 'AES-GCM', false, ['encrypt', 'decrypt']);
  return { wallet: result.wallet, id: result.id, secret: result.secret, key, webOwned: invite.webOwned === true, revision: 0, base: null };
}

function options(state, revision, iv) {
  return { name: 'AES-GCM', iv, additionalData: encoder.encode(`jvy-sync-v1:${state.wallet}:${revision}`) };
}

export async function pullLedger(state) {
  const { revision, ciphertext } = await request('snapshot', state);
  if (state.owner && state.revision === 0 && revision === 0 && ciphertext === null) return { revision, ledger: null };
  if (!Number.isSafeInteger(revision) || revision < state.revision || typeof ciphertext !== 'string' ||
      !/^[a-zA-Z0-9_-]+$/.test(ciphertext)) throw new Error('Couldn’t verify the latest wallet revision.');
  const bytes = decode(ciphertext);
  const data = await crypto.subtle.decrypt(options(state, revision, bytes.slice(0, 12)), state.key, bytes.slice(12));
  const ledger = JSON.parse(decoder.decode(data));
  return { revision, ledger: sortedLedger(ledger) };
}

export async function prepareUpload(state, revision, ledger) {
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const data = encoder.encode(JSON.stringify(ledger));
  if (data.length > (maximumSize - 256) * 3 / 4) throw new Error('The wallet exceeds the sync size limit.');
  const ciphertext = new Uint8Array(data.length + iv.length + 16);
  ciphertext.set(iv);
  ciphertext.set(new Uint8Array(await crypto.subtle.encrypt(options(state, revision + 1, iv), state.key, data)), iv.length);
  return { ledger, request: { revision, ciphertext: encode(ciphertext), operationId: encode(crypto.getRandomValues(new Uint8Array(32))) } };
}

export async function finishUpload(state) {
  const pending = state.pending;
  if (!pending) return state;
  try {
    const capabilities = await request('capabilities', { secret: state.secret });
    if (!capabilities.uploadReceipts) throw new SyncError(426, 'The relay needs an update before this wallet can sync.');
    const response = await request('snapshot', { method: 'PUT', secret: state.secret, body: pending.request });
    if (response.revision !== pending.request.revision + 1) throw new Error('Couldn’t verify the saved wallet revision.');
    return { ...state, revision: response.revision, base: pending.ledger, pending: null };
  } catch (error) {
    if (error.status !== 409) throw error;
    return { ...state, pending: null };
  }
}

const sortRows = rows => [...rows].sort((left, right) => left.id < right.id ? -1 : left.id > right.id ? 1 : 0);
function sortedLedger(ledger) {
  if (typeof ledger?.currency !== 'string') throw new Error('Invalid synced wallet currency.');
  const sorted = { currency: ledger.currency };
  for (const field of fields) {
    const rows = ledger[field];
    if (!Array.isArray(rows) || rows.some(row => typeof row?.id !== 'string') ||
        new Set(rows.map(row => row.id)).size !== rows.length) throw new Error('Invalid synced wallet records.');
    sorted[field] = sortRows(rows);
  }
  for (const field of ['protectedTransactionIds', 'supportedCurrencies', 'cashFlowExclusions']) {
    if (ledger[field] == null) continue;
    if (!Array.isArray(ledger[field]) || ledger[field].some(value => typeof value !== 'string')) {
      throw new Error('Invalid wallet compatibility information.');
    }
    sorted[field] = [...new Set(ledger[field])].sort();
  }
  if (ledger.depositAllocations != null) sorted.depositAllocations = ledger.depositAllocations;
  return sorted;
}

function canonical(value) {
  if (Array.isArray(value)) return value.map(canonical);
  if (value && typeof value === 'object') {
    return Object.fromEntries(Object.keys(value).sort().map(key => [key, canonical(value[key])]));
  }
  return value;
}

export const equalLedger = (left, right) => JSON.stringify(canonical(left)) === JSON.stringify(canonical(right));

export function mergeLedger(base, local, remote, choices = {}) {
  if (base.currency !== remote.currency || local.currency !== remote.currency) {
    throw new Error('The wallet currency changed. Sync is paused to protect your balances.');
  }
  const conflicts = [];
  const ledger = { currency: base.currency };
  if (remote.protectedTransactionIds) ledger.protectedTransactionIds = remote.protectedTransactionIds;
  if (remote.supportedCurrencies) ledger.supportedCurrencies = remote.supportedCurrencies;
  if (remote.cashFlowExclusions) ledger.cashFlowExclusions = remote.cashFlowExclusions;
  if (remote.depositAllocations) ledger.depositAllocations = remote.depositAllocations;
  const protectedIds = new Set(remote.protectedTransactionIds);
  for (const field of fields) {
    const indexes = [base, local, remote].map(value => new Map(value[field].map(row => [row.id, row])));
    const [original, here, there] = indexes;
    const ids = [...new Set(indexes.flatMap(index => [...index.keys()]))].sort();
    ledger[field] = ids.flatMap(id => {
      const a = original.get(id);
      const l = here.get(id);
      const r = there.get(id);
      let chosen;
      if (field === 'transactions' && protectedIds.has(id)) chosen = r;
      else if (equalLedger(l, r) || equalLedger(r, a)) chosen = l;
      else if (equalLedger(l, a)) chosen = r;
      else if (choices[field + '/' + id] === 'local') chosen = l;
      else if (choices[field + '/' + id] === 'remote') chosen = r;
      else conflicts.push({ field, id, local: l, remote: r });
      return chosen ? [chosen] : [];
    });
  }
  return { ledger, conflicts };
}

export function heldProtectedTransactions(local, remote, editableIds) {
  if (!remote?.protectedTransactionIds) return [];
  const locked = new Set(remote.protectedTransactionIds);
  const incoming = new Map(remote.transactions.map(row => [row.id, row]));
  return local.transactions.filter(row => editableIds.has(row.id) && locked.has(row.id) &&
    !equalLedger(incoming.get(row.id), row));
}

export function rejectedSyncAccounts(ledger, remote) {
  if (!remote?.supportedCurrencies) return [];
  const known = new Map(remote.accounts.map(row => [row.id, row]));
  return ledger.accounts.filter(row => !equalLedger(known.get(row.id), row) &&
    (!known.has(row.id) || known.get(row.id).currency !== row.currency) &&
    !supportedAccountCurrency(row.currency, remote.supportedCurrencies));
}

// Legacy rows already present in the remote snapshot do not block unrelated local edits.
export function missingLedgerReferences(ledger, remote) {
  const accounts = new Set(ledger.accounts.map(row => row.id));
  const categories = new Set(ledger.categories.map(row => row.id));
  const existing = new Map((remote?.transactions ?? []).map(row => [row.id, row]));
  return ledger.transactions.flatMap(row => {
    if (equalLedger(existing.get(row.id), row)) return [];
    const fields = [];
    if (!accounts.has(row.accountId)) fields.push('accountId');
    if (row.type === 'TRANSFER' && !accounts.has(row.toAccountId)) fields.push('toAccountId');
    if (row.categoryId != null && !categories.has(row.categoryId)) fields.push('categoryId');
    return fields.length ? [{ row, fields }] : [];
  });
}

export function reassignLedgerReferences(ledger, local, remote, problems, choices) {
  const currentAccounts = new Map(ledger.accounts.map(account => [account.id, account]));
  const previousAccounts = new Map(local.accounts.map(account => [account.id, account]));
  const remoteTransactions = new Map((remote?.transactions ?? []).map(row => [row.id, row]));
  const replacements = new Map();
  for (const { row, fields } of problems) {
    const updated = { ...row };
    for (const field of fields) {
      const selected = choices['reference/' + row.id + '/' + field];
      if (field === 'categoryId') {
        if (selected !== 'uncategorized') return null;
        updated.categoryId = null;
      } else {
        const destination = currentAccounts.get(selected);
        const previous = previousAccounts.get(row[field]);
        if (remoteTransactions.has(row.id) || !previous || !destination ||
            (destination.currency ?? ledger.currency) !== (previous.currency ?? local.currency)) return null;
        updated[field] = selected;
      }
    }
    if (updated.type === 'TRANSFER' && updated.accountId === updated.toAccountId) return null;
    replacements.set(row.id, updated);
  }
  return { ...ledger, transactions: ledger.transactions.map(row => replacements.get(row.id) ?? row) };
}

export function webLedger(wallet, base, webOwned = false) {
  const amount = value => webOwned ? value : Number(value);
  const previous = new Map(base.accounts.map(row => [row.id, row]));
  const oldTransactions = new Map(base.transactions.map(row => [row.id, row]));
  const view = normalizeWallet({ ...base, settings: [{ currency: base.currency }] });
  const visibleAccounts = new Map(view.accounts.map(row => [row.id, row]));
  const visibleTransactions = new Map(view.transactions.map(row => [row.id, row]));
  const accounts = wallet.accounts.map(row => {
    const old = previous.get(row.id);
    const visible = visibleAccounts.get(row.id);
    if (visible && equalLedger(visible, row)) return old;
    return { ...old, id: row.id, name: row.name, currency: old && (old.currency == null || supportedAccountCurrency(old.currency, base.supportedCurrencies)) ?
      old.currency ?? null : row.currency,
      includeInBalance: row.includeInBalance, color: old ? old.color : row.color ?? 0,
      orderNum: old?.orderNum ?? 0 };
  });
  const transactions = wallet.transactions.map(row => {
    const old = oldTransactions.get(row.id);
    const visible = visibleTransactions.get(row.id);
    if (visible && equalLedger(visible, { ...row, local: false })) return old;
    return { ...old, id: row.id, accountId: row.accountId, toAccountId: row.toAccountId, type: row.type,
      amount: amount(row.amount), toAmount: row.toAmount == null || row.type !== 'TRANSFER' ? null : amount(row.toAmount),
      title: row.title, description: row.description, dateTime: row.dateTime, dueDate: row.dueDate, categoryId: row.categoryId };
  });
  const categories = [...base.categories];
  const known = new Set(categories.map(row => row.id));
  for (const row of wallet.categories) {
    if (!known.has(row.id)) categories.push({ id: row.id, name: row.name, color: row.color ?? 0 });
  }
  return sortedLedger({ currency: wallet.currency, accounts, categories, transactions,
    protectedTransactionIds: base.protectedTransactionIds, supportedCurrencies: base.supportedCurrencies,
    cashFlowExclusions: base.cashFlowExclusions, depositAllocations: base.depositAllocations });
}

export function walletWithLedger(wallet, ledger, webOwned = false) {
  const rendered = normalizeWallet({ ...ledger, settings: [{ currency: ledger.currency }] });
  const editable = new Set(wallet.transactions.filter(row => row.local).map(row => row.id));
  const locked = new Set(ledger.protectedTransactionIds);
  return { ...wallet, currency: rendered.currency, accounts: rendered.accounts, categories: rendered.categories,
    cashFlow: webOwned ? wallet.cashFlow : { excluded: ledger.cashFlowExclusions, allocations: ledger.depositAllocations },
    transactions: rendered.transactions.map(row => ({ ...row, local: !locked.has(row.id) &&
      (webOwned && row.dateTime !== null && !row.needsReview || editable.has(row.id)) })) };
}
