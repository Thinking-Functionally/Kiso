import { cljs } from '@thinking-functionally/kiso/vite';

export default {
  base: '/Kiso/',
  plugins: [cljs()],
  build: {
    target: 'es2022',
  },
};
