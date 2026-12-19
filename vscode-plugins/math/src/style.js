// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

import { kind } from "./kind.js";

/** For the shadow root of each cell of this kind. Pictures are drawn for a light theme on white; here they get the colours of the editor. */
export const CSS = `
  #preview.${kind.className} { background: var(--vscode-editor-background); isolation: isolate; }
  .${kind.className} img[alt="${kind.pictureName}"] { display: block; cursor: pointer; max-width: 100%; mix-blend-mode: multiply; }
  :host-context(.vscode-dark) .${kind.className} img[alt="${kind.pictureName}"], :host-context(.vscode-high-contrast:not(.vscode-high-contrast-light)) .${kind.className} img[alt="${kind.pictureName}"] { filter: invert(1) hue-rotate(180deg); mix-blend-mode: screen; }
  .${kind.className}.own-colors img[alt="${kind.pictureName}"] { filter: none !important; mix-blend-mode: normal !important; }
  .scene-hint { display: inline-block; width: auto; padding: 4px 4px 2px; color: var(--vscode-descriptionForeground); font: 12px var(--vscode-font-family); cursor: pointer; }
  .scene-editor { position: relative; margin-right: 14px; border: 1px solid var(--vscode-panel-border, #8884); border-radius: 4px; overflow: hidden; background: var(--vscode-editor-background); }
  .scene-editor iframe { display: block; width: 100%; border: 0; }
  .scene-editor.closing { pointer-events: none; }
  .scene-bar { display: flex; box-sizing: border-box; width: auto; align-items: center; justify-content: space-between; padding: 2px 4px 2px 10px; border-bottom: 1px solid var(--vscode-panel-border, #8884); color: var(--vscode-descriptionForeground); font: 12px var(--vscode-font-family); font-variant-numeric: tabular-nums; }
  .scene-bar button { border: 0; border-radius: 3px; padding: 3px 10px; background: none; color: var(--vscode-foreground); font: inherit; cursor: pointer; }
  .scene-bar button:hover { background: var(--vscode-toolbar-hoverBackground, #8883); }
  .scene-editor.saving { position: absolute; right: 0; bottom: 4px; width: max-content; }
  .scene-editor.saving .scene-bar { border: 0; padding: 4px 10px; }
  .scene-editor.saving button { display: none; }
  .scene-editor.saving iframe { position: absolute; top: 100%; width: 900px; }
`;
