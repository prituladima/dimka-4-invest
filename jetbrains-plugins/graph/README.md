# Graph for Jupyter - JetBrains plugin

Free and open source ([MIT License](LICENSE)).

Adds a **Graph** button next to Code, Markdown and SQL under every cell of a Jupyter notebook: graphs of vertices and edges,
written as text or drawn with the mouse. Inspired by the [graph editor of CS Academy](https://csacademy.com/app/graph_editor/),
which this plugin is not affiliated with.

![A directed graph open inside a notebook](how_does_it_look.png)

Works offline. Needs IntelliJ IDEA 2026.2 or 2026.3 with the Jupyter plugin. Works together with
[jetbrains-plugins/excalidraw](https://github.com/prituladima/dimka-4-invest/tree/master/jetbrains-plugins/excalidraw) and
[jetbrains-plugins/math](https://github.com/prituladima/dimka-4-invest/tree/master/jetbrains-plugins/math).

**.graph files** open in the same editor, one graph in a file; **File | New | Graph** makes one. The text of the file is in the
**Text** tab at the bottom of the editor.

## The text
Every line is one of these. Names and weights are numbers or any words without spaces.

| line | meaning |
|---|---|
| `from to weight` | an edge with a weight: `1 2 10`, `Kyiv Lviv 540km` |
| `from to` | an edge |
| `vertex` | a vertex, also without edges |

**Undirected / Directed** is above the text. Several edges between the same vertices, and from a vertex to itself, are fine.

## The mouse
- **Move**: drag a vertex, and it stays where you put it; the others do not move. Drag the background to move everything, and
  use the wheel to zoom. Double click a vertex to rename it, an edge to change its weight, the background to add a vertex.
- **Draw**: click to add a vertex, drag from one vertex to another to add an edge.
- **Delete**: click a vertex or an edge.

The text and the drawing always show the same graph. **Springs**, **Circle** and **Tree** arrange all vertices; with **Live
springs** the others follow when you pull one. Ctrl+Z works for everything.

Click another cell, ✓ in the cell's toolbar, or press Shift+Enter to finish; click the cell to edit it.

## How to build
```sh
./gradlew build buildPlugin    # Windows: gradlew.bat build buildPlugin
```
The first build downloads Node.js into `.gradle/`, to bundle and test the web part.

## How to install
Settings | Plugins | ⚙ | Install Plugin from Disk, and choose `build/distributions/jetbrains_notebook_graph-<version>.zip`.

## How cells are stored
A Graph cell is a Markdown cell in the notebook, there are no other files: an HTML comment with the graph,
which the plugin edits, and for people without the plugin a PNG and a line that names this plugin. The comment has the lines of
the graph as you wrote them, and the places of the vertices, to be read in a git diff:

```
directed
graph:
  1 2 10
  Kyiv Lviv 540km
places:
  1 -120 40
  2 0 35 pinned
```

A **.graph** file has only the lines of the graph, from `directed` or `undirected` on, without the comment around them and
without a picture. It is the same in all the programs below.

## Code
| | |
|---|---|
| `web/src/graph.js` | the text of a graph, and changes to it |
| `web/src/layout.js` | where the vertices go |
| `web/src/draw.js`, `picture.js` | draws a graph, on the screen and as the picture of a cell |
| `web/src/editor.js`, `main.js` | the editor in the IDE's browser |
| `InsertGraphCellAction` | the button |
| `GraphCellFactory`, `GraphCellView`, `GraphPanel` | the cell: a picture, or the editor |
| `GraphBrowser` | the browser, one per notebook, and the messages to and from the page |
| `GraphText` | the scene as cell text |
| `GraphFileEditor`, `GraphFileEditorProvider`, `GraphFileType`, `NewGraphFileAction` | .graph files |

The Jupyter plugin has no public API for this, so the plugin uses its internal classes and is limited to 2026.2 and 2026.3
(`pluginUntilBuild` in `gradle.properties`). For a new IDE version, update the versions there, build, and try it out.

## JupyterLab
[notebook-plugins/graph](https://github.com/prituladima/dimka-4-invest/tree/master/notebook-plugins/graph) is the same for JupyterLab and Jupyter Notebook. The
cells are the same too: a notebook can be edited with both. .graph files open there and in
[VS Code](https://github.com/prituladima/dimka-4-invest/tree/master/vscode-plugins/graph) as well.

## License
Copyright (c) 2026 Dmytro Prytula. [MIT License](LICENSE): use it for anything, but keep the copyright notice with
this name in every copy.
