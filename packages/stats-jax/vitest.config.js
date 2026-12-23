import { defineConfig } from 'vitest/config';
import { cljs } from '@thinking-functionally/kiso/vite';

export default defineConfig({
  plugins: [cljs()],
  test: {
    include: ['test/**/*.test.js'],
    environment: 'node',
  },
});
