import { createHash } from 'node:crypto';

export function addContentPolicy(html, inlineScript) {
  const script = inlineScript === undefined ? "'self'" :
    "'sha256-" + createHash('sha256').update(inlineScript).digest('base64') + "'";
  const policy = [
    "default-src 'none'",
    "base-uri 'none'",
    "object-src 'none'",
    "form-action 'none'",
    `script-src ${script} https://accounts.google.com/gsi/client`,
    "style-src 'self' 'unsafe-inline' https://accounts.google.com/gsi/style",
    "font-src 'self' data:",
    "img-src 'self' data: blob:",
    "connect-src 'self' https://accounts.google.com https://www.googleapis.com",
    "frame-src https://accounts.google.com",
    "worker-src 'self'",
    "manifest-src 'self'",
  ].join('; ');
  const meta = '<meta http-equiv="Content-Security-Policy" content="' + policy + '">';
  const clean = html.replace(/\s*<meta http-equiv="Content-Security-Policy"[^>]*>/i, '');
  return clean.replace(/<meta charset="UTF-8">/i, tag => tag + '\n  ' + meta);
}
