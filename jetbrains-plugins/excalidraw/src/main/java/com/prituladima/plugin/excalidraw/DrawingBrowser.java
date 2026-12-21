// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.excalidraw;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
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
import com.intellij.openapi.fileChooser.FileChooser;
import com.intellij.openapi.fileChooser.FileChooserDescriptor;
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.util.Key;
import com.intellij.openapi.util.SystemInfo;
import com.intellij.openapi.vfs.VirtualFile;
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
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.dnd.DnDConstants;
import java.awt.dnd.DropTarget;
import java.awt.dnd.DropTargetAdapter;
import java.awt.dnd.DropTargetDragEvent;
import java.awt.dnd.DropTargetDropEvent;
import java.awt.event.KeyEvent;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * The browser with Excalidraw, see web/src/main.jsx. The drawings of a notebook editor share one, and at most one
 * drawing is open in it: a browser takes over 100 MB. It starts when a drawing is opened, not with the notebook. An editor
 * of an .excalidraw file has one of its own. EDT only.
 */
final class DrawingBrowser implements Disposable {
  /** What is drawn in the browser: the drawing of a cell, or a file. */
  interface Drawing extends Disposable {
    /** The drawing was edited: the text to store, {@link DrawingText#EMPTY_SCENE} for an empty drawing of a cell. */
    void sceneChanged(@NotNull String scene);

    /** The picture of a cell's drawing, see {@link DrawingCellView#pictureReady}; files have none. */
    default void pictureReady(@Nullable String light, @Nullable String dark) {
    }

    /** Another drawing is opened in the browser. */
    void finish();

    /** The text cannot be read, such as with the marks of a merge conflict: nothing was opened. */
    default void broken(@NotNull String problem) {
      finish();
    }
  }

  private static final Logger LOG = Logger.getInstance(DrawingBrowser.class);
  private static final Key<DrawingBrowser> KEY = Key.create("excalidraw.browser");
  private static final String HOST = "excalidraw.localhost";
  private static final String RESOURCES = "/excalidraw/";
  private static final long MAX_FILE_BYTES = 30 * 1024 * 1024;

  /** What Excalidraw does with Ctrl (Cmd on macOS); the other shortcuts stay with the IDE. */
  private static final Set<Integer> CTRL_KEYS = Set.of(
    KeyEvent.VK_A, KeyEvent.VK_C, KeyEvent.VK_D, KeyEvent.VK_G, KeyEvent.VK_V, KeyEvent.VK_X, KeyEvent.VK_Y, KeyEvent.VK_Z,
    KeyEvent.VK_0, KeyEvent.VK_MINUS, KeyEvent.VK_EQUALS, KeyEvent.VK_PLUS, KeyEvent.VK_ADD, KeyEvent.VK_SUBTRACT,
    KeyEvent.VK_OPEN_BRACKET, KeyEvent.VK_CLOSE_BRACKET, KeyEvent.VK_ENTER, KeyEvent.VK_BACK_SPACE, KeyEvent.VK_DELETE,
    KeyEvent.VK_LEFT, KeyEvent.VK_RIGHT, KeyEvent.VK_UP, KeyEvent.VK_DOWN, KeyEvent.VK_HOME, KeyEvent.VK_END);
  private static final Set<Integer> CTRL_SHIFT_KEYS = Set.of(
    KeyEvent.VK_G, KeyEvent.VK_V, KeyEvent.VK_Z, KeyEvent.VK_OPEN_BRACKET, KeyEvent.VK_CLOSE_BRACKET,
    KeyEvent.VK_COMMA, KeyEvent.VK_PERIOD, KeyEvent.VK_LEFT, KeyEvent.VK_RIGHT, KeyEvent.VK_HOME, KeyEvent.VK_END);

  private final @Nullable Project project;
  /** The notebook or the file, beside which images are looked for first. */
  private final @Nullable VirtualFile file;
  /** Of the editor around the drawings: they are dark on a dark one. */
  private final Supplier<Color> background;
  private final JBCefBrowser browser;
  private final JBCefJSQuery messages;
  /** Calls made before the page has loaded; null once it has. */
  private List<String> waiting = new ArrayList<>();
  /** The views whose drawings are open or were, by the id the page knows them by. */
  private final Map<String, Drawing> views = new HashMap<>();
  private Drawing openView;
  /** Where the last image came from. */
  private static @Nullable VirtualFile lastFolder;
  private int lastId;
  private boolean disposed;
  /** It loads the page when it is shown for the first time, or before that when a picture is needed. */
  private boolean started;

  static boolean isSupported() {
    return JBCefApp.isSupported();
  }

  static @NotNull DrawingBrowser of(@NotNull EditorImpl editor) {
    DrawingBrowser existing = editor.getUserData(KEY);
    if (existing != null) return existing;
    DrawingBrowser created = new DrawingBrowser(editor.getProject(), editor.getVirtualFile(), editor::getBackgroundColor);
    editor.putUserData(KEY, created);
    EditorUtil.disposeWithEditor(editor, created);
    return created;
  }

  /** The browser of the editor of an .excalidraw file, disposed with it. */
  static @NotNull DrawingBrowser forFile(@NotNull Project project, @NotNull VirtualFile file, @NotNull Disposable parent) {
    DrawingBrowser created = new DrawingBrowser(project, file, () -> EditorColorsManager.getInstance().getGlobalScheme().getDefaultBackground());
    Disposer.register(parent, created);
    return created;
  }

  private DrawingBrowser(@Nullable Project project, @Nullable VirtualFile file, @NotNull Supplier<Color> background) {
    this.project = project;
    this.file = file;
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
        if (level == CefSettings.LogSeverity.LOGSEVERITY_ERROR) LOG.warn("Excalidraw: " + text + " (" + source + ":" + line + ")");
        return false;
      }
    }, browser.getCefBrowser());
    new DropTarget(browser.getComponent(), DnDConstants.ACTION_COPY, new ImageDrop());
    browser.loadURL("https://" + HOST + "/index.html");

    ApplicationManager.getApplication().getMessageBus().connect(this).subscribe(EditorColorsManager.TOPIC, (EditorColorsListener)scheme ->
      ApplicationManager.getApplication().invokeLater(() -> {
        if (!disposed) call("setDark", new JsonPrimitive(isDark()));
      }));
    IdeEventQueue.getInstance().addDispatcher((IdeEventQueue.NonLockedEventDispatcher)this::dispatchKey, this);
  }

  boolean isDark() {
    return ColorUtil.isDark(background.get());
  }

  // ---- the page --------------------------------------------------------------------------------------

  private JBCefLocalRequestHandler resources() {
    JBCefLocalRequestHandler handler = new JBCefLocalRequestHandler("https", HOST);
    String bridge = "window.sendToIde = (message) => { " + messages.inject("message") + " };";
    handler.addResource("bridge.js", () -> serve("bridge.js", new ByteArrayInputStream(bridge.getBytes(StandardCharsets.UTF_8))));
    for (String file : resourceList()) {
      handler.addResource(file, () -> serve(file, DrawingBrowser.class.getResourceAsStream(RESOURCES + file)));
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
    try (InputStream list = DrawingBrowser.class.getResourceAsStream(RESOURCES + "files.txt")) {
      if (list == null) throw new IllegalStateException("The plugin was built without web/");
      return new String(list.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
    }
    catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** Calls window.drawing.{@code function} in the page, once it has loaded. */
  private void call(String function, JsonElement... arguments) {
    if (disposed) return;
    StringBuilder code = new StringBuilder("window.drawing.").append(function).append('(');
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
    Drawing view = views.get(message.get("id").getAsString());
    if (view == null) return;
    switch (type) {
      case "changed" ->
        view.sceneChanged(message.get("empty").getAsBoolean() ? DrawingText.EMPTY_SCENE : message.get("scene").getAsString());
      case "broken" -> {
        // Such as with the marks of a merge conflict: it stays as it is, to be corrected as text.
        LOG.warn("Cannot read the drawing: " + message.get("problem").getAsString());
        if (view == openView) view.broken(message.get("problem").getAsString());
      }
      case "picture" -> {
        JsonElement light = message.get("light");
        JsonElement dark = message.get("dark");
        view.pictureReady(light.isJsonNull() ? null : light.getAsString(), dark.isJsonNull() ? null : dark.getAsString());
      }
      case "chooseFile" -> chooseFile(message.get("images").getAsBoolean());
      default -> LOG.warn("Unknown message: " + type);
    }
  }

  // ---- images ----------------------------------------------------------------------------------------

  /** Excalidraw wants to open a file. */
  private void chooseFile(boolean onlyImages) {
    FileChooserDescriptor descriptor = FileChooserDescriptorFactory.singleFile().withTitle(onlyImages ? "Insert Image" : "Open File");
    if (onlyImages) descriptor.withFileFilter(file -> imageType(file.getName()) != null);
    VirtualFile start = lastFolder != null && lastFolder.isValid() ? lastFolder : file == null ? null : file.getParent();
    VirtualFile chosen = FileChooser.chooseFile(descriptor, browser.getComponent(), project, start);
    if (chosen != null) lastFolder = chosen.getParent();
    JsonObject file = null;
    try {
      if (chosen != null) file = encode(chosen.toNioPath());
    }
    catch (IOException | UnsupportedOperationException e) {
      LOG.warn("Cannot read " + chosen, e);
    }
    if (disposed) return;
    call("fileChosen", file == null ? JsonNull.INSTANCE : file);
    if (openView != null) requestFocus();
  }

  /** A file for the page; null when it is too large. */
  private static @Nullable JsonObject encode(Path path) throws IOException {
    if (!Files.isRegularFile(path) || Files.size(path) > MAX_FILE_BYTES) return null;
    String name = path.getFileName().toString();
    String type = imageType(name);
    JsonObject file = new JsonObject();
    file.addProperty("name", name);
    file.addProperty("type", type == null ? "application/json" : type);
    file.addProperty("data", Base64.getEncoder().encodeToString(Files.readAllBytes(path)));
    return file;
  }

  private static @Nullable String imageType(String name) {
    return switch (name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT)) {
      case "png" -> "image/png";
      case "jpg", "jpeg", "jfif" -> "image/jpeg";
      case "gif" -> "image/gif";
      case "webp" -> "image/webp";
      case "bmp" -> "image/bmp";
      case "svg" -> "image/svg+xml";
      case "avif" -> "image/avif";
      default -> null;
    };
  }

  /** Image files dropped on the canvas, from the Project view or a file manager. */
  private final class ImageDrop extends DropTargetAdapter {
    @Override
    public void dragOver(DropTargetDragEvent event) {
      if (openView != null && event.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) event.acceptDrag(DnDConstants.ACTION_COPY);
      else event.rejectDrag();
    }

    @Override
    public void drop(DropTargetDropEvent event) {
      if (openView == null || !event.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
        event.rejectDrop();
        return;
      }
      event.acceptDrop(DnDConstants.ACTION_COPY);
      JsonArray images = new JsonArray();
      try {
        for (Object item : (List<?>)event.getTransferable().getTransferData(DataFlavor.javaFileListFlavor)) {
          Path path = ((File)item).toPath();
          JsonObject image = imageType(path.getFileName().toString()) == null ? null : encode(path);
          if (image != null) images.add(image);
        }
      }
      catch (IOException | UnsupportedFlavorException e) {
        LOG.warn("Cannot read the dropped images", e);
      }
      event.dropComplete(!images.isEmpty());
      if (images.isEmpty()) return;
      call("insertFiles", images, new JsonPrimitive(event.getLocation().x), new JsonPrimitive(event.getLocation().y));
      requestFocus();
    }
  }

  // ---- drawings --------------------------------------------------------------------------------------

  /** Opens the drawing of a cell, closing the one that is open, and returns the canvas to show in the cell. */
  @NotNull JComponent open(@NotNull Drawing view, @NotNull String scene, boolean dark) {
    return open(view, scene, dark, false);
  }

  /** Opens a drawing; with asFile, scene is the text of an .excalidraw file, and changes come back as such. */
  @NotNull JComponent open(@NotNull Drawing view, @NotNull String scene, boolean dark, boolean asFile) {
    started = true;
    if (openView != null && openView != view) openView.finish();
    openView = view;
    call("open", new JsonPrimitive(idOf(view)), new JsonPrimitive(scene), new JsonPrimitive(dark), new JsonPrimitive(asFile));
    return browser.getComponent();
  }

  /** Closes the drawing of a cell. Edits the page has not reported yet still arrive. Returns whether it had the focus. */
  boolean close(@NotNull Drawing view) {
    if (openView != view) return false;
    openView = null;
    call("close");
    return isFocused();
  }

  private boolean isFocused() {
    Component focused = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
    return focused != null && SwingUtilities.isDescendingFrom(focused, browser.getComponent());
  }

  /** Asks for the picture of a drawing without opening it. */
  void requestPicture(@NotNull Drawing view, @NotNull String scene) {
    if (!started) browser.createImmediately();  // it is not shown anywhere yet
    started = true;
    call("picture", new JsonPrimitive(idOf(view)), new JsonPrimitive(scene));
  }

  void requestFocus() {
    browser.getCefBrowser().getUIComponent().requestFocusInWindow();
  }

  private String idOf(Drawing view) {
    for (Map.Entry<String, Drawing> entry : views.entrySet()) {
      if (entry.getValue() == view) return entry.getKey();
    }
    String id = String.valueOf(++lastId);
    views.put(id, view);
    Disposer.register(view, () -> views.remove(id));
    return id;
  }

  // ---- keys ------------------------------------------------------------------------------------------

  /**
   * Sends keys pressed on the canvas straight to Excalidraw. Otherwise the IDE's shortcuts come first, and those of the
   * notebook around the canvas apply: Delete, Ctrl+Z or D, D would change the notebook and not the drawing.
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
