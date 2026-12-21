// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

// The part that runs in VS Code itself: finds the cells that renderer.js opens, and stores what is done there. The editor is
// not here, as only the page of the notebook can show something in a cell.
import * as vscode from "vscode";
import { registerFileEditor } from "./file-editor.js";
import { kind } from "./kind.js";

const OPTIONS_KEY = "options";
const NOTEBOOK = "jupyter-notebook";
const WAIT_MS = 50;
const WAITS = 12;
/** Where the notebook has the id of a cell; those of older versions have none. */
const idOf = (cell) => cell.metadata.id ?? null;

const isOurs = (cell) => cell?.kind === vscode.NotebookCellKind.Markup && kind.text.isScene(cell.document.getText());
const pause = () => new Promise((resolve) => setTimeout(resolve, WAIT_MS));

/** A cell that is open in a notebook: id is the one that renderer.js knows it by. Edits wait for those before. */
class Session {
  constructor(id, cell, editor) {
    Object.assign(this, { id, cell, editor, edits: Promise.resolve(), text: cell.document.getText() });
  }

  edit(make) {
    this.edits = this.edits.then(async () => {
      if (this.cell.index < 0 || this.cell.notebook.isClosed) return;  // it was deleted
      const edit = await make();
      if (edit) await vscode.workspace.applyEdit(edit);
    }).catch((error) => console.error(`${kind.label}: cannot store the cell`, error));
    return this.edits;
  }

  /** scene is "" for an empty one, markdown what other notebook viewers show, null for the picture. */
  storeScene(scene, markdown) {
    return this.edit(() => {
      const { document } = this.cell;
      const before = document.getText();
      if (!kind.text.isScene(before)) return null;  // it was turned into something else
      const after = kind.text.withScene(before, scene, markdown);
      if (after === before) return null;
      this.text = after;
      const edit = new vscode.WorkspaceEdit();
      edit.replace(document.uri, new vscode.Range(document.positionAt(0), document.positionAt(before.length)), after);
      return edit;
    });
  }

  /** The picture that the text shows; null removes it. */
  storePicture(base64) {
    return this.edit(() => {
      const { cell } = this;
      if (base64 && !cell.document.getText().includes(kind.picture)) return null;
      const attachments = { ...cell.metadata.attachments };
      for (const name of [kind.attachment, kind.darkAttachment]) delete attachments[name];
      if (base64) attachments[kind.attachment] = { [base64.startsWith("/9j/") ? "image/jpeg" : base64.startsWith("R0lG") ? "image/gif" : "image/png"]: base64 };
      const { attachments: _, ...metadata } = cell.metadata;
      if (Object.keys(attachments).length) metadata.attachments = attachments;
      const edit = new vscode.WorkspaceEdit();
      edit.set(cell.notebook.uri, [vscode.NotebookEdit.updateCellMetadata(cell.index, metadata)]);
      return edit;
    });
  }
}

export function activate(context) {
  registerFileEditor(context);
  const messaging = vscode.notebooks.createRendererMessaging(kind.renderer);
  const sessions = new Map();
  /** Cells whose text the user wants to see. */
  const asText = new WeakSet();

  /** The cell that the user has pressed on. Without an id it is the selected one, maybe a moment later, as others can have the same text. */
  async function pressedCell(editor, text, cellId) {
    const same = (cell) => cell && cell.document.getText() === text;
    const known = cellId && editor.notebook.getCells().find((cell) => idOf(cell) === cellId);
    if (known) return known;
    for (let i = 0; i < WAITS; i++) {
      const selected = editor.notebook.cellCount ? editor.notebook.cellAt(editor.selection.start) : null;
      if (same(selected)) return selected;
      await pause();
    }
    return editor.notebook.getCells().find(same) ?? null;
  }

  /** Asks renderer.js to open a cell. It knows the cells by their ids, or as the nth of those with the same text. */
  function openCell(editor, cell) {
    const text = cell.document.getText();
    const nth = editor.notebook.getCells().filter((other) => other.document.getText() === text && other.kind === cell.kind).indexOf(cell);
    messaging.postMessage({ type: "openCell", text, cellId: idOf(cell), nth }, editor);
  }

  async function open(editor, { id, text, cellId }) {
    const cell = await pressedCell(editor, text, cellId);
    if (!cell || !isOurs(cell)) return;
    if (cell.notebook.uri.scheme === "git") return;  // the side of a diff that cannot be changed
    for (const session of sessions.values()) if (session.cell === cell && session.id !== id) sessions.delete(session.id);
    sessions.set(id, new Session(id, cell, editor));
    editor.selection = new vscode.NotebookRange(cell.index, cell.index + 1);
    messaging.postMessage({ type: "opened", id, options: context.globalState.get(OPTIONS_KEY, {}) }, editor);
  }

  async function chooseFile(session, onlyImages) {
    const [uri] = await vscode.window.showOpenDialog({ canSelectMany: false, ...(onlyImages ? { filters: { Images: ["png", "jpg", "jpeg", "gif", "svg", "webp", "bmp", "ico", "avif"] } } : {}) }) ?? [];
    let file = null;
    if (uri) {
      const name = uri.path.split("/").pop();
      const type = { png: "image/png", jpg: "image/jpeg", jpeg: "image/jpeg", gif: "image/gif", svg: "image/svg+xml", webp: "image/webp", bmp: "image/bmp", ico: "image/x-icon", avif: "image/avif" }[name.split(".").pop().toLowerCase()] ?? "";
      file = { name, type, data: Buffer.from(await vscode.workspace.fs.readFile(uri)).toString("base64") };
    }
    messaging.postMessage({ type: "fileChosen", id: session.id, file }, session.editor);
  }

  context.subscriptions.push(messaging.onDidReceiveMessage(({ editor, message }) => {
    if (message.type === "open") return open(editor, message);
    const session = sessions.get(message.id);
    if (!session) return;
    switch (message.type) {
      case "changed":
        session.storeScene(message.scene, message.markdown);
        if (!message.scene) session.storePicture(null);
        break;
      case "picture":
        session.storePicture(message.base64);
        break;
      case "option":
        context.globalState.update(OPTIONS_KEY, { ...context.globalState.get(OPTIONS_KEY, {}), [message.name]: message.value });
        break;
      case "copy":
        vscode.env.clipboard.writeText(message.text);
        break;
      case "chooseFile":
        chooseFile(session, message.images);
        break;
      case "save":
        session.edits.then(() => session.cell.notebook.save());
        break;
      case "focusNotebook":
        if (vscode.window.activeNotebookEditor === session.editor) vscode.commands.executeCommand("workbench.action.focusActiveEditorGroup");
        break;
      case "showText":
        session.edits.then(() => showText(session.cell));
        break;
      case "closed":
        sessions.delete(message.id);
        break;
    }
  }));

  // Another cell was selected: that finishes the one that is open.
  context.subscriptions.push(vscode.window.onDidChangeNotebookEditorSelection(({ notebookEditor, selections }) => {
    for (const session of sessions.values()) {
      if (session.editor !== notebookEditor || session.cell.index < 0) continue;
      if (!selections.some(({ start, end }) => start <= session.cell.index && session.cell.index < end)) messaging.postMessage({ type: "finish", id: session.id }, notebookEditor);
    }
  }));

  // Something else has changed the cell, such as undoing: the editor shows that.
  context.subscriptions.push(vscode.workspace.onDidChangeTextDocument(({ document }) => {
    for (const session of sessions.values()) {
      if (session.cell.document !== document || document.getText() === session.text) continue;
      session.text = document.getText();
      messaging.postMessage({ type: "source", id: session.id, text: session.text }, session.editor);
    }
  }));

  // Enter or a double-click shows the text of a Markdown cell. For ours the editor is shown instead.
  context.subscriptions.push(vscode.window.onDidChangeActiveTextEditor(async (textEditor) => {
    const editor = vscode.window.activeNotebookEditor;
    const document = textEditor?.document;
    const cell = editor && document?.uri.scheme === "vscode-notebook-cell" ? editor.notebook.getCells().find((cell) => cell.document === document) : null;
    if (!cell || !isOurs(cell) || asText.has(cell)) return;
    await vscode.commands.executeCommand("notebook.cell.quitEdit");
    openCell(editor, cell);
  }));

  async function showText(cell) {
    const editor = vscode.window.activeNotebookEditor;
    if (!editor || !cell) return;
    asText.add(cell);
    editor.selection = new vscode.NotebookRange(cell.index, cell.index + 1);
    await vscode.commands.executeCommand("notebook.cell.edit");
  }

  context.subscriptions.push(vscode.commands.registerCommand(`${kind.command}.insert`, async () => {
    const editor = vscode.window.activeNotebookEditor;
    if (!editor || editor.notebook.notebookType !== NOTEBOOK) return;
    const { notebook } = editor;
    const index = notebook.cellCount ? Math.min(notebook.cellCount, editor.selection.end) : 0;
    const edit = new vscode.WorkspaceEdit();
    edit.set(notebook.uri, [vscode.NotebookEdit.insertCells(index, [new vscode.NotebookCellData(vscode.NotebookCellKind.Markup, kind.text.empty, "markdown")])]);
    if (!await vscode.workspace.applyEdit(edit)) return;
    const range = new vscode.NotebookRange(index, index + 1);
    editor.selection = range;
    editor.revealRange(range, vscode.NotebookEditorRevealType.InCenterIfOutsideViewport);
    openCell(editor, notebook.cellAt(index));
  }));
  context.subscriptions.push(vscode.commands.registerCommand(`${kind.command}.editAsText`, () => {
    const editor = vscode.window.activeNotebookEditor;
    const cell = editor?.notebook.cellAt(editor.selection.start);
    if (isOurs(cell)) showText(cell);
  }));
}
