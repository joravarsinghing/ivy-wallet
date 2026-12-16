export const backupDay = 24 * 60 * 60 * 1000;

export function hasWalletData(wallet) {
  return Boolean(wallet.accounts.length || wallet.categories.length || wallet.transactions.length ||
    wallet.claims.length || wallet.androidSource);
}

export function backupDue(wallet, stamp, preferences, now = Date.now()) {
  return Boolean(stamp && hasWalletData(wallet) && preferences.fileBackup?.stamp !== stamp &&
    preferences.driveBackup?.stamp !== stamp && !(preferences.backupSnoozeUntil > now));
}

export function autoBackupDue(wallet, stamp, preferences, email, now = Date.now()) {
  if (!stamp || !hasWalletData(wallet) || !email || preferences.autoDriveEmail !== email) return false;
  const saved = preferences.driveBackup;
  return saved?.email !== email || (saved.stamp !== stamp && !(saved.at + backupDay > now));
}
