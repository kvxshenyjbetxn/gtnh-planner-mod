// Runs bee-goldens.local.test.ts against the website's own source without adding anything to its checkout: the
// website is the root (its "@" alias, its node_modules), the writer stays here. From the website's checkout:
//
//   BEE_GOLDENS_OUT=<mod>/src/test/resources/bee-goldens.jsonl.gz \
//     node node_modules/vitest/vitest.mjs run --config <mod>/tools/dev/bees/vitest.bees.config.mjs
//
// To run from another directory, set FACTORY_FLOW to the website checkout.
import path from "node:path";
import { fileURLToPath } from "node:url";

const here = path.dirname(fileURLToPath(import.meta.url));
const site = path.resolve(process.env.FACTORY_FLOW || process.cwd());

export default {
  root: site,
  resolve: { alias: { "@": path.join(site, "src") } },
  server: { fs: { allow: [site, here] } },
  test: {
    environment: "node",
    globals: true,
    dir: here,
    include: [path.join(here, "*.local.test.ts").replace(/\\/g, "/")],
    exclude: ["**/node_modules/**"],
  },
};
