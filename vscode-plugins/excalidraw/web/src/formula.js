// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

// Formulas as pictures for drawings: LaTeX to an SVG made of outlines, which is sharp at every size and needs no fonts.
import { liteAdaptor } from "mathjax-full/js/adaptors/liteAdaptor.js";
import { RegisterHTMLHandler } from "mathjax-full/js/handlers/html.js";
import { TeX } from "mathjax-full/js/input/tex.js";
import "mathjax-full/js/input/tex/ams/AmsConfiguration.js";
import "mathjax-full/js/input/tex/base/BaseConfiguration.js";
import "mathjax-full/js/input/tex/noundefined/NoUndefinedConfiguration.js";
import { mathjax } from "mathjax-full/js/mathjax.js";
import { SVG } from "mathjax-full/js/output/svg.js";
import { portableLatex, withMatrices } from "./latex.js";

/** The height of the letters, in units of the drawing: about that of Excalidraw's medium text. */
export const FONT_SIZE = 24;
const EX = 0.442;  // of the font size

const adaptor = liteAdaptor();
RegisterHTMLHandler(adaptor);
const pages = mathjax.document("", { InputJax: new TeX({ packages: ["base", "ams", "noundefined"] }), OutputJax: new SVG({ fontCache: "none" }) });

/** What was typed, as everyone writes it; "" when there is nothing. */
export const cleanLatex = (typed) => portableLatex(withMatrices(typed).replace(/\\placeholder(\[[^\]]*\])?\{[^}]*\}/g, "")).replace(/_\{\s*\}|\^\{\s*\}/g, "").trim();

/** {svg, width, height} in units of the drawing. */
export function drawFormula(latex, color) {
  const svg = adaptor.innerHTML(pages.convert(latex, { display: true }));
  const size = (name) => Number(new RegExp(`\\b${name}="([\\d.]+)ex"`).exec(svg)[1]) * EX * FONT_SIZE;
  const [width, height] = [size("width"), size("height")].map((v) => Math.round(v * 100) / 100);
  const result = svg.replace(/^<svg[^>]*?viewBox="([^"]*)"[^>]*>/, (_, box) => `<svg xmlns="http://www.w3.org/2000/svg" width="${width}" height="${height}" viewBox="${box}">`)
    .replaceAll("currentColor", color).replace(/ data-[\w-]+="[^"]*"/g, "");
  return { svg: result, width, height };
}

/** The same for the same picture: that is what Excalidraw knows files by. */
export function fileIdOf(svg) {
  let [a, b] = [0x811c9dc5, 0x1000193];
  for (let i = 0; i < svg.length; i++) {
    a = Math.imul(a ^ svg.charCodeAt(i), 0x01000193) >>> 0;
    b = Math.imul(b ^ svg.charCodeAt(i), 0x85ebca6b) >>> 0;
  }
  return `formula-${a.toString(16).padStart(8, "0")}${b.toString(16).padStart(8, "0")}`;
}

export const toDataUrl = (svg) => `data:image/svg+xml;base64,${btoa(String.fromCharCode(...new TextEncoder().encode(svg)))}`;
