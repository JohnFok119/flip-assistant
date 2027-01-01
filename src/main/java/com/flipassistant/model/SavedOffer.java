package com.flipassistant.model;

import com.google.gson.annotations.SerializedName;
import lombok.Data;
import net.runelite.api.GrandExchangeOffer;
import net.runelite.api.GrandExchangeOfferState;

import java.util.Objects;
import java.util.function.DoubleSupplier;
import java.util.function.LongSupplier;

@Data
public class SavedOffer
{
	private int itemId;
	private int quantitySold;
	private int totalQuantity;
	private long price;
	private long spent;
	private GrandExchangeOfferState state;
	@SerializedName("copilotPriceUsed")
	private boolean flipAssistantPriceUsed;
	@SerializedName("wasCopilotSuggestion")
	private boolean wasFlipAssistantSuggestion;
	/** Epoch seconds when this offer was placed, or first seen active. 0 = unknown. */
	private long placedTimeSec;
	/** The engine's fill-time estimate (hours) when the offer was placed. 0 = unknown. */
	private double expectedFillHours;
	/** A buy: the sell price the engine aimed for when the offer was placed. 0 = unknown. */
	private long targetSellPrice;
	/** Units of this slot offer already credited to the local holdings. Reset when the slot empties or changes offer. */
	private int creditedQty;
	/** Gp of this slot offer already credited to the local holdings. */
	private long creditedGp;
	/** False on an offer saved before credit tracking existed: its credited fields are missing, not zero. */
	private boolean creditTracked;
	/** Epoch seconds of the most recent fill seen on this offer. 0 = none seen. */
	private long lastFillTimeSec;

	/**
	 * Sets placedTimeSec, expectedFillHours and targetSellPrice. A slot going from empty to active (a new offer), or an
	 * active offer first seen with no saved time, gets now and a fresh estimate. Otherwise the times carry
	 * over from the previous saved state of the same offer.
	 */
	public void stampPlacement(SavedOffer prev, boolean newOffer, long nowSec, DoubleSupplier expectedFillHoursSupplier,
			LongSupplier targetSellSupplier) {
		if (prev != null && !newOffer && prev.placedTimeSec > 0 && prev.state != GrandExchangeOfferState.EMPTY) {
			placedTimeSec = prev.placedTimeSec;
			expectedFillHours = prev.expectedFillHours;
			targetSellPrice = prev.targetSellPrice;
			return;
		}
		boolean active = state == GrandExchangeOfferState.BUYING || state == GrandExchangeOfferState.SELLING;
		if (active) {
			placedTimeSec = nowSec;
			expectedFillHours = expectedFillHoursSupplier.getAsDouble();
		}
		// also a buy first seen when it is already filled
		if (state == GrandExchangeOfferState.BUYING || state == GrandExchangeOfferState.BOUGHT) {
			targetSellPrice = targetSellSupplier.getAsLong();
		}
	}

	/** Sets lastFillTimeSec: now when quantity sold rose since prev, else carried over from prev of the same offer. */
	public void stampLastFill(SavedOffer prev, boolean newOffer, long nowSec) {
		int before = prev == null || newOffer ? 0 : prev.quantitySold;
		if (quantitySold > before) {
			lastFillTimeSec = nowSec;
		} else if (prev != null && !newOffer) {
			lastFillTimeSec = prev.lastFillTimeSec;
		}
	}

	public static SavedOffer fromGrandExchangeOffer(GrandExchangeOffer offer) {
		SavedOffer o =  new SavedOffer();
		o.setItemId(offer.getItemId());
		o.setQuantitySold(offer.getQuantitySold());
		o.setTotalQuantity(offer.getTotalQuantity());
		o.setPrice(offer.getPrice());
		o.setSpent(offer.getSpent());
		o.setState(offer.getState());
		return o;
	}

	public OfferStatus getOfferStatus() {
		switch (state) {
			case SELLING:
			case CANCELLED_SELL:
			case SOLD:
				return OfferStatus.SELL;
			case BUYING:
			case CANCELLED_BUY:
			case BOUGHT:
				return OfferStatus.BUY;
			default:
				return OfferStatus.EMPTY;
		}
	}

	@Override
	public boolean equals(Object o) {
		if (this == o) return true;
		if (o == null || getClass() != o.getClass()) return false;
		SavedOffer that = (SavedOffer) o;
		return itemId == that.itemId && quantitySold == that.quantitySold && totalQuantity == that.totalQuantity && price == that.price && spent == that.spent && state == that.state;
	}

	@Override
	public int hashCode() {
		return Objects.hash(itemId, quantitySold, totalQuantity, price, spent, state, flipAssistantPriceUsed);
	}
}
