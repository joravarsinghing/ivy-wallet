import { readFile, writeFile } from 'node:fs/promises';
import { resolve } from 'node:path';
import { addContentPolicy } from './build-policy.mjs';

const output = process.argv[2];
if (!output) throw new Error('Pass an output path for the standalone HTML.');
const source = await readFile('dist/index.html', 'utf8');
const moduleTag = /<script type="module"[^>]*src="\.\/([^"]+)"[^>]*><\/script>/;
const stylesheetTag = /<link rel="stylesheet"[^>]*href="\.\/([^"]+)"[^>]*>/;
const script = await readFile('dist/' + source.match(moduleTag)[1], 'utf8');
let css = await readFile('dist/' + source.match(stylesheetTag)[1], 'utf8');

for (const match of css.matchAll(/url\(\.\.\/([\w-]+\.ttf)\)/g)) {
  const font = await readFile('dist/' + match[1]);
  css = css.replace(match[0], 'url(data:font/ttf;base64,' + font.toString('base64') + ')');
}
const logo = (await readFile('dist/jvy.png')).toString('base64');
const inline = script.replace(/<\/script/gi, '<\\/script');
const html = source
  .replace(moduleTag, () => '<script type="module">' + inline + '</script>')
  .replace(stylesheetTag, () => '<style>' + css + '</style>')
  .replaceAll('./jvy.png', 'data:image/png;base64,' + logo)
  .replace(/^\s*<link rel="manifest".*$/m, '');

await writeFile(resolve(output), addContentPolicy(html, inline));
