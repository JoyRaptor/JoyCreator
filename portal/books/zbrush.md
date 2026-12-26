# ZBrush: shortcuts, raw list

Given by the owner on 2026-12-26 as a starting point. UNVERIFIED: check each one against the maker's own page and in the program before a pad uses it; some lines doubt themselves.

Default ZBrush hotkeys are organized below in tiers from the ones you will use every few seconds to specialized and rare shortcuts. (On macOS, substitute Cmd for Ctrl in most file and UI shortcuts, though viewport/masking actions generally still use Ctrl.)
Tier 1: Constant Navigation & Sculpting Modifiers
These are the muscle-memory foundation of ZBrush. You will rarely take your fingers off these keys.
 * Alt + LMB Drag (on canvas) — Pan / Move camera
 * Alt + LMB Drag, then release Alt — Zoom / Scale camera
 * Shift + LMB Drag (while rotating) — Snap camera to nearest orthographic view (Front, Back, Side, Top, Bottom)
 * Shift + LMB (on mesh) — Smooth brush (temporarily switches to Smooth)
 * Alt + LMB (on mesh) — Invert current brush (e.g., carve instead of build)
 * Ctrl + LMB (on mesh) — Mask brush (temporarily switches to MaskPen)
 * Ctrl + Alt + LMB (on mesh) — Unmask brush
 * Ctrl + LMB Tap (on canvas) — Invert mask
 * Ctrl + LMB Drag (on canvas) — Clear mask
 * Ctrl + LMB Tap (on mesh) — Blur mask
 * Ctrl + Alt + LMB Tap (on mesh) — Sharpen mask
 * Space — Quick Menu (Draw Size, Focal Shift, Z Intensity, RGB, Material)
 * S — Adjust Draw Size (drag slider)
 * Ctrl + Z — Undo
 * Ctrl + Shift + Z — Redo
Tier 2: Core Tools, Gizmo & Brush Control
Actions used constantly to switch modes, frame your sculpt, and dial in brush behavior.
 * Q — Draw Mode (sculpting)
 * W — Move Mode (Gizmo 3D / Transpose)
 * E — Scale Mode (Gizmo 3D / Transpose)
 * R — Rotate Mode (Gizmo 3D / Transpose)
 * F — Frame active SubTool (press twice to zoom slightly closer)
 * X — Toggle X Symmetry (Mirror)
 * B — Open Brush Popup Menu (followed by first letter, e.g., B C B for ClayBuildup)
 * U — Adjust Z Intensity
 * O — Adjust Focal Shift
 * [ / ] — Decrease / Increase Draw Size incrementally
 * Shift + F — Toggle PolyFrame (wireframe & PolyGroups visibility)
 * Y — Toggle between Gizmo 3D and classic Transpose Line
 * Alt + LMB (on Gizmo) — Unlock Gizmo to reposition/rotate pivot without moving mesh
 * Alt + LMB (on SubTool while in Gizmo) — Switch active SubTool directly on the canvas
Tier 3: Selection, Visibility & PolyGroups
Crucial for isolating parts of complex models, creating clean masks, and managing multi-part sculpts.
 * Ctrl + Shift + LMB — SelectRect / Clip / Trim / Knife brush (temporary switch)
 * Ctrl + Shift + LMB Tap (on mesh) — Isolate clicked PolyGroup
 * Ctrl + Shift + LMB Tap (on visible PolyGroup again) — Hide clicked PolyGroup
 * Ctrl + Shift + LMB Drag (on canvas) — Invert visibility (swap hidden and visible)
 * Ctrl + Shift + LMB Tap (on canvas) — Show all hidden polygons
 * Ctrl + W — Group Masked (turns masked area into a new PolyGroup; or whole mesh if unmasked)
 * Alt + LMB Tap (on SubTool in viewport) — Select that SubTool
 * N — Open SubTool quick-select popup list
 * ↑ / ↓ (Up/Down Arrows) — Select previous / next SubTool
 * Shift + S — Snapshot current SubTool onto the 2.5D canvas (great for silhouette/reference checks)
 * Ctrl + N — Clear 2.5D canvas (clears snapshots)
Tier 4: Geometry, Subdivisions & Workflow Helpers
Used frequently when stepping up/down detail levels, sculpting hard surfaces, or managing dynamic brushes.
 * Ctrl + D — Divide (add a Subdivision level)
 * D — Step up one Subdivision level (or toggle Dynamic Subdiv)
 * Shift + D — Step down one Subdivision level
 * Shift + Alt + D — Toggle Dynamic Subdiv smoothly
 * Ctrl + LMB Drag (on canvas with Gizmo active) — Remesh / Duplicate SubTool (hold Ctrl and drag a Gizmo arrow to duplicate)
 * Shift + G — Toggle Sculptris Pro / Quick-mesh (or \ depending on version)
 * L — Toggle LazyMouse on/off
 * Z — Toggle ZAdd (Wait: in newer versions, Z toggles Spotlight on/off; Shift + Z toggles Spotlight visibility)
 * Shift + P — Toggle Floor Grid (Perspective view floor)
 * P — Toggle Perspective / Orthographic distortion
 * H — Toggle Brush Alpha / Texture menu or hide/show ZSphere preview (A is standard for Adaptive Skin preview)
 * A — Toggle Adaptive Skin / ZSphere Preview
 * M — Open Stroke popup menu (or Mask/Material depending on context; M toggles Move/Mesh menu in some modes)
Tier 5: Interface, Palettes & View Customization
Used occasionally during setup, rendering prep, or screen-space cleanup.
 * Tab — Hide/show all floating palettes & shelves (full-screen canvas mode)
 * 0 (zero) — Zoom canvas to Antialiased Half size (sharpens edges for viewing/screenshots)
 * + / - — Zoom document canvas in / out (note: scales the 2D document pixels, not the 3D camera)
 * Ctrl + 0 — Actual document size (100% zoom)
 * Ctrl + P — Preferences / Reset View or QuickSave? Actually, 9 is QuickSave!
 * 9 — QuickSave project immediately
 * Ctrl + S — Save active ZTool (.ZTL) or Project (.ZPR)
 * Ctrl + O — Open ZProject (.ZPR)
 * Ctrl + Shift + R — Best Preview Render (BPR)
 * Shift + B — Toggle BackfaceMask? No, standard Ctrl + Alt + LMB on a UI button lets you assign/change any hotkey.
 * Ctrl + H — Hide/Show ZScript window / notes
Tier 6: Specialized & Rarely Used Shortcuts
Niche shortcuts for rigging, 2.5D illustration, ZSpheres, and legacy workflows.
 * T — Toggle Edit Mode (leave this ON when sculpting; turning it off drops your 3D model onto the 2.5D canvas)
 * G — Toggle Projection Master (legacy 2.5D detailing tool)
 * Ctrl + Shift + G — Toggle Ghost Transparency (when Transparency is enabled in the Transform palette)
 * Shift + I — Toggle Solo Mode? (No default hotkey for Solo, though many artists map it)
 * C — Pick Color directly from under the cursor
 * V — Switch Main Color and Secondary Color
 * Comma (,) — Toggle LightBox browser open/closed
 * Alt + Ctrl + LMB (on any UI button) — Assign a custom hotkey to that button
 * Shift + R — Create a new Layer / Record movie? (No—Shift + Ctrl + M is often custom; Ctrl + Shift + O opens a Tool).
Pro Tip: Checking or Remapping Any Hotkey
If you ever want to see what a button does or assign your own hotkey in ZBrush:
 * Hover over any button and hold Ctrl to see its description and current hotkey.
 * Hold Ctrl + Alt and click the button, then press the key combination you want to assign.
 * Go to Preferences > Hotkeys > Store to save your custom hotkeys permanently.
