<p align="center">
  <img src="./assets/banner.png" alt="IR Track Studio — 2D CAD Track Planning for Immersive Railroading" width="100%" />
</p>

# IR Track Studio

[![Latest Release](https://img.shields.io/github/v/release/MayukhChakrabortyDX/irstudio?style=flat-square&color=38bdf8&label=release)](https://github.com/MayukhChakrabortyDX/irstudio/releases/latest)
[![Build Status](https://img.shields.io/github/actions/workflow/status/MayukhChakrabortyDX/irstudio/build.yml?branch=main&style=flat-square&label=build)](https://github.com/MayukhChakrabortyDX/irstudio/actions/workflows/build.yml)
![Minecraft 1.21.1 | 1.16.5 | 1.12.2](https://img.shields.io/badge/Minecraft-1.21.1%20%7C%201.16.5%20%7C%201.12.2-22c55e?style=flat-square)
![Immersive Railroading 1.11.0+](https://img.shields.io/badge/Immersive%20Railroading-1.11.0+-ef4444?style=flat-square)
[![License: MIT](https://img.shields.io/badge/License-MIT-64748b?style=flat-square)](LICENSE)

2D CAD track-planning and junction-building addon for **Immersive Railroading** on Minecraft **1.21.1 (NeoForge)**, **1.16.5 (Forge)**, and **1.12.2 (Forge)**.

Plan straight tracks, curves, double crossovers, curved switches, multi-track yards, and sloped grades on a top-down terrain map, then commit them into the world with optional cut-and-fill terrain grading.

---

## Supported Versions & Requirements

| Dependency | 1.21.1 (NeoForge) | 1.16.5 (Forge) | 1.12.2 (Forge) |
| --- | --- | --- | --- |
| **Mod Loader** | NeoForge `21.1+` | Forge `36.2.34+` (tested `36.2.42`) | Forge `14.23.5.2860` |
| **Mixin** | Native | Native (Sponge Mixin) | MixinBooter `10.7+` |
| **Immersive Railroading** | `1.11.0+` | `1.11.0+` | `1.11.0+` |
| **Universal Mod Core** | `1.3.2+` | `1.3.2+` | `1.3.2+` |
| **Track API** | `1.3+` | `1.3+` | `1.3+` |
| **Runtime Java** | Java 21 | Java 8 | Java 8 |
| **Build JDKs (CI)** | JDK 21 | JDK 8 toolchain + JDK 17 Gradle | JDK 8 toolchain + JDK 21 Gradle |

---

## Features

- **2D Top-Down CAD Map**: JourneyMap-style terrain rendering using block textures, biome tinting, relief shading, seabed water depth, North-Up default, adaptive `0.25–32 px/m` zoom, per-client region-tile disk cache, and per-studio GUI scale (`Auto`, `1x–4x`).
- **Vector Track Editing**: Line (`1`), Tangent Arc (`2`), Bézier (`3`), S-Curve (`4`), Chain/Single toggle (`5`, default Single), marquee select, copy/cut/paste/duplicate, 4-corner scaling, Straighten (`L`), mouse-aim handle rotation (`E`), and full undo/redo.
- **Guides & Snapping**: Scale (`T`) and Angle / Edge Arc (`O`) guides (`[1 Center] [2 Edge Arc]`) with live `R/Δ/L` readouts, node/`[RIM]`/`[DIAMETER]`/`[TANGENT]`/orthogonal/angle snapping, Guide Inspector with arm locks, and direct RMB guide deletion.
- **Switches, Presets & Styles**: Bidirected port-graph compiler for stub-free straight, curved, and close-range switches; presets for circles, ellipses, arcs, crossovers, crossings, and yard ladders; searchable Track Style & Ballast picker (`B`) with block icons and rotating 3D track preview.
- **Elevation & Vertical Curves**: Interactive Height-Map editor with draggable handles, ground snapping, `Flat`/`Surf`/`Smooth` tools, `Y:Surface`/`Y:Chain`/`Y:Fix` modes, live build confirmation modal, and C1 Fritsch–Carlson vertical tangents (`BOTH`, `NEAR`, `FAR`, `NEITHER`).
- **Grading & Safe World Commit**: Optional `1:1` / `1:2` cut-and-fill terrain grading that protects existing IR tracks, tick-budgeted chunked server build queue, and blocked-block highlighting on preserved drafts.

---

## Controls & Shortcuts

| Category | Action | Shortcut |
| --- | --- | --- |
| **Tools** | Open / close 2D Track Studio | `M` |
| **Tools** | Select / Pen / Switch tools | `V` / `P` / `S` |
| **Tools** | Pen mode: Line / Arc / Curve / S-Curve (cycle) | `1` `2` `3` `4` (`X`) |
| **Tools** | Toggle Pen Chain / Single structure | `5` |
| **Tools** | Start new Pen chain | `N` |
| **Tools** | Place Scale / Angle guide (`1 Center` / `2 Edge Arc`) | `T` / `O` |
| **Tools** | Track Style & Ballast picker | `B` |
| **Edit** | Rotate selected node (`Shift` reverse, `Alt` = `1°`) | `R` |
| **Edit** | Mouse-aim handle rotation (`Wheel` length, `Shift` `15°`, `Alt` free) | `E` |
| **Edit** | Straighten selected path | `L` |
| **Edit** | Flip selected switch | `F` |
| **Edit** | Height-Map adjust (`Shift` `0.5m`, `Alt` free, double-click surface) | `Wheel` / `RMB` |
| **Edit** | Delete selected node or guide | `Delete` / `Backspace` / `RMB` |
| **Edit** | Undo / Redo | `Ctrl+Z` / `Ctrl+Y` / `Ctrl+Shift+Z` |
| **Edit** | Copy / Cut / Paste / Duplicate / Select All | `Ctrl+C` / `Ctrl+X` / `Ctrl+V` / `Ctrl+D` / `Ctrl+A` |
| **View** | Pan / Zoom map | `Space` / `MMB` / `RMB` / `Wheel` |
| **View** | Fit view to graph | `Home` / `0` |
| **View** | Cycle map mode (`Topo` / `CutFill` / `Flat`) | `H` |
| **View** | Cycle elevation mode (`Surface` / `Chain` / `Fix`) | `Y` |
| **View** | Cycle grid snap | `G` |
| **Build** | Commit draft in-world | `Build` / `Enter` |

---

## Architecture

```text
irstudio/
├── project.groovy              # Shared mod metadata (mod_id, mod_name, mod_version, mod_group)
├── platform/irstudio/core/     # Pure Java 8 shared CAD core (editor, graph, net, adapter interfaces)
├── adapters/
│   ├── neoforge/1.21.1/        # Minecraft 1.21.1 / NeoForge 21.1.216 (Java 21)
│   ├── forge/1.16.5/           # Minecraft 1.16.5 / Forge 36.2.42 (Java 8, native Mixin, Official mappings)
│   ├── forge/1.12.2/           # Minecraft 1.12.2 / Forge 14.23.5.2860 (Java 8, MixinBooter)
│   └── fabric/                 # Scaffolded target
└── .github/workflows/          # CI build (build.yml) and tagged release (release.yml) workflows
```

### Engineering Rules (for Contributors & Agents)

1. **Keep core pure Java 8**: `platform/irstudio/core/` must compile with Java 8 syntax, JDK 8 stdlib, and zero Minecraft/Forge/NeoForge/UMC dependencies (verified on 1.21.1 by `./gradlew checkPlatformJava8`).
2. **All loader-specific code lives in `adapters/<loader>/<mc_version>/`**: Do not modify `platform/irstudio/core/` for a single MC version unless fixing a verified bug.
3. **Use `project.groovy` for metadata**: All adapters apply `../../../project.groovy` for `mod_id`, `mod_name`, `mod_version`, and `mod_group`.
4. **Reuse UMC subsystems**: Networking (`cam72cam.mod.net.Packet`), keybinds (`Keyboard.registerKey`), client ticks (`ClientEvents.TICK`), and player messaging (`PlayerMessage`) go through Universal Mod Core rather than loader-specific APIs.
5. **IR mixins stay unmapped**: `RailInfoMixin`, `BuilderIteratorMixin`, `BuilderSwitchMixin`, `TileRailBaseMixin`, and `RailBaseModelMixin` target Immersive Railroading with `remap = false`.
6. **1.16.5 & 1.12.2 packet size cap**: Both versions enforce a `32,767`-byte C2S custom-payload limit; `ForgeNetworkAdapter` batches serialized entries under `28,000` bytes.

---

## Building from Source

### 1.21.1 (NeoForge)

Requires **JDK 21**.

```bash
cd adapters/neoforge/1.21.1
./gradlew build          # Windows: .\gradlew.bat build
./gradlew runClient      # Launch dev client
```

Output: `adapters/neoforge/1.21.1/build/libs/IRTrackStudio-1.21.1-neoforge-0.1.5.jar`

### 1.16.5 (Forge)

Requires **JDK 8** (compile/run toolchain) and **JDK 17+** (Gradle 8.14 runtime).

```bash
cd adapters/forge/1.16.5
./gradlew build          # Windows: .\gradlew.bat build
./gradlew runClient      # Launch dev client
```

Output: `adapters/forge/1.16.5/build/libs/IRTrackStudio-1.16.5-forge-0.1.5.jar`

### 1.12.2 (Forge)

Requires **JDK 8** (compile/run toolchain) and **JDK 21** (Gradle 8.14 runtime).

```bash
cd adapters/forge/1.12.2
./gradlew build          # Windows: .\gradlew.bat build
./gradlew runClient      # Launch dev client
```

Output: `adapters/forge/1.12.2/build/libs/IRTrackStudio-1.12.2-forge-0.1.5.jar`

---

## Releases & License

- Pushing a `v<mod_version>` tag (matching `project.groovy`) triggers `.github/workflows/release.yml` to build all three adapters, generate SHA-256 checksums, and publish a GitHub Release.
- See [CHANGELOG.md](CHANGELOG.md) for version history.
- Licensed under the [MIT License](LICENSE).
