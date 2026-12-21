# Excalidraw for Jupyter - Visual Studio Code extension

[Excalidraw](https://excalidraw.com) drawings in the cells of a Jupyter notebook.

![Excalidraw in VS Code](how_does_it_look.png)

- **Excalidraw** in the toolbar of the notebook inserts a cell below the selected one and opens it.
- Click the picture, or select the cell and press Enter, to edit it, right there in the cell.
- Select another cell, or press **✓ Done**, to finish. Changes are stored in the notebook while you make them.
- All of Excalidraw: shapes, arrows, text, images, the library, light and dark themes.
- **M** in the toolbar of the drawing writes formulas without TeX: `sqrt`, `/`, `^`, `int` become what they mean while you type.
- **Notebook: Edit Excalidraw Cell as Text** in the command palette shows what is stored.
- **.excalidraw files**, those of [excalidraw.com](https://excalidraw.com), open in the same editor. **Excalidraw: New
  Excalidraw Drawing**, also in File | New File…, makes one; **Reopen Editor With… | Text Editor** shows the text. They are
  written as excalidraw.com does, and saving, undoing and the dot of a changed file are those of any text file.

Works offline, with VS Code 1.130 or newer, without the Jupyter extension too. The cells are the same as those of the plugins for
[JetBrains IDEs](https://github.com/prituladima/dimka-4-invest/tree/master/jetbrains-plugins/excalidraw) and
[JupyterLab](https://github.com/prituladima/dimka-4-invest/tree/master/notebook-plugins/excalidraw): a notebook can be edited with all of them.
Elsewhere, such as on GitHub, they are pictures.

## How to install
Build it, which needs Node.js 20 or newer, and install the file:

```
npm install
npm run package
code --install-extension dist/vsc-excalidraw-0.2.0.vsix
```

Or in VS Code: Extensions | … | **Install from VSIX…**

## Code
| Path | What is there |
|---|---|
| `src/extension.js` | the part in VS Code: commands, and what is stored in the notebook |
| `src/renderer.js`, `style.js` | the part in the page of a notebook: pictures, and the editor in the cell |
| `src/bridge.js` | connects the editor to them |
| `src/kind.js`, `cell-text.js` | what the text of a cell looks like |
| `src/file-editor.js`, `file-bridge.js` | .excalidraw files: the editor, and what connects the page to it |
| `web/` | the editor, a page of its own |

`npm test` runs the tests. F5 in VS Code with this folder open starts another window with the extension.

## License
Copyright (c) 2026 Dmytro Prytula. [MIT License](LICENSE): use it for anything, but keep the copyright notice with
this name in every copy. Excalidraw, the other libraries and the fonts in the extension belong to their authors and keep their own licences. They are in `THIRD_PARTY_LICENSES.txt`.
