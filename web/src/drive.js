const api = 'https://www.googleapis.com';
const clientId = import.meta.env.VITE_JVY_GOOGLE_WEB_CLIENT_ID;
const validFileId = id => typeof id === 'string' && /^[A-Za-z0-9_-]{1,256}$/.test(id);
const digestSha256 = async data => Array.from(new Uint8Array(await crypto.subtle.digest('SHA-256', data)),
  byte => byte.toString(16).padStart(2, '0')).join('');
const driveScope = 'https://www.googleapis.com/auth/drive.file';
export const driveAvailable = Boolean(clientId) && (location.protocol === 'https:' ||
  location.protocol === 'http:' && ['localhost', '127.0.0.1'].includes(location.hostname));
let loading;
let session;

function loadGoogle() {
  if (window.google?.accounts?.oauth2) return Promise.resolve();
  if (!loading) loading = new Promise((resolve, reject) => {
    const script = document.createElement('script');
    script.src = 'https://accounts.google.com/gsi/client';
    script.async = true;
    const timeout = setTimeout(() => fail(), 15000);
    function fail() {
      clearTimeout(timeout);
      script.remove();
      reject(new Error('Couldn’t load Google sign-in. Your connection or privacy settings may be blocking it.'));
    }
    script.onload = () => {
      clearTimeout(timeout);
      if (window.google?.accounts?.oauth2) resolve();
      else fail();
    };
    script.onerror = fail;
    document.head.append(script);
  }).catch(error => { loading = undefined; throw error; });
  return loading;
}

export function driveAccount() {
  if (session && Date.now() >= session.expires) session = undefined;
  return session?.email;
}

export function closeDriveSession() { session = undefined; }

async function request(path, token, options) {
  const response = await fetch(api + path, {
    ...options,
    headers: { ...options?.headers, Authorization: 'Bearer ' + token },
    redirect: 'error',
    signal: AbortSignal.timeout(45000),
    cache: 'no-store',
  });
  if (!response.ok) {
    if (response.status === 401) {
      closeDriveSession();
      throw new Error('Your Drive session expired. Connect again to continue.');
    }
    if (response.status === 403) throw new Error('Google refused Drive access. Check the project and account permissions.');
    throw new Error('Drive couldn’t complete this request. Check your connection and try again.');
  }
  return response;
}

export function prepareDrive() {
  return driveAvailable ? loadGoogle() : Promise.reject(new Error('Open the configured HTTPS app to connect Google Drive.'));
}

export async function connectDrive() {
  if (!driveAvailable || !window.google?.accounts?.oauth2) throw new Error('Google sign-in is still loading. Try again.');
  const result = await new Promise((resolve, reject) => {
    const timeout = setTimeout(() => fail(), 60_000);
    function fail(message = 'Google sign-in did not finish. Try connecting again.') {
      clearTimeout(timeout);
      reject(new Error(message));
    }
    try {
      const client = window.google.accounts.oauth2.initTokenClient({
        client_id: clientId, scope: driveScope,
        callback: response => {
          clearTimeout(timeout);
          if (response.error) fail('Google Drive access was cancelled or declined.');
          else resolve(response);
        },
        error_callback: error => fail(error?.type === 'popup_failed_to_open' ?
          'The browser blocked the Google sign-in window. Allow pop-ups for Jvy to connect.' :
          'Google sign-in did not finish. Try connecting again.'),
      });
      client.requestAccessToken({ prompt: 'select_account' });
    } catch {
      fail();
    }
  });
  if (!result.access_token || !result.scope?.split(' ').includes(driveScope)) {
    throw new Error('Drive access was not granted. Connect again to allow backups.');
  }
  const info = await (await request('/drive/v3/about?fields=user(emailAddress)', result.access_token)).json();
  if (typeof info.user?.emailAddress !== 'string' || !info.user.emailAddress) throw new Error('Google did not identify this Drive account.');
  session = { token: result.access_token, email: info.user.emailAddress, expires: Date.now() + Number(result.expires_in || 3600) * 1000 };
  return session.email;
}

function activeToken() {
  if (!driveAccount()) throw new Error('Connect Google Drive first.');
  return session.token;
}

export async function uploadWebBackup(payload, filename, limit) {
  const token = activeToken();
  const file = new Blob([payload], { type: 'application/json' });
  if (file.size > limit) throw new Error('This backup exceeds the web restore size limit.');
  const hash = await digestSha256(await file.arrayBuffer());
  const boundary = 'jvy-' + crypto.randomUUID();
  const meta = JSON.stringify({ name: filename, mimeType: file.type, appProperties: { jvyWalletBackup: '1' } });
  const body = new Blob([
    '--' + boundary + '\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n' + meta +
    '\r\n--' + boundary + '\r\nContent-Type: application/json\r\n\r\n',
    file, '\r\n--' + boundary + '--\r\n',
  ]);
  const response = await request('/upload/drive/v3/files?uploadType=multipart&fields=id,name,size,sha256Checksum', token, {
    method: 'POST', headers: { 'Content-Type': 'multipart/related; boundary=' + boundary }, body,
  });
  const saved = await response.json();
  if (!validFileId(saved.id) || saved.name !== filename || Number(saved.size) !== file.size || saved.sha256Checksum?.toLowerCase() !== hash) {
    throw new Error('Couldn’t verify this upload. Check My Drive before trying again.');
  }
  return saved;
}

export async function listDriveBackups() {
  const query = new URLSearchParams({
    q: "trashed = false and appProperties has { key='jvyWalletBackup' and value='1' }",
    fields: 'files(id,name,size,modifiedTime,sha256Checksum),nextPageToken', orderBy: 'modifiedTime desc', pageSize: '25',
  });
  const result = await (await request('/drive/v3/files?' + query, activeToken())).json();
  return Array.isArray(result.files) ? result.files.filter(file => file && validFileId(file.id) && typeof file.name === 'string') : [];
}

export async function downloadDriveBackup(file, limit) {
  const expected = Number(file.size);
  if (!validFileId(file.id) || !Number.isSafeInteger(expected) || expected <= 0 || expected > limit) {
    throw new Error('Choose a backup under 64 MB.');
  }
  const response = await request('/drive/v3/files/' + encodeURIComponent(file.id) + '?alt=media', activeToken());
  const reader = response.body?.getReader();
  if (!reader) throw new Error('Your browser couldn’t read this Drive file. Download it in Drive and use Import data.');
  const bytes = new Uint8Array(expected);
  let length = 0;
  try {
    while (true) {
      const { value, done } = await reader.read();
      if (done) break;
      if (length + value.byteLength > expected) throw new Error('The Drive file size changed. Refresh the backup list and try again.');
      bytes.set(value, length);
      length += value.byteLength;
    }
  } finally { await reader.cancel().catch(() => {}); }
  if (length !== expected) throw new Error('Couldn’t download the complete backup from Drive.');
  if (file.sha256Checksum && await digestSha256(bytes) !== file.sha256Checksum.toLowerCase()) {
    throw new Error('The downloaded file didn’t match Drive’s checksum. Refresh the backup list and try again.');
  }
  return bytes.buffer;
}
