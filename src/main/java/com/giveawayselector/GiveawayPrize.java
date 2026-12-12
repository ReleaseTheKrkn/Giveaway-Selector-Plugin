package com.giveawayselector;

import lombok.Value;

@Value
class GiveawayPrize
{
	int itemId;
	int quantity;
	String name;
	/** Grand Exchange price of a single item. */
	long gePrice;
	/** High alchemy price of a single item. */
	int haPrice;

	/** Grand Exchange value of the whole stack. */
	long getGeValue()
	{
		return gePrice * quantity;
	}

	/** High alchemy value of the whole stack. */
	long getHaValue()
	{
		return (long) haPrice * quantity;
	}

	/** Value used to pick the prize sound: GE value, or HA value for items with no GE price. */
	long getSoundValue()
	{
		final long ge = getGeValue();
		return ge > 0 ? ge : getHaValue();
	}
}
