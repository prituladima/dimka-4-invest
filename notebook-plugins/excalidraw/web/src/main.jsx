// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

// The page inside the IDE's browser. One page serves all drawings of a notebook, one at a time, or an .excalidraw file.
//
// The IDE calls window.drawing.*; the page answers with window.sendToIde(JSON):
//   {type: "ready"}                          the page has loaded
//   {type: "changed", id, scene, empty}      the drawing was edited; scene is the text to store. For a file it is the
//                                            whole file, as excalidraw.com saves it, and empty is always false
//   {type: "picture", id, light, dark}       the drawing as a PNG or JPEG in Base64, null when it is empty; dark is the
//                                            same for a dark theme, only for drawings with images
//   {type: "broken", id, problem}            the text of the drawing cannot be read, so nothing was opened
//   {type: "chooseFile", id, images}         a file is to be chosen, an image or any; the IDE answers with fileChosen
//   {type: "flushed", id}                    after flush, which has sent the edits that were waiting
// Drawings of files have no picture: the file is what other programs read.
import { useState } from "react";
import { flushSync } from "react-dom";
import { createRoot } from "react-dom/client";
import { Excalidraw, MainMenu, exportToCanvas, getCommonBounds, hashElementsVersion, restore, serializeAsJSON } from "@excalidraw/excalidraw";
import "@excalidraw/excalidraw/index.css";
import { readScene, writeScene } from "./format.js";
import { MathTool } from "./math.jsx";

const SAVE_DELAY_MS = 250;
/** Pixels per drawing unit in pictures, so that they stay sharp on HiDPI screens. Same as Picture.SCALE in the IDE. */
const PICTURE_SCALE = 2;
const MAX_PICTURE_SIDE = 8192;
const PICTURE_PADDING = 10;
/** Pictures with images in them are larger files: fewer pixels are enough. */
const MAX_PIXELS_WITH_IMAGES = 4_000_000;
/** Images larger than this are stored as WebP if that is smaller: they are part of the notebook. */
const SMALL_IMAGE_BYTES = 100_000;
/** Excalidraw state that belongs to the drawing. Where it is looked at from is stored too, see viewOf. */
const STORED_STATE = ["viewBackgroundColor", "gridSize", "gridStep", "gridModeEnabled"];

const send = (message) => window.sendToIde(JSON.stringify(message));

const parse = (scene) => restore(scene ? readScene(scene) : null, null, null);

const imagesIn = (elements) => elements.filter((element) => element.type === "image" && element.fileId && !element.isDeleted);

/** The images of all drawings as they are stored: file id -> {id, mimeType, dataURL, created}. */
const storedFiles = new Map();

/** Makes a large image smaller. Excalidraw has already limited it to 1440 pixels. */
async function compact(file) {
  if (file.dataURL.length < SMALL_IMAGE_BYTES * 4 / 3 || ["image/svg+xml", "image/gif", "image/webp"].includes(file.mimeType)) return file;
  const image = new Image();
  image.src = file.dataURL;
  await image.decode();
  const canvas = document.createElement("canvas");
  canvas.width = image.naturalWidth;
  canvas.height = image.naturalHeight;
  canvas.getContext("2d").drawImage(image, 0, 0);
  const dataURL = canvas.toDataURL("image/webp", 0.88);
  return dataURL.startsWith("data:image/webp") && dataURL.length < file.dataURL.length ? { ...file, mimeType: "image/webp", dataURL } : file;
}

/** Starts to prepare new images for being stored; saves again when one is ready. */
function prepareFiles(files) {
  for (const { id, mimeType, dataURL, created } of Object.values(files)) {
    if (storedFiles.has(id)) continue;
    const file = { id, mimeType, dataURL, created };
    storedFiles.set(id, file);
    compact(file).then((smaller) => {
      if (smaller === file) return;
      storedFiles.set(id, smaller);
      if (open?.elements) save();
      // The drawing may have been closed meanwhile: what was stored of it last has the large image.
      if (last && last.id !== open?.id && imagesIn(last.elements).some((element) => element.fileId === id)) store(last);
    }, (error) => console.error("Cannot make an image smaller", error));
  }
}

/** Images whose colours must stay in a dark theme. Excalidraw turns those of SVGs around like everything else: formulas are SVGs. */
const photosIn = (elements) => imagesIn(elements).filter(({ fileId }) => storedFiles.get(fileId)?.mimeType !== "image/svg+xml");

const filesOf = (elements) => Object.fromEntries(imagesIn(elements).map(({ fileId }) => [fileId, storedFiles.get(fileId)]).filter(([, file]) => file));

/** The part of the plane that is shown, and how large. */
const viewOf = ({ scrollX, scrollY, zoom }) => ({ scrollX: Math.round(scrollX), scrollY: Math.round(scrollY), zoom: { value: Number(zoom.value.toFixed(3)) } });
/** Files do not keep where they are looked at from, as excalidraw.com does not: scrolling does not change them. */
const viewKey = (appState) => open?.asFile ? "" : JSON.stringify(viewOf(appState));

/** Identifies the content, to tell edits from mere selecting, scrolling and hovering. */
const fingerprint = (elements, appState) =>
  [hashElementsVersion(elements), ...STORED_STATE.map((key) => appState[key]), ...Object.values(filesOf(elements)).map((file) => file.dataURL.length)].join("|");

/** Pixels per drawing unit in the picture of a drawing. */
function pictureScale(elements) {
  if (elements.length === 0) return PICTURE_SCALE;
  const [x0, y0, x1, y1] = getCommonBounds(elements);
  const [width, height] = [x1 - x0 + 2 * PICTURE_PADDING, y1 - y0 + 2 * PICTURE_PADDING];
  const limit = photosIn(elements).length ? Math.sqrt(MAX_PIXELS_WITH_IMAGES / (width * height)) : Infinity;
  return Number(Math.min(PICTURE_SCALE, MAX_PICTURE_SIDE / Math.max(width, height), limit).toPrecision(6));
}

async function drawPicture(elements, appState, dark) {
  const files = filesOf(elements);
  const scale = pictureScale(elements);
  const canvas = await exportToCanvas({
    elements,
    files,
    appState: { viewBackgroundColor: appState.viewBackgroundColor, exportBackground: true, exportWithDarkMode: dark },
    exportPadding: PICTURE_PADDING,
    getDimensions: (width, height) => ({ width: width * scale, height: height * scale, scale }),
  });
  const png = canvas.toDataURL("image/png").split(",")[1];
  if (photosIn(elements).length === 0) return png;
  const jpeg = canvas.toDataURL("image/jpeg", 0.92).split(",")[1];
  return jpeg.length < 0.7 * png.length ? jpeg : png;
}

/** The last picture: {key: fingerprint of what is on it, light, dark}. Scrolling does not change it. */
let lastPicture = null;

async function sendPicture(id, elements, appState) {
  const key = `${id} ${fingerprint(elements, appState)}`;
  if (lastPicture?.key === key) {
    send({ type: "picture", id, light: lastPicture.light, dark: lastPicture.dark });
    return;
  }
  const light = elements.length ? await drawPicture(elements, appState, false) : null;
  const dark = photosIn(elements).length ? await drawPicture(elements, appState, true) : null;
  lastPicture = { key, light, dark };
  send({ type: "picture", id, light, dark });
}

/**
 * The open drawing, or null: {id, asFile, elements, appState, timer}, and what the IDE has of it: content, a fingerprint, and view.
 * touched is true once the user has done something: what Excalidraw scrolls by itself before is not to be stored.
 */
let open = null;
for (const type of ["pointerdown", "wheel", "keydown"]) window.addEventListener(type, () => { if (open) open.touched = true; }, { capture: true, passive: true });
/** What was stored last: {id, asFile, elements, appState}. */
let last = null;

function save() {
  if (!open) return;
  clearTimeout(open.timer);
  const { id, asFile, elements, appState } = open;
  if (!elements) return;
  const [content, view] = [fingerprint(elements, appState), viewKey(appState)];
  if (content === open.content && view === open.view) return;
  open.content = content;
  open.view = view;
  last = { id, asFile, elements, appState };
  store(last);
}

function store({ id, asFile, elements, appState }) {
  const visible = elements.filter((element) => !element.isDeleted);
  if (asFile) {
    send({ type: "changed", id, scene: serializeAsJSON(visible, appState, filesOf(visible), "local"), empty: false });
    return;
  }
  const scale = pictureScale(visible);
  const scene = writeScene({
    type: "excalidraw",
    version: 2,
    source: "https://excalidraw.com",
    ...(scale === PICTURE_SCALE ? {} : { pictureScale: scale }),  // for the IDE, see DrawingText.pictureScale
    elements: visible,
    appState: { ...Object.fromEntries(STORED_STATE.map((key) => [key, appState[key]])), ...viewOf(appState) },
    files: filesOf(visible),
  });
  send({ type: "changed", id, scene, empty: visible.length === 0 });
  sendPicture(id, visible, appState).catch((error) => console.error("Cannot render the drawing", error));
}

function onChange(elements, appState, files) {
  if (!open) return;
  prepareFiles(files);
  // Excalidraw reports the loaded drawing first; that is what the IDE already has.
  open.content ??= fingerprint(elements, appState);
  if (!open.touched) open.view = viewKey(appState);
  open.elements = elements;
  open.appState = appState;
  clearTimeout(open.timer);
  open.timer = setTimeout(save, SAVE_DELAY_MS);
}

/** The scene as Excalidraw takes it; its images are known to be stored already. view is null in drawings of older versions. */
function load(scene) {
  const { elements, appState, files } = parse(scene);
  const { scrollX, scrollY, zoom } = (scene ? readScene(scene).appState : null) ?? {};
  const view = [scrollX, scrollY, zoom?.value].every(Number.isFinite) ? { scrollX, scrollY, zoom } : null;
  for (const file of Object.values(files ?? {})) storedFiles.set(file.id, file);
  return { elements, appState, files: files ?? {}, view };
}

/** Files that were dropped on the canvas in the IDE, [{name, type, data}, ...] with data in Base64; as if dropped here. */
async function insertFiles(files, x, y) {
  const canvas = document.querySelector(".excalidraw canvas.interactive");
  let step = 0;
  for (const file of files) {
    const dataTransfer = new DataTransfer();
    dataTransfer.items.add(toFile(file));
    canvas?.dispatchEvent(new DragEvent("drop", { bubbles: true, cancelable: true, dataTransfer, clientX: x + step, clientY: y + step }));
    step += 30;
    await new Promise((resolve) => setTimeout(resolve, 150));
  }
}

/** The file field that waits for the user to choose a file in the IDE. */
let fileField = null;

// The IDE's browser shows no dialog for choosing files.
const clickElement = HTMLElement.prototype.click;
HTMLInputElement.prototype.click = function () {
  if (this.type !== "file" || !open) return clickElement.call(this);
  fileField = this;
  send({ type: "chooseFile", id: open.id, images: this.accept.includes("image") });
};

/** {name, type, data} with data in Base64, or null when the user has chosen nothing. */
function fileChosen(file) {
  const field = fileField;
  fileField = null;
  if (!field) return;
  if (!file) {
    field.dispatchEvent(new Event("cancel"));
    return;
  }
  const transfer = new DataTransfer();
  transfer.items.add(toFile(file));
  field.files = transfer.files;
  field.dispatchEvent(new Event("change", { bubbles: true }));
}

const toFile = ({ name, type, data }) => new File([Uint8Array.from(atob(data), (c) => c.charCodeAt(0))], name, { type });

/** The window may be smaller than where the drawing was looked at last: shows the drawing if nothing of it is in view. */
function showSomething(api) {
  setTimeout(() => {
    const elements = api.getSceneElements();
    if (elements.length === 0 || open?.touched) return;
    const { scrollX, scrollY, zoom, width, height } = api.getAppState();
    const [x0, y0, x1, y1] = getCommonBounds(elements);
    const isIn = (from, to, scroll, size) => (to + scroll) * zoom.value > 0 && (from + scroll) * zoom.value < size;
    if (!isIn(x0, x1, scrollX, width) || !isIn(y0, y1, scrollY, height)) api.scrollToContent(elements, { fitToViewport: false });
  }, 300);
}

function App() {
  const [shown, setShown] = useState(null);
  const [tools, setTools] = useState(null);  // of the drawing that is shown: {key, api}
  const [container, setContainer] = useState(null);

  window.drawing = {
    /** scene is the text of a cell, or with asFile that of an .excalidraw file. */
    open(id, scene, dark, asFile = false) {
      save();
      open = null;
      if (asFile && !scene.trim()) scene = "";  // a new file
      let loaded;
      try {
        loaded = load(scene);
      }
      catch (error) {
        flushSync(() => setShown(null));
        send({ type: "broken", id, problem: String(error.message) });
        return;
      }
      const { elements, appState, files, view } = loaded;
      open = { id, asFile, content: null, view: null, touched: false, elements: null, appState: null, timer: 0 };
      const state = Object.fromEntries(STORED_STATE.map((key) => [key, appState[key]]));
      // A new key makes a new Excalidraw, with its own undo history.
      setShown((previous) => ({
        key: (previous?.key ?? 0) + 1,
        initialData: { elements, appState: { ...state, ...view }, files, scrollToContent: !view },
        dark,
      }));
    },
    close() {
      save();
      open = null;
      flushSync(() => setShown(null));
    },
    /** Reports the last edits now, without waiting; then {type: "flushed", id}. */
    flush() {
      const id = open?.id;
      save();
      send({ type: "flushed", id });
    },
    insertFiles,
    fileChosen,
    setDark(dark) {
      setShown((previous) => previous && { ...previous, dark });
    },
    picture(id, scene) {
      new Promise((resolve) => resolve(load(scene))).then(({ elements, appState }) => sendPicture(id, elements, appState))
        .catch((error) => console.error("Cannot render the drawing", error));
    },
  };

  if (!shown) return null;
  return (
    <div className={shown.dark ? "drawing dark-drawing" : "drawing"} ref={setContainer}>
    <Excalidraw
      key={shown.key}
      initialData={shown.initialData}
      theme={shown.dark ? "dark" : "light"}
      onChange={onChange}
      autoFocus
      excalidrawAPI={(api) => {
        setTools({ key: shown.key, api });
        showSomething(api);
      }}
      UIOptions={{
        canvasActions: { loadScene: false, saveToActiveFile: false, export: false, saveAsImage: false, toggleTheme: false },
      }}
    >
      <MainMenu>
        <MainMenu.DefaultItems.ClearCanvas />
        <MainMenu.DefaultItems.Help />
        <MainMenu.Separator />
        <MainMenu.DefaultItems.ChangeCanvasBackground />
      </MainMenu>
    </Excalidraw>
    {container && tools?.key === shown.key && <MathTool key={shown.key} api={tools.api} container={container} />}
    </div>
  );
}

flushSync(() => createRoot(document.getElementById("root")).render(<App />));
send({ type: "ready" });
