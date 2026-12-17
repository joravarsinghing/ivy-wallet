import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import test from 'node:test';
import { strToU8, zipSync } from 'fflate';
import { balances, blankWallet, minor, normalizeWallet, readWalletFile } from '../src/wallet.js';

const fixture = name => readFile(new URL('../../artifacts/fixtures/John_Doe_Jvy_Backup.' + name, import.meta.url));

test('production Android fixture decodes from UTF-16 JSON and ZIP', async () => {
  const json = readWalletFile(await fixture('json'));
  const zip = readWalletFile(await fixture('zip'));
  assert.equal(json.currency, 'AED');
  assert.equal(json.accounts.length, 6);
  assert.equal(json.transactions.length, 34);
  assert.deepEqual(json.accounts, zip.accounts);
  assert.deepEqual(json.transactions, zip.transactions);
  assert.ok(json.androidSource.includes('plannedPaymentRules'));
  assert.deepEqual(readWalletFile(strToU8(JSON.stringify(json))), json);
});

test('posted amounts respect currency, dates, deleted records and transfer legs', () => {
  const wallet = normalizeWallet({ ...blankWallet(), currency: 'USD', accounts: [
    { id: 'u', name: 'US cash', currency: 'USD' }, { id: 'e', name: 'Euro cash', currency: 'EUR' },
  ], transactions: [
    { id: 'income', type: 'INCOME', accountId: 'u', amount: '0.3', dateTime: 9 },
    { id: 'transfer', type: 'TRANSFER', accountId: 'u', toAccountId: 'e', amount: '0.1', toAmount: '0.09', dateTime: 10 },
    { id: 'future', type: 'INCOME', accountId: 'u', amount: '100', dateTime: 12 },
    { id: 'planned', type: 'INCOME', accountId: 'u', amount: '100', dateTime: null, dueDate: 8 },
    { id: 'deleted', type: 'INCOME', accountId: 'u', amount: '100', dateTime: 9, isDeleted: true },
    { id: 'missingFx', type: 'TRANSFER', accountId: 'u', toAccountId: 'e', amount: '7', dateTime: 10 },
  ] });
  assert.equal(balances(wallet, 11).get('u'), minor('0.2'));
  assert.equal(balances(wallet, 11).get('e'), minor('0.09'));
  assert.equal(wallet.transactions.find(tx => tx.id === 'missingFx').needsReview, true);
});

test('rejects unrelated JSON, unknown archives and duplicate records', () => {
  assert.throws(() => readWalletFile(strToU8('{"hello":true}')), /Choose a Jvy/);
  assert.throws(() => readWalletFile(zipSync({ 'anything.txt': strToU8('{}') })), /missing its JSON backup/);
  assert.throws(() => normalizeWallet({ ...blankWallet(), accounts: [{ id: 'a' }, { id: 'a' }] }), /duplicate accounts/);
});

test('web reimbursement backups preserve evidence and leave ledger balances alone', () => {
  const source = {
    ...blankWallet(),
    currency: 'AED',
    accounts: [{ id: 'cash', name: 'Cash', currency: 'AED' }],
    claims: [{ id: 'claim', title: 'Train fare', payer: 'Example Company', amount: '45.25',
      currency: 'AED', expenseDate: '2026-12-14', status: 'received',
      evidence: [{ id: 'file', name: 'renamed.pdf', mime: 'application/pdf', data: 'JVBERg==' }] }],
  };
  const backup = readWalletFile(strToU8(JSON.stringify(source)));
  assert.equal(backup.claims[0].evidence[0].name, 'renamed.pdf');
  assert.equal(backup.claims[0].evidence[0].data, 'JVBERg==');
  assert.equal(balances(backup).get('cash'), 0n);
  source.claims[0].evidence[0].name = 'folder/incorrect.pdf';
  assert.throws(() => normalizeWallet(source), /evidence file is invalid/);
});

test('normalization rejects unusable IDs and invalid currency or date input', () => {
  assert.throws(() => normalizeWallet({ ...blankWallet(), currency: ['AED'] }), /currency/);
  assert.throws(() => normalizeWallet({ ...blankWallet(), currency: 'AED',
    accounts: [{ id: '\ud800', name: 'Invalid identifier' }] }), /ID/);
  assert.throws(() => normalizeWallet({ ...blankWallet(), claims: [{
    id: 'claim', amount: '10', currency: 'AED', expenseDate: '2026-02-30',
  }] }), /date/);
});

test('amounts retain the last cent when totals grow beyond safe floating-point precision', async () => {
  const { money } = await import('../src/wallet.js');
  const large = 900719925474099301000000n;
  assert.equal(money(large, 'USD').replace(/[^0-9]/g, ''), '900719925474099301');
  assert.equal(money(minor('1.2345'), 'KWD').replace(/[^0-9]/g, ''), '1235');
  assert.match(money(-minor('0.005'), 'USD'), /0[.,]01/);
});

test('claim CSV quotes user text as spreadsheet text', async () => {
  const { csvCell } = await import('../src/claims.js');
  assert.equal(csvCell('  +123'), "\"'  +123\"");
  assert.equal(csvCell('＠example'), "\"'＠example\"");
  assert.equal(csvCell('Travel, lunch'), '"Travel, lunch"');
});

test('legacy blank account currency inherits the backup currency and exponent amounts expand', async () => {
  const { normalizeWallet, supportedAccountCurrency } = await import('../src/wallet.js');
  const wallet = normalizeWallet({
    settings: [{ currency: 'AED' }], accounts: [{ id: 'cash', currency: '  ' }],
    transactions: [{ id: 'literal', accountId: 'cash', type: 'INCOME', amount: '1.25e2' }],
  });
  assert.equal(wallet.accounts[0].currency, 'AED');
  assert.equal(wallet.transactions[0].amount, '125');
  assert.equal(supportedAccountCurrency('ZZZ', ['AED', 'EUR']), false);
  assert.equal(supportedAccountCurrency('EUR', ['AED', 'EUR']), true);
});

test('cash flow excludes adjustments and settlement repayments and subtracts only the allocated deposit', async () => {
  const { normalizeWallet } = await import('../src/wallet.js');
  const { cashFlow } = await import('../src/dashboard.js');
  const rows = [['adjust', 'Adjust balance', 500], ['repay', 'Repaid', 25], ['deposit', 'Deposit', 100]];
  const backup = {
    settings: [{ currency: 'AED' }], accounts: [{ id: 'cash', currency: 'AED' }],
    transactions: rows.map(([id, title, amount]) => ({ id, title, amount, accountId: 'cash', type: 'INCOME', dateTime: 1000 })),
    settlements: [{ currency: 'AED', kind: 'REIMBURSEMENT', balances: [{ from: 'Company', to: null,
      payments: [{ transactionId: 'repay', amount: 2500 }, { transactionId: 'deposit', amount: 4000, allocated: true }] }] }],
  };
  const wallet = normalizeWallet(backup, JSON.stringify(backup));
  assert.equal(cashFlow(wallet).get('AED').income, 6000000000n);
});
