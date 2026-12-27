# Wire experiments (#45 and #48)

These are per-canvas development experiments. They do not write to plans, change the solver, or replace the routes
used for exports or the minimap. A new canvas starts with the usual static rendering.

## Repeating the comparison

With the [development harness](../dev-harness.md) running, open the same plan for each run. Use the player's normal
settings for movement and values. For the overview, zoom below the player's Zoomed-out view threshold.

```sh
tools/dev/mc.sh call 'wireview?trunks=0&flow=static'
tools/dev/mc.sh call 'wireview?trunks=1&flow=static'
tools/dev/mc.sh call 'wireview?trunks=0&flow=dashes'
tools/dev/mc.sh call 'wireview?trunks=0&flow=full'
tools/dev/mc.sh call 'wireview?trunks=1&flow=full'
```

After changing a setting, let the client draw before querying `wireview` for the displayed paths. Compare them to
`board` for the underlying paths. `routeNanos` measures the most recent routing job on the worker. `trunkNanos`
measures the extra client work to build the overview once per changed wire list. Neither number includes drawing.

## What the experiments do

* **Trunks** group three or more wires from a single output or supply drawer. The prototype looks for a clear
  left-to-right aisle and spaces vertical spines at least 20 board pixels apart. It keeps the individual routes
  for steered wires, obstructed runs, multiple outputs sharing a box, and destinations with several incoming wires.
  A point shared by multiple branches has no editable owner. Pick a distinct branch to inspect it or add a dot.
* **Dashes** move from source to destination on active wires. Phase advances with elapsed time and a bounded
  logarithmic speed based on the flow per second. Dashes skip crossing gaps and run only along distinct branches
  on shared routes. When movement is off, the normal direction arrows remain.
* **Full** also eases wire widths, throughput, visible recipe port rates and Up to bar fills over 240 ms with
  Animate values enabled. The solver, limits and reason labels stay authoritative. With Animate movement enabled,
  bends can move between routes with fixed endpoints. Dragged docks, steered wires, transitions to and from
  trunks and the existing Arrange glide take precedence. A new target starts from the displayed state. Zero
  throughput stops the dashes immediately.

## Minecraft results

Tested in GTNH 2.9.0-beta-2 on a Ryzen 5 4600H with a 5,376 MiB heap, 1920 × 1080, GUI scale 2, Normal planner
size, VSync off and uncapped FPS. These are synthetic boards using real recipes. They measure the cost of following
a small distribution network, not FPS on a whole late-game factory.

One Basic Chemical Reactor at (40, 920) supplies phosphoric acid to nine Basic Canning Machines at x = 820,
y = 40 + 220i for i from 0 through 8. Set the reactor to Exactly 7, the middle canner to Up to 2 and the others to
Up to 1. The wide variant adds 820 pixels before the last four rows and moves the canners to x = 1560.
The other cases use a second reactor at (40, 40) feeding the bottom canner through three steering dots, two reactors
feeding the top canner, or just two canners.

### Overview geometry

These lengths are the union of straight centre lines in board pixels. Merge overlapping collinear intervals before
measuring Euclidean length. Count unique intersections strictly inside two merged lines, excluding T junctions.
Do not count decorative hops or line thickness. Normal zoom (70%) kept all five layouts identical with trunks
enabled or disabled. Overview used 21% except for the wide (14.6%) and sparse (33%) fixtures.

| Layout | Separate | Shared | Less line | Crossings |
| --- | ---: | ---: | ---: | ---: |
| Nine branches | 5,925 | 4,060 | 31.5% | 0 → 0 |
| Two clusters | 13,800 | 8,580 | 37.8% | 0 → 0 |
| Steered crossing | 6,944 | 5,505 | 20.7% | 8 → 7 |
| Two suppliers | 6,410 | 5,005 | 21.9% | 0 → 2 |
| Two branches | 953 | 953 | 0.0% | 0 → 0 |

Moving the source 60 px to the right then undoing gave median worker times of 4.21 ms at normal zoom,
4.34 ms at overview and 3.40 ms with the overview prototype (five identical drops per condition). The worker
runs the same router in all three cases. Building the shared paths added a median 0.052 ms on the client.
Do not infer a routing speedup from the differences between worker samples.

### Live rendering

Median of three p95 frame times per setting after a warm-up, rotating the order each round. Each trial changes
the reactor count to 2, 7, 3 and 7 with 620 ms between requests. Recording was off during timing.
The viewport and pointer were fixed for each zoom. The normal camera shows the middle branches.

| View | Static | Dashes | Dashes + transitions |
| --- | ---: | ---: | ---: |
| Normal · 70% | 20.31 ms | 21.86 ms | 21.98 ms |
| Overview · 21% | 14.28 ms | 14.89 ms | 14.92 ms |
| Overview · shared | 13.98 ms | 14.04 ms | 14.18 ms |

All nine branch probes hit the expected wire in each of six overview combinations. The shared source span
rejected ambiguous double-clicks both on centre and five board pixels away. Right-click menus and adding and
removing a steering dot worked in detail and on an overview branch. The three points on the crossing wire
survived grouping. Changing the pin twice and moving a dot retargeted the same wire. All four motion
combinations settled at the same rates and widths. With movement off, phase stayed constant. With values off,
the new rates appeared directly. Unpinning the source on an otherwise unpinned copy stopped all nine wires.
Very small positive solver rates can still show motion.

### Recommendation

* **Trunks** stay experimental. They reduce clutter for one source, but add crossings in the two-supplier case.
  The common line cannot identify one editable wire, and a single width can misrepresent the total.
* **Moving dashes** are the best candidate for a future opt-in. They show direction on active branches at a small
  measured frame cost. Keep the existing arrows as the steady view.
* **Width and speed easing** are useful with live flow, especially after an interrupted solve. Keep them paired
  with that experiment. **Rate text and bar fills** should remain immediate by default. Intermediate numbers
  can disagree briefly with the solved counts and reason labels.
* **Route interpolation** stays off. It only helps on a bend change with fixed endpoints. In-between segments
  are not checked for obstacle clearance. Keep direct updates during edits and the existing Arrange behaviour.
