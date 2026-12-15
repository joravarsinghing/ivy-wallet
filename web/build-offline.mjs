import { readdir, readFile, writeFile } from 'node:fs/promises';
import { createHash } from 'node:crypto';
import { addContentPolicy } from './build-policy.mjs';

const index = await readFile('dist/index.html', 'utf8');
await writeFile('dist/index.html', addContentPolicy(index));

const assets = [
  ...((await readdir('dist', { withFileTypes: true })).filter(file => file.isFile() && file.name !== 'sw.js').map(file => file.name)),
  ...(await readdir('dist/assets')).map(name => 'assets/' + name),
].sort();
const hash = createHash('sha256');
for (const file of assets) hash.update(await readFile('dist/' + file));
const revision = hash.digest('hex').slice(0, 12);

await writeFile('dist/sw.js', `
const cachePrefix = 'jvy-wallet-web:' + self.registration.scope + ':';
const cacheName = cachePrefix + ${JSON.stringify(revision)};
const files = ${JSON.stringify(assets.map(file => './' + file))};
self.addEventListener('install', event => event.waitUntil(caches.open(cacheName).then(cache => cache.addAll(files))));
self.addEventListener('activate', event => event.waitUntil(caches.keys().then(keys =>
  Promise.all(keys.filter(key => key.startsWith(cachePrefix) && key !== cacheName).map(key => caches.delete(key))))));
self.addEventListener('fetch', event => {
  if (event.request.method !== 'GET' || !event.request.url.startsWith(self.registration.scope)) return;
  const url = new URL(event.request.url);
  const relative = (url.origin + url.pathname).slice(self.registration.scope.length);
  const shell = event.request.mode === 'navigate' && (relative === '' || relative === 'index.html');
  if (!shell && !files.includes('./' + relative)) return;
  event.respondWith(caches.open(cacheName).then(cache =>
    cache.match(shell ? './index.html' : event.request)
      .then(response => response || fetch(event.request))));
});
`);
