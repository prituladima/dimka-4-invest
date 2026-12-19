// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

// Draws a graph on a canvas, and tells what is at a place of it.

const FONT = "15px system-ui, sans-serif";
const WEIGHT_FONT = "13px system-ui, sans-serif";
export const RADIUS = 19;
const STYLE = {
  node: "#eeeefc", nodeEdge: "#4a46b8", text: "#1b1b1f", edge: "#5d5d68", weight: "#b3400e",
  hover: "#dcdbfa", selected: "#c9c6f7", removed: "#fbdcd8", removedEdge: "#d0433b",
};

const measuring = {};
/** The width of a text in pixels. */
export function widthOf(text, font = FONT) {
  measuring.ctx ??= new OffscreenCanvas(1, 1).getContext("2d");
  if (measuring.font !== font) measuring.ctx.font = measuring.font = font;
  return measuring.ctx.measureText(text).width;
}

/** Half of the width of a vertex: a circle, or longer for long names. */
export const halfWidth = (name) => Math.max(RADIUS, widthOf(name) / 2 + 9);

/** Where the line from the middle of a vertex towards (x, y) leaves it. */
function border(name, place, x, y, extra = 0) {
  const r = RADIUS + extra;
  const flat = halfWidth(name) - RADIUS;  // the straight part on each side of the middle
  const [dx, dy] = [x - place.x, y - place.y];
  const length = Math.hypot(dx, dy) || 1;
  const [ux, uy] = [dx / length, dy / length];
  // Out of the rounded shape: through its top or bottom, or through one of the half circles at its ends.
  const toEdge = uy === 0 ? Infinity : r / Math.abs(uy);
  if (Math.abs(ux) * toEdge <= flat) return { x: place.x + ux * toEdge, y: place.y + uy * toEdge };
  const along = Math.abs(ux) * flat;
  const t = along + Math.sqrt(Math.max(0, along * along - flat * flat + r * r));
  return { x: place.x + ux * t, y: place.y + uy * t };
}

/**
 * The lines of all edges: {edge, a, c, b, label, loop}, a quadratic curve from a to b through the control point c. Edges
 * between the same two vertices are bent away from each other.
 */
export function edgeShapes({ edges }, places, directed) {
  const groups = new Map();
  for (const edge of edges) {
    const key = edge.from < edge.to ? `${edge.from} ${edge.to}` : `${edge.to} ${edge.from}`;
    if (groups.has(key)) groups.get(key).push(edge);
    else groups.set(key, [edge]);
  }
  const shapes = [];
  /** Where a loop of a vertex has the most room: away from its neighbours. */
  const loopAngle = (name) => {
    const p = places.get(name);
    let [x, y] = [0, 0];
    for (const { from, to } of edges) {
      if (from === to || from !== name && to !== name) continue;
      const q = places.get(from === name ? to : from);
      const length = Math.hypot(q.x - p.x, q.y - p.y) || 1;
      x -= (q.x - p.x) / length;
      y -= (q.y - p.y) / length;
    }
    return Math.hypot(x, y) < 0.2 ? -Math.PI / 2 : Math.atan2(y, x);
  };
  for (const group of groups.values()) {
    group.forEach((edge, i) => {
      const [p, q] = [places.get(edge.from), places.get(edge.to)];
      if (edge.from === edge.to) {
        const size = 26 + 13 * i;
        const angle = loopAngle(edge.from);
        const [ux, uy] = [Math.cos(angle), Math.sin(angle)];
        const out = border(edge.from, p, p.x + ux, p.y + uy);
        const away = size * 1.34 + 9 + Math.abs(ux) * (edge.weight ? widthOf(edge.weight, WEIGHT_FONT) / 2 : 0);
        shapes.push({
          edge, loop: { x: out.x + ux * size * 0.62, y: out.y + uy * size * 0.62, r: size * 0.72, angle },
          label: { x: out.x + ux * away, y: out.y + uy * away },
        });
        return;
      }
      // Bends are to the same side for all edges of the group, whichever way they go.
      const way = edge.from < edge.to ? 1 : -1;
      const bend = (i - (group.length - 1) / 2) * 46 * way;
      const [dx, dy] = [q.x - p.x, q.y - p.y];
      const length = Math.hypot(dx, dy) || 1;
      const normal = { x: -dy / length, y: dx / length };
      const c = { x: (p.x + q.x) / 2 + normal.x * bend, y: (p.y + q.y) / 2 + normal.y * bend };
      const a = border(edge.from, p, c.x, c.y);
      const b = border(edge.to, q, c.x, c.y, directed ? 2 : 0);
      const middle = { x: (a.x + 2 * c.x + b.x) / 4, y: (a.y + 2 * c.y + b.y) / 4 };
      // Beside the line, on the side that is up, or the outer one of a bent edge.
      const side = bend !== 0 ? Math.sign(bend) : normal.y > 0 || normal.y === 0 && normal.x > 0 ? -1 : 1;
      const away = 11 + Math.abs(normal.x) * (edge.weight ? widthOf(edge.weight, WEIGHT_FONT) / 2 : 0);
      shapes.push({ edge, a, b, c, label: { x: middle.x + normal.x * side * away, y: middle.y + normal.y * side * away } });
    });
  }
  return shapes;
}

/** The part of the plane that a graph takes: [left, top, right, bottom]; null without vertices. */
export function boundsOf(graph, places, directed) {
  if (graph.nodes.length === 0) return null;
  const box = [Infinity, Infinity, -Infinity, -Infinity];
  const add = (x, y, w, h) => {
    box[0] = Math.min(box[0], x - w); box[1] = Math.min(box[1], y - h);
    box[2] = Math.max(box[2], x + w); box[3] = Math.max(box[3], y + h);
  };
  for (const name of graph.nodes) add(places.get(name).x, places.get(name).y, halfWidth(name) + 2, RADIUS + 2);
  for (const { edge, loop, label, c, a, b } of edgeShapes(graph, places, directed)) {
    if (loop) add(loop.x, loop.y, loop.r + 2, loop.r + 2);
    else add((a.x + 2 * c.x + b.x) / 4, (a.y + 2 * c.y + b.y) / 4, 2, 2);
    if (edge.weight) add(label.x, label.y, widthOf(edge.weight, WEIGHT_FONT) / 2 + 3, 9);
  }
  return box;
}

function arrowHead(ctx, tip, from, color) {
  const angle = Math.atan2(tip.y - from.y, tip.x - from.x);
  ctx.fillStyle = color;
  ctx.beginPath();
  ctx.moveTo(tip.x, tip.y);
  for (const side of [-1, 1]) ctx.lineTo(tip.x - 12 * Math.cos(angle + side * 0.4), tip.y - 12 * Math.sin(angle + side * 0.4));
  ctx.closePath();
  ctx.fill();
}

/**
 * Draws with the transformation that ctx has. marks: {node, edge, removing, draft: {from, x, y}}: what the mouse is over,
 * and the line of an edge that is being drawn.
 */
export function drawGraph(ctx, graph, places, directed, marks = {}) {
  ctx.lineCap = "round";
  ctx.lineJoin = "round";
  ctx.textAlign = "center";
  ctx.textBaseline = "middle";
  const shapes = edgeShapes(graph, places, directed);
  for (const { edge, a, b, c, loop } of shapes) {
    const isMarked = marks.edge?.line === edge.line;
    const color = !isMarked ? STYLE.edge : marks.removing ? STYLE.removedEdge : STYLE.nodeEdge;
    ctx.strokeStyle = color;
    ctx.lineWidth = isMarked ? 3 : 1.8;
    ctx.beginPath();
    if (loop) {
      // All around but for the part inside of the vertex, to the arrow.
      const end = loop.angle + Math.PI * 0.78;
      ctx.arc(loop.x, loop.y, loop.r, loop.angle - Math.PI * 0.78, end);
      ctx.stroke();
      if (!directed) continue;
      const tip = { x: loop.x + loop.r * Math.cos(end), y: loop.y + loop.r * Math.sin(end) };
      arrowHead(ctx, tip, { x: loop.x + loop.r * Math.cos(end - 9 / loop.r), y: loop.y + loop.r * Math.sin(end - 9 / loop.r) }, color);
      continue;
    }
    ctx.moveTo(a.x, a.y);
    const end = directed ? shorten(c, b, 8) : b;
    ctx.quadraticCurveTo(c.x, c.y, end.x, end.y);
    ctx.stroke();
    if (directed) arrowHead(ctx, b, c, color);
  }
  if (marks.draft) {
    const { from, x, y } = marks.draft;
    const start = border(from, places.get(from), x, y);
    ctx.strokeStyle = STYLE.nodeEdge;
    ctx.lineWidth = 2;
    ctx.setLineDash([6, 6]);
    ctx.beginPath();
    ctx.moveTo(start.x, start.y);
    ctx.lineTo(x, y);
    ctx.stroke();
    ctx.setLineDash([]);
    if (directed) arrowHead(ctx, { x, y }, start, STYLE.nodeEdge);
  }
  ctx.font = WEIGHT_FONT;
  for (const { edge, label } of shapes) {
    if (!edge.weight) continue;
    ctx.lineWidth = 4;
    ctx.strokeStyle = "rgba(255, 255, 255, 0.9)";
    ctx.strokeText(edge.weight, label.x, label.y);
    ctx.fillStyle = STYLE.weight;
    ctx.fillText(edge.weight, label.x, label.y);
  }
  ctx.font = FONT;
  for (const name of graph.nodes) {
    const { x, y } = places.get(name);
    const half = halfWidth(name);
    const isMarked = marks.node === name;
    ctx.fillStyle = !isMarked ? STYLE.node : marks.removing ? STYLE.removed : STYLE.hover;
    ctx.strokeStyle = isMarked && marks.removing ? STYLE.removedEdge : STYLE.nodeEdge;
    ctx.lineWidth = isMarked ? 2.6 : 1.8;
    ctx.beginPath();
    ctx.roundRect(x - half, y - RADIUS, 2 * half, 2 * RADIUS, RADIUS);
    ctx.fill();
    ctx.stroke();
    ctx.fillStyle = STYLE.text;
    ctx.fillText(name, x, y + 1);
  }
}

const shorten = (from, to, by) => {
  const length = Math.hypot(to.x - from.x, to.y - from.y) || 1;
  return { x: to.x - (to.x - from.x) / length * by, y: to.y - (to.y - from.y) / length * by };
};

/** The vertex at a place, the one drawn last first; or null. */
export function nodeAt({ nodes }, places, x, y) {
  return nodes.findLast((name) => {
    const place = places.get(name);
    const dx = Math.max(0, Math.abs(x - place.x) - (halfWidth(name) - RADIUS));
    return Math.hypot(dx, y - place.y) <= RADIUS + 3;
  }) ?? null;
}

/** The edge with its line or weight near a place, or null. */
export function edgeAt(graph, places, directed, x, y, reach = 8) {
  let best = null;
  let closest = reach;
  for (const { edge, a, b, c, loop, label } of edgeShapes(graph, places, directed)) {
    let distance = Infinity;
    if (edge.weight && Math.abs(x - label.x) < widthOf(edge.weight, WEIGHT_FONT) / 2 + 3 && Math.abs(y - label.y) < 9) distance = 0;
    else if (loop) distance = Math.abs(Math.hypot(x - loop.x, y - loop.y) - loop.r);
    else {
      let before = a;
      for (let i = 1; i <= 16; i++) {
        const t = i / 16;
        const point = { x: (1 - t) ** 2 * a.x + 2 * t * (1 - t) * c.x + t * t * b.x, y: (1 - t) ** 2 * a.y + 2 * t * (1 - t) * c.y + t * t * b.y };
        const [dx, dy] = [point.x - before.x, point.y - before.y];
        const s = Math.max(0, Math.min(1, ((x - before.x) * dx + (y - before.y) * dy) / (dx * dx + dy * dy || 1)));
        distance = Math.min(distance, Math.hypot(x - before.x - s * dx, y - before.y - s * dy));
        before = point;
      }
    }
    if (distance < closest) [closest, best] = [distance, { edge, label }];
  }
  return best;
}
