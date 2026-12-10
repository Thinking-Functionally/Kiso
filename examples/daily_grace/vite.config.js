import { cljs } from '@thinking-functionally/kiso/vite';
import { fileURLToPath } from 'node:url';

export default {
  plugins: [cljs()],
  resolve: {
    alias: {
      'mvu/core.js': fileURLToPath(new URL('../_shared/mvu/core.cljs', import.meta.url)),
      // `daily-grace.x.y` compiles to the bare specifier `daily_grace/x/y.js`
      daily_grace: fileURLToPath(new URL('./src/daily_grace', import.meta.url)),
    },
  },
  build: { target: 'es2022' },
};
