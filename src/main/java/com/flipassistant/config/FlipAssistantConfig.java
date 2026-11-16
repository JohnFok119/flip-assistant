package com.flipassistant.config;

import com.flipassistant.ui.UIUtilities;
import net.runelite.client.config.*;
import net.runelite.client.ui.ColorScheme;

import java.awt.*;
import java.awt.event.KeyEvent;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;


@ConfigGroup("flipassistant")
public interface FlipAssistantConfig extends Config
{
    public enum PriceGraphWebsite
    {
        FLIP_ASSISTANT("Flip Assistant"),
        OSRS_WIKI("OSRS Wiki"),
        GE_TRACKER("GE Tracker"),
        PLATINUM_TOKENS("PlatinumTokens"),
        GE_DATABASE("GE Database"),
        OSRS_CLOUD("Osrs.cloud"),
        OSRS_EXCHANGE("OSRS Exchange"),
        FLIPPING_GG("Flipping.gg");


        private final String name;
        PriceGraphWebsite(String name)
        {
            this.name = name;
        }

        @Override
        public String toString()
        {
            return name;
        }

        public String getUrl(String itemName, int itemId)
        {
            switch (this)
            {
                case OSRS_WIKI:
                    return "https://prices.runescape.wiki/osrs/item/" + itemId;
                case GE_TRACKER:
                    return "https://www.ge-tracker.com/item/" + itemId;
                case PLATINUM_TOKENS:
                    String platinumTokensFormattedName = itemName
                            .toLowerCase()
                            .replace("'", "")
                            .replace("(", " ")
                            .replace(")", "")
                            .replace("+", " plus")
                            .replace("  ", " ")
                            .replace(" ", "-");
                    return "https://platinumtokens.com/item/" + platinumTokensFormattedName;
                case GE_DATABASE:
                    return "https://secure.runescape.com/m=itemdb_oldschool/viewitem?obj=" + itemId;
                case OSRS_EXCHANGE:
                    String osrsExchangeFormattedName = itemName.toLowerCase().replace(' ','-');
                    return "https://www.osrs.exchange/item/"
                            + URLEncoder.encode(osrsExchangeFormattedName, StandardCharsets.UTF_8);
                case OSRS_CLOUD:
                    return "https://prices.osrs.cloud/item/" + itemId;
                case FLIPPING_GG:
                    return "https://www.flipping.gg/items/" + itemId;
                default:
                    return "";
            }
        }
    }

    @ConfigSection(
            name = "Offer Setup Assistance",
            description = "Configure suggestion highlights and offer setup features",
            position = 1
    )
    String offerSetupSection = "offerSetupSection";

    @ConfigItem(
            keyName = "suggestionHighlights",
            name = "Highlight suggested actions",
            description = "Show highlight overlays on the GE interface for suggested actions.",
            section = offerSetupSection,
            position = 1
    )
    default boolean suggestionHighlights()
    {
        return true;
    }

    @ConfigItem(
            keyName = "slotActionSwap",
            name = "Swap slot left-click action",
            description = "Automatically set the left-click option on GE slots to match the suggested action (e.g. Abort offer)",
            section = offerSetupSection,
            position = 2
    )
    default boolean slotActionSwap() {
        // off by default: reordering menu options is a gray area under Jagex's client guidelines
        return false;
    }

    @ConfigItem(
            keyName = "misClickProtection",
            name = "Mis-click prevention",
            description = "Require right click to confirm when price/quantity set incorrectly",
            section = offerSetupSection,
            position = 3
    )
    default boolean disableLeftClickConfirm()
    {
        return false;
    }

    @ConfigItem(
            keyName = "quickSetKeybind",
            name = "Price/quantity set keybind",
            description = "Keybind to quickly set the price or quantity of a GE offer to the suggested value",
            section = offerSetupSection,
            position = 4
    )
    default Keybind quickSetKeybind()
    {
        return new Keybind(KeyEvent.VK_E, 0);
    }

    @ConfigItem(
            keyName = "skipSuggestionKeybind",
            name = "Skip suggestion keybind",
            description = "Keybind to skip the current suggestion and request a new one",
            section = offerSetupSection,
            position = 5
    )
    default Keybind skipSuggestionKeybind()
    {
        return Keybind.NOT_SET;
    }

    @ConfigItem(
            keyName = "openGraphKeybind",
            name = "Open graph keybind",
            description = "Keybind to open the price graph for the current suggestion",
            section = offerSetupSection,
            position = 6
    )
    default Keybind openGraphKeybind()
    {
        return Keybind.NOT_SET;
    }

    @ConfigSection(
            name = "Appearance",
            description = "Configure visual appearance and colors",
            position = 2
    )
    String appearanceSection = "appearanceSection";

    @ConfigItem(
            keyName = "priceGraphMenuOptionEnabled",
            name = "Enable price graph menu option",
            description = "Adds a menu option to open the Flip Assistant price graph on applicable right clicks.",
            section = appearanceSection,
            position = 1
    )
    default boolean priceGraphMenuOptionEnabled()
    {
        return true;
    }

    @ConfigItem(
            keyName = "priceGraphButton",
            name = "Graph button",
            description = "The page to open when the graph button is clicked.",
            section = appearanceSection,
            position = 2
    )
    default PriceGraphWebsite priceGraphWebsite()
    {
        return PriceGraphWebsite.FLIP_ASSISTANT;
    }

    @ConfigItem(
            keyName = "profitAmountColor",
            name = "Flip tracker profit color",
            description = "The color of the profit amount text in the flip tracker",
            section = appearanceSection,
            position = 3
    )
    default Color profitAmountColor() {
        return ColorScheme.GRAND_EXCHANGE_PRICE;
    }

    @ConfigItem(
            keyName = "lossAmountColor",
            name = "Flip tracker loss color",
            description = "The color of the loss amount text in the flip tracker",
            section = appearanceSection,
            position = 4
    )
    default Color lossAmountColor() {
        return UIUtilities.OUTDATED_COLOR;
    }

    @ConfigItem(
            keyName = "portfolioTooltips",
            name = "Show flip tooltip on items",
            description = "Show a tooltip on items you bought from a Flip Assistant suggestion. Items bought any other way get none.",
            section = appearanceSection,
            position = 6
    )
    default boolean portfolioTooltips()
    {
        return true;
    }

    @ConfigItem(
            keyName = "portfolioIcons",
            name = "Show flip badge on items",
            description = "Show a badge on items you bought from a Flip Assistant suggestion. Items bought any other way get none.",
            section = appearanceSection,
            position = 7
    )
    default boolean portfolioIcons()
    {
        return true;
    }

    @ConfigSection(
            name = "Slot Price Coloring",
            description = "Configure GE slot price colors based on profitability",
            position = 3
    )
    String slotPriceColorSection = "slotPriceColorSection";

    @ConfigItem(
            keyName = "slotPriceColorEnabled",
            name = "Enable slot price coloring",
            description = "Color GE slot prices based on profitability",
            section = slotPriceColorSection,
            position = 1
    )
    default boolean slotPriceColorEnabled()
    {
        return false;
    }

    @ConfigItem(
            keyName = "slotPriceProfitableColor",
            name = "Buy/Profitable color",
            description = "The color for buy offers at the suggested price, and profitable sell offers (flips)",
            section = slotPriceColorSection,
            position = 2
    )
    default Color slotPriceProfitableColor()
    {
        return new Color(0xAFDCFF);
    }

    @ConfigItem(
            keyName = "slotPriceUnprofitableColor",
            name = "Unprofitable color",
            description = "The color for sell offers (flips) that will result in a loss",
            section = slotPriceColorSection,
            position = 3
    )
    default Color slotPriceUnprofitableColor()
    {
        return new Color(0xFF5E5E);
    }

    @ConfigSection(
            name = "Notifications",
            description = "Configure notification settings for flipping actions",
            position = 4
    )
    String notificationsSection = "notificationsSection";

    @ConfigItem(
            keyName = "enableChatNotifications",
            name = "Enable chat notifications",
            description = "Show chat notifications for suggested action when the side panel is closed.",
            section = notificationsSection,
            position = 2
    )
    default boolean enableChatNotifications()
    {
        return true;
    }

    @ConfigItem(
            keyName = "enableTrayNotifications",
            name = "Enable tray notifications",
            description = "Show tray notifications for suggested action when runelite is out of focus.",
            section = notificationsSection,
            position = 3
    )
    default boolean enableTrayNotifications()
    {
        return true;
    }

    @ConfigItem(
            keyName = "enableTradeChatMessages",
            name = "Trade messages in chat",
            description = "Post a chat line when an offer finishes buying or selling, or is cancelled.",
            section = notificationsSection,
            position = 1
    )
    default boolean enableTradeChatMessages()
    {
        return true;
    }

    @ConfigItem(
            keyName = "chatTextColor",
            name = "Chat text color",
            description = "The color of the text for Flip Assistant messages in the chat.",
            section = notificationsSection,
            position = 4
    )
    default Color chatTextColor() {
        return new Color(0x0040FF);
    }

    @ConfigSection(
            name = "Developer",
            description = "Settings for testing the suggestion engine",
            position = 5,
            closedByDefault = true
    )
    String developerSection = "developerSection";

    @ConfigItem(
            keyName = "developerLogging",
            name = "Developer logging",
            description = "Show the profit split by horizon, the Export log button, and record engine details in the local suggestion log. For testing the suggestion engine.",
            section = developerSection,
            position = 1
    )
    default boolean developerLogging()
    {
        return false;
    }

}
