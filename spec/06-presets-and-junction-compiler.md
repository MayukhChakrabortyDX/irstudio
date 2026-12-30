# 06 — Presets & Junction Compiler

Covers the non-destructive track presets catalog and the deterministic bidirected port-graph compiler that converts user graphs into stub-free track pieces.

---

## Track Presets

### `COMP-001` — Non-Destructive Stamping & Atomicity
- Every preset **MUST** append onto the existing draft (never clear existing tracks).
- **Atomic pre-check**: Checks `edgeCount + neededEdges <= 256` *before* mutating or pushing undo. Fails cleanly with zero side effects if exceeded.
- Records a **single undo snapshot** per stamp.
- **Placement origin `(cx, y, cz)`**: `cx, cz` snapped from viewport center using the active grid step; `y` uses `fixedTrackY` in `Fixed` mode, otherwise local true ground elevation (in both `Surface` and `Chain` modes).
- Selects all newly created nodes, switches to **Select** tool, and closes the Presets popover so the user can immediately drag the stamped structure into place.

### `COMP-002` — Curves & Arcs Presets
Controlled by a shared **`Radius`** selector in the Presets popover:
- Default **`16m`**, clamped **`[8, 300]m`**.
- `-`/`+` step: **`4m`** up to `64m`, **`16m`** above `64m` (and **`20m`** with **`Shift`**).
- Presets (using circular Bézier constant `K = 0.55228475`):
  1. **`Circle`** (4 nodes, 4 curved edges; min radius `6m`): Handle length `K × r`.
  2. **`Ellipse`** (4 nodes, 4 curved edges; min radii `6m`): Default semi-axes `rx = 1.4 × R`, `rz = 0.85 × R`; handles `kx = K × rx`, `kz = K × rz`.
  3. **`90° Arc`** (2 endpoints, 1 curved edge; min radius `6m`): Handle `(4/3) × r × tan(θ/4)`, geometric midpoint centered at `(cx, y, cz)`.
  4. **`45° Arc`** (2 endpoints, 1 curved edge; sweep clamped `[10°, 135°]` in solver): Same formula, centered at `(cx, y, cz)`.

### `COMP-003` — Junctions & Yards Presets
All flat at `y`, oriented East-West (except the 90° crossing pairing E-W and N-S):
1. **`Single X-Over`** (defaults: spacing `6.0m`, length `28.0m`; 6 nodes, 5 edges: 4 straight + 1 diagonal diverging; `halfL >= 12m`, `halfS >= 2.5m`, `dx = min(7, halfL - 5)`).
2. **`Double X-Over` (Scissors)** (defaults: spacing `6.0m`, length `32.0m`; 8 nodes, 8 edges: 6 straight + 2 crossing diagonals without a shared center node; `halfL >= 15m`, `halfS >= 2.5m`, `dx = min(8, halfL - 6)`).
3. **`2-Track Cross`** (defaults: spacing `5.0m`, length `24.0m`; 8 endpoints, 4 independent straight edges; `halfL >= 10m`, `halfS >= 2.5m`).
4. **`4-Track Ladder`** (defaults: `4` tracks clamped `2..6`, spacing `5.0m` min `4.0m`, length `36.0m`; `3 × tracks - 2` edges; internal switch stagger `10.0m` + `4.0m` stub before next switch).

---

## Bidirected Port-Graph Compiler

### `COMP-004` — Port Incidence & Edge Filtering
- Skips any edge with missing endpoints or total 3D distance **`< 1.0m`**.
- Registers every valid edge at both endpoint ports `(nodeA, portA)` and `(nodeB, portB)`.
- Turnouts are derived **purely from port incidence** (`>= 2` valid edges sharing the same `(node, port)`), never from creation order or node label.
- Turnout ports are sorted deterministically by `(nodeId asc, portSign asc)` before emission.

### `COMP-005` — Deterministic Main vs Diverging Leg Selection
For any port with `>= 2` edges (sorted by edge ID ascending):
- **Main leg**:
  1. Prefers any **geometrically straight** edge (`STRAIGHT`, or flat `|ΔY| < 0.05` with departure & arrival yaws within `1.5°` of chord): prefers `isSwitchMain`, then longest length.
  2. Otherwise (all curved): prefers non-`SWITCH_DIVERGING` → `isSwitchMain` → smallest initial `|curvature|` (tie margin `1e-6`) → lowest edge ID.
- **Diverging leg**: Lowest edge ID among remaining incident edges (`!= mainEdge`).

### `COMP-006` — Stub-Free Dual-Switch Edge Splitting
- When a single edge is consumed by turnouts on **both** ends (e.g., crossover diagonals or back-to-back switches), the compiler **MUST** split its cubic curve cleanly at **`t = 0.5`** via De Casteljau subdivision so each turnout owns its exact half with **zero overlap** and **zero stock-rail overshoot**.

### `COMP-007` — Parent-Before-Child Turnout Emission & Handedness
- Each turnout **MUST** emit its **parent main-route piece immediately before** its **attached child diverging piece** (`attachToParentSwitch = true`), sharing the floored root origin `floor(root.pos)`.
- **Curvature-difference handedness** (determines which side the switch blade diverges toward):
  1. Primary: Signed initial curvature at `t = 0`, `κ(0) = (2/3) × dot(p2 - p0, leftVec) / |p1 - p0|²`. Compare `Δκ = κ_div(0) - κ_main(0)`; if `|Δκ| > 1e-4`, sign selects left vs right divergence.
  2. Fallback 1: Compare lateral offset of both curves at equal physical arc lengths `{2.0, 4.0, 8.0}m` (first `|Δlat| > 1e-4` wins).
  3. Fallback 2: Endpoint lateral dot product `dot(p3 - p0, leftVec)`.
  *(Note: map handedness according to IR's switch-blade polarity convention, see `DEP-IR-003`.)*
- Both turnout legs mark their source edge IDs as handled so Pass 2 never emits duplicate pieces.

### `COMP-008` — Maximum Piece Length Subdivision (`96.0m`)
- Maximum compiled track piece length is **`96.0m`**.
- **Long curves / switch legs**: If 32-step arc length exceeds `96.0m`, subdivides via De Casteljau into `ceil(arcLen / 96.0)` equal-`t` cubic segments. For turnouts, segment `0` forms the switch leg and segments `1..n-1` emit immediately after as plain custom curve pieces.
- **Long flat integer straights**: Splits integer length evenly across `ceil(dist / 96.0)` native straight pieces (distributing remainder `+1` across first segments). Long sloped or non-integer straights convert to cubic and subdivide.

### `COMP-009` — Straight vs Cubic Rules, Origin Avoidance & Crossings
- Remaining unhandled edges emit once in Pass 2.
- **Origin-avoidance orientation**: Prefers building from non-turnout end → turnout end, and tries flipping direction on un-subdivided edges if the first endpoint's integer origin block is already used.
- **Native `STRAIGHT` emission** occurs **only when ALL three hold**:
  1. Flat: `|ΔY| < 0.05m`.
  2. Collinear: Edge kind is `STRAIGHT`, OR both endpoint yaws lie within **`1.5°`** of chord.
  3. Integer length: `|dist - round(dist)| < 0.05m`.
  *(Straight piece length passed to IR includes both endpoint blocks: `max(2, round(dist) + 1)`.)*
- All other edges (arcs, curves, S-curves, slopes, non-integer straights) compile as cubic Bézier custom pieces with `length = max(2, ceil(max(chord, arcLen)) + 1)`.
- **Crossings**: Geometric intersections between separate edges are **not** split into graph nodes; overlapping edges compile independently and stack flexibly during server placement (`BLD-008`).

### `COMP-010` — Topology Overload Warnings
- **`3-way switch overload`**: Whenever `>= 3` valid edges share a single `(node, port)`, the Studio **MUST** show a non-blocking amber warning (`[3-WAY LIMIT]`). The compiler still emits the 2-way turnout cleanly and compiles the 3rd+ edge in Pass 2 as a plain track piece.
