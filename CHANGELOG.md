# Changelog

## Unreleased

- **Needs Ghidra 12.2 and JDK 25.** Ghidra checks the extension's version, so this build does not
  install cleanly on 12.1; use 1.1.0 there. Building from source also needs Gradle 9.1+, which the
  wrapper now fetches.
- Jersey 2.48 and Jackson 2.21 replace versions with known vulnerabilities.
- Docker image: Ghidra 12.2, checked against its published checksum, on JDK 25. Ghidra Server is
  removed (connecting to a server elsewhere still works) and guava is updated.
- Upgrading with `docker/compose.yml`: the saved settings belong to 12.1.4, so Ghidra 12.2 shows the
  user agreement once and the Unknown Cyber panel is not docked. To get the ready-made layout back,
  remove the `ghidra-config` volume. That also clears a saved API key. Do not use `down -v`: it
  deletes your projects too.

## 1.1.0 — 2026-10-07 — design 1b "Cards"

### API
- API field rename: `filenames` → `filename` on `FileInfo`, `FileMatch` and `ContainingFile`; file matches read `sha1,filename`, procedure files read `_default` (matches the IDA plugin).

### Docker: ready-to-use image
- `docker/Dockerfile` now builds the extension into `Ghidra/Extensions`, seeds the user's
  CodeBrowser tool with the Unknown Cyber panel docked right (`docker/make_tool_config.py`),
  pre-accepts the first-run dialogs, creates `~/projects/UnknownCyber.gpr` with the CodeBrowser
  marked as running, and starts Ghidra into it in the foreground. Settings and projects live in
  named volumes (`docker/compose.yml`); `UNKNOWNCYBER_CA_BUNDLE` defaults to
  `/etc/unknowncyber/ssl/unknowncyber-ca.crt` for self-hosted systems.
- New `com.unknowncyber.ghidra.tools.NewProject` launchable: creates an empty project headlessly
  (`support/launch.sh fg jdk NewProject "" "" com.unknowncyber.ghidra.tools.NewProject <dir> <name>`).

Swing implementation of the Unknown Cyber brand handoff (dark "ink" surfaces, rounded cards),
on by default; *Settings ▸ Appearance* offers `brand` / `auto` (dark themes only) / `plain`, and
`-Dunknowncyber.brand=true|false` overrides it.
Behaviour and API calls are unchanged.

- `ui/Brand.java`: tokens, custom-painted `Card` / `StatTile` / `Pill` / `Chip` / `VersionChip` /
  gradient primary button, `BarRenderer` + `RowRenderer` for tables, `Meter`, `WrapLayout`, FlatLaf
  per-component styles for fields, checkboxes, tabs, scroll panes; shield icons under
  `src/main/resources/images/`.
- Header card with version chips (+N menu), stats strip, filter row with `◉ Following cursor`,
  procedure table with occurrence bars and a cyan selection edge, `Sort by ▸` context menu.
- Inspector card: title row, `TagChips` row (replaces the Tags tab), tabs `Overview · Notes N ·
  Similar N · Group`, similarity bars in the file-match list, note cards.
- Upload option cards, settings sections, compare-dialog overlap meter, branded banners;
  not-configured state with the shield and a primary *Open settings* button; shield window icon.

## 1.0.0 — 2026-10-07

Complete rewrite for Ghidra 12.1 / JDK 21. Not backwards compatible with the `unknowncyberplugin`
package.

### Security
- API key is sent only in the `X-API-KEY` header; the SDK's query-string scheme is disabled and the
  hand-built `&key=` URLs are gone.
- Credentials come from `UNKNOWNCYBER_API_KEY` or an owner-only file in the Ghidra user settings
  directory; `~/.env` is no longer read.
- TLS verification on by default with optional CA bundle; connect/read timeouts on every request.
- Export writes to a private temporary directory (no more `/tmp/procedures` sharing/deletion).
- Repository no longer contains private keys, certificates or passwords; Docker image is secret-free.

### Behaviour
- Disassembly upload actually uploads (the previous version returned before the request).
- Fixed Prolog formatting bugs: `dword ptr` could become `wptr`; `ah/bh/ch/dh` were converted to
  numbers.
- All network calls run off the Swing thread; export runs as a cancellable Ghidra task.
- Program switching updates the panel; cursor location selects the matching procedure; GoTo service
  used for navigation.
- New UI: header with analysis-version selector and upload status chips, filterable procedure table,
  inspector (file / procedure) with notes, tags, similar files/procedures, group annotations,
  back-navigation, diff-highlighted comparison, settings dialog with connection test.

### Packaging
- Standard extension layout (`src/main/java`), Gradle 8.14 wrapper, CI builds against Ghidra 12.1.4
  on every push and releases on manual dispatch.
- Dropped dependencies: okhttp, zip4j, json-simple, dotenv-java.
