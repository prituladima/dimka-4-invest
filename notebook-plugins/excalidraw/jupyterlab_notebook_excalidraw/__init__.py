# Copyright (c) 2026 Dmytro Prytula
# SPDX-License-Identifier: MIT
"""Excalidraw drawings in the cells of a Jupyter notebook: an extension for JupyterLab and Jupyter Notebook."""

__version__ = "0.2.2"


def _jupyter_labextension_paths():
    return [{"src": "labextension", "dest": "jupyterlab-notebook-excalidraw"}]
