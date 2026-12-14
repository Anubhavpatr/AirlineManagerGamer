/// <reference types="vitest" />
import { defineConfig } from "vite";
import { configDefaults } from "vitest/config";
import react from "@vitejs/plugin-react";

export default defineConfig({
  plugins: [react()],
  server: {
    port: 3000,
    proxy: {
      "/api": {
        target: "http://localhost:8080",
        changeOrigin: true
      }
    }
  },
  test: {
    environment: "jsdom",
    setupFiles: ["src/shared/testing/setup.ts"],
    // Pact tests write contracts/pacts/web-*.json: only `npm run test:pact` runs them (ADR 0034).
    exclude: [...configDefaults.exclude, "**/*.pact.test.ts"]
  }
});
