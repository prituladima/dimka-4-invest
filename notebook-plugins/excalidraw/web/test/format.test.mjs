// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

import assert from "node:assert/strict";
import { test } from "node:test";
import { readScene, writeScene } from "../src/format.js";

const rectangle = { id: "a", type: "rectangle", x: 10.123456, y: -0.001, width: 100, height: 50, angle: 0.123456789, strokeColor: "#1e1e1e", groupIds: [], seed: 5,
  version: 12, versionNonce: 99, updated: 1700000000, isDeleted: false, boundElements: null, roundness: { type: 3 } };
const file = { id: "f", mimeType: "image/png", dataURL: "data:image/png;base64," + "Ab1+".repeat(400), created: 1 };
const scene = (...elements) => ({ type: "excalidraw", version: 2, source: "https://excalidraw.com", elements, appState: { zoom: { value: 1.25 }, scrollX: 10.5 }, files: {} });

test("a drawing survives being text", () => {
  const text = { ...rectangle, id: "t", type: "text", text: "--> #%%\n-- Привіт \"x\"" };
  const line = { ...rectangle, id: "l", type: "freedraw", points: Array.from({ length: 200 }, (_, i) => [i, i / 3]) };
  const stored = writeScene({ ...scene(rectangle, text, line), files: { f: file } });
  const back = readScene(stored);
  const { version, versionNonce, updated, ...kept } = rectangle;
  assert.deepEqual(back.elements[0], { ...kept, x: 10.12, y: 0, angle: 0.123457, boundElements: [] });
  assert.equal(back.elements[1].text, text.text);
  assert.equal(back.elements[2].points.length, 200);
  assert.deepEqual(back.elements[2].points[1], [1, 0.33]);
  assert.deepEqual(back.files, { f: file });
  assert.deepEqual(back.appState, { zoom: { value: 1.25 }, scrollX: 10.5 });
  assert.ok(!stored.includes("--"));
  assert.ok(stored.split("\n").every((part) => part.length < 130 && !/^\s*#/.test(part)));
  assert.equal(writeScene(back), stored);
});

test("moving a shape changes the lines of its place only", () => {
  const [before, after] = [rectangle, { ...rectangle, x: 60, version: 13, versionNonce: 7, updated: 1800000000 }].map((shape) => writeScene(scene(shape)).split("\n"));
  assert.equal(before.length, after.length);
  assert.deepEqual(after.filter((line, i) => line !== before[i]).map((line) => line.trim()), ['"x": 60,']);
  assert.equal(before[0], "{");
  assert.equal(before[1], '  "type": "excalidraw",');
});
