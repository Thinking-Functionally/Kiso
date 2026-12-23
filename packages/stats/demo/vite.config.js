import { defineConfig } from 'vite';
import { cljs } from '@thinking-functionally/kiso/vite';
import { resolve } from 'node:path';

export default defineConfig({
  plugins: [cljs()],
  // Keep Vite's cache inside this package.
  cacheDir: resolve(import.meta.dirname, '../node_modules/.vite-demo'),
});
