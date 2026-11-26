# Super Steve microgame harness

A dev tool for Super Steve, the games in `client/microgame` (not shipped in the mod jar). The
games only draw through the `Painter` interface, so this runs the real game and menu code
outside Minecraft:

- **Previews:** plays rounds through the real `MicrogameController` and writes PNG snapshots,
  drawn with the real vanilla textures (read from Loom's cached Minecraft jar) and the default
  Steve skin. The font is a stand-in (no `dmg:title` font, no team glyphs), so text looks a bit
  different from in-game.
- **Balance:** each game's preview has bots (strong / sloppy / idle) that play many seeded
  rounds headless and print their scores.

## Run

Needs a JDK 25+ (`JAVA_HOME` or on `PATH`) and one Gradle build of DMGplus first.

Menu pages (welcome, rules, countdown, Game Over, results):

```bash
devtools/microgame-harness/run.sh
```

One game's previews and bots (`previews/<Name>Preview.java`), PNGs in `out/<Name>/`:

```bash
devtools/microgame-harness/run.sh preview StripMine
```

All 10 games through the real menu flow in their match slots (smoke test):

```bash
devtools/microgame-harness/run.sh preview AllGames
```

## Adding a game

1. Write the game in `client/microgame/games` (no Minecraft classes, only `Painter`), with a
   `score()`; team games set `teamGame()` and draw `TeamPanel` on the right.
2. Register its id in `MicrogameRegistry` and in the SuperSteve plugin's `MicrogameSession`
   game list.
3. Add `previews/<Name>Preview.java` using `Harness.setup`, `Harness.play` (render a round)
   and `Harness.simulate` (headless score for bots), and add the id to `AllGamesPreview`.
