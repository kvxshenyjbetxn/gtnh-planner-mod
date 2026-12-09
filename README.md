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


## Dependencies

- Minecraft **1.7.10** with Forge, in the GT New Horizons pack (RC2)
- **Not Enough Items** (GTNH's), **ModularUI2**, **GTNHLib**, **Mixin**

## Building

```bash
./gradlew build
```

See [CONTRIBUTING.md](CONTRIBUTING.md) for the branch, PR, and release workflow.

## Credits

- **PlanNH** was created by [Sbancuz](https://github.com/sbancuz), with UI code by
  [TheYoingLad](https://github.com/TheYoingLad). [Original PlanNH project](https://github.com/sbancuz/PlanNH)
- **GTNH Planner** grew out of Arodoid’s in-game planner work on a fork of PlanNH. It was rebuilt and renamed as
  GTNH Planner. [Historical GTNH Planner repository](https://github.com/jackwrichards/gtnh-planner-mod)
- **Current development** continues in
  [`kvxshenyjbetxn/gtnh-planner-mod`](https://github.com/kvxshenyjbetxn/gtnh-planner-mod). Thanks to
  [everyone who has contributed](https://github.com/kvxshenyjbetxn/gtnh-planner-mod/graphs/contributors).

## Feedback

Bugs and development talk: the GTNH Planner thread on the GT New Horizons Discord or
[GitHub issues](https://github.com/kvxshenyjbetxn/gtnh-planner-mod/issues). Contributions go to
[`development` in the active GTNH Planner repository](https://github.com/kvxshenyjbetxn/gtnh-planner-mod/tree/development).

## License

MIT — see [LICENSE](LICENSE).
