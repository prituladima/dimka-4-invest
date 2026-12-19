// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

// Bundles src/ and Excalidraw into the directory given as the argument.
import { build } from "esbuild";
import { cp, mkdir, readFile, readdir, rm, writeFile } from "node:fs/promises";
import { join, relative, sep } from "node:path";

const out = process.argv[2];
if (!out) throw new Error("usage: node build.mjs <output directory>");

await rm(out, { recursive: true, force: true });
await mkdir(out, { recursive: true });

await build({
  // One file: it is written into the page, see loadPage in ../src/renderer.js.
  entryPoints: { main: "src/main.jsx" },
  outdir: out,
  bundle: true,
  format: "iife",
  minify: true,
  target: "chrome120",
  jsx: "automatic",
  conditions: ["production"],
  define: { "process.env.NODE_ENV": '"production"' },
  loader: { ".woff2": "file" },
  legalComments: "linked",
  logLevel: "warning",
});
await cp("src/index.html", join(out, "index.html"));
await mkdir(join(out, "mathlive"));  // beside the fonts of Excalidraw
for (const path of ["mathlive-fonts.css", "fonts"]) await cp(join("node_modules/mathlive", path), join(out, "mathlive", path), { recursive: true });

// Excalidraw loads its fonts at run time. Xiaolai, its hand-written Chinese font, is left out: it is 12 MB,
// three times everything else together. Chinese text falls back to a system font. Liberation Sans is left out
// because this version of it is under the GPL; the editor never offers it.
await cp("node_modules/@excalidraw/excalidraw/dist/prod/fonts", join(out, "fonts"), {
  recursive: true,
  filter: (source) => !/Xiaolai|Liberation/.test(source),
});

// The licences of everything bundled above have to be shipped with it. All runtime dependencies are listed, also
// those that were not bundled: some packages contain others already bundled into them.
const licenses = new Map(); // text -> the packages it covers
const addLicense = (name, text) => licenses.set(text, [...(licenses.get(text) ?? []), name]);
const ownText = (name) => readFile(join("licenses", name + ".txt"), "utf8");
const missing = { "@excalidraw/excalidraw": "excalidraw", "@radix-ui/": "radix-ui", fastdom: "fastdom",
  strictdom: "strictdom", "mj-context-menu": "mj-context-menu" };

const lock = JSON.parse(await readFile("package-lock.json", "utf8"));
for (const [path, { version, dev, optional }] of Object.entries(lock.packages)) {
  const name = path.split("node_modules/").pop();
  if (!path || dev || optional || name.startsWith("@types/")) continue;
  const texts = (await readdir(path)).filter((file) => /^(licen[sc]e|copying|notice)([.-](md|txt|mit|mpl))?$/i.test(file));
  for (const file of texts) addLicense(`${name} ${version}`, (await readFile(join(path, file), "utf8")).trim());
  if (texts.length === 0) {
    const key = Object.keys(missing).find((prefix) => name.startsWith(prefix));
    if (!key) throw new Error(`${path} has no licence file: add its licence to licenses/ and to "missing"`);
    addLicense(`${name} ${version}`, (await ownText(missing[key])).trim());
  }
}
// Compiled into Excalidraw, not npm dependencies of it.
for (const name of ["harfbuzz", "harfbuzzjs", "woff2", "fonteditor-core", "fonts"]) {
  addLicense(name, (await ownText(name)).trim());
}
await writeFile(join(out, "THIRD_PARTY_LICENSES.txt"),
  "Excalidraw for Jupyter includes the following software and fonts, under their own licences.\n" +
  [...licenses].map(([text, names]) => `\n${"=".repeat(80)}\n${names.join(", ")}\n\n${text}\n`).join(""));

// Resources inside a jar cannot be listed at run time, so the plugin reads this list.
const files = (await readdir(out, { recursive: true, withFileTypes: true }))
  .filter((entry) => entry.isFile())
  .map((entry) => relative(out, join(entry.parentPath, entry.name)).split(sep).join("/"));
await writeFile(join(out, "files.txt"), files.sort().join("\n") + "\n");
