# 05 — Elevation & Height-Map Editor

Covers elevation placement modes, direct elevation input syntax, the interactive bottom-left Height-Map / Elevation Profile editor, Fritsch–Carlson vertical curve continuity, and the uneven-elevation Build Confirmation modal.

---

## Elevation Modes & Direct Input

### `ELEV-001` — Elevation Modes (`Y` or `Snap` Menu)
Cycles **`Surface` (default) → `Chain` → `Fixed` → `Surface`**:
- **`Surface` (`Y:Surf`)**: New nodes, dragged nodes, and stamped presets automatically sample local true ground elevation (`MAP-012`).
- **`Chain` (`Y:Chain`)**: New chain starts and presets sample local ground elevation; extending an existing chain inherits the anchor node's Y; dragging a node preserves its existing Y.
- **`Fixed` (`Y:<n>`)**: All new nodes, dragged nodes, and stamped presets use `fixedTrackY`. Cycling into `Fixed` initializes `fixedTrackY` from the selected node's Y (if any), else the last stored finite `fixedTrackY`, else viewport-center ground Y.

### `ELEV-002` — Direct Elevation (`Y`) Input Syntax
Applies to both Single-Node and Full-Structure Inspector elevation fields:
- **Leading `+` or `~`** (e.g., `+5`, `~-3`, `+0.5`): Applies a **relative vertical shift** to the selected node(s).
- **Plain number** (including negatives, e.g., `72`, `-10`, `64.5`): Sets **absolute elevation**, clamped to the active dimension's **`[minBuildY, maxBuildY]`** bounds (for example `[-64, 320]` in modern Overworld worlds or `[0, 255]` in 1.12.2 Overworld worlds). When `Fixed` mode is active, also updates `fixedTrackY` and the status readout.
- **Invalid input**: Rejects cleanly with a format guidance toast (e.g., `"Invalid Y (use 72, -10, +5, or ~-5)"`).

### `ELEV-003` — Bulk Elevation Actions
- **`Surface`**: Snaps selected node(s) individually to local true ground elevation.
- **`Lock Y Here`**: Switches to `Fixed` mode locked at the selected node's Y (single inspector) or selection average Y (multi-selection inspector, also leveling selected nodes to that average). Holding **`Shift`** additionally levels **every node in the entire graph** to that Y.
- **`All → Surf`**: Snaps every node in the entire graph to its local true ground elevation.

---

## Interactive Height-Map / Elevation Profile Editor

### `ELEV-004` — Panel Source Priority & Visibility
Anchors at bottom-left (`SHOULD` scale cleanly between `248..340px` wide and `64..94px` tall). Hidden whenever fewer than **2** points exist or total horizontal length is **`< 1.0m`**. Resolves its data source in strict priority order:
1. **Active vertical handle drag**: Locks to the currently dragged chain (filtering any deleted nodes).
2. **Active Pen preview path**: Non-interactive **`PREVIEW`** readout showing cut/fill/grade live before clicking.
3. **Selected node(s)**: Traces connected chain from primary selected node. For multi-selection, first tries restricting the trace to selected nodes; if `< 2` connected nodes are found, widens to the full graph.
4. **Hovered edge** (Select mode): Interactive 2-node profile of that edge.

### `ELEV-005` — Connected-Chain Tracing
- Walks forward along port **`+1`** (up to **16 steps**) and backward along port **`-1`** (up to **16 steps**), cycle-free (maximum **33 nodes**).
- At the seed node (`step == 0`), if no edge sits on the preferred port, falls back to any incident edge.
- At junctions, prefers branches in order: **`isSwitchMain` → non-`SWITCH_DIVERGING` → `SWITCH_DIVERGING`**, breaking ties by lowest edge ID.
- Preserves display direction while the active node ID set is unchanged from the previous frame; otherwise orders deterministically by `firstId < lastId`.

### `ELEV-006` — Profile Plotting & Shared Grade Color Thresholds
- Plots **64** arc-length-sampled points showing terrain ground line, filled terrain body, **CUT** regions (track below ground, red), **FILL** regions (track above ground, blue), and the track elevation curve (yellow).
- Auto-fits vertical axis bounds (`[floor(minY - 2), ceil(maxY + 3)]`, minimum span `8.0m`); freezes bounds during active handle dragging, auto-expanding by `2m` if the dragged handle comes within `1m` of an edge.
- Adaptive Y-axis tick steps: `span <= 12 → 2m`, `<= 30 → 5m`, `<= 60 → 10m`, else `20m`.
- Per-segment grade labels (`%+.1f%%`) display when pixel spacing `>= 30px` and segment length `>= 0.5m`.
- **Shared Grade Color Thresholds** (used consistently across the profile panel, 2D edge pills, Pen preview, and Build Confirmation modal):
  - **`|grade| <= 2.5%`**: Green (gentle).
  - **`2.5% < |grade| <= 4.5%`**: Amber (moderate).
  - **`|grade| > 4.5%`**: Red (steep).

### `ELEV-007` — Profile Gestures, Micro-Buttons & 2D Cross-Highlighting
- **Vertical Drag Handles** (hit radius **`10px`**):
  - LMB selects node and drags vertically (pushes one undo snapshot lazily on first change `>= 1e-4`), clamped to `[minBuildY, maxBuildY]`.
  - Default step **`1.0m`**; holding **`Shift`** uses **`0.5m`** step.
  - **Magnetic ground snap**: Unless **`Alt`** is held, snaps to exact local true ground Y whenever `|rawY - groundY| <= 0.6m` and labels readout `[GROUND]`.
- **Mouse Wheel** (over panel, within **`14px`** of a handle): Nudges that node **`±1.0m`** (**`±0.5m`** with **`Shift`**), clamped to `[minBuildY, maxBuildY]`. Consumes scroll over the panel so the map does not zoom.
- **Double-Click LMB (`<= 350 ms`) or RMB Click** (within `10px` of handle): Snaps that node to local ground elevation.
- **Header Quick Actions** (interactive mode only):
  - **`Flat`**: Levels every node in the traced chain to the first selected node's Y (or chain's first node).
  - **`Surf`**: Snaps every node in the traced chain to local ground elevation.
  - **`Smooth`** (visible only when **`>= 3`** nodes): Linearly interpolates intermediate node elevations by horizontal arc-length fraction between chain start and end, rounded to **`0.1m`**.
- **2D Map Cross-Highlighting**:
  - Hovering or dragging a profile node draws a highlight ring (cyan hover / yellow drag) and `#<id> Y:<y>` pill at that node on the 2D map.
  - Hovering empty plot area projects a crosshair onto the corresponding sampled world point on the 2D map.

---

## Vertical Curve Continuity

### `ELEV-008` — C¹ Monotone Vertical Curves (Fritsch–Carlson)
When compiling any edge whose endpoints differ in elevation by **`|ΔY| >= 0.05m`**, vertical control points are shaped smoothly across connected nodes:
- **Node axial grade (`m`)** along `+yaw` (`port -1 → node → port +1`):
  - If either port lacks an incident edge → `m = 0.0`.
  - Per port, chooses the incident edge with the **smallest `|g|`** (conservative at switches), where `g = ±(otherY - nodeY) / lenXZ` (`lenXZ >= 1.0`, horizontal arc length for curves).
  - If either port is flat (`|g| < 1e-4`) or grades oppose in sign (local crest/valley) → `m = 0.0`.
  - Otherwise harmonic mean: `m = (2 * gMinus * gPlus) / (gMinus + gPlus)`.
  - Clamped to `±min((0.65 * |dy|) / max(0.5, hN))` across all incident edges (`0.0` if any incident edge has `|dy| < 0.05`) to prevent vertical overshoot or humps.
- **Applying per Track Smoothing mode** (horizontal control-polygon lengths `d1, d2, d3`, `total = d1 + d2 + d3`):
  - **`BOTH`** (default): `dy1 = mStart * d1`, `dy2 = -mEnd * d3` (sign-clamped to `0` if opposing `ΔY` to guarantee monotonicity).
  - **`NEITHER`**: Linear constant slope (`dy1 = (d1/total)*ΔY`, `dy2 = -(d3/total)*ΔY`).
  - **`NEAR`**: Eased start, linear end (`dy1 = 0`, `dy2 = -(d3/(d2+d3))*ΔY`).
  - **`FAR`**: Linear start, eased end (`dy1 = (d1/(d1+d2))*ΔY`, `dy2 = 0`).

---

## Build Confirmation Modal

### `ELEV-009` — Uneven-Elevation Height-Map Build Confirmation
- Triggered when clicking **`Build`** or pressing **`Enter`** inside the Studio **whenever** any edge has `|ΔY| >= 0.05m` OR `(maxNodeY - minNodeY) >= 0.05m`. Completely flat drafts skip the modal and commit immediately.
- **Visual content**: Centered overlay over dimmed live Studio canvas displaying:
  - Elevation span (`Y min → max`) and maximum grade percentage colored by `ELEV-006` thresholds.
  - **72-sample** height-map profile of the chain containing the steepest sloped edge (terrain, CUT, FILL, track curve, station dots, axis ticks).
  - Clear notice naming the active grading mode if grading is enabled (warning that terrain will be cut/filled).
- **Actions**:
  - **`Confirm Build`**: Commits draft and closes Studio.
  - **`Level Y <target>`**: Levels **all** nodes in the graph to `target` (selected node's Y, else first node's Y), returns to Studio **without building** so the user can review before rebuilding.
  - **`Cancel` / `Escape`**: Returns to Studio unchanged.
- **Safety guard**: Pressing **`Enter`** inside this modal **MUST NOT** confirm the build (prevents accidental double-tap commits).
