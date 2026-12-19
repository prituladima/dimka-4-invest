// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.math;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.intellij.ide.BrowserUtil;
import com.intellij.ide.IdeEventQueue;
import com.intellij.ide.util.PropertiesComponent;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.editor.colors.EditorColorsManager;
import com.intellij.openapi.editor.colors.EditorColorsListener;
import com.intellij.openapi.editor.ex.util.EditorUtil;
import com.intellij.openapi.editor.impl.EditorImpl;
import com.intellij.openapi.ide.CopyPasteManager;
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

import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import java.awt.AWTEvent;
import java.awt.Color;
import java.awt.Component;
import java.awt.KeyboardFocusManager;
import java.awt.datatransfer.StringSelection;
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

/**
 * The browser with the formula editor and the graphs, see web/src/main.js. The Math cells of a notebook editor share one,
 * and at most one of them is open in it: a browser takes over 100 MB. It starts when a cell is opened, not with the
 * notebook. EDT only.
 */
final class MathBrowser implements Disposable {
  private static final Logger LOG = Logger.getInstance(MathBrowser.class);
  private static final Key<MathBrowser> KEY = Key.create("com.prituladima.math.browser");
  private static final String HOST = "math.localhost";
  private static final String RESOURCES = "/math/";
  private static final int FRAMES_PER_SECOND = 60;
  private static final String GPU_OPTION = "com.prituladima.math.gpu";

  /** What the editor does with Ctrl (Cmd on macOS); the other shortcuts stay with the IDE. */
  private static final Set<Integer> CTRL_KEYS = Set.of(
    KeyEvent.VK_A, KeyEvent.VK_C, KeyEvent.VK_V, KeyEvent.VK_X, KeyEvent.VK_Y, KeyEvent.VK_Z, KeyEvent.VK_ENTER,
    KeyEvent.VK_BACK_SPACE, KeyEvent.VK_DELETE, KeyEvent.VK_LEFT, KeyEvent.VK_RIGHT, KeyEvent.VK_HOME, KeyEvent.VK_END);
  private static final Set<Integer> CTRL_SHIFT_KEYS = Set.of(
    KeyEvent.VK_Z, KeyEvent.VK_LEFT, KeyEvent.VK_RIGHT, KeyEvent.VK_HOME, KeyEvent.VK_END);

  private final JBCefBrowser browser;
  private final JBCefJSQuery messages;
  /** Calls made before the page has loaded; null once it has. */
  private List<String> waiting = new ArrayList<>();
  /** The views that are open or were, by the id the page knows them by. */
  private final Map<String, MathCellView> views = new HashMap<>();
  private MathCellView openView;
  private int lastId;
  private boolean disposed;
  /** It loads the page when it is shown for the first time, or before that when a picture is needed. */
  private boolean started;

  static boolean isSupported() {
    return JBCefApp.isSupported();
  }

  static @NotNull MathBrowser of(@NotNull EditorImpl editor) {
    MathBrowser existing = editor.getUserData(KEY);
    if (existing != null) return existing;
    MathBrowser created = new MathBrowser(editor);
    editor.putUserData(KEY, created);
    EditorUtil.disposeWithEditor(editor, created);
    return created;
  }

  private MathBrowser(EditorImpl editor) {
    browser = JBCefBrowser.createBuilder().setOffScreenRendering(true).setEnableOpenDevToolsMenuItem(false).build();
    Disposer.register(this, browser);
    messages = JBCefJSQuery.create((JBCefBrowserBase)browser);
    messages.addHandler(message -> {
      ApplicationManager.getApplication().invokeLater(() -> receive(message));
      return null;
    });
    browser.getJBCefClient().addRequestHandler(resources(editor), browser.getCefBrowser());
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
        if (level == CefSettings.LogSeverity.LOGSEVERITY_ERROR) LOG.warn("Math: " + text + " (" + source + ":" + line + ")");
        return false;
      }
    }, browser.getCefBrowser());
    browser.getComponent().setBackground(editor.getBackgroundColor());  // not a white flash in a dark IDE
    browser.loadURL("https://" + HOST + "/index.html");
    // The default is 30, which is not smooth when a 3D graph is turned. The builder has a method for it too, but that does nothing.
    browser.getCefBrowser().setWindowlessFrameRate(FRAMES_PER_SECOND);

    ApplicationManager.getApplication().getMessageBus().connect(this).subscribe(EditorColorsManager.TOPIC, (EditorColorsListener)scheme ->
      ApplicationManager.getApplication().invokeLater(() -> {
        if (editor.isDisposed()) return;
        browser.getComponent().setBackground(editor.getBackgroundColor());
        call("setTheme", theme(editor));
      }));
    IdeEventQueue.getInstance().addDispatcher((IdeEventQueue.NonLockedEventDispatcher)this::dispatchKey, this);
  }

  // ---- the page --------------------------------------------------------------------------------------

  /** What the user has chosen for all Math cells. */
  private static JsonObject options() {
    JsonObject options = new JsonObject();
    String gpu = PropertiesComponent.getInstance().getValue(GPU_OPTION);
    if (gpu != null) options.addProperty("gpu", Boolean.parseBoolean(gpu));
    return options;
  }

  /** The colours of the editor, for style.css. */
  private static JsonObject theme(EditorImpl editor) {
    Color background = editor.getBackgroundColor();
    JsonObject theme = new JsonObject();
    theme.addProperty("dark", ColorUtil.isDark(background));
    theme.addProperty("background", ColorUtil.toHtmlColor(background));
    return theme;
  }

  private JBCefLocalRequestHandler resources(EditorImpl editor) {
    JBCefLocalRequestHandler handler = new JBCefLocalRequestHandler("https", HOST);
    String bridge = "window.sendToIde = (message) => { " + messages.inject("message") + " }; window.ideTheme = " + theme(editor) + "; window.ideOptions = " + options() + ";";
    handler.addResource("bridge.js", () -> serve("bridge.js", new ByteArrayInputStream(bridge.getBytes(StandardCharsets.UTF_8))));
    for (String file : resourceList()) {
      handler.addResource(file, () -> serve(file, MathBrowser.class.getResourceAsStream(RESOURCES + file)));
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
    try (InputStream list = MathBrowser.class.getResourceAsStream(RESOURCES + "files.txt")) {
      if (list == null) throw new IllegalStateException("The plugin was built without web/");
      return new String(list.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
    }
    catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** Calls window.math.{@code function} in the page, once it has loaded. */
  private void call(String function, JsonElement... arguments) {
    if (disposed) return;
    StringBuilder code = new StringBuilder("window.math.").append(function).append('(');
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
    MathCellView view = views.get(message.get("id").getAsString());
    if (view == null) return;
    switch (type) {
      case "changed" -> {
        JsonElement markdown = message.get("markdown");
        view.sceneChanged(message.get("empty").getAsBoolean() ? MathText.EMPTY_SCENE : message.get("scene").getAsString(),
                          markdown.isJsonNull() ? null : markdown.getAsString());
      }
      case "height" -> {
        JsonElement height = message.get("height");
        if (view == openView) view.heightChanged(height.isJsonNull() ? null : height.getAsInt());
      }
      case "copy" -> CopyPasteManager.getInstance().setContents(new StringSelection(message.get("text").getAsString()));
      case "option" -> {
        if (message.get("name").getAsString().equals("gpu")) {
          PropertiesComponent.getInstance().setValue(GPU_OPTION, String.valueOf(message.get("value").getAsBoolean()));
        }
      }
      case "done" -> {
        if (view == openView) view.finish();
      }
      case "broken" -> {
        // Such as with the marks of a merge conflict: it stays as it is, to be corrected as text.
        LOG.warn("Cannot read the cell: " + message.get("problem").getAsString());
        if (view == openView) view.finish();
      }
      case "picture" -> {
        JsonElement png = message.get("png");
        if (png.isJsonNull() && message.has("more") && message.get("more").getAsBoolean()) return;  // an animation is to come
        view.pictureReady(png.isJsonNull() ? null : png.getAsString());
      }
      case "progress" -> {
        JsonElement text = message.get("text");
        view.progress(text.isJsonNull() ? null : text.getAsString());
      }
      default -> LOG.warn("Unknown message: " + type);
    }
  }

  // ---- scenes ----------------------------------------------------------------------------------------

  /** Opens the scene of a cell, closing the one that is open, and returns the editor to show in the cell. */
  @NotNull JComponent open(@NotNull MathCellView view, @NotNull String scene) {
    started = true;
    if (openView != null && openView != view) openView.finish();
    openView = view;
    call("open", new JsonPrimitive(idOf(view)), new JsonPrimitive(scene));
    return browser.getComponent();
  }

  /** Closes the scene of a cell. Edits the page has not reported yet still arrive. Returns whether it had the focus. */
  boolean close(@NotNull MathCellView view) {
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
  void requestPicture(@NotNull MathCellView view, @NotNull String scene) {
    if (!started) browser.createImmediately();  // it is not shown anywhere yet
    started = true;
    call("picture", new JsonPrimitive(idOf(view)), new JsonPrimitive(scene));
  }

  void requestFocus() {
    browser.getCefBrowser().getUIComponent().requestFocusInWindow();
  }

  private String idOf(MathCellView view) {
    for (Map.Entry<String, MathCellView> entry : views.entrySet()) {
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
   * around it apply: Delete, Ctrl+Z or D, D would change the notebook and not the formula.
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
