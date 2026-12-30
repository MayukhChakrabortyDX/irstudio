# 01 — Studio Shell & UI

Covers global triggers, screen lifecycle, studio-local GUI scaling, menus, toolbars, modal positioning, undo/redo, clipboard, and the complete input map.

---

## Global Triggers & Studio Lifecycle

### `UI-001` — Global In-World Keybinds
- All three global keybinds **MUST** be edge-triggered (firing once per press, ignoring key-repeat while held until released):
  - **Open Studio (`M` by default)**: Opens the 2D Track Studio **only** when the player is in a loaded world and no other screen is open.
  - **Quick Commit (`Enter` by default)**: Submits the current draft directly to the server when the draft has at least 1 edge and no commit is currently in flight. Reports an origin-conflict error if applicable, otherwise dispatches the compiled pieces.
  - **Quick Clear (`Backspace` by default)**: If the draft has any nodes or edges, clears the draft and posts a chat confirmation message.

> **Audit Note:** The in-world `Enter` quick commit currently bypasses the uneven-elevation Build Confirmation modal (unlike pressing `Build`/`Enter` inside the Studio). Decide during audit whether quick commit should remain immediate or open the confirmation modal when slopes exist.

### `UI-002` — Non-Pausing Studio Lifecycle
- The Track Studio **MUST NOT** pause singleplayer simulation while open.
- Pressing `M` inside the Studio (when no text input is focused and handle rotation is not active) **MUST** close the Studio.
- Closing the Studio (normally or via any unexpected screen transition) **MUST** restore the player's original game GUI scale and cursor visibility.

### `UI-003` — Studio-Local GUI Scale
- The Studio **MUST** support a persisted client-side GUI scale preference (`gui_scale` in the client preferences file, preserving unrelated keys):
  - `0` = **Auto** (default when missing or invalid)
  - `1..4` = **Manual** integer scale, clamped to `[1, maxSupportedScale]` where `maxSupportedScale` is capped at `4`.
- **Auto calculation**: Starts from the player's effective game GUI scale and decrements by `1` while `scale > 1` AND either `framebufferWidth / scale < 680` OR `framebufferHeight / scale < 340`.
- **Cycling**: `0 → 1 → ... → maxSupportedScale → 0`, persisted immediately.
- **Zoom compensation**: Changing Studio GUI scale while the map is open **MUST** rescale map zoom by `oldScale / newScale` (clamped to `[0.25, 32.0]` px/block) so world framing stays steady.
- **Scope**: The override **MUST** apply across all Studio screens (main Studio canvas, Track Style modal, Build Confirmation modal) and **MUST** revert on exit via both screen-close hooks and a periodic client-tick safety net.
- **Feedback**: Cycling displays a short label (`UI:Auto` / `UI:<n>x`) and a toast showing effective scale and logical dimensions.

---

## Navigation Bars & Status Readouts

### `UI-004` — Top Menu Bar
- The Studio **MUST** present a compact top menu bar containing:
  - **Left group**: Brand label (`IR Studio 1`, compacting or hiding gracefully on very narrow viewports) followed by four dropdown triggers: **`Edit`**, **`View`**, **`Snap`**, **`Track`**.
  - **Right group**: Quick-status summary readout (orientation, map mode, grid step, elevation mode; gracefully dropping less critical fields on narrow widths) and primary **`Build`** action button.
- Dropdown menus **MUST** be mutually exclusive with the Presets popover; opening one closes the other, and clicking outside closes open popovers.
- **Required dropdown items & enabled guards**:
  - **`Edit`**:
    1. `Undo (Ctrl+Z)` — enabled only when undo history exists.
    2. `Redo (Ctrl+Y)` — enabled only when redo history exists.
    3. `Clear Graph` — clears the track draft and closes menu.
    4. *(Guides section)* `Delete Selected Guide` — enabled only when a guide is selected.
    5. `Clear Scale Guides` — enabled only when at least one Scale guide exists.
    6. `Clear Angle Guides` — enabled only when at least one Angle/Edge Arc guide exists.
    7. `Clear All Guides` — enabled only when any guide exists.
  - **`View`**:
    1. `Center on Player` — centers camera on player, closes menu.
    2. `Fit to Graph` — fits camera to draft bounds, closes menu.
    3. `Orient: <N/E/S/W>-Up` — rotates map 90° clockwise, persists preference, **keeps menu open**.
    4. `Map: <Topo|CutFill|Flat>` — cycles map view mode.
    5. `Dimensions: <ON|OFF>` — toggles rulers, bottom scale bar, dimension pills, and Cut/Fill legend.
    6. `GUI Scale: <Auto|1x..4x>` — cycles Studio-local GUI scale and resizes Studio.
  - **`Snap`**:
    1. `Grid: <1m|0.5m|4m|8m|16m|OFF>` — cycles grid snap step.
    2. `Elevation: <Surface|Chain|Fix Y>` — cycles elevation mode.
  - **`Track`**:
    1. `Grading: <OFF|1:1|1:2>` — cycles terrain grading slope mode.
    2. `Track Style... (B)` — closes menu and opens the Track Style modal.
- **`Build`** triggers the build-confirmation / commit flow (`ELEV-009`, `BLD-004`).

### `UI-005` — Bottom Toolbar & Floating Sub-Bars
- The bottom toolbar **SHOULD** organize into three balanced zones (tightening spacing on narrow viewports):
  - **Left zone (Scale Bar)**: Visible when Dimensions are enabled and horizontal space permits (at least `60px` available). Selects a candidate bar length from `{2, 5, 10, 20, 50, 100, 200, 500, 1000, 2000}` m whose rendered pixel width is closest to `68px`. Displays distance, optional `px/m`, and active gauge (truncating gracefully on narrow widths).
  - **Center zone (Tool Selector)**: **`V Select`**, **`P Pen`**, **`S Switch`** | **`T Scale`**, **`O Angle`** (highlighting the active tool).
  - **Right zone (Actions)**: **`+Parallel`** (duplicates connected component `5.0m` left) | **`Presets`** toggle popover.
- **Floating Sub-Bars**: Positioned centered directly above the bottom toolbar and **MUST** hide whenever the Presets popover is open:
  - **Pen Sub-Bar** (visible in Pen tool): **`1 Line`**, **`2 Arc`**, **`3 Curve`**, **`4 S-Curve`** | **`5 Single`** / **`5 Chain`** toggle (defaults to `Single`).
  - **Angle Sub-Bar** (visible in Angle tool): **`1 Center`**, **`2 Edge Arc`**.

### `UI-006` — Priority Top-Center Banner Pill
- When active, a single top-center banner **MUST** display strictly in this priority order (only the highest-priority condition shows):
  1. Active interactive handle rotation hint (`E`-key mode).
  2. Origin conflict error.
  3. 3-way switch port overload warning (`WARN: [3-WAY LIMIT]`).
  4. Transient feedback toast (default display duration **2,500 ms**).

### `UI-007` — Modal Placement & Non-Overlap Rules
To visually distinguish editing contexts at a glance:
- **Single-Node Inspector** **SHOULD** anchor at **top-left** (visible when exactly 1 track node is selected) and **MUST** hide automatically when an open top-left dropdown overlaps it.
- **Full-Structure Inspector** **SHOULD** anchor at **top-right** (visible when `>= 2` track nodes are selected).
- **Height-Map / Elevation Profile Panel** **SHOULD** anchor at **bottom-left**.
- **Guide Inspector** **SHOULD** anchor at **bottom-right** (visible when a measurement guide is selected and Presets popover is closed).
- **Presets Popover** **SHOULD** anchor at **bottom-right**, mutually exclusive with top dropdowns, and **MUST** hide the Guide Inspector and floating tool sub-bars while open.
- **Cut/Fill Legend** **SHOULD** anchor at **bottom-right** (only when Dimensions are ON and map mode is `CutFill`), shifting upward automatically above the Guide Inspector when visible.
- **Rulers & Compass Badges**: When Dimensions are ON, top/left metric rulers are displayed; 4 cardinal edge badges (`N`, `E`, `S`, `W`, with `N` visually accented) shift inward clear of rulers.
- **Overlay Modals** (Track Style & Ballast modal, Uneven-Elevation Build Confirmation modal) **MUST** render centered over a dimmed live Studio canvas.

---

## History & Clipboard

### `UI-008` — Undo & Redo
- The Studio **MUST** maintain deep undo/redo snapshots covering: all nodes, all edges, next monotonic IDs, primary selection, multi-selection set, and switch-branching state.
- Minimum undo history depth: **50** snapshots (dropping the oldest when exceeded).
- Pushing any new undo snapshot **MUST** clear the redo stack.
- Continuous interactive gestures (node drag, group drag, corner scale drag, profile Y drag, `E`-key rotation) **MUST** push undo **lazily** on the first actual movement/change past deadzone, never on empty clicks.
- Clicking `Undo` / `Redo` or pressing `Ctrl+Z` / `Ctrl+Y` (`Ctrl+Shift+Z`) **MUST** swap snapshots and mark geometry dirty.

### `UI-009` — Selection Clipboard (`Copy`, `Cut`, `Paste`, `Duplicate`, `Select All`)
- Clipboard contents **MUST** persist in memory across Studio close/reopen within the same client session.
- **Copy (`Ctrl+C`)**: Stores all selected nodes (relative to selection XZ centroid) and all internal edges (edges where both endpoints are selected), preserving yaw, node kind, manual-yaw flag, handle lengths, switch-main flag, and port signs.
- **Cut (`Ctrl+X`)**: Copies the selection, then deletes the selected nodes and any incident edges.
- **Paste (`Ctrl+V` / Inspector `Paste`)**:
  - `Ctrl+V` pastes centered at the cursor world position when inside the map viewport, else at the viewport center.
  - Inspector `Paste` always pastes at the viewport center.
  - Snaps XZ delta to the active grid step (or `1.0m` if grid is OFF) and rounds Y delta to the nearest integer relative to the active placement elevation.
  - **Anti-overlap probe**: Up to **8** attempts checking whether the first pasted node lands within `0.25m` of an existing node; each collision shifts paste offset by `+4.0m` on X.
  - Creates nodes first, then internal edges; stops adding edges at **256** total edges and reports an edge-limit notice.
  - Selects all pasted nodes and switches to **Select** tool.
- **Duplicate (`Ctrl+D` / Inspector `Dup`)**: Copies the current selection (updating clipboard) and pastes offset by **4.0m screen-right** (respecting current map orientation), snapped to `0.5m`, selecting the duplicated nodes and switching to **Select** tool.
- **Select All (`Ctrl+A`)**: Selects every node in the draft and switches to **Select** tool.

---

## Input Precedence & Complete Keybind Map

### `UI-010` — Focused Text Input Precedence
While any numeric or search text input has keyboard focus:
- **`Enter`** (main or numpad) **MUST** parse, validate, and apply the value, then unfocus the input.
- **`Escape`** **MUST** revert the field text to the current valid value and unfocus without closing popovers or the Studio.
- All other keys **MUST** route exclusively to the focused text input.

### `UI-011` — Complete Keybind, Escape Cascade & Mouse Table

#### Cascading `Escape` Priority (highest to lowest)
1. Unfocus active text input (reverts value).
2. Cancel active `E`-key handle rotation (restores original yaw, manual flag, and handle lengths).
3. Cancel active corner scale drag (restores `1.0×`).
4. Cancel active Pen arc/curve drawing gesture.
5. Cancel pending measurement guide placement.
6. Cancel active marquee box selection.
7. Cancel active group drag (restores original positions).
8. Close open top menu dropdown.
9. Close Presets popover.
10. Clear selection / end Pen chain (if any node selected).
11. Switch back to **Select** tool (if in another tool).
12. Close the Studio.

#### Keyboard Shortcuts
| Key(s) | Context | Behavior |
| :--- | :--- | :--- |
| `Ctrl+Z` | Studio | Undo |
| `Ctrl+Y` / `Ctrl+Shift+Z` | Studio | Redo |
| `Ctrl+A` | Studio | Select all nodes & switch to Select |
| `Ctrl+C` / `Ctrl+X` | Studio | Copy / Cut selected nodes & internal edges |
| `Ctrl+V` | Studio | Paste at cursor (or viewport center) |
| `Ctrl+D` | Studio | Duplicate selection `4m` screen-right |
| `V` / `P` / `S` | Studio | Switch to Select / Pen / Switch tool |
| `T` / `O` | Studio | Switch to Scale / Angle guide tool |
| `1` / `2` / `3` / `4` | Pen tool | `Line` / `Arc` / `Curve` / `S-Curve` |
| `5` | Pen tool | Toggle `Single` (default) vs `Chain` mode |
| `X` | Pen tool | Cycle Pen shape mode |
| `1` / `2` | Angle tool | `Center` / `Edge Arc` mode |
| `N` | Studio | Start new Pen chain (deselect & switch to Pen) |
| `L` | `>= 2` nodes selected | Straighten selected path |
| `F` | Switch selected | Flip switch root to opposite end of diverging edge |
| `R` | Node(s) selected | Rotate `+15°` (`Shift`: `-15°`, `Alt`: `1°` step) |
| `E` | Single node selected | Start / confirm interactive handle rotation |
| `B` | Studio | Open Track Style & Ballast modal |
| `H` | Studio | Cycle map mode (`Topo → CutFill → Flat`) |
| `Y` | Studio | Cycle elevation mode (`Surface → Chain → Fix`) |
| `G` | Studio | Cycle grid snap (`1m → 0.5m → 4m → 8m → 16m → OFF`) |
| `Home` / `0` | Studio | Fit view to graph |
| `Delete` / `Backspace` | Studio | Delete selected guide (priority) or selected track node(s) |
| `Enter` / Numpad `Enter` | Studio | Trigger build confirmation / commit flow |
| `Space` (hold) | Studio | Enable `Space + LMB` camera pan |
| Arrow keys | Nodes selected | Nudge XZ in screen space (`1.0m`; `Shift`: `10.0m`; `Alt`: `0.5m`) |
| Arrow keys | No nodes selected | Pan camera in screen space (`max(12, (Shift ? 320 : 120) / pxPerBlock)`) |
| `M` | Studio | Close Studio |

#### Scroll Wheel Priority
1. **Active `E`-key handle rotation**: Adjusts connected curved handle lengths (`±1.0m`; `Shift`: `±5.0m`; minimum `1.0m`).
2. **Pointer inside Height-Map Profile panel**: Within `14px` of a handle adjusts that node's Y (`±1.0m`; `Shift`: `±0.5m`); otherwise consumes scroll without zooming the map.
3. **Map canvas**: Cursor-anchored zoom (`×1.15` / `÷1.15`, clamped `[0.25, 32.0]`).

#### Right-Click Quick Click (no drag, `<= 3px` movement)
- **Pen tool**: Cancels in-progress arc/curve draw if active; otherwise ends active chain.
- **Scale / Angle tool**: Cancels pending placement.
- **Select / Switch tool**: Over a track node → selects node (`Shift + RMB` deletes it); over a guide handle/body → deletes that guide; over empty space → clears selection.
- **Height-Map Profile handle**: Snaps that node to local surface Y.
