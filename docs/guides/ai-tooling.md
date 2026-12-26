# AI tooling

Agents share the project instructions and vendored skills from a fresh clone.
Tools supplied by a platform, such as Xcode's agent abilities, depend on
the installed development environment.

## Instruction files

| File | Read by | Holds |
|---|---|---|
| `AGENTS.md` | Codex, Copilot, Cursor, Gemini, Zed, Claude Code | Canonical rules: read order, commands, definition of done, hard rules, where things are |
| `CLAUDE.md` | Claude Code | `@AGENTS.md` import plus Claude-only notes |
| `ARCHITECTURE.md`, `docs/**` | Everyone, on demand | Details. `AGENTS.md` links to them; nobody reads them all every session. |

Keep `AGENTS.md` short and pointing outward. A rule that only matters for one
area belongs in that area's doc or guide.

## Client skill sources and updates

Use the [task routing table](../../AGENTS.md#skills). Start discovery at the
publisher's catalog. A marketplace listing or a skill that links official
documentation is not itself a publisher release.

| Publisher | Where to find and use its skills |
|---|---|
| [Google: Android skills](https://developer.android.com/tools/agents/android-skills) | This repo carries unchanged copies of `android-cli`, `edge-to-edge` and `jetpack-compose-performance`. Use `android skills list` or `android skills find "adaptive"` with an installed CLI to explore more. Use the online catalog when the CLI is absent. Installations, device interaction and build changes still follow the repo's normal permissions. |
| [JetBrains: Kotlin AI skills](https://kotlinlang.org/docs/kotlin-ai-skills.html) | This repo carries `kotlin-tooling-native-build-performance` for a slow iOS framework build. The catalog also links Toolchain, AGP 9 and CocoaPods → SwiftPM skills. Choose those when the project adopts that tool or asks for that migration, rather than using them to pick a build system. For ordinary shared code use the [KMP docs](https://kotlinlang.org/docs/multiplatform/) and [project layout](../../mobile/README.md). |
| [Apple: built-in Xcode skills](https://developer.apple.com/documentation/xcode/extending-and-customizing-agents) | On a Mac, type `/` in Xcode's agent prompt to discover the installed skills. Xcode supplies and updates them. For external agents Apple separately documents [access to Xcode tools via MCP](https://developer.apple.com/documentation/xcode/giving-external-agents-access-to-xcode); that optional connection is not a portable skill install. For source work outside Xcode use the [SwiftUI API docs](https://developer.apple.com/documentation/swiftui). |
| [Microsoft: WinUI skills](https://github.com/microsoft/WinAppCli/tree/v0.8.0/plugins/winui) | Six packages are pinned separately. Follow [the WinUI update procedure](#vendored-winui-skills). |

**Updating a Google or JetBrains skill.** The [manifest](../../.agents/skills/client-sources.json)
maps publisher paths and licenses to both agent directories. Run the
[update checker](../../scripts/Update-ClientSkills.py) from a Git checkout:

```sh
python scripts/Update-ClientSkills.py edge-to-edge
python scripts/Update-ClientSkills.py edge-to-edge --patch edge-to-edge.patch
```

The first command compares the selected files to the publisher's current revision.
The second writes a patch only when those files changed. To check a particular
tag or commit, pass it with `--ref`. Inspect the patch, including the license
and any added or removed instructions. A new or changed unmapped root legal
notice requires reviewing the source mapping first. Changed helpers require
explicit `--review-code` to include them for review; no publisher code is run.
Use `git apply --check --index edge-to-edge.patch` and then `git apply --index edge-to-edge.patch`
after review. Run `python tests/scripts/test_client_agent_skills.py` to verify
the two mirrors and their pinned bytes. A direct `android skills update` is
appropriate for separately managed installations; it does not maintain this repo's pins.

**The two Wintodo skills.** [GTK/.NET qualification](../../.agents/skills/wintodo-gtk4/SKILL.md)
checks Linux portability and task identity when GTK recycles a row. Recheck its
GTK/GNOME references on a binding or distribution change. [CalDAV interoperability](../../.agents/skills/wintodo-caldav-interop/SKILL.md)
connects IETF requirements to Wintodo's executable fixtures and two-device
acceptance checks. Recheck its RFC sections and cases when an accepted sync
decision or supported provider changes. For either update, edit the canonical
`SKILL.md`, copy it to the matching `.claude/skills/` directory, run the same
integrity check, and exercise the affected project case. These skills are
maintained here; they are not published by GNOME or the IETF.

## Vendored WinUI skills

The WinUI skills from the [Microsoft WinApp CLI plugin](https://github.com/microsoft/WinAppCli/tree/v0.8.0/plugins/winui)
are committed at a pinned release tag:

- `.agents/skills/winui-*` — Agent Skills location read by Codex, Copilot,
  Cursor, Gemini and others.
- `.claude/skills/winui-*` — identical mirror for Claude Code.
- `.agents/skills/VENDORED.md` — tag, commit and date.
- Both mirrors include the [upstream license](../../.agents/skills/LICENSE).

| Skill | Use it when |
|---|---|
| `winui-setup` | Owner asks to set up or repair the toolchain. Never auto-invoke. |
| `winui-dev-workflow` | Building, running, diagnosing build errors or crashes, AOT runs |
| `winui-design` | Before any new XAML, theming or control choice — `winapp find-ui` / `find-api` |
| `winui-code-review` | Before committing a milestone or a UI-heavy change |
| `winui-ui-testing` | Writing or running a `winapp ui` suite |
| `winui-packaging` | MSIX, signing, CI release, Store (M10); AOT source-generation patterns |

The only other skill in this upstream release is `winui-wpf-migration`. It is
not vendored because Wintodo has no WPF code to migrate.

**Updating:** after checking the stable release and its full commit on the Microsoft repository, use
`.\scripts\Update-AgentSkills.ps1 -Tag vX.Y.Z -ExpectedCommit <full-commit>`.
Update the two defaults in the script in the same change. Review the upstream
release notes and any license change, update these guides if commands changed,
then commit. The weekly vendor patch verifies both copies of the license along
with the skills. The former
`microsoft/win-dev-skills` repository is now a catalog, not the source of these files.
Minor releases can break things
(0.7 removed `BuildAndRun.ps1` and the bundled analyzer). Never hand-edit the
vendored folders.

If you also have the `winui@win-dev-skills` user plugin installed in Claude
Code, each skill appears twice. Prefer the project copy; it matches the repo.

## WinApp CLI (`winapp`)

Microsoft's CLI for Windows apps. This checkout uses WinApp 0.8.0; the six skills are from Microsoft's v0.8.0 release. The design and build skills declare CLI 0.7+ as their minimum.

```powershell
winapp run src\Wintodo.App\Wintodo.csproj --detach --json   # build + register + launch
winapp find-ui "navigation view with footer"                 # WinUI Gallery / Toolkit samples
winapp find-ui --id <id-1> --id <id-2> --json                # full XAML + C# for chosen samples
winapp find-api InfoBar --json --project-dir src\Wintodo.App # APIs as referenced by THIS project
winapp ui inspect -a <pid> --interactive --json              # UIA tree of the running app
winapp ui screenshot -a <pid> -o shot.png
```

Front-load lookups: one batch of `find-ui` queries for every control the
surface needs, `--id` the best few, then write XAML. Don't interleave
searching with coding. Run `find-api` from the app project so it reflects our
actual package versions, not a sample's newer ones.

## MCP servers

`.mcp.json` registers:

| Server | Endpoint | Use for |
|---|---|---|
| `klibs` | [JetBrains Klibs MCP](https://api.klibs.io/mcp) (no auth) | Use `searchProjects` and `getLatestVersion` for mobile dependency candidates, then verify target artifacts and compatibility against the publisher. [Klibs AI guide](https://klibs.io/ai). Also registered in the project’s `.codex/config.toml`. |
| `microsoft-learn` | `https://learn.microsoft.com/api/mcp` (no auth) | Windows App SDK, WinUI, .NET, MSIX docs and code samples. Prefer it over memory for any API newer than your training data. |

Codex: add to `~/.codex/config.toml`:

```toml
[mcp_servers.microsoft-learn]
url = "https://learn.microsoft.com/api/mcp"
```

## CodeGraph

The repo has a local CodeGraph index (`.codegraph/`, database gitignored). When
available, `codegraph explore "<symbols or question>"` (or the
`codegraph_explore` MCP tool) returns the source plus callers and blast radius in
one call — use it before grep-and-read loops.

## Suggested session flow

1. `AGENTS.md` → `ARCHITECTURE.md` → [Current state](../PROGRESS.md#current-state).
2. The spec for the area (`DESIGN.md` / `DATA-MODEL.md`) and the guide for the task.
3. Plan; if it changes a decision, draft an ADR and get the owner's acknowledgement.
4. Implement → `dotnet build -warnaserror` → `dotnet test` → the relevant UI gate.
5. `/winui-code-review` for UI work. Update the docs the change touched. Record
   results and deviations in the relevant plan or PR; update the handoff only
   when shipped status, a blocker, or the next gate changes.
