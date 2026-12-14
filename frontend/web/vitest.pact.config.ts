import { defineConfig } from "vitest/config";

/**
 * Pact consumer tests of the frontend (consumer `web`, ADR 0034). Only `*.pact.test.ts`; run through
 * `npm run test:pact`, which deletes `contracts/pacts/web-*.json` first. They run in Node (each file
 * starts with `// @vitest-environment node`), one file at a time, and write the pact files into the
 * source tree, which is why `npm test` excludes them.
 */
export default defineConfig({
  test: {
    environment: "node",
    include: ["src/**/*.pact.test.ts"],
    fileParallelism: false,
    testTimeout: 30000
  }
});
