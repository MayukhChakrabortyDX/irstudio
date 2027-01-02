<p align="center">
  <img src="./assets/banner.png" alt="IR Track Studio — 2D CAD Track Planning for Immersive Railroading" width="100%" />
</p>

<p align="center">
  <a href="https://github.com/MayukhChakrabortyDX/irstudio/releases/latest"><img src="https://img.shields.io/github/v/release/MayukhChakrabortyDX/irstudio?style=flat-square&color=38bdf8&label=release" alt="Latest Release" /></a>
  <a href="https://github.com/MayukhChakrabortyDX/irstudio/actions/workflows/build.yml"><img src="https://img.shields.io/github/actions/workflow/status/MayukhChakrabortyDX/irstudio/build.yml?branch=main&style=flat-square&label=build" alt="Build Status" /></a>
  <img src="https://img.shields.io/badge/Minecraft-1.21.1%20%7C%201.12.2-22c55e?style=flat-square" alt="Minecraft 1.21.1 | 1.12.2" />
  <img src="https://img.shields.io/badge/NeoForge-21.1+-f59e0b?style=flat-square" alt="NeoForge 21.1+" />
  <img src="https://img.shields.io/badge/Forge-14.23.5.2860-d97706?style=flat-square" alt="Forge 14.23.5.2860" />
  <img src="https://img.shields.io/badge/Immersive%20Railroading-1.11.0+-ef4444?style=flat-square" alt="Immersive Railroading 1.11.0+" />
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-64748b?style=flat-square" alt="MIT License" /></a>
</p>

<p align="center">
  <a href="#features">Features</a> &nbsp;&bull;&nbsp;
  <a href="#requirements">Requirements</a> &nbsp;&bull;&nbsp;
  <a href="#controls--shortcuts">Controls</a> &nbsp;&bull;&nbsp;
  <a href="#architecture">Architecture</a> &nbsp;&bull;&nbsp;
  <a href="#building-from-source">Building</a> &nbsp;&bull;&nbsp;
  <a href="#release-cycle">Releases</a> &nbsp;&bull;&nbsp;
  <a href="#license">License</a>
</p>

---

**IR Track Studio** is a 2D CAD track-planning and junction-building addon for **Immersive Railroading** on **Minecraft 1.21.1 (NeoForge)** and **Minecraft 1.12.2 (Forge)**.

Plan double crossovers, curved switches, multi-track yards, smooth sloped grades, and kilometer-scale mainlines on a crisp top-down terrain map — then commit them directly into your world with optional cut-and-fill civil engineering terrain grading.

## Features

<p align="center">
  <img src="./assets/features.svg" alt="IR Track Studio Features: 2D Top-Down CAD Studio, Precision Vector Track Editing, Guides Protractors and Snapping, Switches Presets and Track Styles, Elevation and Vertical Curves, Grading and Safe In-World Building" width="100%" />
</p>

## Requirements

<p align="center">
  <img src="./assets/requirements.svg" alt="Requirements: Minecraft 1.21.1 (NeoForge 21.1+, Immersive Railroading 1.11.0+, Universal Mod Core 1.3.2+, Track API 1.3+) and Minecraft 1.12.2 (Forge 14.23.5.2860, MixinBooter 10.7+, Immersive Railroading 1.11.0+, Universal Mod Core 1.3.2+, Track API 1.3+)" width="100%" />
</p>

## Controls & Shortcuts

<p align="center">
  <img src="./assets/controls.svg" alt="IR Track Studio Controls and Shortcuts: Tools & Drawing (M, V/P/S, 1-4, X, 5, N, T/O, B), Editing & Geometry (R, E, L, F, direct Y, Height-Map editor, Delete/Backspace, Ctrl+Z/Y/Shift+Z, Ctrl+C/X/V/D/A), View, Snapping & Build (Space/MMB/RMB/Wheel, Home/0, H, Y, G, Build/Enter)" width="100%" />
</p>

## Architecture

IR Track Studio uses a **Java 8–compatible shared core** (`platform/`) decoupled from version-specific loader bridges (`adapters/`), enabling clean multi-version support:

```text
irstudio/
├── assets/                     # README branding & visual assets
├── platform/irstudio/core/     # Java 8 shared CAD core (editor, graph, net, adapter contracts)
└── adapters/
    ├── neoforge/1.21.1/        # Active release target (Minecraft 1.21.1, NeoForge 21.1.216)
    ├── forge/1.16.5/           # Scaffolded adapter target
    ├── forge/1.12.2/           # Active release target (Minecraft 1.12.2, Forge 14.23.5.2860)
    └── fabric/                 # Scaffolded adapter target
```

## Building from Source

### Minecraft 1.21.1 (NeoForge)

Requires **JDK 21**.

**Linux / macOS:**

```bash
cd adapters/neoforge/1.21.1
./gradlew build
```

**Windows (PowerShell):**

```powershell
cd adapters/neoforge/1.21.1
.\gradlew.bat build
```

The built JAR is written to:

```text
adapters/neoforge/1.21.1/build/libs/IRTrackStudio-1.21.1-neoforge-0.1.3.jar
```

### Minecraft 1.12.2 (Forge)

Requires **JDK 8** (compilation toolchain) and **JDK 21** (Gradle runtime, matching CI).

**Linux / macOS:**

```bash
cd adapters/forge/1.12.2
./gradlew build
```

**Windows (PowerShell):**

```powershell
cd adapters/forge/1.12.2
.\gradlew.bat build
```

The built JAR is written to:

```text
adapters/forge/1.12.2/build/libs/IRTrackStudio-1.12.2-forge-0.1.3.jar
```

## Release Cycle

IR Track Studio follows a weekly release cycle with new updates published every **Sunday**. Releases are automatically built with SHA-256 checksums via GitHub Actions. See [CHANGELOG.md](CHANGELOG.md) for version history and recent changes.

## License

Licensed under the [MIT License](LICENSE).
