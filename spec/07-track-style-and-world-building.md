# 07 — Track Style & World Building

Covers the Track Style & Ballast modal (with 3D preview), client-server commit protocol, Creative vs Survival rules, tick-budgeted chunked server building, switch anchor collision avoidance, safe retry on blocked placement, and civil-engineering terrain grading.

---

## Track Style & Ballast Picker

### `BLD-001` — Categories, Search & Deduplication (`B` Key)
Opens centered over a dimmed live Studio canvas (`isPauseScreen = false`), obeying Studio-local GUI scale (`UI-003`). Provides a case-insensitive substring search filter (resetting list scroll to top on edit) across four categories:
1. **Track Type**: All registered IR track definitions, deduplicated by track ID; shows track name and pack name.
2. **Rail Bed** & **Bed Fill**:
   - First entry is always **`None (Air)`**.
   - Remaining entries come from valid IR rail bed items, **deduplicated by BOTH item identity AND normalized lowercase trimmed display name**, normalized to stack count `1`, sorted alphabetically by display name.
   - Displays item/block icons in list rows and on the category selector buttons.
3. **Gauge**: All available IR gauges, **deduplicated by BOTH rounded metric value (`0.0001m` precision) AND display name**. Displays name and exact metric width.

### `BLD-002` — Track Style Options & Actions
- **`Grade Crossing`**: ON/OFF toggle.
- **`Track Positioning`**: Cycles supported IR vertical positioning modes (default: smooth).
- **`Track Smoothing`**: Cycles `BOTH` (default) / `NEAR` / `FAR` / `NEITHER` (drives vertical curve profile in `ELEV-008`).
- **`Copy Offhand`**: Inspects the player's offhand item:
  - Empty → notice toast.
  - IR track blueprint item → imports full track settings (track type, gauge, bed, fill, smoothing, positioning, crossing).
  - Valid placeable block item → copies single block into **Bed Fill** (if Bed Fill tab active) or **Rail Bed** (otherwise).
  - Anything else → guidance toast.
- **`Reset`**: Restores default IR settings (standard gauge, default track, no bed/fill, smooth positioning, `BOTH` smoothing, grade crossing OFF).
- **`Done` / `Escape`**: Returns to Studio canvas.

### `BLD-003` — Interactive 3D Track Preview
- Renders a **3-block straight** sample using the currently selected track type, gauge, rail bed, and bed fill.
- Initial orientation: yaw `35°`, pitch `58°`, zoom `1.0`.
- Auto-rotates yaw at **`24°/s`** while not being dragged.
- **LMB drag** inside preview region orbits yaw (`+dx × 0.8`) and pitch (`+dy × 0.6`, clamped **`[20°, 85°]`**).
- **Mouse wheel** inside preview region zooms by **`×1.12` / `÷1.12`**, clamped **`[0.5, 2.2]`**.

---

## Commit Protocol & Tick-Budgeted Server Build

### `BLD-004` — Batching, Reassembly & Failsafe Timeout
- Client chunks compiled pieces into commit messages of at most **`128` pieces per message**, carrying shared `batchId`, `batchIndex`, `batchCount`, and `gradeMode`.
- Server reassembles multi-message batches keyed per player and `batchId`; rejects out-of-range indices or mismatched counts; expires incomplete batches after **`200 ticks` (~10 seconds)** and responds with failure.
- Client sets `commitInFlight = true` with a **`30-second` failsafe timeout** so dropped server responses never permanently lock the `Build` button.

### `BLD-005` — Creative vs Survival Behavior
- **Creative mode**: Runs optional terrain grading (`BLD-010`), runs IR's creative block-clearing when configured, and builds without material consumption.
- **Survival mode**: **MUST skip terrain grading** and creative area clearing; builds using player inventory / material consumption per piece. On missing materials, aborts cleanly, releases forced chunks, reports how many pieces were already placed, and returns the stalled piece origin so the client draft is preserved and highlighted.

### `BLD-006` — Tick-Budgeted 4-Stage Pipeline
Active build jobs execute FIFO on the server with a **`15 ms`/tick** soft budget across four sequential stages:
1. **`GRADE`** (Creative & grading enabled only): Up to **`400` columns/tick**.
2. **`PREPARE`**: Up to **`8` pieces/tick** — force-loads spanned chunks, constructs piece builders, runs switch anchor collision avoidance (`BLD-008`), marks gags flexible, attaches child diverging pieces to their matching parent switch (`yaw` within `< 45°` at same origin), and runs creative area clearing if enabled.
3. **`VALIDATE`**: Up to **`16` pieces/tick** — validates **every** piece's buildability *before* placing a single track block.
4. **`BUILD`**: Up to **`6` pieces/tick** — commits pieces in prepared order.
- Reports action-bar progress during grading and for batches exceeding **`8` pieces**, plus a final chat summary.
- Any unexpected exception **MUST** release forced chunks, abort the job, notify the player, and return a failure result so client drafts are never lost.

### `BLD-007` — Scoped Chunk Force-Loading
- Computes chunk bounding box around each piece padded by **`±1` chunk** (clamped **`±8` chunks** from origin).
- Force-loads **only** chunks not already force-loaded by the server, tracking them per job.
- Releases **only** the chunks this job forced on completion, abort, validation failure, material failure, exception, or server shutdown.

### `BLD-008` — Switch Parent Anchor Collision Avoidance & Flexible Stacking
- Across multi-piece batches, marks secondary track cells flexible on all pieces after the first so closely-placed junctions and crossings can share gag cells safely.
- When a switch parent piece is paired with an attached diverging child at the same origin, builds an avoid-set containing the child diverging leg's footprint cells.
- If a piece's primary root anchor cell collides with an already-claimed/existing root anchor (**hard collision**) OR falls inside its own child diverging leg's footprint (**soft avoid**):
  - Searches candidate secondary cells in the piece's own footprint not claimed and free of existing root anchors, choosing the closest cell.
  - Prefers clean cells outside the avoid-set; falls back to an avoid-set cell **only** for hard collisions.
  - Swaps the root anchor to the chosen cell (updating the parent position reference) and re-points any attached child diverging piece to the parent's relocated anchor.

### `BLD-009` — Pre-Build Validation & Safe Retry
- If **any** piece fails pre-build validation: **no track piece is placed**, forced chunks are released, chat informs the player of the blocked coordinate, and the server replies with `(success = false, blockedPos)`.
- **On failure**: Client **MUST preserve the entire draft untouched** and draw a pulsing red **`[BLOCKED — FIX & RETRY]`** marker on the 2D map at `blockedPos` (cleared automatically on the next graph edit or commit attempt).
- **On success**: Client pushes an undo snapshot (so the built graph can still be recovered via Undo if desired), clears the draft, and marks loaded terrain map chunks for refresh.

---

## Civil-Engineering Terrain Grading

### `BLD-010` — Grading Modes & Unified Corridor Distance Field
Creative-only (`OFF` disables grading):
| Mode | Slope Ratio | Max Slope Reach | Vertical Offset Profile (`excess = d - halfCrown`) |
| :--- | :--- | :--- | :--- |
| **`OFF`** | — | — | Disabled |
| **`1:1`** | `1:1` | `22m` | `vertOff = excess` (up to `22m` vertical) |
| **`1:2`** | `1:2` → `1:1` | `30m` | `excess × 0.5` for `excess <= 16m`, then `8 + (excess - 16)` up to `30m` (`22m` max vertical) |

- Centerline sampled at `<= 1.5m` intervals.
- **Roadbed crown half-width**: `max(2.5, ceil(gauge * 0.875) + 1.0)` (standard gauge `1.435m` → `3.0m` half-width / ~6m crown).
- **Roadbed target Y**: `floor(trackY) - 1` (one block below rail base), clamped to **`[minBuildY + 1, maxBuildY - 8]`**.
- Aggregates conflicting overlapping columns per `(wx, wz)` using max fill / min cut; on overlapping roadbed cells, **cut takes priority** (`cutY = min(cutY, fillY)`).

### `BLD-011` — Track Protection, Fluids, Biome Materials & Headroom
- **Existing track protection**: Before modifying any column, scans `[min(fillY, cutY) - 1, max(fillY, cutY) + 4]`; if **any** existing IR track block is present, the **entire column is skipped untouched**. Individual clearing loops also never remove track blocks.
- **Open-sky cuts & solid embankments** (no automatic tunnels or bridges):
  - Natural ground scan skips air, **all fluids (water/lava)**, leaves, logs, saplings, flowers, and replaceable vegetation — embankments fill solid up from the river/lake bed through water to `fillY`.
- **Biome-matched materials** (no ballast placed; IR provides rail bed):
  - Default: grass / dirt / stone.
  - Sand / sandstone → sand / sandstone / sandstone.
  - Red sand / red sandstone → red sand / red sandstone / red sandstone.
  - Terracotta → original terracotta / terracotta / terracotta.
  - Snow block → snow block / dirt / stone.
- **Cut / Fill / Level rules**:
  - **Cut (`groundY > cutY`)**: Clears skyward down to `cutY + 1`. Roadbed sets surface material and plugs air/fluid immediately below (`cutY - 1`). Slope caps with surface material **unless** cut depth `> 8` blocks and block is natural stone/deepslate (preserving rock cliff faces).
  - **Fill (`fillY > groundY`)**: Fills sub-fill within 3 blocks of surface and deep-fill deeper, capped with surface material. Roadbed clears at least **6 blocks headroom above roadbed** (`5` blocks above rail base) plus skyward overburden. Slope clears only foliage/replaceable blocks above slope.
  - **Level roadbed (`groundY == fillY`)**: Clears at least **6 blocks headroom above roadbed** plus skyward overburden.
- All grading block edits **MUST** synchronize to clients **without** triggering cascading neighbor physics updates.
