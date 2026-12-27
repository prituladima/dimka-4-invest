// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

// .graph files, opened with the page of web/ in an editor of their own. The text of the file is a document of VS Code,
// so that saving, undoing, the dot of a changed file and comparing with git are those of any text file.
import * as vscode from "vscode";

const VIEW_TYPE = "notebook-graph.file";
/** How long a save waits for the page's last edits. */
const FLUSH_WAIT_MS = 1000;

/** For setTheme of the page: the background is the one of the editors. */
const theme = () => ({
  dark: [vscode.ColorThemeKind.Dark, vscode.ColorThemeKind.HighContrast].includes(vscode.window.activeColorTheme.kind),
  background: "var(--vscode-editor-background)",
});
/** VS Code writes the line ends of the document into what is stored: those do not make another graph. */
const same = (a, b) => a.replaceAll("\r\n", "\n") === b.replaceAll("\r\n", "\n");
const fullRange = (document) => new vscode.Range(document.positionAt(0), document.positionAt(document.getText().length));

/** The page of one open file. */
class FileEditor {
  constructor(document, panel, extensionUri) {
    Object.assign(this, { document, panel, text: document.getText(), ready: false, edits: Promise.resolve(), flushing: null });
    const page = vscode.Uri.joinPath(extensionUri, "dist", "page");
    panel.webview.options = { enableScripts: true, localResourceRoots: [page] };
    panel.webview.html = html(panel.webview, page);
    panel.webview.onDidReceiveMessage((message) => this.receive(message));
  }

  call(name, ...args) {
    if (this.ready) this.panel.webview.postMessage({ call: name, args });
  }

  open() {
    this.call("open", "file", this.document.getText(), true);
  }

  receive(message) {
    switch (message.type) {
      case "ready":
        this.ready = true;
        this.open();
        break;
      case "changed":
        if (this.flushing) this.flushing.scene = message.scene;
        else this.store(message.scene);
        break;
      case "flushed":
        this.flushing?.done();
        break;
      case "broken":  // not a graph, such as with the marks of a merge conflict: to be corrected as text
        vscode.window.showWarningMessage(`${this.document.uri.path.split("/").pop()} cannot be opened as a graph: ${message.problem}`, "Open as Text").then((choice) => {
          if (choice) vscode.commands.executeCommand("vscode.openWith", this.document.uri, "default");
        });
        break;
    }
  }

  store(scene) {
    this.edits = this.edits.then(async () => {
      if (this.document.isClosed || same(scene, this.document.getText())) return;
      this.text = scene;
      const edit = new vscode.WorkspaceEdit();
      edit.replace(this.document.uri, fullRange(this.document), scene);
      await vscode.workspace.applyEdit(edit);
    }).catch((error) => console.error("Graph: cannot store the file", error));
  }

  /** The edits that the page has not reported yet, for the document that is about to be saved. */
  async flush() {
    await this.edits;
    if (!this.ready) return [];
    const flushing = this.flushing = { scene: null };
    await new Promise((resolve) => {
      flushing.done = resolve;
      setTimeout(resolve, FLUSH_WAIT_MS);
      this.call("flush");
    });
    this.flushing = null;
    const { scene } = flushing;
    if (scene === null || same(scene, this.document.getText())) return [];
    this.text = scene;
    return [vscode.TextEdit.replace(fullRange(this.document), scene)];
  }

  /** Something else has changed the text, such as undoing or git: the page shows that. */
  documentChanged() {
    const text = this.document.getText();
    if (same(text, this.text)) return;
    this.text = text;
    this.open();
  }
}

/** The page of web/ for a webview. VS Code passes keys such as Ctrl+S and Ctrl+Z on to the editor of the document. */
function html(webview, page) {
  const base = webview.asWebviewUri(page);
  const nonce = [...crypto.getRandomValues(new Uint8Array(16))].map((byte) => byte.toString(16).padStart(2, "0")).join("");
  const source = webview.cspSource;
  const policy = [
    "default-src 'none'",
    `script-src ${source} 'nonce-${nonce}'`,
    `style-src ${source} 'unsafe-inline'`,
  ].join("; ");
  return `<!DOCTYPE html>
<html lang="en" data-theme='${JSON.stringify(theme())}'>
<head>
  <meta charset="utf-8">
  <meta http-equiv="Content-Security-Policy" content="${policy}">
  <base href="${base}/">
  <title>Graph</title>
  <link rel="stylesheet" href="main.css">
  <style>html, body { padding: 0; }</style>
  <script nonce="${nonce}" src="file-bridge.js"></script>
</head>
<body>
  <div id="root"></div>
  <script nonce="${nonce}" src="main.js"></script>
</body>
</html>`;
}

export function registerFileEditor(context) {
  const editors = new Set();
  context.subscriptions.push(vscode.window.registerCustomEditorProvider(VIEW_TYPE, {
    resolveCustomTextEditor(document, panel) {
      const editor = new FileEditor(document, panel, context.extensionUri);
      editors.add(editor);
      panel.onDidDispose(() => editors.delete(editor));
    },
  }, { webviewOptions: { retainContextWhenHidden: true } }));

  context.subscriptions.push(vscode.workspace.onDidChangeTextDocument(({ document, contentChanges }) => {
    if (contentChanges.length) for (const editor of editors) if (editor.document === document) editor.documentChanged();
  }));
  context.subscriptions.push(vscode.workspace.onWillSaveTextDocument((event) => {
    const editor = [...editors].find((editor) => editor.document === event.document);
    if (editor) event.waitUntil(editor.flush());
  }));
  context.subscriptions.push(vscode.window.onDidChangeActiveColorTheme(() => {
    for (const editor of editors) editor.call("setTheme", theme());
  }));

  // A new, empty file; the page writes the graph into it with the first vertex.
  context.subscriptions.push(vscode.commands.registerCommand(`${VIEW_TYPE.split(".")[0]}.newFile`, async () => {
    const folder = vscode.workspace.workspaceFolders?.[0]?.uri;
    const uri = await vscode.window.showSaveDialog({ defaultUri: folder && vscode.Uri.joinPath(folder, "untitled.graph"), filters: { Graph: ["graph"] } });
    if (!uri) return;
    await vscode.workspace.fs.writeFile(uri, new Uint8Array());
    await vscode.commands.executeCommand("vscode.openWith", uri, VIEW_TYPE);
  }));
}
