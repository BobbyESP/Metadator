#!/usr/bin/env node
// Writes the listing's text where `fastlane supply` reads it, once every language is within
// Play's limits. `--check` only checks, `--locale es,fr` chooses languages.
import { mkdir, writeFile } from 'node:fs/promises';
import path from 'node:path';
import { parseArgs } from 'node:util';
import { METADATA, PLAY_LOCALES, languages, readStrings } from './strings.mjs';

const LIMITS = { title: 30, short_description: 80, full_description: 4000 };

const { values } = parseArgs({ options: { locale: { type: 'string' }, check: { type: 'boolean' } } });

const files = [];
const tooLong = [];
for (const language of languages(values.locale)) {
  const copy = await readStrings(language);
  for (const [name, limit] of Object.entries(LIMITS)) {
    // Play counts characters, not UTF-16 units.
    const length = [...copy(name)].length;
    if (length > limit) tooLong.push(`${language}: ${name} has ${length} characters of ${limit}`);
    files.push([path.join(METADATA, PLAY_LOCALES[language], `${name}.txt`), copy(name)]);
  }
}
if (tooLong.length) throw new Error(`Over Play's limits:\n${tooLong.join('\n')}`);

if (!values.check) {
  for (const [file, text] of files) {
    await mkdir(path.dirname(file), { recursive: true });
    await writeFile(file, text);
  }
}
console.log(`${files.length} texts ${values.check ? 'within limits' : 'written'}`);
