# Flip Assistant

**Free Grand Exchange flipping help, right inside RuneLite.** It tells you what to buy, what price to use, and when to sell.

No account. No subscription. Members items included.

<img src="docs/img/flip.gif" alt="One flip in the side panel: a buy suggestion, the offer filling, a sell suggestion, and the profit added to the log" width="320">

*One flip from start to finish. The pictures on this page use made-up items and prices.*

## What you get

- **One clear suggestion at a time:** the item, the price and how many.
- **Less typing:** press **E** to fill in the suggested price or amount.
- **Your pace:** Quick (check every few minutes), Swing (every few hours) or Long (up to a day).
- **Help with slow offers:** it tells you when to change a price or cancel.
- **Profit tracking:** see what each flip made.
- **Live graphs:** price charts for your offers and any item you pin.

<img src="docs/img/live-graphs.gif" alt="The Live graphs window: opening an item, switching to candles and looking at the last 24 hours" width="800">

## What's new in 1.0.3

- **More patient selling:** it holds out for an item's usual price for a while instead of selling at the first dip.
- **Steadier buys:** an item whose price is unusually high right now is judged by its usual price.
- **Honest numbers:** a buy shows the profit and time it is likely to bring, with the best case under it.
- **Calmer graphs:** the price lines no longer bunch up at the newest prices.

[See all changes](CHANGELOG.md)

## Install

1. In RuneLite, open **Configuration** (the wrench) and click **Plugin Hub**.
2. Search **Flip Assistant** and click **Install**.
3. Click its icon in the side bar.

## Your first flip

1. Go to the Grand Exchange, open the side panel and pick a style: **Quick**, **Swing** or **Long**.
2. Click an empty buy slot and search. The suggested item comes up first.
3. Press **E** in the price box and again in the quantity box. Check both, then confirm.
4. When it has bought, the panel tells you what to sell it for.

## Is it safe?

- It never clicks and never places, changes or cancels an offer. You confirm everything yourself.
- Your trades and account details stay on your computer.

## Common questions

**Will I always make money?** No. Prices move, and the profit shown is an estimate. Real flips can make less, or lose money.

**Don't like a suggestion?** Skip it, or block the item so it is not suggested again. If you bought something for yourself, use Keep item on its sell suggestion. You can also pause all suggestions.

**Does it work in free-to-play?** Yes. On a free-to-play world it only suggests buying free-to-play items. On a members world, turn on F2P-only mode under the gear button.

## Found a bug?

If you run into any bugs, feel free to [drop a GitHub issue](https://github.com/JohnFok119/flip-assistant/issues) or leave a comment on one that's already there, and I'll take a look at it. Ideas are welcome too.

It helps to say what happened and what you expected. Issues are public, so please leave out your account details.

---

# Technical details

Everything below is for people who want to know how it works. You don't need it to flip.

## How it picks flips

1. About once a minute the plugin downloads public prices from the OSRS Wiki, plus 5-minute and hourly averages. It downloads the item list once a day, and the recent hourly prices of the best candidates and of the items you hold.
2. It reads your own Grand Exchange slots and cash from the game client, and keeps count of your buy limits.
3. The engine scores the items you can trade: the buy and sell price, the 2% Grand Exchange tax, how many you can buy, and how long the offer will likely take to fill. It picks the best expected profit per slot per hour.
4. It also watches your open offers and suggests re-pricing, cancelling or selling when the market moves. After a dip it first holds out for the usual price instead of selling cheap at once.

Quick uses the latest prices. Swing and Long use the hourly averages, and Long only suggests items that usually fill within 24 hours.

## Settings

Open RuneLite's Configuration, search for Flip Assistant, and click the cog.

| Section | What you can change |
|---|---|
| Offer Setup Assistance | Highlights for the suggested action, the E key, and optional keys for Skip and for opening the graph |
| Appearance | The graph menu option on items, which graph the graph key opens (Live graphs or an outside price site), profit and loss colours, and the flip tooltip and badge on items |
| Slot Price Coloring | Colours the price on each Grand Exchange slot by whether the offer is still profitable. Off by default |
| Notifications | Chat and tray notifications, a chat line when an offer finishes or is cancelled, and the chat text colour. Only you see these messages |
| Developer | Extra logging for testing the suggestion engine. Leave it off |

Trading rules are in the side panel under the gear button: sell-only mode, F2P-only mode, minimum predicted profit, minimum margin %, reserved slots and the item blocklist.

## Files it saves

Flip Assistant keeps its files in its own data folder inside your RuneLite folder. Nothing in it is uploaded. `<id>` is the number RuneLite uses for your account. To start fresh, close RuneLite and delete the files.

| File | What it holds |
|---|---|
| `acc_<id>_transactions.jsonl` | Your Grand Exchange buys and sells, used for profit tracking |
| `acc_<id>_local_trades.json` | What you currently hold from flips |
| `acc_<id>_<slot>.json` | The last seen state of each Grand Exchange slot |
| `acc_<id>_prefs.json`, `*.profile.json` | Your preferences |
| `acc_<id>_pinned_graphs.json`, `acc_<id>_live_graph_settings.json` | Your pinned items and Live graphs layout |
| `acc_<id>_suggestion_log.jsonl` | The suggestions the plugin made, what happened to them, and how much cash you had at the time |
| `acc_<id>_paused.json` | Whether you paused the suggestions |
| `<code>_session_data.jsonl` | Your session totals. The code is made from your display name |
| `accounts.json` | Which account id belongs to which display name, so the panel can show names |
| `exports/` | Log exports. Only made when you press Export log with Developer logging on |

## Network

The plugin talks to one website: the [OSRS Wiki real-time prices API](https://prices.runescape.wiki/) (`prices.runescape.wiki`). It downloads public prices and item data. It sends no account data.

If you set the graph key to an outside price site (for example GE Tracker), that site opens in your browser instead of the Live graphs window.

## Build from source

Needs Java 11 or newer. From this folder:

```
./gradlew test    # run the unit tests
./gradlew run     # start a RuneLite development client with the plugin loaded
```

## Credits

Flip Assistant is built on [Flipping Copilot](https://github.com/cbrewitt/flipping-copilot) by Cillian Brewitt (BSD 2-Clause License). The suggestions now come from a local engine instead of the Flipping Copilot server. The full list of copyright holders is in `LICENSE` and `NOTICE`.

Some UI icons come from Flipping Copilot, which lists them as created by cbrewitt or sourced from Flaticon. The plugin icon is new.

Some code was used from other RuneLite plugins (BSD 2-Clause License):
- [Flipping Utilities](https://github.com/Flipping-Utilities/rl-plugin)
- [Flipper](https://github.com/OkayestDev/OSRS-Flipper)
