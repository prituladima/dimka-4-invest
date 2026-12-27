// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

// The page inside the IDE's browser. One page serves all Graph cells of a notebook, one at a time, or a .graph file.
//
// The IDE calls window.graph.*; the page answers with window.sendToIde(JSON):
//   {type: "ready"}                      the page has loaded
//   {type: "changed", id, scene, empty}  the graph was edited; scene is the text to store. For a file it is the
//                                        whole file, and empty is always false
//   {type: "picture", id, png}           Base64 PNG of the graph, null when it is empty
//   {type: "done", id}                   the user finished with the keyboard
//   {type: "broken", id, problem}        the text of the scene cannot be read, so nothing was opened
//   {type: "flushed", id}                after flush, which has sent the edit that was waiting
// Graphs of files have no picture.
import "./style.css";
import { Editor } from "./editor.js";
import { renderPicture } from "./picture.js";
import { isEmpty, parseFile, parseScene, storeFile, storeScene } from "./scene.js";

const SAVE_DELAY_MS = 250;

const send = (message) => window.sendToIde(JSON.stringify(message));
const root = document.getElementById("root");

/** The open scene: {id, asFile, editor, timer, saved}, or null. */
let open = null;

function save() {
  if (!open) return;
  clearTimeout(open.timer);
  const { id, asFile, editor: { scene } } = open;
  const text = asFile ? storeFile(scene) : storeScene(scene);
  if (text === open.saved) return;
  open.saved = text;
  send({ type: "changed", id, scene: text, empty: !asFile && isEmpty(scene) });
  if (!asFile) send({ type: "picture", id, png: renderPicture(scene) });
}

function close() {
  if (!open) return;
  open.editor.closeField(true);
  save();
  open.editor.dispose();
  open = null;
}

/** Colours are as in a light theme; style.css turns them into the IDE's. background is the IDE's, as #rrggbb. */
function setTheme({ dark, background }) {
  document.body.classList.toggle("dark", dark);
  document.documentElement.style.setProperty("--ide-background", background);
}

window.graph = {
  /** text is the scene of a cell, or with asFile that of a .graph file. */
  open(id, text, asFile = false) {
    close();
    let scene;
    try {
      scene = asFile ? parseFile(text) : parseScene(text);
    }
    catch (error) {
      send({ type: "broken", id, problem: String(error.message) });
      return;
    }
    const state = { id, asFile, editor: null, timer: 0, saved: asFile ? storeFile(scene) : storeScene(scene) };
    open = state;
    state.editor = new Editor(root, scene, {
      onChange() {
        clearTimeout(state.timer);
        state.timer = setTimeout(save, SAVE_DELAY_MS);
      },
      onDone: () => send({ type: "done", id }),
    });
    state.editor.focus();
  },
  close,
  /** Reports the last edit now, without waiting; then {type: "flushed", id}. */
  flush() {
    save();
    send({ type: "flushed", id: open?.id ?? null });
  },
  setTheme,
  picture(id, text) {
    try {
      send({ type: "picture", id, png: renderPicture(parseScene(text)) });
    }
    catch (error) {
      console.error("Cannot read the graph", error.message);
    }
  },
};

setTheme(window.ideTheme);
send({ type: "ready" });
