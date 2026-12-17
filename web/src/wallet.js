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

export const blankWallet = () => ({ type, currency: null, name: '', accounts: [], categories: [], transactions: [], claims: [], androidSource: null });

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

export function readWalletFile(buffer) {
  let bytes = new Uint8Array(buffer);
  requireValid(bytes.byteLength > 0 && bytes.byteLength <= limit, 'Choose a backup under 64 MB.');
  if (bytes[0] === 0x50 && bytes[1] === 0x4b) {
    let name;
    let entries = 0;
    const content = unzipSync(bytes, {
      filter(entry) {
        requireValid(++entries <= 512, 'The backup archive contains too many entries.');
        if (!entry.name.toLowerCase().endsWith('.json')) return false;
        requireValid(!name && entry.originalSize > 0 && entry.originalSize <= zipLimit,
          'The archive must contain one JSON backup under 24 MB.');
        name = entry.name;
        return true;
      },
    });
    bytes = name && Object.hasOwn(content, name) ? content[name] : null;
    requireValid(bytes?.byteLength > 0 && bytes.byteLength <= zipLimit, 'The archive is missing its JSON backup.');
  }
  const text = decode(bytes);
  let parsed;
  try { parsed = JSON.parse(text); } catch { throw new Error('This file does not contain readable Jvy backup data.'); }
  return normalizeWallet(parsed, text);
}

export function normalizeWallet(value, rawAndroid = null) {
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
  return {
    type, currency: currency ?? null, name: label(web ? value.name : value.settings?.[0]?.name, ''),
    accounts, categories, transactions: active, claims,
    ...(web && value.cashFlow ? { cashFlow: value.cashFlow } : {}),
    androidSource: web ? typeof value.androidSource === 'string' ? value.androidSource : null : rawAndroid,
  };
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
