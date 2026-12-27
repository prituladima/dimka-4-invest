// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

// A scene is what a Graph cell stores:
//   {text, directed, places: {name: [x, y]}, pinned: [name, ...], live, view: {x, y, zoom} or null}
// pinned vertices were put in their places by the user; view is null while everything is to be in view.
import { readScene, writeScene } from "./format.js";
import { parseGraph } from "./graph.js";
import { springLayout } from "./layout.js";

export const emptyScene = () => ({ text: "", directed: false, places: {}, pinned: [], live: false, view: null });

/** The text of a scene in the notebook, see format.js. */
export const storeScene = writeScene;

/** Reads what storeScene has written, or the JSON of version 0.1. */
export const parseScene = (stored) => stored && !stored.startsWith("{") ? readScene(stored, emptyScene())
  : { ...emptyScene(), ...(stored ? JSON.parse(stored) : {}) };

/** The same for a .graph file, which ends with a line break as other text files do. */
export const parseFile = (text) => text.trim() ? parseScene(text.replace(/\r?\n$/, "")) : emptyScene();
export const storeFile = (scene) => `${storeScene(scene)}\n`;

export const isEmpty = (scene) => !scene.text.trim();

export const placesOf = (scene) => new Map(Object.entries(scene.places).map(([name, [x, y]]) => [name, { x, y }]));
export const storedPlaces = (places) => Object.fromEntries([...places].map(([name, { x, y }]) => [name, [x, y]]));

/** The graph of a scene with a place for every vertex. */
export function graphOf(scene) {
  const graph = parseGraph(scene.text);
  const known = placesOf(scene);
  const places = graph.nodes.every((name) => known.has(name)) ? known : springLayout(graph, known, new Set([...known.keys()]));
  return { graph, places };
}
