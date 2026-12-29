# `#include` / `#file`

`#include` pastes the contents of another file into the script at compile time, and `#file` reads a file
and exposes its content for use by the preprocessor. Both bring external content into a script.

---

## Syntax

```ini
#include "filename.iss"
#include <filename.iss>
#file "data.txt"
```

- `#include "file"` resolves relative to the including script (absolute paths are used as-is); the
  angle-bracket form searches the configured include path.
- `#file "file"` reads the file and returns a temporary file name that other directives can reference.

---

## Working with `#include`

The plugin treats `#include` as a first-class reference:

- **Go to file** — **Ctrl+B** / **Cmd+B** jumps to the referenced file; the path is completed as you type.
- **Inline content preview** — the resolved content of the included file is shown as an inlay hint below the
  `#include` line (keeping the file's line breaks); clicking it jumps into the file. Toggle it on the
  [Editor settings](../settings-editor.md) page (on by default). No preview is shown when the file cannot be
  found or read.
- **Automatic path updates** — renaming or moving the target file in the IDE updates the `#include` path.
- **Inline `#include` content** — the **Alt+Enter** intention on an `#include` line replaces it with the
  verbatim content of the file (one level only). You are then asked whether to delete the now-inlined file,
  provided it belongs to the project.
- **Extract selection to `#include` file** — select lines and move them into a new file next to the
  current script; the selection is replaced with an `#include` of the new file.
- **Show Effective Script** — opens the fully include-resolved script in a read-only tab.

```ini
#include "common\\settings.iss"

[Setup]
AppName={#MyAppName}      ; defined inside the included file
```

---

## Validation

The `#include` line itself is checked: a missing or non-existent file, and a non-literal or empty path,
are flagged as errors. Problems detected **inside** an included file (unknown directives, flags, undefined
constants) are surfaced on the `#include` line of the including script, and required-section checks account
for content contributed by includes.

In a project that is not trusted (**Safe Mode**) a path on a network share (`\\server\share\…`) is not looked up, because
that alone would contact the server. The line is marked as *not checked* instead of *not found*. Paths on the share the
project itself is located on, and mapped network drives, are always resolved. Once you trust the project, all network
paths work as usual.

Very large scripts are only partly analyzed so that the editor stays responsive. An included file of more than 5 MB is not
read, and a script is no longer expanded beyond 5 MB of text, 1000 included files or 64 nested levels. A hint on the
`#include` line says so. The limits only affect the editor, not the build.

---

See the official
[`#include` :octicons-link-external-16:](https://jrsoftware.org/ispphelp/topic_include.htm) and
[`#file` :octicons-link-external-16:](https://jrsoftware.org/ispphelp/topic_file.htm) documentation.
