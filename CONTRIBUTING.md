# Contributing to GTNH Planner

## Feature and fix branches

`development` is the integration branch. `main` is the release branch.

1. Start each feature or fix from the latest `development`. Use a short-lived branch such as
   `feature/plan-filters`, `fix/diesel-flow`, or `codex/short-description`.
2. Run `./gradlew spotlessApply build` (or `.\gradlew.bat spotlessApply build` on Windows). Add an entry to
   `.changelogs/unreleased.md` for changes players will notice.
3. Push your branch to a remote you can write to and open a pull request against `development` in the
   [active repository](https://github.com/kvxshenyjbetxn/gtnh-planner-mod). Describe what changed and how you tested it.
4. Merge after review and CI pass. Squash a feature PR when one commit tells its story more clearly.

## GTNH 2.9 compatibility

Keep one JAR for all supported 2.9 builds. For a new build, copy its [official release manifest](https://github.com/GTNewHorizons/DreamAssemblerXXL/tree/master/releases/manifests)
into `tools/dev/compat/manifests/`, point `dependencies.gradle` at it and update the supported range in the README.
Keep earlier manifests in place. Check the release's Java range and GTNHExtLib's JVM Downgrader dependency against
`tools/dev/compat/runtime.gradle`. If a new Java version is supported, add it to the workflow too.

Pull requests and pushes to `development` and `main` run three independent checks alongside the regular build.

| Gradle task | What it checks |
| --- | --- |
| `compatCheck` | Direct class, method, field and mixin references against each pack's mod versions. Document intentional fallbacks in `tools/dev/compat/guarded.txt`. |
| `javaCompatCheck` | Loads the packaged planner classes on each JVM, resolves their declared signatures and checks direct JDK calls in the selected bytecode. |
| `runtimeSmokeCheck` | Exercises power card settings, task ordering, a bundled integer solve and GregTech's update controls after a failed preview. |

Run all three locally with `./gradlew --continue compatCheck javaCompatCheck runtimeSmokeCheck`. For a single Java
version, run e.g. `./gradlew javaCompatCheck8 runtimeSmokeCheck8`. The last two tasks use `JAVA_HOME_<major>_X64`
when set and fall back to Gradle toolchains. Both cover Java 8 and 17–25 on every pack, plus 26 from beta 3 onward.
Each JVM gets a fresh class loader per pack. These are headless checks. Test changed features in game too, especially
mixins, reflective calls and APIs whose behavior changed without a signature change.

## Releases

For player-facing notes, copy the [release notes template](.changelogs/template.md) to `.changelogs/<tag>.md`.

### Preview from development

1. Pick a commit with a successful **Build and test** run on `development`. To write your own preview notes,
   include `.changelogs/<tag>.md` in that commit. Otherwise GitHub generates the notes.
2. Push a new annotated version tag ending in `-snapshot`, such as `0.2.0-beta.6.preview.2-snapshot`, on that
   commit. GitHub publishes the JARs as a **Pre-release**. Use a fresh tag for each preview.

### Regular release from main

1. Start a release branch from the `development` commit you want to ship. On that branch, move the current entries
   from `.changelogs/unreleased.md` into `.changelogs/<tag>.md` and reset the unreleased notes for the next version.
2. Run the build and `./gradlew compatCheck`, and smoke-test the JAR in the full pack.
3. Open one PR from the release branch into `main`, including the notes. Use a merge commit so Git records which
   development commits shipped. Bring the merged notes and changelog reset back into `development`.
4. Wait for **Build and test** to pass on the resulting `main` commit. Give it a new annotated version tag
   without the `-snapshot` suffix (for example, `0.2.0-beta.6` or `0.2.0`). The tag determines the JAR version.
   Push the tag and check [the release workflow](.github/workflows/release-tags.yml). If the tag arrived before
   CI finished, re-run the failed release job after CI passes.
5. If publishing manually, build from the clean tagged checkout and attach the runtime JAR from `build/libs/`
   to a draft release for maintainer review.

For an urgent fix to a released version, start a fix branch from `main` and submit a PR there. Bring the fix
back into `development` through a PR so it is included in the next release.
