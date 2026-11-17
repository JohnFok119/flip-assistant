# Flip Assistant

A free RuneLite plugin for Grand Exchange flipping in Old School RuneScape. It tells you what to buy and sell, at what price and how many, and keeps track of your profit.

- **Members items are included.**
- **No account, no subscription, no server.** Everything runs on your own computer.
- **It only advises.** You place, change and cancel every offer yourself.

<p>
  <img src="docs/img/side-suggestion.png" alt="Side panel with a buy suggestion, its price graph and the next few ideas" width="242">
  &nbsp;&nbsp;
  <img src="docs/img/side-stats.png" alt="Profit log with session profit and recent flips" width="242">
</p>

*Left: the side panel with the current suggestion. Right: the profit log. Screenshots on this page use made-up demo data.*

## What it does

- **Flip suggestions.** The side panel shows one step at a time: which item to buy or sell, the price, the quantity, and when a stale offer is better cancelled or re-priced.
- **E key fill.** With a Grand Exchange price or quantity box open, press E and the suggested number is filled in. You still confirm it yourself.
- **Suggested item first in search.** When the suggestion is a buy and you open the Grand Exchange search, the suggested item is offered as the first pick.
- **Three styles.** Quick is for short flips you check every few minutes. Swing is for longer flips you check every few hours. Long holds an item for up to a day and only suggests items that usually fill within 24 hours.
- **Live graphs.** A separate window with four tabs: Cards, List, Watchlist and High alch. Pin the items you want to keep an eye on.
- **Profit tracking.** Your flips and your profit, per session and over time, in the Flips, Projections and Profit log tabs.
- **High alchemy check.** Items where casting High Level Alchemy beats selling are flagged.

![Live graphs, Cards tab](docs/img/live-cards.png)

## What it never does

- It never clicks, sends a chat message, or places, changes or cancels an offer for you.
- It never sends anything about you, your account or your trades anywhere.
- It has no login and no paid features.

## How it works

```mermaid
flowchart LR
    W["OSRS Wiki prices API<br/>(public prices, once a minute)"] --> E["Suggestion engine<br/>(runs on your PC)"]
    G["Your Grand Exchange offers<br/>(read from the game client)"] --> E
    E --> P["Side panel:<br/>one suggestion at a time"]
    P --> Y["You type or press E,<br/>then confirm the offer yourself"]
```

1. Once a minute the plugin downloads public prices from the OSRS Wiki.
2. It reads your own Grand Exchange slots and cash from the game client, and keeps count of your buy limits.
3. The engine scores every tradeable item: the buy and sell price, the 2% Grand Exchange tax, how many you can buy, and how long the offer will likely take to fill. It picks the best expected profit per slot per hour.
4. It also watches your open offers and suggests re-pricing, cancelling or selling when the market moves.
5. You decide. Nothing happens in game until you confirm it.

## Install

1. In RuneLite, open **Configuration** (the wrench icon) and click **Plugin Hub**.
2. Search for **Flip Assistant** and click **Install**.
3. The Flip Assistant icon appears in the RuneLite side bar.

### Build from source

Needs Java 11 or newer. From this folder:

```
./gradlew test    # run the unit tests
./gradlew run     # start a RuneLite development client with the plugin loaded
```

## Your first five minutes

1. Log in and go to the Grand Exchange. Open the Flip Assistant side panel.
2. Pick a style: **Quick**, **Swing** or **Long**.
3. Read the suggestion. For a buy, click an empty Grand Exchange slot and open the search. The suggested item is offered as the first pick.
4. Open the price box and press **E**, then the quantity box and press **E**. Check the numbers and confirm the offer yourself.
5. When the buy fills, the panel suggests the sell in the same way. Collect your coins when it sells.
6. Not happy with a suggestion? Skip it, or block the item so it is not suggested again. Need a break? Pause the suggestions.
7. Click **Live graphs** on the suggestion to see the price history before you commit.

## Screenshots

**Watchlist:** the items you pinned, with price, volume and trend.

![Live graphs, Watchlist tab](docs/img/live-watchlist.png)

**List:** every item in one sortable table.

![Live graphs, List tab](docs/img/live-list.png)

**High alch:** items where casting High Level Alchemy earns more than selling, plus your alch profit.

![Live graphs, High alch tab](docs/img/live-alch.png)

## Settings

Open RuneLite's Configuration, search for Flip Assistant, and click the cog.

| Section | What you can change |
|---|---|
| Offer Setup Assistance | Highlights for the suggested action, the E key (and optional keys for Skip and for opening the graph), mis-click protection, and the optional left-click swap on Grand Exchange slots (off by default) |
| Appearance | The graph menu option on items, the Graph button (which graph the graph key opens: Live graphs or an outside price site), profit and loss colours, and the flip tooltip and badge on items |
| Slot Price Coloring | Colours the price on each Grand Exchange slot by whether the offer is still profitable |
| Notifications | A chat notification when the side panel is closed, a tray notification when RuneLite is not in front, a chat line when an offer finishes or is cancelled, and the chat text colour |
| Developer | Extra logging for testing the suggestion engine. Leave it off. |

Trading rules are in the side panel under the preferences button: sell-only mode, F2P-only mode, minimum predicted profit, minimum margin % and reserved slots.

## What it saves on your computer

Flip Assistant keeps its files in its own data folder inside your RuneLite folder. Nothing in it is uploaded.

| File | What it holds |
|---|---|
| `acc_<id>_transactions.jsonl` | Your Grand Exchange buys and sells, used for profit tracking |
| `acc_<id>_local_trades.json` | What you currently hold from flips |
| `acc_<id>_<slot>.json` | The last seen state of each Grand Exchange slot |
| `acc_<id>_prefs.json`, `*.profile.json` | Your preferences |
| `acc_<id>_pinned_graphs.json`, `acc_<id>_live_graph_settings.json` | Your pinned items and Live graphs layout |
| `acc_<id>_alch_log.jsonl` | Your High Level Alchemy casts, for the alch profit view |
| `acc_<id>_suggestion_log.jsonl` | The suggestions the plugin made and what happened to them |
| `acc_<id>_paused.json` | Whether you paused the suggestions |
| `<code>_session_data.jsonl` | Your session totals. The code is made from your display name |
| `accounts.json` | Which account id belongs to which display name, so the panel can show names |
| `exports/` | Log exports. Only made when you press Export log with Developer logging on |

`<id>` is the number RuneLite uses for your account. To start fresh, close RuneLite and delete the files.

## Network

The plugin talks to one website: the [OSRS Wiki real-time prices API](https://prices.runescape.wiki/) (`prices.runescape.wiki`). It downloads public prices and item data. It sends no account data.

By default graphs open inside the plugin, in the Live graphs window. If you set the Graph button setting to an outside price site (for example GE Tracker), the graph key opens that site in your browser instead.

## Credits

Flip Assistant is built on [Flipping Copilot](https://github.com/cbrewitt/flipping-copilot) by Cillian Brewitt (BSD 2-Clause License). The suggestions now come from a local engine instead of the Flipping Copilot server. The full list of copyright holders is in `LICENSE` and `NOTICE`.

Some UI icons come from Flipping Copilot, which lists them as created by cbrewitt or sourced from Flaticon. The plugin icon is new.

Some code was used from other RuneLite plugins (BSD 2-Clause License):
- [Flipping Utilities](https://github.com/Flipping-Utilities/rl-plugin)
- [Flipper](https://github.com/OkayestDev/OSRS-Flipper)
