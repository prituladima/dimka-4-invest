// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

import { scaleOf, withDarkColors } from "../web/src/gif.js";
import { darkPictureIn, toBase64, toBytes } from "../web/src/png.js";
import { cellText } from "./cell-text.js";

const pictureName = "Math";
const picture = `![${pictureName}](attachment:math.png)`;
/** The caption as any version has written it; the first one had the name WYSWYG. */
const ANY_CAPTION = /<sub>Use the (?:\[jetbrains_notebook_math_WYSI?WYG\]|\[JetBrains\]\([^)\s]*\) or \[JupyterLab\])\([^)\s]*\) plugin to edit this math[^<\n]*<\/sub>/;

export const kind = {
  /** The renderer and the commands as package.json names them. */
  renderer: "notebook-math-renderer",
  command: "notebook-math",
  /** For style.js. */
  className: "math-scene",
  description: "Formulas that look like formulas while you type them, with 2D and 3D graphs, in the cells of a Jupyter notebook.",
  label: "Math",
  article: "a",
  /** What the page adds to its window, see web/src/main.js. */
  global: "math",
  /** The link to the plugin for JetBrains IDEs in the line below the picture, also as older versions have written it. */
  link: 'a:is([href*="/jetbrains-plugins/math"], [href*="/jetbrains_notebook_math"])',
  height: 480,
  emptyHeight: 140,
  attachment: "math.png",
  picture,
  pictureName,
  /** Pixels for each unit of length; gif is in Base64, of which the beginning is enough. */
  animationScale: (gif) => scaleOf(toBytes(gif.slice(0, 16))),
  /** Pictures of 3D graphs have one for dark themes in them. Returns its address, or null. */
  darkPictureIn(data) {
    if (data["image/gif"]) {
      const gif = withDarkColors(toBytes(data["image/gif"]));
      return gif && `data:image/gif;base64,${toBase64(gif)}`;
    }
    const jpeg = data["image/png"] && darkPictureIn(data["image/png"]);
    return jpeg ? `data:image/jpeg;base64,${jpeg}` : null;
  },
  /** Also when the notebook was closed before an animation was finished. */
  isOutdated(data, scene) {
    if (/^ {2}playing: yes$/m.test(scene) || /^mode: 3d$[^]*^view 3d: .*\bspin=/m.test(scene)) return !data["image/gif"];
    return scene.startsWith("mode: 3d") && !this.darkPictureIn(data);
  },
  text: cellText({
    start: "<!-- math-cell",
    isText: (scene) => scene.startsWith("mode: "),
    picture,
    caption: `<sub>Use the [JetBrains](https://github.com/prituladima/dimka-4-invest/tree/master/jetbrains-plugins/math) or [JupyterLab](https://github.com/prituladima/dimka-4-invest/tree/master/notebook-plugins/math) plugin to edit this math. It is free and open source.</sub>`,
    restAfter(text, end, isEmpty) {
      const caption = ANY_CAPTION.exec(text.slice(end));
      return caption ? text.slice(end + caption.index + caption[0].length) : isEmpty ? text.slice(end) : "";
    },
  }),
};
