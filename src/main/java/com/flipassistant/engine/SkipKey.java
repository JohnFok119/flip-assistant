package com.flipassistant.engine;

import java.util.Objects;

/**
 * What the player skipped: a suggestion type, an item and, when the suggestion belongs to one, a GE slot.
 * BUY and SELL use slot -1 (they do not belong to a slot yet); a COLLECT uses item 0 (it is about the slot).
 */
public final class SkipKey
{
	public final SuggestionType type;
	public final int itemId;
	public final int slot;

	public SkipKey(SuggestionType type, int itemId, int slot)
	{
		this.type = type;
		this.itemId = itemId;
		this.slot = slot;
	}

	@Override
	public boolean equals(Object o)
	{
		if (this == o)
		{
			return true;
		}
		if (!(o instanceof SkipKey))
		{
			return false;
		}
		SkipKey k = (SkipKey) o;
		return type == k.type && itemId == k.itemId && slot == k.slot;
	}

	@Override
	public int hashCode()
	{
		return Objects.hash(type, itemId, slot);
	}

	@Override
	public String toString()
	{
		return type + " item=" + itemId + " slot=" + slot;
	}
}
