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

Choose a fresh version before preparing the release PR. **Every snapshot and regular release needs both files
on the commit you tag.** Write them together and review them with the changes they describe.

- Copy the [player template](.changelogs/template.md) to `.changelogs/<tag>.md`. Replace every placeholder,
  including the JAR filename and both occurrences of the tag in the absolute technical notes link.
  GitHub publishes this file as the release body. A relative link won't resolve from the release page.
- Write `.changelogs/<tag>-technical.md` for maintainers. Cover the problem, implementation, important numbers
  and tests. Link to the comparison with the previous release and pin source lines to full commit SHAs.
  Use the parent commit for the old code. See the [preview 4 example](.changelogs/0.2.0-beta.7.preview.4-snapshot-technical.md).

After merging, wait for **Build and test** to pass on the exact branch commit. Run these commands from the
repository root in Bash or PowerShell 7, replacing `TAG` and `SHA` with the version and that commit.

```sh
node tools/release/check-notes.mjs TAG SHA && git tag -a TAG SHA -m "GTNH Planner TAG" && git push origin refs/tags/TAG
```

The check reads committed files, so local edits cannot satisfy it. The [release workflow](.github/workflows/release-tags.yml)
repeats the check before publishing and verifies the GitHub release body afterward. If a pushed tag lacks notes,
merge the corrected files under a fresh version and tag the new commit. Leave published tags in place.

### Preview from development

1. Start a branch from the latest `development`. Choose a version ending in `-snapshot`, such as
   `0.2.0-beta.7.preview.6-snapshot`. Write both files for the changes since the previous preview.
   Keep `.changelogs/unreleased.md` intact for the regular release.
2. Merge the notes PR into `development`. Check the merged commit and tag it as above. Verify the
   **Pre-release**, its technical notes link and the runtime JAR.

### Regular release from main

1. Start a release branch from the `development` commit you want to ship. On that branch, move the current entries
   from `.changelogs/unreleased.md` into the player notes, write the technical notes and reset the unreleased
   notes for the next version.
2. Run the build and `./gradlew compatCheck`, and smoke-test the JAR in the full pack.
3. Open one PR from the release branch into `main`, including the notes. Use a merge commit so Git records which
   development commits shipped. Bring the merged notes and changelog reset back into `development`.
4. Check and tag the resulting `main` commit as above. Use a version without the `-snapshot` suffix
   (for example, `0.2.0-beta.6` or `0.2.0`). Verify the release, its technical notes link and the runtime JAR.
5. If publishing manually, run the same notes check first. Build from the clean tagged checkout, use its
   `.changelogs/<tag>.md` as the draft body and attach the runtime JAR from `build/libs/` for maintainer review.

For an urgent fix to a released version, start a fix branch from `main` and submit a PR there. Bring the fix
back into `development` through a PR so it is included in the next release.
