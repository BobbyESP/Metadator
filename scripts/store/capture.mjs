#!/usr/bin/env node
// Takes the app's screens on the managed phone and tablet and leaves them in captures/.
// They are in every language of the app unless `--locale es,fr` names some.
import { spawnSync } from 'node:child_process';
import { existsSync } from 'node:fs';
import { cp, readdir, rm } from 'node:fs/promises';
import path from 'node:path';
import { parseArgs } from 'node:util';
import { CAPTURES, ROOT, languages } from './strings.mjs';

// Where Gradle puts what the test wrote. Which of the two it uses, and under which device's name,
// is not the same for every device.
const OUTPUTS = ['outputs', 'intermediates'].map((folder) =>
  path.join(ROOT, 'app/build', folder, 'managed_device_android_test_additional_output'));

const { values } = parseArgs({ options: { locale: { type: 'string' } } });
const chosen = languages(values.locale);

// On Windows the wrapper is a batch file, which only the command interpreter runs.
const [command, ...wrapper] = process.platform === 'win32'
  ? ['cmd.exe', '/d', '/c', path.join(ROOT, 'gradlew.bat')]
  : [path.join(ROOT, 'gradlew')];

for (const language of chosen) await rm(path.join(CAPTURES, language), { recursive: true, force: true });

// One device at a time, since two emulators drawing on the GPU at once can stall.
for (const device of ['storePhone', 'storeTablet']) {
  for (const output of OUTPUTS) await rm(output, { recursive: true, force: true });
  const gradle = spawnSync(command, [
    ...wrapper,
    `:app:${device}FossDebugAndroidTest`,
    // Joined by a plus sign, since a comma does not survive the way to the device.
    `-Pandroid.testInstrumentationRunnerArguments.storeLocales=${chosen.join('+')}`,
  ], { cwd: ROOT, stdio: 'inherit' });
  if (gradle.status !== 0) process.exit(gradle.status ?? 1);

  const taken = (await Promise.all(OUTPUTS.map(screens))).flat();
  if (!taken.length) throw new Error(`${device} left no screens in app/build`);
  for (const [file, place] of taken) await cp(file, path.join(CAPTURES, place));
}
console.log(`Captured ${chosen.join(', ')} into ${path.relative(ROOT, CAPTURES)}`);

/** The screens under `output`, each with its place under captures/. */
async function screens(output) {
  if (!existsSync(output)) return [];
  const files = await readdir(output, { recursive: true });
  return files.flatMap((file) => {
    const [, language, form, name] = file.match(/(\w+)[\\/](phone|tablet)[\\/](\d+\.png)$/) ?? [];
    return chosen.includes(language) ? [[path.join(output, file), path.join(language, form, name)]] : [];
  });
}
