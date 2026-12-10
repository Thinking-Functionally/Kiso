import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { version } from '../src/version.js';

describe('version', () => {
  it('identifies the unreleased feature-branch package consistently', () => {
    const packageVersion = JSON.parse(
      readFileSync(new URL('../package.json', import.meta.url), 'utf8'),
    ).version;

    expect(packageVersion).toBe('0.1.3-dev.0');
    expect(version).toBe(packageVersion);
  });
});
