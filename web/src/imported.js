import { minor } from './wallet.js';

export function importedData(source) {
  try { return JSON.parse(source) ?? {}; }
  catch { return {}; }
}

export function importedRows(data, key) {
  return Array.isArray(data?.[key]) ? data[key].filter(row => row && typeof row === 'object' && row.isDeleted !== true) : [];
}

export function decimalMinor(value) {
  try {
    const text = String(value);
    return text.startsWith('-') ? -minor(text.slice(1)) : minor(text);
  } catch { return null; }
}

export function settlementMinor(value, currency) {
  if (!Number.isSafeInteger(value) || !/^[A-Z]{3}$/.test(currency)) return null;
  const places = new Intl.NumberFormat('en', { style: 'currency', currency }).resolvedOptions().maximumFractionDigits;
  return BigInt(value) * 10n ** BigInt(8 - places);
}

export function outstanding(balance) {
  if (!balance || !Number.isSafeInteger(balance.amount)) return null;
  const payments = balance.payments ?? [];
  if (!Array.isArray(payments) || payments.some(payment => !Number.isSafeInteger(payment?.amount))) return null;
  return payments.reduce((left, payment) => left - payment.amount, balance.amount);
}

export function sourceDate(value) {
  if (typeof value !== 'string' && typeof value !== 'number') return null;
  const parsed = typeof value === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(value)
    ? Date.parse(value + 'T12:00:00') : new Date(value).getTime();
  return Number.isFinite(parsed) ? parsed : null;
}
