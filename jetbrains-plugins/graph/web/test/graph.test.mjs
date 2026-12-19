// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

import assert from "node:assert/strict";
import { test } from "node:test";
import { addEdge, freeName, parseGraph, removeEdge, removeNode, renameNode, setWeight } from "../src/graph.js";
import { EDGE_LENGTH, circleLayout, components, relax, springLayout, treeLayout } from "../src/layout.js";

const distance = (places, a, b) => Math.hypot(places.get(a).x - places.get(b).x, places.get(a).y - places.get(b).y);

test("lines", () => {
  const { nodes, edges, errors } = parseGraph("1 2\n  2\t3   10 \n\nalone\nKyiv Lviv 540km\n-1 2.5 x_y\r\n1 1\na b c d");
  assert.deepEqual(nodes, ["1", "2", "3", "alone", "Kyiv", "Lviv", "-1", "2.5"]);
  assert.deepEqual(edges.map(({ from, to, weight }) => [from, to, weight]), [["1", "2", null], ["2", "3", "10"], ["Kyiv", "Lviv", "540km"], ["-1", "2.5", "x_y"], ["1", "1", null]]);
  assert.deepEqual(errors.map(({ line }) => line), [7]);
  assert.deepEqual(parseGraph(""), { nodes: [], edges: [], errors: [] });
});

test("changes keep the other lines", () => {
  const text = "1 2\n2 3 10\n\n7";
  assert.equal(addEdge(text, "3", "7"), "1 2\n2 3 10\n\n7\n3 7");
  assert.equal(addEdge("", "a", "b"), "a b");
  const [, edge] = parseGraph(text).edges;
  assert.equal(setWeight(text, edge, "5"), "1 2\n2 3 5\n\n7");
  assert.equal(setWeight(text, edge, ""), "1 2\n2 3\n\n7");
  assert.equal(removeEdge(text, edge), "1 2\n\n7\n3");  // 3 is still there
  assert.equal(removeNode(text, "2"), "\n7\n1\n3");
  assert.equal(renameNode(text, "2", "two"), "1 two\ntwo 3 10\n\n7");
  assert.equal(renameNode("1 2 2", "2", "x"), "1 x 2");  // the weight is not a name
  assert.equal(renameNode(text, "2", "3"), null);
  assert.equal(renameNode(text, "2", "a b"), null);
  assert.equal(freeName(["1", "2", "4"]), "3");
});

test("springs", () => {
  const graph = parseGraph("1 2\n2 3\n3 4\n4 1\n5\n6 7");
  const places = springLayout(graph);
  assert.equal(places.size, 7);
  for (const { from, to } of graph.edges) assert.ok(distance(places, from, to) > 50 && distance(places, from, to) < 2.5 * EDGE_LENGTH, `${from} ${to}: ${distance(places, from, to)}`);
  for (const a of graph.nodes) for (const b of graph.nodes) if (a !== b) assert.ok(distance(places, a, b) > 45, `${a} ${b}`);
  const fixed = springLayout(graph, new Map([["1", { x: 500, y: 500 }]]), new Set(["1"]));
  assert.deepEqual(fixed.get("1"), { x: 500, y: 500 });
  assert.ok(distance(fixed, "1", "2") < 300);
  assert.equal(components(graph).length, 3);
  assert.deepEqual(springLayout(graph), places);  // the same every time
});

test("a large graph does not take long", () => {
  const lines = Array.from({ length: 400 }, (_, i) => `${i} ${Math.floor(i / 2)}`).join("\n");
  const started = performance.now();
  springLayout(parseGraph(lines));
  assert.ok(performance.now() - started < 3000, `${performance.now() - started} ms`);
});

test("tree and circle", () => {
  const graph = parseGraph("1 2\n1 3\n2 4\n2 5\n3 6");
  for (const directed of [true, false]) {
    const places = treeLayout(graph, directed);
    const { y } = places.get("1");
    assert.ok(places.get("2").y === places.get("3").y && places.get("2").y > y && places.get("4").y > places.get("2").y);
    assert.ok(Math.abs(places.get("2").x - (places.get("4").x + places.get("5").x) / 2) < 0.2);
    for (const a of graph.nodes) for (const b of graph.nodes) if (a !== b) assert.ok(distance(places, a, b) > 45);
  }
  assert.equal(treeLayout(parseGraph("1 2\n2 3\n3 1"), true).size, 3);  // a cycle has no beginning
  const circle = circleLayout(graph);
  const radii = [...circle.values()].map(({ x, y }) => Math.hypot(x, y));
  assert.ok(Math.max(...radii) - Math.min(...radii) < 0.2);
});

test("springs come to rest", () => {
  const graphs = {
    parts: "1 2\n2 3\n3 1\nKyiv Lviv\n3 Kyiv\nalone",
    path: Array.from({ length: 12 }, (_, i) => `${i} ${i + 1}`).join("\n"),
    star: Array.from({ length: 30 }, (_, i) => `0 ${i + 1}`).join("\n"),
    tree: Array.from({ length: 40 }, (_, i) => `${i + 1} ${Math.floor(i / 3)}`).join("\n"),
    dense: Array.from({ length: 12 }, (_, i) => Array.from({ length: i }, (_, j) => `${i} ${j}`)).flat().join("\n"),
  };
  for (const [name, text] of Object.entries(graphs)) {
    const graph = parseGraph(text);
    const places = springLayout(graph);
    for (let i = 0; i < 1500; i++) relax(graph, places, new Set(), 12);
    const speed = relax(graph, places, new Set(), 12);
    assert.ok(speed < 0.1, `${name}: ${speed}`);
  }
});
