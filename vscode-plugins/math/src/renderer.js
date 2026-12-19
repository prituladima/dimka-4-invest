// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

// Runs in the page of a notebook, beside VS Code's renderer of Markdown cells: shows the pictures of our cells as they are
// meant, and opens the editor in the cell. The editor is the page of web/ in a frame, so that its styles, keys and focus
// are its own. What has to be stored goes to extension.js.
import { kind } from "./kind.js";
import { CSS } from "./style.js";

const PAGE = new URL("page/", import.meta.url).href;
const PICTURE_WAIT_MS = 5000;
/** Pixels of a picture for each one on the screen, the same as in web/src. */
const PICTURE_SCALE = 2;
const HINT = "Click to activate";

let context = null;
/** The cells of this kind that are shown, by the id of their element: {id, cellId, text, data}. cellId is the one in the notebook, if any. */
const cells = new Map();
/** The editors that are open, or still storing something. */
const editors = new Map();

const elementOf = (id) => document.getElementById(id);
const rootOf = (id) => elementOf(id)?.shadowRoot ?? null;

function theme() {
  const { classList } = document.body;
  const dark = classList.contains("vscode-dark") || classList.contains("vscode-high-contrast") && !classList.contains("vscode-high-contrast-light");
  const color = getComputedStyle(document.documentElement).getPropertyValue("--vscode-editor-background").trim();
  return { dark, background: /^#[\da-f]{6}$/i.test(color) ? color : dark ? "#1e1e1e" : "#ffffff" };
}

/**
 * The page of web/ in one piece: {html, fonts}. VS Code gives files to the page of a notebook, but not to a frame in it, so that
 * styles and scripts are written into the HTML here. Fonts are data, as a frame may not load those either.
 */
let page = null;
async function loadPage() {
  const load = async (path, as = "text", base = PAGE) => {
    const response = await fetch(new URL(path, base));
    if (!response.ok) throw new Error(`${path}: ${response.status}`);
    return response[as]();
  };
  let html = await load("index.html");
  const fonts = [];
  for (const [link, path] of [...html.matchAll(/<link rel="stylesheet" href="([^"]+)">/g)]) {
    let css = await load(path);
    for (const [rule, body] of [...css.matchAll(/@font-face\s*\{([^}]*)\}/g)]) {
      const value = (name) => new RegExp(`(?:^|[;\\s])${name}\\s*:\\s*([^;]+)`).exec(body)?.[1].trim().replace(/^["']|["']$/g, "");
      const url = /url\(["']?([^"')]+)/.exec(value("src"))?.[1];
      if (!url) continue;
      const descriptors = Object.fromEntries([["style", "font-style"], ["weight", "font-weight"], ["display", "font-display"], ["unicodeRange", "unicode-range"]].map(([key, name]) => [key, value(name)]).filter(([, text]) => text));
      fonts.push(load(url, "arrayBuffer", new URL(path, PAGE)).then((data) => ({ family: value("font-family"), data, descriptors })));
      css = css.replace(rule, "");
    }
    html = html.replace(link, () => `<style>${css}</style>`);
  }
  for (const [script, path] of [...html.matchAll(/<script(?: type="module")? src="([^"]+)"><\/script>/g)]) {
    const code = (await load(path)).replace(/<\/(script)/gi, "<\\/$1").replace(/<!--/g, "<\\!--");
    html = html.replace(script, () => `<script>${code}</script>`);
  }
  return { html: html.replace("<head>", () => `<head><base href="${PAGE}">`), fonts: await Promise.all(fonts) };
}

const el = (tag, className, text = "") => Object.assign(document.createElement(tag), { className, textContent: text });

// ---- cells that are not open ---------------------------------------------------------------------------

/** VS Code has rendered a Markdown cell, with these attachments. */
function rendered(item) {
  const { id } = item;
  const root = rootOf(id);
  const preview = root?.getElementById("preview");
  if (!preview) return;
  const text = item.text();
  const isOurs = kind.text.isScene(text);
  preview.classList.toggle(kind.className, isOurs);
  if (!isOurs) {
    cells.delete(id);
    editors.get(id)?.dispose();
    return;
  }
  cells.set(id, { id, cellId: item.metadata?.id ?? null, text, data: item.metadata?.attachments?.[kind.attachment] ?? {} });
  if (!root.querySelector(`style.${kind.className}`)) {
    root.append(Object.assign(el("style", kind.className), { textContent: CSS }));
    root.addEventListener("click", (event) => pressed(id, event));
  }
  preview.classList.toggle("own-colors", !!kind.text.hasImages?.(text));
  for (const image of preview.querySelectorAll("img")) if (image.alt === kind.pictureName) showPicture(id, image);
  const caption = [...preview.querySelectorAll("sub")].find((sub) => sub.querySelector(`a[href^="${kind.home}"]`));
  const hint = el("div", "scene-hint", HINT);
  if (caption) caption.replaceWith(hint);
  else preview.append(hint);
}

function showPicture(id, image) {
  const { data, text } = cells.get(id);
  const gif = data["image/gif"];
  const scale = gif ? kind.animationScale(gif) : kind.text.pictureScale?.(text) ?? PICTURE_SCALE;
  const other = theme().dark ? kind.darkPictureIn?.(data) : null;
  const fit = () => { if (image.naturalWidth) image.style.width = `${image.naturalWidth / scale}px`; };
  image.addEventListener("load", fit);
  if (other) image.src = other;
  fit();
}

function pressed(id, event) {
  if (event.button !== 0 || event.shiftKey || event.ctrlKey || event.metaKey || event.altKey || !cells.has(id)) return;
  const { target } = event;
  if (target.classList.contains("scene-hint") || target.tagName === "IMG" && target.alt === kind.pictureName) open(id);
}

// ---- the editor ----------------------------------------------------------------------------------------

/** The page in a cell, from opening it until its last picture is stored. */
class Editor {
  constructor(id) {
    this.id = id;
    this.text = cells.get(id).text;
    this.scene = null;
    this.frame = null;
    this.isClosing = false;
    this.isDisposed = false;
    /** due: the stored picture is not the last one; hasMore: there is one, and an animation will follow; heard: something has come from the page. */
    this.picture = { due: false, hasMore: false, heard: null };
  }

  send(message) { context.postMessage({ ...message, id: this.id }); }

  get page() { return this.frame?.contentWindow?.[kind.global]; }

  async start(options) {
    this.scene = await kind.text.sceneIn(this.text);
    const root = rootOf(this.id);
    if (this.scene === null || !root || this.isDisposed) return this.dispose();
    this.node = el("div", `scene-editor ${kind.className}`);
    const bar = el("div", "scene-bar");
    this.label = el("span", "", kind.label);
    const done = Object.assign(el("button", "", "✓ Done"), { title: "Finish editing; selecting another cell does the same" });
    done.addEventListener("click", () => this.finish());
    bar.append(this.label, done);
    this.frame = Object.assign(document.createElement("iframe"), { title: kind.label });
    this.frame.style.height = this.frameHeight(this.scene ? null : kind.emptyHeight ?? null);
    page ??= loadPage();
    const { html, fonts } = await page;
    if (this.isDisposed) return;
    this.frame.notebookHost = { theme: theme(), options, fonts, receive: (message) => this.receive(JSON.parse(message)) };
    this.frame.srcdoc = html;
    this.node.append(bar, this.frame);
    root.getElementById("preview").style.display = "none";
    root.append(this.node);
  }

  frameHeight(height) { return `${height || kind.height}px`; }

  receive(message) {
    if (this.isDisposed) return;
    switch (message.type) {
      case "ready":
        this.frame.contentWindow.addEventListener("keydown", (event) => this.keyDown(event), true);
        this.openScene();
        break;
      case "changed":
        this.picture.due = true;
        this.picture.hasMore = false;
        this.scene = message.empty ? "" : message.scene;
        this.send({ type: "changed", scene: this.scene, markdown: message.markdown ?? null });
        break;
      case "picture": {
        const { png, light = png } = message;
        if (light) this.send({ type: "picture", base64: light });
        this.picture.due = this.picture.hasMore = !!message.more;
        break;
      }
      case "progress":  // after the page was closed; without a text it has nothing more to do
        if (message.text) this.label.textContent = message.text;
        else this.picture.due = false;
        break;
      case "height":
        this.frame.style.height = this.frameHeight(message.height);
        break;
      case "done":
        this.finish();
        break;
      case "broken":  // such as with the marks of a merge conflict: to be corrected as text
        this.send({ type: "showText" });
        this.finish();
        break;
      case "copy":
        this.send({ type: "copy", text: message.text });
        break;
      case "option":
        this.send({ type: "option", name: message.name, value: message.value });
        break;
      case "chooseFile":
        this.send({ type: "chooseFile", images: message.images });
        break;
    }
    this.picture.heard?.();
  }

  openScene() {
    this.frame.contentWindow.focus();
    this.page.open("cell", this.scene, theme().dark);
    const { text, data } = cells.get(this.id) ?? {};
    if (!this.scene || !text?.includes(kind.picture)) return;
    if (Object.keys(data).length && !kind.isOutdated?.(data, this.scene)) return;
    this.picture.due = true;
    this.page.picture("cell", this.scene);
  }

  /** The shortcuts that are for VS Code although the page has the focus. */
  keyDown(event) {
    const control = event.ctrlKey || event.metaKey;
    const key = event.key.toLowerCase();
    if (control && !event.altKey && !event.shiftKey && key === "s") {
      event.preventDefault();
      event.stopPropagation();
      setTimeout(() => this.send({ type: "save" }), 700);  // after the page has told its last changes
    }
    else if (/^f\d+$/.test(key) || control && (event.shiftKey && "pefgmx".includes(key) || !event.shiftKey && "pwbj`,".includes(key))) {
      event.preventDefault();
      event.stopPropagation();
      const { code, keyCode, shiftKey, altKey, ctrlKey, metaKey } = event;
      const copy = new KeyboardEvent("keydown", { key: event.key, code, shiftKey, altKey, ctrlKey, metaKey, bubbles: true });
      Object.defineProperty(copy, "keyCode", { value: keyCode });
      window.dispatchEvent(copy);
    }
  }

  async sourceChanged(text) {
    const scene = await kind.text.sceneIn(text);
    if (this.isDisposed || scene === this.scene) return;
    if (scene === null || this.isClosing) return this.dispose();
    this.scene = scene;
    this.page?.open("cell", scene, theme().dark);
  }

  setTheme() {
    if (this.page?.setTheme) this.page.setTheme(theme());
    else this.page?.setDark?.(theme().dark);
  }

  /** Waits for messages until is() holds; not for a page that says nothing any more. */
  async waitUntil(is) {
    while (!this.isDisposed && !is()) {
      let timer;
      const isLate = await Promise.race([
        new Promise((resolve) => { this.picture.heard = () => resolve(false); }),
        new Promise((resolve) => { timer = setTimeout(() => resolve(true), PICTURE_WAIT_MS); }),
      ]);
      clearTimeout(timer);
      if (isLate) return;
    }
  }

  /** Puts the picture in the place of the page. An animation is still made after that. */
  async finish() {
    if (this.isClosing || !this.frame) return;
    this.isClosing = true;
    const root = rootOf(this.id);
    if (root?.activeElement && this.node.contains(root.activeElement)) this.send({ type: "focusNotebook" });  // the frame had the keyboard
    this.node.classList.add("closing");
    this.page?.close();
    await this.waitUntil(() => !this.picture.due || this.picture.hasMore);
    if (this.isDisposed) return;
    const preview = root?.getElementById("preview");
    if (preview) preview.style.display = "";
    if (this.picture.due && this.picture.hasMore) {
      this.node.classList.add("saving");
      await this.waitUntil(() => !this.picture.due);
    }
    this.dispose();
  }

  dispose() {
    if (this.isDisposed) return;
    this.isDisposed = true;
    if (editors.get(this.id) === this) editors.delete(this.id);
    const preview = rootOf(this.id)?.getElementById("preview");
    if (preview && !editors.has(this.id)) preview.style.display = "";
    this.node?.remove();
    this.picture.heard?.();
    this.send({ type: "closed" });
  }
}

function open(id) {
  const before = editors.get(id);
  if (before && !before.isClosing) return;
  before?.dispose();
  for (const editor of editors.values()) editor.finish();
  const editor = new Editor(id);
  editors.set(id, editor);
  editor.send({ type: "open", text: editor.text, cellId: cells.get(id).cellId });
}

/** A cell that extension.js knows: by its id, or as the nth with this text. VS Code renders it a moment later when it is new. */
async function openCell({ text, cellId, nth }) {
  const top = ({ id }) => elementOf(id).getBoundingClientRect().top;
  for (let i = 0; i < 40; i++) {
    const shown = [...cells.values()].filter(({ id }) => elementOf(id));
    const cell = shown.find((cell) => cellId && cell.cellId === cellId) ?? shown.filter((cell) => cell.text === text).sort((a, b) => top(a) - top(b))[nth];
    if (cell) return open(cell.id);
    await new Promise((resolve) => setTimeout(resolve, 50));
  }
}

export async function activate(ctx) {
  const markdown = await ctx.getRenderer("vscode.markdown-it-renderer");
  if (!markdown) throw new Error("There is no renderer for Markdown cells");
  context = ctx;
  markdown.extendMarkdownIt((md) => {
    const { render } = md;
    md.render = function (text, env) {
      const html = render.call(this, text, env);
      if (env?.outputItem) queueMicrotask(() => rendered(env.outputItem));  // after it is in the cell
      return html;
    };
  });
  ctx.onDidReceiveMessage?.((message) => {
    const editor = editors.get(message.id);
    switch (message.type) {
      case "opened":
        editor?.start(message.options).catch((error) => {
          console.error(`${kind.label}: cannot open the editor`, error);
          page = null;
          editor.dispose();
        });
        break;
      case "openCell":
        openCell(message);
        break;
      case "finish":
        editor?.finish();
        break;
      case "source":
        editor?.sourceChanged(message.text);
        break;
      case "fileChosen":
        editor?.page?.fileChosen(message.file);
        break;
    }
  });
  // A double-click would show the text of the cell.
  window.addEventListener("dblclick", (event) => {
    const element = event.composedPath().find((part) => part instanceof HTMLElement && cells.has(part.id));
    if (!element) return;
    event.stopImmediatePropagation();
    open(element.id);
  }, true);
  new MutationObserver(() => {
    for (const editor of editors.values()) editor.setTheme();
    for (const { id } of cells.values()) for (const image of rootOf(id)?.querySelectorAll("#preview img") ?? []) if (image.alt === kind.pictureName) showPicture(id, image);
  }).observe(document.body, { attributes: true, attributeFilter: ["class"] });
}
