# IR Track Studio — Behavioral Specification

This folder is the **version-agnostic behavioral source of truth** for **IR Track Studio**. Any port (for any Minecraft version or mod loader) implements these documents to achieve **functional parity** — identical capabilities, geometry, shortcuts, tolerances, invariants, and safety guarantees — without being tied to any single codebase or UI toolkit.

Visual polish (exact pixel dimensions, border bevels, font rendering, and minor color tuning) **MAY** adapt to each version's native UI idioms, as long as functional semantics, layout distinctions, and clarity remain preserved.

---

## Normative Language

The key words below carry RFC-style meaning across every document in `spec/`:

- **MUST / MUST NOT**: Required for functional parity across versions (math, invariants, controls, state transitions, tolerances, persistence guarantees, safety checks).
- **SHOULD / SHOULD NOT**: Strong guidance for ergonomics, visual clarity, or layout that versions ought to follow unless the target platform imposes a constraint.
- **MAY**: Optional or adaptable behavior (visual details, formatting nuances, styling).

---

## Requirement ID Taxonomy

Every atomic requirement carries a stable ID so implementations and audits can track parity cleanly in [PARITY.md](PARITY.md):

| Prefix | Domain Document |
| :--- | :--- |
| `UI-*` | [01-studio-shell-and-ui.md](01-studio-shell-and-ui.md) — Global triggers, menus, toolbars, modals, GUI scale, undo/redo, clipboard, keybinds |
| `MAP-*` | [02-terrain-map-and-camera.md](02-terrain-map-and-camera.md) — Terrain shading, view modes, orientation, camera, streaming, caching |
| `TOOL-*` | [03-track-graph-and-tools.md](03-track-graph-and-tools.md) — Track graph model, Select, Pen, Switch, Parallel, Straighten, Handle Rotation, Inspectors |
| `SNAP-*` | [04-snapping-and-guides.md](04-snapping-and-guides.md) — Grid/point/bearing snapping, Scale/Angle/Edge Arc guides, circle tangency, Guide Inspector |
| `ELEV-*` | [05-elevation-and-heightmap.md](05-elevation-and-heightmap.md) — Elevation modes, Y input syntax, Height-Map profile editor, vertical curves, Build Confirmation |
| `COMP-*` | [06-presets-and-junction-compiler.md](06-presets-and-junction-compiler.md) — Curves/junction presets, port-graph compiler, stub-free turnouts, subdivision |
| `BLD-*` | [07-track-style-and-world-building.md](07-track-style-and-world-building.md) — Track Style picker, 3D preview, chunked build queue, terrain grading, safe retry |
| `DEP-PLT-*` | [08-dependency-contracts.md](08-dependency-contracts.md) — Behavioral contracts required from the host Minecraft/loader platform |
| `DEP-IR-*` | [08-dependency-contracts.md](08-dependency-contracts.md) — Behavioral contracts required from Immersive Railroading and the track ecosystem |

---

## Universal Conventions

### Coordinate & Angular System
- Horizontal world plane is **XZ**, vertical elevation is **Y**.
- **Yaw (`0°..360°`)**: `0°` = `+Z` (South), `90°` = `+X` (East), `180°` = `-Z` (North), `270°` = `-X` (West).
- All stored bearings/yaws **MUST** be normalized to `[0°, 360°)`.
- **Track graph limits**: Default maximum of **256** edges per uncommitted draft; minimum undo history depth of **50** snapshots.
- **Dimension vertical bounds**: Specifications use `[minBuildY, maxBuildY]` to denote the active dimension's build height (for example, `[-64, 320]` on modern Overworld dimensions and `[0, 255]` on legacy Overworld dimensions).

---

## Audit & Spec Evolution Process

1. **Spec first (or together)**: Whenever a new feature or behavioral fix is added, update the relevant spec file in the same change and assign a new Requirement ID (never reuse a retired ID).
2. **Track parity continuously**: Update [PARITY.md](PARITY.md) whenever a version implements, verifies, or intentionally deviates from a requirement.
3. **Resolve Audit Notes intentionally**: Minor quirks discovered while auditing an existing version are flagged inline as:
   > **Audit Note:** Description of the quirk and suggested review question.
   Use these callouts during periodic reviews to decide whether to fix the baseline version, tighten the spec, or keep an intentional behavior.

---

## Contents

1. [01 — Studio Shell & UI](01-studio-shell-and-ui.md)
2. [02 — Terrain Map & Camera](02-terrain-map-and-camera.md)
3. [03 — Track Graph & Interactive Tools](03-track-graph-and-tools.md)
4. [04 — Snapping & Measurement Guides](04-snapping-and-guides.md)
5. [05 — Elevation & Height-Map Editor](05-elevation-and-heightmap.md)
6. [06 — Presets & Junction Compiler](06-presets-and-junction-compiler.md)
7. [07 — Track Style & World Building](07-track-style-and-world-building.md)
8. [08 — Dependency Behavioral Contracts](08-dependency-contracts.md)
9. [Version Parity Matrix & Open Audit Notes](PARITY.md)
