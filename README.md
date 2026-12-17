# SkyBlock Flipper

A Fabric mod for **Minecraft 26.2** that helps you make coins on Hypixel SkyBlock:

- `/sbflip crafts` shows the most profitable crafts at current Bazaar and Auction House prices.
- `/sbflip forge` does the same for Dwarven Forge recipes.
- `/sbflip ah` finds BIN auctions listed well below the next cheapest copy. Click **[OPEN]** to open the auction.

It works in **Lunar Client** (Lunar loads Fabric mods on 1.16.5 and newer) and in the normal Fabric launcher.

## Is it allowed on Hypixel?

The mod only **reads public prices and shows them in chat**. It never buys, bids, clicks or sends anything to Hypixel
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
| `/sbflip forge [n]` | Top forge recipes. Hover for forge time and profit per hour. |
| `/sbflip ah [n]` | Top auction flips. Click a line to open the auction. `(!)` means suspiciously cheap. |
| `/sbflip budget 5m` | Most you want to spend (applies to flips and crafts). `0` means no limit. |
| `/sbflip minprofit 200k` | Smallest flip profit to show. |
| `/sbflip refresh` | Throw away cached prices and recipes. |
| `/sbflip version` | Show your version and check for a newer one. |
| `/sbflip update` | Download the newest version; it installs when you restart. |

Settings are saved in `.minecraft/config/sbflipper.json`.

## How the numbers are worked out

- **Prices** come from Hypixel's public API (Bazaar and active auctions). They update about once a minute.
- **Recipes** come from the community [NotEnoughUpdates item repo](https://github.com/NotEnoughUpdates/NotEnoughUpdates-REPO)
  (downloaded once a day, about 12 MB), because Hypixel's API has no recipes.
- **Craft cost** = buying every ingredient instantly (Bazaar insta-buy, or the cheapest BIN for AH-only items).
- **Craft value** = insta-selling on the Bazaar minus 1.25% tax, or the cheapest BIN minus AH listing fee and claim tax.
  Items that barely sell on the Bazaar (under 20M coins a week) are hidden.
- **Flips** compare the cheapest BIN with the next cheapest BIN of the same item. Recombobulated and starred copies are
  counted as different items, and at least 5 copies must be listed. Fees taken into account: 1%/2%/2.5% BIN listing fee and the
  1% claim tax above 1M.

### Limits to know about

- Enchantments, reforges, gemstones, hot potato books and pet levels are not compared, so a "flip" can just be a
  worse copy of the item. Always look at the auction before you buy.
- Prices are up to a minute old, so fast flipping mods may get to the best flips first.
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

### Code layout

- `src/main/java/com/sbflipper/core`: price logic with no Minecraft code (API download, NBT reader, craft and flip maths).
- `src/client/java/com/sbflipper/client/SbFlipperClient.java`: the `/sbflip` command and chat output.

Minecraft 26.x is not obfuscated, so the code uses Mojang's own class names with the `net.fabricmc.fabric-loom` Gradle plugin.
