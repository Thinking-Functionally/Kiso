import { cljs } from '@thinking-functionally/kiso/vite';
import { fileURLToPath } from 'node:url';

export default {
  plugins: [cljs()],
  resolve: {
    alias: {
      'mvu/core.js': fileURLToPath(new URL('../_shared/mvu/core.cljs', import.meta.url)),
      ife: fileURLToPath(new URL('./src/ife', import.meta.url)),
      ember: fileURLToPath(new URL('./src/ember', import.meta.url)),
    },
  },
  build: {
    target: 'es2022',
    rollupOptions: {
      input: {
        main: fileURLToPath(new URL('./index.html', import.meta.url)),
        ember: fileURLToPath(new URL('./ember.html', import.meta.url)),
      },
    },
  },
};
