# Holograms on real blocks

The owner's idea (2026-12-05): bring the standalone Factory Holograms mod (`E:\dev\game\minecraft\FactoryHolograms`,
mod id `factoryholograms`, client only) into the planner, so a machine already built in the world can carry a small
panel saying what it does, taken from a card of a plan, or written by hand as in Factory Holograms. The planner's
placed cards (`Node.worldLinks`, `PlanOverlay`) mark where a machine is to be built, on an empty spot with its ghost;
a hologram sits on a real block that is already there and draws no ghost.

Decided with the owner:
- It lives in the planner; Factory Holograms stays its own mod and is not read at run time, only imported once.
- The hologram is small unless looked at (below). The compact view: the name and what goes in and out, as icons.
- The key is not Factory Holograms' Shift+H: **sneak + J** (a Controls binding, `PlannerKeys`).
- A hologram can be the player's own (title and recipes of item icons, as in Factory Holograms) when no plan has
  the machine.
- The gear has a key that imports Factory Holograms' saved labels for the world being played, so that mod can go.

## Model (`hologram/`, pure where it can be)

`Hologram`: one per block.
- `dim, x, y, z` and the block's registry name and meta when it was made. A hologram whose block's name no longer
  matches is not drawn (Factory Holograms' rule; meta changes are ignored). Never deleted for it.
- `offsetX/Y/Z` (floats, ±32; 0 by default) and `face` (2 north, 3 south, 4 west, 5 east, -1 none; NBT `Face` byte,
  written only when set). The panel's centre is `HologramPlacement.anchor`: the block's middle in x and z, 1.85 blocks
  above its floor, plus the face's front point (one block out from the face, 0.5 lower; none for -1) plus the offsets,
  all on world axes (a port of Factory Holograms' `HologramPlacement.center*`, whose stored Z carries an extra +1, and
  whose editor shows offsets from the front point). The panel is centred on that point, as Factory Holograms'. Always
  faces the camera (its yaw/pitch are not kept). New holograms take the face from the crosshair's side (the viewer's,
  for top and bottom) like Factory Holograms, so offsets 0 sit in front of it; older saves have no face and keep
  their place.
- Either a **link** to a card, `Tasks.Link {plan, node}` (`Graph.planId()`, `PlanIds`), or **custom** content: a title
  (≤64 chars) and up to 8 recipes, each a name (≤32) and up to 16 input and 16 output icon stacks (size 1, NBT kept).
- For a link, a cached **summary** of the card, so it shows whichever plan is open: card name, machine stack, tier,
  main output stack (the card's first output port with a flow, else its first output), count text ("4×", or
  "2/4" as `CardFace.Count` reads), up to 3 inputs and 3 outputs (stack and per-second rate) plus how many more,
  EU/t (and made EU/t), and the status tone (`CardFace.edge(foot)`, 0 = fine). The summary is refreshed whenever a
  `PlanSnapshot` of that plan is published (`PlanSnapshot` is made on every board draw: refresh only when the plan's
  snapshot changes, never per frame) and saved with the hologram. A link whose plan or card is gone shows its last
  summary dimmed, with "card gone" under it.

`HologramStore`: every hologram of the world, in `holograms.dat` beside `plans.dat` (`PlanAPI`'s folder; a public
getter like `getCloudImportMarker`). Compressed NBT, root `{Format: 1, Holograms: [...]}`; written atomically
(temp file, then move) with the previous file kept as `holograms.dat.bak`. Loaded when the world's plans load, saved
on every change. Lookup by block (`dim,x,y,z` key) and by dimension for drawing. Limits as Factory Holograms': 4096 a
world, 64 a chunk.

## In the world (`ui/world/HologramOverlay`)

Drawn in `RenderWorldLastEvent` as real panels in the world (Factory Holograms' `HologramRenderer`: depth-tested
with depth writes off, so walls hide them; 0.0125 blocks a panel pixel; billboarded), in the clean card's colours
(`Hyb`), not Factory Holograms' cyan.
- **Out of range** (beyond the gear's Hologram distance, 12 by default, 4 to 64): nothing. The last quarter fades.
- **Near, not looked at**: the compact view (`HologramLayout.Mode.COMPACT`), as wide as its widest row. Row 1: count,
  tier chip (`Hyb.tierTag` look), the name or title (cut by whole words with ".." only past about 180 panel px, count
  and chip included). Linked: a status dot ends row 1 (the tone, or green when fine), and row 2 is the summary's
  inputs -> outputs as 16 px icons (up to 3 each, "+N" for more), no rates or EU/t. Custom: one band per recipe,
  its input icons, "->", its output icons (grids, below), no recipe names, a hairline between recipes; empty recipes skipped; no
  title, only the rows; no icons, only the title row. Every icon drawn has a line endpoint (`Panel.ports`).
- **Looked at** (the crosshair on the block, or on the panel: Factory Holograms' `HologramPick`): it opens up.
  Linked: the card name and tier on the first row; inputs → outputs as icons with rates under them (in the player's
  rate unit, `Fmt`), "+2" for the rest; EU/t on the last row. Custom: the title and every recipe as Factory Holograms
  draws them (inputs → outputs, a hairline between recipes, the recipe's name if any). Item tooltips on the icon under
  the crosshair, as in Factory Holograms.
- Shown while the gear's Holograms setting is on; a Controls binding (unbound) toggles it.

**Icon grids** (Factory Holograms' layout, custom holograms in both views): each side of a recipe wraps four icons a
row (up to 16 a side, so four rows); a short last row is centred under the rest, a side is centred in its column (the
widest input and output side over all recipes), the "->" sits between the columns centred down the rows, the sides
top-aligned. At most 4 icons + arrow + 4 icons wide. `Panel.ports` follow the wrapped positions and carry their recipe;
`Panel.bands` give each recipe's rows for the focus. Linked panels show at most 3 a side, one row.

## Making and editing

**Sneak + J** on a block within 6 blocks (not air):
- **No hologram there**: the planner opens on the open plan in **pick mode** (as `LinkTarget`'s placing: a banner,
  "Pick a card for this block", with a **Custom hologram** key and Esc to cancel; plan tabs still switch). A card
  click makes a linked hologram on that block and closes the planner. Custom hologram opens the editor. With no
  plan at all, the editor opens at once.
- **Any hologram there**: the editor. A linked one shows its card read only (tier and recipe follow the card) with
  **Edit card in plan** (the board on that card), **Pick another card** (pick mode, the banner adding **Remove
  hologram**) and **Make custom** (the card's name, tier, count and items copied into custom content on Apply).
  A custom one also has a **Tier** key (left click next, right click back; none, ULV to MAX), **Machines** (a count,
  0 for none) and **Lines** on/off (`Hologram.showLinks`).

**The editor** (`hologram/HologramEditor`) is Factory Holograms' `HologramGui` ported: title, recipe name, recipe
prev/next/add/remove, 16 input and 16 output ghost slots filled from the inventory or NEI (right click clears), the
X/Y/Z offsets (0.25 a step, 1 with Shift, reset), Apply, Delete, Esc cancels. Factory Holograms' yaw/pitch, preview
mode and auto-rotate are left out (always billboarded). It also offers **Link to a card** (goes to pick mode).

## Import from Factory Holograms

The gear's new **Holograms** section: Holograms (on/off), Hologram distance (8, 12, 16, 24, 32, 64), and
**Import from Factory Holograms** (a button row, as Controls' Open). The import reads, never writes:

- Folder: `<mcDataDir>/factoryholograms/{singleplayer|servers}/<key>/`, key = SHA-256 (64 lowercase hex) of the
  UTF-8 string `"singleplayer\u0000" + trim(IntegratedServer.getFolderName())`, or for a server
  `"server\u0000" + normalised(trim(ServerData.serverIP))`: lowercased (Locale.ROOT); `[v6]` or `[v6]:25565` gives
  what is in the brackets; otherwise one ":" ending ":25565" drops those 6 characters; a bare IPv6 is kept.
- Every `DIM<n>.dat` there (n the dimension id, `DIM-1` the Nether); `DIM<n>.dat.bak` only when the main file is
  missing or does not decode. Raw NBT (`CompressedStreamTools.write`), or gzip when it starts `1f 8b`; ≤16 MiB.
  Root `{Format: 1, Labels: [...]}` (also `{data: {Labels: ...}}`).
- A label: `x,y,z` ints, `Block` string, `Meta` int, `Title` string, `LabelFormat` int (3; below 2 is legacy),
  `Recipes` int, `OffsetX/Y/Z` floats, `Icons` list (vanilla `ItemStack.writeToNBT` plus `RegistryName` string and
  `Slot` byte; slot = recipe×32 + local, local 0–15 inputs, 16–31 outputs; prefer `RegistryName` + `Damage` + `tag`),
  `RecipeNames` list of strings (may be absent). `PlacementFace` int (2-5, default 3; absent in an older non-legacy label: the face whose untouched front preset,
  Y 0, the offsets match, else 3). Placed at block anchor + (X, Y, Z + 1) world; our offsets are those minus the face's
  front point. Legacy labels: OffsetZ had 1.0 subtracted (add it back); slots 0–2
  inputs, 3–5 outputs (16 + slot − 3), the rest dropped. Labels with no title and no icons are skipped.
- Each label becomes a custom hologram on its block with its offsets. One key, Import: a custom hologram already on
  such a block is replaced (keeping its colour, opacity, tier, count and lines setting), so importing again refreshes
  them; a linked one stays (skipped). Items this pack lacks are dropped from the icons. Says "Imported 12 holograms
  (3 skipped)" or "No Factory Holograms labels for this world", as a notice on the board.
- The store reads the file of the world folder NEI names; NEI names it a moment after joining, so a store read before
  that reads again once the folder changes, and saves go to the file it read.

## NEI and lines

R and U (NEI's own recipe and usage keys) on an icon under the crosshair open its recipes or uses
(`ui/world/HologramNei`); its tooltip says so.

Lines (`hologram/HologramLinks`, pure; `ui/world/HologramLinkPaint`) follow Factory Holograms' links exactly:
- Pairs: an output of one hologram and an input of another (same item and damage, 32767 either side a wildcard, NBT
  ignored; fluids by name) within 48 blocks of each other, 1024 at most. One line per icon pair (no bundling), worked
  out for every hologram of the dimension, wherever the player is, and again only when the store or the dimension
  changes. A linked hologram matches on every resource of its card (`Summary.allInputs/allOutputs`).
- Shown when both blocks are there (loaded, same block) and either hologram is within the gear's Hologram distance
  plus 16 blocks, even when the far one's panel is not drawn (then its line meets where its compact panel would put the
  icon: icon centre to icon centre, a panel edge where an icon is not drawn). No fade with distance; a line out of a
  hologram takes its colour.
- Focus follows what the crosshair is on: an icon (that icon's lines), else a recipe's rows (that recipe's), else the
  block or the panel's title (all the hologram's), kept 10 s after looking away with the last 1 s fading; looking away
  drops the icon, keeps the recipe (`HologramLinks.selects`).
The gear's Lines: Off, Focus or All, default Focus; Lines through walls (a faint pass, on by default); a Controls key
(unbound) cycles them. A hologram's own Lines toggle takes it out.

## Colour

`Hologram.color` (0xRRGGBB, -1 = the standard look) and `Hologram.opacity` (10 to 100 percent), saved as `Color` (int,
only when set) and `Opacity` (byte, only when not 100), so old saves read as standard. `HologramColors` (pure) holds
the sixteen dye colours, hex reading and the shades: the background is a dark shade of the colour, the frame the colour
(lightened when it is too dark to show), a link out of a coloured hologram takes its frame colour. Opacity scales only
the background's and frame's alpha; text, icons, chips and lines stay solid. The editor has a Colour key (a palette over
the editor: 16 swatches, Standard, a hex box; Esc closes only the palette) and an Opacity row (steps of 10, Shift 1).
The gear's Holograms section sets the colour and opacity new holograms start with (`Hologram.withDefaults`, used by
the card pick, the dev add and the Factory Holograms import, whose labels carry no colour).

## Not doing

Yaw/pitch. Posting holograms with plans (they
belong to the world, as task locations do).
