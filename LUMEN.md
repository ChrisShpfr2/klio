# Klio (formerly Lumen TV)

> **Name and logo:** the app is called **Klio**. Icons are generated from the red logo by a script (full-bleed square
> icon for Fire TV, which shows sideloaded apps' square icon rather than the banner; 640×360 banner for Android TV;
> `drawable-nodpi/klio_logo.png` plain for menus, `klio_logo_glow.png` with the halo for the welcome screen). The code
> keeps its `lumen` package and the app id `app.lumentv.tv`, so updates install over the old app.

Klio is SmartTube with a new interface: three designs built after your screenshots, picked in Settings → Design.
SmartTube's engine stays underneath: its YouTube service, sign-in with a TV code, player, SponsorBlock, DeArrow, quality
and speed settings, subtitles, remote control and all its settings pages.

## Designs

| Design | Logic |
|---|---|
| **Glass Hero** (default) | Glass sidebar over a full-bleed hero that follows the video you're on; greeting and Continue watching; going down into the rows swaps the sidebar for a glass top tab bar (Home / Shorts / Subscriptions / You), Back returns to the hero; Explore hub with chips, category tiles and Your Mix; Side Peek player (Up Next beside the video). |
| **Cinematic** | Slim sidebar plus top tabs (For you / Live / Subscriptions / Library) switched in place; a hero that rotates through five picks with dots and Play now; Live from your subscriptions first; scrolling trades the sidebar for a compact top bar; You page with greeting, Continue watching and four big buttons. |
| **Neon Live** | Sidebar with Live, Subscriptions, Shorts, Explore, Library, Search; "Picked for you 🔥" with one large card; LIVE FROM YOUR SUBSCRIPTIONS with viewer counts; a live hub; subscriptions with channel bubbles and All / Videos / Live / Shorts filters; glowing gradient focus. |
| **Orbit** (new) | No sidebar: a floating glass tab bar (switches as you land on a tab); a big top shelf showing the video you're on (title, numbers, Play, Channel); clean poster cards whose title appears on the one you're on. |
| **Studio** (new) | An icon rail; Home split into a section list (For You, Continue, Live, Trending… in your order) and a preview of the selected video above a three-column gallery. |
| **Classic** | SmartTube's original interface. |

Everywhere: views on the cards, 👁 views · 👍 likes · 👎 dislikes for the selected video (likes and dislikes from Return
YouTube Dislike), and the same in the player.

## New features (not in SmartTube)

- **10 moods** (Settings → Design & mood, or the Mood tile in quick settings): Midnight Violet, Crimson Cinema, Neon
  Nights, Ocean Deep, Forest Mist, Sunset Ember, Arctic Frost, Mono Noir, Royal Gold, Sakura — a whole palette over any
  design.
- **"Who's watching?"** at start (your accounts as profiles, Add profile, No account) and a **profile switcher** on the
  account picture at the top right (also in quick settings).
- **Better For You**: YouTube's Home re-ranked with your history — channels you watch rank higher, fresh uploads,
  agreement between sources, variety (max two per channel), nothing you've already seen — plus "Because you watched …"
  rows from YouTube's related videos. (Settings → Home screen → For You is made by: Lumen / YouTube's only.)
- **Search** as a gallery with YouTube's filters (Videos, Channels, Playlists, Live, Today, This week, Most viewed,
  Newest, Over 20 min, 4K), channels on top, recent searches, more as you scroll, watched videos left out. Works with the
  Fire TV keyboard's Next key.
- **Explore**: Discover (Trending now, category tiles, mood mixes, a row per category) and 16 categories as galleries.
  Trending is built from YouTube's category feeds (YouTube retired its Trending page), ranked by views per hour.
- **Channel page**: subscribers, average views, top video, upload rhythm; tabs Home, Latest, Most popular, Shorts, Live,
  Playlists. Every channel SmartTube would open (menus, the player's "More from this channel") opens here.
- **Watch history**: Lumen records every video you play (YouTube's history fills in only when it isn't paused for your
  account); History page with Everything / Watched in Lumen / YouTube history.
- **Brightness for the whole TV**: quick settings → "Brightness for the whole TV" dims every app (Fire OS doesn't let
  apps add to its own quick settings). Needs "Display over other apps" (on Fire TV:
  `adb shell appops set app.lumentv.tv SYSTEM_ALERT_WINDOW allow`).
- **Up goes row by row** to the top before reaching the top tabs; every design's sidebar lists every page (Explore, Live,
  Library and History included) and follows Settings → Navigation.

- **Search by voice, dictated live**: the mic shows your words as you speak (Android TV / Google TV). On Fire TV, select
  the search field and hold the remote's voice button: Fire OS types what you say.
- **Side Peek player**: Up Next on the right while the controls show. Press right to go into it, OK to play, left to go back.
- **Explore hub**: Music, Gaming, Live, Travel, Fitness, Beauty, Cooking, News, Sports and Trending, with a picture from each.
- **Relax mode**: Relax / Sleep / Focus music that stops by itself after 30 / 60 / 90 minutes.
- **Live from your subscriptions**: who is streaming now, at the top.
- **Channel bubbles**: your channels as round pictures, with LIVE under those streaming.
- **Rotating hero** (Cinematic) and a **hero that follows focus** (Glass).
- **Time-of-day greeting** with your name.
- **Home that's never empty**: signed out, Home falls back to Trending, then Music.
- **Design switcher** in Settings, with no restart needed.
- **Quick settings, like Apple TV's Control Center** — press the remote's ≡ (Menu) button anywhere, in the menus or
  over a playing video: Brightness and Night tint sliders (◀ ▶ to adjust), Subtitles Off / Deutsch / English / Español,
  **AI subtitles** (YouTube's auto-generated captions, machine-translated into the language you pick when the video has
  none), Sleep timer (15 / 30 / 60 / 90 min), Design and Player settings. ≡ or Back closes it. Your subtitle language is
  applied again on each new video.
- **Menus that follow you**: the sidebar and the top tabs open a page as you land on it (no OK needed; pause a moment
  on an entry). Left at the left edge of any row brings the sidebar back, on the page you're on. (Settings → Navigation
  turns this off.)
- **Liquid glass player**: SmartTube's controls on a floating glass bar, Up Next above it (◀ ▶ on the seek bar always
  seek), and the panel steps aside when you go down into the suggestions.
- **Smoother on slow TVs**: pictures decode straight into GPU memory, backgrounds are cached, the sidebar no longer
  re-lays out the screen while scrolling, the background waits until the remote rests. Settings → What's shown → HD
  pictures / Animations off for the slowest TVs.
- **Remotes without ≡**: Quick settings is also at the bottom of the sidebar and the ⚙︎ sliders button in the top bar
  (Info / Guide keys open it too).
- **HD pictures**: the hero and big cards load the full-HD thumbnail (maxres → hq720 → sd), falling back when missing.
- **Settings without limits**: Design, Look, Cards, Home screen (hero on/off, size, what it shows, stats, Play now,
  greeting, row titles, videos per row, row spacing, See all, top-bar buttons), Home rows (OK, then ▲ ▼ move, ◀ ▶
  show/hide — incl. Watch history and Your playlists), What's shown (hide watched, Shorts, live, premieres, short videos,
  blocked words), Navigation, Player, Search & voice, Account, all SmartTube settings, Reset. Rows with ◀ ▶ values
  change only after OK (OK or Back to finish), so ◀ still leads back to the menu.
- **Live from your subscriptions** shows only channels you follow that are live right now; nobody live, no row.

## Install on a Fire TV Stick 4K

1. On the Fire TV: Settings → My Fire TV → Developer options → **Install unknown apps** → turn on **Downloader**.
   (If Developer options is missing: Settings → My Fire TV → About, press OK on the device name 7 times.)
2. Get `LumenTV.apk` onto the Fire TV, either way:
   - With the **Downloader** app: upload the APK somewhere you can link to (e.g. Google Drive with a direct
     link, or your own file share), type the link into Downloader and install.
   - With **adb** from your Mac: Settings → My Fire TV → Developer options → **ADB debugging** on, note the Fire TV's IP
     (Settings → My Fire TV → About → Network), then:
     `adb connect <fire-tv-ip>` and `adb install LumenTV.apk`
3. Open **Lumen TV** from Your Apps (hold Home → Apps if it isn't on the home row).
4. Sign in: You → Sign in shows a code to enter at youtube.com/activate on your phone.

## Build

Needs JDK 17 and the Android SDK (platform 34).

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
./gradlew :smarttubetv:assembleStfdroidRelease
```

APKs: `smarttubetv/build/outputs/apk/stfdroid/release/` (`armeabi-v7a` for Fire TV, `universal` for anything).
The F-Droid flavour is used because it has no Firebase (no reports to SmartTube's servers). Package: `app.lumentv.tv`,
so it installs beside SmartTube. Android 5.0+ (Fire OS 5 and later).

## Added (Klio rename round)
- **Gallery design** (`GalleryDesign.kt`): no rows — top bar, category tabs (All first, then the Home rows that have
  something), filters + Refresh, one 4-wide tile gallery (6 for Shorts). All interleaves the categories (For You ×3,
  Subscriptions ×2, the rest ×1 per turn). Up from any tile → filter bar → tabs → top bar.
- **Filters** (`Filters.kt`, `PageFilter`): type / length / upload date / not watched, on every Home, Explore and
  Subscriptions; applied through `LumenConfig.keep`, so every row and gallery follows. Session-only.
- **Refresh** (Home): reloads YouTube's Home, For You, Shorts and subscriptions; what the last mix showed moves down.
- **Explore engine** (`LumenExplore.kt`): category feed + a "recent" search + a "most viewed this month" search per
  category, ranked by views/hour, freshness and agreement; nothing watched; Shorts separate; ≤2 per channel. Discover
  starts with "New for you" (related to your history, channels you've never watched).
- **Live**: only what's live now; finished streams ("Streamed…", or a live item with a length) go to "Ended".
- **Profiles**: Settings → Profiles → Add another Google account, and per-account "Show on Who's watching?" switches.

## Updates (GitHub)
- Code: private repo `ChrisShpfr2/klio` (branch `main`; local branch `klio`, remote `klio`). Every push to main runs
  `.github/workflows/klio-release.yml`: builds the F-Droid flavour, signs it with the same key as before (secret
  `KLIO_DEBUG_KEYSTORE`), and publishes release `v<versionCode>` with `klio-armeabi-v7a.apk`, `klio-arm64-v8a.apk`,
  `klio-universal.apk`.
- Version code = 3000 + commits on main (same on the Mac and on GitHub); version name = 1.<commits>.
- Klio (`KlioUpdater.kt`) asks GitHub for the latest release on start / return (at most every 3 h), using the read-only
  token baked into GitHub builds (secret `KLIO_UPDATE_TOKEN`, or `~/.config/klio/update_token` for Mac builds),
  downloads the APK for the TV's processor and offers Install now / Later. Settings → About & reset → "Klio 1.x"
  checks by hand.

## Added (Bluetooth / filters / home view / moods)
- **Bluetooth** in both quick-settings panels (`LumenBluetooth.kt`): paired devices with their state; OK connects /
  disconnects (Android's non-public profile connect; falls back to Fire TV's "Controllers & Bluetooth Devices");
  "Pair a new device" opens that screen. Input devices (remotes) are never disconnected from here.
- **Filters** collapsed to Refresh + one "Filters" button; the panel has Type, Length (to over 1 h), Released
  (24 h / week / month / year / over a year), Order (recommended / newest / oldest / most viewed), Watched.
- **Home as Rows / Gallery per design** (Settings → Design & mood → Home as), `LumenConfig.galleryDesigns`.
  The Gallery's category tabs leave out Subscriptions (it's in the top bar).
- **Your own moods**: Settings → Design & mood → Create your own (name, background, two colors from swatches, live
  preview); stored as JSON in `custom_moods`; the ≡ panel's Mood tile cycles through them too.

## Navigation (as YouTube's TV app)
- Each design's main menu is marked `menuEnter(…, nav = true)`: while it has focus the page dims (`leftEdge` draws
  it) and `state.navFocused` is true; `state.focusNav` puts focus there.
- Back: page → menu (on Home: "Press Back again to exit Klio"); menu on another page → Home; menu on Home within 3 s
  of the hint → exit. Channel / playlist pages close first.
- Search: Next (Fire keyboard) searches, closes the keyboard and focuses the first result when it arrives; Back on
  the keyboard (detected via IME insets, `Ime.visible`) leaves the field. The remote's search / mic key (also caught by
  the quick-settings service while Klio is in front) opens search with the keyboard up.
- Recommendations: YouTube's own by default (`recs_v2` = YOUTUBE); Klio's mix is opt-in. Explore keeps YouTube's order.
- Channels open on Latest (newest first). Playlists open in Klio's playlist page (`PlaylistPage.kt`) with Play options
  (order, start, sort, at the end) — the order goes into SmartTube's play queue (`Playlist.instance()`).
- Gallery view in every design keeps the design's own top part (Cinematic hero, Glass greeting, Neon picks, Orbit
  shelf, Studio preview) above the categories and tiles, in one scrolling grid.

## Profiles have their own settings (1.10)

Each profile (Google account, or "No account") has its own Klio: settings, design, moods, playlist options and Klio's
watch history. `ProfileSettings.sync` keeps the files in use for the current profile; switching saves them under the
old profile (`<file>@<profile>`) and loads the new one's, then Klio starts again straight on Home (no "Who's
watching?"). "Who's watching?" and the hidden-accounts list stay the same for the whole TV. The profile dialogs keep
focus inside (◀ on the first profile used to land on the page behind, which made switching back look broken).

## New to you, Explore, no Music

Home's categories gain "New to you" (related to what you watched lately, only from channels you haven't watched) and
"Explore" (YouTube's trending and the main categories taking turns). Music is gone from Home and Explore.

## Player defaults

The original audio (not a dub in the TV's language) and the best quality the TV plays, set once per profile. The
player's settings show one "Audio" choice: Original, or Dubbed and a language this video has. Up Next is under the
video (Down from the controls); Side Peek stays available in Settings.

## BTC price window

Quick settings → BTC price (off until turned on): BTCUSDT.P from Binance's public REST API (1 m klines every 5 s,
24 h change every 30 s), in liquid glass at the top right — over every app through the quick-settings service, else
inside Klio. Size and see-through in Settings → Whole TV. Backs off on HTTP 418/429.

## New designs: Mosaic and Spotlight

Mosaic: categories down the left, a mosaic of tiles where every few a wide one stands out. Spotlight: the picture of
the video you're on fills the screen, Home is one shelf at the bottom, ▲ ▼ change shelf.

## Navigation fixes

Right in a sidebar always reaches the page (its start when nothing is beside the entry). Back in the menu on another
page goes Home with focus where Home starts. Refresh turns its arrow while loading, then says "Updated". Cinematic's
hero picks at random from the whole feed (new picks on Refresh), ◀ ▶ on Play now browse them.

## Navigation and search (1.14)

- Every menu goes round (`loopFocus`): past the last entry of a top bar, sidebar or tab row you're on the first, and
  back. The menu can't be left along its own direction (`focusProperties.exit` = Cancel), so a failed move means
  "at the end".
- Settings → Navigation: the order of the sidebar / top bar (OK, then ▲ ▼), and show or hide each entry.
- Search: the field opens the keyboard only on OK; recent searches always show under it; while typing, suggestions
  show and results load; closing the keyboard puts focus on the first result (the suggestions are one step up).
- The first card of a row or grid grows from its left edge (`GrowFromLeft`), never over the sidebar.
- Picking a design in Settings keeps focus on its card (`DesignFocus`).
- After the player is minimized (picture in picture) focus returns to what you opened (`LastOpened`); quick settings
  get "Back to video"; the BTC window moves below the mini player.

## Dates and progress

- Every card shows when the video came out (`ThumbAge`; from the feed, else the video's page). The line under a card
  shows the channel once, so the date isn't cut off.
- Progress bars, Continue watching, "hide watched" and the playlist's "where I left off" use `LumenData.progress`:
  the furthest of the feed's mark, the position the player saved on this TV, and YouTube's watch history (what you
  watched on YouTube on other devices). Playing a video starts at YouTube's position when it's further along.
- A playlist's "stop at the end" is for that playlist only (the player's own setting comes back in Klio), and Play
  takes the whole playlist, not only the loaded part.
