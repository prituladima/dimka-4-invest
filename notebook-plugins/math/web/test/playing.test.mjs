// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

import assert from "node:assert/strict";
import { test } from "node:test";
import { evaluateScene, markdownOf, movementOf, parseScene, sceneAt, storeScene } from "../src/scene.js";

const TEXT = "mode: 2d\nformula: y=\\sin(ax)\n  color: #d0433b\nformula: a=1\n  color: #2f6fb7\n  playing: yes\n  slider: 0..4";

test("a playing slider is stored", () => {
  assert.equal(parseScene(TEXT).rows[1].playing, true);
  assert.equal(storeScene(parseScene(TEXT)), TEXT);
});

test("it goes to one end, to the other, and is back", () => {
  const scene = parseScene(TEXT);
  const movement = movementOf(scene);
  const at = (time) => sceneAt(scene, movement, time).rows[1].latex;
  assert.deepEqual([0, 0.125, 0.375, 0.5, 0.875].map(at), ["a=1", "a=2", "a=4", "a=3", "a=0"]);
  assert.equal(at(1), at(0));
  assert.equal(at(0.25), at(0.5));  // the same picture on the way back
  assert.equal(scene.rows[1].latex, "a=1");
});

test("sliders that stand still", () => {
  assert.equal(movementOf(parseScene(TEXT.replace("  playing: yes\n", ""))), null);
  assert.equal(movementOf(parseScene(TEXT.replace("a=1", "a=x"))), null);
});

test("without a graph it is a picture only when something moves", () => {
  const markdown = (text) => { const scene = parseScene(text); return markdownOf(scene, evaluateScene(scene).results); };
  const text = TEXT.replace("2d", "none");
  assert.equal(markdown(text), null);
  assert.match(markdown(text.replace("  playing: yes\n", "")), /a=1/);
});

const SPACE = "mode: 3d\nview 3d: turn=0.5 tilt=0.4 spin=1.5 scale=1 x=-5..5 y=-5..5 z=-5..5\nformula: z=xa\nformula: a=1\n  slider: 0..4";

test("a 3D graph that turns on its own", () => {
  const scene = parseScene(SPACE);
  assert.equal(storeScene(scene), SPACE);
  const movement = movementOf(scene);
  const at = (time) => sceneAt(scene, movement, time).view3.turn;
  assert.equal(at(0), 0.5);
  assert.equal(at(0.5), 0.5 + 5 * 1.5);  // 5 seconds at its speed, and then the same way back
  assert.equal(at(0.25), at(0.75));
  assert.equal(at(1), at(0));
  assert.equal(movementOf(parseScene(SPACE.replace("mode: 3d", "mode: 2d"))), null);
});

test("a slider and the graph move together", () => {
  const scene = parseScene(SPACE.replace("  slider", "  playing: yes\n  slider"));
  const { rows, view3 } = sceneAt(scene, movementOf(scene), 0.125);
  assert.equal(rows[1].latex, "a=2");
  assert.equal(view3.turn, 0.5 + 0.25 * 5 * 1.5);
});
