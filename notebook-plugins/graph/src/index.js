// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

import { ICommandPalette, IThemeManager } from "@jupyterlab/apputils";
import { INotebookTracker } from "@jupyterlab/notebook";
import { start } from "./cells.js";
import { filePlugin } from "./file.js";
import { kind } from "./kind.js";
import "../style/index.css";

const cellsPlugin = {
  id: `${kind.name}:plugin`,
  description: kind.description,
  autoStart: true,
  requires: [INotebookTracker],
  optional: [IThemeManager, ICommandPalette],
  activate: start,
};

export default [cellsPlugin, filePlugin];
