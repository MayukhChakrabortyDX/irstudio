# Changelog

All notable changes to **IR Track Studio** will be documented in this file.

## [0.1.5] - 2027-01-02

### Added
- **Minecraft 1.16.5 Forge Adapter** (`adapters/forge/1.16.5/`): Full Java 8 Forge 36.2.42 adapter reusing `platform/irstudio/core` with native Sponge Mixin support, Official Mojang Mappings, batched `MatrixStack`/`Tessellator` rendering, nested OpenGL scissor stack, `EditBox` hint overlays, and byte-measured UMC packet batching.
- **CI & Release Workflows**: Added `build-1-16-5-forge` (Temurin JDK 8 + JDK 17) to `.github/workflows/build.yml` and `.github/workflows/release.yml`, and added 1.16.5 Forge requirements to release notes.

## [0.1.4] - 2027-01-02

### Added
- **Minecraft 1.12.2 Forge Support** (`adapters/forge/1.12.2/`): Added full Minecraft 1.12.2 Forge (`14.23.5.2860`) adapter with MixinBooter support, reusing the shared `platform/irstudio/core` codebase (no additional gameplay features).

## [0.1.3] - 2026-12-31

- **Improved the snapping and rotation mechanism**

## [0.1.2] - 2026-12-30

### Changed
- **Pen Single Default & Unified Tangent Arc**: Pen tool now defaults to `[5 Single]` structure mode, and `2 Arc` always previews & places tangent circular arcs from new nodes (automatically inheriting compass/guide tangent yaw when anchored on a guide).

### Added
- **Collinear Diameter Lineup & Surface-Touch Tangent Snapping**: Angle & Edge Arc guides now snap to existing circle rims (`[RIM]`), collinear diameter axes (`[DIAMETER]`), and exact external/internal/enclosing tangent radii (`[TANGENT]`) for S-curves and compound curves.
- **Interactive Handle Rotation (`E`)**: Press `E` on a selected single node to hide the OS cursor and rotate the handle smoothly with a virtual orbit dial (parallel guide/track/circle-tangent/cardinal/`45°` snapping, `Shift` = `15°`, `Alt` = free-form unlock & handle length drag, scroll-wheel length adjustment, RMB/MMB pan, click/`E`/`Enter` to apply, and `Esc` to cancel).

## [0.1.1] - 2026-12-30

### Fixed
- **Closely Placed Switches Forcing Trains Straight**: Added `TileRailBaseMixin` to prefer a switch's diverging child leg (`CUSTOM`/`TURN`) over its parent `SWITCH` root when building Immersive Railroading's stacked-block overlap cache (`TileRailBase.tiles`). Previously, `BuilderBase.build()` burying a child gag beneath a short switch's midpoint `TileRail` caused `putIfAbsent` to drop the child leg and ignore `SwitchState.TURN`. Works retroactively on already-built tracks without rebuilding.
- **Switch Parent `TileRail` Placement**: Updated `CommitGraphPacket.avoidTileRailCollision` and `ServerBuildQueue` to steer newly built switch parent `TileRail` blocks onto non-overlapping gag cells outside their child diverging leg's footprint whenever space permits.

## [0.1.0] - 2026-12-30

### Added
- 2D top-down CAD Track Studio (`M`) with JourneyMap-style terrain rendering (`Topo`, `CutFill`, `Flat`), North-Up default orientation saved per client, and region-tile disk caching.
- Compact CAD top menu bar (`IR Studio 1 │ Edit ▾ View ▾ Snap ▾ Track ▾` and right-aligned status summary `│ Build`) and balanced bottom tool bar with Minecraft-styled beveled panels and slots.
- Persistent per-studio **GUI Scale** selector (`Auto`, `1x–4x`) in `View ▾` that adapts Track Studio screens for smaller displays without affecting vanilla Minecraft.
- Pen tool shape selector (`1 Line`, `2 Arc` 3-point/tangent, `3 Curve` click-drag Bézier, `4 S-Curve`) and `5 Chain / Single` structure toggle (selects the newly placed structure and switches to Select mode).
- **Straighten** tool (`L` or Full-Structure Inspector button) that aligns selected intermediate nodes onto the XZ chord while preserving Y elevations and switch axes.
- Unified bidirected port-graph compiler for stub-free straight, curved, and close-range switches, crossings, and non-destructive presets organized into **Curves & Arcs** (`Radius` control) and **Junctions & Yards** with full undo/redo.
- Interactive bottom-left **Height-Map / Elevation Profile** editor with live chain tracing, vertical draggable node handles, ground snapping, scroll nudging, double-click/RMB surface snap, `Flat` / `Surf` / `Smooth` quick actions, and 2D map cross-highlighting.
- Elevation modes (`Y:Surface`, `Y:Chain`, `Y:Fix`), direct `Yaw`/`Y`/`H`/`R` inputs, and a live **Height-Map Build Confirmation** overlay modal rendered over the studio when nodes span uneven elevations.
- Placeable persistent Scale (`T`) and Angle (`O`) guides with a floating **`[1 Center] [2 Edge Arc]`** sub-bar. **Edge Arc** starts from an existing track edge, snaps the center along the perpendicular normal with tangent lock, highlights the outer circumference arc with entry/exit tangent arrows and `R / Δ / L` readout, and supports pinned-edge radius rescaling.
- **Bottom-Right Guide Inspector** with custom Length/Bearing/Sweep/Radius inputs, quick nudges, endpoint/arm locks (`Lock A`/`B`, `Lock Base`/`Ray`, `Lock Edge`/`End`) marked with red lock rings and enforced during dragging, `Snap Grid`, and `Delete`. Also supports individual RMB guide deletion and type-specific clearing from `Edit ▾`.
- **Parallel Yaw-Handle Snapping** that snaps track handles within `4°` parallel to Scale, Angle, and Edge Arc guides with a dashed cyan sight ray and angle badge (`Shift` = `15°`, `Alt` = freehand).
- Searchable **Track Style & Ballast** overlay modal (`B`) rendered over the live studio with deduplicated rail bed/fill lists, real block icons, gauge/crossing/smoothing options, and an interactive rotating 3D Track Preview.
- Optional civil-engineering cut-and-fill terrain grading (`1:1` / `1:2`) and tick-budgeted server build queue with safe retry on blocked placement.
- 2D XZ hit-testing for nodes, handles, straight edges, and curves, plus a `3.5px` click-vs-drag deadzone and cyan node hover highlight.
