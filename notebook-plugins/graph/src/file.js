// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

// .graph files, opened with the page of web/ in a tab of their own. The file is a text document of JupyterLab, so that
// saving, reverting and the dot of a changed file are those of any text file.
import { ILayoutRestorer } from "@jupyterlab/application";
import { ICommandPalette, IThemeManager, WidgetTracker } from "@jupyterlab/apputils";
import { PageConfig, URLExt } from "@jupyterlab/coreutils";
import { ABCWidgetFactory, DocumentWidget } from "@jupyterlab/docregistry";
import { IDefaultFileBrowser } from "@jupyterlab/filebrowser";
import { LabIcon } from "@jupyterlab/ui-components";
import { Widget } from "@lumino/widgets";
import { kind } from "./kind.js";

const FILE_TYPE = "graph";
const FACTORY = "Graph";

const icon = new LabIcon({
  name: `${kind.name}:file`,
  svgstr: `<svg width="16" height="16" viewBox="0 0 16 16" fill="none" xmlns="http://www.w3.org/2000/svg">
    <g class="jp-icon3" stroke="#616161"><circle cx="4" cy="4.5" r="2"/><circle cx="12.5" cy="5.5" r="2"/><circle cx="7" cy="12.5" r="2"/>
    <path d="M6 4.7 10.5 5.3M4.6 6.4 6.3 10.6M11.3 7.1 8.2 10.9"/></g>
  </svg>`,
});

/** The page with the graph of one file. */
class GraphFile extends Widget {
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

  themeChanged() { this.page?.setTheme(this.theme()); }

  /** When the page and the file are both there; again when JupyterLab has moved the tab, which loads the frame anew. */
  openFile() {
    if (!this.pageReady || !this.context.isReady || this.isDisposed) return;
    this.text = this.source;
    this.page.open("file", this.text, true);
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
      case "broken":  // not a graph, such as with the marks of a merge conflict: to be corrected as text
        this.app.commands.execute("docmanager:open", { path: this.context.path, factory: "Editor" });
        this.parent?.close();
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

  onActivateRequest() {
    this.frame.contentWindow?.focus();
  }
}

class GraphFileFactory extends ABCWidgetFactory {
  constructor(options, app, themes) {
    super(options);
    Object.assign(this, { app, themes });
  }

  createNewWidget(context) {
    const widget = new DocumentWidget({ content: new GraphFile(context, this.app, this.themes), context });
    widget.title.icon = icon;
    return widget;
  }
}

export const filePlugin = {
  id: `${kind.name}:file`,
  description: "Opens .graph files with the editor of Graph cells.",
  autoStart: true,
  optional: [IThemeManager, ICommandPalette, ILayoutRestorer, IDefaultFileBrowser],
  activate(app, themes, palette, restorer, browser) {
    app.docRegistry.addFileType({
      name: FILE_TYPE,
      displayName: "Graph",
      extensions: [".graph"],
      mimeTypes: ["text/plain"],
      fileFormat: "text",
      contentType: "file",
      icon,
    });
    const factory = new GraphFileFactory({ name: FACTORY, label: "Graph", fileTypes: [FILE_TYPE], defaultFor: [FILE_TYPE], modelName: "text" }, app, themes);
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

    // A new, empty file; the page writes the graph into it with the first vertex.
    const newFile = `${kind.name}:new-file`;
    app.commands.addCommand(newFile, {
      label: (args) => args.isPalette ? "New Graph" : "Graph",
      caption: "Create a new .graph file",
      icon: (args) => args.isPalette ? undefined : icon,
      execute: async (args) => {
        const model = await app.commands.execute("docmanager:new-untitled", { path: args.cwd ?? browser?.model.path ?? "", type: "file", ext: ".graph" });
        return app.commands.execute("docmanager:open", { path: model.path, factory: FACTORY });
      },
    });
    palette?.addItem({ command: newFile, category: "Graph", args: { isPalette: true } });
  },
};
