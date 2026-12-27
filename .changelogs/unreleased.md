## New

- With Offscreen installed, press F7 to move the planner into a separate window. NEI item labels follow it. Open the planner again in Minecraft for two views with independent pan and zoom, shared edits, undo and solved rates.

- Dragging cards and groups on crowded boards skips collision checks against distant machines and drawers.
- Turn off board movement and pulsing indicators independently in Motion settings. These preferences stay on your computer.
- Turn on Shared wire trunks in Board settings to group branches when zoomed out. The planner keeps individual routes if sharing would add crossings. Hover or edit the branch near its destination.
- Turn on Live wire flow in Motion settings for moving dashes and smooth changes in wire thickness. Numbers and bars update immediately.

- Pin full Industrial Farms or a fixed crop count. A full-farm pin follows the seed bed tier.
- Choose a Forestry Alveary on bee cards. With Extra Bees, add frame housings and powered stimulators.
- Plan Alchemy Table and Alchemic Calcinator recipes with their own processing times, LP costs and reusable orbs. Wire the Calcinator's reagent separately from its ingredient.
- Add an Eye of Harmony recipe from NEI with its full material list, gas and power costs. Wired outputs and set rates stay visible. Expand the list to search the remaining outputs.

- Right-click any drawer to rename it. Clear its name to show the resource name again.

- Click Split beside Set on a branching buffer to adjust weights and retention with the mouse wheel. Hover over the buffer to see how much each branch carries.

- Pick a Molecular Assembler or an Ender IO Crafter for crafting recipes.
- Smelt in a Steam Oven, a Cinder Furnace or either Galacticraft furnace. Set the batch size or nearby cinder logs on the card.

- Bring over PlanNH plans with Paste plan or put a plannh.dat in your exports folder and use Open plan file.
- Right-click a recipe and pick Replace recipe. Use + in NEI to see what would change before you decide.
- Save a selection as a blueprint from the board menu. Insert it in any plan.
- Share can copy a GuideNH page with a diagram and a plan code.

- Zoomed-out cards can show peak or average EU/t. Pick a view with the card button beside EU/t.
- Select your machines and choose Add to a task. Pick a board and use Add missing machines to skip anything already on it.

## Better

- AUTO recalculates large buffers faster when the connected machines have a single possible set of rates.

- Thaumcraft lines keep essentia, stored vis and network vis separate. An unwired aspect drawer lets you pick which one it holds.
- Hover the Large Fluid Extractor's power settings to see the glass your hatches need.
- The top bar, Share menu, machine controls and solve warnings can use your language. Machine settings fit on smaller boards.

- Several wires between the same two machines or holograms in the world now show as one line with one tag. Look at it to see the whole list.
- Hand-made hologram cards are only as wide as what is on them. Folded up they list each recipe on its own row.

## Fixed

- If a plan import loses a buffer’s only producer, the remaining machines use a source drawer straight away.
- Multiblock pictures and holograms work on GTNH 2.9.3.
- Ctrl+Z undoes a board edit again. Ctrl+Shift+Z and Ctrl+Y redo it.
- Steam processing multiblocks show their recipe voltage limit and stop consuming steam when a recipe exceeds it.
- Imported files and pasted plans identify buffer drawers that lost branch weights or a retained share. Open Details on the import notice to read each rule.
- A damaged library slot is marked in My plans. Its original data is kept, and the other plans still open and save.
- Pasting a selection keeps both sides of buffers, rate pins, machine settings, and complete groups.
- Undoing Arrange, switching tabs, or closing the board while cards glide now keeps the correct layout and steering dots.
- Arcane Worktables now use vis instead of making it. Infusion keeps each aspect separate. Both use the costs and research on the selected NEI page.
- Shared plans keep each aspect’s wires, drawers and pinned rates separate. Older saves keep pins for a single aspect and drop pins that covered several aspects together.
- If Undo or Redo fails to restore a plan, you can retry the same step.
- The Multi Smelter uses its 128-tick, 4 EU/t smelting recipe and shows how much power its parallel smelts draw.
- Imported machines keep their exact EU/t budget through a save or export. If one craft needs more power than the budget allows, the machine uses and makes nothing.
- Pool imports keep private production lines separate. Share connects through the parent group, and Import keeps outside supply local. The import report identifies rules a Solve drawer cannot reproduce.
- The LFTR sparge tower shows the average litres of recovered gas and each rolled byproduct.
- Some fluids on holograms no longer show the wrong picture.
- A broken optional recipe provider no longer hides another provider’s plan button or wipes a card’s ports when it refreshes.
- Rate tags on wires in the world no longer pile up on each other where many wires run together.
- The Chemical Plant accounts for replacement catalysts and the empty carriers it returns at the configured pipe and coil tiers.
- A hologram card with a long name no longer stretches wide when you are not looking at it. The name gets shortened.
- The minimap follows the selected machine and the overview settles after a section folds at the same speed across frame rates.
- NEI recipe cards count fluid displays in litres across GTNH 2.9. Filled buckets stay items. Blood Magic orbs and Botania pool catalysts stay out of the rates.
- Large fluid amounts add up without overflowing. Exported plans keep the chance of each fluid output.
- Crafting grids return the containers their selected ingredients leave behind, including buckets. The return count accounts for containers already shown by NEI.
- The line from a hologram card now ends right on the middle of its block instead of in the air next to it.
- Fusion controllers use their own mark for startup limits, overclocks, and compact-reactor parallels.
