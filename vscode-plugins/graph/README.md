# Graph for Jupyter - Visual Studio Code extension

Graphs of vertices and edges, written as text or drawn with the mouse, in the cells of a Jupyter notebook.

![Graph in VS Code](how_does_it_look.png)

- **Graph** in the toolbar of the notebook inserts a cell below the selected one and opens it.
- Click the picture, or select the cell and press Enter, to edit it, right there in the cell.
- Select another cell, or press **✓ Done**, to finish. Changes are stored in the notebook while you make them.
- One edge on each line, as `1 2` or `Kyiv Lviv 540km`; directed or undirected. Vertices can be dragged, drawn and deleted too.
- **Notebook: Edit Graph Cell as Text** in the command palette shows what is stored.
- **.graph files** open in the same editor, one graph in a file. **Graph: New Graph**, also in File | New File…, makes one;
  **Reopen Editor With… | Text Editor** shows the text. Saving, undoing and the dot of a changed file are those of any text file.

Works offline, with VS Code 1.130 or newer, without the Jupyter extension too. The cells are the same as those of the plugins for
[JetBrains IDEs](https://github.com/prituladima/dimka-4-invest/tree/master/jetbrains-plugins/graph) and
[JupyterLab](https://github.com/prituladima/dimka-4-invest/tree/master/notebook-plugins/graph): a notebook can be edited with all of them.
Elsewhere, such as on GitHub, they are pictures.

## How to install
Build it, which needs Node.js 20 or newer, and install the file:

```
npm install
npm run package
code --install-extension dist/notebook-graph-0.2.0.vsix
```

Or in VS Code: Extensions | … | **Install from VSIX…**

## Code
| Path | What is there |
|---|---|
| `src/extension.js` | the part in VS Code: commands, and what is stored in the notebook |
| `src/renderer.js`, `style.js` | the part in the page of a notebook: pictures, and the editor in the cell |
| `src/bridge.js` | connects the editor to them |
| `src/file-editor.js`, `file-bridge.js` | the editor of .graph files, and what connects the page to it |
| `src/kind.js`, `cell-text.js` | what the text of a cell looks like |
| `web/` | the editor, a page of its own |

`npm test` runs the tests. F5 in VS Code with this folder open starts another window with the extension.

## License
Copyright (c) 2026 Dmytro Prytula. [MIT License](LICENSE): use it for anything, but keep the copyright notice with
this name in every copy.
