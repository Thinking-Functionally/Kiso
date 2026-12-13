import { cljs } from '@thinking-functionally/kiso/vite';

export default {
  plugins: [cljs()],
  build: { target: 'es2022' },
  test: {
    environment: 'node',
  },
};
