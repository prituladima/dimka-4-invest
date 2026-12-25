# Math for Jupyter - JetBrains plugin

Free and open source ([MIT License](LICENSE)).

Adds a **Math** button next to Code, Markdown and SQL under every cell of a Jupyter notebook. Formulas look like formulas
while you type them, without TeX, and can be drawn right away.

![A surface, an arrow and a see-through solid in 3D, open inside a notebook](how_does_it_look.png)

A new cell asks what it is for:

- **2D**: formulas with a graph of the plane
- **3D**: formulas with surfaces, curves and points that can be turned
- **No graph**: formulas and their values

It looks like the rest of the IDE, in light and dark themes.

Click another cell, ✓ in the cell's toolbar, or press Shift+Enter to finish; click the cell (or press Enter) to edit it.
Works offline. Needs IntelliJ IDEA 2026.2 or 2026.3 with the Jupyter plugin. Works together with
[jetbrains-plugins/excalidraw](https://github.com/prituladima/dimka-4-invest/tree/master/jetbrains-plugins/excalidraw): cells of both can be mixed.

## What to type
| type | get |
|---|---|
| `/` | a fraction |
| `sqrt`, `cbrt`, `nthroot` | roots |
| `^`, `_` | a power, an index |
| `int`, `sum`, `prod` | ∫ ∑ ∏ with limits; ↑ and ↓ move between them |
| `infinity` or `inf`, `pi`, `theta`, `alpha` ... | ∞ π θ α |
| `<=`, `>=`, `~` | ≤ ≥ ∼ |
| `d/dx`, `partial/partialx`, `df/dx`, `f'(x)` | derivatives; type on after `d/dx`, the cursor leaves the fraction by itself |
| `[[1,2],[3,4]]`, `matrix` or **▦ Matrix** | a matrix; Tab goes to the next place |
| `cases` | a function in pieces; also `{x<0: 1, x>0: 2}` |

→ or Space leaves a fraction, a root or a power. Enter adds a formula. The **?** button shows examples.

**α Letter** has the Greek alphabet and other signs to click; typing `alpha` or `partial` works too. **Export** copies the whole
cell as LaTeX for a document with `amsmath` and `amssymb`, and ⧉ beside a formula copies just that formula.

For a name without a value, such as `a` in `y=ax`, the cell offers to add a **slider** or a **value**: a number, a point, a
list, a matrix or another formula.

## Settings
The ⚙ button at the top right has for each axis from where to where it reaches, the **step** between its numbers (such as `2`
or `pi/2`; empty is automatic), and whether it is **normal or logarithmic**. A step of a logarithmic axis is what the next
number is multiplied with: 10 is for 1, 10, 100. Further there are a **rectangular or polar** grid, which needs normal x and y
axes, **radians or degrees**, and **real or complex** numbers.

With complex numbers `√−4` is `2i`, and in 2D a complex number is a point of the plane. In 3D the grid beside it turns the graph to the view from the top, and the cube back to the last one that was not from the top; the wheel zooms inside the cube, and Ctrl + wheel changes the size of the cube itself. **Use GPU** draws 3D graphs with the
graphics card; without one, or when it fails, the processor does it.

A click on the coloured dot of a formula hides it; a right click opens its colours and, for surfaces, **Transparent**.

## What it can draw and calculate
- 2D: `y=...`, `x=...`, `r=...` of θ, equations such as `x^2+y^2=9`, inequalities, points, curves `(cos t, sin t)`,
  lists `[1...5]`, limits such as `y=x^2{0<x<2}`
- 3D: `z=...`, `x=...`, `y=...`, equations such as `x^2+y^2+z^2=9`, inequalities such as `x^2+y^2+z^2<=9`
  or `0<z<4-x^2-y^2` as see-through solids, points, curves of `t`, surfaces of `u` and `v`
- let go of a 3D graph while you turn it, and it goes on turning until you press it
- leave a cell while a slider is playing or a 3D graph is turning, and it is stored as an animated GIF: 5 seconds there and 5 back;
  it takes a few seconds, while you can go on
- `a=1` gets a slider that can be played; points can be dragged; press a curve to read its coordinates, and select it to see
  zeros, extrema and intersections
- matrices: `AB`, `inv(A)`, `transpose(A)`, `A[1,2]`, `det`, `trace`, `rank`, `rref`, `eigenvalues`, `identity(3)`, `dot`, `cross`;
  a 3×1 matrix is drawn as an arrow from (0, 0, 0) in 3D, and a 2×1 one from (0, 0) in 2D
- `e^A`, `exp(A)` and `2^A` of a square matrix; `a·b` of two columns, sums, derivatives and integrals of matrices; and a column that
  depends on `t` is a curve, such as `e^{At}p`
- `segment(a, b)`: a line without an arrow between two 3×1 matrices, or two 2×1 ones in 2D; `len(s)` is its length
- norms `||v||_2`, also with 1, ∞ or any other number below; of a matrix with 1, 2 (the largest singular value), ∞, F (Frobenius)
  and * (the sum of the singular values)
- derivatives by any variable, also second and mixed ones; `dy/dx` uses the row with `y=...`
- functions `f(x)=...`, derivatives, definite integrals, sums, statistics of lists, and regression: `y_1 ~ m x_1 + b`

Calculations are numeric: there is no symbolic algebra, and there are no infinite sums.

## Deep learning
Everything here takes matrices; a place is a matrix with one column, `p=[[4],[2]]`. A function comes from another row, `f(x,y)=...` or
`f(w)=w^TAw`, and is given by its name.

| | |
|---|---|
| on each entry | `relu`, `sigmoid`, `gelu`, `silu`, `softplus`, and `A odot B` |
| on each row, or on a list or a column | `softmax(z)`, `softmax(z, temperature)`, `logsumexp(z)`, `entropy(p)`, `crossentropy(p, q)`, `kl(p, q)` (natural logarithm) |
| derivatives | `grad(f, p)` or `nabla f(p)`, `hessian(f, p)`, `jacobian(F, p)` |
| optimizers | `descent(f, p, rate, steps)`, `momentum(f, p, rate, 0.9, steps)`, `adam(f, p, rate, steps)`; `iterate(F, p, steps)` repeats any `F` |
| drawing them | the result of these is drawn as a path; `path(P, f)` puts it on the surface `z=f(x,y)`; `f(x,y)=[1,2,5]` draws the lines where `f` has these values; `arrow(a, b)`; `heatmap(A)` in 2D |
| factorizations | `U,S,V=svd(A)`, `Q,R=qr(A)`, `cholesky(A)`, `eigenvectors(A)`, `singularvalues(A)`, `lowrank(A, k)`, `pseudo_inv(A)` or `pinv(A)`, `cond(A)` |
| functions of matrices | `e^A`, `sqrt(A)`, `ln(A)`, `A^{-1/2}`: not entry by entry |
| the rest | `randn(rows, columns, seed)`, `gauss(x, mean, variance)` or with matrices `gauss(x, mean, covariance)`, `conv(A, kernel, stride, padding)` without turning the kernel around |

`A = U S V^T`: `svd` gives `V`, not `V^T`. The **?** in the editor has an example for each of these functions, and they are notebooks in
[`examples/functions`](examples/functions) too. `heatmap(A, p)` puts the picture at `p`; a matrix with lists in it, such as
`[[k],[k^2]]` with `k=[1...5]`, is a list of matrices.

## Examples
[`examples`](examples) has notebooks with one Math cell each: `basics`, `functions` and `deep_learning` show what there is, `animations` has sliders
that are playing, and the other folders are graphs from calculus, linear algebra and probability. They are readable on GitHub, and can be changed with the plugin.

## How to build
```sh
./gradlew build buildPlugin    # Windows: gradlew.bat build buildPlugin
```
The first build downloads Node.js into `.gradle/`, to bundle and test the web part.

## How to install
Settings | Plugins | ⚙ | Install Plugin from Disk, and choose
`build/distributions/jetbrains_notebook_math_WYSIWYG-<version>.zip`.

## How cells are stored
A Math cell is a Markdown cell in the notebook, there are no other files:

- an HTML comment with the formulas in LaTeX and the settings, which the plugin edits; to be read in a git diff:
  ```
  mode: 3d
  view 3d: turn=0.2 tilt=0.74 scale=1 x=-5..5 y=-5..5 z=-5..5
  formula: z=\sin x\cos y
    color: #d0433b
  ```
  Cells of versions before 0.5 are packed; they change to this when they are edited;
- for people without the plugin, on GitHub, in JupyterLab or elsewhere: the formulas as `$$...$$`, or a PNG with the graph,
  and a line that names this plugin. The PNG of a 3D graph has a second picture for dark themes in it (`web/src/png.js`).

## Code
| | |
|---|---|
| `web/src/latex.js`, `engine.js` | read formulas and calculate |
| `web/src/functions.js`, `complex.js`, `matrix.js`, `learning.js` | the numeric functions |
| `web/src/plot2d.js`, `graph.js` | the plane, and what the mouse does in a graph |
| `web/src/plot3d.js`, `raster3d.js`, `gpu3d.js` | space: what there is to draw, drawing it with the processor and with the graphics card |
| `web/src/examples.js` | an example for each function, for the help and for `examples/functions` |
| `web/src/editor.js`, `main.js`, `keys.js` | the editor in the IDE's browser; the formula fields are [MathLive](https://github.com/arnog/mathlive) |
| `web/src/picture.js`, `png.js`, `dark.js` | the picture of a cell, and the colours of 3D graphs in dark themes |
| `InsertMathCellAction` | the button |
| `MathCellFactory`, `MathCellView`, `MathPanel` | the cell: a picture, or the editor |
| `MathBrowser` | the browser, one per notebook, and the messages to and from the page |
| `MathText` | the scene as cell text |

The Jupyter plugin has no public API for this, so the plugin uses its internal classes and is limited to 2026.2 and 2026.3
(`pluginUntilBuild` in `gradle.properties`). For a new IDE version, update the versions there, build, and try it out.

## JupyterLab
[notebook-plugins/math](https://github.com/prituladima/dimka-4-invest/tree/master/notebook-plugins/math) is the same for JupyterLab and Jupyter Notebook. The
cells are the same too: a notebook can be edited with both.

## License
Copyright (c) 2026 Dmytro Prytula. [MIT License](LICENSE): use it for anything, but keep the copyright notice with
this name in every copy.

MathLive and the fonts in the plugin belong to their authors and keep their own licences. The build collects them into
`math/THIRD_PARTY_LICENSES.txt` inside the plugin's jar.
