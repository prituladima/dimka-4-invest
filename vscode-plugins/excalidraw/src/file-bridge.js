// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

// Runs first in the page of web/ when it shows an .excalidraw file in a webview: connects it to file-editor.js, which
// calls window.drawing.* with messages {call, args}.
{
  const host = acquireVsCodeApi();
  window.sendToIde = (message) => host.postMessage(JSON.parse(message));
  window.addEventListener("message", ({ data }) => {
    if (data?.call && window.drawing?.[data.call]) window.drawing[data.call](...data.args);
  });
  window.EXCALIDRAW_ASSET_PATH = document.baseURI;  // where the fonts are
}
