# Editing on a second monitor

Install [Offscreen](https://github.com/GTNewHorizons/Offscreen/releases) on the client. GTNH's Java 17+ packs already include LWJGL3ify. You can rebind Offscreen’s F7 shortcut in Controls.

* **F7 moves the current screen.** Open the planner and press F7 to put it in a separate window. To bring it back, leave Minecraft showing the world, focus the moved board and press F7 again. The board keeps its zoom and pan through the move. Pressing F7 on an NEI recipe can move just that page.
* **For two views, reopen the planner in Minecraft.** Leave the moved board open and use the usual planner key or NEI button in the main window.

Drag the window to your other monitor. Use the window’s **X** to close it. **Esc** dismisses menus or a recipe first. The NEI planner logo returns from a recipe to the board. On a detached board it closes that view. All views show the same active tab and share edits and undo. Each view has its own pan, zoom, selection and popups. The main board saves its camera with the plan.

Use the main Minecraft window for the guided tour, taking world screenshots for tasks and opening the quest book. Bring the moved planner back or close it before starting the tour.

## Choosing a version

Use the [pack manifests](../../tools/dev/compat/manifests) to check Angelica before changing Offscreen. These are candidate combinations for an otherwise unchanged pack.

| GTNH | Bundled Angelica | Offscreen |
| --- | --- | --- |
| 2.9.0-beta-1, beta-2, beta-3 | 2.1.32, 2.1.50, 2.2.10 | [0.0.5](https://github.com/GTNewHorizons/Offscreen/releases/tag/0.0.5) |
| 2.9.0-RC-1 | 2.2.19 | 0.0.5 |
| 2.9.0-RC-2 | 2.2.28 | [0.0.7](https://github.com/GTNewHorizons/Offscreen/releases/tag/0.0.7) |
| 2.9.0 through 2.9.3 | 2.2.43 through 2.2.53 | [0.0.8](https://github.com/GTNewHorizons/Offscreen/releases/tag/0.0.8) |

Offscreen 0.0.7 needs Angelica 2.2.27 or later when installed together. For 0.0.8 the minimum is 2.2.29. Offscreen 0.0.4 lacks scoped callbacks and focus reporting. No published 0.0.6 jar was available for testing. If Offscreen is absent or lacks the required API, the planner skips its window integration. The regular compatibility matrix covers the planner without Offscreen. It cannot exercise native windows or detect a failed mixin in an optional mod.

## In-game coverage

The F7 integration was tested on GTNH 2.9.0-beta-2 with Offscreen 0.0.5 and Chromatic Tooltips 1.0.29. Checks included moving a 577-card plan out and back, editing and undoing with two views open, navigating a recipe, switching focus between different NEI items, and disconnecting with detached windows open.

The original second-window integration ran in isolated Minecraft clients on beta-2 with Offscreen 0.0.5 and on 2.9.3 with 0.0.7 and 0.0.8. All three opened an editable board, displayed NEI items and recipes, and retained the shared plan across repeated closes and reopens. The other rows above are recommendations based on pack dependencies and API checks. In particular, the 0.0.7 game test used 2.9.3, so RC-2 still needs a live check.

## Implementation and regression checks

* `SecondWindow` resolves the optional API only when Forge reports Offscreen. Offscreen handles the key and window lifetime. At the end of each client tick the planner tracks which window holds each board. Disconnect clears these references before unloading the workspace.
* `BoardWorkspace` owns one solver for the attached views. A solve version identifies an immutable snapshot. Repeated requests for it reuse the same work. Only one wheel burst or drag preview can own the next undo entry. Saving or switching plans rolls back unfinished card moves, resizes and leftover splits.
* Offscreen sets the current GUI, mouse, display and NEI context during callbacks. Identify the originating board through that GUI or the recipe page's first GUI. The dev harness uses `Window.runInScope` to enter that context from the main client tick. The detached board and its recipe pages draw NEI items directly because the main window's cached grid can appear blank there. The player's cache setting stays unchanged. Chromatic Tooltips normally draws at the end of the main screen. The planner draws its queued label before Offscreen leaves the moved window’s framebuffer.
* Run the [dev harness](../dev-harness.md) in a disposable world. Press F7 on the board, reopen the planner in Minecraft and compare `/second` and `/board` by card ID after the solver finishes. Vary the cameras, add a recipe via NEI, drag a connection, edit a count and check that a single Ctrl+Z undoes exactly that edit. Repeat with each window as the origin.
* Switch focus while dragging, switch tabs under a menu, close each window first, and disconnect while the second window is open. Reopen the world and check the saved layout. Check ordinary startup without Offscreen separately.
