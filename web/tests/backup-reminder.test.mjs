import { test } from 'node:test';
import assert from 'node:assert/strict';
import { autoBackupDue, backupDay, backupDue } from '../src/backup-reminder.js';
import { blankWallet } from '../src/wallet.js';

const wallet = { ...blankWallet(), accounts: [{ id: 'account' }] };
const now = backupDay * 5;
const email = 'test@example.com';

test('only unprotected wallet versions need a reminder', () => {
  assert.equal(backupDue(blankWallet(), 'stamp', {}, now), false);
  assert.equal(backupDue(wallet, 'stamp', {}, now), true);
  assert.equal(backupDue(wallet, 'stamp', { fileBackup: { stamp: 'old' } }, now), true);
  assert.equal(backupDue(wallet, 'stamp', { fileBackup: { stamp: 'stamp' } }, now), false);
  assert.equal(backupDue(wallet, 'stamp', { driveBackup: { stamp: 'stamp' } }, now), false);
  assert.equal(backupDue(wallet, 'stamp', { backupSnoozeUntil: now + 1 }, now), false);
  assert.equal(backupDue(wallet, 'stamp', { backupSnoozeUntil: now }, now), true);
});

test('automatic backup requires the opted-in account and a changed wallet outside the last upload window', () => {
  assert.equal(autoBackupDue(wallet, 'stamp', {}, email, now), false);
  assert.equal(autoBackupDue(wallet, 'stamp', { autoDriveEmail: email }, 'different@example.com', now), false);
  assert.equal(autoBackupDue(wallet, 'stamp', { autoDriveEmail: email }, email, now), true);
  const prefs = { autoDriveEmail: email, driveBackup: { email, at: now, stamp: 'stamp' } };
  assert.equal(autoBackupDue(wallet, 'new', prefs, email, now + 1), false);
  assert.equal(autoBackupDue(wallet, 'stamp', prefs, email, now + backupDay), false);
  assert.equal(autoBackupDue(wallet, 'new', prefs, email, now + backupDay), true);
});
