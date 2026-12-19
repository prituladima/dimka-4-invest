// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

// The open graph: its text on the left, and the drawing, which can be changed with the mouse as well.
import { boundsOf, drawGraph, edgeAt, nodeAt } from "./draw.js";
import { addEdge, addLine, freeName, parseGraph, removeEdge, removeNode, renameNode, setWeight } from "./graph.js";
import { circleLayout, relax, rounded, springLayout, treeLayout } from "./layout.js";
import { placesOf, storedPlaces } from "./scene.js";

const MOVE_MS = 450;
const PADDING = 46;
/** How long it takes until live springs move a third as fast. */
const COOLING_MS = 700;

function el(tag, properties = {}, ...children) {
  const element = document.createElement(tag);
  for (const [name, value] of Object.entries(properties)) {
    if (name.startsWith("on")) element.addEventListener(name.slice(2), value);
    else if (name === "class") element.className = value;
    else if (name === "html") element.innerHTML = value;
    else if (name in element) element[name] = value;
    else element.setAttribute(name, value);
  }
  element.append(...children.filter((child) => child != null));
  return element;
}

const icon = (path) => `<svg viewBox="0 0 20 20">${path}</svg>`;
const TOOLS = [
  ["move", "Move", "Drag vertices. Drag the background to move everything. Double click: rename a vertex, change a weight, add a vertex"],
  ["draw", "Draw", "Click: add a vertex. Drag from one vertex to another: add an edge"],
  ["delete", "Delete", "Click a vertex or an edge to delete it"],
];
const LAYOUTS = [
  ["springs", "Springs", icon('<circle cx="5" cy="6" r="2.5"/><circle cx="15" cy="5" r="2.5"/><circle cx="10" cy="15" r="2.5"/><path d="M7.4 5.8 12.5 5.2M6 8.3 9 12.8M14 7.3 11 12.7"/>'), "Arrange everything anew, so that edges have about the same length"],
  ["circle", "Circle", icon('<circle cx="10" cy="3.5" r="2"/><circle cx="16" cy="8" r="2"/><circle cx="14" cy="15.5" r="2"/><circle cx="6" cy="15.5" r="2"/><circle cx="4" cy="8" r="2"/>'), "Put all vertices on a circle"],
  ["tree", "Tree", icon('<circle cx="10" cy="4" r="2.3"/><circle cx="5" cy="15" r="2.3"/><circle cx="15" cy="15" r="2.3"/><path d="M9 6.2 6 12.8M11 6.2 14 12.8"/>'), "Put the vertices in levels from the top"],
];

export class Editor {
  /**
   * @param onChange (scene) the content was edited
   * @param onDone   () the user finished with the keyboard
   */
  constructor(root, scene, { onChange, onDone }) {
    this.root = root;
    this.scene = scene;
    Object.assign(this, { onChange, onDone });
    this.tool = "move";
    this.isViewSettled = true;
    /** "mouse" while a change comes from the drawing: then the other vertices stay where they are. */
    this.lastSource = "text";
    /** Vertices of a graph that was stored before: they stay when others are added, so that only the new ones are a change. */
    this.settled = new Set(Object.keys(scene.places));
    this.marks = {};
    this.past = [];
    this.future = [];
    this.current = JSON.stringify(scene);
    this.keys = (event) => this.keydown(event);
    window.addEventListener("keydown", this.keys, true);
    this.build();
    this.read();
    this.draw();
  }

  dispose() {
    this.closeField(false);
    cancelAnimationFrame(this.pending);
    cancelAnimationFrame(this.moving);
    cancelAnimationFrame(this.springing);
    this.resize.disconnect();
    window.removeEventListener("keydown", this.keys, true);
    this.root.replaceChildren();
  }

  build() {
    const choice = (options, isOn, choose) => el("span", { class: "modes" }, ...options.map(([value, text, title = ""]) =>
      el("button", { title, "data-value": String(value), class: isOn(value) ? "on" : "", onclick: () => choose(value) }, text)));
    this.kinds = choice([[false, "Undirected"], [true, "Directed"]], (value) => value === this.scene.directed, (value) => {
      this.scene.directed = value;
      this.show(this.kinds, value);
      this.draw();
      this.changed();
    });
    this.tools = choice(TOOLS, (value) => value === this.tool, (value) => this.use(value));
    this.area = el("textarea", { spellcheck: false, value: this.scene.text, "aria-label": "Graph",
      placeholder: "from to weight\nfrom to\nvertex\n\nFor example:\n1 2 10\n2 3\nKyiv Lviv 540km\n7" });
    this.area.addEventListener("input", () => this.setText(this.area.value, { group: "text" }));
    this.status = el("div", { class: "status" });
    this.live = el("input", { type: "checkbox", checked: this.scene.live, onchange: () => {
      this.scene.live = this.live.checked;
      this.spring();
      this.changed();
    } });
    const arrange = el("div", { class: "arrange" }, ...LAYOUTS.map(([name, text, html, title]) =>
      el("button", { title, "data-layout": name, onclick: () => this.arrange(name) }, el("span", { html }), text)));
    this.canvas = el("canvas");
    const button = (text, title, onclick) => el("button", { title, onclick }, text);
    this.graphElement = el("div", { class: "graph" }, this.canvas, el("div", { class: "top" }, this.tools),
      el("div", { class: "tools" }, button("⌂", "Show everything", () => this.setView(null)),
        button("+", "Zoom in", () => this.zoom(1.3)), button("−", "Zoom out", () => this.zoom(1 / 1.3))));
    this.root.replaceChildren(el("div", { class: "editor" },
      el("div", { class: "side" }, el("div", { class: "bar" }, this.kinds), this.area, this.status,
        el("div", { class: "foot" }, "Arrange", arrange, el("label", { title: "The edges are springs all the time: pull a vertex and the others follow" }, this.live, " Live springs"))),
      this.graphElement));
    this.resize = new ResizeObserver(() => this.draw());
    this.resize.observe(this.graphElement);
    this.canvas.addEventListener("pointerdown", (event) => this.down(event));
    this.canvas.addEventListener("pointermove", (event) => this.move(event));
    this.canvas.addEventListener("pointerup", (event) => this.up(event));
    this.canvas.addEventListener("pointercancel", () => { this.drag = null; this.marks = {}; this.draw(); });
    this.canvas.addEventListener("pointerleave", () => { if (!this.drag) this.mark({}); });
    this.canvas.addEventListener("dblclick", (event) => this.doubleClick(event));
    this.canvas.addEventListener("wheel", (event) => {
      event.preventDefault();
      const delta = Math.max(-120, Math.min(120, event.deltaMode === 1 ? event.deltaY * 33 : event.deltaY));
      this.zoom(Math.exp(-delta * 0.002), event.offsetX, event.offsetY);
    }, { passive: false });
  }

  focus() {
    this.area.focus();
    this.area.setSelectionRange(this.area.value.length, this.area.value.length);
  }

  show(group, value) {
    for (const button of group.children) button.classList.toggle("on", button.dataset.value === String(value));
  }

  use(tool) {
    this.tool = tool;
    this.marks = {};
    this.show(this.tools, tool);
    this.canvas.dataset.tool = tool;
    this.draw();
  }

  // ---- changes -----------------------------------------------------------------------------------------

  /** Every change of the scene ends here. Typing is one step to undo until there is a pause; the view is no step. */
  changed({ step = true, group = null } = {}) {
    const now = JSON.stringify(this.scene);
    if (now === this.current) return;
    if (step) {
      if (group === null || group !== this.lastGroup || Date.now() - this.lastStep > 600) {
        this.past.push(this.current);
        if (this.past.length > 200) this.past.shift();
        this.future = [];
      }
      this.lastGroup = group;
      this.lastStep = Date.now();
    }
    this.current = now;
    this.onChange(this.scene);
  }

  travel(from, to) {
    if (from.length === 0) return;
    to.push(this.current);
    const { view } = this.scene;
    this.scene = { ...JSON.parse(from.pop()), view };
    this.current = JSON.stringify(this.scene);
    this.lastGroup = null;
    this.area.value = this.scene.text;
    this.show(this.kinds, this.scene.directed);
    this.live.checked = this.scene.live;
    this.lastSource = "mouse";  // the places are part of the step
    this.read(true);
    this.lastSource = "text";
    this.onChange(this.scene);
  }

  keydown(event) {
    const control = event.ctrlKey || event.metaKey;
    const key = event.key.toLowerCase();
    if (control && !event.altKey && (key === "z" || key === "y")) {
      if (this.field) return;
      event.preventDefault();
      event.stopImmediatePropagation();
      if (key === "y" || event.shiftKey) this.travel(this.future, this.past);
      else this.travel(this.past, this.future);
    }
    else if (event.key === "Enter" && (control || event.shiftKey)) {
      event.preventDefault();
      event.stopImmediatePropagation();
      this.closeField(true);
      this.onDone();
    }
  }

  /** The text was changed, by typing or with the mouse. places are for new vertices. */
  setText(text, { group = null, places = {} } = {}) {
    this.scene.text = text;
    if (this.area.value !== text) this.area.value = text;
    Object.assign(this.scene.places, places);
    this.scene.pinned = [...new Set([...this.scene.pinned, ...Object.keys(places)])];
    this.read(true);
    this.changed({ group });
  }

  /** Reads the text of the scene and gives every vertex a place. Places of vertices that are gone are kept: typing 12 goes by 1. */
  read(animated = false) {
    this.graph = parseGraph(this.scene.text);
    const known = placesOf(this.scene);
    const isComplete = this.graph.nodes.every((name) => known.has(name));
    const { nodes, edges, errors } = this.graph;
    this.status.textContent = errors.length ? `Line ${errors[0].line + 1}: ${errors[0].message}` : nodes.length ? `${nodes.length} ${nodes.length === 1 ? "vertex" : "vertices"}, ${edges.length} ${edges.length === 1 ? "edge" : "edges"}` : "";
    this.status.classList.toggle("wrong", errors.length > 0);
    const shape = JSON.stringify([[...nodes].sort(), edges.map(({ from, to }) => [from, to].sort().join(" ")).sort()]);
    // What the user has placed stays; the rest finds new places when vertices or edges have come or gone.
    const isNew = !isComplete || animated && this.shape !== undefined && shape !== this.shape && !this.scene.live && this.lastSource === "text";
    this.shape = shape;
    if (isNew) {
      const pinned = new Set([...this.scene.pinned, ...this.settled].filter((name) => known.has(name) && nodes.includes(name)));
      const present = new Map([...known].filter(([name]) => nodes.includes(name)));
      const places = springLayout(this.graph, present, pinned);
      for (const [name, place] of places) this.scene.places[name] = [place.x, place.y];
    }
    const target = placesOf(this.scene);
    this.goTo(target, animated);
    this.spring();
  }

  // ---- places ------------------------------------------------------------------------------------------

  /** Moves the vertices to their places, so that the eye can follow. */
  goTo(target, animated) {
    cancelAnimationFrame(this.moving);
    const from = this.places;
    if (!animated || !from) {
      this.places = target;
      this.draw();
      return;
    }
    const started = performance.now();
    const start = new Map([...target].map(([name, place]) => [name, from.get(name) ?? place]));
    const step = (now) => {
      const t = Math.min(1, Math.max(0, now - started) / MOVE_MS);
      const s = t * t * (3 - 2 * t);
      this.places = t === 1 ? target : new Map([...target].map(([name, b]) => {
        const a = start.get(name);
        return [name, { x: a.x + (b.x - a.x) * s, y: a.y + (b.y - a.y) * s }];
      }));
      this.draw();
      if (t < 1) this.moving = requestAnimationFrame(step);
    };
    step(started);
  }

  arrange(name) {
    if (this.graph.nodes.length === 0) return;
    const places = name === "circle" ? circleLayout(this.graph) : name === "tree" ? treeLayout(this.graph, this.scene.directed) : springLayout(this.graph);
    this.scene.places = storedPlaces(places);
    this.settled.clear();
    // A circle or a tree is what the user wants to see: later changes of the text leave it alone.
    this.scene.pinned = name === "springs" ? [] : [...this.graph.nodes];
    this.scene.live = this.live.checked = false;
    this.scene.view = null;
    cancelAnimationFrame(this.springing);
    this.springing = 0;
    this.goTo(places, true);
    this.changed();
  }

  /**
   * Runs the springs while they are on. Every change warms them up, and they cool down: vertices move less and less, and
   * after a few seconds not at all, whatever the forces are.
   */
  spring() {
    if (!this.scene.live) return;
    this.warmedAt = performance.now();
    if (this.springing) return;
    const step = (now) => {
      this.springing = 0;
      if (!this.scene.live) return;
      if (this.drag?.node !== undefined) this.warmedAt = now;
      const heat = Math.exp(-Math.max(0, now - this.warmedAt) / COOLING_MS);
      const fixed = new Set(this.drag?.node !== undefined ? [this.drag.node] : []);
      let speed = 0;
      if (heat > 0.01) for (let i = 0; i < 3; i++) speed = Math.max(speed, relax(this.graph, this.places, fixed, 12 * heat));
      this.draw();
      if (speed > 0.03 || !this.isViewSettled || this.drag?.node !== undefined) this.springing = requestAnimationFrame(step);
      else this.keepPlaces({ step: false });
    };
    cancelAnimationFrame(this.moving);
    this.springing = requestAnimationFrame(step);
  }

  keepPlaces(options) {
    Object.assign(this.scene.places, storedPlaces(rounded(this.places)));
    this.changed(options);
  }

  // ---- view --------------------------------------------------------------------------------------------

  /** {x, y, zoom}: the place in the middle, and pixels per unit. */
  currentView() {
    this.isViewSettled = true;
    if (this.scene.view) return this.scene.view;
    const { clientWidth: width, clientHeight: height } = this.graphElement;
    const visible = new Map([...this.places].filter(([name]) => this.graph.nodes.includes(name)));
    const bounds = boundsOf(this.graph, visible, this.scene.directed);
    if (!bounds || this.drag) return this.lastView ?? { x: 0, y: 0, zoom: 1 };  // it stays still while something is dragged
    const [left, top, right, bottom] = bounds;
    const zoom = Math.max(0.05, Math.min(1.25, (width - 2 * PADDING) / (right - left), (height - 2 * PADDING) / (bottom - top)));
    const view = { x: (left + right) / 2, y: (top + bottom) / 2, zoom };
    const { lastView } = this;
    if (!this.scene.live || !lastView) return view;
    // With live springs the view follows slowly, or everything would shake with the outermost vertex.
    const isNear = Math.hypot(view.x - lastView.x, view.y - lastView.y) * zoom < 0.5 && Math.abs(view.zoom / lastView.zoom - 1) < 0.002;
    this.isViewSettled = isNear;
    if (isNear) return lastView;
    const follow = (from, to) => from + (to - from) * 0.12;
    return { x: follow(lastView.x, view.x), y: follow(lastView.y, view.y), zoom: follow(lastView.zoom, view.zoom) };
  }

  setView(view) {
    this.scene.view = view;
    this.draw();
    this.changed({ step: false });
  }

  zoom(factor, px = this.graphElement.clientWidth / 2, py = this.graphElement.clientHeight / 2) {
    const view = this.currentView();
    const zoom = Math.max(0.05, Math.min(8, view.zoom * factor));
    const at = this.place(px, py);
    const scale = view.zoom / zoom;
    this.setView({ x: at.x + (view.x - at.x) * scale, y: at.y + (view.y - at.y) * scale, zoom });
  }

  /** The place in the graph under a pixel of the canvas. */
  place(px, py) {
    const { x, y, zoom } = this.lastView;
    return { x: x + (px - this.graphElement.clientWidth / 2) / zoom, y: y + (py - this.graphElement.clientHeight / 2) / zoom };
  }

  pixel({ x, y }) {
    const view = this.lastView;
    return [(x - view.x) * view.zoom + this.graphElement.clientWidth / 2, (y - view.y) * view.zoom + this.graphElement.clientHeight / 2];
  }

  draw() {
    if (this.pending) return;
    this.pending = requestAnimationFrame(() => {
      this.pending = 0;
      const { clientWidth: width, clientHeight: height } = this.graphElement;
      if (!width || !height || !this.places) return;
      const ratio = window.devicePixelRatio || 1;
      const { canvas } = this;
      if (canvas.width !== Math.round(width * ratio) || canvas.height !== Math.round(height * ratio)) {
        canvas.width = Math.round(width * ratio);
        canvas.height = Math.round(height * ratio);
      }
      this.lastView = this.currentView();
      const { x, y, zoom } = this.lastView;
      const ctx = canvas.getContext("2d", { willReadFrequently: true });  // the smoother edges without a graphics card
      ctx.setTransform(1, 0, 0, 1, 0, 0);
      ctx.fillStyle = "#fff";
      ctx.fillRect(0, 0, canvas.width, canvas.height);
      ctx.setTransform(ratio * zoom, 0, 0, ratio * zoom, ratio * (width / 2 - x * zoom), ratio * (height / 2 - y * zoom));
      drawGraph(ctx, this.graph, this.places, this.scene.directed, { ...this.marks, removing: this.tool === "delete" });
    });
  }

  // ---- mouse -------------------------------------------------------------------------------------------

  mark(marks) {
    if (marks.node === this.marks.node && marks.edge?.line === this.marks.edge?.line && !marks.draft && !this.marks.draft) return;
    this.marks = marks;
    this.draw();
  }

  /** What is at a place: {node} or {edge, label} or {}. */
  at({ x, y }) {
    const node = nodeAt(this.graph, this.places, x, y);
    if (node !== null) return { node };
    return edgeAt(this.graph, this.places, this.scene.directed, x, y, 8 / this.lastView.zoom) ?? {};
  }

  down(event) {
    if (event.button !== 0) return;
    this.closeField(true);
    this.canvas.setPointerCapture(event.pointerId);
    const start = this.place(event.offsetX, event.offsetY);
    const found = this.at(start);
    this.drag = { start, px: event.offsetX, py: event.offsetY, view: this.lastView, moved: false };
    if (this.tool === "delete") {
      this.drag.target = found;
      return;
    }
    if (this.tool === "draw") this.drag.from = found.node;
    else if (found.node !== undefined) {
      const { x, y } = this.places.get(found.node);
      this.drag.node = found.node;
      this.drag.offset = { x: x - start.x, y: y - start.y };
      cancelAnimationFrame(this.moving);
      this.spring();
    }
  }

  move(event) {
    const here = this.place(event.offsetX, event.offsetY);
    const { drag } = this;
    if (!drag) {
      const found = this.at(here);
      this.canvas.style.cursor = found.node !== undefined ? this.tool === "move" ? "grab" : this.tool === "draw" ? "crosshair" : "pointer" : found.edge ? "pointer" : "";
      this.mark({ node: found.node, edge: this.tool === "draw" ? undefined : found.edge });
      return;
    }
    if (Math.hypot(event.offsetX - drag.px, event.offsetY - drag.py) > 3) drag.moved = true;
    if (!drag.moved || this.tool === "delete") return;
    if (drag.node !== undefined) {
      this.canvas.style.cursor = "grabbing";
      this.places.set(drag.node, { x: here.x + drag.offset.x, y: here.y + drag.offset.y });
      this.draw();
    }
    else if (drag.from !== undefined) {
      const node = nodeAt(this.graph, this.places, here.x, here.y) ?? undefined;
      this.marks = { node: node ?? drag.from, draft: node === undefined || node === drag.from ? { from: drag.from, ...here } : { from: drag.from, ...this.places.get(node) } };
      this.draw();
    }
    else if (this.tool === "move") {
      const { view } = drag;
      this.setView({ ...view, x: view.x - (event.offsetX - drag.px) / view.zoom, y: view.y - (event.offsetY - drag.py) / view.zoom });
    }
  }

  up(event) {
    const { drag } = this;
    this.drag = null;
    if (!drag) return;
    const here = this.place(event.offsetX, event.offsetY);
    this.marks = {};
    this.lastSource = "mouse";
    if (this.tool === "delete") this.remove(drag.target, this.at(here));
    else if (this.tool === "draw") {
      const to = this.at(here).node;
      if (drag.from !== undefined) {
        if (to !== undefined && (drag.moved || to !== drag.from)) this.setText(addEdge(this.scene.text, drag.from, to));
        else if (to === undefined && drag.moved) {  // dropped on the background: a new vertex there
          const name = freeName(this.graph.nodes);
          this.setText(addEdge(this.scene.text, drag.from, name), { places: { [name]: [here.x, here.y] } });
        }
      }
      else if (!drag.moved) this.addNode(here);
    }
    else if (drag.node !== undefined && drag.moved) {
      if (!this.scene.live) this.scene.pinned = [...new Set([...this.scene.pinned, drag.node])];
      this.keepViewStill();
      this.keepPlaces();
      this.spring();
    }
    this.lastSource = "text";
    this.draw();
  }

  /** After something was dragged, everything does not jump to be in view again, unless it has left the view. */
  keepViewStill() {
    if (this.scene.view) return;
    const [left, top, right, bottom] = boundsOf(this.graph, this.places, this.scene.directed);
    const [[x0, y0], [x1, y1]] = [this.pixel({ x: left, y: top }), this.pixel({ x: right, y: bottom })];
    const { clientWidth: width, clientHeight: height } = this.graphElement;
    if (x0 >= 0 && y0 >= 0 && x1 <= width && y1 <= height) this.scene.view = this.lastView;
  }

  addNode(here) {
    const name = freeName(this.graph.nodes);
    if (!this.scene.view && this.graph.nodes.length) this.scene.view = this.lastView;
    this.setText(addLine(this.scene.text, name), { places: { [name]: [here.x, here.y] } });
    return name;
  }

  /** Only what was both pressed and released is deleted. */
  remove(pressed, released) {
    if (pressed.node !== undefined && pressed.node === released.node) this.setText(removeNode(this.scene.text, pressed.node));
    else if (pressed.edge && pressed.edge.line === released.edge?.line) this.setText(removeEdge(this.scene.text, pressed.edge));
  }

  doubleClick(event) {
    if (this.tool !== "move") return;
    const here = this.place(event.offsetX, event.offsetY);
    this.lastSource = "mouse";
    const found = this.at(here);
    const node = found.node ?? (found.edge ? undefined : this.addNode(here));
    this.lastSource = "text";
    if (node !== undefined) this.rename(node);
    else this.weigh(found);
  }

  // ---- the small field for a name or a weight ----------------------------------------------------------

  rename(name) {
    this.openField(this.places.get(name), name, (next) => {
      const text = renameNode(this.scene.text, name, next);
      if (text === null) return false;
      if (next === name) return true;
      const place = this.places.get(name);
      this.places.set(next, place);
      this.scene.places[next] = [place.x, place.y];
      this.scene.pinned = this.scene.pinned.map((other) => other === name ? next : other);
      this.setText(text);
      return true;
    });
  }

  weigh({ edge, label }) {
    this.openField(label, edge.weight ?? "", (weight) => {
      if (/\s/.test(weight)) return false;
      this.setText(setWeight(this.scene.text, edge, weight));
      return true;
    }, "weight");
  }

  /** accept gets what was typed, and returns false when it cannot be that. */
  openField(place, value, accept, placeholder = "") {
    this.closeField(true);
    const input = el("input", { class: "field", value, placeholder, spellcheck: false });
    input.accept = null;
    this.field = { input, accept };
    this.graphElement.append(input);
    const [x, y] = this.pixel(place);
    const fit = () => { input.style.width = `${Math.max(44, input.value.length * 9 + 22)}px`; };
    fit();
    Object.assign(input.style, { left: `${x}px`, top: `${y}px` });
    input.addEventListener("input", () => { input.classList.remove("wrong"); fit(); });
    input.addEventListener("keydown", (event) => {
      event.stopPropagation();
      if (event.key === "Enter" || event.key === "Tab") { event.preventDefault(); this.closeField(true); }
      else if (event.key === "Escape") this.closeField(false);
    });
    input.addEventListener("blur", () => this.closeField(true));
    input.focus();
    input.select();
  }

  closeField(accepted) {
    const { field } = this;
    if (!field) return;
    this.lastSource = "mouse";
    if (accepted && field.accept(field.input.value.trim()) === false) {
      field.input.classList.add("wrong");
      this.lastSource = "text";
      if (document.activeElement === field.input) return;  // there is still time to correct it
    }
    this.lastSource = "text";
    this.field = null;
    const hadFocus = document.activeElement === field.input;
    field.input.remove();
    if (hadFocus) this.area.focus({ preventScroll: true });  // keys would go nowhere otherwise
  }
}
