// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

// .excalidraw files, opened with the page of web/ in a tab of their own. The file is a text document of JupyterLab, so that
// saving, reverting and the dot of a changed file are those of any text file.
import { ILayoutRestorer } from "@jupyterlab/application";
import { ICommandPalette, IThemeManager, WidgetTracker } from "@jupyterlab/apputils";
import { PageConfig, URLExt } from "@jupyterlab/coreutils";
import { ABCWidgetFactory, DocumentWidget } from "@jupyterlab/docregistry";
import { IDefaultFileBrowser } from "@jupyterlab/filebrowser";
import { LabIcon } from "@jupyterlab/ui-components";
import { Widget } from "@lumino/widgets";
import { kind } from "./kind.js";

const FILE_TYPE = "excalidraw";
const FACTORY = "Excalidraw";

const icon = new LabIcon({
  name: `${kind.name}:file`,
  svgstr: `<svg width="16" height="16" viewBox="0 0 16 16" fill="none" xmlns="http://www.w3.org/2000/svg">
    <path class="jp-icon3" d="M10.6 2.9 13.1 5.4 6.2 12.3 3 13 3.7 9.8Z" stroke="#616161" stroke-linejoin="round"/>
    <path class="jp-icon3" d="M9 4.5 11.5 7" stroke="#616161"/>
    <path class="jp-icon3" d="M8.5 13.5C9.5 12 10.3 12.2 10.8 13 11.3 13.8 12.3 13.8 13.5 12.5" stroke="#616161" stroke-linecap="round"/>
  </svg>`,
});

/** The page with the drawing of one file. */
class DrawingFile extends Widget {
  constructor(context, app, themes) {
    super();
    this.addClass("jp-SceneFile");
    Object.assign(this, { context, app, themes, text: null, pageReady: false });
    this.frame = document.createElement("iframe");
    this.frame.title = kind.label;
    // For bridge.js, which the page runs first.
    this.frame.notebookHost = { theme: this.theme(), options: {}, receive: (message) => this.receive(JSON.parse(message)) };
    this.frame.src = URLExt.join(PageConfig.getOption("fullLabextensionsUrl") || URLExt.join(PageConfig.getBaseUrl(), "lab/extensions"), kind.name, "page/index.html");
    this.node.append(this.frame);
    context.ready.then(() => this.openFile());
    context.model.contentChanged.connect(this.contentChanged, this);
    themes?.themeChanged.connect(this.themeChanged, this);
  }

  dispose() {
    if (this.isDisposed) return;
    this.themes?.themeChanged.disconnect(this.themeChanged, this);
    super.dispose();
  }

  get page() { return this.frame.contentWindow?.[kind.global]; }

  get source() { return this.context.model.sharedModel.getSource(); }

  theme() {
    const dark = !!this.themes?.theme && !this.themes.isLight(this.themes.theme);
    return { dark, background: getComputedStyle(document.body).getPropertyValue("--jp-layout-color0").trim() || (dark ? "#111111" : "#ffffff") };
  }

  themeChanged() { this.page?.setDark(this.theme().dark); }

  /** When the page and the file are both there; again when JupyterLab has moved the tab, which loads the frame anew. */
  openFile() {
    if (!this.pageReady || !this.context.isReady || this.isDisposed) return;
    this.text = this.source;
    this.page.open("file", this.text, this.theme().dark, true);
  }

  receive(message) {
    if (this.isDisposed) return;
    switch (message.type) {
      case "ready":
        this.pageReady = true;
        this.frame.contentWindow.addEventListener("keydown", (event) => this.keyDown(event), true);
        this.openFile();
        break;
      case "changed":
        this.text = message.scene;
        if (message.scene !== this.source) this.context.model.sharedModel.setSource(message.scene);
        break;
      case "broken":  // not the JSON of a drawing: to be corrected as text
        this.app.commands.execute("docmanager:open", { path: this.context.path, factory: "Editor" });
        this.parent?.close();
        break;
      case "chooseFile":
        this.chooseFile(message.images);
        break;
    }
  }

  /** Something else has changed the file, such as reverting it: the page shows that. */
  contentChanged() {
    if (this.text !== null && this.source !== this.text) this.openFile();
  }

  /** Ctrl+S saves the file with the edits that the page has not reported yet. */
  keyDown(event) {
    if ((event.ctrlKey || event.metaKey) && !event.altKey && !event.shiftKey && event.key.toLowerCase() === "s") {
      event.preventDefault();
      event.stopPropagation();
      this.page?.flush();  // its edits arrive before it returns
      this.context.save();
    }
  }

  chooseFile(onlyImages) {
    const input = document.createElement("input");
    input.type = "file";
    if (onlyImages) input.accept = "image/*";
    input.addEventListener("cancel", () => this.page?.fileChosen(null));
    input.addEventListener("change", () => {
      const [file] = input.files;
      const reader = new FileReader();
      reader.onload = () => this.page?.fileChosen({ name: file.name, type: file.type, data: reader.result.split(",")[1] ?? "" });
      reader.onerror = () => this.page?.fileChosen(null);
      reader.readAsDataURL(file);
    });
    input.click();
  }

  onActivateRequest() {
    this.frame.contentWindow?.focus();
  }
}

class DrawingFileFactory extends ABCWidgetFactory {
  constructor(options, app, themes) {
    super(options);
    Object.assign(this, { app, themes });
  }

  createNewWidget(context) {
    const widget = new DocumentWidget({ content: new DrawingFile(context, this.app, this.themes), context });
    widget.title.icon = icon;
    return widget;
  }
}

export const filePlugin = {
  id: `${kind.name}:file`,
  description: "Opens .excalidraw files with Excalidraw.",
  autoStart: true,
  optional: [IThemeManager, ICommandPalette, ILayoutRestorer, IDefaultFileBrowser],
  activate(app, themes, palette, restorer, browser) {
    app.docRegistry.addFileType({
      name: FILE_TYPE,
      displayName: "Excalidraw Drawing",
      extensions: [".excalidraw"],
      mimeTypes: ["application/vnd.excalidraw+json"],
      fileFormat: "text",
      contentType: "file",
      icon,
    });
    const factory = new DrawingFileFactory({ name: FACTORY, label: "Excalidraw", fileTypes: [FILE_TYPE], defaultFor: [FILE_TYPE], modelName: "text" }, app, themes);
    app.docRegistry.addWidgetFactory(factory);

    const tracker = new WidgetTracker({ namespace: `${kind.name}-files` });
    factory.widgetCreated.connect((_, widget) => {
      widget.context.pathChanged.connect(() => tracker.save(widget));
      tracker.add(widget);
    });
    restorer?.restore(tracker, {
      command: "docmanager:open",
      args: (widget) => ({ path: widget.context.path, factory: FACTORY }),
      name: (widget) => widget.context.path,
    });

    // A new, empty file; the page writes the drawing into it with the first stroke.
    const newFile = `${kind.name}:new-file`;
    app.commands.addCommand(newFile, {
      label: (args) => args.isPalette ? "New Excalidraw Drawing" : "Excalidraw Drawing",
      caption: "Create a new .excalidraw file",
      icon: (args) => args.isPalette ? undefined : icon,
      execute: async (args) => {
        const model = await app.commands.execute("docmanager:new-untitled", { path: args.cwd ?? browser?.model.path ?? "", type: "file", ext: ".excalidraw" });
        return app.commands.execute("docmanager:open", { path: model.path, factory: FACTORY });
      },
    });
    palette?.addItem({ command: newFile, category: "Excalidraw", args: { isPalette: true } });
  },
};
