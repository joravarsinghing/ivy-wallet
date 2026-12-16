const database = new Promise((resolve, reject) => {
  const request = indexedDB.open('JvyWalletWeb', 1);
  request.onupgradeneeded = () => request.result.createObjectStore('data');
  request.onsuccess = () => resolve(request.result);
  request.onerror = () => reject(request.error);
});

export class WalletChangedError extends Error {}

export async function loadWallet() {
  const db = await database;
  return new Promise((resolve, reject) => {
    const tx = db.transaction('data', 'readonly');
    const store = tx.objectStore('data');
    const wallet = store.get('wallet');
    const revision = store.get('walletRevision');
    const sync = store.get('sync');
    const stamp = store.get('walletStamp');
    tx.oncomplete = () => resolve({ wallet: wallet.result, revision: revision.result ?? 0, sync: sync.result, stamp: stamp.result ?? (wallet.result ? "legacy-" + (revision.result ?? 0) : null) });
    tx.onabort = () => reject(tx.error ?? new Error('The wallet could not be read.'));
  });
}

export async function saveWallet(wallet, expectedRevision, sync, contentChanged = true) {
  const db = await database;
  return new Promise((resolve, reject) => {
    const tx = db.transaction('data', 'readwrite');
    const store = tx.objectStore('data');
    const revision = store.get('walletRevision');
    const priorStamp = store.get('walletStamp');
    let stamp;
    let conflict = false;
    priorStamp.onsuccess = () => {
      if ((revision.result ?? 0) !== expectedRevision) {
        conflict = true;
        tx.abort();
        return;
      }
      stamp = contentChanged ? Array.from(crypto.getRandomValues(new Uint8Array(16)),
        byte => byte.toString(16).padStart(2, '0')).join('') : priorStamp.result ?? 'legacy-' + expectedRevision;
      store.put(stamp, 'walletStamp');
      store.put(wallet, 'wallet');
      if (sync !== undefined) store.put(sync, 'sync');
      store.put(expectedRevision + 1, 'walletRevision');
    };
    tx.oncomplete = () => resolve({ revision: expectedRevision + 1, stamp });
    tx.onabort = () => reject(conflict ? new WalletChangedError() : tx.error ?? new Error('The save was interrupted.'));
  });
}
