// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

// The picture of a scene: what the cell shows while it is not being edited, and what other notebook viewers show.
import { convertLatexToMarkup } from "mathlive";
import { hasColor, turnedAround } from "./dark.js";
import { drawPlane } from "./plot2d.js";
import { buildScene, drawSpace } from "./plot3d.js";
import { choosePalette, darkPalette, GifWriter, paletteMapper } from "./gif.js";
import { toBase64, withDarkPicture } from "./png.js";
import { evaluateScene, isEmpty, movementOf, PLAY_MS, sceneAt, valueSuffix } from "./scene.js";

/** Pixels per unit of length, so that pictures stay sharp on HiDPI screens. Same as Picture.SCALE in the IDE. */
const SCALE = 2;
const GRAPH = { width: 640, height: 440 };
const MAX_SIDE = 8192;
/** Of the picture for dark themes: a tenth of the PNG's size, and no difference can be seen. */
const JPEG_QUALITY = 0.92;

/** Pixels per unit of length of an animation: the second when the file would be larger than SMALL_BYTES with the first. */
const ANIMATION_SCALES = [1.5, 1];
const SMALL_BYTES = 4e6;
/** Of each picture of an animation, in hundredths of a second as in GIF files: 50 in a second. Browsers show none faster. */
const FRAME_TIME = 2;
/** Where pictures of an animation are looked at, each with the one after it, to choose its colours and to estimate its size. */
const SAMPLES = 4;

const STYLE = `
  .picture { font: 15px/1.45 system-ui, sans-serif; color: #1b1b1f; display: inline-block; box-sizing: border-box; background: #fff; }
  .picture .line { display: flex; align-items: center; gap: 10px; padding: 7px 4px; font-size: 19px; white-space: nowrap; }
  .picture .note { font-size: 15px; white-space: pre-wrap; max-width: 760px; }
  .picture .mark { flex: none; width: 11px; height: 11px; border-radius: 50%; }
  .picture.beside { padding: 6px 14px 6px 6px; }
`;

let styles = null;

/** The formula fonts as text: a picture of HTML cannot load files. */
async function loadStyles() {
  let css = await (await fetch("mathlive-static.css")).text();
  for (const [reference, file] of [...css.matchAll(/url\(([^)]+\.woff2)\)/g)]) {
    const bytes = new Uint8Array(await (await fetch(file)).arrayBuffer());
    const base64 = btoa(Array.from(bytes, (byte) => String.fromCharCode(byte)).join(""));
    css = css.replace(reference, `url(data:font/woff2;base64,${base64})`);
  }
  return css + STYLE;
}

function formulas(scene, results) {
  const box = document.createElement("div");
  box.className = scene.mode === "none" ? "picture" : "picture beside";
  scene.rows.forEach((row, i) => {
    const line = document.createElement("div");
    line.className = "line";
    if (row.type === "note") {
      if (!row.text?.trim()) return;
      line.classList.add("note");
      line.textContent = row.text;
    }
    else {
      if (!row.latex?.trim()) return;
      if (scene.mode !== "none") {
        const mark = document.createElement("span");
        mark.className = "mark";
        if (results[i].plots.length && !row.hidden) mark.dataset.color = row.color;
        line.append(mark);
      }
      const formula = document.createElement("span");
      formula.innerHTML = convertLatexToMarkup("\\displaystyle " + row.latex.replace(/\\placeholder\{\}/g, "") + valueSuffix(row, results[i]));
      line.append(formula);
    }
    box.append(line);
  });
  return box;
}

async function drawHtml(ctx, element, width, height, scale) {
  styles ??= loadStyles();
  const html = new XMLSerializer().serializeToString(element);
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="${width * scale}" height="${height * scale}" viewBox="0 0 ${width} ${height}">` +
    `<foreignObject width="${width}" height="${height}"><style xmlns="http://www.w3.org/1999/xhtml">${await styles}</style>${html}</foreignObject></svg>`;
  const image = new Image();
  image.src = "data:image/svg+xml;charset=utf-8," + encodeURIComponent(svg);
  await image.decode();
  ctx.drawImage(image, 0, 0, width, height);
}

/** How large the formulas of some scenes are, each {scene, results}; their boxes are for draw(). */
async function layOut(states) {
  const boxes = states.map(({ scene, results }) => formulas(scene, results));
  const holder = document.createElement("div");
  holder.className = "measure";
  const style = document.createElement("style");
  style.textContent = STYLE;
  holder.append(style, ...boxes);
  document.body.append(holder);
  await document.fonts.ready;
  const sizes = boxes.map((box) => box.getBoundingClientRect());
  holder.remove();
  return { boxes, left: { width: Math.ceil(Math.max(...sizes.map((size) => size.width))), height: Math.ceil(Math.max(...sizes.map((size) => size.height))) } };
}

/** Draws pictures of one size, each of a scene with its items, as evaluateScene returns them, and its formulas. */
class Painter {
  constructor(scene, left, mostPixels) {
    const { aspect = GRAPH.height / GRAPH.width } = scene.view;
    this.left = left;
    this.aspect = aspect;
    this.graph = scene.mode === "none" ? { width: 0, height: 0 }
      : scene.mode === "3d" ? GRAPH : { width: GRAPH.width, height: Math.round(GRAPH.width * Math.max(0.4, Math.min(1, aspect))) };
    this.width = left.width + this.graph.width;
    this.height = Math.max(left.height, this.graph.height);
    this.scale = Math.min(mostPixels, MAX_SIDE / Math.max(this.width, this.height));
  }

  /** space is what buildScene returns, for a 3D graph. */
  async draw({ scene, items, box, space }, isDark = false) {
    const { left, aspect, graph, width, height, scale } = this;
    const canvas = document.createElement("canvas");
    canvas.width = Math.round(width * scale);
    canvas.height = Math.round(height * scale);
    const ctx = canvas.getContext("2d", { willReadFrequently: true });
    ctx.scale(scale, scale);
    ctx.fillStyle = "#fff";
    ctx.fillRect(0, 0, width, height);
    if (graph.width) {
      ctx.save();
      ctx.translate(left.width, 0);
      ctx.beginPath();
      ctx.rect(0, 0, graph.width, graph.height);
      ctx.clip();
      if (scene.mode === "2d") {
        // From where to where the axes reach is the same as in the editor.
        const view = { ...scene.view, ratio: scene.view.ratio * graph.height / graph.width / aspect };
        drawPlane(ctx, graph.width, graph.height, view, items, scene);
      }
      else drawSpace(ctx, graph.width, graph.height, scene.view3, space, { ...scene, isDark }, 2 * scale);
      ctx.restore();
      ctx.strokeStyle = "#d8d8d8";
      ctx.lineWidth = 1;
      ctx.strokeRect(left.width + 0.5, 0.5, graph.width - 1, graph.height - 1);
    }
    for (const mark of box.querySelectorAll(".mark[data-color]")) {
      const { color } = mark.dataset;
      const rgb = [1, 3, 5].map((i) => parseInt(color.slice(i, i + 2), 16));
      mark.style.background = isDark && hasColor(rgb) ? `rgb(${turnedAround(rgb).map(Math.round)})` : color;
    }
    await drawHtml(ctx, box, left.width, left.height, scale);
    return canvas;
  }
}

/** The scene as a PNG in Base64, null when there is nothing in it. */
export async function renderPicture(scene) {
  if (!scene.mode || isEmpty(scene)) return null;
  const state = { scene, ...evaluateScene(scene) };
  const { boxes: [box], left } = await layOut([state]);
  const painter = new Painter(scene, left, SCALE);
  Object.assign(state, { box, space: scene.mode === "3d" ? buildScene(state.items, scene.view3) : null });
  const png = (await painter.draw(state)).toDataURL("image/png").split(",")[1];
  if (!state.space) return png;
  return withDarkPicture(png, (await painter.draw(state, true)).toDataURL("image/jpeg", JPEG_QUALITY).split(",")[1]);
}

/** Lets the browser do something else, such as react to the mouse. Not with a timer: those are slow in a page that is not shown. */
const pause = () => new Promise((resolve) => {
  const { port1, port2 } = new MessageChannel();
  port1.onmessage = () => {
    port1.close();
    resolve();
  };
  port2.postMessage(null);
});

/**
 * The scene with what moves in it, such as sliders that go from one end to the other, there and back, as a GIF in Base64. Null
 * when nothing moves, or when it was cancelled. onProgress gets a number from 0 to 1.
 */
export async function renderAnimation(scene, { onProgress = () => {}, isCancelled = () => false } = {}) {
  const movement = movementOf(scene);
  if (!movement || isEmpty(scene)) return null;
  const count = PLAY_MS / 10 / FRAME_TIME;
  // A picture has to be at each end, so that the way back can show those of the way there.
  movement.phases = movement.phases.map((slider) => ({ ...slider, phase: Math.round(slider.phase * count) / count }));
  /** What does not depend on the side a 3D graph is seen from, by the formulas. */
  const contents = new Map();
  const states = new Map();
  const order = Array.from({ length: count }, (_, frame) => {
    const moved = sceneAt(scene, movement, frame / count);
    const formulas = JSON.stringify(moved.rows.map((row) => row.latex));
    if (!contents.has(formulas)) contents.set(formulas, { scene: moved, ...evaluateScene(moved) });
    const key = `${moved.view3.turn} ${formulas}`;
    if (!states.has(key)) states.set(key, { scene: moved, content: contents.get(formulas), uses: 0 });
    states.get(key).uses++;
    return states.get(key);
  });
  const { boxes, left } = await layOut([...contents.values()]);
  [...contents.values()].forEach((content, i) => { content.box = boxes[i]; });

  for (const scale of ANIMATION_SCALES) {
    const painter = new Painter(scene, left, scale);
    const pixelsOf = async ({ scene, content }, isDark = false) => {
      if (scene.mode === "3d") content.space ??= buildScene(content.items, scene.view3);
      const canvas = await painter.draw({ ...content, scene }, isDark);
      await pause();
      return new Uint32Array(canvas.getContext("2d").getImageData(0, 0, canvas.width, canvas.height).data.buffer);
    };
    // On the way there only: the way back has the same.
    const places = Array.from({ length: SAMPLES }, (_, i) => Math.floor((i + 0.5) * count / 2 / SAMPLES));
    const samples = [];
    for (const place of places) {
      for (const state of [order[place], order[place + 1]]) {
        if (isCancelled()) return null;
        onProgress(0);
        samples.push({ state, pixels: await pixelsOf(state) });
      }
      if (scene.mode === "3d") samples.at(-1).dark = await pixelsOf(samples.at(-1).state, true);
    }
    const palette = choosePalette(samples.map(({ pixels }) => pixels));
    const toIndices = paletteMapper(palette);
    for (const sample of samples) sample.indices = toIndices(sample.pixels);
    const dark = scene.mode === "3d" ? darkPalette(palette, samples.filter((sample) => sample.dark).map(({ indices, dark }) => [indices, dark])) : null;
    const newWriter = () => new GifWriter(Math.round(painter.width * painter.scale), Math.round(painter.height * painter.scale), palette, dark, painter.scale);
    if (scale !== ANIMATION_SCALES.at(-1)) {
      let changes = 0;
      for (let i = 0; i < samples.length; i += 2) {
        const trial = newWriter();
        trial.add(samples[i].indices, FRAME_TIME);
        const before = trial.size;
        trial.add(samples[i + 1].indices, FRAME_TIME);
        changes += trial.size - before;
      }
      if (changes / SAMPLES * count > SMALL_BYTES) continue;
    }
    const writer = newWriter();
    let drawn = 0;
    for (const state of order) {
      if (isCancelled()) return null;
      if (!state.indices) {
        state.indices = toIndices(await pixelsOf(state));
        onProgress(0.95 * ++drawn / states.size);
      }
      writer.add(state.indices, FRAME_TIME);
      if (--state.uses === 0) state.indices = null;
      await pause();
    }
    return toBase64(writer.end());
  }
}
