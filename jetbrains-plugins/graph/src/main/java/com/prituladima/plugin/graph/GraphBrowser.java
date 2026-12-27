// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.graph;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.intellij.ide.BrowserUtil;
import com.intellij.ide.IdeEventQueue;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.editor.colors.EditorColorsManager;
import com.intellij.openapi.editor.colors.EditorColorsListener;
import com.intellij.openapi.editor.ex.util.EditorUtil;
import com.intellij.openapi.editor.impl.EditorImpl;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.util.Key;
import com.intellij.openapi.util.SystemInfo;
import com.intellij.ui.ColorUtil;
import com.intellij.ui.jcef.JBCefApp;
import com.intellij.ui.jcef.JBCefBrowser;
import com.intellij.ui.jcef.JBCefBrowserBase;
import com.intellij.ui.jcef.JBCefJSQuery;
import com.intellij.ui.jcef.utils.JBCefLocalRequestHandler;
import com.intellij.ui.jcef.utils.JBCefStreamResourceHandler;
import org.cef.CefSettings;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefFrame;
import org.cef.handler.CefDisplayHandlerAdapter;
import org.cef.handler.CefLifeSpanHandlerAdapter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import java.awt.AWTEvent;
import java.awt.Color;
import java.awt.Component;
import java.awt.KeyboardFocusManager;
import java.awt.event.KeyEvent;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * The browser with the graph editor, see web/src/main.js. The Graph cells of a notebook editor share one,
 * and at most one of them is open in it: a browser takes over 100 MB. It starts when a cell is opened, not with the
 * notebook. An editor of a .graph file has one of its own. EDT only.
 */
final class GraphBrowser implements Disposable {
  /** What is edited in the browser: the graph of a cell, or a file. */
  interface Graph extends Disposable {
    /** The graph was edited: the text to store, {@link GraphText#EMPTY_SCENE} for an empty graph of a cell. */
    void sceneChanged(@NotNull String scene);

    /** The picture of a cell's graph, null when it is empty; files have none. */
    default void pictureReady(@Nullable String base64Png) {
    }

    /** The user is done with it, or another graph is opened in the browser. */
    void finish();

    /** The text cannot be read, such as with the marks of a merge conflict: nothing was opened. */
    default void broken() {
      finish();
    }
  }

  private static final Logger LOG = Logger.getInstance(GraphBrowser.class);
  private static final Key<GraphBrowser> KEY = Key.create("com.prituladima.graph.browser");
  private static final String HOST = "graph.localhost";
  private static final String RESOURCES = "/graph/";

  /** What the editor does with Ctrl (Cmd on macOS); the other shortcuts stay with the IDE. */
  private static final Set<Integer> CTRL_KEYS = Set.of(
    KeyEvent.VK_A, KeyEvent.VK_C, KeyEvent.VK_V, KeyEvent.VK_X, KeyEvent.VK_Y, KeyEvent.VK_Z, KeyEvent.VK_ENTER,
    KeyEvent.VK_BACK_SPACE, KeyEvent.VK_DELETE, KeyEvent.VK_LEFT, KeyEvent.VK_RIGHT, KeyEvent.VK_HOME, KeyEvent.VK_END);
  private static final Set<Integer> CTRL_SHIFT_KEYS = Set.of(
    KeyEvent.VK_Z, KeyEvent.VK_LEFT, KeyEvent.VK_RIGHT, KeyEvent.VK_HOME, KeyEvent.VK_END);

  /** Of the editor around the graphs, for style.css. */
  private final Supplier<Color> background;
  private final JBCefBrowser browser;
  private final JBCefJSQuery messages;
  /** Calls made before the page has loaded; null once it has. */
  private List<String> waiting = new ArrayList<>();
  /** The views that are open or were, by the id the page knows them by. */
  private final Map<String, Graph> views = new HashMap<>();
  private Graph openView;
  private int lastId;
  private boolean disposed;
  /** It loads the page when it is shown for the first time, or before that when a picture is needed. */
  private boolean started;

  static boolean isSupported() {
    return JBCefApp.isSupported();
  }

  static @NotNull GraphBrowser of(@NotNull EditorImpl editor) {
    GraphBrowser existing = editor.getUserData(KEY);
    if (existing != null) return existing;
    GraphBrowser created = new GraphBrowser(editor::getBackgroundColor);
    editor.putUserData(KEY, created);
    EditorUtil.disposeWithEditor(editor, created);
    return created;
  }

  /** A browser for one file, closed with its editor. */
  static @NotNull GraphBrowser forFile(@NotNull Disposable editor) {
    GraphBrowser created = new GraphBrowser(() -> EditorColorsManager.getInstance().getGlobalScheme().getDefaultBackground());
    Disposer.register(editor, created);
    return created;
  }

  private GraphBrowser(Supplier<Color> background) {
    this.background = background;
    browser = JBCefBrowser.createBuilder().setOffScreenRendering(true).setEnableOpenDevToolsMenuItem(false).build();
    Disposer.register(this, browser);
    messages = JBCefJSQuery.create((JBCefBrowserBase)browser);
    messages.addHandler(message -> {
      ApplicationManager.getApplication().invokeLater(() -> receive(message));
      return null;
    });
    browser.getJBCefClient().addRequestHandler(resources(), browser.getCefBrowser());
    browser.getJBCefClient().addLifeSpanHandler(new CefLifeSpanHandlerAdapter() {
      @Override
      public boolean onBeforePopup(CefBrowser cef, CefFrame frame, String url, String name) {
        if (url != null && (url.startsWith("https://") || url.startsWith("http://"))) BrowserUtil.browse(url);
        return true;  // no browser windows of its own
      }
    }, browser.getCefBrowser());
    browser.getJBCefClient().addDisplayHandler(new CefDisplayHandlerAdapter() {
      @Override
      public boolean onConsoleMessage(CefBrowser cef, CefSettings.LogSeverity level, String text, String source, int line) {
        if (level == CefSettings.LogSeverity.LOGSEVERITY_ERROR) LOG.warn("Graph: " + text + " (" + source + ":" + line + ")");
        return false;
      }
    }, browser.getCefBrowser());
    browser.getComponent().setBackground(background.get());  // not a white flash in a dark IDE
    browser.loadURL("https://" + HOST + "/index.html");

    ApplicationManager.getApplication().getMessageBus().connect(this).subscribe(EditorColorsManager.TOPIC, (EditorColorsListener)scheme ->
      ApplicationManager.getApplication().invokeLater(() -> {
        if (disposed) return;
        browser.getComponent().setBackground(background.get());
        call("setTheme", theme());
      }));
    IdeEventQueue.getInstance().addDispatcher((IdeEventQueue.NonLockedEventDispatcher)this::dispatchKey, this);
  }

  // ---- the page --------------------------------------------------------------------------------------

  /** The colours of the editor, for style.css. */
  private JsonObject theme() {
    Color background = this.background.get();
    JsonObject theme = new JsonObject();
    theme.addProperty("dark", ColorUtil.isDark(background));
    theme.addProperty("background", ColorUtil.toHtmlColor(background));
    return theme;
  }

  private JBCefLocalRequestHandler resources() {
    JBCefLocalRequestHandler handler = new JBCefLocalRequestHandler("https", HOST);
    String bridge = "window.sendToIde = (message) => { " + messages.inject("message") + " }; window.ideTheme = " + theme() + ";";
    handler.addResource("bridge.js", () -> serve("bridge.js", new ByteArrayInputStream(bridge.getBytes(StandardCharsets.UTF_8))));
    for (String file : resourceList()) {
      handler.addResource(file, () -> serve(file, GraphBrowser.class.getResourceAsStream(RESOURCES + file)));
    }
    return handler;
  }

  private JBCefStreamResourceHandler serve(String file, InputStream content) {
    String type = switch (file.substring(file.lastIndexOf('.') + 1)) {
      case "html" -> "text/html";
      case "js" -> "text/javascript";
      case "css" -> "text/css";
      case "woff2" -> "font/woff2";
      default -> "application/octet-stream";
    };
    return new JBCefStreamResourceHandler(content, type, this, Map.of());
  }

  private static List<String> resourceList() {
    try (InputStream list = GraphBrowser.class.getResourceAsStream(RESOURCES + "files.txt")) {
      if (list == null) throw new IllegalStateException("The plugin was built without web/");
      return new String(list.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
    }
    catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** Calls window.graph.{@code function} in the page, once it has loaded. */
  private void call(String function, JsonElement... arguments) {
    if (disposed) return;
    StringBuilder code = new StringBuilder("window.graph.").append(function).append('(');
    for (int i = 0; i < arguments.length; i++) {
      if (i > 0) code.append(", ");
      code.append(arguments[i]);
    }
    code.append(");");
    if (waiting != null) waiting.add(code.toString());
    else execute(code.toString());
  }

  private void execute(String code) {
    browser.getCefBrowser().executeJavaScript(code, "https://" + HOST + "/ide.js", 0);
  }

  private void receive(String json) {
    if (disposed) return;
    JsonObject message = JsonParser.parseString(json).getAsJsonObject();
    String type = message.get("type").getAsString();
    if (type.equals("ready")) {
      List<String> calls = waiting;
      waiting = null;
      if (calls != null) calls.forEach(this::execute);
      return;
    }
    Graph view = views.get(message.get("id").getAsString());
    if (view == null) return;
    switch (type) {
      case "changed" ->
        view.sceneChanged(message.get("empty").getAsBoolean() ? GraphText.EMPTY_SCENE : message.get("scene").getAsString());
      case "done" -> {
        if (view == openView) view.finish();
      }
      case "broken" -> {
        // Such as with the marks of a merge conflict: it stays as it is, to be corrected as text.
        LOG.warn("Cannot read the graph: " + message.get("problem").getAsString());
        if (view == openView) view.broken();
      }
      case "picture" -> {
        JsonElement png = message.get("png");
        view.pictureReady(png.isJsonNull() ? null : png.getAsString());
      }
      default -> LOG.warn("Unknown message: " + type);
    }
  }

  // ---- scenes ----------------------------------------------------------------------------------------

  /** Opens the scene of a cell, closing the one that is open, and returns the editor to show in the cell. */
  @NotNull JComponent open(@NotNull Graph view, @NotNull String scene) {
    return open(view, scene, false);
  }

  /** The same for the text of a .graph file. */
  @NotNull JComponent openFile(@NotNull Graph view, @NotNull String text) {
    return open(view, text, true);
  }

  private JComponent open(Graph view, String text, boolean asFile) {
    started = true;
    if (openView != null && openView != view) openView.finish();
    openView = view;
    call("open", new JsonPrimitive(idOf(view)), new JsonPrimitive(text), new JsonPrimitive(asFile));
    return browser.getComponent();
  }

  /** Closes the scene of a cell. Edits the page has not reported yet still arrive. Returns whether it had the focus. */
  boolean close(@NotNull Graph view) {
    if (openView != view) return false;
    openView = null;
    call("close");
    return isFocused();
  }

  private boolean isFocused() {
    Component focused = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
    return focused != null && SwingUtilities.isDescendingFrom(focused, browser.getComponent());
  }

  /** Asks for the picture of a scene without opening it. */
  void requestPicture(@NotNull Graph view, @NotNull String scene) {
    if (!started) browser.createImmediately();  // it is not shown anywhere yet
    started = true;
    call("picture", new JsonPrimitive(idOf(view)), new JsonPrimitive(scene));
  }

  void requestFocus() {
    browser.getCefBrowser().getUIComponent().requestFocusInWindow();
  }

  private String idOf(Graph view) {
    for (Map.Entry<String, Graph> entry : views.entrySet()) {
      if (entry.getValue() == view) return entry.getKey();
    }
    String id = String.valueOf(++lastId);
    views.put(id, view);
    Disposer.register(view, () -> views.remove(id));
    return id;
  }

  // ---- keys ------------------------------------------------------------------------------------------

  /**
   * Sends keys pressed in the editor straight to it. Otherwise the IDE's shortcuts come first, and those of the notebook
   * around it apply: Delete, Ctrl+Z or D, D would change the notebook and not the graph.
   */
  private boolean dispatchKey(AWTEvent event) {
    if (openView == null || !(event instanceof KeyEvent key) || isForIde(key)) return false;
    if (!isFocused()) return false;
    // Not key.getComponent(): on Linux that is the IDE's window.
    KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner().dispatchEvent(key);
    return true;
  }

  private static boolean isForIde(KeyEvent key) {
    int code = key.getKeyCode();
    if (code >= KeyEvent.VK_F1 && code <= KeyEvent.VK_F12) return true;
    if (key.isAltGraphDown()) return false;
    if (key.isAltDown() && code != KeyEvent.VK_ALT) {
      // On a Mac, Option writes characters, such as "[" on a German keyboard, and moves by words.
      return !SystemInfo.isMac || key.isControlDown() || key.isMetaDown();
    }
    if (!key.isControlDown() && !key.isMetaDown() || key.getID() == KeyEvent.KEY_TYPED) return false;
    if (code == KeyEvent.VK_CONTROL || code == KeyEvent.VK_META || code == KeyEvent.VK_SHIFT) return false;
    return !(key.isShiftDown() ? CTRL_SHIFT_KEYS : CTRL_KEYS).contains(code);
  }

  @Override
  public void dispose() {
    disposed = true;
    views.clear();
    openView = null;
  }
}
