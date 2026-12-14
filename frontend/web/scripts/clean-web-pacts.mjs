// Deletes contracts/pacts/web-*.json before `npm run test:pact` (ADR 0034, round 10 brief P10-a).
// pact-js does not document whether it merges into or overwrites an existing pact file, so every run
// starts from nothing: an interaction removed from a test disappears from the file, and two runs write
// the same bytes. Only the frontend's own files (consumer `web`) are touched.
import { readdirSync, rmSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const pactDir = resolve(dirname(fileURLToPath(import.meta.url)), "../../../contracts/pacts");
const removed = readdirSync(pactDir).filter((name) => /^web-.*\.json$/.test(name));
for (const name of removed) rmSync(join(pactDir, name));
console.log(`clean-web-pacts: removed ${removed.length} file(s) from ${pactDir}`);
