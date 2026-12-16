import { test } from 'node:test';
import assert from 'node:assert/strict';
import { blankWallet } from '../src/wallet.js';

globalThis.location = new URL('https://wallet.example');
const { mergeLedger, walletWithLedger, webLedger } = await import('../src/sync.js');

const account = { id: 'account', name: 'Checking', color: 0, currency: 'AED', orderNum: 0 };
const purchase = (id, amount) => ({ id, accountId: account.id, title: id, type: 'EXPENSE', amount, dateTime: 1000 });
const ledger = transactions => ({ currency: 'AED', accounts: [account], categories: [], transactions });

test('merges independent offline transactions and preserves remote deletions', () => {
  const one = purchase('one', 12);
  const two = purchase('two', 15);
  const three = purchase('three', 18);
  const result = mergeLedger(ledger([one]), ledger([one, two]), ledger([three]));
  assert.deepEqual(result.conflicts, []);
  assert.deepEqual(result.ledger, ledger([three, two]));
});

test('conflicting amounts require an explicit choice and compare regardless of JSON key order', () => {
  const original = ledger([purchase('entry', 10)]);
  const local = ledger([purchase('entry', 12)]);
  const remote = ledger([purchase('entry', 15)]);
  const result = mergeLedger(original, local, remote);
  assert.equal(result.conflicts.length, 1);
  assert.deepEqual(mergeLedger(original, local, remote, { 'transactions/entry': 'remote' }).ledger, remote);
  const reordered = ledger([{ amount: 12, ...local.transactions[0] }]);
  assert.deepEqual(mergeLedger(original, local, reordered).conflicts, []);
});

test('browser ledger keeps Android-only transaction metadata intact', () => {
  const snapshot = ledger([{ ...purchase('entry', 8), recurringRuleId: 'native-only', dueDate: null }]);
  const wallet = walletWithLedger(blankWallet(), snapshot);
  assert.deepEqual(webLedger(wallet, snapshot), snapshot);
  const added = { ...wallet, transactions: [...wallet.transactions, {
    ...wallet.transactions[0], local: true, id: 'web-entry', amount: '18.50',
  }] };
  const synced = webLedger(added, snapshot);
  assert.equal(synced.transactions[1].amount, 18.5);
  assert.equal(walletWithLedger(added, synced).transactions[1].local, true);
});

test('web-owned wallets keep decimal strings and editable transactions across browsers', () => {
  const base = ledger([]);
  const wallet = walletWithLedger(blankWallet(), base, true);
  const precise = '123456789012.98765432';
  const changed = {
    ...wallet, transactions: [{ ...purchase('web-entry', precise), description: '', local: true }],
  };
  const snapshot = webLedger(changed, base, true);
  assert.equal(snapshot.transactions[0].amount, precise);
  const other = walletWithLedger(blankWallet(), snapshot, true);
  assert.equal(other.transactions[0].local, true);
  assert.equal(other.transactions[0].amount, precise);
});
