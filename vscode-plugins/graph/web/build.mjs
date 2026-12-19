// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

// Bundles src/ into the directory given as the argument.
import { build } from "esbuild";
import { cp, mkdir, readdir, rm, writeFile } from "node:fs/promises";
import { join, relative, sep } from "node:path";

const out = process.argv[2];
if (!out) throw new Error("usage: node build.mjs <output directory>");

await rm(out, { recursive: true, force: true });
await mkdir(out, { recursive: true });

await build({
  // One file: it is written into the page, see loadPage in ../src/renderer.js.
  entryPoints: { main: "src/main.js" },
  outdir: out,
  bundle: true,
  format: "iife",
  minify: true,
  target: "chrome120",
  logLevel: "warning",
});
await cp("src/index.html", join(out, "index.html"));

// Resources inside a jar cannot be listed at run time, so the plugin reads this list.
const files = (await readdir(out, { recursive: true, withFileTypes: true }))
  .filter((entry) => entry.isFile())
  .map((entry) => relative(out, join(entry.parentPath, entry.name)).split(sep).join("/"));
await writeFile(join(out, "files.txt"), files.sort().join("\n") + "\n");
