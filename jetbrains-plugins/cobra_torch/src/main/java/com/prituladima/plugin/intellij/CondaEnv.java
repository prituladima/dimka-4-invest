package com.prituladima.plugin.intellij;

import com.intellij.icons.AllIcons;
import com.intellij.openapi.application.ReadAction;
import com.intellij.openapi.application.WriteIntentReadAction;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.terminal.frontend.toolwindow.TerminalToolWindowTab;
import com.intellij.terminal.frontend.toolwindow.TerminalToolWindowTabsManager;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.Icon;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The .conda_env.yml file: its name, its env name, and the conda commands of its toolbar. */
final class CondaEnv {
  static final String FILE_NAME = ".conda_env.yml";
  /** What the lock button writes next to {@link #FILE_NAME}: the installed environment, every version pinned. */
  static final String LOCK_FILE_NAME = ".conda_env.lock.yml";

  private static final Logger LOG = Logger.getInstance(CondaEnv.class);
  private static final Pattern ENV_NAME = Pattern.compile("^name:[ \\t]*['\"]?([^'\"#\\s]+)", Pattern.MULTILINE);
  private static final Pattern SHELL_SAFE = Pattern.compile("[\\w.+-]+");

  private CondaEnv() {}

  /**
   * A toolbar button: one plain conda command, run in a new Terminal tab in the file's directory.
   * Nothing is checked first: if the environment does not exist, conda says so in the terminal. Only LOCK
   * is disabled then ({@link CondaEnv#installed}), since it would write an empty lock file.
   */
  enum Command {
    // the IDE's "Load Maven/Gradle Changes" arrows: the environment is brought in line with the file
    UPDATE(AllIcons.Actions.BuildLoadChanges, "Update environment", "update"),
    LOCK(AllIcons.Diff.Lock, "Lock environment to " + LOCK_FILE_NAME, "lock"),
    JUPYTER(KnownPackage.JUPYTERLAB.icon(), "Open JupyterLab", "jupyter"),
    REMOVE(AllIcons.Actions.ClearCash, "Remove environment", "remove");   // the broom of the IDE's "clear" actions

    final Icon icon;
    final String title;
    private final String tab;

    Command(Icon icon, String title, String tab) {
      this.icon = icon;
      this.title = title;
      this.tab = tab;
    }

    /** The shell command, or null when LOCK / JUPYTER / REMOVE have no top-level `name:` to use. */
    @Nullable String commandLine(@NotNull VirtualFile file) {
      String env = envName(file);
      if (env == null && this != UPDATE) return null;
      return switch (this) {
        case UPDATE -> {
          String update = "conda env update -f " + quote(file.getName()) + " --prune";
          yield env == null ? update : update + " && " + installKernel("conda", env, CondaEnv::quote);
        }
        case LOCK -> export("conda", env, CondaEnv::quote) + " > " + LOCK_FILE_NAME;
        case JUPYTER -> "conda run --live-stream -n " + quote(env) + " jupyter lab";
        // the IDE's terminal may have activated the environment, and conda refuses to remove the active one;
        // in a shell that ran `conda init`, deactivate also succeeds when nothing is active
        case REMOVE -> "conda deactivate && " + remove("conda", env, CondaEnv::quote);
      };
    }

    /**
     * The command as shown in the button's tooltip: here, or on the connected remote computer, where it runs
     * in a fresh shell with nothing to deactivate and the lock file comes back to this computer.
     */
    @Nullable String describe(@NotNull Project project, @NotNull VirtualFile file) {
      String cmd = commandLine(file);
      RemoteHost.Remote remote = RemoteHost.connected(project);
      if (cmd == null || remote == null) return cmd;
      String env = String.valueOf(envName(file));
      return remote.label() + ": " + switch (this) {
        case LOCK -> export("conda", env, CondaEnv::quote) + ", saved here as " + LOCK_FILE_NAME;
        case JUPYTER -> cmd + " --no-browser, through an SSH tunnel";
        case REMOVE -> remove("conda", env, CondaEnv::quote);
        case UPDATE -> cmd;
      };
    }

    /** The tab or console title, such as "conda update my-env". */
    String title(@Nullable String env) {
      return "conda " + tab + (env == null ? "" : " " + env);
    }

    void run(@NotNull Project project, @NotNull VirtualFile file) {
      VirtualFile dir = file.getParent();
      String cmd = commandLine(file);
      if (dir == null || cmd == null) return;
      FileDocumentManager fdm = FileDocumentManager.getInstance();
      Document doc = fdm.getDocument(file);
      if (doc != null) WriteIntentReadAction.run((Runnable) () -> fdm.saveDocument(doc));   // conda reads the disk copy
      RemoteHost.Remote remote = RemoteHost.connected(project);
      if (remote != null) {
        remote.run(project, this, file);
        return;
      }
      runInTerminal(project, nativePath(dir), title(envName(file)), cmd);
    }
  }

  // ---- the commands' parts, shared with the remote computer, which has its own conda path and quoting ------

  /**
   * After an update: the environment's own Python (hence {@code conda run}, not the shell's {@code python})
   * becomes the Jupyter kernel "Python (env)" of the user. Needs ipykernel in the environment.
   */
  static String installKernel(String conda, String env, UnaryOperator<String> quote) {
    return conda + " run -n " + quote.apply(env) + " python -m ipykernel install --user --name " + quote.apply(env)
        + " --display-name " + quote.apply("Python (" + env + ")");
  }

  /** The installed environment as YAML on stdout, without build strings; conda's warnings go to stderr. */
  static String export(String conda, String env, UnaryOperator<String> quote) {
    return conda + " env export -n " + quote.apply(env) + " --no-builds";
  }

  static String remove(String conda, String env, UnaryOperator<String> quote) {
    return conda + " env remove -n " + quote.apply(env);
  }

  /** Whether the file's environment is installed, here or on the connected remote computer; false until known. */
  static boolean installed(@NotNull Project project, @NotNull VirtualFile file) {
    String env = envName(file);
    if (env == null) return false;
    RemoteHost.Remote remote = RemoteHost.connected(project);
    return remote != null ? remote.installed(env) : CondaEnvSizes.getInstance().status(env).prefix() != null;
  }

  static boolean isCondaEnvFile(@Nullable VirtualFile file) {
    return file != null && FILE_NAME.equals(file.getName());
  }

  static @Nullable String envName(@NotNull VirtualFile file) {
    return ReadAction.computeBlocking(() -> {
      Document doc = FileDocumentManager.getInstance().getDocument(file);
      return doc == null ? null : envName(doc.getCharsSequence());
    });
  }

  /** The top-level {@code name:} of an environment file's text. */
  static @Nullable String envName(CharSequence text) {
    Matcher m = ENV_NAME.matcher(text);
    return m.find() ? m.group(1) : null;
  }

  /**
   * Runs the command in a new Terminal tab. The terminal API has changed across IDE versions, so a
   * missing API falls back to the older one; with neither, the command is only logged.
   */
  static void runInTerminal(Project project, String workDir, String tabName, String command) {
    try {
      ReworkedTerminal.run(project, workDir, tabName, command);
      return;
    } catch (LinkageError e) {
      LOG.info("Terminal tabs API unavailable, trying the older terminal API", e);
    }
    try {
      ClassicTerminal.run(project, workDir, tabName, command);
    } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
      LOG.warn("No usable terminal API, not run: " + command, e);
    }
  }

  /** OS-native path (C:\... on Windows), which the terminal expects as its working directory. */
  static String nativePath(VirtualFile dir) {
    try {
      return dir.toNioPath().toString();
    } catch (UnsupportedOperationException e) {
      return dir.getPath();
    }
  }

  /** Bare when safe, else double quotes: understood by bash, zsh, fish, PowerShell and cmd alike. */
  static String quote(String s) {
    return SHELL_SAFE.matcher(s).matches() ? s : '"' + s + '"';
  }

  /**
   * The terminal tabs API (IntelliJ 2025.3+, experimental). Kept in its own class so that, if a later
   * IDE drops it, the failure is a LinkageError at this call rather than CondaEnv failing to load.
   */
  private static final class ReworkedTerminal {
    static void run(Project project, String workDir, String tabName, String command) {
      TerminalToolWindowTab tab = TerminalToolWindowTabsManager.getInstance(project)
          .createTabBuilder()
          .workingDirectory(workDir)
          .tabName(tabName)
          .requestFocus(true)          // also opens the Terminal tool window
          .createTab();
      // input is buffered until the shell has started, so sending right away is safe
      tab.getView().createSendTextBuilder().shouldExecute().send(command);
    }
  }

  /** The older terminal API, deprecated in 2026.x; looked up reflectively so its removal cannot break loading. */
  private static final class ClassicTerminal {
    static void run(Project project, String workDir, String tabName, String command) throws ReflectiveOperationException {
      ClassLoader loader = CondaEnv.class.getClassLoader();
      Class<?> manager = Class.forName("org.jetbrains.plugins.terminal.TerminalToolWindowManager", true, loader);
      Object instance = manager.getMethod("getInstance", Project.class).invoke(null, project);
      Object widget = manager.getMethod("createShellWidget", String.class, String.class, boolean.class, boolean.class)
          .invoke(instance, workDir, tabName, true, true);
      Class.forName("com.intellij.terminal.ui.TerminalWidget", true, loader)
          .getMethod("sendCommandToExecute", String.class)
          .invoke(widget, command);
    }
  }
}
