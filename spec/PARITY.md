# IR Track Studio — Version Parity Matrix & Audit Log

Tracks functional parity against the behavioral specification in `spec/`. Visual differences (exact bevels, fonts, pixel sizes) are expected and allowed as long as every `MUST` requirement behaves equivalently.

> **Status Note:** `1.21.1_NeoForge_21.1.216` is the verified baseline. Future ports (including `1.12.2 Forge`) are planned (`⬜ Planned`).

**Legend:** `✅ Verified` · `🔧 Ported (pending in-game test)` · `🟡 Partial / Audit Note` · `⬜ Planned` · `➖ N/A`

---

## Parity Matrix

| Domain | IDs | Summary | `1.21.1_NeoForge_21.1.216` | `1.12.2 Forge (Planned)` |
| :--- | :--- | :--- | :---: | :---: |
| **Shell & UI** | `UI-001` | Global in-world keybinds (`M`, `Enter`, `Backspace`) | 🟡 *(see AN-01)* | ⬜ |
| **Shell & UI** | `UI-002` | Non-pausing lifecycle & clean scale/cursor restore | ✅ | ⬜ |
| **Shell & UI** | `UI-003` | Persisted Studio-local GUI Scale (`Auto`, `1x–4x`) | ✅ | ⬜ |
| **Shell & UI** | `UI-004` | Top menu bar (`Edit`, `View`, `Snap`, `Track`, status, `Build`) | ✅ | ⬜ |
| **Shell & UI** | `UI-005` | Bottom toolbar + floating Pen/Angle sub-bars | ✅ | ⬜ |
| **Shell & UI** | `UI-006` | Priority top-center banner & toast | ✅ | ⬜ |
| **Shell & UI** | `UI-007` | Modal corner positioning & non-overlap rules | ✅ | ⬜ |
| **Shell & UI** | `UI-008` | Deep Undo/Redo (`50` snapshots, lazy drag push) | ✅ | ⬜ |
| **Shell & UI** | `UI-009` | Clipboard (`Copy`/`Cut`/`Paste`/`Dup`/`Select All`) | ✅ | ⬜ |
| **Shell & UI** | `UI-010` | Focused text input precedence | ✅ | ⬜ |
| **Shell & UI** | `UI-011` | Complete keybind, `Esc` cascade, scroll & RMB map | ✅ | ⬜ |
| **Terrain Map** | `MAP-001` | Pan (`RMB`/`MMB`/`Space+LMB`/arrows) & cursor zoom | ✅ | ⬜ |
| **Terrain Map** | `MAP-002` | Center on Player & Fit to Graph (`Home`/`0`) | ✅ | ⬜ |
| **Terrain Map** | `MAP-003` | N-Up default orientation + 90° CW persisted rotation | ✅ | ⬜ |
| **Terrain Map** | `MAP-004` | View modes (`Topo`, `CutFill`, `Flat`) | ✅ | ⬜ |
| **Terrain Map** | `MAP-005` | Surface scan, ceiling dimensions & block color sampling | ✅ | ⬜ |
| **Terrain Map** | `MAP-006` | Existing IR track overlay highlight | ✅ | ⬜ |
| **Terrain Map** | `MAP-007` | True ground Y, relief shading & ground-only contours | 🟡 *(see AN-02)* | ⬜ |
| **Terrain Map** | `MAP-008` | Water depth, seabed blending & shoreline shadow | ✅ | ⬜ |
| **Terrain Map** | `MAP-009` | Cut/Fill elevation difference heatmap | ✅ | ⬜ |
| **Terrain Map** | `MAP-010` | `256×256` region streaming, budgets & LRU eviction | ✅ | ⬜ |
| **Terrain Map** | `MAP-011` | World-isolated atomic disk cache & live refresh | ✅ | ⬜ |
| **Terrain Map** | `MAP-012` | Surface height & water depth query contract | ✅ | ⬜ |
| **Graph & Tools** | `TOOL-001`–`002` | Bidirected graph model & tangent-intersection handles | ✅ | ⬜ |
| **Graph & Tools** | `TOOL-003`–`006` | Select tool hit order, drag/weld, 4-corner scale, hover | ✅ | ⬜ |
| **Graph & Tools** | `TOOL-007`–`008` | Pen modes, `Single` default vs `Chain`, `1 Line` | ✅ | ⬜ |
| **Graph & Tools** | `TOOL-009` | Pen `2 Arc` unified tangent arc & guide inheritance | 🟡 *(see AN-03)* | ⬜ |
| **Graph & Tools** | `TOOL-010`–`011` | Pen `3 Curve` drag Bézier & `4 S-Curve` | ✅ | ⬜ |
| **Graph & Tools** | `TOOL-012` | Switch tool (`S`) promote / straight & curve split | ✅ | ⬜ |
| **Graph & Tools** | `TOOL-013` | Parallel track generation (`+Parallel`, `5.0m`) | ✅ | ⬜ |
| **Graph & Tools** | `TOOL-014` | Straighten (`L` / Structure Inspector) | ✅ | ⬜ |
| **Graph & Tools** | `TOOL-015` | Flip Switch (`F`) & incremental Rotate (`R`) | ✅ | ⬜ |
| **Graph & Tools** | `TOOL-016` | Interactive `E`-key virtual-orbit handle rotation | ✅ | ⬜ |
| **Graph & Tools** | `TOOL-017`–`018` | Single-Node & Full-Structure Inspectors | ✅ | ⬜ |
| **Snapping & Guides** | `SNAP-001`–`003` | Grid, point/align/spacing & handle bearing snapping | ✅ | ⬜ |
| **Snapping & Guides** | `SNAP-004`–`007` | Guide store, Scale (`T`), Angle Center & Edge Arc (`O`) | ✅ | ⬜ |
| **Snapping & Guides** | `SNAP-008` | Circle-to-circle `[RIM]`, `[DIAMETER]`, `[TANGENT]` | ✅ | ⬜ |
| **Snapping & Guides** | `SNAP-009`–`010` | Guide dragging, pinned rescale, delete & Inspector | 🟡 *(see AN-04, AN-05)* | ⬜ |
| **Elevation** | `ELEV-001`–`003` | `Surface`/`Chain`/`Fixed`, Y syntax, bulk actions | ✅ | ⬜ |
| **Elevation** | `ELEV-004`–`007` | Height-Map Profile editor, gestures & cross-highlight | ✅ | ⬜ |
| **Elevation** | `ELEV-008` | C¹ Fritsch–Carlson vertical curves & smoothing | ✅ | ⬜ |
| **Elevation** | `ELEV-009` | Uneven-elevation Build Confirmation modal | ✅ | ⬜ |
| **Compiler & Presets** | `COMP-001`–`003` | Non-destructive Curves/Arcs & Junction/Yard presets | ✅ | ⬜ |
| **Compiler & Presets** | `COMP-004`–`010` | Port-graph compiler, stub-free splits, `96m` sub, warnings | ✅ | ⬜ |
| **Style & Building** | `BLD-001`–`003` | Track Style modal, deduplication & 3D preview | ✅ | ⬜ |
| **Style & Building** | `BLD-004`–`009` | Chunked build queue, Creative/Survival, retry & marker | ✅ | ⬜ |
| **Style & Building** | `BLD-010`–`011` | Terrain grading (`OFF`/`1:1`/`1:2`), protection & headroom | ✅ | ⬜ |
| **Dependencies** | `DEP-PLT-001`–`009` | Host platform contracts | ✅ | ⬜ |
| **Dependencies** | `DEP-IR-001`–`009` | Immersive Railroading contracts | ✅ | ⬜ |

---

## Open Audit Notes & Refinement Backlog

Minor discrepancies discovered during the initial `1.21.1_NeoForge_21.1.216` audit. Review and resolve intentionally across versions during periodic audits:

| Note ID | Spec Ref | Observation | Suggested Decision |
| :--- | :--- | :--- | :--- |
| **AN-01** | `UI-001` | In-world `Enter` quick commit bypasses the uneven-elevation Build Confirmation modal (Studio `Build`/`Enter` shows it). | Either route HUD `Enter` through the confirmation modal when sloped, or document it explicitly as a deliberate fast-commit shortcut. |
| **AN-02** | `MAP-007` | Mode-switch toast says `"5m/10m Contours"` while rendering draws `10m` index contours only. | Either add subtle `5m` minor contours or update the toast text to `"10m Contours"`. |
| **AN-03** | `TOOL-009` | An unused 3-point arc solver (supporting sweeps up to `300°` and splitting at `120°`) remains alongside the active unified tangent arc workflow. | Either remove the dead 3-point path during cleanup or expose it as an explicit Arc sub-mode in both versions. |
| **AN-04** | `SNAP-010` | Angle/Edge Arc `setRadius` still resizes around `center` even when both arms are locked. | Confirm whether dual-lock should block radius edits (matching Scale `setLengthXZ`) or remain allowed. |
| **AN-05** | `SNAP-010` | Protractor `Snap Grid` moves `center` without checking `lockBase`/`lockRay`. | Decide whether locked arms should freeze `Snap Grid` on protractors or snap freely. |
