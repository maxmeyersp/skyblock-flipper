# Changelog

Each `## <version>` section becomes the release notes shown in-game when that version comes out.

## 0.8.2
- Values now know about kill counters (Final Destination armour, Tarantula Helmet, Blood God Crest and
  others) and unlocked gemstone slots. Final Destination values are about twice as close to real sale
  prices.
- Things that multiply an item's price are no longer cut off: a Crown of Avarice full of coins is valued
  about 580M above an empty one.
- Rarely sold items without upgrades (French Bread: listed for 475M, sells for about 230M) get a real sold
  price from five sales on, so their listings stop looking like flips.

## 0.8.1
- Every flip alert shows a risk (low, medium or high), worked out from how widely similar copies' sold
  prices spread. In a week of real flips 3% of the low-risk ones lost money, 11% of medium and 19% of high.
- New option Safe flips only (in the $$$ menu, or /sbflip toggle safe) alerts for low-risk flips only:
  about two thirds as many alerts and a third as many losers. It is off until you turn it on.
- Flip profits in item descriptions now match the alerts.

## 0.8.0
- Fewer fake flips: one seller's joke price (a dragon helmet listed for 3.7B) no longer makes the same
  item at a normal price look like a huge bargain. Every value is now held against a yardstick: what
  a plain copy sells for plus what each upgrade is worth on that item. On today's auction house the
  flips found from listings alone went from about 2,000 to about 800, and the billion-coin ones at the
  top of the list are gone.
- That yardstick comes with the daily weights file, so the flipper has real sold prices for an item
  before it has looked up a single sale. Values that come out more than 1.5 times too high fell from
  11.6% to 6.1% of cases, measured on 52,000 real sales.
- Values follow the market faster: the sold price now comes from the last half day of similar sales when
  there are enough of them, and only reaches back 2 or 10 days for items that sell slowly. A price that
  dropped this morning no longer looks like a bargain against last week's sales.
- Pets are priced by level from what each level really sold for. A level 1 pet is no longer valued
  like a level 100 one.
- Crown of Avarice: priced by the coins it has collected (a full one sells for about twice an empty one).
- Flip profit now uses what an item really resells for, learned from a week of real flips. Items that
  look very cheap resell below their full value. Alerts not yet checked against sold prices are more
  cautious and say so in the hover. AH highlights use the same rule.
- The typical miss of the sold-price estimate fell from 11.3% to 8%.

## 0.7.0
- Upgrade weights: what an upgrade adds now depends on the item it is on. For every item, the weight
  of every upgrade (the share of its cost that buyers really pay for it there) is learned from sold
  auctions. A Recombobulator or an expensive enchantment on a cheap item, or one that doesn't suit it,
  now counts for little. Ultimate enchantments, master stars and the rarity upgrade have weights of
  their own.
- The weights are rebuilt once a day from a rolling window of sold auctions (a week to start with,
  growing to 30 days). The mod only downloads the small finished file once a day and keeps it on disk.
- Hold Shift on an item: each upgrade is listed with its cost and what it is worth on that item.
- A single listing asking more than similar copies sell for no longer pulls the value up.

## 0.6.1
- Swing speed and item physics now work properly on servers: the arm swing is animated smoothly at any
  speed, and dropped items are recognised as lying on the ground even when the server never says so.

## 0.6.0
- Values are now market prices, not craft cost: each auction item is priced from the average sold price
  of the most similar copies sold in the last 30 days and from the lowest BIN of the most similar copies
  listed now. Copies are compared upgrade by upgrade, and what each upgrade is really worth on an item
  is learned from that item's own sales. Hold Shift to see both numbers and how close the match is.
- Live flips are checked against real sold prices before the alert goes out.
- New main menu (K or /sbflip): two sections side by side, $$$ for flipping and coins and QoL for look,
  feel and performance, with Check for updates underneath.
- QoL: item physics (Normal, Still or Physics), a swing speed slider and an FOV slider. FPS boost moved here.

## 0.5.0
- Auction page highlights: while you browse the auction house, underpriced Buy It Now listings get a
  green frame and their description shows "Flip: +profit". You still click and buy yourself.
- Better values: an auction item is now compared with every listing of the same item, upgrade by upgrade,
  and priced from the closest one, from what similar copies sold for this week and month, and from the
  plain price plus upgrades. Hold Shift to see all three.
- Price change replaces volatility: (day, week, month) in percent, green if the price went up, red if down.
- Faster live flips: the mod now checks four times a second when new auctions are due. Press H to open
  the newest flip. New "Min sold / 30 days" filter so alerts are for items that sell.
- New menu: cleaner dark panel with switches and sliders.
- Calculator moved to the middle right of the screen.

## 0.4.0
- Menu: press K (or type /sbflip, or click "SB Flipper" in your inventory) for a menu with every switch
  and drag sliders for the flip filters.
- Sold in 30 days: auction items show how many sold on the auction house in the last month.
- Volatility: auction items show (this week, this month), each from 1 calm to 10 wild. A week far above
  the month is flagged as a possible manipulation. Both lines can be switched off in the menu.
- Calculator: also on the sign screens where you type a price, as well as trade, Bazaar and AH menus.
- FPS boost: one switch for the fastest video settings; switching it off puts your old ones back.

## 0.3.0
- Item values: every SkyBlock item's description now shows "Value:". Bazaar items use the Bazaar price,
  NPC-only items the NPC sell price, and auction items an estimate (lowest BIN plus enchants, stars,
  recombobulator, potato books, gems, reforge and more). Hold Shift for the breakdown.
- Calculator: a box in the top-left of the inventory and every menu. Type sums like 5m*3. Also /calc.
- Live flipper: /sbflip live on alerts you (with a sound) when a new underpriced auction is listed.
  Filters: /sbflip minvalue, minpercent, minprofit and budget. Click an alert to open the auction.
- /sbflip ah now uses the same value estimate, so upgrades are counted.

## 0.2.1
- Easier install: each release now includes `skyblock-flipper.mrpack`, which Lunar Client can import as a profile.

## 0.2.0
- In-game updates: when a new version is out, the mod says so in chat. Click it, then restart the game.
- New commands: `/sbflip version` and `/sbflip update`.

## 0.1.0
- First version: `/sbflip crafts`, `/sbflip forge`, `/sbflip ah`, budget and minimum profit settings.
