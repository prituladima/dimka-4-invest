// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

// Where the vertices go. Places are {x, y}, kept in a Map by name.

/** The length of an edge that the springs want. */
export const EDGE_LENGTH = 110;
/** Vertices farther from each other than this many lengths of an edge do not push: separate parts need not be far apart. */
const REACH = 2.65;

/** Connected parts of the graph, as arrays of names. */
export function components({ nodes, edges }) {
  const next = new Map(nodes.map((name) => [name, []]));
  for (const { from, to } of edges) {
    next.get(from).push(to);
    next.get(to).push(from);
  }
  const seen = new Set();
  return nodes.filter((name) => !seen.has(name)).map((start) => {
    if (seen.has(start)) return null;
    const part = [start];
    seen.add(start);
    for (const name of part) {  // grows while it is walked
      for (const other of next.get(name)) {
        if (seen.has(other)) continue;
        seen.add(other);
        part.push(other);
      }
    }
    return part;
  }).filter(Boolean);
}

/** Pairs of different vertices with an edge, each once. */
function links({ edges }) {
  const pairs = new Map();
  for (const { from, to } of edges) if (from !== to) pairs.set(from < to ? `${from} ${to}` : `${to} ${from}`, [from, to]);
  return [...pairs.values()];
}

/**
 * One step of vertices that push each other away and edges that pull like springs. Vertices in fixed do not move.
 * Returns how far the fastest one has moved; at most limit.
 */
export function relax(graph, places, fixed, limit, pairs = links(graph)) {
  const { nodes } = graph;
  const force = new Map(nodes.map((name) => [name, { x: 0, y: 0 }]));
  const k = EDGE_LENGTH;
  for (let i = 0; i < nodes.length; i++) {
    const [a, fa] = [places.get(nodes[i]), force.get(nodes[i])];
    for (let j = i + 1; j < nodes.length; j++) {
      const [b, fb] = [places.get(nodes[j]), force.get(nodes[j])];
      let [dx, dy] = [a.x - b.x, a.y - b.y];
      if (dx === 0 && dy === 0) [dx, dy] = [0.01 * (j - i), 0.01];
      const square = dx * dx + dy * dy;
      // Down to nothing at the end of the reach: a force that begins suddenly there would make vertices tremble.
      const push = k * k / square - 1 / (REACH * REACH);
      if (push <= 0) continue;
      fa.x += dx * push; fa.y += dy * push;
      fb.x -= dx * push; fb.y -= dy * push;
    }
  }
  const degree = new Map(nodes.map((name) => [name, 0]));
  for (const [from, to] of pairs) {
    degree.set(from, degree.get(from) + 1);
    degree.set(to, degree.get(to) + 1);
    const [a, b] = [places.get(from), places.get(to)];
    const [dx, dy] = [a.x - b.x, a.y - b.y];
    const pull = Math.hypot(dx, dy) / k;
    const [fa, fb] = [force.get(from), force.get(to)];
    fa.x -= dx * pull; fa.y -= dy * pull;
    fb.x += dx * pull; fb.y += dy * pull;
  }
  // Keeps separate parts from drifting apart for ever.
  const center = { x: 0, y: 0 };
  for (const name of nodes) { center.x += places.get(name).x / nodes.length; center.y += places.get(name).y / nodes.length; }
  let fastest = 0;
  for (const name of nodes) {
    if (fixed.has(name)) continue;
    const place = places.get(name);
    const f = force.get(name);
    const [x, y] = [f.x - (place.x - center.x) * 0.12, f.y - (place.y - center.y) * 0.12];
    const size = Math.hypot(x, y);
    if (size < 1e-6) continue;
    // Many springs together are a stiff one: with large steps the vertex would jump over its place and back.
    const step = Math.min(limit, size * 0.06 / Math.max(1, degree.get(name) / 4));
    places.set(name, { x: place.x + x / size * step, y: place.y + y / size * step });
    fastest = Math.max(fastest, step);
  }
  return fastest;
}

/**
 * Finds places with springs. Vertices that have a place start from it, and those in fixed stay there; new ones start beside
 * their neighbours.
 */
export function springLayout(graph, known = new Map(), fixed = new Set()) {
  const { nodes, edges } = graph;
  const places = new Map();
  for (const name of nodes) if (known.has(name)) places.set(name, { ...known.get(name) });
  const hadNone = places.size === 0;
  if (hadNone) {
    // Neighbours next to each other on a circle: fewer crossings to undo.
    const order = components(graph).flat();
    const radius = Math.max(EDGE_LENGTH * 0.6, order.length * EDGE_LENGTH / 2 / Math.PI);
    order.forEach((name, i) => places.set(name, onCircle(i, order.length, radius)));
  }
  else {
    nodes.forEach((name, i) => {
      if (places.has(name)) return;
      const near = edges.flatMap(({ from, to }) => from === name ? [to] : to === name ? [from] : []).map((other) => places.get(other)).filter(Boolean);
      const all = [...places.values()];
      const from = near.length ? near : all;
      const x = from.reduce((sum, p) => sum + p.x, 0) / from.length;
      const y = from.reduce((sum, p) => sum + p.y, 0) / from.length;
      const angle = i * 2.4;  // the golden angle: never twice the same
      places.set(name, { x: x + Math.cos(angle) * EDGE_LENGTH * 0.8, y: y + Math.sin(angle) * EDGE_LENGTH * 0.8 });
    });
  }
  const pairs = links(graph);
  const steps = Math.max(40, Math.min(500, Math.round(6e7 / (nodes.length ** 2 * 60 + 1))));
  for (let i = 0; i < steps; i++) if (relax(graph, places, fixed, Math.max(0.5, EDGE_LENGTH * 0.35 * (1 - i / steps)), pairs) < 0.05) break;
  return rounded(places);
}

const onCircle = (i, count, radius) => {
  const angle = 2 * Math.PI * i / count - Math.PI / 2;
  return count === 1 ? { x: 0, y: 0 } : { x: radius * Math.cos(angle), y: radius * Math.sin(angle) };
};

export const rounded = (places) => new Map([...places].map(([name, { x, y }]) => [name, { x: Math.round(x * 10) / 10, y: Math.round(y * 10) / 10 }]));

/** On a circle, in the order of the text. */
export function circleLayout({ nodes }) {
  const radius = Math.max(EDGE_LENGTH * 0.7, nodes.length * EDGE_LENGTH * 1.05 / 2 / Math.PI);
  return rounded(new Map(nodes.map((name, i) => [name, onCircle(i, nodes.length, radius)])));
}

/**
 * In levels from the top: from the vertices that no edge leads to when the graph is directed, otherwise from the first one
 * of every connected part.
 */
export function treeLayout(graph, directed) {
  const { nodes, edges } = graph;
  const next = new Map(nodes.map((name) => [name, []]));
  const entered = new Set();
  for (const { from, to } of edges) {
    if (from === to) continue;
    next.get(from).push(to);
    if (directed) entered.add(to);
    else next.get(to).push(from);
  }
  const places = new Map();
  const seen = new Set();
  const gap = EDGE_LENGTH * 0.85;
  let column = 0;
  const grow = (roots) => {
    const children = new Map();
    const level = new Map(roots.map((name) => [name, 0]));
    const queue = [...roots];
    for (const name of roots) seen.add(name);
    for (const name of queue) {
      children.set(name, []);
      for (const other of next.get(name)) {
        if (seen.has(other)) continue;
        seen.add(other);
        level.set(other, level.get(name) + 1);
        children.get(name).push(other);
        queue.push(other);
      }
    }
    // A parent is in the middle above its children. The last ones first, so that children have their place already.
    const leafColumn = new Map();
    const stack = [...roots].reverse();
    while (stack.length) {
      const name = stack.pop();
      if (children.get(name).length === 0) leafColumn.set(name, column++);
      stack.push(...[...children.get(name)].reverse());
    }
    for (const name of queue.reverse()) {
      const below = children.get(name);
      const x = below.length ? (places.get(below[0]).x + places.get(below.at(-1)).x) / 2 : leafColumn.get(name) * gap;
      places.set(name, { x, y: level.get(name) * EDGE_LENGTH * 0.9 });
    }
  };
  for (const part of components(graph)) {
    const roots = directed ? part.filter((name) => !entered.has(name)) : [part[0]];
    grow(roots.length ? roots : [part[0]]);
    for (const name of part) if (!seen.has(name)) grow([name]);
    column += 0.4;
  }
  return rounded(places);
}
