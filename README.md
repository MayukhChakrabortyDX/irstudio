<p align="center">
  <img src="src/main/resources/logo.png" alt="IR Track Studio Logo" width="128" height="128" />
</p>

# IR Track Studio

A 2D CAD track-planning and junction-building addon for **Immersive Railroading** on **Minecraft 1.21.1 (NeoForge)**.

Design complex double crossovers, curved switches, multi-track yards, smooth sloped grades, and kilometer-scale mainlines on a crisp top-down terrain map — then commit them directly into your world with optional cut-and-fill civil engineering terrain grading.

## Key Features

- **2D Top-Down CAD Studio** — JourneyMap-style crisp terrain map (North-Up default, orientation saved per client) rendered from real block textures, biome tinting, directional relief shading, ground-only contours, and seabed-blended water.
- **Compact CAD Menu Bar & Studio GUI Scale** — Left-grouped `IR Studio 0.1.0 │ Edit ▾ View ▾ Snap ▾ Track ▾` dropdowns, right-grouped status readout and `Build` action, and a persistent per-studio **GUI Scale** selector (`Auto`, `1x–4x`) that adapts cleanly for smaller screens without changing vanilla Minecraft's GUI scale.
- **Pen Tool Track Modes & Single-Structure Mode** — Switch seamlessly between `1 Line`, `2 Arc` (3-point from scratch or tangent-continued on a chain), `3 Curve` (Figma-style click-and-drag Bézier handles), and `4 S-Curve` (parallel offset transitions), plus a `5 Chain / Single` toggle that automatically releases the connection and returns to Select mode once a single structure is placed.
- **Figma-Style Vector Track Editing** — Marquee-select blocks, drag nodes/handles with a click-vs-drag deadzone and 2D XZ hit-testing, copy/cut/paste/duplicate, drag-to-scale from 4 bounding-box corners, and full undo/redo.
- **Interactive Height-Map / Elevation Profile Editor** — Live connected-chain tracing with vertical draggable node handles, magnetic ground snapping (`Shift` for `0.5m` increments, `Alt` to bypass ground snap), mouse-wheel height nudging, double-click/RMB snap to surface, one-click `Flat` / `Surf` / `Smooth` (constant-grade ramp) controls, expandable plot view, and live 2D map cross-highlighting.
- **Elevation Modes & Pre-Build Safety Warning** — Choose between `Y:Surface` (default terrain height), `Y:Chain`, and `Y:Fix`, with a pre-build warning modal whenever nodes span uneven elevations so you never accidentally grade or break tracks.
- **Stub-Free Switches & Non-Destructive Presets** — Unified bidirected port-graph compiler supporting straight, curved, and close-range turnouts, plus non-destructive presets (Circle, Ellipse, 45°/90° Arc, Single/Double Crossover, 2-Track Crossing, 4-Track Yard Ladder) stamped alongside existing tracks with full undo/redo.
- **Smooth Vertical Curves** — C¹-continuous Fritsch–Carlson vertical tangents across nodes with full `TrackSmoothing` (`BOTH`, `NEAR`, `FAR`, `NEITHER`) support.
- **Placeable Scale & Protractor Guides with Snapping** — Place persistent rulers and protractors that snap to track nodes, other guides, tracks, orthogonal red alignment lines, and cardinal/45°/90°/15° sight rays.
- **Track Style, Rail Bed & Ballast Picker** — Searchable modal with real block icons, deduplicated rail bed / bed fill lists, gauge selection, grade crossing toggle, and an interactive rotating **3D Track Preview**.
- **Civil-Engineering Cut-and-Fill Grading** — Optional `1:1` / `1:2` sloped embankments and mountain valley cuts along the track corridor while protecting existing Immersive Railroading tracks.
- **Kilometer-Scale Streaming & Safe Retry** — Region-tile streaming cache with disk persistence, adaptive zoom (`0.25–32 px/m`), tick-budgeted chunked server building, and preserved drafts highlighting any blocked block on the 2D map for quick retry.

## Requirements

- **Minecraft**: `1.21.1`
- **NeoForge**: `21.1+`
- **Immersive Railroading**: `1.11.0+`
- **Universal Mod Core**: `1.3.2+`
- **Track API**: `1.3+`

## Quick Start & Controls

| Action | Key / Control |
|---|---|
| Open / Close 2D Track Studio | `M` |
| Select / Pen / Switch tools | `V` / `P` / `S` |
| Pen modes: Line / Arc / Curve / S-Curve | `1` / `2` / `3` / `4` (`X` cycles) |
| Toggle Pen `Chain` / `Single` structure | `5` (in Pen mode) |
| Start new Pen chain | `N` |
| Placeable Scale / Protractor guides | `T` / `O` |
| Track Style & Ballast picker | `B` (or `Track ▾ → Track Style...`) |
| Cycle map view (`Topo` / `CutFill` / `Flat`) | `H` |
| Cycle elevation mode (`Surface` / `Chain` / `Fix`) | `Y` |
| Cycle grid snap | `G` |
| Rotate selected node (`Shift` reverse, `Alt` = `1°`) | `R` |
| Flip selected switch | `F` |
| Fit view to graph | `Home` / `0` |
| Build draft in-world | `Build` button or `Enter` |
| Delete selected node / guide | `Delete` or `Backspace` |
| Pan / Zoom map | `Space` / MMB / RMB drag · Mouse wheel |
| Undo / Redo | `Ctrl+Z` / `Ctrl+Y` (`Ctrl+Shift+Z`) |
| Copy / Cut / Paste / Duplicate / Select All | `Ctrl+C` / `Ctrl+X` / `Ctrl+V` / `Ctrl+D` / `Ctrl+A` |
| Direct node elevation `Y` | Plain number (`72`, `-10`) = absolute · `+5` / `~-3` = relative shift |
| Height-Map editor | Drag handle = `Y` (`Shift`: `0.5m`, `Alt`: no ground snap) · Wheel = `±1m` · Double-click / RMB = snap to surface |

## Building from Source

Requires **JDK 21**.

```bash
./gradlew build
```

On Windows:

```powershell
.\gradlew.bat build
```

The built JAR will be output to `build/libs/IRTrackStudio-1.21.1-neoforge-0.1.0.jar`.

## License

Licensed under the [MIT License](LICENSE).
