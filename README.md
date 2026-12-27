# dimka-4-invest

Free and open source tools for notebooks and Python, by Dmytro Prytula. All of them are here: those for JetBrains IDEs in
[`jetbrains-plugins`](jetbrains-plugins), those for JupyterLab in [`notebook-plugins`](notebook-plugins), and those for
Visual Studio Code in [`vscode-plugins`](vscode-plugins):

| | JetBrains IDEs | JupyterLab and Jupyter Notebook | VS Code |
|---|---|---|---|
| **Excalidraw**: drawings in the cells of a notebook, and .excalidraw files | [excalidraw](jetbrains-plugins/excalidraw) | [excalidraw](notebook-plugins/excalidraw) | [excalidraw](vscode-plugins/excalidraw) |
| **Math**: formulas without TeX, with 2D and 3D graphs | [math](jetbrains-plugins/math) | [math](notebook-plugins/math) | [math](vscode-plugins/math) |
| **Graph**: vertices and edges, written as text or drawn, and .graph files | [graph](jetbrains-plugins/graph) | [graph](notebook-plugins/graph) | [graph](vscode-plugins/graph) |
| **Cobra torch**: conda environments, GPU and CUDA versions, system monitor | [cobra_torch](jetbrains-plugins/cobra_torch) | | |
| **File recorder**: how a file changes while you work on it, every 10 seconds | [file_recorder](jetbrains-plugins/file_recorder) | | |

The cells are the same in all these programs: a notebook can be edited in an IDE, then in JupyterLab or VS Code, and back. On GitHub, and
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
      - git+https://github.com/prituladima/dimka-4-invest#subdirectory=notebook-plugins/excalidraw
      - git+https://github.com/prituladima/dimka-4-invest#subdirectory=notebook-plugins/math
      - git+https://github.com/prituladima/dimka-4-invest#subdirectory=notebook-plugins/graph
```

```
conda env create -f environment.yml
conda activate notebooks
jupyter lab
```

Or one of them with pip, which needs git, Node.js, and about 1 GB for temporary files while it installs:

```
pip install "git+https://github.com/prituladima/dimka-4-invest#subdirectory=notebook-plugins/math"
```

## JetBrains IDEs
For IntelliJ IDEA 2026.2 and 2026.3. Build the one you want, here Math, with Java 25 installed:

```
git clone https://github.com/prituladima/dimka-4-invest
cd dimka-4-invest/jetbrains-plugins/math
./gradlew buildPlugin    # Windows: gradlew.bat buildPlugin
```

Then Settings | Plugins | ⚙ | **Install Plugin from Disk…**, and choose the zip in `build/distributions`. More is in the README of
each folder.

## Visual Studio Code
With Node.js 20 or newer, here for Math:

```
git clone https://github.com/prituladima/dimka-4-invest
cd dimka-4-invest/vscode-plugins/math
npm install
npm run package
code --install-extension dist/notebook-math-0.1.0.vsix
```

## License
Copyright (c) 2026 Dmytro Prytula. [MIT License](LICENSE): use it for anything, but keep the copyright notice with
this name in every copy. This is for all the projects above; each has its own licence file, also for what it includes from others.
