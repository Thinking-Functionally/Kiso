import { defineConfig } from 'vitest/config';
import path from 'path';

export default defineConfig({
  test: {
    include: ['packages/*/test/**/*.test.ts'],
  },
  resolve: {
    alias: {
      '@thinking-functionally/kiso/runtime': path.resolve(__dirname, 'packages/kiso/src/runtime/index.ts'),
    },
  },
});
