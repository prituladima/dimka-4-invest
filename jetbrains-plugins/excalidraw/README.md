# Excalidraw for Jupyter - JetBrains plugin

Free and open source ([MIT License](LICENSE)).

Adds an **Excalidraw** button next to Code, Markdown and SQL under every cell of a Jupyter notebook.

![A drawing open inside a notebook, with the Excalidraw button above it](how_does_it_look.png)

- The button inserts a cell with a drawing and opens it.
- Click a drawing (or select its cell and press Enter) to edit it.
- **M** in the toolbar, or the key `m`, and a click on the canvas write a formula without TeX: `sqrt`, `/`, `^`, `int`, `sum`, `pi`,
  `[[1,2],[3,4]]` become what they mean while you type, as in [Math](https://github.com/prituladima/dimka-4-invest/tree/master/jetbrains-plugins/math).
  Double-click a formula, or select it and press Enter, to change it or its colour. It can be moved, resized and turned like an image.
- Click another cell, or ✓ in the cell's toolbar, to finish.

Images can be added with the image button, pasted, or dropped on the open drawing. They are stored in the notebook, large
ones as WebP of at most 1440 pixels.

Works offline. Needs IntelliJ IDEA 2026.2 or 2026.3 with the Jupyter plugin.

## .excalidraw files
Files of [excalidraw.com](https://excalidraw.com) open in the same editor, with formulas, images and the dark theme; the text
of the file is in the **Text** tab at the bottom of the editor. **File | New | Excalidraw Drawing** makes one. The plugin
writes them as excalidraw.com does, so they can be opened there too, and it does not change a file only by opening it.

## How to build
```sh
./gradlew build buildPlugin    # Windows: gradlew.bat build buildPlugin
```
The first build downloads Node.js into `.gradle/`, to bundle Excalidraw.

## How to install
Settings | Plugins | ⚙ | Install Plugin from Disk, and choose `build/distributions/jetbrains-excalidraw-<version>.zip`.

## How drawings are stored
A drawing is a Markdown cell in the notebook, there are no other files:

- an HTML comment with the JSON of an `.excalidraw` file, which the plugin edits. It is laid out to be read in a git diff: moving a
  shape changes the two lines of its place. Cells of versions before 0.3 are packed; they change to this when they are edited.
- a PNG (or JPEG) attached to the cell, with images also one for dark themes, and a line that names this plugin, for people who open the notebook on GitHub, in
  JupyterLab or anywhere else without the plugin.

## Code
| | |
|---|---|
| `web/` | the page with Excalidraw that runs in the IDE's browser |
| `web/src/math.jsx`, `formula.js` | the button M, and formulas as SVG pictures; `field.js`, `latex.js` and `keys.js` are those of the Math plugin |
| `InsertDrawingCellAction` | the button |
| `DrawingCellFactory`, `DrawingCellView`, `DrawingPanel` | the cell: a picture, or the canvas |
| `DrawingBrowser` | the browser, one per notebook, and the messages to and from the page |
| `DrawingText` | the drawing as cell text |
| `DrawingFileType`, `DrawingFileEditorProvider`, `DrawingFileEditor` | .excalidraw files |
| `NewDrawingFileAction` | File &#124; New &#124; Excalidraw Drawing |

The Jupyter plugin has no public API for this, so the plugin uses its internal classes and is limited to 2026.2 and 2026.3
(`pluginUntilBuild` in `gradle.properties`). For a new IDE version, update the versions there, build, and try it out.

## JupyterLab
[notebook-plugins/excalidraw](https://github.com/prituladima/dimka-4-invest/tree/master/notebook-plugins/excalidraw) is the same for JupyterLab and Jupyter Notebook. The
cells are the same too: a notebook can be edited with both.

## License
Copyright (c) 2026 Dmytro Prytula. [MIT License](LICENSE): use it for anything, but keep the copyright notice with
this name in every copy.

Excalidraw, the other libraries and the fonts in the plugin belong to their authors and keep their own licences. The
build collects them into `excalidraw/THIRD_PARTY_LICENSES.txt` inside the plugin's jar.
