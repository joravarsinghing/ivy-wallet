const claimTypes = new Map([
  ['image/jpeg', ['jpg', 'jpeg']], ['image/png', ['png']], ['image/webp', ['webp']],
  ['image/heic', ['heic']], ['image/heif', ['heif']], ['application/pdf', ['pdf']],
]);
export const evidenceLimit = 8 * 1024 * 1024;
export const totalEvidenceLimit = 20 * 1024 * 1024;

export function validateClaimEvidence(rows) {
  if (!Array.isArray(rows) || rows.length > 20) throw new Error('Use up to 20 evidence files per claim.');
  const ids = new Set();
  for (const row of rows) {
    if (!row || typeof row.id !== 'string' || !row.id || row.id.length > 128 || ids.has(row.id) || !claimTypes.has(row.mime) ||
      typeof row.name !== 'string' || !row.name || row.name.length > 120 || /[\u0000-\u001f/\\]/.test(row.name) ||
      typeof row.data !== 'string' || !row.data || row.data.length > Math.ceil(evidenceLimit / 3) * 4 ||
      !/^[A-Za-z0-9+/]*={0,2}$/.test(row.data) || row.data.length % 4 !== 0) throw new Error('An evidence file is invalid.');
    ids.add(row.id);
  }
  return rows.map(({ id, name, mime, data }) => ({ id, name: namedEvidence(name, mime), mime, data }));
}

export function evidenceName(name) {
  return name.replace(/[\u0000-\u001f/\\]/g, '_').trim().slice(0, 120);
}

export function namedEvidence(value, mime) {
  const name = evidenceName(value) || 'Evidence';
  const extensions = claimTypes.get(mime);
  if (extensions.some(ext => name.toLowerCase().endsWith('.' + ext))) return name;
  const suffix = '.' + extensions[0];
  return name.slice(0, 120 - suffix.length) + suffix;
}

function matchesEvidenceType(bytes, mime) {
  const matches = (offset, prefix) => bytes.length >= offset + prefix.length &&
    prefix.every((byte, index) => bytes[offset + index] === byte);
  const textAt = (offset, value) => matches(offset, Array.from(value, char => char.charCodeAt(0)));
  switch (mime) {
    case 'application/pdf': return textAt(0, '%PDF-');
    case 'image/jpeg': return matches(0, [0xff, 0xd8, 0xff]);
    case 'image/png': return matches(0, [0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);
    case 'image/webp': return textAt(0, 'RIFF') && textAt(8, 'WEBP');
    case 'image/heic':
    case 'image/heif': {
      if (!textAt(4, 'ftyp')) return false;
      const brands = ['heic', 'heix', 'hevc', 'hevx', 'mif1', 'msf1', 'heim', 'heis', 'hevm', 'hevs'];
      if (brands.some(brand => textAt(8, brand))) return true;
      for (let offset = 16; offset + 4 <= bytes.length; offset += 4) {
        if (brands.some(brand => textAt(offset, brand))) return true;
      }
      return false;
    }
    default: return false;
  }
}

export async function readEvidence(file, id) {
  if (!file.size || file.size > evidenceLimit) throw new Error('Use images or PDFs under 8 MB each.');
  const inferred = /\.pdf$/i.test(file.name) ? 'application/pdf' :
    /\.heic$/i.test(file.name) ? 'image/heic' : /\.heif$/i.test(file.name) ? 'image/heif' : '';
  const mime = claimTypes.has(file.type) ? file.type : inferred;
  if (!mime || !matchesEvidenceType(new Uint8Array(await file.slice(0, 64).arrayBuffer()), mime)) {
    throw new Error('Choose a valid JPEG, PNG, WebP, HEIC, HEIF, or PDF file.');
  }
  const data = await new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result).split(',')[1]);
    reader.onerror = () => reject(new Error('An evidence file could not be read.'));
    reader.readAsDataURL(file);
  });
  return { id, name: namedEvidence(file.name, mime), mime, data };
}

export function evidenceBytes(rows) {
  return rows.reduce((sum, row) => sum + row.data.length * .75, 0);
}

export function csvCell(value) {
  const text = String(value ?? '');
  const neutral = /^[\t\r\n]|^\s*[=+\-@＝＋－＠]/u.test(text) ? "'" + text : text;
  return '"' + neutral.replaceAll('"', '""') + '"';
}
