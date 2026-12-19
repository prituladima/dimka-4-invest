// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

import assert from "node:assert/strict";
import { test } from "node:test";
import { cleanLatex, drawFormula, fileIdOf, toDataUrl } from "../src/formula.js";

test("a formula becomes outlines in its color", () => {
  const { svg, width, height } = drawFormula("\\frac{\\sqrt{\\pi}}{2}", "#e03131");
  assert.match(svg, /^<svg xmlns="http:\/\/www.w3.org\/2000\/svg" width="[\d.]+" height="[\d.]+" viewBox="[^"]+">/);
  assert.ok(svg.includes("#e03131") && !svg.includes("currentColor") && svg.includes("<path"));
  assert.ok(!/<(text|use|foreignObject|image)\b|href|url\(/.test(svg));  // nothing that has to be loaded
  assert.ok(width > 10 && width < 60 && height > 30 && height < 80, `${width} ${height}`);
  assert.equal(drawFormula("x", "#000").svg, drawFormula("x", "#000").svg);
});

test("the same picture has the same name", () => {
  const [a, b] = ["x", "y"].map((latex) => drawFormula(latex, "#000").svg);
  assert.equal(fileIdOf(a), fileIdOf(a));
  assert.notEqual(fileIdOf(a), fileIdOf(b));
  assert.match(fileIdOf(a), /^formula-[0-9a-f]{16}$/);
  assert.equal(Buffer.from(toDataUrl(a).split(",")[1], "base64").toString(), a);
});

test("what was typed becomes LaTeX that everyone knows", () => {
  assert.equal(cleanLatex("A=\\left\\lbrack\\left\\lbrack1,2\\right\\rbrack,\\left\\lbrack3,4\\right\\rbrack\\right\\rbrack"), "A=\\begin{bmatrix}1 & 2\\\\ 3 & 4\\end{bmatrix}");
  assert.equal(cleanLatex("\\sqrt{\\placeholder{}}"), "\\sqrt{}");
  assert.equal(cleanLatex("\\placeholder{}"), "");
  assert.equal(cleanLatex("  "), "");
  for (const latex of ["\\int_0^1x^2dx", "\\begin{cases}1 & x<0\\\\ 2 & x\\ge0\\end{cases}", "\\left\\Vert v\\right\\Vert_2", "\\operatorname{pseudo\\_inv}\\left(A\\right)", "A\\odot B"]) {
    assert.ok(!drawFormula(latex, "#000").svg.includes("merror"), latex);
  }
});
