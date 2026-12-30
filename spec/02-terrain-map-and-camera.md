# 02 — Terrain Map & Camera

Covers camera controls, orientation, terrain rendering modes, block color sampling, ground-only contours, water depth blending, existing track overlays, streaming budgets, and disk caching.

---

## Camera, Zoom & Orientation

### `MAP-001` — Panning & Cursor-Anchored Zoom
- Default zoom when opening the Studio for the first time **MUST** be **10.0 px/block**.
- **Panning**: Allowed via **RMB drag**, **MMB drag**, or **`Space + LMB` drag** in every tool mode (including during active `E`-key handle rotation). A movement exceeding **3 px** marks the gesture as a pan so releasing does not trigger a click action.
- **Keyboard pan**: Arrow keys pan when no track node is selected, stepping `max(12.0, (Shift ? 320.0 : 120.0) / pxPerBlock)` blocks along the screen-oriented direction.
- **Scroll zoom**: Multiplies or divides `pxPerBlock` by **1.15** per wheel notch, clamped to **`[0.25, 32.0]` px/block**, keeping the world XZ coordinate beneath the pointer stationary.
- **Texture filtering**: Map region tiles **SHOULD** use smooth linear filtering when `pxPerBlock < 1.0` and crisp nearest-neighbor filtering at `pxPerBlock >= 1.0`.

### `MAP-002` — Center on Player & Fit to Graph
- **Center on Player**: Sets viewport center to the player's current world XZ position without altering zoom.
- **Fit to Graph (`Home` / `0`)**:
  - Empty graph: centers on player at **10.0 px/block**.
  - Single-point or `< 1.0m` span: centers on the graph point at **10.0 px/block**.
  - Multi-node graph: fits cached edge bounds (or node bounds) inside `max(120, viewW - 120) × max(120, viewH - 100)` respecting current map orientation axis swaps, clamped to **`[0.25, 16.0]` px/block**.

### `MAP-003` — Cardinal Map Orientation (N-Up Default)
- The map **MUST** support 4 cardinal orientations: **`N-Up` (0, default)**, **`E-Up` (1)**, **`S-Up` (2)**, and **`W-Up` (3)**.
- Rotating in the `View` menu advances clockwise by `90°` (`(turns + 1) mod 4`).
- Orientation **MUST** persist across restarts via client preference key `map_quarter_turns`.
- All screen-to-world and world-to-screen transforms, arrow-key panning/nudging, and screen-right duplication **MUST** honor the active orientation.

---

## Map View Modes & Shading

### `MAP-004` — Map View Modes
- Cycling via **`H`** or `View → Map`: **`Topo`** (default) → **`CutFill`** → **`Flat`** → **`Topo`**.
- **`Flat`**: Outputs raw baked surface colors without relief shading, contours, or cut/fill tinting.
- **`Topo`**: Applies directional relief shading, ground-only contours, shoreline shadows, and seabed relief.
- **`CutFill`**: Applies `Topo` shading plus a cut/fill elevation difference heatmap relative to the active reference Y (default `64`).

### `MAP-005` — Surface Scanning & Block Appearance
- **Standard dimensions (no ceiling)**: Scans downward from the column's world surface height (clamped to `[minBuildY, maxBuildY]`), stopping at the first existing IR track block, non-replaceable solid block, or fluid.
- **Ceiling dimensions (e.g., Nether-like)**: Starts at `min(maxBuildY - 1, fallbackY + 24)` (where `fallbackY` is the player's Y or `64`), skips downward until air is encountered, then stops at the first solid, fluid, or IR track block.
- **Void / empty column**: Records a dark neutral empty color and fallback elevation with water depth `0`.
- **Lava**: Renders in a distinct high-visibility orange color with water depth `0`.
- **Block color sampling**:
  - Averages pixels with `alpha >= 64` from the block's upward-facing visual texture (falling back to any general face, particle texture, or platform map color).
  - Applies biome tinting whenever the block face is marked tinted.
  - Caches sampled base colors per block state to avoid repeated texture reads.

### `MAP-006` — Existing IR Track Overlay
- Any existing Immersive Railroading track block discovered during surface scanning **OR** sitting directly on top of the surface solid block (`topSolidY + 1`) **MUST** render in a distinct, unshaded rail highlight color (baseline: warm amber `#E69138`) so planners can clearly spot existing tracks to tie into.

### `MAP-007` — True Ground Height, Relief Shading & Ground-Only Contours
- Each baked pixel **MUST** store both:
  - **Visual surface Y** (top visible block, including tree canopies).
  - **True ground Y** (for non-ceiling dimensions: scans down from top solid skipping air, leaves, logs, wart blocks, and dry replaceable foliage so terrain relief ignores trees).
- **Land directional relief** (`Topo` and `CutFill`, land pixels only):
  - Samples North (`z - 1`) and West (`x - 1`) neighbors seamlessly across region-tile boundaries.
  - `slope = (visY - northVisY) + (visY - westVisY)`.
  - Altitude bias: `clamp((visY - 64) * 0.0018, -0.08, +0.14)`.
  - Upslope (`slope > 0`): `shade = min(1.22, 1.0 + alt + 0.06 + slope * 0.030)`.
  - Downslope (`slope < 0`): `shade = max(0.58, 1.0 + alt - 0.11 + slope * 0.045)`.
  - Flat (`slope == 0`): `shade = 1.0 + alt`.
- **Ground-only contours**: Darkens pixels where `floorDiv(groundY, 10)` differs from the North or West neighbor's `floorDiv(groundY, 10)` (shade multiplier `0.84` in `Topo`, `0.86` in `CutFill`). Tree canopy height differences **MUST NOT** create contour lines.

> **Audit Note:** The mode-switch toast in 1.21.1 reads `"5m/10m Contours"`, but the shader currently renders **10m** index contours only. Decide whether to add subtle 5m minor contours or update the toast text to `"10m Contours"`.

### `MAP-008` — Water Depth & Seabed Blending
- For water columns:
  - Scans down up to **32 blocks** for the first non-fluid seabed block (fallback muted green-gray if deeper/missing).
  - Stores unsigned water depth clamped to **`[1, 64]`**.
  - Blends seabed color with biome-tinted water (channel boost `× 1.08`), using `alpha = min(0.90, 0.34 + depth * 0.055)` and `depthShade = max(0.46, 1.0 - depth * 0.018)`.
  - In `Topo`/`CutFill`: applies a shoreline shadow (`shade = 0.84`) when adjacent to land (North or West depth `0`), otherwise subtle seabed relief shading (`clamp(1.0 + bedSlope * 0.025, 0.90, 1.08)`).

### `MAP-009` — Cut/Fill Heatmap Tinting
- Computes `dy = (groundY - 1) - (referenceY - 1)` against the active reference elevation:
  - **Level (`dy == 0`)**: Green tint at `0.28` opacity.
  - **Cut (`dy > 0`)**: `1..4m` yellow, `5..12m` orange, `> 12m` red; opacity `min(0.66, 0.20 + dy * 0.028)`.
  - **Fill (`dy < 0`, `ady = -dy`)**: `1..4m` cyan, `5..12m` blue, `> 12m` indigo; opacity `min(0.66, 0.20 + ady * 0.028)`.

---

## Region Streaming, Caching & Surface Queries

### `MAP-010` — Region-Tile Streaming & Eviction Budgets
- Terrain is cached in **`256 × 256` block region tiles** (`16 × 16` chunks per tile), storing color, surface Y, true ground Y, and water depth per pixel.
- **VRAM cap**: Maximum **64** active region tiles in memory (`2 km × 2 km` simultaneously visible), evicting least-recently-used **off-screen** tiles when exceeded (flushing dirty tiles to disk and freeing GPU textures).
- **Active viewport streaming** (when Studio is open):
  - Clamps viewport region span to `±16` regions from center.
  - Prioritizes regions/chunks **closest to the viewport center**.
  - Per-frame budgets (recommended baseline): up to **2** disk tile loads, up to **8** live chunk bakes (within client render distance), and up to **4** re-tints / GPU uploads.
  - Re-tints cached tiles automatically when view mode changes or when `CutFill` reference Y changes.
- **Passive background scanning** (when Studio is closed):
  - Spirals outward from the player chunk up to `min(16, renderDistance)` chunks, baking up to **2** chunks and uploading up to **1** dirty tile per tick (scanning up to `24` spiral steps/tick).
  - Flushes dirty tiles to disk periodically (every **600 ticks / 30 s**).

### `MAP-011` — World-Isolated Disk Cache & Live Refresh
- Region tiles **MUST** persist to disk isolated by **world identity + dimension** (sanitized key distinguishing singleplayer world, multiplayer server address, and dimension). Switching worlds or dimensions **MUST** flush and reset active memory tiles.
- Disk files **MUST** use a versioned magic header (rejecting corrupt or incompatible files gracefully without crashing) and write atomically via temporary file + rename.
- Opening the Studio **MUST** bump a refresh generation so currently loaded chunks smoothly re-bake in place to reflect recent building/grading **without** wiping unexplored cached regions loaded from disk.

### `MAP-012` — Surface Height & Water Depth Query Contract
- Querying the recommended track elevation at `(wx, wz)` with `fallbackY` **MUST** resolve in order:
  1. Cached true ground Y (if valid / `> minBuildY`).
  2. Cached visual surface Y (if valid / `> minBuildY`).
  3. Live loaded-chunk downward ground scan (skipping leaves, logs, wart blocks, and dry replaceable foliage).
  4. `floor(fallbackY)`.
- Querying water depth at `(wx, wz)` returns cached unsigned water depth (`0` if uncached or land).
