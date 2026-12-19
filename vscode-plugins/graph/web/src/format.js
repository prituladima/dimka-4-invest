// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

// A scene as text, the way it is stored in the notebook: made to be read in a git diff, with a line for everything that can
// change on its own.
//
//   directed
//   live springs
//   view: x=0 y=10 zoom=1.2
//   graph:
//     1 2 10
//     Kyiv Lviv 540km
//   places:
//     1 -120 40 pinned
//     2 0 35
import { parseGraph } from "./graph.js";

export class FormatError extends Error {}

const number = (v) => String(Number(v.toPrecision(6)));
const read = (text) => {
  const v = Number(text);
  if (!text || Number.isNaN(v)) throw new FormatError(`Not a number: ${text}`);
  return v;
};

// The text is inside of an HTML comment, which must not end early, in a cell, which a line with #%% would end.
const escape = (line) => line.replace(/&(?=(amp;)*gt;)/g, "&amp;").replaceAll("-->", "--&gt;").replace(/^(\s*)([\\#])/, "$1\\$2");
const unescape = (line) => line.replace(/^(\s*)\\([\\#])/, "$1$2").replaceAll("--&gt;", "-->").replace(/&amp;(?=(amp;)*gt;)/g, "&");

export function writeScene(scene) {
  const lines = [scene.directed ? "directed" : "undirected"];
  if (scene.live) lines.push("live springs");
  if (scene.view) lines.push(`view: x=${number(scene.view.x)} y=${number(scene.view.y)} zoom=${number(scene.view.zoom)}`);
  lines.push("graph:", ...scene.text.split("\n").map((line) => `  ${escape(line)}`.trimEnd()));
  const pinned = new Set(scene.pinned);
  const places = parseGraph(scene.text).nodes.filter((name) => scene.places[name])
    .map((name) => `  ${escape(name)} ${Math.round(scene.places[name][0])} ${Math.round(scene.places[name][1])}${pinned.has(name) ? " pinned" : ""}`);
  if (places.length) lines.push("places:", ...places);
  return lines.join("\n");
}

/** Throws a FormatError for text that writeScene cannot have written, such as one with the marks of a merge conflict. */
export function readScene(text, defaults) {
  const scene = { ...structuredClone(defaults), places: {}, pinned: [] };
  const content = [];
  let part = null;
  for (const line of text.replaceAll("\r", "").split("\n")) {
    if (part === "graph" && (line === "" || line.startsWith("  "))) content.push(unescape(line.slice(2)));
    else if (line.trim() === "") continue;
    else if (line === "directed" || line === "undirected") scene.directed = line === "directed";
    else if (line === "live springs") scene.live = true;
    else if (line === "graph:" || line === "places:") part = line.slice(0, -1);
    else if (line.startsWith("view: ")) {
      const match = /^view: x=(\S+) y=(\S+) zoom=(\S+)$/.exec(line);
      if (!match) throw new FormatError(line);
      scene.view = { x: read(match[1]), y: read(match[2]), zoom: read(match[3]) };
    }
    else if (part === "places" && line.startsWith("  ")) {
      const [name, x, y, pinned, ...more] = line.trim().split(/\s+/);
      if (more.length || pinned !== undefined && pinned !== "pinned") throw new FormatError(line);
      scene.places[unescape(name)] = [read(x), read(y)];
      if (pinned) scene.pinned.push(unescape(name));
    }
    else throw new FormatError(line);
  }
  scene.text = content.join("\n");
  return scene;
}
