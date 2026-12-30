# 08 — Dependency Behavioral Contracts

Defines **what behavior IR Track Studio requires** from its host platform (Minecraft + mod loader) and from **Immersive Railroading** — strictly as implementation-agnostic contracts. How each Minecraft version fulfills these contracts (native APIs, compatibility layers, patches, or loader hooks) is up to that version's port.

---

## Part A — Host Platform Contracts (Minecraft & Mod Loader)

### `DEP-PLT-001` — World Vertical Bounds & Column Sampling
The platform **MUST** allow reading:
- Active dimension vertical bounds (`minBuildY`, `maxBuildY`) and whether the dimension has a roof/ceiling (e.g., Nether-like).
- Surface heightmap, block identity/state, fluid presence (water vs lava), foliage/replaceable classification, biome water color, and sampled block surface appearance (top-face texture color + biome tint, with map-color fallback).

### `DEP-PLT-002` — Fullscreen 2D Canvas, Input & Virtual Pointer Lock
The platform **MUST** provide:
- A non-pausing fullscreen overlay screen receiving mouse clicks, releases, drags, scroll wheel, key presses/releases, and window focus events.
- 2D drawing primitives for filled/stroked rectangles, arbitrary lines/polylines, textured quads, crisp text measurement/rendering, and clipped/scissored regions.
- Ability to **hide the OS pointer**, **read relative pointer motion**, and **reposition the pointer** (to support infinite 360° `E`-key handle rotation), reliably restoring pointer visibility on exit or focus loss.

### `DEP-PLT-003` — Studio-Local GUI Scaling
The platform **MUST** allow temporarily overriding the logical UI scale while Studio screens are active (without mutating the user's saved game GUI scale) and reliably restoring the user's original scale when returning to normal gameplay or other screens.

### `DEP-PLT-004` — Dynamic 2D Region Textures
The platform **MUST** support creating, updating (`256 × 256` RGBA pixels on the render thread), drawing, switching filtering between **nearest-neighbor** and **linear**, and releasing GPU-backed textures upon eviction.

### `DEP-PLT-005` — Reliable Client↔Server Messaging
The platform **MUST** support sending structured binary/tag payloads reliably in both directions (client → server build commits, server → client build results and blocked coordinates).

### `DEP-PLT-006` — Server Tick Scheduling & Shutdown Hook
The platform **MUST** provide:
- A once-per-server-tick callback for stepping the tick-budgeted build/grade queue.
- A server-stopping callback to release all temporarily force-loaded chunks and discard pending jobs cleanly.

### `DEP-PLT-007` — Scoped Chunk Force-Loading
The platform **MUST** support checking whether a chunk is already force-loaded, temporarily forcing chunks to stay loaded during asynchronous multi-tick grading/building, and releasing them deterministically when the job ends.

### `DEP-PLT-008` — Non-Cascading World Edits & Player Context
The platform **MUST** allow:
- Placing/replacing blocks synchronized to clients **without** triggering cascading neighbor physics updates.
- Querying player position/yaw, Creative vs Survival mode, active offhand held item, and sending chat / action-bar progress messages.

### `DEP-PLT-009` — Client Preferences & Atomic Disk Storage
The platform **MUST** provide access to the client game directory for:
- Reading/writing lightweight key-value client preferences (`gui_scale`, `map_quarter_turns`) without clobbering unrelated keys.
- Reading/writing world-and-dimension-isolated compressed binary map cache files atomically (write temp file → replace).

---

## Part B — Immersive Railroading & Track Ecosystem Contracts

### `DEP-IR-001` — Track Catalog, Gauge & Bed Discovery
The track mod **MUST** allow enumerating:
- All installed track definitions (ID, display name, pack name).
- All available gauges (name, metric width/scale).
- All valid rail bed / bed fill items (with display names and renderable icons).
- Importing complete track settings directly from an IR track blueprint item held in the player's offhand.

### `DEP-IR-002` — Coordinate Convention & Lossless Serialization
- World yaw convention **MUST** match `0° = +Z (South)`, `90° = +X (East)`, `180° = -Z (North)`, `270° = -X (West)`.
- Compiled track piece specifications (origin, track type, length, gauge, bed/fill, positioning, smoothing, grade crossing, placement/custom control points, direction) **MUST** survive lossless client → server serialization and world save/reload.

### `DEP-IR-003` — Arbitrary Cubic-Curve Switch Parents
- The track mod **MUST** support a **switch parent piece** whose geometry is an **arbitrary user-defined cubic Bézier curve** of exact compiled length (rather than forcing an auto-extended straight stock rail), while retaining its **switch routing identity** so rolling stock routes between the parent track and its attached diverging child leg.
- This capability **MUST** survive world save/reload cleanly.
- *Why required*: Without it, every switch forces an auto-sized straight stock rail that overshoots close junctions ("spears") and makes curved turnouts, Y-switches, and stub-free crossovers impossible.

### `DEP-IR-004` — Accurate Rendering of Curved Switch Parents
- When rendering a placed switch parent piece that carries custom cubic-curve geometry (`DEP-IR-003`), the renderer **MUST** draw its true cubic-curve rail model rather than forcing a straight switch model.
- *Why required*: Without it, curved switch parents visually appear straight and separate from their real curved collision/pathing track and diverging blade.

### `DEP-IR-005` — Non-Mutating Footprint Inspection & Anchor Relocation
- Enumerating a track piece's or switch's planned block footprint **MUST NOT** mutate internal builder state (repeated calls must be pure/side-effect-free).
- Callers **MUST** be able to relocate a piece's primary root anchor block onto another cell within its own footprint and re-parent an attached diverging child leg onto the parent switch's relocated anchor.
- *Why required*: Without pure enumeration and relocation, inspecting a switch before building corrupts its placement list and destroys closely-placed switches due to overlapping root anchor blocks.

### `DEP-IR-006` — Child-Leg Precedence on Stacked Switch Overlap Cells
- When a single world block contains stacked/overlapping tracks from both a parent switch root and its diverging child leg, train pathfinding / overlap cache resolution **MUST** prefer the **diverging child leg** over the **parent switch root** (walking parent links across stacked cells).
- *Why required*: Without it, closely-placed switches whose child gag lands underneath the parent's root block silently drop the child leg during overlap lookup, forcing trains straight through junctions even when the switch is thrown to turn.

### `DEP-IR-007` — Smooth Switch Blade Taper & Shallow-Turnout Safety
- Client-side rendering of a switch's diverging blade in its straight/default state **MUST**:
  - Taper the moving rail smoothly with a **C¹-continuous ease** (baseline: cosine ease `0.5 × (1 + cos(πu))` with matching tangent yaw tilt) rather than a discontinuous linear kink.
  - Provide a safe non-zero taper fallback on very shallow turnouts whose lateral deflection stays below `0.5 × gaugeScale` (preventing divide-by-zero or popped rail seams).
- This adjustment is visual only and **MUST NOT** alter train physics or saved world data.

### `DEP-IR-008` — Flexible Stacking, Validation, Building & Track Identification
- The track mod **MUST** support:
  - Marking secondary track cells flexible so closely-placed turnouts and crossings can share cells.
  - Pre-build placement validation (`canBuild`) decoupled from world mutation.
  - Creative free placement (with optional area clearing) and Survival material-consuming placement.
  - Reliable runtime identification of existing IR track blocks so both the 2D map overlay and terrain grader can detect and protect them.

### `DEP-IR-009` — 3D Track Style Preview Rendering
- The track mod **SHOULD** provide rendering data for a short straight track sample (rail, base, gauge, bed fill) so the Track Style modal can display a live interactive 3D preview.
