// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

// Runs first in the page of web/: connects it to renderer.js, which has made the frame it is in.
{
  const { theme, options, fonts, receive } = window.frameElement.notebookHost;
  const { parent } = window;
  window.sendToIde = receive;
  window.ideTheme = theme;
  window.ideOptions = options;
  // Files are given to the page of the notebook only.
  window.fetch = (resource, init) => parent.fetch(typeof resource === "string" ? new URL(resource, document.baseURI).href : resource, init);
  for (const { family, data, descriptors } of fonts) document.fonts.add(new FontFace(family, data, descriptors));

  // Excalidraw knows its fonts by their addresses, and the browser would load them when a text needs them. This does the same
  // with data: a font stands in the list until then.
  const { fonts: list } = document;
  const Native = window.FontFace;
  const native = { add: list.add.bind(list), has: list.has.bind(list), load: list.load.bind(list), check: list.check.bind(list), delete: list.delete.bind(list) };
  const waiting = new Set();
  const isIn = (text, ranges) => [...text].some((character) => {
    const code = character.codePointAt(0);
    return ranges.some(([from, to]) => from <= code && code <= to);
  });

  class LazyFont {
    constructor(family, source, descriptors = {}) {
      this.url = /url\(["']?([^"')]+)/.exec(source)?.[1];
      this.family = family;
      this.descriptors = descriptors;
      this.unicodeRange = descriptors.unicodeRange ?? "U+0-10FFFF";
      this.ranges = this.unicodeRange.split(",").map((range) => {
        const [from, to = from] = range.trim().replace(/^U\+/i, "").split("-").map((part) => parseInt(part, 16));
        return [from, to];
      });
      this.status = "unloaded";
      Object.assign(this, { style: descriptors.style ?? "normal", weight: descriptors.weight ?? "400", display: descriptors.display ?? "auto" });
    }
    load() {
      return this.loading ??= (async () => {
        this.status = "loading";
        const response = await window.fetch(this.url);
        if (!response.ok) throw new Error(`${this.url}: ${response.status}`);
        this.real = new Native(this.family, await response.arrayBuffer(), this.descriptors);
        await this.real.load();
        this.status = "loaded";
        if (waiting.has(this)) {
          native.add(this.real);
          list.dispatchEvent(new FontFaceSetLoadEvent("loadingdone", { fontfaces: [this.real] }));  // texts are drawn again then
        }
        return this;
      })();
    }
  }
  window.FontFace = function (family, source, descriptors) {
    return typeof source === "string" ? new LazyFont(family, source, descriptors) : new Native(family, source, descriptors);
  };
  /** Those of the families in "20px Excalifont, Xiaolai" that have a character of the text. */
  const needed = (font, text = " ") => {
    const families = font.replace(/^.*?\d(?:px|pt|em|rem)(?:\/\S+)?\s+/, "").split(",").map((name) => name.trim().replace(/^["']|["']$/g, ""));
    return [...waiting].filter((face) => face.status !== "loaded" && families.includes(face.family) && isIn(text, face.ranges));
  };
  list.add = (face) => {
    if (face instanceof LazyFont) waiting.add(face);
    else native.add(face);
    return list;
  };
  list.has = (face) => face instanceof LazyFont ? waiting.has(face) : native.has(face);
  list.delete = (face) => {
    if (!(face instanceof LazyFont)) return native.delete(face);
    if (face.real) native.delete(face.real);
    return waiting.delete(face);
  };
  list.check = (font, text) => needed(font, text).length === 0 && native.check(font, text);
  list.load = async (font, text) => {
    await Promise.allSettled(needed(font, text).map((face) => face.load()));
    return native.load(font, text);
  };
  window.EXCALIDRAW_ASSET_PATH = document.baseURI;
}
