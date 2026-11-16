# Server calls (removed)

All Flipping Copilot server calls were removed in plugin-v1-C4. The plugin no longer talks to `flippingcopilot.com`, `api.flippingcopilot.com`, or any other Copilot server. `B` below = `src/main/java/com/flipassistant`, relative to `plugin/`.

## Deleted classes

- `B/controller/ApiRequestHandler` (every server call, including the `flippingcopilot.api.host` override)
- `B/controller/CopilotLoginController`, `B/ui/LoginPanel`, `B/model/LoginResponse`, `B/model/CopilotLoginState`, `B/rs/CopilotLoginRS` (email login and its saved `login-response.json`)
- `B/model/PluginDiscordLoginInitResponse` (Discord login)
- `B/controller/PremiumInstanceController`, `B/ui/PremiumInstancePanel`, `B/model/PremiumInstanceStatus` (premium accounts)
- `B/controller/DumpsStreamController`, `B/model/DumpAlert` (dump alerts)
- `B/ui/flipsdialog/MissedFlipsPanel`, `B/ui/flipsdialog/VisualizeFlipPanel`, `B/model/VisualizeFlipResponse` (add missed sale, revive ghost flip, visualize flip)
- Server request/response models that nothing uses any more: `ApiError`, `DataDeltaRequest`, `FlipsDeltaResult`, `AccountClientTransactionsRequest`, `ToggleItemPortfolioRequest`, `ToggleItemPortfolioResult`

## What replaced the server

- Transactions: kept for good in one local file per RuneLite account hash (`acc_<hash>_transactions.jsonl`), see `B/model/TransactionManager` and `B/controller/Persistance`. Nothing is uploaded, acknowledged or removed unless the player deletes it.
- Flips and profit: built from those transactions by `B/model/LocalFlipBuilder`, held by `B/model/FlipManager`.
- Accounts: `B/model/LocalAccounts` keeps the account hash to display name map (`accounts.json`).
- Suggestions, item prices and graphs: local engine and Wiki prices (plugin-v1-C3).

## Remaining outbound network calls

Both go through the injected `OkHttpClient` (or the player's browser for links).

| Where | Endpoint | Purpose |
|-------|----------|---------|
| `B/prices/WikiPriceClient` | `https://prices.runescape.wiki/api/v1/osrs` | OSRS Wiki real-time prices (latest, mapping, timeseries) |

Links the player can choose to open in the browser (no request is made by the plugin): the price-site options in `B/config/FlipAssistantConfig` (`PriceGraphWebsite`), opened through `LinkBrowser` from `B/ui/flipsdialog/FlipsDialogController`.
