# Changelog

All notable changes to this project are listed here. The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and versions follow [Semantic Versioning](https://semver.org/).

1.0.2 is the first version published on GitHub. Earlier versions were shared privately.

## [1.2.0] - 2026-12-07

### Added

- **New launcher icon:** an adaptive vector icon (gold progress ring and three timer bars) with a themed-icon layer.
- **One widget per account:** tap the name on a widget to show the next saved village, then `auto` (the village synced last). Each widget remembers its own choice, and its buttons act on its own village. Names are per village (from the export, renamable in the app).
- **Accounts section** in the app: rename, reorder and delete villages (with Undo).
- **Online data (optional):** paste your own Clash of Clans API key (the app shows how to create one) to fetch war and ranked data: every 15, 30 or 60 minutes, when you open the app, and when the screen comes on after the data is due. The key stays on the phone. Without a key the app never uses the internet: the timers work exactly as before.
- **Squad names from the online API:** with an API key, each refresh names the TH19 squads the export only knows by number (e.g. `New squad` becomes `Balloon Squad`), with their icons.
- **Three more widgets** in the picker: *Builders only*, *Lab & Pets* and *Next free builder* (1×1).
- **Every widget fits every size:** 1×1 and 2×1 show the next countdown, 2×2 three lines, tall 2-column widgets a list, wide ones chips, 3×3 builders and lab, 4×4 the full widget, 5×5 the full widget with bigger text.
- **Widget look settings:** background opacity, dark / light / system theme, text size S/M/L. On Android 12+ the corners follow the launcher.
- **Ranked widget** (needs your API key): this week's Ranked group with your league and its icon, your rank (`#8 of 100`), trophies from attacks and from defenses, defenses by stars (1★ / 2★ / 3★) and your last 5 battles. Battles are kept on the phone for the whole season, so the totals stay complete; a `~` marks totals that may be missing battles. 1×1 shows the rank, 2×2 rank and trophies, wide sizes everything on two lines, 3×3 and up the last battles too. Tap it to refresh. Next to your rank, a green ▲ means you're in the promotion zone, a grey = that you stay, a red ▼ that you'd be demoted (each league's zones from the wiki, e.g. top and bottom 15 in Electro 33; never "demoted" at your Town Hall's league floor). The footer shows the time left in the Ranked week (`ends in 1d 9h`), and captions say what the chips count: attack / defense trophies, defenses by stars lost, last battles.
- **War widget** (needs your API key): your clan's war (`WAR`), or during Clan War League the day's war (`CWL · Day 4/7`). Both clans with stars and destruction, the state (preparation countdown, time left, or the result), your attacks (`Attacks 1/2`) each with its stars and destruction, in CWL your stars this season out of the most possible (`Season 12/12`), and the clans' attacks used on each other (`Clan attacks 21/30`, `Clan defenses 19/30`). 1×1 shows the score, 2×2 score, time and your attacks left, wide sizes the score line and your attacks, 4×4 the war's attacks too. It says so when the war log is private or you're not in a clan.
- **Everything widget** (4×7): the timers, your war and your ranked group stacked in one widget for a whole screen. Without an API key it is the timer widget.
- **War reminder:** "War ends in 2h, 1 attack left", once per war, if you still have attacks (own notification channel, needs your API key).
- Picker previews show the real widget.
- War and Ranked use the game's own trophy and shield icons.
- War and Ranked say when their data is from (`updated 20:12`, `updated Sat 20:12`) instead of `updated 5m ago`, so a widget the phone hasn't redrawn can't claim it was "just now". Players level on trophies are ordered like the game (higher average destruction per attack, then lower per defense), from each tied player's own log, so the rank matches the game's; only a tie the API can't settle shows as a range (`#13–14`).

### Changed

- New app design in the widget's wood-and-gold look, with five tabs: Villages (Sync and one card per village with its next finishes; rename, move and delete from the card's menu), Widgets (live preview of the real widget, look settings, add a widget to the home screen), Online, Settings and More (unknown items, diagnostics, crash report, about).
- The app now has the internet permission, used only with your own API key (see Privacy in the README).
- Short widgets keep every job: the timer drops its BUILDERS / LAB / PETS lines (the builder count moves next to the name) and uses slimmer rows before it hides any builder, and the pet row now stays on a 4×3. War and Ranked fit 2 rows: the name moves into the footer.
- Widgets end right after their content: no empty space at the bottom of a War, Ranked, list or chip widget, whatever its cell size (the 1×1 still fills its cell).
- Opening the app redraws every widget, so a widget left on "Problem loading widget" after an update comes back.

## [1.1.0] - 2026-11-17

### Added

- **Goblin Researcher:** during the event the lab can run two researches at once. The widget now shows both, with a `GOBLIN` row for the Goblin's research that disappears when it's done (#2, #4).
- **Study Soup:** a new button on the LAB line, next to the research potion. One Soup speeds up the lab, the Goblin Researcher and the pet house (4× for an hour), and it stacks and undoes like the Builder Bite.
- **Finish times:** a setting to show when an upgrade finishes (`Thu 18:36`) instead of, or next to, the time left (`1d 4h · Thu 18:36`).
- **Quick Settings tile "Clash Sync":** copy the data in the game, pull down the notification shade and tap the tile to sync without leaving Clash.
- **Unknown items:** a section in the app that lists items from a game update that the app doesn't know yet. You can give them a name and pick an image for them; both stay on your phone.
- **Town Hall 19:** names and icons for the Squad Barracks, Spiky Tower, Firecracker Tower and Barch Squad.
- **Several villages:** each village tag gets its own saved data. Syncing a second account no longer overwrites the first one's timers, helper links or potions. The widget shows the village synced last.
- Notification when the Builder's Apprentice or the Lab Assistant is ready again.

### Changed

- The helper line now says what each helper is doing: working (`Apprentice: King · next 20:49`), on cooldown (`Apprentice: 14h`) or ready (`Apprentice ready ✓`). It counts forward by itself between syncs. "Idle" was misleading.
- Potion and snack rules are fixed instead of a setting: the Builder Potion and Builder Bite also speed up the Goblin Builder, the Research Potion the Goblin Researcher, and helpers are never multiplied by potions. The "Goblin potion" switch is gone.
- Unknown items show as `New building`, `New squad`, `New spell` and so on with a matching icon, instead of `Unknown (1000123)` and initials.
- Smaller widgets: rows shrink when the widget is resized below its normal size, and a very small widget shows one line per section with the next finish (#1).
- Potion, Bite and Soup buttons have bigger, fixed tap areas.
- App data is no longer included in Android backups or device-to-device transfers. It stays on your phone.

### Fixed

- Research and pet potions running in the game were ignored. The app now reads them from the export, like the builder potion.
- Fixed a crash, "Broadcast already finished", on some phones (seen on vivo, Android 12) when the widget took too long to refresh (#7).
- Widget taps, especially on the Bite button, were sometimes ignored.
- A helper export without `helper_cooldown` (the Prospector) no longer breaks the helper timing.

## [1.0.2] - 2026-11-03

### Fixed

- Fixed a crash at start-up on Android 10 that affected 1.0 and 1.0.1. It came from code optimization in the release build.

### Changed

- Release builds no longer use code shrinking or optimization, so the app runs reliably across phones and Android versions. The APK is larger as a result, about 9 MB instead of about 2 MB.

## 1.0.1 - 2026-11-03

### Added

- Crash reporting that stays on the phone: a crash screen, and a **Last crash** section in the app with Copy, Show and Clear.
- A notification that opens the crash screen when the app crashes in the background.

## 1.0 - 2026-11-03

First release.

### Added

- Home screen widget with builder, laboratory and pet house timers, live countdowns and progress bars.
- Sync from the game's village data export through the clipboard.
- Finish times that include Builder's Apprentice and Lab Assistant sessions, potions and Builder Bites.
- Support for the event Goblin Builder.
- Notifications when a builder, the lab or the pet house is free.
- Settings for boost strength, helper savings, helper interval and builder count.

[1.2.0]: https://github.com/Kuswaa/clash-timers/releases/tag/v1.2.0
[1.1.0]: https://github.com/Kuswaa/clash-timers/releases/tag/v1.1.0
[1.0.2]: https://github.com/Kuswaa/clash-timers/releases/tag/v1.0.2
