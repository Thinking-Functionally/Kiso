import { defineConfig } from "vite";
import dts from "vite-plugin-dts";

export default defineConfig({
  plugins: [dts({ rollupTypes: true })],
  build: {
    lib: { entry: "src/index.ts", formats: ["es"], fileName: () => "automap.js" },
    outDir: "dist",
    emptyOutDir: true,
    minify: false,   // libraries ship readable ESM; the consumer's bundler minifies
    sourcemap: true,
  },
});
