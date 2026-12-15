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
    tx.oncomplete = () => resolve({ wallet: wallet.result, revision: revision.result ?? 0 });
    tx.onabort = () => reject(tx.error ?? new Error('The wallet could not be read.'));
  });
}

export async function saveWallet(wallet, expectedRevision) {
  const db = await database;
  return new Promise((resolve, reject) => {
    const tx = db.transaction('data', 'readwrite');
    const store = tx.objectStore('data');
    const revision = store.get('walletRevision');
    let conflict = false;
    revision.onsuccess = () => {
      if ((revision.result ?? 0) !== expectedRevision) {
        conflict = true;
        tx.abort();
        return;
      }
      store.put(wallet, 'wallet');
      store.put(expectedRevision + 1, 'walletRevision');
    };
    tx.oncomplete = () => resolve(expectedRevision + 1);
    tx.onabort = () => reject(conflict ? new WalletChangedError() : tx.error ?? new Error('The save was interrupted.'));
  });
}
