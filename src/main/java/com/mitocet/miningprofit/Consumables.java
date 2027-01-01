package com.mitocet.miningprofit;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * What the mining food and potions cost (Mito, 2027-01-01: the earnings per hour less them, turned on and off with
 * /kazanc yemek). Each one used is charged once, in full, to the session it is used in; used while no session runs, to
 * the next one if it is still active when that starts. Both rules and the potion's recipe are Surveyor's
 * (github.com/forenick/Surveyor, LGPL-3.0: ConsumableLog, ConsumableCosts); own code.
 */
public final class Consumables {
	/** Sold by Brynmor in the Dwarven Mines' tavern (wiki), cheaper than the Auction House. */
	static final double POTATO = 250_000;
	static final double FILET = 100_000;

	private final Map<Reminder.Food, Integer> waiting = new EnumMap<>(Reminder.Food.class);

	/** What one of it costs now. A brew of 3 Cold Resistance IV potions takes Enchanted Glacite and a Lamp, or Glowstone and Redstone. */
	static double cost(Reminder.Food f, Prices p) {
		return switch (f) {
			case POTATO -> POTATO;
			case FILET -> FILET;
			case COLD -> {
				double two = value(p, "ENCHANTED_GLOWSTONE") + value(p, "ENCHANTED_REDSTONE");
				double level = Math.min(value(p, "ENCHANTED_REDSTONE_LAMP"), two);
				double all = value(p, "ENCHANTED_GLACITE") + level;
				yield Double.isInfinite(all) ? 0 : all / 3;
			}
		};
	}

	private static double value(Prices p, String id) {
		Prices.Item i = p.byId(id);
		return i == null || i.value() <= 0 ? Double.POSITIVE_INFINITY : i.value();
	}

	public void used(Reminder.Food f, Tracker t, Prices p) {
		if (t.running()) t.useFood(f.title, cost(f, p));
		else waiting.merge(f, 1, Integer::sum);
	}

	/** Twice a second: a session runs now, what was used before it and still works is charged to it. True = something was. */
	public boolean tick(Tracker t, Prices p, Predicate<Reminder.Food> active) {
		if (waiting.isEmpty() || !t.running()) return false;
		List<Reminder.Food> now = new ArrayList<>();
		// The last one used is the one still working; one before it has run out or was replaced.
		for (Reminder.Food f : waiting.keySet()) if (active.test(f)) now.add(f);
		waiting.clear();
		for (Reminder.Food f : now) t.useFood(f.title, cost(f, p));
		return !now.isEmpty();
	}
}
