import { cljs } from '@thinking-functionally/kiso/vite';
import { resolve } from 'node:path';

export default {
  plugins: [cljs()],
  build: {
    target: 'es2022',
    rollupOptions: {
      input: {
        main: resolve(import.meta.dirname, 'index.html'),
        gpu: resolve(import.meta.dirname, 'gpu.html'),
      },
    },
  },
  test: {
    environment: 'node',
  },
};
