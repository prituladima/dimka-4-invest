// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

// Copies web/ from the plugin for JetBrains IDEs in this repository, where the page is developed.
import { cpSync, existsSync, rmSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";

const from = fileURLToPath(new URL("../../jetbrains-plugins/excalidraw/web", import.meta.url));
const to = fileURLToPath(new URL("web", import.meta.url));
if (!existsSync(join(from, "src"))) throw new Error(`No web/ of jetbrains-plugins/excalidraw in ${from}`);
for (const path of ["src", "test", "licenses", "package.json", "package-lock.json", "build.mjs"]) {
  rmSync(join(to, path), { recursive: true, force: true });
  if (existsSync(join(from, path))) cpSync(join(from, path), join(to, path), { recursive: true });
}
