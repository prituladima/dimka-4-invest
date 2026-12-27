// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

// Runs first in the page of web/ when it shows a .graph file in a webview: connects it to file-editor.js, which calls
// window.graph.* with messages {call, args}.
{
  const host = acquireVsCodeApi();
  window.sendToIde = (message) => host.postMessage(JSON.parse(message));
  window.ideTheme = JSON.parse(document.documentElement.dataset.theme);
  window.addEventListener("message", ({ data }) => {
    if (data?.call && window.graph?.[data.call]) window.graph[data.call](...data.args);
  });
}
