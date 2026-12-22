import { defineConfig } from 'vite';
import { cljs } from '@thinking-functionally/kiso/vite';
import { resolve } from 'node:path';

const source = (name) => resolve(import.meta.dirname, `../src/stats/${name}.cljs`);

export default defineConfig({
  plugins: [cljs()],
  // Keep Vite's cache inside this package.
  cacheDir: resolve(import.meta.dirname, '../node_modules/.vite-demo'),
  resolve: {
    // Kiso compiles (:require [stats.core]) from another namespace to 'stats/core.js'.
    alias: { 'stats/core.js': source('core') },
  },
});
