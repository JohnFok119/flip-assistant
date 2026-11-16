package com.flipassistant.model;

import lombok.Data;

@Data
public class AccountSuggestionPreferences {
    public int timeframe = 5;
    public boolean buyAndHold = true;
    public boolean f2pOnlyMode = false;
    public RiskLevel riskLevel = RiskLevel.MEDIUM;
    public Integer reservedSlots = null;
    public Long minPredictedProfit = null;
    /** Minimum margin after GE tax as a percent of the buy price. 0 = off. */
    public Double minMarginPercent = 1.5;
    /**
     * The three fields below apply only under the Custom risk level (the other levels ignore them).
     * Max share of total capital in one item, in percent (e.g. 20 = 20%). Null = Medium's value.
     */
    public Double maxSharePercent = null;
    /** Stop-loss below the buy price, in percent. Null = Medium's value. */
    public Double stopLossPercent = null;
    /** Minimum thinner-side volume per hour, in units. Null = Medium's value. */
    public Long minHourlyVolume = null;
    /** Count coins in the bank as capital for buys. Default on; per account, like the other preferences here. */
    public boolean useBankCoins = true;
    /** Engine guard modes: guard id ("G1".."G7") to "OFF" / "SHADOW" / "ON". Missing or unknown = the guard's default (GuardModes.Guard). */
    public java.util.Map<String, String> guardModes = null;
    public String selectedProfile = null;
}
