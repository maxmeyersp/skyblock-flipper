# SkyBlock Flipper

A Fabric mod for **Minecraft 26.2** that helps you make coins on Hypixel SkyBlock:

- **Menu**: press **K** (or `/sbflip`) for the main menu. It has two sections side by side: **$$$** (flipping,
  values, calculator) and **QoL** (look, feel and performance), with the update button underneath.
- **QoL**: item physics (Normal, Still or Physics), a swing speed slider, an FOV slider and FPS boost.
- **Item values**: every item's description shows what it's worth. Hold Shift for the breakdown.
- **Sales and price change**: auction items also show how many sold in 30 days and how the price moved
  over the last day, week and month.
- **Auction page highlights**: while you browse the auction house, underpriced Buy It Now listings get a green frame.
- **Live flipper**: `/sbflip live on` alerts you when a new underpriced auction appears. Click the alert,
  or press **H**, to open it.
- **Calculator**: a box at the middle right of the inventory, trade, Bazaar and auction menus and price signs (`5m*3`, `(1.2b-950m)/4`), plus `/calc`.
- **FPS boost**: one switch for the fastest video settings.
- `/sbflip crafts` and `/sbflip forge` show the most profitable crafts and forge recipes.
- `/sbflip ah` lists the best BIN flips on the auction house right now.

It works in **Lunar Client** (Lunar loads Fabric mods on 1.16.5 and newer) and in the normal Fabric launcher.

## Is it allowed on Hypixel?

The mod only **reads public prices and shows them to you**. It never buys, bids, clicks or sends anything to Hypixel
for you. Automating actions (auto-buy, macros) is against Hypixel's rules, so the mod doesn't do that.
Hypixel's [Allowed Modifications](https://support.hypixel.net/hc/en-us/articles/6472550754962) page doesn't name price
helper mods, so like Skyblocker, NEU and similar mods, this is a "use at your own risk" mod. It is built to stay on
the safe side.

## Install it in Lunar Client

1. In the Lunar launcher, open the modpack import screen (**Import from Filesystem**).
2. Paste this link into the box at the bottom and press **Import**:
   `https://github.com/maxmeyersp/skyblock-flipper/releases/latest/download/skyblock-flipper.mrpack`
   (or download that file and use **Open File**).
3. Launch the new **SkyBlock Flipper** profile, join Hypixel, and type `/sbflip`.

The pack is Fabric 26.2 with this mod and Fabric API. In other launchers, put the `.jar` from the
[Releases page](https://github.com/maxmeyersp/skyblock-flipper/releases/latest) in your Fabric 26.2 mods folder.

## Updates

You only install the mod by hand once. After that, when a new version is out, the mod tells you in chat the first time
you join a server. Click **[Click to update]** (or type `/sbflip update`), then close and reopen the game.
The new jar replaces the old one in your mods folder once the game has closed.

If that ever fails (for example if Lunar moved the file), `/sbflip update` gives you a link to download it by hand.
To turn the chat notice off, set `"checkForUpdates": false` in `config/sbflipper.json`.

### Publishing a new version (for developers)

1. Raise `version` in `gradle.properties`.
2. Add a `## <version>` section to `CHANGELOG.md`. This text is shown in-game.
3. Push to `main`. The `release` GitHub Action builds, tests and publishes the release.

## Commands

| Command | What it does |
| --- | --- |
| `/sbflip` or the **K** key | Open the menu. Change the key under Options > Controls > Key Binds. |
| `/sbflip help` | List every command. |
| `/sbflip fps on` / `off` | FPS boost: fastest video settings; `off` puts yours back. |
| `/sbflip crafts [n]` | Top `n` crafts by profit. Hover a line for ingredients, cost and unlock requirement. |
| `/sbflip forge [n]` | Top forge recipes. Hover for forge time. |
| `/sbflip ah [n]` | Top auction flips right now. Hover for the maths, click to open. `(!)` means suspiciously cheap. |
| `/sbflip live on` / `off` | Live alerts for newly listed underpriced auctions. `/sbflip live` shows the status. |
| `/sbflip budget 5m` | Most you want to spend (flips and crafts). `0` means no limit. |
| `/sbflip minprofit 200k` | Smallest flip profit in coins. |
| `/sbflip minvalue 1m` | Smallest item value for a flip. |
| `/sbflip minpercent 20` | Smallest flip profit as a percentage of the price. |
| `/sbflip minsold 30` | Live alerts only for items that sold at least this many times in 30 days. `0` means any. |
| The **H** key | Open the newest live flip (same as clicking its alert). Change it under Key Binds. |
| `/sbflip toggle values` / `calculator` / `sound` / `sold` / `change` / `highlights` | Turn a feature on or off. |
| `/sbflip settings` | Show your current settings. |
| `/calc 5m*3` | Calculator in chat. |
| `/sbflip refresh` | Throw away cached prices and recipes. |
| `/sbflip version` | Show your version and check for a newer one. |
| `/sbflip update` | Download the newest version; it installs when you restart. |

Settings are saved in `.minecraft/config/sbflipper.json`.

## How the numbers are worked out

- **Prices** come from Hypixel's public API (Bazaar, active auctions, NPC prices). No API key is needed.
  They are only downloaded while you are on Hypixel.
- **Recipes and reforge stones** come from the community
  [NotEnoughUpdates item repo](https://github.com/NotEnoughUpdates/NotEnoughUpdates-REPO) (downloaded once a day).

### Item value

- **Bazaar items**: the Bazaar insta-sell price (the buy price is shown underneath).
- **NPC-only items**: the NPC sell price. It is also used when an NPC pays more than the market.
- **Auction items**: the market price of copies like yours, not what it would cost to craft
  (hold Shift on an item to see both numbers and how close the copies are):
  1. Every current Buy It Now listing and every recent sale of the same item is compared with yours, upgrade
     by upgrade: recombobulator, each enchantment and its level (ultimate ones too), stars, hot and fuming
     potato books, gemstones, scrolls, reforge stone, runes, drill parts, dyes, skins, pet level, pet item,
     and traits such as shiny, a candied pet, a New Year Cake's year or what was paid for a Midas weapon.
  2. **Similar sold**: the average sold price of the most similar copies sold in the last 30 days. Newer
     sales count more, and odd prices (gifts for a few coins, wild overpays) are left out.
  3. **Lowest similar BIN**: the cheapest of the most similar listings. "Most similar" means the same
     upgrades when such copies exist, otherwise the closest ones.
  4. How much a difference matters is learned from the item's own sales. Example: an Etherwarp on an Aspect
     of the Void adds about 20M, whatever its parts cost. If the closest copies still differ from yours, their
     price is corrected for just that difference, at the rate upgrades really fetch on that item.

  The value is the two averaged, each weighted by how close its copies are; sold prices count twice as much
  as asking prices. It is never above the cheapest listing that is at least as good as yours, because that
  one sells first. With nothing listed, the sold average is used; before the sales have loaded, the lowest
  similar BIN is used.

  Checked against about 1,300 real sales of nine items (each priced as if unsold, then compared with what it
  really sold for), the typical error was about 1% to 13% depending on the item, against 3% to 34% for "plain price plus upgrades".
- **Pets**: compared by rarity, level, held item, skin and whether candy was used.

It is an estimate. Things it does not know about: attributes, cosmetic variants and how fast an item sells.

### Sold in 30 days and price change

These lines appear only on auction house items (not Bazaar or NPC items).

- Hypixel's API only shows the last minute of sales, so the sales history comes from
  [Coflnet's SkyBlock data](https://sky.coflnet.com/data). Thank you to Coflnet for the free API.
  The mod asks for one thing at a time, on average less than once a second, and keeps each answer for 30 minutes.
  An item you hover costs three lookups: the month and week price history, and the item's last 400 sales
  with their upgrades (about 150 KB for a busy item).
- **Sold in 30 days** is the number of auctions of that item that sold in the last 30 days.
- **Price change** is shown as `(day, week, month)`: how far the average sale price is now from what it was
  one day, one week and one month ago. Green means it went up since then, red means it went down. "Now" is
  the average of the last 24 hours of sales. `?` means there were no sales to compare with.

### Auction page highlights

While any auction house page is open, each Buy It Now listing on it is priced as soon as it appears. Listings
that pass your flip filters (min profit, min percent, min value, max price) get a green frame, and a line above
the menu says how many there are. Hover a listing for "Flip: +profit (percent)". The listing is never compared
with itself. This only marks what is already on your screen: you still click and buy yourself.

### QoL: item physics, swing speed, FOV

- **Item physics**: how dropped items look. Normal is Minecraft's bobbing and spinning, Still makes items sit
  still on the ground, Physics makes them tumble while falling and lie flat once they land.
- **Swing speed**: how fast your arm swings, from 0.25x to 4x. It only changes the animation, never how fast
  you actually attack or mine. A switch keeps your chosen speed under Haste or Mining Fatigue.
- **FOV**: the same field of view setting as in Minecraft's options, 30 to 110.

### FPS boost

FPS boost sets the game's own video settings to their fastest values: fewer particles, no clouds, entity
shadows or smooth lighting, no biome blending or menu blur, render distance at most 8, shorter entity
distance, no VSync and no FPS cap. Switching it off restores what you had. It does not replace a rendering
mod such as Sodium, which Lunar Client already includes.

### Flips

A flip is a BIN auction priced below the item's value. Profit = value, minus AH fees for relisting
(1%/2%/2.5% listing fee and the 1% claim tax above 1M), minus the price. The listing is never compared with
itself, and at least 5 other copies must be listed (`flipMinListings` in the config file). The value is the
same estimate as in item descriptions.

### Live flipper speed

Hypixel publishes new auctions once a minute, always on the first page. Around the moment the next update
is due the mod asks "has it changed?" four times a second (an unchanged answer is a few hundred bytes), so
alerts arrive within about a quarter of a second of the public API showing the auction. Press **H** to open
the newest alert without reaching for the mouse. Paid flipping services that see auctions before the public
API does can still be faster.

Before an alert goes out, the candidate is checked against what copies like it really sold for. Those
sales are usually already in memory; for a new item it takes one quick lookup (well under a second), and
if that takes longer than 2.5 seconds the alert goes out anyway, based on the lowest similar BIN.

The **sells well** filter (`Min sold / 30 days` in the menu) holds an alert back unless the item sold that
often in the last 30 days.

### Data use

While you are on Hypixel the mod downloads about 1 MB a minute, plus the whole auction house (about 55 MB)
every 15 minutes (`fullScanMinutes` in the config file).

### Limits to know about

- Always look at the auction before you buy. The estimate can be wrong, and prices move.
- Some recipes need collection or HOTM unlocks; the hover text shows what NEU lists.

## Build it yourself

You need **Java 25** (for example from [Adoptium](https://adoptium.net/)).

```sh
./gradlew build        # Windows: gradlew.bat build
```

The mod is written to `build/libs/skyblock-flipper-<version>.jar` (use the one without `-sources`).

- `./gradlew test` runs the unit tests.
- `SBFLIP_LIVE=1 ./gradlew test` also runs a test against the live Hypixel API and prints the current top crafts and flips.
- `./gradlew runClient` starts Minecraft with the mod for testing.
- `./gradlew runClientGameTest` starts a real client, opens a world and checks item values, the calculator and
  the commands automatically. Screenshots go to `build/run/clientGameTest/screenshots`.

### Code layout

- `src/main/java/com/sbflipper/core`: price logic with no Minecraft code (API download, NBT reader, craft and flip maths).
- `src/client/java/com/sbflipper/client`: everything that touches the game: commands, item descriptions,
  the calculator box and flip alerts.
- `src/gametest`: the automated in-game test.

Minecraft 26.x is not obfuscated, so the code uses Mojang's own class names with the `net.fabricmc.fabric-loom` Gradle plugin.
