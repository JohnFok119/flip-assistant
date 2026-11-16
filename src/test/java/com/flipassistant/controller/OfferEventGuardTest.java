package com.flipassistant.controller;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Offer events are ignored while nobody is logged in (RuneLite reports account hash -1). */
public class OfferEventGuardTest {

    @Test
    public void aMissingZeroOrMinusOneAccountHashIsNotUsable() {
        assertFalse(GrandExchangeOfferEventHandler.isUsableAccountHash(null));
        assertFalse(GrandExchangeOfferEventHandler.isUsableAccountHash(-1L));
        assertFalse(GrandExchangeOfferEventHandler.isUsableAccountHash(0L));
    }

    @Test
    public void aRealAccountHashIsUsable() {
        assertTrue(GrandExchangeOfferEventHandler.isUsableAccountHash(8_327_551_920L));
    }

    @Test
    public void aNegativeRealAccountHashIsUsable() {
        // real RuneLite account hashes can be negative (seen live: -8140931216963839548)
        assertTrue(GrandExchangeOfferEventHandler.isUsableAccountHash(-8_140_931_216_963_839_548L));
    }
}
