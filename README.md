# Clash Timers

[![Latest release](https://img.shields.io/github/v/release/Kuswaa/clash-timers)](https://github.com/Kuswaa/clash-timers/releases/latest)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
[![License: MIT](https://img.shields.io/github/license/Kuswaa/clash-timers)](LICENSE)

Home screen widgets for Android that show your Clash of Clans builder, laboratory and pet house timers at a glance, and optionally your war and your Ranked group. The timers work fully offline: no account, no server and no ads. War and Ranked are optional and only use your own Clash of Clans API key.

<p align="center">
  <img src="docs/screenshots/hero.png" alt="The Clash Timers widget showing builder, lab and pet upgrades with live countdowns" width="420">
</p>

> This is an unofficial fan project and is not endorsed by Supercell. See the [disclaimer](#disclaimer).

## Features

- **Every timer in one widget:** all your builders, the Goblin Builder and Goblin Researcher during events, the laboratory and the pet house, with progress bars and icons.
- **Live countdowns or finish times:** times tick every second on the home screen, without opening the app. In Settings you can show the finish time instead (`Thu 18:36`), or both (`1d 4h · Thu 18:36`).
- **Real finish times:** the in-game timer ignores helpers you haven't used yet. Clash Timers includes the coming Builder's Apprentice and Lab Assistant sessions, so you see when an upgrade will really finish.
- **Potions and snacks:** tap to add a Builder Potion, Research Potion, Pet Potion, Builder Bite or Study Soup, and every countdown updates straight away. Boosts stack the same way they do in the game. Tap `−` to undo. Potions running in the game are picked up from the export.
- **Helpers:** tap `+` on a row to put the Apprentice or Lab Assistant on that upgrade. The bottom line shows what each helper is doing, its cooldown, or that it's ready again.
- **Notifications:** get told the moment a builder, the lab or the pet house is free, or a helper is ready. With an API key, a reminder two hours before a war ends if you still have attacks. Tapping the notification opens Clash of Clans.
- **Sync from the game:** add the **Clash Sync** tile to Quick Settings, then copy the data in Clash, pull down the notification shade and tap the tile.
- **Several villages:** each village is saved separately, so syncing a second account doesn't overwrite the first. Tap the name on a widget to switch it to another village, or to `auto` (the village you synced last). Each widget remembers its choice.
- **New game items:** things from a game update that the app doesn't know yet show as `New building`, `New squad` and so on. In the app's **Unknown items** section you can give them a name and an image.
- **War widget** (optional, needs your API key): your clan's war or the day's Clan War League war, with both scores, time left, your attacks with their stars and destruction, your CWL stars this season (`Season 12/12`), and how many attacks each clan has used.
- **Ranked widget** (optional, needs your API key): your league, your rank in this week's group (`#8 of 100`) with a mark for the promotion, stay or demotion zone, your trophies from attacks and defenses, defenses by stars, your last battles and the time left in the Ranked week. Ties are ordered the way the game orders them.
- **More widgets:** besides the full timer widget, the picker has *Builders only*, *Lab & Pets*, *Next free builder* (1×1), *War*, *Ranked* and *Everything* (the timers, war and ranked stacked in one tall widget).
- **Any size:** every widget fits every size, from 1×1 (the next countdown, your war score or your rank) to a full screen. Shorter widgets use slimmer rows before they leave anything out.
- **Your look:** dark, light or follow the system, background opacity, and three text sizes.
- **Adjustable:** if Supercell rebalances something, you can change potion strength, helper savings, the helper interval and the builder count in Settings.

<p align="center">
  <img src="docs/screenshots/everything.png" alt="The Everything widget: builder, lab and pet timers, a Clan War League war with scores and attacks, and the Ranked group with rank, trophies and last battles" width="420">
</p>

<p align="center">
  <img src="docs/screenshots/potion-active.png" alt="The widget with a Builder Potion running: the potion button shows the time left and the builder countdowns are shorter" width="420">
</p>

## Install

Clash Timers isn't on the Play Store, so you install the APK yourself.

1. On your phone, download `ClashTimers-<version>.apk` from the [latest release](https://github.com/Kuswaa/clash-timers/releases/latest).
2. Open the file. If Android asks, allow installs from your browser or file manager.
3. Optional: compare the file's SHA-256 checksum with the one in the release notes.

Requires Android 8.0 or newer.

## Setup

1. **Open the app once.** It asks for the name to show on the widget. If you skip this, it shows "Chief".
2. **Add the widget.** Long-press your home screen, choose **Widgets**, find **Clash Timers** and place it. The default size is 4×5.
3. **Sync your village.** In Clash of Clans, go to **Settings → Data Export → Copy**. Go back to your home screen and tap **Sync** on the widget.
4. **Allow notifications** if you want finish alerts. You can turn them on under **Settings → Notifications** in the app.
5. **Optional: add the Clash Sync tile.** Pull down the notification shade, edit the Quick Settings tiles and drag **Clash Sync** in. Then you can sync without leaving the game.
6. **Optional: war and ranked data.** These widgets need your own free Clash of Clans API key. The app's **Online** tab walks you through it:
   1. Create an account at [developer.clashofclans.com](https://developer.clashofclans.com) (separate from your game account) and sign in.
   2. Open **My Account → Create New Key**. Any name and description.
   3. Under allowed IP addresses, enter `45.79.218.79`. That's the [RoyaleAPI proxy](https://docs.royaleapi.com/proxy.html) the app uses, because a phone's own IP address keeps changing.
   4. Open the key, copy the long token and paste it in the **Online** tab.

   The data refreshes every 15, 30 or 60 minutes (your choice), when you open the app, and when the screen comes on after the data is due. Tap a War or Ranked widget to refresh it now.

### Battery and auto-start

Many phones stop background apps to save battery, which can make notifications arrive late or stop after a reboot. To prevent that, open the app, go to **Settings → App settings (battery, auto-start)**, and then:

- Set battery use to **Unrestricted** (some phones call it **No restrictions**).
- Turn on **Auto-start** if your phone has it. Tecno, Infinix, Xiaomi, Oppo, Vivo and others often do.

## How sync works

The game doesn't offer a live connection, so the widget works from the **village data export** you copy in the game.

1. **Copy:** the export is a block of text the game puts on your clipboard. It lists your upgrades and how much time each had left when you copied it.
2. **Sync:** when you tap Sync (on the widget, the Clash Sync tile or in the app), the app reads the clipboard once, checks that it's a village export and saves the timers under that village's tag. It doesn't read the clipboard at any other time. Android 12 and newer may show a "pasted from clipboard" message, which is normal.
3. **Countdown:** the export records when it was copied, so timers stay correct even if you sync a while later. From then on the app works out the remaining time on the phone.

Sync again whenever you start a new upgrade or change something in the game. The widget can't see the game by itself.

## Privacy

**The timers never use the internet.** Since 1.2 the app has the internet permission, for one optional feature: if you paste your own Clash of Clans API key in the app, it fetches war and ranked data for your saved villages.

- Without a key, the app makes no network requests at all and schedules no background refresh.
- With a key, requests go only to the [RoyaleAPI proxy](https://docs.royaleapi.com/proxy.html) (`cocproxy.royaleapi.dev`), which passes them on to Supercell's official API. The app sends your key and the tags it looks up (your villages, their clans and Ranked groups, and players level with you on trophies, to order a tie), nothing else. There's no server of ours.
- The Ranked widget's league icon is downloaded once per league from Supercell's image server (`api-assets.clashofclans.com`, the address the API gives) and kept on the phone. That request carries no key or tag.
- Your key is stored only in the app's private storage and never written to the log. "Remove key" deletes it.
- There's no account, analytics, ads or tracking.
- It only reads the clipboard when you tap Sync.
- Your village data, settings and the names and images you add are stored in the app's private storage on your phone.
- Crash reports stay on your phone too. You choose whether to copy one and share it.
- The app opts out of Android backups and device-to-device transfers, so its data isn't copied to Google or to a new phone.

| Permission | Why it's needed |
|---|---|
| Exact alarms (`USE_EXACT_ALARM`, `SCHEDULE_EXACT_ALARM`) | Update the widget at the exact moment a timer finishes |
| Notifications (`POST_NOTIFICATIONS`) | Tell you when a builder, the lab or the pet house is free, or a helper is ready; with an API key, remind you of unused war attacks |
| Run at startup (`RECEIVE_BOOT_COMPLETED`) | Set the alarms again after a reboot |
| Internet (`INTERNET`) | Only with your own API key: war and ranked data from Supercell's API |

## FAQ

**Why does the widget show a shorter time than the game?**
The game's timer doesn't count helper sessions that haven't happened yet. The widget does, so it shows the predicted finish. The next helper session is exact. Later ones are a best case, because a session only starts once you're in the game. Each sync corrects the prediction.

**Sync failed. What should I do?**
Copy the data again in the game (**Settings → Data Export → Copy**) and tap Sync straight away. Sync fails if the clipboard holds something else, or if the export is older than the one already saved.

**The widget's countdowns don't tick on my launcher.**
Some launchers don't draw live countdowns properly. Turn off **Live seconds countdown** in the app and the widget shows times like `1d 20h` instead.

**Notifications arrive late or not at all.**
Follow the [battery and auto-start](#battery-and-auto-start) steps, and check that notifications are on in the app's Settings.

**A row says `New building` or `New squad`.**
That's something new from a game update which the app doesn't have a name for yet. Open the app's **Unknown items** section: you can type its name and pick an image for it there, and the widget uses them straight away. It would also help if you [open an issue](https://github.com/Kuswaa/clash-timers/issues/new/choose) with the number shown there, so the next version knows it.

**I play two accounts.**
Each village is saved separately, and notifications keep coming for both. A widget shows the village you synced last, unless you tap its name to pin it to one. So you can have one widget per account.

**My Ranked rank is different from the game's.**
The widget's data is from the time shown in its footer (`updated 20:12`). Tap the widget to refresh it. When players are level on trophies, the game puts the one with the higher average destruction per attack first. The app looks that up in the tied players' battle logs too. If the API can't settle a tie, the widget shows a range, like `#13–14`.

**War or Ranked shows old data.**
Check the time in the footer. If it's well past your refresh interval, your phone is probably holding the app back in the background: follow the [battery and auto-start](#battery-and-auto-start) steps. The widget also refreshes itself the next time the screen comes on after the data is due.

**Is my API key safe?**
It stays in the app's private storage, is never logged, and is only sent to the RoyaleAPI proxy, which forwards requests to Supercell. The key only reads public game data and is tied to the proxy's IP address. You can delete it on the developer site at any time.

**Does it support the Builder Base?**
No, only the home village.

**Can this get my account banned?**
The app doesn't connect to the game or change it, and it doesn't automate anything. It only reads the text that the game's own export button copies. It's still an unofficial app, and Supercell's rules are theirs to decide.

**The app crashed. How do I report it?**
Open the app, find **Last crash**, tap **Copy** and paste the report into a [bug report](https://github.com/Kuswaa/clash-timers/issues/new/choose).

## Building from source

You'll need:

- [Android Studio](https://developer.android.com/studio), or the Android SDK with platform 37 installed.
- JDK 25. Android Studio's bundled JDK works, and Gradle downloads one if it can't find it.

Android Studio finds the SDK by itself. If you only use the command line, set `ANDROID_HOME` to your SDK folder first.

```sh
git clone https://github.com/Kuswaa/clash-timers.git
cd clash-timers
./gradlew :app:testDebugUnitTest   # run the unit tests
./gradlew assembleDebug            # debug build you can install right away
```

### Release build

```sh
./gradlew assembleRelease
```

Android only installs signed APKs. Without a keystore this produces `app-release-unsigned.apk`, so create your own:

```sh
keytool -genkeypair -v -keystore my-release.jks -alias mykey -keyalg RSA -keysize 4096 -validity 18250
```

Then put its details in `~/.android-signing/clashtimers/keystore.properties`:

```properties
storeFile=/absolute/path/to/my-release.jks
storePassword=your-store-password
keyAlias=mykey
keyPassword=your-key-password
```

To keep this file somewhere else, pass `-PclashtimersSigning=/path/to/keystore.properties`. Never commit your keystore or this file.

The signed APK is written to `app/build/outputs/apk/release/`. Android won't install it over the official release because the signatures differ, so uninstall that version first.

### Project layout

| Path | Contents |
|---|---|
| `app/src/main/java/.../core` | Export parser, timer engine and widget model (plain Kotlin, unit tested) |
| `app/src/main/java/.../widget` | The RemoteViews widget |
| `app/src/main/java/.../sync` | Reading the clipboard and saving the result |
| `app/src/main/java/.../online` | Optional API client, refresh, War and Ranked data |
| `app/src/test/screenshots` | Screenshot tests of every widget at every size |
| `app/src/test/resources/fixtures` | Anonymized village exports and API responses used by the tests |
| `tools/` | Node scripts that regenerate the names, upgrade times and icons from [clash-of-clans-data](https://github.com/chiefpansancolt/clash-of-clans-data) |

This is a solo project, so pull requests aren't accepted, but bug reports and ideas are very welcome. See [CONTRIBUTING.md](CONTRIBUTING.md).

## License

The code is under the [MIT License](LICENSE). That doesn't cover the game art and data, or the font. See [NOTICE](NOTICE) for details.

## Disclaimer

This material is unofficial and is not endorsed by Supercell. For more information see Supercell's Fan Content Policy: [www.supercell.com/fan-content-policy](https://www.supercell.com/fan-content-policy).

Clash of Clans names and images are the property of Supercell.
