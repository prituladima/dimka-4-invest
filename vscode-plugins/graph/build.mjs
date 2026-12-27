// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

// Builds the extension into dist/: the part for VS Code, the part for the page of a notebook, and the page of web/.
import { execFileSync } from "node:child_process";
import { cpSync, existsSync, rmSync } from "node:fs";
import { resolve } from "node:path";
import { build } from "esbuild";

const isWindows = process.platform === "win32";
const run = (command, args) => execFileSync(command, args, { cwd: "web", stdio: "inherit", shell: isWindows });

rmSync("dist", { recursive: true, force: true });
const common = { bundle: true, minify: true, legalComments: "none", logLevel: "warning" };
await build({ ...common, entryPoints: ["src/extension.js"], outfile: "dist/extension.cjs", platform: "node", format: "cjs", target: "node18", external: ["vscode"] });
await build({ ...common, entryPoints: ["src/renderer.js"], outfile: "dist/renderer.js", platform: "browser", format: "esm", target: "chrome120" });

if (!existsSync("web/node_modules")) run("npm", ["ci", "--no-audit", "--no-fund"]);
run("node", ["build.mjs", resolve("dist/page")]);
rmSync("dist/page/files.txt");  // for the plugin of JetBrains IDEs only
cpSync("src/bridge.js", "dist/page/bridge.js");
cpSync("src/file-bridge.js", "dist/page/file-bridge.js");
