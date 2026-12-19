// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

// The button M beside the one for text: writes formulas into a drawing without TeX. A formula is an image for Excalidraw, so
// it can be moved, resized, turned and shown everywhere; its LaTeX is kept with it, in customData, for editing it again.
import { useCallback, useEffect, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { CaptureUpdateAction, convertToExcalidrawElements } from "@excalidraw/excalidraw";
import { correctKeys } from "./keys.js";
import "./math.css";

const COLORS = ["#1e1e1e", "#e03131", "#2f9e44", "#1971c2", "#f08c00"];
const isFormula = (element) => element.type === "image" && !element.isDeleted && !element.locked && typeof element.customData?.latex === "string";
const isField = (target) => target instanceof Element && !!target.closest("math-field");
const isTyping = (target) => target instanceof Element && !!target.closest("input, textarea, math-field, [contenteditable=true]");
const isCanvas = (target) => target instanceof Element && target.matches("canvas.interactive");

// The IDE's browser names keys wrong on Linux, and MathLive goes by these names. Excalidraw does without this.
correctKeys((event) => isField(event.target));

let formula = null;
/** The large part: loaded when it is needed. */
const loadFormula = () => formula ??= import("./formula-tools.js");

/** The formula at a place of the drawing, the topmost one. */
const formulaAt = (api, x, y) => api.getSceneElements().findLast((e) => isFormula(e) && x >= e.x && x <= e.x + e.width && y >= e.y && y <= e.y + e.height);

const placeOf = (api, event) => {
  const { scrollX, scrollY, zoom, offsetLeft, offsetTop } = api.getAppState();
  return [(event.clientX - offsetLeft) / zoom.value - scrollX, (event.clientY - offsetTop) / zoom.value - scrollY];
};

/** Puts a formula into the drawing in the place of an old one, or as a new one at x, y, the middle of its left side. */
function store(tools, api, { element, x, y }, latex, color) {
  const elements = api.getSceneElementsIncludingDeleted();
  const replace = (changes) => elements.map((e) => e.id === element.id ? { ...e, ...changes, version: e.version + 1, versionNonce: Math.floor(Math.random() * 2 ** 31), updated: Date.now() } : e);
  if (!latex) {
    if (element) api.updateScene({ elements: replace({ isDeleted: true }), captureUpdate: CaptureUpdateAction.IMMEDIATELY });
    return;
  }
  if (element && element.customData.latex === latex && element.customData.color === color) return;
  const { svg, width, height } = tools.drawFormula(latex, color);
  const fileId = tools.fileIdOf(svg);
  const customData = { latex, color };
  if (element) {  // as large as it was made, with its middle where it was
    const before = tools.drawFormula(element.customData.latex, color);
    const scale = element.height / before.height;
    const size = { width: width * scale, height: height * scale };
    api.updateScene({
      elements: replace({ fileId, customData: { ...element.customData, ...customData }, ...size, y: element.y + (element.height - size.height) / 2, crop: null, status: "saved" }),
      captureUpdate: CaptureUpdateAction.IMMEDIATELY,
    });
  }
  else {
    const [created] = convertToExcalidrawElements([{ type: "image", x, y: y - height / 2, width, height, fileId, customData, status: "saved" }]);
    api.updateScene({ elements: [...elements, created], appState: { selectedElementIds: { [created.id]: true } }, captureUpdate: CaptureUpdateAction.IMMEDIATELY });
  }
  api.addFiles([{ id: fileId, mimeType: "image/svg+xml", dataURL: tools.toDataUrl(svg), created: Date.now() }]);
}

/** The field over the place of the formula. */
function FormulaEditor({ api, target, onClose }) {
  const box = useRef(null);
  const field = useRef(null);
  const [tools, setTools] = useState(null);
  const [color, setColor] = useState(target.color);
  const [view, setView] = useState(() => api.getAppState());
  const latest = useRef(color);
  latest.current = color;

  useEffect(() => {
    loadFormula().then(setTools, (error) => console.error("Cannot load the formula editor", error));
    return api.onScrollChange(() => setView(api.getAppState()));
  }, [api]);

  useEffect(() => {
    if (!tools) return undefined;
    const math = tools.newField();
    math.value = target.element?.customData.latex ?? "";
    let isOver = false;
    const finish = () => {
      if (isOver) return;
      isOver = true;
      store(tools, api, target, tools.cleanLatex(math.value), latest.current);
      onClose();
    };
    field.current = { math, finish };
    const key = (event) => {
      if (event.key === "Enter" || event.key === "Escape") {
        event.preventDefault();
        event.stopPropagation();
        finish();
      }
      else if (typeKey(math, event)) {
        event.preventDefault();
        event.stopPropagation();
      }
    };
    const { typeKey } = tools;
    math.addEventListener("keydown", key, true);
    math.addEventListener("input", () => tools.correctTyping(math));
    box.current.querySelector(".formula-field").append(math);
    math.focus();
    if (target.typed) math.executeCommand(["typedText", target.typed, { simulateKeystroke: true }]);
    else math.executeCommand("moveToMathfieldEnd");
    // Excalidraw listens to the page, and would take the keys for its own shortcuts.
    const element = box.current;
    const own = (event) => event.stopPropagation();
    const types = ["keydown", "keyup", "keypress", "copy", "cut", "paste", "wheel", "pointerdown", "dblclick"];
    for (const type of types) element.addEventListener(type, own);
    const outside = (event) => { if (!element.contains(event.target) && !event.target.closest?.(".ML__popover, .ui-menu-container")) finish(); };
    window.addEventListener("pointerdown", outside, true);
    field.current.close = () => window.removeEventListener("pointerdown", outside, true);
    return () => {
      field.current.close();
      finish();
    };
  }, [tools]);

  const { element } = target;
  const { zoom, scrollX, scrollY } = view;
  const scale = zoom.value * (element && tools ? element.height / tools.drawFormula(element.customData.latex, color).height : 1);
  const size = Math.max(15, Math.min(60, 24 * scale));
  const [left, top] = [(target.x + scrollX) * zoom.value, (target.y + scrollY) * zoom.value];
  const limit = (v, most) => Math.max(8, Math.min(v, most));
  return (
    <div className="formula-editor" ref={box} style={{ left: limit(left - 9, view.width - 220), top: limit(top - size * 0.9 - 6, view.height - 110) }}>
      <div className="formula-field" style={{ fontSize: size, color }} />
      <div className="formula-bar">
        {COLORS.map((c) => <button key={c} type="button" title="Colour" className={c === color ? "on" : ""} style={{ background: c }} onPointerDown={(event) => event.preventDefault()} onClick={() => setColor(c)} />)}
        <span>sqrt&ensp;/&ensp;^&ensp;int&ensp;sum&ensp;pi&ensp;[[1,2],[3,4]]</span>
      </div>
    </div>
  );
}

/** The button in Excalidraw's toolbar, beside the one for text, and what it does. */
export function MathTool({ api, container }) {
  const [holder] = useState(() => Object.assign(document.createElement("span"), { className: "math-tool" }));
  const [isPlacing, setPlacing] = useState(false);
  const [target, setTarget] = useState(null);
  const state = useRef({});
  state.current = { isPlacing, isOpen: !!target };

  useEffect(() => {  // Excalidraw has no place for buttons of others here, and makes its toolbar anew now and then
    const put = () => {
      const text = container.querySelector('[data-testid="toolbar-text"]')?.closest("label");
      if (text && text.nextSibling !== holder) text.after(holder);
    };
    put();
    const observer = new MutationObserver(put);
    observer.observe(container, { childList: true, subtree: true });
    return () => observer.disconnect();
  }, [container, holder]);

  const open = useCallback((element, x, y) => {
    setPlacing(false);
    setTarget(element ? { element, x: element.x, y: element.y + element.height / 2, color: element.customData.color ?? COLORS[0] }
      : { element: null, x, y, color: api.getAppState().currentItemStrokeColor });
  }, [api]);

  const begin = useCallback(() => {
    loadFormula();
    api.setActiveTool({ type: "selection" });
    setPlacing(true);
  }, [api]);

  useEffect(() => {
    const take = (event) => {
      event.preventDefault();
      event.stopImmediatePropagation();
    };
    const pointerdown = (event) => {
      if (!state.current.isPlacing) return;
      if (isCanvas(event.target) && event.button === 0) {
        take(event);
        open(null, ...placeOf(api, event));
      }
      else if (!holder.contains(event.target)) setPlacing(false);
    };
    const dblclick = (event) => {  // Excalidraw would crop the image
      if (!isCanvas(event.target)) return;
      const element = formulaAt(api, ...placeOf(api, event));
      if (!element) return;
      take(event);
      open(element);
    };
    const keydown = (event) => {
      if (state.current.isOpen || isTyping(event.target) || event.ctrlKey || event.metaKey || event.altKey) return;
      if (event.key === "Escape" && state.current.isPlacing) setPlacing(false);
      else if (event.key.toLowerCase() === "m" && !event.shiftKey) {
        take(event);
        begin();
      }
      else if (event.key === "Enter") {
        const ids = Object.keys(api.getAppState().selectedElementIds);
        const element = ids.length === 1 && api.getSceneElements().find((e) => e.id === ids[0] && isFormula(e));
        if (!element) return;
        take(event);
        open(element);
      }
      else if (event.key.length === 1) setPlacing(false);  // another tool
    };
    const listeners = { pointerdown, dblclick, keydown };
    for (const [type, listener] of Object.entries(listeners)) window.addEventListener(type, listener, true);
    return () => { for (const [type, listener] of Object.entries(listeners)) window.removeEventListener(type, listener, true); };
  }, [api, begin, holder, open]);

  useEffect(() => api.onChange((elements, { selectedElementIds }) => {  // Excalidraw's hint is about cropping an image
    const ids = Object.keys(selectedElementIds);
    container.classList.toggle("formula-selected", ids.length === 1 && elements.some((e) => e.id === ids[0] && isFormula(e)));
  }), [api, container]);

  useEffect(() => {
    container.classList.toggle("placing-formula", isPlacing);
  }, [container, isPlacing]);

  return (
    <>
      {createPortal(
        <button type="button" className={`ToolIcon ToolIcon_type_button${isPlacing ? " on" : ""}`} data-testid="toolbar-math" title="Math — M: a formula, typed without TeX" aria-label="Math" onClick={() => isPlacing ? setPlacing(false) : begin()}>
          <span className="ToolIcon__icon"><i>M</i><span className="ToolIcon__keybinding">M</span></span>
        </button>, holder)}
      {target && <FormulaEditor key={target.element?.id ?? "new"} api={api} target={target} onClose={() => {
        setTarget(null);
        container.querySelector(".excalidraw-container, .excalidraw")?.focus();  // where Excalidraw listens to keys
      }} />}
    </>
  );
}
