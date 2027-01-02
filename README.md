<p align="center">
  <img src="./assets/banner.png" alt="IR Track Studio — 2D CAD Track Planning for Immersive Railroading" width="100%" />
</p>

<p align="center">
  <a href="https://github.com/MayukhChakrabortyDX/irstudio/releases/latest"><img src="https://img.shields.io/github/v/release/MayukhChakrabortyDX/irstudio?style=flat-square&color=38bdf8&label=release" alt="Latest Release" /></a>
  <a href="https://github.com/MayukhChakrabortyDX/irstudio/actions/workflows/build.yml"><img src="https://img.shields.io/github/actions/workflow/status/MayukhChakrabortyDX/irstudio/build.yml?branch=main&style=flat-square&label=build" alt="Build Status" /></a>
  <img src="https://img.shields.io/badge/Minecraft-1.21.1%20%7C%201.16.5%20%7C%201.12.2-22c55e?style=flat-square" alt="Minecraft 1.21.1 | 1.16.5 | 1.12.2" />
  <img src="https://img.shields.io/badge/NeoForge-21.1+-f59e0b?style=flat-square" alt="NeoForge 21.1+" />
  <img src="https://img.shields.io/badge/Forge-36.2.42%20%7C%2014.23.5.2860-d97706?style=flat-square" alt="Forge 36.2.42 | 14.23.5.2860" />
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

**IR Track Studio** is a 2D CAD track-planning and junction-building addon for **Immersive Railroading** on **Minecraft 1.21.1 (NeoForge)**, **Minecraft 1.16.5 (Forge)**, and **Minecraft 1.12.2 (Forge)**.

Plan double crossovers, curved switches, multi-track yards, smooth sloped grades, and kilometer-scale mainlines on a crisp top-down terrain map — then commit them directly into your world with optional cut-and-fill civil engineering terrain grading.

## Features

<table>
  <tr>
    <td width="50%" valign="top">
      <h3>2D Top-Down CAD Studio</h3>
      <p><sub>MAP &amp; INTERFACE</sub></p>
      <ul>
        <li>JourneyMap-style terrain with real block textures, biome tinting, relief shading &amp; seabed water.</li>
        <li>North-Up default, <code>0.25–32 px/m</code> adaptive zoom, and region-tile disk caching per client.</li>
        <li>Compact CAD menu bar with persistent per-studio GUI Scale selector (<code>Auto</code>, <code>1x–4x</code>).</li>
      </ul>
    </td>
    <td width="50%" valign="top">
      <h3>Precision Vector Editing</h3>
      <p><sub>DRAW &amp; TRANSFORM</sub></p>
      <ul>
        <li>Line (<kbd>1</kbd>), Tangent Arc (<kbd>2</kbd>), Bézier (<kbd>3</kbd>), S-Curve (<kbd>4</kbd>), plus Chain / Single toggle (<kbd>5</kbd>, default Single).</li>
        <li>Marquee select, copy/cut/paste/dup, 4-corner scaling, Straighten (<kbd>L</kbd>), and full undo/redo.</li>
        <li>Mouse-aim handle rotation (<kbd>E</kbd>) with orbit dial, angle snapping, and wheel length control.</li>
      </ul>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>Guides &amp; Snapping</h3>
      <p><sub>MEASUREMENT</sub></p>
      <ul>
        <li>Scale (<kbd>T</kbd>) and Angle / Edge Arc (<kbd>O</kbd>) guides with <code>[1 Center] [2 Edge Arc]</code> bar &amp; live <code>R/Δ/L</code> readouts.</li>
        <li>Snap to nodes, <code>[RIM]</code>, <code>[DIAMETER]</code>, <code>[TANGENT]</code>, orthogonal lines, and cardinal / 45° / 15° rays.</li>
        <li>Guide Inspector with exact inputs, arm locks, quick nudges, and <kbd>RMB</kbd> direct deletion.</li>
      </ul>
    </td>
    <td width="50%" valign="top">
      <h3>Switches &amp; Track Styles</h3>
      <p><sub>TURNOUTS &amp; PRESETS</sub></p>
      <ul>
        <li>Bidirected port-graph compiler for stub-free straight, curved, and close-range turnouts.</li>
        <li>Presets: Circle, Ellipse, 45°/90° Arc, Crossovers, 2-Track Crossing, and 4-Track Yard Ladder.</li>
        <li>Searchable Style &amp; Ballast Picker (<kbd>B</kbd>) with real block icons and a rotating 3D Track Preview.</li>
      </ul>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>Elevation &amp; Vertical Curves</h3>
      <p><sub>HEIGHT-MAP EDITOR</sub></p>
      <ul>
        <li>Draggable Height-Map handles with ground snap, scroll nudging, and <code>Flat</code> / <code>Surf</code> / <code>Smooth</code> tools.</li>
        <li><code>Y:Surface</code>, <code>Y:Chain</code> &amp; <code>Y:Fix</code> modes with a live Height-Map Build Confirmation modal.</li>
        <li>C1 Fritsch–Carlson vertical tangents with full <code>TrackSmoothing</code> (<code>BOTH</code>, <code>NEAR</code>, <code>FAR</code>, <code>NEITHER</code>).</li>
      </ul>
    </td>
    <td width="50%" valign="top">
      <h3>Grading &amp; Safe Building</h3>
      <p><sub>WORLD COMMIT</sub></p>
      <ul>
        <li>Optional <code>1:1</code> / <code>1:2</code> cut-and-fill terrain grading while protecting existing IR tracks.</li>
        <li>Tick-budgeted chunked server build queue built for kilometer-scale mainline projects.</li>
        <li>Preserved drafts highlight blocked blocks on the 2D map so you can adjust and retry safely.</li>
      </ul>
    </td>
  </tr>
</table>

## Requirements

<table>
  <thead>
    <tr>
      <th align="left">Dependency</th>
      <th align="center">Minecraft 1.21.1<br /><sub>NeoForge</sub></th>
      <th align="center">Minecraft 1.16.5<br /><sub>Forge</sub></th>
      <th align="center">Minecraft 1.12.2<br /><sub>Forge</sub></th>
    </tr>
  </thead>
  <tbody>
    <tr>
      <td><strong>Mod Loader</strong></td>
      <td align="center"><code>NeoForge 21.1+</code></td>
      <td align="center"><code>Forge 36.2.34+</code><br /><sub>(tested 36.2.42)</sub></td>
      <td align="center"><code>Forge 14.23.5.2860</code></td>
    </tr>
    <tr>
      <td><strong>MixinBooter</strong></td>
      <td align="center"><em>Not required</em></td>
      <td align="center"><em>Not required</em><br /><sub>(native Mixin)</sub></td>
      <td align="center"><code>10.7+</code></td>
    </tr>
    <tr>
      <td><strong>Immersive Railroading</strong></td>
      <td align="center"><code>1.11.0+</code></td>
      <td align="center"><code>1.11.0+</code></td>
      <td align="center"><code>1.11.0+</code></td>
    </tr>
    <tr>
      <td><strong>Universal Mod Core</strong></td>
      <td align="center"><code>1.3.2+</code></td>
      <td align="center"><code>1.3.2+</code></td>
      <td align="center"><code>1.3.2+</code></td>
    </tr>
    <tr>
      <td><strong>Track API</strong></td>
      <td align="center"><code>1.3+</code></td>
      <td align="center"><code>1.3+</code></td>
      <td align="center"><code>1.3+</code></td>
    </tr>
    <tr>
      <td><strong>Java Runtime</strong></td>
      <td align="center"><code>Java 21</code></td>
      <td align="center"><code>Java 8</code></td>
      <td align="center"><code>Java 8</code></td>
    </tr>
  </tbody>
</table>

## Controls & Shortcuts

<h3>Tools &amp; Drawing</h3>
<table>
  <thead>
    <tr>
      <th align="left" width="60%">Action</th>
      <th align="right" width="40%">Shortcut</th>
    </tr>
  </thead>
  <tbody>
    <tr>
      <td>Open / Close 2D Track Studio</td>
      <td align="right"><kbd>M</kbd></td>
    </tr>
    <tr>
      <td>Select / Pen / Switch tools</td>
      <td align="right"><kbd>V</kbd> <kbd>P</kbd> <kbd>S</kbd></td>
    </tr>
    <tr>
      <td>Pen modes: Line / Arc / Curve / S-Curve <sub>(X cycles)</sub></td>
      <td align="right"><kbd>1</kbd> <kbd>2</kbd> <kbd>3</kbd> <kbd>4</kbd> <kbd>X</kbd></td>
    </tr>
    <tr>
      <td>Toggle Pen Chain / Single structure <sub>(defaults to Single)</sub></td>
      <td align="right"><kbd>5</kbd></td>
    </tr>
    <tr>
      <td>Start new Pen chain</td>
      <td align="right"><kbd>N</kbd></td>
    </tr>
    <tr>
      <td>Placeable Scale / Angle guides <sub>(1 Center / 2 Edge Arc)</sub></td>
      <td align="right"><kbd>T</kbd> <kbd>O</kbd></td>
    </tr>
    <tr>
      <td>Track Style &amp; Ballast picker <sub>(or Track ▾ → Track Style...)</sub></td>
      <td align="right"><kbd>B</kbd></td>
    </tr>
  </tbody>
</table>

<h3>Editing &amp; Geometry</h3>
<table>
  <thead>
    <tr>
      <th align="left" width="60%">Action</th>
      <th align="right" width="40%">Shortcut</th>
    </tr>
  </thead>
  <tbody>
    <tr>
      <td>Rotate selected node <sub>(Shift reverse · Alt = 1°)</sub></td>
      <td align="right"><kbd>R</kbd> <kbd>Shift</kbd> <kbd>Alt</kbd></td>
    </tr>
    <tr>
      <td>Mouse-aim handle rotation <sub>(Wheel length · Shift 15° · Alt free)</sub></td>
      <td align="right"><kbd>E</kbd> <kbd>Wheel</kbd></td>
    </tr>
    <tr>
      <td>Straighten selected path <sub>(or Straighten in Inspector)</sub></td>
      <td align="right"><kbd>L</kbd></td>
    </tr>
    <tr>
      <td>Flip selected switch</td>
      <td align="right"><kbd>F</kbd></td>
    </tr>
    <tr>
      <td>Direct node elevation <code>Y</code> <sub>(absolute / relative)</sub></td>
      <td align="right"><em>Inspector input</em></td>
    </tr>
    <tr>
      <td>Height-Map editor <sub>(Shift 0.5m · Alt no snap · Dbl-click surf)</sub></td>
      <td align="right"><kbd>Wheel</kbd> <kbd>RMB</kbd></td>
    </tr>
    <tr>
      <td>Delete selected node / guide <sub>(or RMB directly on a guide)</sub></td>
      <td align="right"><kbd>Delete</kbd> <kbd>Backspace</kbd></td>
    </tr>
    <tr>
      <td>Undo / Redo</td>
      <td align="right"><kbd>Ctrl+Z</kbd> <kbd>Ctrl+Y</kbd> <kbd>Ctrl+Shift+Z</kbd></td>
    </tr>
    <tr>
      <td>Copy / Cut / Paste / Duplicate / Select All</td>
      <td align="right"><kbd>Ctrl+C</kbd> <kbd>Ctrl+X</kbd> <kbd>Ctrl+V</kbd> <kbd>Ctrl+D</kbd> <kbd>Ctrl+A</kbd></td>
    </tr>
  </tbody>
</table>

<h3>View, Snapping &amp; Build</h3>
<table>
  <thead>
    <tr>
      <th align="left" width="60%">Action</th>
      <th align="right" width="40%">Shortcut</th>
    </tr>
  </thead>
  <tbody>
    <tr>
      <td>Pan / Zoom map <sub>(drag to pan · scroll to zoom)</sub></td>
      <td align="right"><kbd>Space</kbd> <kbd>MMB</kbd> <kbd>RMB</kbd> <kbd>Wheel</kbd></td>
    </tr>
    <tr>
      <td>Fit view to graph</td>
      <td align="right"><kbd>Home</kbd> <kbd>0</kbd></td>
    </tr>
    <tr>
      <td>Cycle map view <sub>(Topo / CutFill / Flat)</sub></td>
      <td align="right"><kbd>H</kbd></td>
    </tr>
    <tr>
      <td>Cycle elevation mode <sub>(Surface / Chain / Fix)</sub></td>
      <td align="right"><kbd>Y</kbd></td>
    </tr>
    <tr>
      <td>Cycle grid snap</td>
      <td align="right"><kbd>G</kbd></td>
    </tr>
    <tr>
      <td>Build draft in-world</td>
      <td align="right"><kbd>Build</kbd> <kbd>Enter</kbd></td>
    </tr>
  </tbody>
</table>

## Architecture

IR Track Studio uses a **Java 8–compatible shared core** (`platform/`) decoupled from version-specific loader bridges (`adapters/`), enabling clean multi-version support:

```text
irstudio/
├── assets/                     # README branding & visual assets
├── platform/irstudio/core/     # Java 8 shared CAD core (editor, graph, net, adapter contracts)
└── adapters/
    ├── neoforge/1.21.1/        # Active release target (Minecraft 1.21.1, NeoForge 21.1.216)
    ├── forge/1.16.5/           # Active release target (Minecraft 1.16.5, Forge 36.2.42)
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
adapters/neoforge/1.21.1/build/libs/IRTrackStudio-1.21.1-neoforge-0.1.5.jar
```

### Minecraft 1.16.5 (Forge)

Requires **JDK 8** (compilation toolchain) and **JDK 17+** (Gradle runtime, matching CI).

**Linux / macOS:**

```bash
cd adapters/forge/1.16.5
./gradlew build
```

**Windows (PowerShell):**

```powershell
cd adapters/forge/1.16.5
.\gradlew.bat build
```

The built JAR is written to:

```text
adapters/forge/1.16.5/build/libs/IRTrackStudio-1.16.5-forge-0.1.5.jar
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
adapters/forge/1.12.2/build/libs/IRTrackStudio-1.12.2-forge-0.1.5.jar
```

## Release Cycle

IR Track Studio follows a weekly release cycle with new updates published every **Sunday**. Releases are automatically built with SHA-256 checksums via GitHub Actions. See [CHANGELOG.md](CHANGELOG.md) for version history and recent changes.

## License

Licensed under the [MIT License](LICENSE).
