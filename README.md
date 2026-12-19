# dimka-4-invest

Free and open source tools for notebooks and Python, by Dmytro Prytula. Each has its own repository:

| | IntelliJ IDEA and other JetBrains IDEs | JupyterLab and Jupyter Notebook |
|---|---|---|
| **Excalidraw**: drawings in the cells of a notebook | [jetbrains_notebook_excalidraw](https://github.com/prituladima/jetbrains_notebook_excalidraw) | [jupyterlab_notebook_excalidraw](https://github.com/prituladima/jupyterlab_notebook_excalidraw) |
| **Math**: formulas without TeX, with 2D and 3D graphs | [jetbrains_notebook_math_WYSIWYG](https://github.com/prituladima/jetbrains_notebook_math_WYSIWYG) | [jupyterlab_notebook_math](https://github.com/prituladima/jupyterlab_notebook_math) |
| **Graph**: vertices and edges, written as text or drawn | [jetbrains_notebook_graph](https://github.com/prituladima/jetbrains_notebook_graph) | [jupyterlab_notebook_graph](https://github.com/prituladima/jupyterlab_notebook_graph) |
| **Cobra torch**: conda environments, GPU and CUDA versions, system monitor | [cobra_torch](https://github.com/prituladima/cobra_torch) | |

The cells are the same in both programs: a notebook can be edited in an IDE, then in JupyterLab, and back. On GitHub, and
for everyone without the plugins, they are pictures and formulas.

## JupyterLab with conda
Save this as `environment.yml`:

```yaml
name: notebooks
channels:
  - conda-forge
dependencies:
  - python=3.13
  - jupyterlab>=4.2
  - nodejs>=20        # builds the three extensions
  - git
  - pip
  - pip:
      - git+https://github.com/prituladima/jupyterlab_notebook_excalidraw
      - git+https://github.com/prituladima/jupyterlab_notebook_math
      - git+https://github.com/prituladima/jupyterlab_notebook_graph
```

```
conda env create -f environment.yml
conda activate notebooks
jupyter lab
```

## JetBrains IDEs
How to build and install each plugin is in the README of its repository.

## License
Copyright (c) 2026 Dmytro Prytula. [MIT License](LICENSE): use it for anything, but keep the copyright notice with
this name in every copy. This is for all the projects above; each has its own licence file, also for what it includes from others.
