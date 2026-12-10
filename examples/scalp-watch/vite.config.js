import { defineConfig } from 'vite';
import { cljs } from '@thinking-functionally/kiso/vite';

export default defineConfig({
  plugins: [cljs()],
  build: { target: 'es2022' },
  server: {
    port: 5173,
    proxy: {
      '/api': 'http://127.0.0.1:8787',
    },
  },
});
