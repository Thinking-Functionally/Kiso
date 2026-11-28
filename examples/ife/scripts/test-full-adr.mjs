import { existsSync, readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { resolve } from 'node:path';

const project = fileURLToPath(new URL('..', import.meta.url));
const required = [
  'public/adarkroom/index.html',
  'public/adarkroom/LICENSE.md',
  'public/adarkroom/script/room.js',
  'public/adarkroom/script/outside.js',
  'public/adarkroom/script/world.js',
  'public/adarkroom/script/path.js',
  'public/adarkroom/script/ship.js',
  'public/adarkroom/script/space.js',
  'public/adarkroom/script/fabricator.js',
  'public/adarkroom/audio/ending.flac',
];

for (const relative of required) {
  const path = resolve(project, relative);
  if (!existsSync(path)) throw new Error(`Missing full ADR asset: ${relative}`);
}

const index = readFileSync(resolve(project, 'public/adarkroom/index.html'), 'utf8');
if (!index.includes('../ember.html')) {
  throw new Error('Full ADR is missing the Ember theme switch.');
}
if (index.includes('googletagmanager.com') || index.includes('ajax.googleapis.com')) {
  throw new Error('Full ADR still depends on a remote bootstrap or analytics script.');
}

console.log('Complete A Dark Room runtime asset test passed');
