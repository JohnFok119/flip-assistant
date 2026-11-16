package com.flipassistant.model;

import lombok.*;

import java.util.UUID;

/**
 * One row of the transactions tab: a stored transaction with the id of the flip it is part of
 * (all zeros when it belongs to no flip). The quantity is negative for sells; the amount is the gold paid
 * or received before tax.
 */
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@EqualsAndHashCode
@ToString
public class AckedTransaction {

    private UUID id;
    private UUID clientFlipId;
    private int accountId;
    private int time;
    private int itemId;
    private int quantity;
    private long price;
    private long amountSpent;
}
