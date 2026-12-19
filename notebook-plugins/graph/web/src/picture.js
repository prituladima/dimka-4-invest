// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

// The picture of a graph: what the cell shows while it is not being edited, and what other notebook viewers show.
import { boundsOf, drawGraph } from "./draw.js";
import { graphOf, isEmpty } from "./scene.js";

/** Pixels per unit of length, so that pictures stay sharp on HiDPI screens. Same as Picture.SCALE in the IDE. */
const SCALE = 2;
const PADDING = 16;
const MAX_SIDE = 8192;

/** The scene as a PNG in Base64, null when there is nothing in it. */
export function renderPicture(scene) {
  if (isEmpty(scene)) return null;
  const { graph, places } = graphOf(scene);
  const bounds = boundsOf(graph, places, scene.directed);
  if (!bounds) return null;
  const [left, top, right, bottom] = bounds;
  const [width, height] = [right - left + 2 * PADDING, bottom - top + 2 * PADDING];
  const scale = Math.min(SCALE, MAX_SIDE / Math.max(width, height));
  const canvas = document.createElement("canvas");
  canvas.width = Math.ceil(width * scale);
  canvas.height = Math.ceil(height * scale);
  const ctx = canvas.getContext("2d");
  ctx.fillStyle = "#fff";
  ctx.fillRect(0, 0, canvas.width, canvas.height);
  ctx.scale(scale, scale);
  ctx.translate(PADDING - left, PADDING - top);
  drawGraph(ctx, graph, places, scene.directed);
  return canvas.toDataURL("image/png").split(",")[1];
}
