#!/usr/bin/env node
// Draws the store's graphics from the captures: eight phone screenshots, seven tablet ones and the
// feature graphic for each language. `--locale es,fr` chooses languages, and `--preview` also puts
// each series side by side in build/store-preview, to compare with the design. A language shows its
// own captures once it has them, and the English ones until then.
import { existsSync } from 'node:fs';
import { access, copyFile, mkdir, readFile, rm } from 'node:fs/promises';
import path from 'node:path';
import { pathToFileURL } from 'node:url';
import { parseArgs } from 'node:util';
import { chromium } from 'playwright';
import { CAPTURES, HERE, METADATA, PLAY_LOCALES, ROOT, languages, readStrings } from './strings.mjs';

/** The folders `fastlane supply` reads each kind from. Both tablet sizes show the same series. */
const FOLDERS = { phone: ['phoneScreenshots'], tablet: ['sevenInchScreenshots', 'tenInchScreenshots'] };

const { values } = parseArgs({ options: { locale: { type: 'string' }, preview: { type: 'boolean' } } });

const layout = JSON.parse(await readFile(path.join(HERE, 'layout.json'), 'utf8'));
const asset = name => readFile(path.join(HERE, 'assets', name), 'utf8');
const assets = {
  logo: await asset('logo.svg'),
  wave: await asset('wave.svg'),
  waveFeature: await asset('wave-feature.svg'),
};

const twoDigits = number => String(number).padStart(2, '0');

/** The words of one frame, from the language's strings. */
function frameCopy(kind, frame, number, text) {
  if (kind === 'phone') {
    return {
      headline: text(`headline_${number}`),
      category: frame.category && text(frame.category),
      line: frame.line && text(frame.line),
    };
  }
  return {
    title: text(`tablet_title_${number}`),
    subtitle: text(`tablet_subtitle_${number}`),
    counter: text('tablet_counter').replace('%1$s', number),
  };
}

async function capture(language, kind, number) {
  const file = path.join(CAPTURES, language, kind, `${number}.png`);
  await access(file).catch(() => {
    throw new Error(`No capture ${path.relative(ROOT, file)}: run capture.mjs first.`);
  });
  return pathToFileURL(file).href;
}

const browser = await chromium.launch();
const page = await browser.newPage();

async function draw(kind, [width, height], data, file) {
  await page.setViewportSize({ width, height });
  await page.goto(pathToFileURL(path.join(HERE, 'template.html')).href);
  await page.evaluate(([kind, data]) => render(kind, data), [kind, data]);
  await mkdir(path.dirname(file), { recursive: true });
  await page.screenshot({ path: file });
}

/** The pictures of one series in a row, as the design shows them. */
async function preview(files, height, file) {
  await page.goto(pathToFileURL(path.join(HERE, 'template.html')).href);
  const width = await page.evaluate(async ([urls, height]) => {
    document.body.style.display = 'flex';
    document.body.innerHTML = urls.map(url => `<img src="${url}" height="${height}">`).join('');
    await Promise.all([...document.images].map(image => image.decode()));
    return document.body.scrollWidth;
  }, [files.map(file => pathToFileURL(file).href), height]);
  await page.setViewportSize({ width, height });
  await mkdir(path.dirname(file), { recursive: true });
  await page.screenshot({ path: file });
}

try {
  for (const language of languages(values.locale)) {
    const text = await readStrings(language);
    const screens = existsSync(path.join(CAPTURES, language)) ? language : 'en';
    const images = path.join(METADATA, PLAY_LOCALES[language], 'images');
    const common = { language, locale: PLAY_LOCALES[language], colors: layout.colors, assets };
    const previewFile = name => path.join(ROOT, 'build/store-preview', `${language}-${name}.png`);

    for (const [kind, folders] of Object.entries(FOLDERS)) {
      const { frames, size } = layout[kind];
      for (const folder of folders) await rm(path.join(images, folder), { recursive: true, force: true });
      const drawn = [];
      for (const [index, frame] of frames.entries()) {
        const number = twoDigits(index + 1);
        const file = path.join(images, folders[0], `${number}.png`);
        const data = {
          ...common,
          layout: layout[kind],
          frame,
          index,
          number: `${number} / ${twoDigits(frames.length)}`,
          copy: frameCopy(kind, frame, number, text),
          screen: await capture(screens, kind, number),
        };
        await draw(kind, size, data, file).catch(error => {
          throw new Error(`${language}, ${kind} ${number}: ${error.message}`);
        });
        for (const folder of folders.slice(1)) {
          await mkdir(path.join(images, folder), { recursive: true });
          await copyFile(file, path.join(images, folder, `${number}.png`));
        }
        drawn.push(file);
      }
      if (values.preview) await preview(drawn, size[1] / 3, previewFile(kind));
    }

    const feature = path.join(images, 'featureGraphic.png');
    const copy = {
      title: text('feature_title'),
      subtitle: text('feature_subtitle'),
      note: text('feature_note'),
    };
    await draw('feature', layout.feature.size, { ...common, layout: layout.feature, copy }, feature).catch(error => {
      throw new Error(`${language}, feature graphic: ${error.message}`);
    });
    if (values.preview) await preview([feature], layout.feature.size[1], previewFile('feature'));
    await copyFile(path.join(HERE, 'assets/icon.png'), path.join(images, 'icon.png'));
    console.log(`${language}: drawn${screens === language ? '' : ' with the English screens'}`);
  }
} finally {
  await browser.close();
}
