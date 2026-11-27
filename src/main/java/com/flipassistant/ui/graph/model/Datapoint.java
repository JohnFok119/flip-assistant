package com.flipassistant.ui.graph.model;

public class Datapoint {

    public int time;
    public final long price;
    public final Type type;
    public final boolean isLow; // true if buy/low point, false if sell/high point

    public Datapoint(int time, long price, boolean isLow, Type type) {
        this.time = time;
        this.price = price;
        this.isLow = isLow;
        this.type = type;
    }

    public enum Type {
        INSTA_SELL_BUY,
        FIVE_MIN_AVERAGE,
        HOUR_AVERAGE
    }
}
