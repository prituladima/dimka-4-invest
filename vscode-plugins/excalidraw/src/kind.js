// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

import { cellText } from "./cell-text.js";

const pictureName = "Excalidraw drawing";
const picture = `![${pictureName}](attachment:excalidraw.png)`;
const plugin = "jetbrains_notebook_excalidraw";
const ANY_CAPTION = new RegExp(`<sub>Use the (?:\\[${plugin}\\]|\\[JetBrains\\]\\([^)\\s]*\\) or \\[JupyterLab\\])\\([^)\\s]*\\) plugin to edit this drawing[^<\\n]*</sub>`).source;
const SHOWN = new RegExp(`^\\r?\\n${picture.replace(/[[\]().!]/g, "\\$&")}(?:\\r?\\n\\r?\\n${ANY_CAPTION})?`);

export const kind = {
  /** The renderer and the commands as package.json names them. */
  renderer: "vsc-excalidraw-renderer",
  command: "vsc-excalidraw",
  /** For style.js. */
  className: "excalidraw-scene",
  description: "Excalidraw drawings in the cells of a Jupyter notebook.",
  label: "Excalidraw",
  article: "an",
  /** What the page adds to its window, see web/src/main.jsx. */
  global: "drawing",
  /** The link to the plugin for JetBrains IDEs in the line below the picture, also as older versions have written it. */
  link: 'a:is([href*="/jetbrains-plugins/excalidraw"], [href*="/jetbrains_notebook_excalidraw"])',
  height: 560,
  attachment: "excalidraw.png",
  /** What the IDE stores for dark themes, only of drawings with images: their colours cannot simply be turned around. */
  darkAttachment: "excalidraw-dark.png",
  picture,
  pictureName,
  text: {
    ...cellText({
      start: "<!-- excalidraw",
      isText: (scene) => scene.startsWith("{") && scene.slice(0, 60).includes('"type": "excalidraw"'),
      picture,
      caption: `<sub>Use the [JetBrains](https://github.com/prituladima/dimka-4-invest/tree/master/jetbrains-plugins/excalidraw) or [JupyterLab](https://github.com/prituladima/dimka-4-invest/tree/master/notebook-plugins/excalidraw) plugin to edit this drawing. It is free and open source.</sub>`,
      restAfter: (text, end) => text.slice(end).replace(SHOWN, ""),
    }),
    hasImages: (text) => /"mimeType":\s?"image\/(?!svg)/.test(text),
    /** Less for large drawings, see pictureScale in web/src/main.jsx. */
    pictureScale: (text) => Number(/^[^[]*?"pictureScale":\s*(\d+(?:\.\d+)?)/.exec(text)?.[1] ?? 2),
  },
};
