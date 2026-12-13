# Dragon's Hoard

## Pitch

A dragon keeps twelve vaults. Each vault is a small grid backpack and a pile of polyomino
treasures. Pack the loot. The dragon scores your haul against the exact optimum, not against a
guess. A classic knapsack pass gives a shape-blind "ceiling" that no real pack can reach, so you
can see how much the geometry costs.

The game runs in the browser, served by a small Javalin server. The solver is the same code the
server uses to verify every submission.

## How to play

Open the site, pick a vault, then fill the backpack.

- **Mouse**: drag a treasure from the tray onto the board. Press `R` or `E` while dragging to turn
  it clockwise, `Q` for counter-clockwise. Drag a placed treasure to move it, or back to the tray.
- **Touch**: tap a treasure to select it, tap the board to place it. Tap a placed treasure to pick
  it up again.
- **Keyboard**: `Tab` to a tray piece, `Enter` or `Space` to select, arrow keys to move the anchor,
  `Enter` to place, `R`/`E`/`Q` to rotate, `H` to show or hide the optimal layout, `Ctrl+Z` to undo,
  `Delete` or `Backspace` to return a placed piece, `Escape` to cancel.
- **Scoring**: your score is the sum of the values of the placed treasures. The bar under the board
  shows your gold against the ceiling.
- **Stars**: 1 star at 50% of the optimum, 2 at 75%, 3 at 90%, and a perfect pack is
  "Dragon's Heir". Below 50% the title is "Kobold's Dupe"; other titles are "Pickpocket",
  "Burglar" and "Master Thief".
- **Reveal**: the Reveal button, or `H`, draws the optimal layout on the board at any time, then
  hides it again. After a submission the result panel can show it too, and lists the treasures you
  missed. After a submission the pack is locked, so the board always matches the result; press
  `Try again` to rebuild it.

## How the dragon scores you

### The ceiling: shape-blind knapsack

The ceiling ignores shape. It treats every treasure as its area in cells and solves a 0/1 knapsack
over the board capacity `w * h`:

```
dp[i][c] = max(dp[i-1][c], dp[i-1][c - area(i)] + value(i))   for c >= area(i)
dp[i][c] = dp[i-1][c]                                          otherwise
```

`dp[n][w*h]` is the ceiling. It is an upper bound: any real pack is also a set of items that fits
in the area, so its value cannot exceed the knapsack value. The gap between the ceiling and the
optimum is the price of geometry.

### The optimum: exact bitmask DP over the board

The exact solver fills the board cell by cell, always the first empty cell in row-major order:

- **State**: `(used, occ)`. `used` is a bitmask of the items already placed (at most 20 items),
  `occ` is a bitmask of the occupied board cells (at most 36 cells).
- **Transition**: at the first empty cell, try every unused item in every rotation that covers that
  cell with its anchor cell, plus the option to leave the cell empty (waste). Recurse.
- **Symmetry reduction**: items with the same shape and value are interchangeable, so only the
  lowest unused index of such a group is tried.
- **Bound**: a state-local fractional knapsack over the unused items with the remaining empty
  cells, rounded up. If the bound equals the best value found for that state, the search stops
  early. The bound never prunes a better solution, so the result stays exact.
- **Memo**: `(used << 36) | occ` in an open-addressed table (2^20, 2^21 or 2^22 slots by board
  size, 12 bytes per slot). A state is solved once.
- **Why it is exact**: every placement is tried at the first empty cell, so every packing is
  reachable; the memo only skips states that are identical; the bound only stops when it proves no
  better completion exists.

### Complexity

The problem is NP-hard in general (polyomino packing contains exact cover). The solver is
exponential in the worst case. It is practical here because the board is at most 36 cells and at
most 20 items, and the memo plus the bound keep the visited states small. Measured on the 12
campaign levels (from `campaign.json`, the same numbers the server serves):

| level | board | items | item area | optimum | greedy | ceiling | greedy/optimum | states | solve ms |
|-------|-------|-------|-----------|---------|--------|---------|----------------|--------|----------|
| c01 | 4x4 | 6 | 24 | 358 | 296 | 376 | 0.827 | 1,959 | 48 |
| c02 | 4x4 | 6 | 22 | 372 | 368 | 388 | 0.989 | 3,672 | 29 |
| c03 | 4x4 | 6 | 24 | 329 | 304 | 409 | 0.924 | 1,715 | 25 |
| c04 | 5x4 | 8 | 31 | 465 | 328 | 468 | 0.705 | 39,342 | 83 |
| c05 | 5x4 | 8 | 30 | 516 | 448 | 520 | 0.868 | 22,763 | 36 |
| c06 | 5x4 | 8 | 32 | 514 | 438 | 530 | 0.852 | 14,038 | 31 |
| c07 | 5x5 | 9 | 34 | 676 | 554 | 683 | 0.820 | 98,840 | 98 |
| c08 | 5x5 | 9 | 39 | 593 | 533 | 613 | 0.899 | 53,439 | 61 |
| c09 | 5x5 | 9 | 37 | 630 | 538 | 630 | 0.854 | 444 | 24 |
| c10 | 6x5 | 11 | 43 | 773 | 668 | 773 | 0.864 | 105,391 | 108 |
| c11 | 6x5 | 11 | 45 | 735 | 622 | 735 | 0.846 | 45,802 | 52 |
| c12 | 6x5 | 11 | 45 | 879 | 717 | 879 | 0.816 | 20,094 | 47 |

Worst cached solve: 108 ms (c10). The selfcheck also solves every campaign level fresh; the worst
fresh solve is 67 ms (c07). The greedy/optimum ratio runs from 0.705 to 0.989, so the difficulty
ramp is not monotonic: c02 is nearly free, c04 punishes greedy packing hardest.

## Level generation

A level is accepted only if all of these hold on a fresh solve:

- item area between 1.35 and 2.00 times the board area;
- solve under 1500 ms and under 20,000,000 states;
- the optimum places at least 3 items and has value above 0;
- ceiling / optimum at most 1.25;
- from tier 2 up, greedy at most 0.97 x optimum.

Seeds are searched deterministically (no clocks): the same rules minus the time check, plus a
250,000-state cap. Measured: `generator: 200 levels accepted in 690 raw attempts (29.0%), 50 seeds
per tier`. Tier weights favour tetrominoes; tier 1 is tetromino-heavy because 6 items must reach
1.35 x 16 cells.

## Architecture

```mermaid
flowchart LR
  B[Browser<br/>HTML + CSS + ES modules] -->|fetch /api| S[Javalin server<br/>Routes + Payloads]
  S --> E[Engine<br/>LevelService, ExactSolver, Knapsack, Validator]
  E --> C[(campaign.json<br/>12 levels + optima)]
  E -->|generated levels| L[LRU cache<br/>200 entries]
  S -->|static files| P[src/main/resources/public]
```

## Project structure

```
src/main/java/com/dragonshoard/   engine, web layer, CLI
src/main/resources/levels/        campaign.json
src/main/resources/public/        the site: index.html, css/, js/, fonts/, vendor/
qa/                               BrowserQa.java and pom.xml (output goes to target/qa/)
scripts/                          qa.sh, qa.ps1, run.sh, run.ps1, browser-qa.sh, mvn-path.sh
docs/                             contract, decisions, progress, log, final report, screens/
```

## Prerequisites

- Java 21 or newer. Verified with Java 26.0.1, compiled with `--release 21`.
- Maven 3.9.16. This machine has no Maven on `PATH`; `scripts/mvn-path.sh` finds the local copy or
  uses `$MVN`.
- Optional: Playwright's Chromium for the browser QA.

## Build and run

Bash:

```bash
mvn -q -B package
java -jar target/dragons-hoard.jar serve --port 8080
```

PowerShell:

```powershell
mvn -q -B package
java -jar target/dragons-hoard.jar serve --port 8080
```

Then open `http://127.0.0.1:8080/`. `scripts/run.sh` (or `scripts/run.ps1`) builds if needed and
starts the server.

## Performance numbers

- App JS+CSS: 147,815 bytes (budget 180 KB, excluding vendor and fonts).
- Whole `public/`: 369,067 bytes (budget 1.2 MB).
- Worst cached campaign solve: 108 ms (c10); worst fresh solve 67 ms (c07).
- Server start: 970 ms (includes class loading).
- First load to interactive in headless Chromium: 1545 ms at 1440x900, 1128 ms at 390x844.
- Heap after 200 generated levels: 4 MB used of 28 MB.

## Limitations

- The solver is exponential in the worst case; the 36-cell and 20-item limits are what keep it
  fast. A larger board would need a different approach.
- The ceiling is a bound, not a target: on some levels it equals the optimum (c09, c10, c12).
- Generated levels live in an in-memory LRU of 200; a restart forgets them.
- The daily level is fixed to UTC dates within +-400 days.
- Calm mode reloads the page when toggled.
- No accounts, no server-side scores; best stars are stored in this browser only.

## Credits

- GSAP 3.15.1 and ScrollTrigger 3.15.1, GreenSock standard "no charge" license.
- Lenis 1.3.30, MIT.
- Anton and JetBrains Mono, SIL Open Font License 1.1 (latin subsets from @fontsource 5.3.1).
- Licenses: `src/main/resources/public/vendor/LICENSES.txt` and
  `src/main/resources/public/fonts/LICENSES.txt`.
