// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

import assert from "node:assert/strict";
import { test } from "node:test";
import { FormatError, readScene, writeScene } from "../src/format.js";
import { emptyScene, parseFile, parseScene, storeFile, storeScene } from "../src/scene.js";

const scene = {
  text: "1 2 10\n\nKyiv Lviv 540km\n#%% x\n\\a --> &gt;\nbad a b c\n", directed: true, live: true, view: { x: 1.5, y: -20, zoom: 1.25 },
  places: { 1: [10, -20], 2: [0, 5], Kyiv: [100, 1], Lviv: [7, 8], "#%%": [1, 1], x: [2, 2] }, pinned: ["2", "#%%"],
};

test("a scene survives being text", () => {
  const text = writeScene(scene);
  assert.deepEqual(readScene(text, emptyScene()), scene);
  assert.ok(!text.includes("-->"));
  assert.ok(text.split("\n").every((line) => !/^\s*#/.test(line)), text);
  assert.deepEqual(readScene(writeScene(emptyScene()), emptyScene()), emptyScene());
});

test("it is the text of the graph and the places", () => {
  const simple = { ...emptyScene(), text: "1 2 10\n2 3", places: { 1: [0.4, 0], 2: [10, 20], gone: [1, 1] }, pinned: ["1", "gone"] };
  assert.equal(storeScene(simple), "undirected\ngraph:\n  1 2 10\n  2 3\nplaces:\n  1 0 0 pinned\n  2 10 20");
});

test("a .graph file is the same text with a line break at the end", () => {
  for (const some of [scene, emptyScene(), { ...emptyScene(), text: "1 2" }, { ...emptyScene(), text: "1 2\n\n", directed: true }]) {
    const file = storeFile(some);
    assert.equal(file, `${storeScene(some)}\n`);
    assert.deepEqual(parseFile(file), some);
    assert.deepEqual(parseFile(file.replaceAll("\n", "\r\n")), some);
  }
  for (const empty of ["", "\n", " \n\n"]) assert.deepEqual(parseFile(empty), emptyScene());
  assert.equal(parseFile("directed\ngraph:\n  1 2").text, "1 2");
  assert.throws(() => parseFile("<<<<<<< HEAD\ndirected\n"), FormatError);
});

test("scenes of older versions, and broken ones", () => {
  assert.deepEqual(parseScene(JSON.stringify(scene)), scene);
  assert.equal(parseScene("").text, "");
  for (const broken of ["<<<<<<< HEAD\ndirected", "directed\ngraph:\n  1 2\n=======\n  1 3", "directed\nplaces:\n  1 a b"]) {
    assert.throws(() => readScene(broken, emptyScene()), FormatError, broken);
  }
});
