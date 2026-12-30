# Changelog

All notable changes to **IR Track Studio** will be documented in this file.

## [0.1.0] - 2026-12-30

### Added
- 2D top-down CAD Track Studio (`M`) with JourneyMap-style terrain rendering (`Topo`, `CutFill`, `Flat`), North-Up default orientation saved per client, and region-tile disk caching.
- Compact CAD top menu bar (`IR Studio 0.1.0 │ Edit ▾ View ▾ Snap ▾ Track ▾` and right-aligned status summary `│ Build`) and balanced bottom tool bar with Minecraft-styled beveled panels and slots.
- Persistent per-studio **GUI Scale** selector (`Auto`, `1x–4x`) in `View ▾` that adapts Track Studio screens for smaller displays without affecting vanilla Minecraft.
- Pen tool shape selector (`1 Line`, `2 Arc` 3-point/tangent, `3 Curve` click-drag Bézier, `4 S-Curve`) and `5 Chain / Single` structure toggle (auto-releases to Select mode once a structure is placed).
- Unified bidirected port-graph compiler for stub-free straight, curved, and close-range switches, crossings, and non-destructive presets (Circle, Ellipse, 45°/90° Arc, Single/Double Crossover, 2-Track Crossing, 4-Track Yard Ladder) with full undo/redo.
- Interactive bottom-left **Height-Map / Elevation Profile** editor with live chain tracing, vertical draggable node handles, ground snapping, scroll nudging, double-click/RMB surface snap, `Flat` / `Surf` / `Smooth` quick actions, expandable plot, and 2D map cross-highlighting.
- Elevation modes (`Y:Surface`, `Y:Chain`, `Y:Fix`), direct `Yaw`/`Y`/`H`/`R` inputs, and a pre-build elevation difference warning modal.
- Placeable persistent Scale (`T`) and Protractor (`O`) guides with magnetic node, guide, track, orthogonal alignment, and angular ray snapping.
- Searchable Track Style & Ballast modal (`B`) with deduplicated rail bed/fill lists, real block icons, gauge/crossing/smoothing options, and an interactive rotating 3D Track Preview.
- Optional civil-engineering cut-and-fill terrain grading (`1:1` / `1:2`) and tick-budgeted server build queue with safe retry on blocked placement.
- 2D XZ hit-testing for nodes, handles, straight edges, and curves, plus a `3.5px` click-vs-drag deadzone and cyan node hover highlight.
