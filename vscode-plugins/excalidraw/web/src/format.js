// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

// A drawing as text, the way it is stored in the notebook: the JSON of an .excalidraw file, made to be read in a git diff.

const INDENT = "  ";
const LINE_LENGTH = 110;
/** What changes with every touch without anything having changed for the eye; Excalidraw makes it anew. */
const VOLATILE = new Set(["version", "versionNonce", "updated"]);
/** Numbers in pixels: more digits than these cannot be seen. */
const PIXELS = new Set(["x", "y", "width", "height", "points", "gap", "scrollX", "scrollY", "lastCommittedPoint", "fixedPoint"]);

const round = (v, digits) => {
  const result = Number(v.toFixed(digits));
  return Object.is(result, -0) ? 0 : result;
};

/** For the comment in the cell, which "-->" would end; the same string for JSON. */
const quote = (text) => JSON.stringify(text).replaceAll("--", "-\\u002d");

const isFlat = (value) => value === null || typeof value !== "object";

function write(value, indent, digits) {
  if (typeof value === "number") return String(round(value, digits));
  if (typeof value === "string") return quote(value);
  if (isFlat(value)) return String(value);
  const inner = indent + INDENT;
  if (Array.isArray(value)) {
    if (value.length === 0) return "[]";
    if (value.every((item) => isFlat(item) || Array.isArray(item) && item.every(isFlat))) {
      // Numbers and points one after the other, as many as fit in a line.
      const lines = [];
      for (const item of value) {
        const text = Array.isArray(item) ? `[${item.map((v) => write(v, "", digits)).join(", ")}]` : write(item, "", digits);
        if (lines.length && inner.length + lines.at(-1).length + text.length < LINE_LENGTH) lines[lines.length - 1] += `, ${text}`;
        else lines.push(text);
      }
      return lines.length === 1 && indent.length + lines[0].length < LINE_LENGTH ? `[${lines[0]}]` : `[\n${lines.map((line) => inner + line).join(",\n")}\n${indent}]`;
    }
    return `[\n${value.map((item) => inner + write(item, inner, digits)).join(",\n")}\n${indent}]`;
  }
  const entries = Object.entries(value).filter(([, item]) => item !== undefined);
  if (entries.length === 0) return "{}";
  return `{\n${entries.map(([key, item]) => `${inner}${quote(key)}: ${write(item, inner, PIXELS.has(key) ? 2 : 6)}`).join(",\n")}\n${indent}}`;
}

/** scene is what an .excalidraw file holds. */
export function writeScene(scene) {
  const elements = scene.elements.map((element) => Object.fromEntries(Object.entries(element).filter(([key]) => !VOLATILE.has(key))
    .map(([key, value]) => [key, key === "boundElements" ? value ?? [] : value])));  // Excalidraw takes both for nothing
  // The data of an image in pieces, as no editor likes a line of a million letters.
  const files = Object.fromEntries(Object.entries(scene.files).map(([id, file]) => [id, { ...file, dataURL: file.dataURL.match(/.{1,100}/g) }]));
  return write({ ...scene, elements, files }, "", 6);
}

export function readScene(text) {
  const scene = JSON.parse(text);
  for (const file of Object.values(scene.files ?? {})) if (Array.isArray(file.dataURL)) file.dataURL = file.dataURL.join("");
  return scene;
}
