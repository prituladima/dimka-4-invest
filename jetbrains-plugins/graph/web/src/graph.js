// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

// The text of a graph. Every line is "from to weight", "from to", or "vertex"; names and weights are numbers or any words
// without spaces. The functions that change the graph change only the lines they have to.

const words = (line) => line.trim().split(/\s+/).filter(Boolean);

/**
 * {nodes: [name, ...] in the order they appear, edges: [{from, to, weight, line}, ...], errors: [{line, message}, ...]};
 * weight is null when there is none, line the number of the line from 0.
 */
export function parseGraph(text) {
  const nodes = new Set();
  const edges = [];
  const errors = [];
  text.split("\n").forEach((content, line) => {
    const [from, to, weight = null, ...more] = words(content);
    if (from === undefined) return;
    if (more.length) {
      errors.push({ line, message: "at most three words: from to weight" });
      return;
    }
    nodes.add(from);
    if (to === undefined) return;
    nodes.add(to);
    edges.push({ from, to, weight, line });
  });
  return { nodes: [...nodes], edges, errors };
}

const mapLines = (text, change) => text.split("\n").map(change).filter((line) => line !== null).join("\n");

export function addLine(text, ...parts) {
  const before = text.replace(/\s+$/, "");
  return `${before}${before && "\n"}${parts.join(" ")}`;
}

export function addEdge(text, from, to) {
  return addLine(text, from, to);
}

export function removeEdge(text, edge) {
  const { from, to } = edge;
  const left = mapLines(text, (line, i) => i === edge.line ? null : line);
  // The vertices stay, also when this was all that mentioned them.
  const { nodes } = parseGraph(left);
  return [...new Set([from, to])].filter((name) => !nodes.includes(name)).reduce((result, name) => addLine(result, name), left);
}

/** Removes a vertex with its edges; the other ends of them stay. */
export function removeNode(text, name) {
  const { nodes } = parseGraph(text);
  const left = mapLines(text, (line) => {
    const parts = words(line);
    return parts.length <= 3 && (parts[0] === name || parts[1] === name) ? null : line;
  });
  const still = new Set(parseGraph(left).nodes);
  return nodes.filter((other) => other !== name && !still.has(other)).reduce((result, other) => addLine(result, other), left);
}

/** Gives a vertex another name, which must be a word without spaces; returns null when it is taken. */
export function renameNode(text, name, next) {
  if (name === next) return text;
  if (!next || /\s/.test(next) || parseGraph(text).nodes.includes(next)) return null;
  return mapLines(text, (line) => {
    const parts = words(line);
    if (parts.length > 3 || parts[0] !== name && parts[1] !== name) return line;
    return parts.map((part, i) => i < 2 && part === name ? next : part).join(" ");
  });
}

/** Changes the weight of an edge; an empty one removes it. */
export function setWeight(text, edge, weight) {
  return mapLines(text, (line, i) => i === edge.line ? [edge.from, edge.to, weight].filter(Boolean).join(" ") : line);
}

/** The smallest whole number that is not a name yet. */
export function freeName(nodes) {
  const taken = new Set(nodes);
  let n = 1;
  while (taken.has(String(n))) n++;
  return String(n);
}
