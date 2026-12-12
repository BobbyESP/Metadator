// What the three scripts share: where things are, which languages there are and their copy.
import { readFile } from 'node:fs/promises';
import path from 'node:path';

export const HERE = import.meta.dirname;
export const ROOT = path.resolve(HERE, '../..');
export const CAPTURES = path.join(HERE, 'captures');
export const METADATA = path.join(ROOT, 'fastlane/metadata/android');

/** The app's languages and the locale Play knows each one by. */
export const PLAY_LOCALES = {
  en: 'en-US', es: 'es-ES', fr: 'fr-FR', de: 'de-DE', it: 'it-IT', pt: 'pt-BR', nl: 'nl-NL',
  ar: 'ar', hi: 'hi-IN', ja: 'ja-JP', ko: 'ko-KR', ru: 'ru-RU', zh: 'zh-CN',
};

/** The languages named by `--locale es,fr`, or all of them. */
export function languages(list) {
  const chosen = list?.split(',') ?? Object.keys(PLAY_LOCALES);
  const unknown = chosen.filter(language => !PLAY_LOCALES[language]);
  if (unknown.length) throw new Error(`Unknown language: ${unknown.join(', ')}`);
  return chosen;
}

/** A string resource's text as Android reads it, for the little of its syntax the copy uses. */
function androidText(raw) {
  const quoted = raw.startsWith('"') && raw.endsWith('"');
  const text = quoted ? raw.slice(1, -1) : raw.trim().replace(/\s+/g, ' ');
  return text
    .replace(/\\(.)/g, (_, escaped) => (escaped === 'n' ? '\n' : escaped))
    .replaceAll('&lt;', '<')
    .replaceAll('&amp;', '&');
}

/**
 * The `store_*` strings of one language, looked up by their name without the prefix. A missing one
 * is an error.
 */
export async function readStrings(language) {
  const folder = { en: 'values', zh: 'values-zh-rCN' }[language] ?? `values-${language}`;
  const file = path.join(ROOT, 'app/src/main/res', folder, 'store_listing.xml');
  const xml = (await readFile(file, 'utf8')).replaceAll('\r\n', '\n');
  const strings = Object.fromEntries(
    [...xml.matchAll(/<string name="store_(\w+)">([\s\S]*?)<\/string>/g)]
      .map(([, name, value]) => [name, androidText(value)]),
  );
  return name => {
    if (!(name in strings)) throw new Error(`No string store_${name} in ${file}`);
    return strings[name];
  };
}
