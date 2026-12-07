#!/usr/bin/env node
/*
 * Step 0 for 1.2 parts 4 and 5: calls every Clash of Clans API endpoint the Ranked and War widgets
 * may need, for one player and their clan, through the RoyaleAPI proxy.
 *
 *   node tools/capture_api.cjs #PLAYERTAG
 *
 * The key is read from COC_API_KEY in local.properties (or the environment). It is sent only in the
 * Authorization header and never printed or written anywhere.
 *
 * Writes:
 *   ../private/api_raw/<name>.json                   raw responses (outside the repo, never committed)
 *   app/src/test/resources/fixtures/api/<name>.json  anonymized copies for the unit tests: every
 *                                                    player except PLAYERTAG becomes "Player N" / #P000N,
 *                                                    every clan "Clan N" / #C000N (stable across files)
 *   tools/api_capture_report.txt                     status code per endpoint and every field path seen
 */
const fs = require("fs");
const path = require("path");

const ROOT = path.resolve(__dirname, "..");
const BASE = "https://cocproxy.royaleapi.dev/v1";
if (!process.argv[2]) { console.error("usage: node tools/capture_api.cjs #PLAYERTAG"); process.exit(1); }
const ME = normalize(process.argv[2]);
const RAW = path.resolve(ROOT, "..", "private", "api_raw");
const FIX = path.join(ROOT, "app/src/test/resources/fixtures/api");

function normalize(tag) { return "#" + tag.trim().replace(/^#/, "").toUpperCase().replace(/O/g, "0"); }
function enc(tag) { return encodeURIComponent(normalize(tag)); }

function readKey() {
  if (process.env.COC_API_KEY) return process.env.COC_API_KEY.trim();
  const f = path.join(ROOT, "local.properties");
  if (!fs.existsSync(f)) return null;
  const line = fs.readFileSync(f, "utf8").split(/\r?\n/).find((l) => l.startsWith("COC_API_KEY="));
  return line ? line.slice("COC_API_KEY=".length).trim() : null;
}
const KEY = readKey();
if (!KEY) { console.error("No COC_API_KEY in local.properties or the environment."); process.exit(2); }

const report = [];
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

async function get(name, p) {
  for (let attempt = 0; ; attempt++) {
    let res;
    try {
      res = await fetch(BASE + p, { headers: { Authorization: "Bearer " + KEY, Accept: "application/json" } });
    } catch (e) {
      report.push(`${name.padEnd(28)} ${p}  NETWORK ERROR ${e.message}`);
      return null;
    }
    if ((res.status === 429 || res.status >= 500) && attempt < 3) { await sleep(1000 << attempt); continue; }
    const text = await res.text();
    let body = null;
    try { body = JSON.parse(text); } catch {}
    report.push(`${name.padEnd(28)} ${p}  HTTP ${res.status}` + (res.ok ? "" : `  ${body?.reason || ""} ${body?.message || ""}`));
    if (!res.ok) return null;
    save(name, body);
    return body;
  }
}

// ---- anonymization (stable placeholders across every file) ----
const players = new Map(), clans = new Map();
function anonPlayer(tag) { if (normalize(tag) === ME) return null; if (!players.has(tag)) players.set(tag, players.size + 1); return players.get(tag); }
function anonClan(tag) { if (!clans.has(tag)) clans.set(tag, clans.size + 1); return clans.get(tag); }
const pad = (n) => String(n).padStart(4, "0");

/** Walks the JSON; objects that look like a player or a clan get a placeholder name and tag. */
const wars = new Map(), groups = new Map();
function anonymize(v, parentKey = "") {
  if (Array.isArray(v)) return v.map((x) => anonymize(x, parentKey));
  // CWL war tags would let anyone look the real wars (and clans) up.
  if (parentKey === "warTags" && typeof v === "string" && v !== "#0") {
    if (!wars.has(v)) wars.set(v, wars.size + 1);
    return "#W" + pad(wars.get(v));
  }
  if (!v || typeof v !== "object") return v;
  const o = {};
  for (const [k, x] of Object.entries(v)) o[k] = anonymize(x, k);
  const isClan = /clan|opponent/i.test(parentKey) || ("clanLevel" in v) || ("badgeUrls" in v && "members" in v);
  if (typeof o.tag === "string" && o.tag.startsWith("#")) {
    if (isClan) {
      const n = anonClan(v.tag);
      o.tag = "#C" + pad(n);
      if ("name" in o) o.name = "Clan " + n;
      // Free text that can name the real clan (family names, Discord invites).
      if ("description" in o) o.description = "Clan " + n + " description";
    } else {
      const n = anonPlayer(v.tag);
      if (n !== null) { o.tag = "#P" + pad(n); if ("name" in o) o.name = "Player " + n; }
    }
  }
  // Other tag-like references (attackerTag, defenderTag, playerTag, clanTag, opponentPlayerTag, …) and the
  // name that goes with each (playerName, clanName, opponentName): the Ranked group lists 100 other players.
  for (const k of Object.keys(o)) {
    if (k === "tag" || !/Tag$/.test(k) || typeof o[k] !== "string" || !o[k].startsWith("#")) continue;
    const prefix = k.slice(0, -3); // "player", "clan", "opponentPlayer", "attacker", …
    const nameKeys = [prefix + "Name", prefix.replace(/Player$/, "") + "Name"].filter((n) => n in o);
    if (/group/i.test(prefix)) {
      // League group tags (currentLeagueGroupTag, …) are neither players nor clans.
      if (!groups.has(v[k])) groups.set(v[k], groups.size + 1);
      o[k] = "#G" + pad(groups.get(v[k]));
    } else if (/clan/i.test(prefix)) {
      const n = anonClan(v[k]);
      o[k] = "#C" + pad(n);
      nameKeys.forEach((nk) => (o[nk] = "Clan " + n));
    } else {
      const n = anonPlayer(v[k]);
      if (n !== null) {
        o[k] = "#P" + pad(n);
        nameKeys.forEach((nk) => (o[nk] = "Player " + n));
      }
    }
  }
  return o;
}

const saved = [];
function save(name, body) { saved.push([name, body]); }

/** Every leaf path once, e.g. `clan.members[].name: string`, for api_notes.md. */
function paths(v, prefix = "", out = new Map()) {
  if (Array.isArray(v)) { v.slice(0, 3).forEach((x) => paths(x, prefix + "[]", out)); if (!v.length) out.set(prefix + "[]", "empty"); }
  else if (v && typeof v === "object") Object.entries(v).forEach(([k, x]) => paths(x, prefix ? `${prefix}.${k}` : k, out));
  else if (!out.has(prefix)) out.set(prefix, `${typeof v}  e.g. ${JSON.stringify(v)?.slice(0, 40)}`);
  return out;
}

/** Finds values in the player JSON that look like a league group tag / season id (Ranked). */
function findKeys(v, re, prefix = "", out = []) {
  if (v && typeof v === "object") for (const [k, x] of Object.entries(v)) {
    const p = prefix ? `${prefix}.${k}` : k;
    if (re.test(k) && (typeof x === "string" || typeof x === "number")) out.push([p, x]);
    findKeys(x, re, p, out);
  }
  return out;
}

(async () => {
  const me = await get("player", `/players/${enc(ME)}`);
  if (!me) { finish(); return; }

  // Ranked (unconfirmed endpoints: the report says which exist).
  await get("player_battlelog", `/players/${enc(ME)}/battlelog`);
  await get("player_leaguehistory", `/players/${enc(ME)}/leaguehistory`);
  const tiers = await get("leaguetiers", `/leaguetiers`);
  const tierId = me.leagueTier?.id ?? me.league?.id;
  if (tierId) await get("leaguetier", `/leaguetiers/${tierId}`);
  const groupTags = findKeys(me, /group.*tag|grouptag/i);
  const seasonIds = findKeys(me, /season.*id|seasonid/i);
  report.push(`player keys: ${Object.keys(me).join(", ")}`);
  report.push(`group-tag-like fields: ${JSON.stringify(groupTags)}  season-id-like fields: ${JSON.stringify(seasonIds)}`);
  // The group needs the player as a query parameter (HTTP 400 "Required parameter playerTag missing" without it).
  for (const [gk, g] of groupTags) for (const [sk, s] of seasonIds) {
    if (gk.replace(/GroupTag$/, "") !== sk.replace(/SeasonId$/, "")) continue; // current with current, previous with previous
    await get("ranked_group" + (s === me.currentLeagueSeasonId ? "" : "_previous"), `/leaguegroup/${enc(String(g))}/${s}?playerTag=${enc(ME)}`);
  }

  // War.
  const clanTag = me.clan?.tag;
  if (!clanTag) { report.push("player is not in a clan: no war endpoints called"); finish(); return; }
  await get("clan", `/clans/${enc(clanTag)}`);
  await get("clan_warlog", `/clans/${enc(clanTag)}/warlog?limit=5`);
  const war = await get("currentwar", `/clans/${enc(clanTag)}/currentwar`);
  const group = await get("cwl_leaguegroup", `/clans/${enc(clanTag)}/currentwar/leaguegroup`);
  if (group?.rounds) {
    // Every war of every round that has started, keeping the ones with our clan.
    let day = 0;
    for (const round of group.rounds) {
      day++;
      for (const t of round.warTags || []) {
        if (t === "#0") continue;
        const w = await get(`cwl_round${day}_probe`, `/clanwarleagues/wars/${enc(t)}`);
        if (w && (w.clan?.tag === clanTag || w.opponent?.tag === clanTag)) save(`cwl_war_day${day}`, w);
      }
    }
  }
  report.push(`currentwar.state: ${war?.state ?? "(none)"}   leaguegroup.state: ${group?.state ?? "(none)"}`);
  finish();
})();

function finish() {
  fs.mkdirSync(RAW, { recursive: true });
  fs.mkdirSync(FIX, { recursive: true });
  const notes = [];
  for (const [name, body] of saved) {
    if (/_probe$/.test(name)) continue; // only the CWL wars with our clan are kept
    fs.writeFileSync(path.join(RAW, name + ".json"), JSON.stringify(body, null, 1));
    fs.writeFileSync(path.join(FIX, name + ".json"), JSON.stringify(anonymize(body), null, 1));
    notes.push(`\n## ${name}\n` + [...paths(body)].map(([p, t]) => `${p}: ${t}`).join("\n"));
  }
  const text = report.join("\n") + "\n\n# Field paths\n" + notes.join("\n") + "\n";
  // Field values above are from the raw responses: the report stays outside git (tools/.gitignore'd).
  fs.writeFileSync(path.join(ROOT, "tools/api_capture_report.txt"), text);
  console.log(report.join("\n"));
  console.log(`\nSaved ${saved.length} responses. Raw: ${RAW}\nFixtures: ${FIX}\nReport: tools/api_capture_report.txt`);
}
