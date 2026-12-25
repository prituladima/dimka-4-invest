# Excalidraw for JupyterLab

Free and open source ([MIT License](LICENSE)).

Adds an **Excalidraw** button to the toolbar of Jupyter notebooks: drawings in the cells of a notebook, edited in place.

![Excalidraw in JupyterLab](how_does_it_look.png)

- The button inserts a cell with a drawing below the active one and opens it.
- Click the picture, or select the cell and press Enter, to edit it.
- Select another cell, or press **✓ Done**, to finish. Changes are stored in the notebook while you make them.
- Images can be inserted, pasted and dropped.
- **M** in the toolbar writes formulas without TeX: `sqrt`, `/`, `^`, `int` become what they mean while you type.
- **Edit Excalidraw Cell as Text** in the command palette (Ctrl + Shift + C) shows what is stored.
- **.excalidraw files**, those of [excalidraw.com](https://excalidraw.com), open in a tab with the same editor. **File | New |
  Excalidraw Drawing** makes one; **Open With | Editor** shows the text. They are written as excalidraw.com does, and only
  saved when you save them.

Works offline, with JupyterLab 4.2 or newer and Jupyter Notebook 7.2 or newer. Works together with
[Math](https://github.com/prituladima/dimka-4-invest/tree/master/notebook-plugins/math) and [Graph](https://github.com/prituladima/dimka-4-invest/tree/master/notebook-plugins/graph).

The cells are the same as those of [jetbrains-plugins/excalidraw](https://github.com/prituladima/dimka-4-invest/tree/master/jetbrains-plugins/excalidraw), the plugin for
IntelliJ IDEA and other JetBrains IDEs: a notebook can be edited with both.

## How to install
In the `environment.yml` of a conda environment:

```yaml
name: notebooks
channels:
  - conda-forge
dependencies:
  - python=3.13
  - jupyterlab>=4.2
  - nodejs>=20        # builds the extension
  - git
  - pip
  - pip:
      - git+https://github.com/prituladima/dimka-4-invest#subdirectory=notebook-plugins/excalidraw
```

```
conda env create -f environment.yml
conda activate notebooks
jupyter lab
```

Or in an environment that has JupyterLab, Node.js 20 or newer, and Git:

```
pip install "git+https://github.com/prituladima/dimka-4-invest#subdirectory=notebook-plugins/excalidraw"
```

`pip uninstall notebook-excalidraw` removes it; the notebooks stay readable.

## How it is stored
A cell is a Markdown cell with
- an HTML comment with the JSON of an `.excalidraw` file, to be read in a git diff,
- a picture of it, attached to the cell, so that GitHub and others without the extension show it.

## How to build
Needs Node.js 20 or newer and Python 3.9 or newer.

```
python -m venv .venv && . .venv/bin/activate
pip install build jupyterlab
npm install
npm test
python -m build --wheel      # makes dist/notebook_excalidraw-0.3.0-py3-none-any.whl
```

- `src/` is the extension; `src/kind.js` has what is special about Excalidraw, the rest is the same in all three extensions.
  `src/file.js` opens .excalidraw files.
- `web/` is the editor, a page in an iframe. It is developed in
  [jetbrains-plugins/excalidraw](https://github.com/prituladima/dimka-4-invest/tree/master/jetbrains-plugins/excalidraw): `npm run sync-web` copies it from there.
- After a change delete `notebook_excalidraw/labextension`, or run `npm run build`, before making the `.whl`: it is not built again
  when it is there.

## License
Copyright (c) 2026 Dmytro Prytula. [MIT License](LICENSE): use it for anything, but keep the copyright notice with
this name in every copy.

Excalidraw, the other libraries and the fonts in the extension belong to their authors and keep their own licences. The
build collects them into `page/THIRD_PARTY_LICENSES.txt`.
