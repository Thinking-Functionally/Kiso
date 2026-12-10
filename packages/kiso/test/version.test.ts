import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { version } from '../src/version.js';

describe('version', () => {
  it('uses the Thinking-Functionally package scope', () => {
    const kiso = JSON.parse(
      readFileSync(new URL('../package.json', import.meta.url), 'utf8'),
    );
    const su = JSON.parse(
      readFileSync(new URL('../../su/package.json', import.meta.url), 'utf8'),
    );

    expect(kiso.name).toBe('@thinking-functionally/kiso');
    expect(su.name).toBe('@thinking-functionally/su');
    expect(su.dependencies[kiso.name]).toBe('^0.1.3');
    expect(su.peerDependencies[kiso.name]).toBe('^0.1.3');
  });

  it('identifies the local release package consistently', () => {
    const packageVersion = JSON.parse(
      readFileSync(new URL('../package.json', import.meta.url), 'utf8'),
    ).version;

    expect(packageVersion).toBe('0.1.3');
    expect(version).toBe(packageVersion);
  });
});
