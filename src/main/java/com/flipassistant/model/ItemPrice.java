package com.flipassistant.model;

import com.flipassistant.ui.graph.model.Data;
import com.google.gson.annotations.SerializedName;
import lombok.*;

import java.time.Instant;

@Getter
@AllArgsConstructor
@NoArgsConstructor
@ToString
public class ItemPrice {
    @SerializedName("sell_price")
    private long sellPrice;
    @SerializedName("buy_price")
    private long buyPrice;
    private  String message;
    @SerializedName("graph_data")
    private Data graphData;
    @SerializedName("time_given")
    private Instant timeGiven;
    @SerializedName("item_id")
    private int itemId;

    public ItemPrice(long sellPrice, long buyPrice, String message, Data graphData) {
        this(sellPrice, buyPrice, message, graphData, null, 0);
    }
}
