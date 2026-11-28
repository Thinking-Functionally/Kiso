import { defineConfig } from "vitest/config";

export default defineConfig({
  test: {
    environment: "jsdom",
    include: ["tests/**/*.test.ts"],
    setupFiles: ["tests/setup.ts"],
    // the layout fuzz loops hundreds of full relayouts; under CI or build load
    // they can far exceed the 5s default without anything being wrong
    testTimeout: 120_000,
  },
});
