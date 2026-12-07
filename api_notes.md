# Clash of Clans API notes (1.2 parts 3–5)

**Status: Step 0 ran on 6 Dec 2026** for the owner's account (`#TEST007` in the fixtures) and its clan. Every endpoint below answered HTTP 200
through the RoyaleAPI proxy, and nothing the Ranked and War widgets need is missing.

- Raw responses: `../private/api_raw/` (outside the repo, never committed).
- Anonymized fixtures: `app/src/test/resources/fixtures/api/`. Every player except the owner (`#TEST007`) becomes
  `Player N` / `#P000N`, clans `Clan N` / `#C000N`, league groups `#G000N`, CWL war tags `#W000N`.
  The placeholders are the same across files.
- Field report: `tools/api_capture_report.txt` (git-ignored, holds real values).

To run it again: put the key in `local.properties` (`COC_API_KEY=…`, never committed), then
`node tools/capture_api.cjs [#TAG]`.

## Client (part 3)

- Base URL `https://cocproxy.royaleapi.dev/v1`, header `Authorization: Bearer <key>`. The key must allow
  IP 45.79.218.79 (the proxy).
- Tags: upper case, `O` → `0`, `#` URL-encoded (`/players/%23TEST007`).
- Errors: 403 `accessDenied.invalidIp` → key rejected; 403 with `privateWarLog` → "War log is private";
  404 → not found; 429 / 5xx / network → up to 3 retries (1 s, 2 s, 4 s, or `Retry-After`), 503 = maintenance.

## Player — `GET /players/{tag}`

- `name`, `townHallLevel`, `clan.tag`, `clan.name` (no `clan` = not in a clan).
- Ranked: `leagueTier.id`, `leagueTier.name` (e.g. `Electro League 33`), `leagueTier.iconUrls.small|large`
  (PNG on `api-assets.clashofclans.com`).
- `currentLeagueGroupTag` + `currentLeagueSeasonId` (absent when not in a Ranked group this week), and
  `previousLeagueGroupTag` + `previousLeagueSeasonId`.
- `league` (old trophy league), `troops[]` (squads, see `core/SquadNames`).

## Ranked (part 4, built)

### This week's group — `GET /leaguegroup/{groupTag}/{seasonId}?playerTag={tag}`

Without `playerTag` the call fails: HTTP 400 "Required parameter 'playerTag' missing".

- `members[]` (100 players): `playerTag`, `playerName`, `clanTag`, `clanName`, `leagueTrophies`,
  `attackWinCount`, `attackLoseCount`, `defenseWinCount`, `defenseLoseCount`. **No rank field**: the app
  ranks by `leagueTrophies` (rank = 1 + members with more trophies).
- `attackLogs[]` / `defenseLogs[]`, the asked player's battles this week: `opponentPlayerTag`,
  `opponentName`, `stars`, `destructionPercentage`, `trophies`, `creationTime` (`2026-12-05T18:39:46Z`).
- **No attack/defense trophy totals** in the response: the app sums the logs. Checked on 6 Dec 2026:
  attack logs 685 + defense logs 74 = `leagueTrophies` 759, 18 attacks + 9 defenses = the win/lose counts.
- Defense `trophies` are positive (what defending earned), shown signed: `+74`.
- Stable battle ID: `opponentPlayerTag@creationTime`. The app keeps every battle of the current season and
  group (`OnlineCache.RANKED_LOG`), so the totals stay whole if the API's log is ever cut short; when fewer
  battles are saved than the win/lose counts say, the totals get a `~`.

### Not used

- `GET /players/{tag}/battlelog`: `items[].battleType`, `attack`, `opponentPlayerTag`, `opponentName`,
  `stars`, `destructionPercentage`, `battleTime`, loot. **No trophies**, so it can't give the Ranked totals.
- `GET /players/{tag}/leaguehistory`: past seasons (`leagueSeasonId`, `leagueTrophies`, `leagueTierId`,
  `placement`, attack/defense wins, losses and stars, `maxBattles`).
- `GET /leaguetiers`, `GET /leaguetiers/{id}`: `id`, `name`, `iconUrls`. The player already carries its tier.

## War (part 5, built)

Built in `online/War.kt` (`WarStep`, `WarView`, `WarNotices`). Each CWL round's wars are checked once per
season to find ours (`CwlIndex`, cache key `cwl_index`); our wars are cached as `cwl:<warTag>` and an ended
war is never fetched again, so a refresh during CWL costs about 2 war calls.

- `GET /clans/{clan}/currentwar`: `state` (`notInWar`, `preparation`, `inWar`, `warEnded`). While
  `notInWar` it only has `clan` / `opponent` counters, without tags or names.
- In a regular war (same call; not seen live yet, the capture was during CWL, so the tests use a CWL war with
  `attacksPerMember` added): `teamSize`, `attacksPerMember`,
  `preparationStartTime`, `startTime`, `endTime`, `clan` / `opponent` with `tag`, `name`, `stars`,
  `destructionPercentage`, `attacks`, `members[]` as in CWL below.
- `GET /clans/{clan}/currentwar/leaguegroup`: `state` (`inWar` during CWL), `season` (`2026-12-01`),
  `clans[]` (`tag`, `name`, `members[]`), `rounds[].warTags[]` (`#0` = round not drawn yet). Day x/7 =
  index of the round whose war contains our clan.
- `GET /clanwarleagues/wars/{warTag}`: `state`, `teamSize`, `preparationStartTime`, `startTime`, `endTime`,
  `warStartTime`, `clan` / `opponent` (our clan can be either side): `tag`, `name`, `stars`,
  `destructionPercentage`, `attacks`, `members[]` with `tag`, `name`, `townhallLevel`, `mapPosition`,
  `opponentAttacks`, `bestOpponentAttack`, `attacks[]` (`attackerTag`, `defenderTag`, `stars`,
  `destructionPercentage`, `order`, `duration`). No `attacksPerMember` in CWL: one attack each.
- `GET /clans/{clan}/warlog`: `items[].result`, `endTime`, `teamSize`, `attacksPerMember`, `clan` and
  `opponent` totals. Private log → 403 `privateWarLog`.
- My CWL season stars: sum of my `attacks[].stars` over this season's CWL wars with our clan.
