# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

Ghidra extension that connects the CodeBrowser to the Unknown Cyber MAGIC API. It uploads programs, browses the procedures MAGIC extracted, adds notes and tags, and finds similar files and procedures. It targets **Ghidra 12.2 and JDK 25**. The Ghidra version is pinned in four places that must agree: the `Justfile` (`GHIDRA_VERSION`/`GHIDRA_DATE`), `docker/Dockerfile` (those two plus `GHIDRA_SHA256`), `.github/workflows/gha_create_release.yml` and `UnknownCyberPlugin/extension.properties` (`version=`, which Ghidra checks against the installation). `README.md` is the user-facing doc, and `CHANGELOG.md` records behaviour and API changes.

## Commands

The build needs a Ghidra installation, found through `GHIDRA_INSTALL_DIR` (an environment variable or `-PGHIDRA_INSTALL_DIR=`). If none is installed, `just fetch-ghidra` downloads one into `./ghidra` and prints the `export` line to run.

```sh
just build          # cd UnknownCyberPlugin && ../gradlew --no-daemon buildExtension; writes dist/*.zip + dist/checksum
just clean
just docker-build 1.1.0   # unknowncyberacr.azurecr.io/ghidra:<tag>, extension compiled inside the image
just docker-run           # docker compose -f docker/compose.yml run --rm ghidra (needs host X11)
```

Run Gradle from `UnknownCyberPlugin/` with the wrapper in the repo root (`../gradlew`). There are **no tests and no linter**. "Does it work" means `buildExtension` compiles and the plugin runs in Ghidra, either from the installed zip or from the Docker image. CI (`.github/workflows/gha_create_release.yml`) only runs the build. A manual `workflow_dispatch` with a version publishes a GitHub release. Note that its `push` trigger is `main`, while this repo's branch is `master`.

## Source layout gotcha

Only `UnknownCyberPlugin/src/main/java/com/unknowncyber/ghidra/` is compiled, because Ghidra's `support/buildExtension.gradle` uses the standard `src/main/java` source set. `UnknownCyberPlugin/src/unknowncyberplugin/` is the **legacy pre-1.0 plugin**. It is still tracked in git but is not built, so don't edit it or copy patterns from it. The 1.0.0 rewrite is deliberately not compatible with it.

Leave the "DO NOT MODIFY" block in `build.gradle` alone. `lib/magic-0.0.1.jar` is the swagger-codegen MAGIC v2 Java client. Runtime dependencies (Jersey **2.x**, because the SDK uses `javax.ws.rs`) are declared in `build.gradle`, and `buildExtension` copies them into `lib/`. Never commit downloaded jars; `lib/README.txt` covers this.

## Architecture

- **Plugin → Provider → MainPanel.** `UnknownCyberPlugin` (a `ProgramPlugin`) forwards program activation and cursor `locationChanged` events to `UnknownCyberProvider`, the dockable window that holds the toolbar actions and GoTo. The provider hosts `ui/MainPanel`, which owns all state: the current program, `MagicClient`, the selected analysis version, pending uploads and the upload-status poll timer. MainPanel wires up `HeaderPanel`, `ProceduresPanel` and `InspectorPanel` (whose tabs are Overview, Notes, Similar and Group).
- **File identity.** The program's `getExecutableMD5()` is the MAGIC binary id. Procedures are keyed by RVA strings (`0x…`). The cursor sync in `ProceduresPanel.onCursorFunction` tries both `entry - imageBase` and the raw entry, because MAGIC may report either.
- **Threading.** Every network call goes through `ui/Async.run(work, onSuccess, onError[, onFinished])`. The work runs on a daemon pool and the callbacks run on the EDT. Each panel owns one `Async`, and `invalidate()` drops results from tasks started earlier, so a stale response never overwrites newer state. Call it whenever the program or selection changes. Never block the EDT with API calls.
- **API facade (`api/MagicClient`).** This is the only place that talks HTTP. The UI gets immutable records from `model/`, never SDK types. Rules enforced here:
  - The API key is sent **only** in the `X-API-KEY` header. The SDK's query-string auth is disabled.
  - Every id that goes into a URL path is validated by `api/Hashes` (`requireHash`, `requireRva`, `requireId`, `requireText`) first. New endpoints must do the same.
  - PATCH requests and the file/children lookup use `java.net.http.HttpClient` directly, because the generated Jersey client can't PATCH on modern JDKs and its `children` model doesn't deserialise. Redirects are disabled, and both clients share the same TLS setup and timeouts.
  - Errors surface as `ApiError`.
- **Settings and credentials (`config/PluginSettings`).** Environment variables take precedence: `UNKNOWNCYBER_API_KEY`, `UNKNOWNCYBER_API_HOST`, `UNKNOWNCYBER_CA_BUNDLE` (a PEM file, ignored if missing) and `UNKNOWNCYBER_INSECURE_TLS=1`. Otherwise the key is stored in `<Ghidra user settings>/unknowncyber/api.key` with mode 0600, and non-secret settings go in `settings.json` next to it.
- **Disassembly upload (`export/`).** `DisassemblyExporter` writes a cancellable archive in a temp dir: binary metadata JSON plus instructions formatted as Prolog terms by `export/Prolog.java` (`AddressText` handles address formatting). The alternative upload sends the original binary.
- **Look and feel (`ui/Brand`).** The design tokens and custom-painted components (Card, StatTile, Chip, VersionChip, BarRenderer, and others) live here. Styling is applied only through FlatLaf per-component `FlatLaf.style` properties, so nothing outside the panel gets restyled. The appearance mode is `brand`, `auto` or `plain` (set in Settings, or overridden with `-Dunknowncyber.brand=true|false`) and takes effect the next time the panel opens.
- **`tools/NewProject`** is a headless launchable that creates an empty `.gpr`, which the headless analyzer can't do. It is used only by the Docker build.

## Docker image

`docker/Dockerfile` downloads the pinned Ghidra release and builds the extension from this checkout into `/opt/ghidra/Ghidra/Extensions/` (extensions in the install dir load without the restart prompt). It then pre-seeds the user's config:

- `docker/make_tool_config.py` generates `_code_browser.tcd` from Ghidra's stock CodeBrowser tool, with the plugin enabled and docked right.
- The first-run dialogs are pre-accepted.
- `~/projects/UnknownCyber.gpr` is created with the CodeBrowser marked as running.

The entrypoint runs `support/launch.sh fg …`, because `ghidraRun` backgrounds the JVM and the container would exit. `compose.yml` keeps `~/.config/ghidra` and `~/projects` in named volumes (`down -v` resets them), mounts `./samples` at `/samples`, and mounts the private CA at `/etc/unknowncyber/ssl/unknowncyber-ca.crt`. If the Ghidra version changes, update the paths that embed it (`ghidra_<ver>_PUBLIC`) along with the pins listed above.

`install-ghidra.sh` and `versions` are leftovers from the older 11.0.3 setup.

## Project management (`pm/`)

Work to do, audits, remediation checklists and in-flight plans for this repo live in `pm/`: `backlog.md`, `audits/`, `remediation/` and `plans/` (see `pm/README.md` for what goes where). Read the relevant parts before starting work in an area so you don't redo or undo a known decision. Update them when you open or close an item, and run `handbook-sync` afterwards so the handbook backlog follows. Work that spans repos goes in the workspace-level `pm/` instead.
