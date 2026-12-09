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

## With placed machines

One gear setting in In the world joins the placement overlay (`PlanOverlay`) to holograms; it is off by default
(`world.autoHologram`), and then nothing changes.

- Hologram on built machines (`autoHologram`): once a second `PlanOverlay.onTick` looks at each placed machine whose
  controller block is built (`built`) and has no hologram, and puts a linked one there (gear's default colour and
  opacity, `Summary.of(card)`, face from the placement's facing: 0 south, 1 west, 2 north, 3 east is face 3, 4, 2, 5, so
  the panel sits before the controller's front). It never touches a block that has a hologram, custom or linked. A refusal
  by the limits is remembered per block. The placement stays. Where the block holds a hologram of the same card (while
  holograms are shown) the placement's 2D card and in-ghost label are not drawn; wires and tags are. With the Card look
  (below) that holds whether or not the setting is on, so a machine never shows two cards.
- Built override (a safeguard for when `PlanOverlay.built` guesses wrong): a placement's optional 7th int
  (`WorldLinks.built`, `setBuilt`, `withBuilt`): 0 Auto (the block there is the card's machine), 1 Built, 2 Not built.
  Index 5 (size) is padded with 0, which means as the recipe needs, so padding changes nothing; old saves read as Auto.
  It is set in the card's place menu (`RecipeCard.openPlaceMenu`, also from the overview's machine lines), only when the
  card is placed: a row "Built: Auto / Yes / No (Mixed)" that opens `ui/popup/BuiltMenu`: one placement, the three choices
  (Auto (detect), Built, Not built, the current marked); several, a list ("#1  x y z" with the state, "Auto (built)" or
  "Auto (not built)" when the chunk is loaded) and then the three for the one picked. It is an undo step, saved like the
  other world-link edits. It travels with the placement when it is turned, sized or moved (`relink`) and when the same
  spot is placed again. `built` answers it first, so it drives the ghost (hidden when built) and the auto hologram.
  With Built forced and no block at the spot (air), the auto hologram does nothing and says in chat once per placement per
  session: "Nothing built at that spot. Look at the controller and press Sneak+J to link it." The controller is then
  linked by hand: Sneak+J on the real block, pick the card. A hologram linked to the card (by the card's id or one of
  its recipes') whose block lies inside the placement's box (`Placed.box`, the structure's extent), not only on its own
  block, stops the auto hologram and replaces the plan card and its label there (`hologramOf`).

## Card look

The gear's Holograms section has Look: Panel (the default, the floating panels above, unchanged) or Card
(`PlannerSettings.hologramLook`, `holograms.look`). With Card, `HologramOverlay.onRenderWorld` draws no panels and no 3D
lines: it finds the holograms in range (`hologramDistance`, the block check), the one the crosshair is on (its block, else
the nearest block box the view ray enters, through walls) and the lines to draw, and hands them to `ui/world/HologramCards`
together with the camera's matrices; the cards are drawn with the overlay (after `PlanOverlay`'s, before the tooltip).

- Hint and crosshair: an open card with at least one icon ends in one muted line, "Aim at an icon: R recipes · U uses"
  with the player's NEI keys (`HologramNei.cardHint`, none when NEI's keys are unusable; `HoloCardView.layout`'s `hint`
  adds `HINT_H` to the height). The looked-at test holds a card by its recorded rectangles grown 12 px on every side
  (layout is untouched) and lets go 500 ms after. The cards are drawn after the vanilla crosshair, so
  `HologramOverlay.crosshair` draws it again over them (only when the vanilla one shows, and only when a card or a plan
  overlay tag was drawn), under the icon tooltip.
- What a card shows (`ui/card/HoloCardView`, pure `layout` tested by `HologramCardViewTest`, the plan card's family:
  `CardPaint` surface, hairlines, port tiles, well, `Hyb` tier chips). Compact (not looked at): the header, the name large,
  the count and a flat tier chip, a linked hologram's main output as an icon; narrower than a plan card (120 up to 320),
  names shortened with dots; under the header its inputs, an arrow and its outputs as icon-only 18 px tiles (distinct
  items and fluids, no power; a linked hologram's full resource lists, a custom one's recipes; at most four a row and
  three rows a side, the last tile "+N" past that, a side with nothing left out with its arrow, the card never wider
  than 320). Open (looked at): 320 wide. A linked hologram has its inputs on the left rail and outputs
  on the right as the clean card's tiles, rates in the player's rate unit, "+N more", the power drawn or made as a row,
  and its machine and count in the well between; a frame in the problem's colour when its card has one, dimmed with a
  "Card gone" note when gone, "Linked card" alone with no summary. A custom hologram has each recipe's name as a caption
  and its inputs, an arrow and outputs as rows of icon tiles (five a row, 16 a side). The hologram's colour tints its
  frame, hairlines and surface; its opacity scales the surface.
- How it behaves (the plan cards' numbers, `PlanOverlay`): each stands just above its anchor on the screen, 0.55 of its
  size within ten blocks and shrinking beyond, fading over the last quarter of the distance; the one looked at (crosshair
  on its block or on its card, else the nearest block the view ray enters) eases up at 12 a second, opens past half and
  pops from 0.8 to full size. When a card becomes looked at, two rectangles are recorded as offsets from its anchor's
  point on the screen (so they belong to the world and move as the camera turns): its compact card, and the open card
  up and to the right of the crosshair (centre at the crosshair plus 16 and half its size, as `PlanOverlay` puts a card
  by the crosshair; kept on the screen). The card eases from the one to the other as it opens and back as it closes,
  with a line and pin to its anchor, and the layout leaves it alone (others move round it). It stays looked at while the
  crosshair is on its block or the ray through it, in the compact rectangle or in the open one (so it can be read, its
  icons given the tooltip and R / U), and is let go 300 ms after none holds, at once if its anchor leaves the screen.
  Decisions use only last frame's or the recorded rectangles, so it cannot open and close under the crosshair. Cards keep clear of each other, of the plan overlay's cards, labels and wire tags
  (`PlanOverlay.taken`, published each frame), of the minimap, pin list, keys strip and placing title, and of their own
  block (and the looked-at one's), moving aside with a line and a pin back to the spot; the one looked at is drawn last
  and ringed. At most 48 are laid out, the nearest.
- Lines (the gear's Lines, a hologram's own switch): exactly the plan's world wires (`ui/world/WireArt`, shared with
  `PlanOverlay`), from the output side of the maker's card (the row of the resource when open) to the input side of the
  taker's; only between cards on the screen. Focus follows the looked-at hologram, or one icon or recipe of it. Each is
  in the resource's own wire colour (`ui/canvas/WireColors`, the board's wires' colour; the maker's hologram colour only
  when the resource has none), on a dark edge, thicker with the cards' scale, faint when nothing flows, edged in the
  highlight when the crosshair is on it, with arrowheads sliding to the taker at the plan wires' pace, spacing and fade
  (`WireArt.arrowSpots`, set out by the blocks between the two holograms). Several between one pair run side by side in
  lanes. Each has a tag as the plan's wires do (`WireArt.tag`, placed by `TagPlacer`, the same one `PlanOverlay` uses, clear
  of the cards, the plan overlay's taken rects, the minimap, pin list and keys strip, a leader to its spot when pushed
  off): the icon, the rate big in the player's unit, the name small, ringed in the highlight for the line under the
  crosshair. The rate is what the maker's summary says of that output (`HologramLinks.rateOf`; the summaries' full resource
  lists now keep their rates), the smaller of maker and taker when both are linked, the known one when only one is; a
  custom hologram has none, and its tag shows icon and name only. Which tags show follows the gear's wire tags (always,
  where you look: a line whose card is looked at or that is under the crosshair, off).
- An icon on an open card under the crosshair gets the same tooltip and R / U as the panels' (`HologramOverlay.hover`).

## Not doing

Yaw/pitch. Posting holograms with plans (they
belong to the world, as task locations do).
