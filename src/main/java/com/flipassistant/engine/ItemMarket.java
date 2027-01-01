package com.flipassistant.engine;

/**
 * Plain price data for one item. Prices in gp, times in epoch seconds.
 * lowPriceVolume = units traded at the instant-sell price (these fill our buy offers);
 * highPriceVolume = units traded at the instant-buy price (these fill our sell offers).
 * Nullable fields: buyLimit (no limit known), latestHigh/latestLow/avgHigh1h/avgLow1h (no data), price24hAgo,
 * avgLow5m/avgHigh5m (no completed 5m bucket with a trade on that side). bucket5mStartSec is that bucket's start (0 = none).
 */
public final class ItemMarket
{
	public final int itemId;
	public final boolean members;
	public final Long buyLimit;
	public final Long latestHigh;
	public final long latestHighTimeSec;
	public final Long latestLow;
	public final long latestLowTimeSec;
	public final Long avgHigh1h;
	public final Long avgLow1h;
	public final long highPriceVolume1h;
	public final long lowPriceVolume1h;
	/** Start of the hour the 1h averages and volumes are from; 0 = unknown. */
	public final long bucket1hStartSec;
	public final Long price24hAgo;
	public final Long avgLow5m;
	public final Long avgHigh5m;
	public final long bucket5mStartSec;
	/** Units traded in the latest completed 5m bucket, high side and low side. 0 = none or unknown. */
	public final long highPriceVolume5m;
	public final long lowPriceVolume5m;
	/** Price history for the guards; null = not loaded. */
	public final ItemHistory history;
	/** The game's guide price; null = unknown. */
	public final Long guidePrice;
	/** The item's high alchemy value; null = unknown. */
	public final Integer highAlch;

	private ItemMarket(Builder b)
	{
		this.itemId = b.itemId;
		this.members = b.members;
		this.buyLimit = b.buyLimit;
		this.latestHigh = b.latestHigh;
		this.latestHighTimeSec = b.latestHighTimeSec;
		this.latestLow = b.latestLow;
		this.latestLowTimeSec = b.latestLowTimeSec;
		this.avgHigh1h = b.avgHigh1h;
		this.avgLow1h = b.avgLow1h;
		this.highPriceVolume1h = b.highPriceVolume1h;
		this.lowPriceVolume1h = b.lowPriceVolume1h;
		this.bucket1hStartSec = b.bucket1hStartSec;
		this.price24hAgo = b.price24hAgo;
		this.avgLow5m = b.avgLow5m;
		this.avgHigh5m = b.avgHigh5m;
		this.bucket5mStartSec = b.bucket5mStartSec;
		this.highPriceVolume5m = b.highPriceVolume5m;
		this.lowPriceVolume5m = b.lowPriceVolume5m;
		this.history = b.history;
		this.guidePrice = b.guidePrice;
		this.highAlch = b.highAlch;
	}

	/** A copy of this item with a different guide price (null = unknown). */
	public ItemMarket withGuidePrice(Long guide)
	{
		Builder b = new Builder(itemId);
		b.members = members;
		b.buyLimit = buyLimit;
		b.latestHigh = latestHigh;
		b.latestHighTimeSec = latestHighTimeSec;
		b.latestLow = latestLow;
		b.latestLowTimeSec = latestLowTimeSec;
		b.avgHigh1h = avgHigh1h;
		b.avgLow1h = avgLow1h;
		b.highPriceVolume1h = highPriceVolume1h;
		b.lowPriceVolume1h = lowPriceVolume1h;
		b.bucket1hStartSec = bucket1hStartSec;
		b.price24hAgo = price24hAgo;
		b.avgLow5m = avgLow5m;
		b.avgHigh5m = avgHigh5m;
		b.bucket5mStartSec = bucket5mStartSec;
		b.highPriceVolume5m = highPriceVolume5m;
		b.lowPriceVolume5m = lowPriceVolume5m;
		b.history = history;
		b.guidePrice = guide;
		b.highAlch = highAlch;
		return b.build();
	}

	/** Thinner side of the last 1h bucket (units/hour). */
	public long thinnerSideHourlyVolume()
	{
		return Math.min(lowPriceVolume1h, highPriceVolume1h);
	}

	/** The usual sell price ({@link ItemHistory#usualHigh24h}), or null while the history is unknown. */
	public Long usualHigh()
	{
		return history == null ? null : history.usualHigh24h;
	}

	public static Builder builder(int itemId)
	{
		return new Builder(itemId);
	}

	public static final class Builder
	{
		private final int itemId;
		private boolean members = true;
		private Long buyLimit;
		private Long latestHigh;
		private long latestHighTimeSec;
		private Long latestLow;
		private long latestLowTimeSec;
		private Long avgHigh1h;
		private Long avgLow1h;
		private long highPriceVolume1h;
		private long lowPriceVolume1h;
		private long bucket1hStartSec;
		private Long price24hAgo;
		private Long avgLow5m;
		private Long avgHigh5m;
		private long bucket5mStartSec;
		private long highPriceVolume5m;
		private long lowPriceVolume5m;
		private ItemHistory history;
		private Long guidePrice;
		private Integer highAlch;

		private Builder(int itemId)
		{
			this.itemId = itemId;
		}

		public Builder members(boolean v)
		{
			this.members = v;
			return this;
		}

		public Builder buyLimit(Long v)
		{
			this.buyLimit = v;
			return this;
		}

		public Builder latestHigh(Long price, long timeSec)
		{
			this.latestHigh = price;
			this.latestHighTimeSec = timeSec;
			return this;
		}

		public Builder latestLow(Long price, long timeSec)
		{
			this.latestLow = price;
			this.latestLowTimeSec = timeSec;
			return this;
		}

		public Builder avg1h(Long avgHigh, Long avgLow)
		{
			this.avgHigh1h = avgHigh;
			this.avgLow1h = avgLow;
			return this;
		}

		public Builder bucket1hStart(long startSec)
		{
			this.bucket1hStartSec = startSec;
			return this;
		}

		public Builder volume1h(long highPriceVolume, long lowPriceVolume)
		{
			this.highPriceVolume1h = highPriceVolume;
			this.lowPriceVolume1h = lowPriceVolume;
			return this;
		}

		public Builder volume5m(long highPriceVolume, long lowPriceVolume)
		{
			this.highPriceVolume5m = highPriceVolume;
			this.lowPriceVolume5m = lowPriceVolume;
			return this;
		}

		public Builder price24hAgo(Long v)
		{
			this.price24hAgo = v;
			return this;
		}

		/** The latest completed 5m bucket: its average low price and its start time. */
		public Builder fiveMinLow(Long avgLow, long bucketStartSec)
		{
			this.avgLow5m = avgLow;
			this.bucket5mStartSec = bucketStartSec;
			return this;
		}

		/** The latest completed 5m bucket: its average low and high prices and its start time. */
		public Builder fiveMin(Long avgLow, Long avgHigh, long bucketStartSec)
		{
			this.avgLow5m = avgLow;
			this.avgHigh5m = avgHigh;
			this.bucket5mStartSec = bucketStartSec;
			return this;
		}

		public Builder history(ItemHistory v)
		{
			this.history = v;
			return this;
		}

		public Builder guidePrice(Long v)
		{
			this.guidePrice = v;
			return this;
		}

		public Builder highAlch(Integer v)
		{
			this.highAlch = v;
			return this;
		}

		public ItemMarket build()
		{
			return new ItemMarket(this);
		}
	}
}
