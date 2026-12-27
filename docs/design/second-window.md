# Editing on a second monitor

Install [Offscreen](https://github.com/GTNewHorizons/Offscreen/releases) in the client with LWJGL3ify. In a world press **F10** or turn on **Settings → Board → Second window**. You can rebind F10 in Controls. Offscreen's own F7 shortcut moves an existing screen. Use F10 to keep two editable views. Drag the new window to the other monitor. Use F10 again or the title bar to close it. Each world starts with the second window closed. In the detached window the NEI planner logo returns from a recipe to the board. On the board it closes that window.

Both boards show the active tab. A tab change, edit or undo in either window affects both. Pan, zoom, selection and popups belong to each view. The main camera remains the saved view. The detached camera starts at that view when the window opens.

Use the main Minecraft window for the guided tour, taking world screenshots for tasks and opening the quest book. The tour closes the detached board while it uses its practice plan.

## Choosing a version

Use the [pack manifests](../../tools/dev/compat/manifests) to check Angelica before changing Offscreen. These are candidate combinations for an otherwise unchanged pack.

| GTNH | Bundled Angelica | Offscreen |
| --- | --- | --- |
| 2.9.0-beta-1, beta-2, beta-3 | 2.1.32, 2.1.50, 2.2.10 | [0.0.5](https://github.com/GTNewHorizons/Offscreen/releases/tag/0.0.5) |
| 2.9.0-RC-1 | 2.2.19 | 0.0.5 |
| 2.9.0-RC-2 | 2.2.28 | [0.0.7](https://github.com/GTNewHorizons/Offscreen/releases/tag/0.0.7) |
| 2.9.0 through 2.9.3 | 2.2.43 through 2.2.53 | [0.0.8](https://github.com/GTNewHorizons/Offscreen/releases/tag/0.0.8) |

Offscreen 0.0.7 needs Angelica 2.2.27 or later when installed together. For 0.0.8 the minimum is 2.2.29. Offscreen 0.0.4 lacks scoped callbacks and focus reporting. No published 0.0.6 jar was available for testing. If Offscreen is absent or lacks the required API, the planner skips the extra shortcut and setting. The regular compatibility matrix covers the planner without Offscreen. It cannot exercise native windows or detect a failed mixin in an optional mod.

## In-game coverage

The same planner build ran in isolated Minecraft clients on beta-2 with Offscreen 0.0.5 and on 2.9.3 with 0.0.7 and 0.0.8. All three opened an editable board, displayed NEI items and recipes, and retained the shared plan across repeated closes and reopens. The other rows above are recommendations based on pack dependencies and API checks. In particular, the 0.0.7 game test used 2.9.3, so RC-2 still needs a live check.

## Implementation and regression checks

* `SecondWindow` resolves the optional API only when Forge reports Offscreen. It queues lifecycle changes until the end of the client tick. Disconnect closes the planner window before unloading its workspace.
* `BoardWorkspace` owns one solver for the attached views. A solve version identifies an immutable snapshot. Repeated requests for it reuse the same work. Only one wheel burst or drag preview can own the next undo entry. Saving or switching plans rolls back unfinished card moves, resizes and leftover splits.
* Offscreen sets the current GUI, mouse, display and NEI context during callbacks. Identify the originating board through that GUI or the recipe page's first GUI. The dev harness uses `Window.runInScope` to enter that context from the main client tick. The detached board and its recipe pages draw NEI items directly because the main window's cached grid can appear blank there. The player's cache setting stays unchanged.
* Run the [dev harness](../dev-harness.md) in a disposable world. Compare `/second` and `/board` by card ID after the solver finishes. Vary the cameras, add a recipe via NEI, drag a connection, edit a count and check that a single Ctrl+Z undoes exactly that edit. Repeat with each window as the origin.
* Switch focus while dragging, switch tabs under a menu, close each window first, and disconnect while the second window is open. Reopen the world and check the saved layout. Check ordinary startup without Offscreen separately.
