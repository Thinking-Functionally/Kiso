import { defineConfig } from 'vite';
import { cljs } from '@thinking-functionally/kiso/vite';

// Bundles the ClojureScript research core into plain ES modules for the Node CLI shells.
export default defineConfig({
  plugins: [cljs()],
  cacheDir: './node_modules/.vite-research',
  build: {
    ssr: true,
    outDir: 'dist-research',
    emptyOutDir: true,
    target: 'node20',
    minify: false,
    rollupOptions: {
      input: Object.fromEntries(['fast', 'dispatch', 'stats', 'book', 'samples', 'forecast', 'analyze', 'text']
        .map(name => [name, `src/figgie/research/${name}.cljs`])),
      output: { entryFileNames: '[name].mjs', chunkFileNames: 'chunks/[name]-[hash].mjs' },
    },
  },
  ssr: { noExternal: ['@thinking-functionally/kiso'] },
});
