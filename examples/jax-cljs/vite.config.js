import { cljs } from '@thinking-functionally/kiso/vite';
import { resolve } from 'node:path';

export default {
  // Compile .cljs sources with Kiso before Rollup/Vite resolves JS imports.
  plugins: [cljs()],
  build: {
    target: 'es2022',
    rollupOptions: {
      // The normal training example and GPU benchmark are separate pages.
      // Keeping them as entries verifies browser bundling for both workloads.
      input: {
        main: resolve(import.meta.dirname, 'index.html'),
        gpu: resolve(import.meta.dirname, 'gpu.html'),
        svm: resolve(import.meta.dirname, 'svm.html'),
        jepa: resolve(import.meta.dirname, 'jepa.html'),
        linearAlgebra: resolve(import.meta.dirname, 'linear-algebra.html'),
        mathematics: resolve(import.meta.dirname, 'mathematics.html'),
      },
    },
  },
  test: {
    // Unit tests execute the WASM/correctness path in Node.
    // WebGPU/WebGL execution is covered by gpu.html in a real browser.
    environment: 'node',
  },
};
