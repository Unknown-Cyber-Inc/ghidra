# Unknown Cyber Ghidra extension

Integrates Ghidra with the Unknown Cyber MAGIC platform:

- Upload the original binary or a disassembly export of the current program.
- Browse the procedures MAGIC extracted for any analysis version of the file, synchronised with the
  listing cursor.
- Add notes and tags to files, procedures and procedure groups.
- Explore similar files and similar procedures across your corpus, and compare procedure code
  side by side with diff highlighting.

## Requirements

| Component | Version |
| --- | --- |
| Ghidra | 12.1.x (built and verified against 12.1.4) |
| JDK | 21 |
| Gradle | 8.5+ (the wrapper fetches 8.14) |
| Unknown Cyber | an API key for `https://api.magic.unknowncyber.com` or a self-hosted MAGIC system |

## Install

1. Download `UnknownCyber-<version>.zip` from a release and verify it against `checksum`.
2. In Ghidra: **File ▸ Install Extensions… ▸ +** and select the zip. Restart Ghidra.
3. Open a program in the CodeBrowser; the **Unknown Cyber** window appears (also under **Window ▸
   Unknown Cyber**).
4. Click the gear icon and enter the API host and your API key, then **Test connection**.

### Where the key is stored

- Preferred: the `UNKNOWNCYBER_API_KEY` environment variable (the settings dialog then shows the key
  as read-only).
- Otherwise the key is written to `<Ghidra user settings>/unknowncyber/api.key` with owner-only
  permissions (`0600`) on POSIX systems. On file systems that cannot restrict permissions the dialog
  warns and recommends the environment variable.
- Non-secret settings live next to it in `settings.json`.

Other environment overrides: `UNKNOWNCYBER_API_HOST`, `UNKNOWNCYBER_CA_BUNDLE` (PEM bundle for a
self-hosted CA), `UNKNOWNCYBER_INSECURE_TLS=1` (disables certificate verification; not recommended).

## Build from source

```sh
export GHIDRA_INSTALL_DIR=/opt/ghidra_12.1.4_PUBLIC
cd UnknownCyberPlugin
../gradlew buildExtension          # -> dist/<Ghidra version>_<date>_UnknownCyberPlugin.zip
```

`just build` does the same and writes `checksum`. The GitHub workflow builds on every push and
publishes a release on manual dispatch.

## Layout

```
UnknownCyberPlugin/
  src/main/java/com/unknowncyber/ghidra/
    UnknownCyberPlugin.java        ProgramPlugin: program/location events
    UnknownCyberProvider.java      dockable window, toolbar actions, GoTo
    api/MagicClient.java           typed, validated API facade (header auth only, TLS, timeouts)
    config/PluginSettings.java     settings + credential storage
    export/DisassemblyExporter.java disassembly archive (temp dir, cancellable)
    export/Prolog.java             instruction -> Prolog term formatting
    model/                         immutable records used by the UI
    ui/                            Swing panels and dialogs
  lib/magic-0.0.1.jar              generated MAGIC v2 client
```

## Notes for developers

- Every network call runs off the Swing thread (`ui/Async`); results are delivered on the EDT.
- The generated client cannot send `PATCH` on modern JDKs and its `children` model does not
  deserialise, so `MagicClient` uses `java.net.http` for those few endpoints.
- `docker/Dockerfile` builds the ready-to-use image described below; pass credentials at run time.

## Docker (extension baked in, CodeBrowser opens ready to use)

`docker/Dockerfile` builds Ghidra 12.1.4 with the extension compiled from this checkout and
installed under `/opt/ghidra/Ghidra/Extensions/UnknownCyberPlugin`, and starts straight into a
CodeBrowser with the **Unknown Cyber** panel docked on the right — no *Install Extensions*, no
*Configure plugins*, no first-run dialogs.

```sh
just docker-build 1.1.0            # -> virusbattleacr.azurecr.io/unknowncyber/ghidra:1.1.0
# equivalent to:
# docker build -t virusbattleacr.azurecr.io/unknowncyber/ghidra:1.1.0 -f docker/Dockerfile .

UNKNOWNCYBER_API_KEY=… docker compose -f docker/compose.yml run --rm ghidra
```

What the image pre-seeds, and where (all owned by the `ghidra` user, uid 10001):

| Path | Purpose |
| --- | --- |
| `/opt/ghidra/Ghidra/Extensions/UnknownCyberPlugin/` | the extension (jar + SDK + Jersey). Extensions in the installation folder load without the restart/"new plugins found" prompts. |
| `~/.config/ghidra/ghidra_12.1.4_PUBLIC/tools/_code_browser.tcd` | the user's CodeBrowser tool: Ghidra's stock `defaultTools/CodeBrowser.tool` with the *Unknown Cyber* plugin package enabled and the window docked right (30 % of the width). Generated at build time by `docker/make_tool_config.py`, so it tracks whatever the Ghidra release ships. |
| `~/.config/ghidra/ghidra_12.1.4_PUBLIC/preferences` | `USER_AGREEMENT=ACCEPT`, `GhidraShowWhatsNew=false`, `SHOW_TIPS=false`. |
| `~/projects/UnknownCyber.gpr` | an empty project whose saved state lists the CodeBrowser as a running tool, so opening the project opens the CodeBrowser too. Created by the extension's own `com.unknowncyber.ghidra.tools.NewProject` launchable (the headless analyzer cannot create an empty project). |

The container runs `support/launch.sh fg jdk Ghidra $MAXMEM '' ghidra.GhidraRun <project>`
(`ghidraRun` itself backgrounds the JVM, which would stop the container). Pass another `.gpr` as
the command to open a different project; `MAXMEM` (default `4G`) sets the heap.

`compose.yml` keeps `~/.config/ghidra` and `~/projects` in named volumes seeded from the image on
first use, so the tool layout, the API key/settings written by the panel, and imported programs
persist between runs; `docker compose -f docker/compose.yml down -v` resets to the image defaults.
Ghidra saves the tool state back into the project on exit, so whatever the user leaves open is
what comes back next time. `./samples` is mounted at `/samples` for importing files
(**File ▸ Import File**, or drag onto the project window).

**Private CA (self-hosted system):** the image sets
`UNKNOWNCYBER_CA_BUNDLE=/etc/unknowncyber/ssl/unknowncyber-ca.crt`; mount your CA's public
certificate there (`compose.yml` does) and the plugin verifies against it. When the file is not
mounted the variable is ignored and the JDK's public roots are used, so the same image works
against the SaaS. Change the default with `-e UNKNOWNCYBER_CA_BUNDLE=…` or in the Dockerfile.

Build arguments: `GHIDRA_VERSION` / `GHIDRA_DATE` (release zip to download; the extension is
built against exactly that release), `APP_USER` / `APP_UID`. X11 is needed on the host
(`xhost +local:` or an equivalent); the image has no VNC server.

## Look and feel (design 1b "Cards")

The panel uses the Unknown Cyber brand surfaces by default: ink background, rounded cards,
version chips, stats tiles, occurrence/similarity bars and tag chips
(`ui/Brand.java`, shield icons in `src/main/resources/images/`). Stock widgets are styled through
FlatLaf's per-component `FlatLaf.style` properties, so nothing outside the panel is restyled. *Settings ▸ Appearance*
switches between **Unknown Cyber brand** (default, regardless of the Ghidra theme), **Match the Ghidra
theme** (ink look on dark themes only) and **Plain Ghidra widgets**; it takes effect the next time the
panel is opened. `-Dunknowncyber.brand=true|false` (Ghidra `launch.properties` / `VMARGS`) overrides it.
