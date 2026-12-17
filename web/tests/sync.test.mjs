import { test } from 'node:test';
import assert from 'node:assert/strict';
import { blankWallet } from '../src/wallet.js';

globalThis.location = new URL('https://wallet.example');
const { heldProtectedTransactions, mergeLedger, missingLedgerReferences, reassignLedgerReferences, rejectedSyncAccounts, walletWithLedger, webLedger } = await import('../src/sync.js');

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

test('orphaned offline entries are held for reassignment, including both transfer legs and categories', () => {
  const alternate = { ...account, id: 'replacement' };
  const other = { ...account, id: 'other' };
  const base = { ...ledger([]), accounts: [account, alternate, other], categories: [{ id: 'removed', name: 'Old', color: 0 }] };
  const legacy = { ...purchase('legacy', 3), accountId: 'missing' };
  const old = { ...base, transactions: [legacy] };
  for (const fields of [['accountId'], ['toAccountId'], ['categoryId']]) {
    const field = fields[0];
    const expense = { ...purchase('pending', 12), accountId: field === 'accountId' ? account.id : other.id };
    if (field === 'toAccountId') Object.assign(expense, { type: 'TRANSFER', toAccountId: account.id, toAmount: 12 });
    if (field === 'categoryId') expense.categoryId = 'removed';
    const local = { ...old, transactions: [...old.transactions, expense] };
    const remote = { ...old, accounts: [alternate, other], categories: [] };
    const merged = mergeLedger(old, local, remote).ledger;
    const problems = missingLedgerReferences(merged, remote);
    assert.deepEqual(problems, [{ row: expense, fields }]);
    const repaired = reassignLedgerReferences(merged, local, remote, problems, {
      [`reference/pending/${field}`]: field === 'categoryId' ? 'uncategorized' : alternate.id,
    });
    assert.deepEqual(missingLedgerReferences(repaired, remote), []);
    assert.equal(repaired.transactions.find(row => row.id === expense.id).amount, 12);
    assert.equal(repaired.transactions.filter(row => row.id === expense.id).length, 1);
  }
});

test('a later Android claim holds a browser edit while another expense can publish', () => {
  const original = purchase('linked', 10);
  const draft = purchase('linked', 14);
  const another = purchase('unrelated', 20);
  const base = ledger([original]);
  const local = ledger([draft, another]);
  const remote = { ...base, protectedTransactionIds: [original.id], supportedCurrencies: ['AED', 'EUR'] };
  assert.deepEqual(heldProtectedTransactions(local, remote, new Set([draft.id])), [draft]);
  const merged = mergeLedger(base, local, remote);
  assert.deepEqual(merged.conflicts, []);
  assert.deepEqual(merged.ledger.transactions, [original, another]);
  assert.equal(walletWithLedger({ ...blankWallet(), transactions: [{ ...draft, local: true }] },
    merged.ledger).transactions[0].local, false);
  const invalid = { ...merged.ledger, accounts: [...merged.ledger.accounts, { ...account, id: 'invalid', currency: 'ZZZ' }] };
  assert.deepEqual(rejectedSyncAccounts(invalid, remote).map(row => row.id), ['invalid']);
});
