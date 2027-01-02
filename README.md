<p align="center">
  <img src="./assets/banner.png" alt="IR Track Studio — 2D CAD Track Planning for Immersive Railroading" width="100%" />
</p>

<p align="center">
  <a href="https://github.com/MayukhChakrabortyDX/irstudio/releases/latest"><img src="https://img.shields.io/github/v/release/MayukhChakrabortyDX/irstudio?style=flat-square&color=38bdf8&label=release" alt="Latest Release" /></a>
  <a href="https://github.com/MayukhChakrabortyDX/irstudio/actions/workflows/build.yml"><img src="https://img.shields.io/github/actions/workflow/status/MayukhChakrabortyDX/irstudio/build.yml?branch=main&style=flat-square&label=build" alt="Build Status" /></a>
  <img src="https://img.shields.io/badge/Minecraft-1.21.1-22c55e?style=flat-square" alt="Minecraft 1.21.1" />
  <img src="https://img.shields.io/badge/NeoForge-21.1+-f59e0b?style=flat-square" alt="NeoForge 21.1+" />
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

**IR Track Studio** is a 2D CAD track-planning and junction-building addon for **Immersive Railroading** on **Minecraft 1.21.1 (NeoForge)**.

Plan double crossovers, curved switches, multi-track yards, smooth sloped grades, and kilometer-scale mainlines on a crisp top-down terrain map — then commit them directly into your world with optional cut-and-fill civil engineering terrain grading.

## Features

<table>
  <tr>
    <td width="50%" valign="top">
      <h3>2D Top-Down CAD Studio</h3>
      <ul>
        <li>JourneyMap-style terrain map rendered from real block textures, biome tinting, directional relief shading, ground-only contours, and seabed-blended water.</li>
        <li>North-Up default orientation saved per client with adaptive zoom (<code>0.25–32 px/m</code>) and region-tile disk caching.</li>
        <li>Compact CAD menu bar (<code>IR Studio 1 │ Edit ▾ View ▾ Snap ▾ Track ▾</code>) with a persistent per-studio <strong>GUI Scale</strong> selector (<code>Auto</code>, <code>1x–4x</code>).</li>
      </ul>
    </td>
    <td width="50%" valign="top">
      <h3>Precision Vector Track Editing</h3>
      <ul>
        <li>Pen modes: <strong>Line</strong> (<code>1</code>), <strong>Tangent Arc</strong> (<code>2</code>), <strong>Bézier Curve</strong> (<code>3</code>), and <strong>S-Curve</strong> (<code>4</code>), plus a <strong>Chain / Single</strong> toggle (<code>5</code>, defaults to <code>Single</code>).</li>
        <li>Figma-style marquee selection, click-vs-drag deadzone, 2D XZ hit-testing, copy/cut/paste/duplicate, 4-corner bounding-box scaling, <strong>Straighten</strong> (<code>L</code>), and full undo/redo.</li>
        <li>Interactive mouse-aim handle rotation (<code>E</code>) with a virtual orbit dial, snapping, and scroll-wheel length control.</li>
      </ul>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>Guides, Protractors &amp; Snapping</h3>
      <ul>
        <li>Placeable persistent <strong>Scale</strong> (<code>T</code>) and <strong>Angle / Edge Arc</strong> (<code>O</code>) guides with floating <code>[1 Center] [2 Edge Arc]</code> sub-bar and live <code>R / Δ / L</code> readouts.</li>
        <li>Advanced snapping to track nodes, rims (<code>[RIM]</code>), collinear diameter axes (<code>[DIAMETER]</code>), tangent radii (<code>[TANGENT]</code>), orthogonal alignments, and cardinal/<code>45°</code>/<code>15°</code> rays.</li>
        <li>Bottom-right <strong>Guide Inspector</strong> with exact numeric inputs, endpoint/arm locks (<code>Lock A/B</code>, <code>Lock Base/Ray</code>, <code>Lock Edge/End</code>), quick nudges, and RMB deletion.</li>
      </ul>
    </td>
    <td width="50%" valign="top">
      <h3>Switches, Presets &amp; Track Styles</h3>
      <ul>
        <li>Unified bidirected port-graph compiler for stub-free straight, curved, and close-range turnouts.</li>
        <li>Non-destructive presets grouped into <strong>Curves &amp; Arcs</strong> (Circle, Ellipse, 45°/90° Arc) and <strong>Junctions &amp; Yards</strong> (Single/Double Crossover, 2-Track Crossing, 4-Track Yard Ladder).</li>
        <li>Searchable <strong>Track Style &amp; Ballast Picker</strong> (<code>B</code>) with real block icons, deduplicated bed/fill lists, gauge &amp; crossing options, and a rotating <strong>3D Track Preview</strong>.</li>
      </ul>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>Elevation &amp; Vertical Curves</h3>
      <ul>
        <li>Interactive bottom-left <strong>Height-Map / Elevation Profile</strong> editor with vertical draggable handles, ground snapping, scroll nudging, and <code>Flat</code> / <code>Surf</code> / <code>Smooth</code> actions.</li>
        <li><code>Y:Surface</code>, <code>Y:Chain</code>, and <code>Y:Fix</code> elevation modes with a live <strong>Height-Map Build Confirmation</strong> modal whenever nodes span uneven elevations.</li>
        <li>C<sup>1</sup>-continuous Fritsch–Carlson vertical tangents with full <code>TrackSmoothing</code> (<code>BOTH</code>, <code>NEAR</code>, <code>FAR</code>, <code>NEITHER</code>) support.</li>
      </ul>
    </td>
    <td width="50%" valign="top">
      <h3>Grading &amp; Safe In-World Building</h3>
      <ul>
        <li>Optional civil-engineering <strong>cut-and-fill terrain grading</strong> (<code>1:1</code> / <code>1:2</code> slopes) along the corridor while protecting existing Immersive Railroading tracks.</li>
        <li>Tick-budgeted chunked server build queue for kilometer-scale projects.</li>
        <li>Preserved drafts highlight any blocked block directly on the 2D map so you can adjust and retry safely.</li>
      </ul>
    </td>
  </tr>
</table>

## Requirements

| Dependency | Version |
|---|---|
| **Minecraft** | `1.21.1` |
| **NeoForge** | `21.1+` *(built against `21.1.216`)* |
| **Immersive Railroading** | `1.11.0+` |
| **Universal Mod Core** | `1.3.2+` |
| **Track API** | `1.3+` |

## Controls & Shortcuts

Press **`M`** in-game to open or close the 2D Track Studio.

### Tools & Drawing

| Action | Key / Control |
|---|---|
| Open / Close 2D Track Studio | `M` |
| Select / Pen / Switch tools | `V` / `P` / `S` |
| Pen modes: Line / Arc / Curve / S-Curve | `1` / `2` / `3` / `4` (`X` cycles) |
| Toggle Pen `Chain` / `Single` structure | `5` *(defaults to `Single`)* |
| Start new Pen chain | `N` |
| Placeable Scale / Angle guides | `T` / `O` (`1` Center / `2` Edge Arc) |
| Track Style & Ballast picker | `B` *(or `Track ▾ → Track Style...`)* |

### Editing & Geometry

| Action | Key / Control |
|---|---|
| Rotate selected node | `R` (`Shift` reverse, `Alt` = `1°`) |
| Interactive mouse-aim handle rotation | `E` *(scroll: length, `Shift`: `15°`, `Alt`: free)* |
| Straighten selected path | `L` *(or `Straighten` in Inspector)* |
| Flip selected switch | `F` |
| Direct node elevation `Y` | `72` / `-10` (absolute) · `+5` / `~-3` (relative) |
| Height-Map editor | Drag handle (`Shift`: `0.5m`, `Alt`: no snap) · Wheel (`±1m`) · Double-click / RMB (surface) |
| Delete selected node / guide | `Delete` / `Backspace` *(or RMB directly on a guide)* |
| Undo / Redo | `Ctrl+Z` / `Ctrl+Y` (`Ctrl+Shift+Z`) |
| Copy / Cut / Paste / Duplicate / Select All | `Ctrl+C` / `Ctrl+X` / `Ctrl+V` / `Ctrl+D` / `Ctrl+A` |

### View, Snapping & Build

| Action | Key / Control |
|---|---|
| Pan / Zoom map | `Space` / MMB / RMB drag · Mouse wheel |
| Fit view to graph | `Home` / `0` |
| Cycle map view (`Topo` / `CutFill` / `Flat`) | `H` |
| Cycle elevation mode (`Surface` / `Chain` / `Fix`) | `Y` |
| Cycle grid snap | `G` |
| Build draft in-world | `Build` button or `Enter` |

## Architecture

IR Track Studio uses a **Java 8–compatible shared core** (`platform/`) decoupled from version-specific loader bridges (`adapters/`), enabling clean multi-version support:

```text
irstudio/
├── assets/                     # README branding & visual assets
├── platform/irstudio/core/     # Java 8 shared CAD core (editor, graph, net, adapter contracts)
└── adapters/
    ├── neoforge/1.21.1/        # Active release target (Minecraft 1.21.1, NeoForge 21.1.216)
    ├── forge/1.16.5/           # Scaffolded adapter target
    ├── forge/1.12.2/           # Scaffolded adapter target
    └── fabric/                 # Scaffolded adapter target
```

## Building from Source

Requires **JDK 21** for the Minecraft 1.21.1 NeoForge adapter.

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

## Release Cycle

IR Track Studio follows a weekly release cycle with new updates published every **Sunday**. Releases are automatically built with SHA-256 checksums via GitHub Actions. See [CHANGELOG.md](CHANGELOG.md) for version history and recent changes.

## License

Licensed under the [MIT License](LICENSE).
