# 03 — Track Graph & Interactive Tools

Covers the editable track graph model, cubic Bézier handle math, Select/Pen/Switch/Parallel tools, Straighten, Flip Switch, `E`-key virtual-orbit handle rotation, and the Single-Node / Full-Structure inspectors.

---

## Graph Data Model & Handle Math

### `TOOL-001` — Track Graph Model
- **Nodes**:
  - Unique monotonic integer ID, 3D position `(x, y, z)`, normalized axial `yaw ∈ [0°, 360°)`, `yawManuallySet` flag.
  - Kind: **`ENDPOINT`**, **`WAYPOINT`**, or **`SWITCH_ROOT`**.
  - **Bidirected ports**: Port **`+1`** departs along `yaw`; port **`-1`** departs along `normalizeYaw(yaw + 180°)`.
- **Edges**:
  - Unique monotonic integer ID, endpoints `(nodeA, nodeB)`, port signs `(portA, portB)` at each endpoint, explicit handle lengths `(handleLenA, handleLenB)`, `isSwitchMain` flag.
  - Kind: **`STRAIGHT`**, **`CUSTOM`**, or **`SWITCH_DIVERGING`**.
- **Global draft cap**: Maximum **256** edges per uncommitted draft. Any tool or preset operation that would exceed `256` edges **MUST** reject cleanly without partial mutation.

### `TOOL-002` — Default & Manual Bézier Handle Lengths
- When an edge's explicit handle length is `<= 0.1`, effective handles are computed by intersecting the departure rays of `nodeA` and `nodeB` in XZ:
  - Let `c = max(0.1, curvosity)` and `fallback = max(1.0, (dist / 2.0) * c)`.
  - If `dist >= 1.0`, ray determinant `|det| > 1e-4`, and ray distances `u, v ∈ [1.0, 2.0 * dist)`:
    - Let `θ = acos(clamp(-dot(dirA, dirB), -1, 1))`.
    - Ratio `k = (θ < 0.05) ? (2/3) : (4/3) * tan(θ / 4) / tan(θ / 2)` (exact circular-arc tangent ratio).
    - `hA = clamp(k * u * c, 1.0, 0.9 * u)`, `hB = clamp(k * v * c, 1.0, 0.9 * v)`.
  - Otherwise return `{fallback, fallback}`.
- **Manual handle clamping**: Dragging or editing a handle clamps length to **`[1.0, min(600.0, max(48.0, dist(A, B) * 0.9))]`**.
- **Yaw coupling**: Dragging a handle on a non-switch node when distance `> 0.25m` **MUST** rotate the node's `yaw` to match (accounting for port sign) and mark `yawManuallySet = true`. Dragging a handle on a **`SWITCH_ROOT`** node **MUST** keep the switch's tangent axis locked and adjust length only.

---

## Select Tool (`V`)

### `TOOL-003` — Hit-Testing & Priority Order
- Base 2D XZ pick radius: **`pickRadius = max(1.0, 12.0 / pxPerBlock)`** world blocks.
- Left-click hit-testing **MUST** evaluate in this strict order:
  1. **4-Corner Bounding-Box Scale Handles** (only when `>= 2` nodes selected; square hit zone `±8px` around each corner).
  2. **Visible Bézier Handles** (only when exactly 1 node is selected and it has incident non-straight edges).
  3. **Track Nodes**.
  4. **Track Edges** (XZ distance to straight segment or 24–96 sample curve polyline).
  5. **Interior of Multi-Selection Bounding Box** (when `>= 2` nodes selected and `Shift` not held).
  6. **Measurement Guide Handles / Ruler Body** (see `SNAP-009`).
  7. **Empty Space → Marquee Box Selection** (`Shift` makes it additive; drag distance **`>= 4.0 px`** activates box selection, otherwise click without `Shift` deselects).

### `TOOL-004` — Dragging, Deadzone, Double-Click & Node Welding
- **Click-vs-drag deadzone**: **3.5 px**. Undo is pushed lazily once the drag crosses the deadzone.
- **Double-click (`<= 350 ms` on same node or edge)**: Selects the entire connected component reachable from that node/edge.
- **`Shift + Click`**: On a node, toggles it in/out of selection. On an edge, toggles both endpoints off if both were selected, otherwise adds both endpoints.
- **Group drag**: Moves all selected nodes by quantized XZ delta (`step = (Alt || gridStep <= 0) ? 0.25 : gridStep`). Releasing a node inside a multi-selection without crossing the deadzone narrows selection to just that single node. Releasing empty-box click without moving deselects all.
- **Single-node drag**:
  - Elevation follows active mode (`Fixed` → fixed Y, `Chain` → preserve existing Y, `Surface` → resample local ground Y).
  - **Node Welding**: Checks for any other node within `pickRadius`. While hovering a weld target, snaps to the target position and displays a **`[WELD]`** indicator. Releasing merges the dragged node into the target (rewiring incident edges, dropping self-loops and duplicates, recomputing ports, selecting target).
  - Releasing an already-selected node without dragging deselects it.

### `TOOL-005` — 4-Corner Bounding-Box Scaling
- Bounding box pads the selected nodes' screen bounds by `10px`.
- **Anchor**: Default is the opposite corner of the raw XZ node bounds (centroid fallback if distance `< 0.25m`). Holding **`Alt`** scales symmetrically about the selection centroid.
- **Modifiers & bounds**: **`Shift`** quantizes scale factor to `0.1×` steps. Factor clamped to **`[0.2, 5.0]`**.
- **Shrink safety**: Refuses shrinking any internal edge shorter than **`1.5m`** XZ.
- Scales XZ positions around anchor (preserving Y) and scales internal curved handles (`> 0.1`) proportionally clamped to `[1.0, 600.0]`.
- **`Escape`** during drag cancels and restores `1.0×`.

### `TOOL-006` — Hover Feedback
When idle in Select mode (not panning, dragging, box-selecting, rotating, or hovering UI panels):
- Handle hover displays a `HANDLE` indicator.
- Node hover renders a distinct cyan highlight ring around the node.
- Edge hover (only when no handle/node is closer) renders a translucent highlight along the edge and feeds the bottom-left Height-Map Profile when nothing is selected.
- Scale corner hover/drag highlights the active corner in yellow.

---

## Pen Tool (`P`)

### `TOOL-007` — Pen Modes, `Single` vs `Chain`, & Existing Node Interaction
- Four shape modes: **`1 Line`**, **`2 Arc`**, **`3 Curve`**, **`4 S-Curve`** (`X` cycles forward).
- **`5 Single` / `5 Chain` toggle** (default: **`Single`**):
  - **`Single`**: Upon completing any new segment/structure (including connecting to an existing node), automatically selects the anchor and newly created node(s), clears carried handle length, and switches to **Select** tool.
  - **`Chain`**: Stays in Pen mode with the newest endpoint selected for continuous extension.
- **`N`**: Clears selection (starts a new chain) and activates Pen mode.
- **Clicking an existing node**:
  - Same as active anchor: ends chain.
  - Different node while anchor exists: connects them (auto-fitting circular arc if straightness fails, `arcAssist` is on, and target is a free endpoint). Hover shows `[CONNECT]`.
  - No active anchor: selects node to extend from it. Hover shows `[START]`.
- If a Pen extension departs from a port that already has `>= 1` edge, the anchor node is promoted to `SWITCH_ROOT` and the new edge becomes `SWITCH_DIVERGING`.

### `TOOL-008` — Pen `1 Line`
- First click places an unfixed start node.
- Subsequent click: unless `Alt` is held or the anchor is a free start node, **locks movement onto the anchor's axial direction** and snaps distance to active grid step (`0.5m` if grid OFF).
- Rejects segments shorter than **`1.0m`**. Marks edge `STRAIGHT` when flat (`|ΔY| < 0.05`) and chord within `2.0°` of departure yaw; otherwise `CUSTOM`.

### `TOOL-009` — Pen `2 Arc` (Unified Tangent Arc)
- First click locks the start node's yaw (`yawManuallySet = true`) via **guide-yaw inheritance** (within **`0.35m`** XZ):
  - Edge Arc start/exit tips → `startTangentYaw` / `exitTangentYaw`.
  - Center protractor base/ray tips → `baseYaw` / `rayYaw`.
  - Protractor center → `baseYaw`.
  - Scale guide endpoints → ruler bearing yaw.
  - Fallback (no nearby guide) → player's facing yaw snapped to nearest **`15°`**.
- Second click solves the exact circular arc tangent to the start yaw (`distXZ >= 1.0m`):
  - Let `α` be the signed angle between start yaw and chord (`|α| = halfSweep`).
  - If `|α| < 1.5°`: falls back seamlessly to a straight segment.
  - If `|α| > 82.0°` (sweep `> 164°`): rejects placement with a notice instructing the user to click closer or split into two arcs.
  - Otherwise places a circular cubic approximation (`R = distXZ / (2 sin|α|)`, `h = max(1.0, (4/3) R tan(|α|/2))`, `endYaw = startYaw + 2α`).

> **Audit Note:** The 1.21.1 codebase also retains an unused 3-point arc solver (allowing sweeps `[2°, 300°]`, auto-splitting at `120°`). Decide whether to keep unified tangent-arc only or expose 3-point arc as an explicit sub-mode.

### `TOOL-010` — Pen `3 Curve` (Click-and-Drag Bézier)
- Mouse down anchors the target point; dragging past **`max(0.8, 6.0 / pxPerBlock)`** activates handle pulling with symmetric in/out handles (bearing snapped per `SNAP-003`, handle length clamped **`[1.5, 200.0]m`**).
- Mouse release commits the start node or curve segment; in `Chain` mode, the pulled outgoing handle length carries forward onto the next segment's starting handle for smooth continuous curves.

### `TOOL-011` — Pen `4 S-Curve`
- Requires distance **`>= 1.5m`**.
- If the start node is free (no edges, unfixed yaw, not switch), snaps departure yaw to the nearest **`45°`** and locks it.
- Decomposes delta into forward/lateral components and creates a parallel-tangent S-transition with `h = max(2.0, max(|fwd| * 0.5, dist * 0.42))`.

---

## Switch, Parallel, Straighten & Rotate Actions

### `TOOL-012` — Switch Tool (`S`)
Left-click hit-testing order:
1. **Existing node (`0.8 × pickRadius`)**: If not a switch root and degree `>= 2`, promotes it to **`SWITCH_ROOT`** (aligning yaw to any flat collinear incident edge within `5°`, else promoting on-curve).
2. **Straight or flat-collinear edge (`switchPick = max(1.2, 12.0 / pxPerBlock)`)**: Length **`>= 3.0m`**, projection `t ∈ [0.08, 0.92]`, at least **`1.5m`** from both endpoints → splits into two straight legs with a `SWITCH_ROOT`.
3. **Curved edge (`switchPick`)**: Projection `t ∈ [0.04, 0.96]`, at least **`1.5m`** from both endpoints → exact De Casteljau cubic subdivision into two `CUSTOM` legs with a `SWITCH_ROOT`.
4. **Empty space**: Clears selection / ends chain.

### `TOOL-013` — Parallel Track Generation (`+Parallel`)
- Requires a primary selected node and remaining edge capacity.
- Finds the connected component reachable from the primary selected node **skipping `SWITCH_DIVERGING` edges** (capped by remaining edge budget).
- Duplicates nodes offset **`5.0m` perpendicular left (`yaw - 90°`)** at each node (converting `SWITCH_ROOT` → `ENDPOINT`), duplicates edges preserving curves/handles/ports (`isSwitchMain = false`), and selects the cloned anchor so repeated clicks generate multi-track corridors cleanly.

### `TOOL-014` — Straighten (`L` or Structure Inspector)
- Requires **`>= 2`** selected nodes.
- **Path discovery**:
  - `2` selected nodes: BFS across the entire graph preferring `isSwitchMain` → non-diverging → `SWITCH_DIVERGING` → lowest ID.
  - `>= 3` selected nodes: 2-pass BFS diameter path restricted to the induced subgraph of selected nodes.
- Rejects if horizontal chord `< 0.5m`.
- Pushes one undo snapshot, then:
  1. Projects intermediate nodes onto the XZ chord while preserving each node's **Y elevation** and enforcing **`>= 0.5m`** monotonic spacing along the chord.
  2. Aligns non-switch node yaws along the chord (`yawManuallySet = true`) and resyncs incident ports. Any **exterior** straight edge whose departure yaw now deviates `> 2.0°` from its chord is automatically converted to `CUSTOM` (handles zeroed) to prevent kinks.
  3. Zeroes handle lengths on path edges and converts them to `STRAIGHT`, **except** `SWITCH_DIVERGING` edges or edges attached to a `SWITCH_ROOT` misaligned by **`> 5.0°`** from the chord.

### `TOOL-015` — Flip Switch (`F`) & Incremental Rotate (`R`)
- **Flip Switch (`F`)**: On a diverging edge with exactly one `SWITCH_ROOT` endpoint, swaps `SWITCH_ROOT` ↔ `ENDPOINT`, reorients the new root toward the old root, updates `isSwitchMain` flags on incident straight edges, and reverses the diverging edge with swapped ports/handles.
- **Rotate (`R`)**: `+15°` (`Shift+R`: `-15°`, `Alt+R`: `+1°`, `Shift+Alt+R`: `-1°`). For single selection, rotates node yaw. For multi-selection, rotates both node XZ positions around selection centroid **and** each node's yaw.

### `TOOL-016` — Interactive `E`-Key Handle Rotation
- Entry requires **exactly 1 selected node**.
- Captures original yaw, `yawManuallySet` flag, and all connected edge handle lengths for exact cancel rollback.
- **Pointer hiding & virtual orbit**:
  - Hides the OS cursor and tracks a pure virtual aim vector `(virtDX, virtDY)` initialized along the node's current yaw at radius `orbitPx = clamp(handleLen * pxPerBlock, 36, 96)` (or `48` if no curved edge).
  - Re-centers the hidden OS cursor whenever it drifts within `20px` of a screen/bar edge to permit endless 360° spinning.
  - Updates node yaw/handle **before** rebuilding render geometry each frame so handle and curve move in lockstep with zero frame lag.
- **Normal mode (`!Alt`)**: Normalizes virtual vector to fixed radius `orbitPx`; applies handle bearing snapping (`SNAP-003`) with **direct point aim disabled** (`Shift` snaps to `15°`).
- **Free-form mode (`Alt` held)**: Unlocks virtual vector length (no clamping), disables all angle snapping, and if connected to curved edges sets handle length directly from cursor distance (`>= 1.0m`). Displays a `[FREE]` readout.
- **Scroll wheel**: Adjusts connected curved handle lengths by **`±1.0m`** (`Shift`: **`±5.0m`**), minimum `1.0m`.
- **Panning**: **RMB / MMB drag** pans the map without rotating the virtual vector or exiting rotation.
- **Confirm**: **LMB click**, **`E`**, **`Enter`**, or switching tools/closing Studio confirms, places the visible cursor on the handle knob (if inside viewport), and restores the OS cursor.
- **Cancel**: **ONLY `Escape`** cancels and restores exact original yaw, manual flag, and handle lengths. *(All other keys are swallowed while active.)*

---

## Node & Structure Inspectors

### `TOOL-017` — Single-Node Inspector (Top-Left)
Visible when exactly 1 node is selected (and not overlapped by a top dropdown). **MUST** provide:
- Header displaying Node ID, kind (`ENDPOINT`/`WAYPOINT`/`SWITCH`), degree, XZ, Y, and Yaw.
- **`Yaw`**: Direct text input (`Enter`/apply validates finite angle) + **`-5°`**, **`-1°`**, **`+1°`**, **`+5°`** nudges.
- **`Elev`**: Direct text input (`ELEV-002`) + **`-1`**, **`+1`** nudges + **`Surface`** snap.
- **`Curve`**: Handle length input (enabled only when connected to a non-straight edge, min `1.0m`) + **`Smooth`** (enabled iff degree == 2; aligns yaw between neighbors and zeroes incident custom handles) + **`Fit Arc`** (enabled iff touching a `CUSTOM` edge; solves circular arc fit).
- **Actions**: **`Snap 15°`**, **`Snap 45°`**, **`Snap Grid`**, **`+Switch`** (enabled iff not switch root and degree `>= 2`), **`Lock Y Here`** (`Shift` also levels all graph nodes), **`All → Surf`**, **`Delete`**.

### `TOOL-018` — Full-Structure Inspector (Top-Right)
Visible when `>= 2` nodes are selected. **MUST** provide:
- Header displaying node count, internal edge count, bounding width × height (m), and average Y.
- **`Elev`**: Direct text input (`ELEV-002`) + **`-1`**, **`+1`** nudges + **`Surface`**, **`Lock Y Here`** (no `Shift` levels selection to avg Y and locks Fixed mode; `Shift` levels entire graph), **`All → Surf`**.
- **Actions**: **`Straighten`**, **`Snap Grid`**, **`Copy`**, **`Dup`**, **`-15°`**, **`+15°`**, **`90°`**, **`Paste`** (enabled iff clipboard non-empty), **`Delete`**.
