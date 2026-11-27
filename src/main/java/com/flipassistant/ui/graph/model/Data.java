package com.flipassistant.ui.graph.model;

import lombok.Getter;

public class Data {

    // 6 months 1h data
    public int[] low1hTimes;

    public long[] low1hPrices;

    public int[] high1hTimes;

    public long[] high1hPrices;

    // 1 month 5m data
    public int[] low5mTimes;

    public long[] low5mPrices;

    public int[] high5mTimes;

    public long[] high5mPrices;

    // several days latest data
    public int[] lowLatestTimes;

    public long[] lowLatestPrices;

    public int[] highLatestTimes;

    public long[] highLatestPrices;

    // the volumes are for UTC hour bins
    public int[] volume1hLows;
    public int[] volume1hHighs;
    public int[] volume1hTimes;

    public int[] volume5mLows;
    public int[] volume5mHighs;
    public int[] volume5mTimes;
    
    // stats
    public int itemId;

    public String name;

    public double dailyVolume;

    public long sellPrice;
    public long buyPrice;

}
