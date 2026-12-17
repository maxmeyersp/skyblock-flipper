# SkyBlock Flipper

A Fabric mod for **Minecraft 26.2** that helps you make coins on Hypixel SkyBlock:

- **Item values**: every item's description shows what it's worth. Hold Shift for the breakdown.
- **Live flipper**: `/sbflip live on` alerts you when a new underpriced auction appears. Click the alert to open it.
- **Calculator**: a box on the inventory and every menu screen (`5m*3`, `(1.2b-950m)/4`), plus `/calc`.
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
| `/sbflip crafts [n]` | Top `n` crafts by profit. Hover a line for ingredients, cost and unlock requirement. |
| `/sbflip forge [n]` | Top forge recipes. Hover for forge time. |
| `/sbflip ah [n]` | Top auction flips right now. Hover for the maths, click to open. `(!)` means suspiciously cheap. |
| `/sbflip live on` / `off` | Live alerts for newly listed underpriced auctions. `/sbflip live` shows the status. |
| `/sbflip budget 5m` | Most you want to spend (flips and crafts). `0` means no limit. |
| `/sbflip minprofit 200k` | Smallest flip profit in coins. |
| `/sbflip minvalue 1m` | Smallest item value for a flip. |
| `/sbflip minpercent 20` | Smallest flip profit as a percentage of the price. |
| `/sbflip toggle values` / `calculator` / `sound` | Turn item values, the calculator box or the alert sound on or off. |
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
- **Auction items**: the lowest BIN of the same item, plus what its upgrades are worth: enchantments,
  recombobulator, hot and fuming potato books, stars (essence and master stars), reforge stone, gemstones,
  scrolls, drill parts, dyes, skins, pet items and more. Upgrades count for less than their full price where
  buyers usually pay less (for example 85% for enchantments, 80% for a recombobulator).
- **Pets**: the cheapest BIN of the same pet and rarity at the same level or higher.

It is an estimate. Things it does not know about: attributes, cosmetic variants and how fast an item sells.

### Flips

A flip is a BIN auction priced below the item's value. Profit = value, minus AH fees for relisting
(1%/2%/2.5% listing fee and the 1% claim tax above 1M), minus the price. The listing is never compared with
itself, and at least 5 other copies must be listed (`flipMinListings` in the config file).

### Live flipper speed

Hypixel publishes new auctions once a minute, always on the first page. The mod re-reads that page within
about a second of it changing, so alerts are as fast as the public API allows. Paid flipping services that
run their own servers can still be a little faster.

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
