<p align="center">
  <img alt="GTNH Planner" src="src/main/resources/gtnhplannerlogo.png" width="128">
</p>

# GTNH Planner

Plan GT New Horizons factories in game. GTNH Planner is the Minecraft side of [gtnhplanner.com](https://gtnhplanner.com):
a flowchart planner that lives in NEI, builds its cards from NEI's own recipes, and balances itself.

## What it does

- **Cards from NEI.** Look an item up with R or U, then press + (or the plan button beside it) to put a recipe on
  the board. Pick the machine; GregTech tiers, amps, coils and overclocks are worked out for you.
- **A board that solves itself.** Set a rate on what you want, or pin a machine count, and every card's machine
  count and every wire's flow follow. Wires route themselves and hop where they cross.
- **Your plans, kept on your computer.** The Library's My plans and your open tabs are shared across worlds and
  servers in the same Minecraft instance. Share a plan as a plan code, a plan file, a line in game chat or a
  screenshot that carries it.
- **Fully offline.** The planner makes no network connection of its own: no accounts, no online library, no update
  check.
- **Client side only.** No server mod needed.
  
## Images
<img width="1922" height="1081" alt="image" src="https://github.com/user-attachments/assets/5273a93c-d1f2-4dbd-9137-7a8e348d163b" />

<img width="1911" height="1075" alt="image" src="https://github.com/user-attachments/assets/236653f5-76b8-44bf-b0fc-6796f145d6fd" />

<img width="565" height="309" alt="image" src="https://github.com/user-attachments/assets/d9671f45-de26-448b-b750-b00a163fe34d" />


## Compatibility

The same GTNH Planner JAR works with all nine GTNH builds from **2.9.0-beta-1 through 2.9.3**.

| GTNH build | Supported Java versions |
| --- | --- |
| 2.9.0-beta-1 and 2.9.0-beta-2 | Java 8 or Java 17–25 |
| 2.9.0-beta-3 through 2.9.3, including both release candidates | Java 8 or Java 17–26 |

## Dependencies

- Minecraft **1.7.10** with Forge
- **Not Enough Items** (GTNH's), **ModularUI2**, **GTNHLib**, **Mixin**

### Optional second window

**Only the second window requires Java 17+.** The regular in-game planner works on Java 8 without Offscreen.

GTNH's Java 17+ packs already include [LWJGL3ify](https://github.com/GTNewHorizons/lwjgl3ify). To edit a plan in a separate window while keeping Minecraft visible, you only need to add [Offscreen](https://github.com/GTNewHorizons/Offscreen/releases) to your client. Choose the version for your pack below.

| GTNH with bundled Angelica | Recommended Offscreen download |
| --- | --- |
| 2.9.0-beta-1 through 2.9.0-RC-1 | [0.0.5](https://github.com/GTNewHorizons/Offscreen/releases/tag/0.0.5) |
| 2.9.0-RC-2 | [0.0.7](https://github.com/GTNewHorizons/Offscreen/releases/tag/0.0.7) |
| 2.9.0 through 2.9.3 | [0.0.8](https://github.com/GTNewHorizons/Offscreen/releases/tag/0.0.8) |

Put the plain JAR (for example, `offscreen-0.0.5.jar`) in your instance's `mods` folder and restart Minecraft. Open the planner and press **F7** to move it into a separate window. Drag it to your other monitor. To bring it back, leave Minecraft showing the world, focus the moved planner and press **F7** again.

For two views, open the planner again in Minecraft while the moved window is open. Both views share the active plan, edits and undo history. Pan and zoom independently to keep an overview in one window and work on a single machine in the other. See [version requirements and in-game test coverage](docs/design/second-window.md#choosing-a-version).

## Building

```bash
./gradlew build compatCheck
```

See [CONTRIBUTING.md](CONTRIBUTING.md) for the branch, PR, and release workflow.

## Project origins and credits

This repository is an independently maintained fork of [Arodoid’s GTNH Planner](https://github.com/jackwrichards/gtnh-planner-mod).
GTNH Planner began as a fork of [PlanNH](https://github.com/GTNewHorizons/PlanNH), created by
[Sbancuz](https://github.com/sbancuz), with UI work by [TheYoingLad](https://github.com/TheYoingLad).
Thanks to the [original PlanNH contributors](https://github.com/GTNewHorizons/PlanNH#credits) and to
[everyone who has contributed to this fork](https://github.com/kvxshenyjbetxn/gtnh-planner-mod/graphs/contributors).

## Feedback

Bugs and development talk: the GTNH Planner thread on the GT New Horizons Discord or
[GitHub issues](https://github.com/kvxshenyjbetxn/gtnh-planner-mod/issues). Contributions go to
[`development` in the active GTNH Planner repository](https://github.com/kvxshenyjbetxn/gtnh-planner-mod/tree/development).

## License

MIT — see [LICENSE](LICENSE).
