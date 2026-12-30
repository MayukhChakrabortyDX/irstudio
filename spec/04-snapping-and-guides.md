# 04 — Snapping & Measurement Guides

Covers grid snapping, point/orthogonal/parallel-spacing snapping, handle bearing snapping, Scale (`T`) guides, Angle (`O`) guides in Center and Edge Arc modes, circle-to-circle tangency snapping, and the Guide Inspector.

---

## Core Snapping Systems

### `SNAP-001` — Grid Snap Cycle & Conventions
- Grid step cycles via **`G`** or the `Snap` menu: **`1m` (default) → `0.5m` → `4m` → `8m` → `16m` → `OFF`**.
- **Track placement snapping**:
  - `OFF` (`<= 0`): unmodified.
  - `1.0m`: `floor(v) + 0.5` (block centers).
  - `0.5m`: `round(v * 2) / 2` (half-block centers/edges).
  - `4m / 8m / 16m`: `round(v / step) * step + 0.5` (multiples aligned to block centers).
- **Guide `Snap Grid` button**: Snaps unlocked endpoints / centers to exact **grid intersections** `round(v / step) * step` (defaulting to `1.0m` if grid is OFF).

### `SNAP-002` — Core Point Snap Pipeline
Applied to Pen points and single-node dragging (after node-weld check):
1. **Polar `15°` Snap** (when **`Shift`** held and an anchor exists and `dist >= 1.0m`): **Overrides `Alt` and all steps below.** Snaps bearing to `15°` increments and rounds distance to integer meters; shows **`[15°]`** sight ray.
2. **Guide Point Snap** (unless **`Alt`** held): Snaps to nearest Scale endpoint or Angle center/tip within `max(0.6, 8.0 / pxPerBlock)` (**`[GUIDE]`**).
3. **Orthogonal X/Z Alignment** (unless **`Alt`** held): Independently snaps X and/or Z within `max(0.35, 7.0 / pxPerBlock)` to any other track node, guide snap point, or active anchor, drawing viewport-spanning alignment lines.
4. **Magnetic Parallel Track Spacing** (unless **`Alt`** held and `pxPerBlock >= 2.0`): Projects onto non-incident `STRAIGHT` edges (`t ∈ [0, 1]`). If perpendicular distance `d ∈ [2.5, 20.0]` and `|d - round(d)| < 0.45`, snaps to exact integer spacing `round(d)`.
- **Track Spacing Clearance Indicator**: When Dimensions are ON and `pxPerBlock >= 3.0`, displays `Δ X.Xm` to the nearest straight edge (`0.25 < d < 20.0`), colored red (warning) if `d < gauge * 1.9`, green otherwise.

### `SNAP-003` — Handle Bearing Snap Priority Order
Used by Bézier handle drag, Pen `3 Curve` drag, and `E`-key rotation. **Completely disabled when `Alt` is held.** Strict priority:
1. **Direct Point Aim** (enabled for handle drag & Curve drag; **disabled** for `E`-key rotation): Nearest track node or guide point within `max(0.8, 9.0 / pxPerBlock)` when `> 0.5m` away (`→ NODE #<id>` / `→ GUIDE`).
2. **Placed Guide Bearings & Tangents** (tolerance **`<= 4.0°`**, smallest angular delta wins):
   - Scale guide bearing (`yaw` and `yaw + 180°`) → `∥ SCALE #<id>`.
   - Angle guide base & ray arms (`±180°`) → `∥ ANGLE #<id>`.
   - Protractor start & exit tip tangents (`±180°`, for **both** Center and Edge Arc guides) → `∥ ARC #<id>` (Edge Arc) or `⊥ ANGLE #<id>` (Center).
   - **Local circle-rim tangent**: If the rotated node sits within **`0.35m`** of any protractor's circumference (`dist >= 0.5m`), snaps to `radialYaw ± 90°` → `⊥ CIRCLE #<id>`.
3. **Parallel Straight Tracks** (tolerance **`<= 3.0°`**, straight edges `>= 1.0m`) → `∥ TRACK`.
4. **Angular Increments**:
   - **`Shift` held**: Nearest **`15°`** increment (`<N>°`).
   - Otherwise: Magnetic snap within **`<= 3.0°`** to cardinals (`0°/90°/180°/270°` = `CARDINAL`) or diagonals (`45°/135°/225°/315°` = `45°`).
- **Feedback**: Highlights the matched guide/track segment, projects a dashed sight ray along the snapped bearing, and shows `[<badge> · <yaw>°]`.

---

## Measurement Guides

### `SNAP-004` — Guide Store Lifecycle
- Guides are **in-memory per client session**: they **MUST** survive closing/reopening the Studio, clearing the track graph, undo/redo operations, and committing builds.
- Guide IDs increment monotonically and are never reused.
- Selection is **exclusive** (selecting one guide deselects any other guide and any track nodes). Adding a new guide auto-selects it.

### `SNAP-005` — Scale Guide (`T`)
- **2-click placement**:
  - Click 1 sets start point (`snapGuidePoint`).
  - Preview shows live ruler with zoom-adaptive ticks (`>=10 px/b: 1m/5m`; `>=4: 5m/10m`; `>=2: 10m/20m`; `>=0.8: 25m/50m`; `<0.8: 100m/200m`) and midpoint readout (`length ∠yaw°`).
  - Click 2 places the ruler if `lengthXZ >= 0.5m`.
- **Editable bounds**: Length clamped to **`[0.5, 2000.0]m`**; bearing normalized `[0°, 360°)`. Pivots on the locked endpoint (if `B` is locked and `A` free, pivots on `B`; otherwise pivots on `A`). Refuses modification if both endpoints are locked.

### `SNAP-006` — Angle Guide — Center Mode (`O` → `1 Center`)
- **3-click placement**:
  1. **Center**: Snaps via `snapProtractorCenterPoint`: track node → guide point → straight/curved edge (`0.75 × pickR`) → **collinear diameter line** (`[DIAMETER]`, `0.85 × pickR`) → core point snap.
  2. **Base Arm & Radius**: Sets base bearing and radius (`>= 3.0m`, drag preview floor `4.0m`) with `[NODE]`/`[GUIDE]`/`[CARDINAL]`/`[15°]` and **`[TANGENT]`** circle-tangency snapping.
  3. **Measured Ray**: Sweeps ray relative to base arm keeping Click 2's radius. Unless `Shift`/`Alt`, magnetically snaps relative sweep to `{0°, ±45°, ±90°, ±135°, ±180°}` within **`±2.5°`**.
- **Rendering**: Full 48-segment ring with 15°/45° ticks relative to base arm, inner swept wedge, and readout showing `Δsweep Rradius` (or `∠yaw Rradius` if sweep `<= 0.5°`).

### `SNAP-007` — Angle Guide — Edge Arc Mode (`O` → `2 Edge Arc`)
Allows planning a tangent circular arc directly off an existing track edge or circle surface without guessing the center first:
- **3-click placement**:
  1. **Edge Anchor**:
     - Within **`0.25m`** of a track node → tangent-locks to that node's yaw.
     - Else within **`0.35m`** of an existing protractor rim → tangent-locks to that rim's tangent and records its center for **collinear diameter pull**.
     - Else → free anchor (no tangent lock).
  2. **Pull Center (Radius)**:
     - **Tangent-locked (`!Alt`)**: Projects cursor onto the perpendicular normal (`trackYaw + 90°`), enforcing `radius >= 3.0m` rounded to active grid step (if `> 0`). Shows tangent line, normal line, right-angle square, dashed collinear line (when rim-anchored), and `R<r>m · Collinear ✓` / `Tangent ✓`.
     - **Free-form (`Alt` or unlocked anchor)**: Moves center freely (`radius >= 3.0m`).
  3. **Sweep Outer Arc**: Locks center/radius and sweeps the measured arc, showing `R / Δ / L` and entry/exit tangent arrows.
- **Rendering**: Emphasizes the **outer circumference arc** (with subtle radial spokes), displays outer readout `R<r>m · Δ<sweep>° · L<arcLen>m`, and draws tangent arrows at both endpoints.

### `SNAP-008` — Circle-to-Circle Geometric Snapping (`[RIM]`, `[DIAMETER]`, `[TANGENT]`)
When evaluating snapping for a guide, the guide **MUST** exclude itself (by ID) from all three helpers:
- **`[RIM]`**: Projects pointer radially onto the nearest existing protractor circumference (`dist >= 0.5m` from its center), used in Edge Arc step 1 and general guide point snaps (`0.75 × pickR`).
- **`[DIAMETER]`**: Projects pointer onto the infinite axis through an existing protractor's center along its base arm (and ray arm if not collinear within `0.5°`), requiring `|along| >= 0.5m` (`0.85 × pickR`). Snaps `along` to active grid step unless `Shift` held.
- **`[TANGENT]`**: When sizing radius from `center2`, tests up to 3 tangency radii against every other protractor (`d >= 0.5m`), keeping candidates within **`[3.0, 500.0]m`** and error `<= 0.85 × pickR`:
  1. **External touch** (`d > R1 + 0.5`): `r = d - R1`.
  2. **Internal touch** (`d < R1 - 0.5`): `r = R1 - d`.
  3. **Enclosing far-side touch**: `r = d + R1`.
  Displays `[TANGENT R<r>m]` and marks the exact touch point.

### `SNAP-009` — Guide Dragging, Pinned-Edge Rescaling & Deletion
- **Hit priority**: Endpoints/arms/center (`pickRadius`) take priority over Scale guide body (`0.75 × pickRadius`). Protractor rings are not body-hit-tested.
- **Lock enforcement during drag**:
  - Locked endpoints/arms cannot be dragged individually.
  - Scale body translation is **blocked** if either endpoint is locked.
  - Angle/Edge Arc center drag:
    - Both locked: completely frozen.
    - **One locked (Pinned-Edge Radius Rescaling)**: Keeps the locked tip fixed. Default (`!Alt`) projects cursor onto the inward radial normal (`lockedYaw + 180°`), snapping radius to grid step (if `> 0`, min `3.0m`). Holding **`Alt`** allows free-angle radius rescaling (`[3.0, 500.0]m`) around the pinned tip.
    - Neither locked: moves center freely via `snapProtractorCenterPoint`.
- **Deletion**:
  - **RMB quick click** (no drag) in Select/Switch deletes any guide hit (when no track node is closer).
  - **`Delete` / `Backspace`**: Deletes the selected guide with priority over track nodes.
  - **`Edit` menu**: Provides `Delete Selected Guide`, `Clear Scale Guides`, `Clear Angle Guides`, and `Clear All Guides` (clearing pending placements as well).

### `SNAP-010` — Bottom-Right Guide Inspector
Visible when a guide is selected and Presets popover is closed:
- **Header**: Guide label & ID (`SCALE #id` / `ANGLE #id` / `ARC #id`), lock state badge (`Free` / locked side / `2 Locked`), summary coordinates/readout.
- **Measurements section**:
  - Row 1: **`Len`** (Scale, `[0.5, 2000]m`) or **`Sweep`** (Angle/Arc, `[-180°, 180°]`) input + apply + quick nudges (`-5/-1/+1/+5` m or `-15/-5/+5/+15` °).
  - Row 2: **`Angle`** (Scale, `[0°, 360°)`) or **`Arm R` / `Rad`** (Angle/Arc, `[3.0, 500.0]m`) input + apply + nudges (`-15°/+15°/Snap 15°` or `-1/+1/+5` m).
- **Lock & Actions section**:
  - Two independent lock toggles: **`Lock A` / `Lock B`** (Scale), **`Lock Base` / `Lock Ray`** (Center Angle), or **`Lock Edge` / `Lock End`** (Edge Arc). Locked points **MUST** render a red hollow lock ring on the map.
  - **`Snap Grid`** (grid-intersection snap using active grid step or `1.0m` if OFF) and **`Delete`**.

> **Audit Note (1):** On Angle/Edge Arc guides, `setRadius` still resizes around `center` even when both arms are locked. Confirm whether dual-lock should block radius edits as well.

> **Audit Note (2):** Protractor `Snap Grid` currently moves `center` without checking `lockBase` / `lockRay`. Decide whether locked arms should freeze `Snap Grid` on protractors just as they do on Scale guides.
