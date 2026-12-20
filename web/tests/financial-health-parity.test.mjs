import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import test from 'node:test';
import { cashFlow } from '../src/dashboard.js';
import { blankWallet, minor, normalizeWallet } from '../src/wallet.js';

const fixture = new URL('../../artifacts/fixtures/financial-health-posted-surplus.tsv', import.meta.url);

test('posted single-currency surplus matches the Android domain fixture', async () => {
  const rows = (await readFile(fixture, 'utf8')).trim().split(/\r?\n/).slice(1);
  for (const row of rows) {
    const [profile, income, expenses, surplus] = row.split('\t');
    const wallet = normalizeWallet({
      ...blankWallet(),
      currency: 'AED',
      accounts: [{ id: 'cash', name: 'Cash', currency: 'AED' }],
      transactions: [
        { id: 'income', type: 'INCOME', amount: income, accountId: 'cash', dateTime: 10 },
        { id: 'expenses', type: 'EXPENSE', amount: expenses, accountId: 'cash', dateTime: 20 },
      ],
    });
    const totals = cashFlow(wallet, 0, 30).get('AED');
    const expected = surplus.startsWith('-') ? -minor(surplus.slice(1)) : minor(surplus);
    assert.equal(totals.income - totals.expense, expected, profile);
  }
});
