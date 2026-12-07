# Squad icons (staging)

64×64 WebP icons for the twelve TH19 squads, from the Supercell Fan Kit (see NOTICE).

Since 1.2 all twelve are bundled as `app/src/main/assets/icons/squad_<name>.webp`. Squad IDs are still
not in any public data set (only Barch Squad = 4000195 is confirmed), so the app learns them: when an API
key is set, each online refresh matches the export's unnamed troop IDs to the squads the official API
lists for the player (`core/SquadNames.kt`: same count, unlock order, levels agree). A learned squad
gets its API name and its `squad_*` icon (saved like a player-picked icon). The "Unknown items" section
shows what was learned, and the sync log has a `learned 4000199 = Balloon Squad` line.

Once an ID is confirmed that way, it can also go into `app/src/main/assets/names_overrides.json` with a
copy of its icon as `assets/icons/<id>.webp`. Don't guess IDs.

Unlock order (the order the API lists them): Barch, Giant & Wizard, Wall Breaker, Minion, Balloon,
Golem & Witch, Hog Rider, Miner, Healer, P.E.K.K.A & Electro Titan, Dragon, Baby Dragon.
