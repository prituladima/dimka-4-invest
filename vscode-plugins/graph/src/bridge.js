// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

// Runs first in the page of web/: connects it to renderer.js, which has made the frame it is in.
{
  const { theme, options, fonts, receive } = window.frameElement.notebookHost;
  const { parent } = window;
  window.sendToIde = receive;
  window.ideTheme = theme;
  window.ideOptions = options;
  // Files are given to the page of the notebook only.
  window.fetch = (resource, init) => parent.fetch(typeof resource === "string" ? new URL(resource, document.baseURI).href : resource, init);
  for (const { family, data, descriptors } of fonts) document.fonts.add(new FontFace(family, data, descriptors));
}
