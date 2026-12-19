# Math for Jupyter - Visual Studio Code extension

Formulas that look like formulas while you type them, without TeX, with 2D and 3D graphs, in the cells of a Jupyter notebook.

![Math in VS Code](how_does_it_look.png)

- **Math** in the toolbar of the notebook inserts a cell below the selected one and opens it.
- Click the picture, or select the cell and press Enter, to edit it, right there in the cell.
- Select another cell, or press **✓ Done**, to finish. Changes are stored in the notebook while you make them.
- 2D and 3D graphs, matrices, derivatives, integrals, sliders, and functions for deep learning. Press **?** in the editor for what to type.
- Leave a cell while a slider is playing (▶) or a 3D graph is turning, and it is stored as an animated GIF: 5 seconds there and 5 back.
- **Notebook: Edit Math Cell as Text** in the command palette shows what is stored.

Works offline, with VS Code 1.130 or newer, without the Jupyter extension too. The cells are the same as those of the plugins for
[JetBrains IDEs](https://github.com/prituladima/dimka-4-invest/tree/master/jetbrains-plugins/math) and
[JupyterLab](https://github.com/prituladima/dimka-4-invest/tree/master/notebook-plugins/math): a notebook can be edited with all of them.
Elsewhere, such as on GitHub, they are pictures or formulas.

## How to install
Build it, which needs Node.js 20 or newer, and install the file:

```
npm install
npm run package
code --install-extension dist/notebook-math-0.1.0.vsix
```

Or in VS Code: Extensions | … | **Install from VSIX…**

## Code
| Path | What is there |
|---|---|
| `src/extension.js` | the part in VS Code: commands, and what is stored in the notebook |
| `src/renderer.js`, `style.js` | the part in the page of a notebook: pictures, and the editor in the cell |
| `src/bridge.js` | connects the editor to them |
| `src/kind.js`, `cell-text.js` | what the text of a cell looks like |
| `web/` | the editor, a page of its own |

`npm test` runs the tests. F5 in VS Code with this folder open starts another window with the extension.

## License
Copyright (c) 2026 Dmytro Prytula. [MIT License](LICENSE): use it for anything, but keep the copyright notice with
this name in every copy. MathLive and the fonts in the extension belong to their authors and keep their own licences. They are in `THIRD_PARTY_LICENSES.txt`.
