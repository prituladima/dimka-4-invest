# File recorder - JetBrains plugin

Free and open source ([MIT License](LICENSE)).

Records how a text file changes while you work on it, and how long that takes. Right-click a file in the Project view, its tab,
or inside the editor:

| | |
|---|---|
| **Start recording** | the file has no recording yet |
| **Pause recording** | it is being recorded |
| **Resume recording** | it has a recording, which goes on |

Works for every text file: Java, Python, Markdown, and so on. Several files can be recorded at once. Needs IntelliJ IDEA 2026.2 or
newer, or another JetBrains IDE of the same version.

## What is recorded
`.history` in the root of the project has a zip for each file: `Main.java.zip`, and `src/Main.java.zip` for a file in a folder. Every
10 seconds an entry is added, `2026-12-26T09-15-40.diff`:

- the change since the entry before, as a unified diff, also when the file is not saved yet;
- only the two header lines when nothing has changed. So the number of entries times 10 seconds is the time spent.

The first entry is the whole file, as a diff from an empty one. So is the first after a pause, if the file was changed meanwhile.

Recording ends with **Pause recording**, or when the project is closed; the last edits are written then. It does not start by
itself when the project is opened again: choose **Resume recording**. A file that is renamed or moved while it is recorded takes its
recording along. Only files in the project's folder can be recorded.

## How to build
```sh
./gradlew build buildPlugin    # Windows: gradlew.bat build buildPlugin
```

## How to install
Settings | Plugins | ⚙ | Install Plugin from Disk, and choose `build/distributions/jetbrains-file-recorder-<version>.zip`.

## Code
| | |
|---|---|
| `RecordAction` | the menu item |
| `FileRecorder` | the files that are being recorded, and the timer |
| `History` | the zip of a file |
| `UnifiedDiff` | makes and applies diffs |

## License
Copyright (c) 2026 Dmytro Prytula. [MIT License](LICENSE): use it for anything, but keep the copyright notice with
this name in every copy.
