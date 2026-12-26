# Buffer drawers

Written 2026-10-14. A buffer is a drawer in the middle of a resource network: cards making the resource feed it, cards
using it draw from it, and it shows what passes through. It can carry the same rule as any drawer (Any, At least,
Exactly, At most a rate), which then holds the flow through it. The same feature in both planners: the mod
(`Drawer.Kind.BUFFER`) and the website's one-mode board (a storage both fed and drawn from, `getStorageRoles` =
`"buffer"`). The original unweighted model is covered by the shared `buffer-drawers` case. The mod's weighted
rules and dense-buffer optimization are described separately below.

## What it is

| | Source | Product / trash | Buffer |
| --- | --- | --- | --- |
| Linked ports | inputs | outputs | outputs (makers) **and** inputs (users) |
| Where its flow goes | into the plan | out of the plan | from its makers to its users, never out |
| Its figure | what it supplies | what it takes | what passes through |
| Rule | on what it supplies | on what it takes | on what passes through |
| Overview rail | an input line | an output line | nothing of its own (the flow is internal) |

By default a buffer never takes material out of the plan or brings any in. A plan that makes more than its users take still has a
leftover, and it goes where it would go with plain wires: to the network's surplus gate, at a maker's port, shown there
as a Forced row (and offered in the spare popup). A plan short of it imports at a user's port the same way. So a buffer
with rule Any answers exactly as plain wires from each maker to each user would: the importers' conversion of a Factory
Flow buffer (every wire in joined to every wire out) and the buffer drawer are the same plan to the solver.

## Weighted branches in the mod

Click **Split** beside Set, or right-click a buffer and choose **Buffer split**. A plain buffer with one maker and
one user keeps the full rate field until a split or retention is set. A grey button means Auto. A gold button
shows a short ratio, a retained percentage or **Split** when both sides are configured or the ratio is long.
Hover over the configured drawer to see actual rates beside its wires. Middle-click the button to reset all.

The editor shows the actual rates next to the weights. Scroll over a number to change it by one, ten with Ctrl
or a hundred with Shift. Retention stays between 0% and 100%. Scrolling elsewhere moves the list, as does
scrolling over a number when **Scroll changes values** is off.
Each side starts on Auto. Set any weight on a side and the other unset branches on that side count as one part
each. Zero closes a branch. Middle-click a weight to clear it, or use Reset all to restore both sides and retention.
Each weight follows the linked node, port index and direction through edits, save, paste and blueprint insertion.

Retention applies to supply after direct wires have taken their share. Maker wires include the retained amount.
The drawer rule, throughput and taker wires count only what passes through. The reserve has its own readout,
separate from any excess an Up to plan banks. With 40/s arriving and 25% retained, 30/s can pass through.

AUTO still builds its ordinary maker-to-user pairs. `BufferSplits` sums the pairs at each port and uses the
feasible AUTO transfer as the budget. It raises rates in proportion to positive weights, fixes branches at
their limits and divides the remainder among the others. At 40/s a 3 to 1 split gives 30 and 10. Blocking the
second user gives 40 and 0. Reopening it restores 30 and 10. The solver recalculates the remaining budgets
after each split. On a chain, it allocates supply from the makers toward the users and demand from the users
back toward the makers. This lets a relay change the next buffer's budget even if another machine already feeds
it. If a split fails, the board warns that it is showing automatic rates. The shared cases in
`src/test/resources/weighted-buffers.json` run in both directions in Java.

## In the solver (`balancer/`, `src/lib/solver/plan/`)

The input carries a buffer as a drawer (`SolveInput.DrawerIn` / `DrawerIn`): kind `BUFFER`, its rule and rate, `links`
the output ports that feed it and the new `takers`, the input ports it feeds (empty for every other kind; absent in the
JSON when empty, so every older dump reads the same).

In the pair model, `ModelData.buildBuffers` turns it into wiring after the drawn edges.
The mod can simplify dense, unweighted buffers in AUTO as described below.

- one edge from every maker to every user of the same ingredient (`PortIn.resource`), appended after the drawn edges in
  drawer order, then link order, then taker order. Its id is derived from the buffer and the two ports (Java
  `UUID.nameUUIDFromBytes("buffer:<drawer>:<node>#<port>><node>#<port>")`, TS the same string), so the island merge,
  which matches edges by id, finds it;
- those ports become connected ports like any wired port: they join one network (one import gate and one surplus gate,
  `buildGates`), count in `portSteps` as wired ports do, and pass the conservation check;
- the drawer's row (`DrawerRow`) gets the new term family `flowEdges`: the edges it made. Its total is the sum of their
  flows (`SolveContext.drawerTotal`, now given the flows), so the rule's row is `Σ flow_e  >= / = / <= rate`, scaled by
  `1/max(1, rate)` as every drawer row is. `extentMachines` and `externalPorts` stay empty: a buffer's ports' externals
  are the network's gates, not the buffer's.

Everything downstream is unchanged and simply sees more wires:

- AUTO's levels (`TradeStage`) trade at the network's gates as for wires. A buffer rule that asks for flow
  (At least or Exactly a positive rate) is an anchor (`SolveContext.anchored`), as a product's is.
- A rule that cannot be kept goes through the drawer relaxation like any drawer's (`DRAWER_UNMET`, shortfall, limits).
  A buffer with no makers or no users has no edges and no terms: a rule asking for flow is reported
  (`DRAWER_NOT_CONNECTED`) and left out, as for a drawer linked to nothing.
- Islands (`Islands.of`) join a buffer's makers and users.
- Least flow counts the buffer's edges as internal flow, as wires.
- The answer: `edgeFlowsPerSecond` lists drawn edges only (the buffer's are the solver's own). `DrawerReadout.rates`
  has the buffer's throughput, and the new `DrawerReadout.ports` has, per buffer, each linked port with what it puts in
  or takes out (`External(port, rate)`, makers first, then users), which the website needs for each wire's label.
  Every golden gains `"ports": {}` in its drawer read-out; no number moved.

## Saves and plans

- Mod: `Drawer` gains `takers` (a list of links, Gson field, empty for every other kind) and the kind `BUFFER`. An older
  build reading a buffer finds an unknown kind, reads it as a product (`sanitize`) and drops the takers.
- Website: nothing new in the schema. A buffer is a `FactoryStorage` with wires in and out (as it always was); its rule
  is the storage's `targetMode` and `targetPerSecond` (positive), which the old boards ignored on a buffer.
  The mod reads and writes `bufferMode: "ratio"`, `ratioInputWeight` on maker wires, `ratioWeight` on user wires
  and `ratioExportPercent` on the storage. Unsupported or unresolved splits appear in import Details.
- Between them (`importer/FfConverter`, `library/PlanExport`; website plan JSON): a buffer storage imports as a buffer
  drawer, its feeder wires as links and its taker wires as takers, its rule from `targetMode`/`targetPerSecond`; a buffer
  drawer posts as a storage with a wire from each maker's port and a wire to each user's port. Wires between two
  drawers are still dropped.

## On the board

The same in both:

- **Making one.** Drop a card's input port on a product drawer of its resource (or an output port on a source drawer):
  the drawer becomes a buffer, wired on both sides. Dropping more ports on it adds makers or users; dropping a linked
  port again takes it off. A buffer left with no users is a product again, with no makers a source again; the rule stays.
  On the website the same is wiring a card's input from the product drawer's handle (the role is read off the wires).
- **Look.** The drawer body as the others in the buffer's own colour, teal (`0xFF2E9C8F`, website `--cd-buffer`), with
  a wire socket on both sides (makers dock on its left, users on its right), its figure the throughput with no sign, and
  the rule key and rate box of a product. Its body tip: "Buffer: its makers put in what its users take out." The rule
  tip: "The plan passes at least / exactly / no more than the rate through it."
- **Forced rows.** A port linked to a buffer is a wired port: the plan's leftover there shows as its Forced row, as on a
  plain wire (a buffer is not an end of the plan, so it never takes it).
- **Overview.** A buffer adds no input or output line; its resource is internal.
- **Sounds.** As any drawer: linking clacks, bubbles or sparks by what it carries.
- **Menu in the mod.** The rule menu (Any, At least, Exactly, At most), Buffer split, Rename and Delete.
  Every drawer can be renamed by right-clicking it. Clearing the text restores the resource's display name.

## Dense buffers in AUTO (#43)

A 20×20 buffer has 20 maker ports and 20 user ports. Setting a machine count of 20 on each of two
connected cards still gives a 1×1 buffer. The pair model builds 400 possible routes for 20×20. The per-port
model needs 40 flows and a conservation constraint for each matching resource. Only maker flows count
toward throughput, internal flow and the least-flow objective.

AUTO considers a connected part of a plan when it has at least 64 candidate pairs and at least twice as
many pairs as ports across its buffers. It skips shared pools, stored choices, spares and Up to plans.
Any configured weights or retention keep that connected part on pairs so split rules always see every route.
Every connected port must have one route in the compact model. Fixed counts and conservation must
determine every machine rate, so the hidden pairing cannot change which machines run. A failed check,
external trade, unsatisfied target or unsafe rounding scale sends the solve back to pairs. The scale
check runs again when merging independent parts of the plan, including cached results.

Run `./gradlew test -Pbench=buffers -Pruns=11 --tests '*BufferFlowBench*' --tests '*BufferParityTest*' --tests '*BufferFastPathTest*'`.
The benchmark alternates order after two warm-ups. Build and solve timings force each model for one LP.
Full AUTO compares forced pairs against the production selection, including construction and readout.

### Full AUTO median in milliseconds

Each port on the synthetic buffer is pinned to one unit/s. These are medians over eleven runs in one JVM
on Windows 11, Java 25.0.5.1. Both paths use pairs below 8×8 in these cases. There is no consistent
speedup at those sizes. The benchmark checks which model AUTO selects separately from the timings.

| Ports | Pairs | Production |
| --- | ---: | ---: |
| 1×1 | 0.995 | 0.913 |
| 2×2 | 1.212 | 1.180 |
| 4×4 | 1.116 | 1.199 |
| 8×8 | 2.088 | 1.477 |
| 12×12 | 3.330 | 1.610 |
| 20×20 | 7.624 | 1.520 |
| 100×100 | 225.571 | 5.357 |

### Why the fallback matters

Production selection matched forced pairs on all 107 solver cases. Forcing per-port flows everywhere
exposes four differences in the tie-break. The following comparison deliberately bypasses the guards.

`BufferParityTest` compared 33 solver cases and 74 Up to cases. Island membership is determined from the same
input before either model is built. The test compares the merged answers and reconstructs AUTO's ordered
buy and sell levels per island from the visible trades. Level costs, least-flow cost, drawer targets,
shortfalls and banked spill agreed throughout. The full visible answers agreed in 103 cases within the
corpus tolerance of `1e-6 × max(1, |a|, |b|)`. Four cases had different allocations.

* `buffer-drawers` and its Up to variant still send 12 dust/s through A. The washers supply 1 and 11 dust/s
  under pairs, 12 and 0 under legs. Ore demand rises from 6.5 to 12/s because the second washer makes two
  dust per ore. Unwired ingredients appear as terminal inputs outside AUTO's gated trade objectives.
* `idle noise` with and without a lone card still sends 44.5714 benzene/s. The gas turbine gets it all under
  pairs and the chemical reactor gets it all under legs. Turbine output falls from about 14,219 EU/s to zero.
  The reactor consumes propene and phosphoric acid cells and outputs empty cells and isopropylbenzene.

The final tie-break assigns deterministic weights by flow index. Two half-weighted legs preserve the scale
of that tie-break but cannot in general reproduce independent weights for every pair. A 3×1 control confirms
the change with no trade and one unit/s of internal flow. Pairs run the third maker and legs run the second.
The tests pin the four observed splits, check the affected machines' counts and terminal rates against their
recipes, and compare the remaining readouts. No goldens were rewritten.
