import { unzipSync } from 'fflate';
import { evidenceBytes, totalEvidenceLimit, validateClaimEvidence } from './claims.js';

export const limit = 64 * 1024 * 1024;
const zipLimit = 24 * 1024 * 1024;
export const type = 'jvy-wallet-web-v1';
const kinds = new Set(['INCOME', 'EXPENSE', 'TRANSFER']);
const codePattern = /^[A-Z]{3}$/;
const validCode = value => typeof value === 'string' && codePattern.test(value);
const browserCurrencies = typeof Intl.supportedValuesOf === 'function' ? new Set(Intl.supportedValuesOf('currency')) :
  new Set('AED AUD BHD BND BRL CAD CHF CNY CZK DKK EGP EUR GBP HKD HUF IDR ILS INR IQD ISK JOD JPY KRW KWD KZT LKR MAD MXN MYR NGN NOK NZD OMR PHP PKR PLN QAR RON RUB SAR SEK SGD THB TRY TWD USD VND ZAR'.split(' '));
export const supportedAccountCurrency = (value, nativeCodes) =>
  validCode(value) && (nativeCodes ? nativeCodes.includes(value) : browserCurrencies.has(value));
const validId = value => typeof value === 'string' && value.length > 0 && value.length <= 128 &&
  !/[\u0000-\u001f\u007f\uD800-\uDFFF]/u.test(value);
const optionalId = value => validId(value) ? value : null;
const dateLimit = 8.64e15;
const isDate = value => typeof value === 'number' && Number.isSafeInteger(value) && Math.abs(value) <= dateLimit;

export const nativeReceiptLimit = 15 * 1024 * 1024;
export const nativeReceiptTotalLimit = 32 * 1024 * 1024;
export const nativeReceiptsPerClaim = 20;
const receiptsDirectory = 'reimbursement-receipts';
const receiptsPrefix = receiptsDirectory + '/';
const receiptMimeTypes = new Map([
  ['pdf', 'application/pdf'], ['jpg', 'image/jpeg'], ['jpeg', 'image/jpeg'],
  ['png', 'image/png'], ['webp', 'image/webp'], ['gif', 'image/gif'],
  ['heic', 'image/heic'], ['avif', 'image/avif'], ['bmp', 'image/bmp'],
]);
const receiptStemPattern = /^[\p{L}\p{N} ._-]+$/u;
const canonicalUuid = value => typeof value === 'string' &&
  /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/.test(value);

export const blankWallet = () => ({ type, currency: null, name: '', accounts: [], categories: [], transactions: [], claims: [], nativeReceipts: [], androidSource: null });

function requireValid(condition, message) {
  if (!condition) throw new Error(message);
}

function rows(value, field, max) {
  const list = value[field] ?? [];
  requireValid(Array.isArray(list) && list.length <= max, `Invalid ${field} list.`);
  const ids = new Set();
  for (const row of list) {
    requireValid(row && validId(row.id) &&
      !ids.has(row.id), `Invalid or duplicate ${field} ID.`);
    ids.add(row.id);
  }
  return list;
}

function amount(value) {
  requireValid(typeof value === 'string' || typeof value === 'number', 'An amount is missing.');
  let text = String(value);
  const exponent = /^(\d+)(?:\.(\d+))?e([+-]?\d+)$/i.exec(text);
  if (exponent && Math.abs(Number(exponent[3])) <= 40) {
    const [, whole, decimals = '', power] = exponent;
    const digits = whole + decimals;
    const point = whole.length + Number(power);
    text = point <= 0 ? '0.' + '0'.repeat(-point) + digits : point >= digits.length ?
      digits + '0'.repeat(point - digits.length) : digits.slice(0, point) + '.' + digits.slice(point);
    text = text.replace(/^0+(?=\d)/, '');
  }
  requireValid(/^\d{1,13}(\.\d{1,20})?$/.test(text) && Number.isFinite(Number(text)), 'A transaction amount is invalid.');
  return text;
}

function label(value, fallback, max = 240) {
  return typeof value === 'string' && value.trim() ? value.trim().slice(0, max) : fallback;
}

function decode(bytes) {
  const encoding = bytes[0] === 255 && bytes[1] === 254 ? 'utf-16le' :
    bytes[0] === 254 && bytes[1] === 255 ? 'utf-16be' : 'utf-8';
  return new TextDecoder(encoding, { fatal: true }).decode(bytes);
}

// Archive names must stay relative, slash-separated and free of traversal or control characters.
function archiveEntry(name) {
  requireValid(typeof name === 'string' && name.length > 0, 'The backup archive contains an invalid file path.');
  requireValid(!/[\u0000-\u001f\u007f-\u009f\\]/.test(name), 'The backup archive contains an unsafe file path.');
  requireValid(!name.startsWith('/') && !/^[A-Za-z]:/.test(name), 'The backup archive contains an unsafe file path.');
  const directory = name.endsWith('/');
  const parts = (directory ? name.slice(0, -1) : name).split('/');
  requireValid(parts.length > 0 && parts.every(part => part && part !== '.' && part !== '..'),
    'The backup archive contains an unsafe file path.');
  return directory;
}

function receiptName(value) {
  requireValid(typeof value === 'string' && value && value === value.trim(), 'A receipt attachment name is invalid.');
  requireValid(!/[\u0000-\u001f\u007f-\u009f]/.test(value), 'A receipt attachment name contains control characters.');
  requireValid(!value.includes('/') && !value.includes('\\'), 'A receipt attachment name contains a path separator.');
  const separator = value.lastIndexOf('.');
  requireValid(separator > 0 && separator < value.length - 1, 'A receipt attachment name needs an extension.');
  const extension = value.slice(separator + 1);
  requireValid(extension === extension.toLowerCase() && receiptMimeTypes.has(extension),
    'A receipt attachment type is unsupported.');
  const stem = value.slice(0, separator).trim();
  requireValid(stem.length >= 1 && stem.length <= 48 && /[^ .]/.test(stem) && receiptStemPattern.test(stem),
    'A receipt attachment name is invalid.');
  return { name: value, mime: receiptMimeTypes.get(extension), extension };
}

function receiptBudget(state, claimId, byteCount) {
  state.total += byteCount;
  requireValid(state.total <= nativeReceiptTotalLimit, 'The receipt attachments exceed 32 MB.');
  const count = (state.claims.get(claimId) ?? 0) + 1;
  requireValid(count <= nativeReceiptsPerClaim, 'A claim can hold up to 20 receipt attachments.');
  state.claims.set(claimId, count);
}

function encodeBase64(bytes) {
  const chunks = [];
  for (let start = 0; start < bytes.length; start += 0x8000) {
    chunks.push(String.fromCharCode(...bytes.subarray(start, start + 0x8000)));
  }
  return btoa(chunks.join(''));
}

function base64ByteCount(text) {
  const padding = text.endsWith('==') ? 2 : text.endsWith('=') ? 1 : 0;
  const alphabet = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';
  const last = alphabet.indexOf(text[text.length - padding - 1]);
  requireValid(last >= 0 && (padding === 0 || (last & (padding === 1 ? 3 : 15)) === 0),
    'A saved receipt attachment is invalid.');
  return text.length / 4 * 3 - padding;
}

// Settlement IDs from the original Android JSON, when it is available and usable.
function settlementIds(source) {
  if (typeof source !== 'string') return null;
  let parsed;
  try { parsed = JSON.parse(source); } catch { return null; }
  if (!Array.isArray(parsed?.settlements)) return null;
  const ids = parsed.settlements.map(row => row?.id).filter(validId);
  return ids.length ? new Set(ids) : null;
}

function androidReceipts(value, files) {
  const version = value.jvyBackupVersion === undefined ? 0 : value.jvyBackupVersion;
  requireValid(Number.isInteger(version) && version >= 0 && version <= 1,
    'This backup has an unsupported receipt version. Update Jvy before opening it.');
  const metadata = value.reimbursementReceipts === undefined ? [] : value.reimbursementReceipts;
  requireValid(Array.isArray(metadata), 'The backup receipt list is invalid.');
  if (!files) {
    requireValid(metadata.length === 0,
      'This JSON backup does not include its receipt attachments. Choose the backup ZIP instead.');
    return [];
  }
  if (metadata.length === 0) {
    requireValid(files.size === 0, 'The backup contains an unexpected receipt file.');
    return [];
  }
  requireValid(version >= 1, 'Receipt attachments require backup version 1.');
  const claimIds = new Set((Array.isArray(value.settlements) ? value.settlements : [])
    .map(row => row?.id).filter(validId));
  const seen = new Set();
  const paths = new Set();
  const state = { total: 0, claims: new Map() };
  const planned = metadata.map(item => {
    requireValid(item && typeof item === 'object' && !Array.isArray(item), 'A backup receipt entry is invalid.');
    requireValid(canonicalUuid(item.claimId) && canonicalUuid(item.receiptId), 'A backup receipt ID is invalid.');
    const pair = item.claimId + '/' + item.receiptId;
    requireValid(!seen.has(pair), 'The same receipt appears twice in the backup.');
    seen.add(pair);
    const { name, mime, extension } = receiptName(item.name);
    const path = receiptsPrefix + item.claimId + '/' + item.receiptId + '.' + extension;
    requireValid(!paths.has(path), 'The same receipt file appears twice in the backup.');
    paths.add(path);
    requireValid(Number.isSafeInteger(item.byteCount) && item.byteCount >= 1 && item.byteCount <= nativeReceiptLimit,
      'Each receipt attachment must be between 1 byte and 15 MB.');
    receiptBudget(state, item.claimId, item.byteCount);
    requireValid(claimIds.has(item.claimId), 'A receipt references a claim that is not in the backup.');
    return { claimId: item.claimId, receiptId: item.receiptId, name, mime, byteCount: item.byteCount, path };
  });
  const receipts = planned.map(({ path, ...item }) => {
    const data = files.get(path);
    requireValid(data, 'The backup is missing a receipt attachment.');
    requireValid(data.byteLength === item.byteCount, 'A receipt attachment is damaged or incomplete.');
    return { ...item, data: encodeBase64(data) };
  });
  requireValid(files.size === planned.length, 'The backup contains an unexpected receipt file.');
  return receipts;
}

function storedReceipts(value, files) {
  const metadata = value.reimbursementReceipts;
  requireValid(metadata === undefined || Array.isArray(metadata) && metadata.length === 0,
    'Receipt attachments must be restored from an Android backup ZIP.');
  requireValid(!files || files.size === 0, 'The backup contains an unexpected receipt file.');
  const list = value.nativeReceipts === undefined ? [] : value.nativeReceipts;
  requireValid(Array.isArray(list), 'The saved receipt attachments are invalid.');
  const claimIds = settlementIds(value.androidSource);
  const seen = new Set();
  const state = { total: 0, claims: new Map() };
  const planned = list.map(item => {
    requireValid(item && typeof item === 'object' && !Array.isArray(item), 'A saved receipt attachment is invalid.');
    requireValid(canonicalUuid(item.claimId) && canonicalUuid(item.receiptId), 'A saved receipt ID is invalid.');
    const pair = item.claimId + '/' + item.receiptId;
    requireValid(!seen.has(pair), 'The same receipt appears twice in the saved wallet.');
    seen.add(pair);
    const { name, mime } = receiptName(item.name);
    requireValid(item.mime === mime, 'A saved receipt attachment type is invalid.');
    requireValid(Number.isSafeInteger(item.byteCount) && item.byteCount >= 1 && item.byteCount <= nativeReceiptLimit,
      'Each saved receipt attachment must be between 1 byte and 15 MB.');
    receiptBudget(state, item.claimId, item.byteCount);
    if (claimIds) {
      requireValid(claimIds.has(item.claimId), 'A saved receipt references a claim that is not in the Android backup.');
    }
    return { item, name, mime };
  });
  return planned.map(({ item, name, mime }) => {
    requireValid(typeof item.data === 'string' && item.data.length > 0 && item.data.length % 4 === 0 &&
      /^[A-Za-z0-9+/]+={0,2}$/.test(item.data), 'A saved receipt attachment is invalid.');
    requireValid(base64ByteCount(item.data) === item.byteCount, 'A saved receipt attachment is damaged or incomplete.');
    return { claimId: item.claimId, receiptId: item.receiptId, name, mime, byteCount: item.byteCount, data: item.data };
  });
}

export function readWalletFile(buffer) {
  let bytes = new Uint8Array(buffer);
  requireValid(bytes.byteLength > 0 && bytes.byteLength <= limit, 'Choose a backup under 64 MB.');
  let receiptFiles = null;
  if (bytes[0] === 0x50 && bytes[1] === 0x4b) {
    let name;
    let entries = 0;
    let receiptBytes = 0;
    const seen = new Set();
    const receiptPaths = new Set();
    const content = unzipSync(bytes, {
      filter(entry) {
        requireValid(++entries <= 512, 'The backup archive contains too many entries.');
        requireValid(!seen.has(entry.name), 'The backup archive contains a duplicate file path.');
        seen.add(entry.name);
        if (archiveEntry(entry.name)) return false;
        if (!entry.name.toLowerCase().endsWith('.json')) {
          if (!entry.name.startsWith(receiptsPrefix)) return false;
          requireValid(entry.originalSize > 0 && entry.originalSize <= nativeReceiptLimit,
            'Each receipt attachment must be between 1 byte and 15 MB.');
          receiptBytes += entry.originalSize;
          requireValid(receiptBytes <= nativeReceiptTotalLimit, 'The receipt attachments exceed 32 MB.');
          receiptPaths.add(entry.name);
          return true;
        }
        requireValid(!name && entry.originalSize > 0 && entry.originalSize <= zipLimit,
          'The archive must contain one JSON backup under 24 MB.');
        name = entry.name;
        return true;
      },
    });
    bytes = name && Object.hasOwn(content, name) ? content[name] : null;
    requireValid(bytes?.byteLength > 0 && bytes.byteLength <= zipLimit, 'The archive is missing its JSON backup.');
    receiptFiles = new Map();
    for (const path of receiptPaths) {
      const data = content[path];
      requireValid(data instanceof Uint8Array && data.byteLength > 0, 'The backup is missing a receipt attachment.');
      receiptFiles.set(path, data);
    }
  }
  const text = decode(bytes);
  let parsed;
  try { parsed = JSON.parse(text); } catch { throw new Error('This file does not contain readable Jvy backup data.'); }
  return normalizeWallet(parsed, text, receiptFiles);
}

export function normalizeWallet(value, rawAndroid = null, receiptFiles = null) {
  requireValid(value && typeof value === 'object' && !Array.isArray(value), 'This is not a Jvy backup.');
  const web = value.type === type;
  requireValid(web || (Array.isArray(value.accounts) && Array.isArray(value.transactions) && value.type === undefined),
    'Choose a Jvy Wallet backup ZIP, Android JSON, or Jvy web backup.');
  const currency = web ? value.currency : value.settings?.[0]?.currency;
  requireValid(currency == null || validCode(currency), 'The wallet currency is invalid.');
  const accounts = rows(value, 'accounts', 5000).filter(row => row.isDeleted !== true).map(row => {
    const native = row.currency?.trim() || currency;
    requireValid(validCode(native), 'A backup account has no usable currency. Set its currency in Android and export a new backup before trying again.');
    return { id: row.id, name: label(row.name, 'Unnamed account'), currency: native, includeInBalance: row.includeInBalance !== false, color: Number.isInteger(row.color) ? row.color : null };
  });
  const accountById = new Map(accounts.map(item => [item.id, item]));
  const transactions = rows(value, 'transactions', 100000).filter(row => row.isDeleted !== true);
  const active = transactions.map(row => {
    const fromId = optionalId(row.accountId);
    const toId = optionalId(row.toAccountId);
    const account = accountById.get(fromId);
    const destination = accountById.get(toId);
    requireValid(kinds.has(row.type), 'A transaction type is unsupported.');
    requireValid(row.dateTime == null || isDate(row.dateTime), 'A transaction date is invalid.');
    requireValid(row.dueDate == null || isDate(row.dueDate), 'A due date is invalid.');
    const nativeAmount = amount(row.amount);
    const toAmount = row.toAmount == null ?
      account && destination && account.currency === destination.currency ? nativeAmount : null : amount(row.toAmount);
    return {
      id: row.id, type: row.type, accountId: fromId, toAccountId: toId,
      amount: nativeAmount, toAmount, dateTime: row.dateTime ?? null, dueDate: row.dueDate ?? null,
      title: label(row.title, row.type[0] + row.type.slice(1).toLowerCase()),
      description: label(row.description, '', 2000), categoryId: optionalId(row.categoryId),
      needsReview: !account || row.type === 'TRANSFER' && (!destination || toAmount == null),
      local: web && row.local === true,
    };
  });
  const categories = rows(value, 'categories', 10000).filter(row => row.isDeleted !== true)
    .map(row => ({ id: row.id, name: label(row.name, 'Uncategorized'), color: Number.isInteger(row.color) ? row.color : null }));
  const claims = web ? rows(value, 'claims', 10000).map(row => {
    requireValid(validCode(row.currency), 'A claim currency is invalid.');
    requireValid(typeof row.expenseDate === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(row.expenseDate) &&
      Number.isFinite(Date.parse(row.expenseDate)) && new Date(row.expenseDate).toISOString().slice(0, 10) === row.expenseDate,
      'A claim date is invalid.');
    const status = row.status ?? 'draft';
    requireValid(['draft', 'submitted', 'received'].includes(status), 'A claim status is invalid.');
    const total = amount(row.amount);
    requireValid(minor(total) > 0n, 'Enter a positive claim amount.');
    return { id: row.id, title: label(row.title, 'Reimbursement'), payer: label(row.payer, ''),
      expenseDate: row.expenseDate, currency: row.currency, amount: total, status,
      categoryId: optionalId(row.categoryId), notes: label(row.notes, '', 2000), evidence: validateClaimEvidence(row.evidence ?? []) };
  }) : [];
  requireValid(claims.reduce((size, claim) => size + evidenceBytes(claim.evidence), 0) <= totalEvidenceLimit,
    'Evidence storage is limited to 20 MB per web wallet.');
  const nativeReceipts = web ? storedReceipts(value, receiptFiles) : androidReceipts(value, receiptFiles);
  return {
    type, currency: currency ?? null, name: label(web ? value.name : value.settings?.[0]?.name, ''),
    accounts, categories, transactions: active, claims, nativeReceipts,
    ...(web && value.cashFlow ? { cashFlow: value.cashFlow } : {}),
    androidSource: web ? typeof value.androidSource === 'string' ? value.androidSource : null : rawAndroid,
  };
}

/** Counts and byte sizes of the Android receipt attachments kept with a wallet. */
export function nativeReceiptSummary(wallet) {
  const receipts = Array.isArray(wallet?.nativeReceipts) ? wallet.nativeReceipts : [];
  const claims = new Map();
  for (const row of receipts) {
    const entry = claims.get(row.claimId) ?? { claimId: row.claimId, count: 0, bytes: 0 };
    entry.count += 1;
    entry.bytes += row.byteCount;
    claims.set(row.claimId, entry);
  }
  return {
    count: receipts.length,
    bytes: receipts.reduce((sum, row) => sum + row.byteCount, 0),
    claims: [...claims.values()],
  };
}

/** Decodes a native receipt's base64 payload for a download. */
export function decodeNativeReceipt(receipt) {
  const binary = atob(receipt?.data ?? '');
  const bytes = new Uint8Array(binary.length);
  for (let index = 0; index < binary.length; index++) bytes[index] = binary.charCodeAt(index);
  return bytes;
}

export function isPosted(transaction, now = Date.now()) {
  return transaction.dateTime !== null && transaction.dateTime <= now;
}

// Sum each currency independently. Fixed-point input avoids floating point accumulation.
const fraction = 100000000n;
export function minor(value) {
  const [whole, decimals = ''] = amount(value).split('.');
  return BigInt(whole) * fraction + BigInt(decimals.padEnd(8, '0').slice(0, 8)) +
    (decimals[8] >= '5' ? 1n : 0n);
}
const moneyFormats = new Map();

export function money(value, currency) {
  if (!moneyFormats.has(currency)) {
    const { maximumFractionDigits: places } = new Intl.NumberFormat(undefined, { style: 'currency', currency }).resolvedOptions();
    const amountFormat = new Intl.NumberFormat(undefined, { minimumFractionDigits: places, maximumFractionDigits: places });
    const digits = new Intl.NumberFormat(undefined, { useGrouping: false });
    moneyFormats.set(currency, { places, amountFormat, digits });
  }
  const { places, amountFormat, digits } = moneyFormats.get(currency);
  const factor = 10n ** BigInt(8 - places);
  const unit = 10n ** BigInt(places);
  const magnitude = value < 0n ? -value : value;
  const rounded = (magnitude + factor / 2n) / factor;
  const whole = rounded / unit;
  const signedWhole = value < 0n ? whole === 0n ? -0 : -whole : whole;
  const decimals = String(rounded % unit).padStart(places, '0');
  return amountFormat.formatToParts(signedWhole).map(part => part.type === 'fraction'
    ? Array.from(decimals, digit => digits.format(Number(digit))).join('')
    : part.value).join('') + '\u00a0' + currency;
}

export function balances(wallet, now = Date.now()) {
  const totals = new Map(wallet.accounts.map(account => [account.id, 0n]));
  for (const row of wallet.transactions) {
    if (!isPosted(row, now) || row.needsReview) continue;
    const value = minor(row.amount);
    totals.set(row.accountId, totals.get(row.accountId) + (row.type === 'INCOME' ? value : -value));
    if (row.type === 'TRANSFER') totals.set(row.toAccountId, totals.get(row.toAccountId) + minor(row.toAmount));
  }
  return totals;
}
