// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

import { cellText } from "./cell-text.js";

const pictureName = "Graph";
const picture = `![${pictureName}](attachment:graph.png)`;
/** The caption as any version has written it. */
const ANY_CAPTION = /<sub>Use the (?:\[jetbrains_notebook_graph\]|\[JetBrains\]\([^)\s]*\) or \[JupyterLab\])\([^)\s]*\) plugin to edit this graph[^<\n]*<\/sub>/;

export const kind = {
  /** The renderer and the commands as package.json names them. */
  renderer: "notebook-graph-renderer",
  command: "notebook-graph",
  /** For style.js. */
  className: "graph-scene",
  description: "Graphs of vertices and edges, written as text or drawn with the mouse, in the cells of a Jupyter notebook.",
  label: "Graph",
  article: "a",
  /** What the page adds to its window, see web/src/main.js. */
  global: "graph",
  /** The link to the plugin for JetBrains IDEs in the line below the picture, also as older versions have written it. */
  link: 'a:is([href*="/jetbrains-plugins/graph"], [href*="/jetbrains_notebook_graph"])',
  height: 480,
  attachment: "graph.png",
  picture,
  pictureName,
  text: cellText({
    start: "<!-- graph-cell",
    isText: (scene) => /^(un)?directed/.test(scene),
    picture,
    caption: `<sub>Use the [JetBrains](https://github.com/prituladima/dimka-4-invest/tree/master/jetbrains-plugins/graph) or [JupyterLab](https://github.com/prituladima/dimka-4-invest/tree/master/notebook-plugins/graph) plugin to edit this graph. It is free and open source.</sub>`,
    restAfter(text, end, isEmpty) {
      const caption = ANY_CAPTION.exec(text.slice(end));
      return caption ? text.slice(end + caption.index + caption[0].length) : isEmpty ? text.slice(end) : "";
    },
  }),
};
