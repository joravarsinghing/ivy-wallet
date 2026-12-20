import assert from 'node:assert/strict';
import test from 'node:test';
import { strToU8, zipSync } from 'fflate';
import {
  balances, decodeNativeReceipt, minor, nativeReceiptSummary, normalizeWallet, readWalletFile,
} from '../src/wallet.js';

const claimId = '11111111-1111-4111-8111-111111111111';
const otherClaimId = '33333333-3333-4333-8333-333333333333';
const receiptId = '22222222-2222-4222-8222-222222222222';
const secondReceiptId = '44444444-4444-4444-8444-444444444444';
const pdf = strToU8('%PDF-1.4 receipt');
const base64 = value => Buffer.from(value).toString('base64');
const receiptUuid = index => '00000000-0000-4000-8000-' + String(index).padStart(12, '0');
const receiptPath = (name = 'receipt.pdf', claim = claimId, receipt = receiptId) =>
  `reimbursement-receipts/${claim}/${receipt}.${name.slice(name.lastIndexOf('.') + 1)}`;

function source(overrides = {}) {
  return {
    settings: [{ currency: 'AED' }],
    accounts: [{ id: 'cash', name: 'Cash', currency: 'AED' }],
    transactions: [{ id: 'income', type: 'INCOME', accountId: 'cash', amount: '10', dateTime: 1 }],
    settlements: [{ id: claimId }],
    jvyBackupVersion: 1,
    reimbursementReceipts: [{ claimId, receiptId, name: 'receipt.pdf', byteCount: pdf.length }],
    ...overrides,
  };
}

function walletZip(files = {}, data = source()) {
  return zipSync({ 'JvyWallet_Backup.json': strToU8(JSON.stringify(data)), ...files });
}

const validFiles = { [receiptPath()]: pdf };
const imported = () => readWalletFile(walletZip(validFiles));

test('Android ZIP receipts are preserved without touching balances', () => {
  const wallet = imported();
  assert.deepEqual(wallet.nativeReceipts, [{
    claimId, receiptId, name: 'receipt.pdf', mime: 'application/pdf', byteCount: pdf.length, data: base64(pdf),
  }]);
  assert.equal(balances(wallet, 2).get('cash'), minor('10'));
  assert.deepEqual(decodeNativeReceipt(wallet.nativeReceipts[0]), pdf);
  assert.deepEqual(nativeReceiptSummary(wallet), {
    count: 1, bytes: pdf.length, claims: [{ claimId, count: 1, bytes: pdf.length }],
  });
  assert.deepEqual(JSON.parse(JSON.stringify(wallet)).nativeReceipts, wallet.nativeReceipts);
});

test('old ZIP backups without receipts still normalize with an empty receipt list', () => {
  const wallet = readWalletFile(walletZip({ 'notes.txt': strToU8('ignored') },
    source({ jvyBackupVersion: 0, reimbursementReceipts: [] })));
  assert.deepEqual(wallet.nativeReceipts, []);
  assert.equal(balances(wallet, 2).get('cash'), minor('10'));
});

test('receipt metadata is read from UTF-16 Android JSON inside a ZIP', () => {
  const text = JSON.stringify(source());
  const json = new Uint8Array(Buffer.concat([Buffer.from([0xff, 0xfe]), Buffer.from(text, 'utf16le')]));
  const wallet = readWalletFile(zipSync({ 'JvyWallet_Backup.json': json, [receiptPath()]: pdf }));
  assert.equal(wallet.nativeReceipts[0].data, base64(pdf));
  assert.equal(wallet.currency, 'AED');
});

test('web backup JSON round-trips native receipts with and without Android source data', () => {
  const wallet = imported();
  const withClaim = normalizeWallet({
    ...wallet,
    claims: [{ id: 'claim', title: 'Train', payer: '', amount: '12.50', currency: 'AED',
      expenseDate: '2026-12-14', status: 'draft',
      evidence: [{ id: 'file', name: 'ticket.pdf', mime: 'application/pdf', data: 'JVBERg==' }] }],
  });
  const saved = readWalletFile(strToU8(JSON.stringify(withClaim)));
  assert.deepEqual(saved.nativeReceipts, wallet.nativeReceipts);
  assert.equal(saved.claims[0].evidence[0].data, 'JVBERg==');
  assert.equal(saved.androidSource, wallet.androidSource);
  assert.deepEqual(normalizeWallet(saved).nativeReceipts, wallet.nativeReceipts);
  assert.deepEqual(normalizeWallet({ ...wallet, androidSource: null }).nativeReceipts, wallet.nativeReceipts);
});

test('web stored receipts must still belong to an Android source claim when settlements exist', () => {
  const wallet = imported();
  assert.throws(() => normalizeWallet({
    ...wallet, nativeReceipts: [{ ...wallet.nativeReceipts[0], claimId: otherClaimId }],
  }), /claim/);
});

test('ZIP receipt metadata must match claims, entries and byte counts', () => {
  const rejects = (pattern, files, data = source()) =>
    assert.throws(() => readWalletFile(walletZip(files, data)), pattern);
  rejects(/claim/, {}, source({ settlements: [{ id: otherClaimId }] }));
  rejects(/missing a receipt/, {}, source());
  rejects(/unexpected receipt/, {
    ...validFiles, [receiptPath('extra.pdf', claimId, secondReceiptId)]: pdf,
  }, source());
  rejects(/damaged or incomplete/, validFiles,
    source({ reimbursementReceipts: [{ claimId, receiptId, name: 'receipt.pdf', byteCount: pdf.length + 1 }] }));
  const meta = { claimId, receiptId, name: 'receipt.pdf', byteCount: pdf.length };
  rejects(/same receipt/, {}, source({ reimbursementReceipts: [meta, { ...meta }] }));
  rejects(/ID/, {}, source({ reimbursementReceipts: [{ ...meta, claimId: 'not-a-uuid' }] }));
});

test('ZIP receipt archives reject unsafe entry paths', () => {
  for (const path of [
    `reimbursement-receipts\\${claimId}\\${receiptId}.pdf`,
    `/reimbursement-receipts/${claimId}/${receiptId}.pdf`,
    `reimbursement-receipts/${claimId}/../${receiptId}.pdf`,
    `reimbursement-receipts/${claimId}/\u0000${receiptId}.pdf`,
    `reimbursement-receipts/${claimId}/./${receiptId}.pdf`,
  ]) {
    assert.throws(() => readWalletFile(zipSync({
      'JvyWallet_Backup.json': strToU8(JSON.stringify(source())), [path]: pdf,
    })), /unsafe|invalid file path/, path);
  }
});

test('ZIP receipt metadata enforces versions, names and size budgets', () => {
  const rejects = (pattern, data) =>
    assert.throws(() => readWalletFile(walletZip({}, data)), pattern);
  rejects(/version/, source({ jvyBackupVersion: 2 }));
  rejects(/version/, source({ jvyBackupVersion: -1 }));
  rejects(/version 1/, source({ jvyBackupVersion: 0 }));
  for (const name of ['receipt.txt', 'receipt.PDF', '../receipt.pdf']) {
    rejects(/unsupported|separator|name/, source({
      reimbursementReceipts: [{ claimId, receiptId, name, byteCount: pdf.length }],
    }));
  }
  rejects(/15 MB/, source({
    reimbursementReceipts: [{ claimId, receiptId, name: 'receipt.pdf', byteCount: 16 * 1024 * 1024 }],
  }));
  const heavy = Array.from({ length: 3 }, (_, index) => ({
    claimId, receiptId: receiptUuid(index), name: `receipt-${index}.pdf`, byteCount: 11 * 1024 * 1024,
  }));
  rejects(/32 MB/, source({ reimbursementReceipts: heavy }));
  const crowded = Array.from({ length: 21 }, (_, index) => ({
    claimId, receiptId: receiptUuid(index), name: `receipt-${index}.pdf`, byteCount: 1,
  }));
  rejects(/20/, source({ reimbursementReceipts: crowded }));
});

test('plain JSON with receipt metadata is rejected because attachments are not embedded', () => {
  assert.throws(() => readWalletFile(strToU8(JSON.stringify(source()))), /ZIP/);
});

test('stored web receipts validate base64, mime, duplicates and budgets', () => {
  const wallet = imported();
  const receipt = wallet.nativeReceipts[0];
  const invalid = rows => assert.throws(() => normalizeWallet({ ...wallet, nativeReceipts: rows }), /invalid|damaged|same receipt|15 MB|32 MB|20/);
  invalid([{ ...receipt, data: 'not base64!' }]);
  invalid([{ ...receipt, byteCount: receipt.byteCount + 1 }]);
  invalid([{ ...receipt, mime: 'image/png' }]);
  invalid([receipt, { ...receipt }]);
  invalid([{ ...receipt, byteCount: 16 * 1024 * 1024 }]);
  invalid([1, 2, 3].map((_, index) => ({
    ...receipt, receiptId: receiptUuid(index), byteCount: 11 * 1024 * 1024,
  })));
  invalid(Array.from({ length: 21 }, (_, index) => ({
    ...receipt, receiptId: receiptUuid(index), name: `receipt-${index}.pdf`, byteCount: 1,
  })));
});
