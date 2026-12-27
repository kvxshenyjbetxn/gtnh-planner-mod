# Shared wire trunks and live flow (#45 and #48)

Both options start off and are saved on this computer. They change how the open board is drawn. Plans, the solver,
the router, the minimap and picture exports keep the original data.

## Settings → Board → Shared wire trunks

Below the player's **Zoomed-out view** threshold, three or more connections from one output or supply drawer can
share a vertical line. Zoom in for the original routes. Hover, right-click or double-click a distinct branch near
its destination. A shared span has no single owner, so it won't let a click edit an arbitrary connection.

The planner looks for a clear left-to-right path with room between neighbouring trunks. It leaves steered wires
and destinations with multiple incoming wires alone. It skips sources that use more than one output on the same box.
Each candidate is checked against the current paths, including trunks accepted earlier. It must not increase the
crossings on any other wire or the number of distinct crossing locations in the comparison. An ambiguous touch or
overlap with another connection rules out that candidate. During a drag, steering edit, Arrange glide or pending
reroute, the board uses the individual paths.

## Settings → Motion → Live wire flow

With **Animate movement** on, dashes travel from source to destination at a speed based on throughput. They stop
at zero. A shared trunk shows moving dashes only along the distinct branches. Dashes skip crossing gaps. The
renderer skips off-screen runs and keeps their lengths in the phase calculation.

With **Animate values** on, wire thickness and dash speed ease for 240 ms after a change. A new change starts
from the displayed state. Rates, bar fills and routes update immediately. With both animation settings off, direction
arrows remain stationary and widths update directly.

The [development harness](../dev-harness.md) reports the display through `wireview` and the committed routes through
`board`. Both reads should follow a rendered frame. The original per-canvas prototype switches have been removed.

`routeNanos` measures the most recent routing job on the worker. `trunkNanos` measures the extra client work to
build the overview once per changed wire list. Neither number includes drawing.

## Minecraft results

Tested in GTNH 2.9.0-beta-2 on a Ryzen 5 4600H with a 5,376 MiB heap, 1920 × 1080, GUI scale 2, Normal planner
size, VSync off and a 300 FPS limit. These are synthetic boards using real recipes. They measure the cost of following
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
| Two suppliers | 6,410 | 6,410 | 0.0% | 0 → 0 |
| Two branches | 953 | 953 | 0.0% | 0 → 0 |

The earlier prototype added two crossings on the two-supplier board. The planner now keeps its original paths.
All three steering dots survived on the steered board.

### Interaction checks

All nine branch probes hit the intended connection. Double-clicking the shared span on centre or five board
pixels away placed no steering dot. A double-click on a distinct branch added a dot and a second double-click
removed it, in both views. Moving a dot during two consecutive changes to the reactor count moved the intended
wire. All four movement and value combinations settled at the same rates and widths. Disabling movement held
the dash phase steady. With values disabled there were no intermediate widths. On a copy with no other pins,
unpinning the reactor left every wire at zero and stopped the dashes. Both new switches were visible at GUI
scale 4 with the planner at Normal and Large.

### Live rendering

With recording off, change the reactor count to 2, 7, 3 and 7, waiting 620 ms between requests. Hold the
camera and pointer still. For each condition, discard one warm-up and take the median of three trials.
Repeat the comparison with both options off and both on. Movement and value animation stay enabled.
The detail view uses individual wires throughout.

| View | Frame p95 off | Frame p95 on | Wire drawing per frame, off → on |
| --- | ---: | ---: | ---: |
| Detail · 70% · first | 25.78 ms | 20.06 ms | 0.13 → 0.26 ms |
| Overview · 21% · first | 15.50 ms | 15.71 ms | 0.07 → 0.18 ms |
| Detail · 70% · repeat | 19.03 ms | 18.85 ms | 0.06 → 0.27 ms |
| Overview · 21% · repeat | 14.23 ms | 13.67 ms | 0.05 → 0.15 ms |

Wire drawing is the median of the three per-frame averages for `wires.draw`. The repeat run added 0.21 ms in
detail and 0.10 ms in overview. Total frame times varied substantially as the client warmed up. The figures
do not establish a speedup or predict the cost on a larger board.
