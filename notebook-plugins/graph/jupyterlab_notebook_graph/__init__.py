# Copyright (c) 2026 Dmytro Prytula
# SPDX-License-Identifier: MIT
"""Graphs of vertices and edges, written as text or drawn with the mouse, in the cells of a Jupyter notebook: an extension for JupyterLab and Jupyter Notebook."""

__version__ = "0.1.2"


def _jupyter_labextension_paths():
    return [{"src": "labextension", "dest": "jupyterlab-notebook-graph"}]
