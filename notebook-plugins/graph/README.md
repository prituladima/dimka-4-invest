# Graph for JupyterLab

Free and open source ([MIT License](LICENSE)).

Adds a **Graph** button to the toolbar of Jupyter notebooks: graphs of vertices and edges, written as text or drawn with the
mouse. Inspired by the [graph editor of CS Academy](https://csacademy.com/app/graph_editor/), which this is not affiliated with.

![Graph in JupyterLab](how_does_it_look.png)

- The button inserts a cell with a graph below the active one and opens it.
- Click the picture, or select the cell and press Enter, to edit it.
- Select another cell, or press **✓ Done**, to finish. Changes are stored in the notebook while you make them.
- A line of the text is `from to weight`, `from to`, or just `vertex`. More is in the
  [README of the IDE plugin](https://github.com/prituladima/dimka-4-invest/tree/master/jetbrains-plugins/graph#readme), which has the same editor.
- **.graph files** open in the same editor, one graph in a file. **File | New | Graph** makes one; **Open With | Editor** in the
  file browser shows the text.
- **Edit Graph Cell as Text** in the command palette (Ctrl + Shift + C) shows what is stored.

Works offline, with JupyterLab 4.2 or newer and Jupyter Notebook 7.2 or newer. Works together with
[Excalidraw](https://github.com/prituladima/dimka-4-invest/tree/master/notebook-plugins/excalidraw) and [Math](https://github.com/prituladima/dimka-4-invest/tree/master/notebook-plugins/math).

The cells are the same as those of [jetbrains-plugins/graph](https://github.com/prituladima/dimka-4-invest/tree/master/jetbrains-plugins/graph), the plugin for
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
      - git+https://github.com/prituladima/dimka-4-invest#subdirectory=notebook-plugins/graph
```

```
conda env create -f environment.yml
conda activate notebooks
jupyter lab
```

Or in an environment that has JupyterLab, Node.js 20 or newer, and Git:

```
pip install "git+https://github.com/prituladima/dimka-4-invest#subdirectory=notebook-plugins/graph"
```

`pip uninstall jupyterlab-notebook-graph` removes it; the notebooks stay readable.

## How it is stored
A cell is a Markdown cell with
- an HTML comment with the edges and the places of the vertices, to be read in a git diff,
- a picture of it, attached to the cell, so that GitHub and others without the extension show it.

## How to build
Needs Node.js 20 or newer and Python 3.9 or newer.

```
python -m venv .venv && . .venv/bin/activate
pip install build jupyterlab
npm install
npm test
python -m build --wheel      # makes dist/jupyterlab_notebook_graph-0.1.2-py3-none-any.whl
```

- `src/` is the extension; `src/kind.js` has what is special about Graph, the rest is the same in all three extensions.
- `web/` is the editor, a page in an iframe. It is developed in
  [jetbrains-plugins/graph](https://github.com/prituladima/dimka-4-invest/tree/master/jetbrains-plugins/graph): `npm run sync-web` copies it from there.
- After a change delete `jupyterlab_notebook_graph/labextension`, or run `npm run build`, before making the `.whl`: it is not built again
  when it is there.

## License
Copyright (c) 2026 Dmytro Prytula. [MIT License](LICENSE): use it for anything, but keep the copyright notice with
this name in every copy.
