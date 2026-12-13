# Project contract (prompt 2: engine, CLI, HTTP API)

Artifact: `target/dragons-hoard.jar` (shaded, Main-Class `com.dragonshoard.cli.Main`).

Every response uses one envelope:

```json
{"ok": true, "data": ...}
```

```json
{"ok": false, "error": {"code": "NOT_FOUND", "message": "no such route", "details": []}}
```

`details` is optional. On `/api` every response has `Cache-Control: no-store`. Every response has:

- `Content-Security-Policy: default-src 'self'; img-src 'self' data:; style-src 'self'; script-src 'self'; font-src 'self'; connect-src 'self'; object-src 'none'; base-uri 'none'; frame-ancestors 'none'`
- `X-Content-Type-Options: nosniff`
- `Referrer-Policy: no-referrer`

Static files come from the classpath `public/` and carry `Cache-Control: no-cache`.

## Commands

| Command | Exit 0 | Exit 1 |
|---|---|---|
| `serve [--port 8080] [--host 127.0.0.1]` | server runs until stopped | bad port value |
| `gen-campaign --out FILE` | writes FILE | missing `--out`, IO error |
| `solve --level cNN` | prints board, optimum, ceiling, greedy | unknown level |
| `solve --tier T --seed S` | same for a generated level | T outside 1..4, non-numeric |
| `selfcheck [--quick] [--http]` | all checks PASS | any FAIL, unknown option |

Errors are one line on stderr with the prefix `error: `, exit code 1, no stack traces.

## Routes

Registered routes, one per line. This block is checked against the server by `selfcheck --http`.

<!-- routes:start -->
GET /api/meta
GET /api/catalog
GET /api/levels
GET /api/levels/{id}
GET /api/levels/{id}/explain
GET /api/levels/{id}/solution
POST /api/levels/{id}/submit
GET /api/random
GET /api/daily
GET /api/demo
<!-- routes:end -->

## Level ids

| Form | Rule |
|---|---|
| `c01`..`c12` | campaign levels, exactly two digits |
| `r:<tier>:<seed>` | tier `1`..`4`, seed `0`..`2147483647`, no leading zeros |
| `d:<YYYY-MM-DD>` | UTC date, within +-400 days of today |

Any other id is `404 LEVEL_NOT_FOUND`. The id `x1` is only reachable through `/api/demo`.
Trailing slashes are accepted (`/api/levels/c01/` is the same route).

## GET /api/meta

`{name, version, campaignCount, tiers:[{tier, name, w, h, itemCount}]}`.

## GET /api/catalog

Array of `{treasureId, name, glyph, shapeId, cells:[[x,y],...], baseDensity}` for the 14 treasures.

## GET /api/levels

Campaign list of `{id, name, tier, w, h, itemCount, totalValue, areaBound}`. Never contains the optimum.

## GET /api/levels/{id}

Play payload:

```json
{"id":"c01","name":"Kobold Cache I","tier":1,"w":4,"h":4,"seed":100000,
 "totalValue":214,"areaBound":240,
 "items":[{"id":0,"treasureId":"coin","shapeId":"MONO","name":"Gold Coin","glyph":"coin",
           "value":11,"cellCount":1,
           "rotations":[[[0,0]],[[0,0]],[[0,0]],[[0,0]]]}]}
```

- Placements use `{itemId, turns, x, y}`: `turns` is 0..3 clockwise quarter turns, `(x,y)` is the
  top-left of the rotated shape's bounding box. Cell index is row-major `y * w + x`.
- `rotations` always has 4 lists, each with `cellCount` cells, each normalized to min x = 0, min y = 0.
  Index `i` is the same physical cell in all four lists. To rotate cell `i` one turn:
  `(x,y) -> (H-1-y, x)` with `H` = `max y + 1` of that rotation, then subtract the minimum x and
  minimum y over all cells. `rotations[t+1][i]` is the result for `rotations[t][i]`.
- The optimum is never in a play payload or in any error body. It is only served by
  `GET /api/levels/{id}/solution` and by the submit response.

Errors: `404 LEVEL_NOT_FOUND`.

## GET /api/levels/{id}/solution

The optimal layout for the level, used by the Reveal control before a submit:

```json
{"value":214,"placements":[{"itemId":0,"turns":0,"x":0,"y":0}]}
```

Campaign levels answer from the cached optimum; generated levels solve lazily (the same pool and
limits as a submit). Errors: `404 LEVEL_NOT_FOUND`, `429 BUSY`, `503 LEVEL_UNAVAILABLE`.

## GET /api/levels/{id}/explain

Shape-blind 0/1 knapsack over item area and value with `capacity = w * h`:

```json
{"capacity":16,"rows":[{"itemId":0,"name":"Gold Coin","cells":1,"value":11}],
 "table":[[...]],"chosenItemIds":[0,3],"ceiling":240}
```

`table` has `items + 1` rows and `capacity + 1` columns; `table[0][capacity]` equals `ceiling`.
Rows follow item id order.

## POST /api/levels/{id}/submit

Request: `{"placements":[{"itemId":0,"turns":0,"x":0,"y":0}]}`. At most 20 entries, ints only.
An empty list is valid (score 0). Unknown fields are ignored. Body errors are reported before
the level id is checked: a bad id with a malformed body answers `400`.

200 response:

```json
{"valid":true,"score":214,"ratio":1.0,"stars":3,"perfect":true,"title":"Dragon's Heir",
 "optimum":{"value":214,"placements":[...],"statesExplored":1959,"solveMs":58},
 "greedy":{"value":178,"placements":[...]},"ceiling":240,"emptyCells":0,
 "missed":[{"itemId":1,"name":"Dragon Ruby","value":40}]}
```

- `ratio = score / optimum` rounded to 4 decimals.
- `emptyCells` counts free board cells after the accepted placements.
- `missed` lists items of the optimum that the player did not place.
- Stars: perfect (`ratio == 1`) -> 3; `ratio >= 0.90` -> 3; `>= 0.75` -> 2; `>= 0.50` -> 1; else 0.
- Titles: `Dragon's Heir` (perfect), `Master Thief` (3 stars), `Burglar` (2), `Pickpocket` (1),
  `Kobold's Dupe` (0).

Errors:

| Status | Code | Cause |
|---|---|---|
| 422 | `INVALID_PLACEMENT` | `details` = `[{index, code, message}]`, code one of `UNKNOWN_ITEM`, `DUPLICATE_ITEM`, `BAD_ROTATION`, `OUT_OF_BOUNDS`, `OVERLAP` |
| 422 | `INVALID_PLACEMENT` | a field is not an integer, code `INVALID_FIELD` in `details` |
| 400 | `MALFORMED_JSON` | body is not JSON, is not an object, `placements` is not an array, or has more than 20 entries (`TOO_MANY_PLACEMENTS` in `details`) |
| 413 | `PAYLOAD_TOO_LARGE` | body larger than 8 KiB |
| 404 | `LEVEL_NOT_FOUND` | bad level id |
| 429 | `BUSY` | the solver pool is full |
| 503 | `LEVEL_UNAVAILABLE` | level generation failed or took more than 2 s |

## GET /api/random?tier=&seed=

`{id:"r:T:S", level:<play payload>}`. `tier` defaults to 1 and must be 1..4. An empty value (`tier=`)
counts as absent. `seed` is optional; when absent the server picks a `SecureRandom` seed in
`0..2147483647`. Same id always gives the same level. Errors: `400 BAD_REQUEST` for a bad tier or seed.

## GET /api/daily[?date=YYYY-MM-DD]

`{id:"d:YYYY-MM-DD", level:<play payload>}`. Tier 3. The seed is the date digits as one decimal
number (`2026-12-10` -> `20261210`). Errors: `404 LEVEL_NOT_FOUND` outside +-400 days or for an
invalid date, `400 BAD_REQUEST` never applies here.

## GET /api/demo

`{level:<play payload of x1>, explain:{...}, optimum:{value, placements, statesExplored, solveMs}, greedy:{value, placements}, ceiling}`.
`x1` is the fixed showcase level (tier 1, seed 7). Its solution is public on purpose and it is not
part of the campaign.

## Optimum lookup

- Campaign levels use the cached optimum in `campaign.json`.
- Random, daily and demo levels are generated with `generateAccepted` and solved lazily at most once.
  Results live in an in-memory LRU of 200, inside a pool of 2 solver threads with a 2 s timeout.
  A full pool returns 429 `BUSY`; a timeout or failure returns 503 `LEVEL_UNAVAILABLE`.
- The same id always maps to the same level.

## Limits and memory

- Board at most 36 cells, at most 20 items.
- Request body at most 8 KiB on `/api`.
- Items are level-local: ids `0..n-1`.
- One exact solve uses a memo table of 2^20, 2^21 or 2^22 slots (12 bytes each) by board size:
  12 MB up to 20 cells, 24 MB up to 30 cells, 48 MB above. The solver pool runs 2 solves at once,
  so peak memo memory is about 96 MB.
- The level LRU holds at most 200 generated levels.
- `serve` exits with code 1 and one `error: ` line when the port is unavailable.

## Scripts

- `scripts/qa.sh` / `scripts/qa.ps1`: `mvn -q -B package` then `selfcheck --http`; exit code is selfcheck's.
- `scripts/run.sh` / `scripts/run.ps1`: run the jar; with no arguments they build if needed and run `serve`.
