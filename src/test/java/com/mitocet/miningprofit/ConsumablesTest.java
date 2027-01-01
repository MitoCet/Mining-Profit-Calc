package com.mitocet.miningprofit;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** What food and potions cost, and that it is taken off only while /kazanc yemek is on. */
class ConsumablesTest {
	private static final Prices PRICES = Prices.parse("{\"items\":{\"ENCHANTED_GLACITE\":{\"v\":6000},\"ENCHANTED_REDSTONE_LAMP\":{\"v\":150000},"
		+ "\"ENCHANTED_GLOWSTONE\":{\"v\":180000},\"ENCHANTED_REDSTONE\":{\"v\":160}}}");
	private static final Breakdown.Corpses ON = new Breakdown.Corpses(Set.of(), false, true);
	private static final Breakdown.Corpses OFF = new Breakdown.Corpses(Set.of(), false, false);

	private final Tracker tracker = new Tracker(() -> PRICES);
	private final Consumables used = new Consumables();

	@Test
	void potionIsAThirdOfItsBrew() {
		assertEquals(52_000, Consumables.cost(Reminder.Food.COLD, PRICES));
		assertEquals(0, Consumables.cost(Reminder.Food.COLD, Prices.EMPTY));
	}

	@Test
	void takenOffOnlyWhileOn() {
		tracker.start(1000);
		used.used(Reminder.Food.POTATO, tracker, PRICES);
		used.used(Reminder.Food.COLD, tracker, PRICES);
		used.used(Reminder.Food.COLD, tracker, PRICES);
		Breakdown b = tracker.sessionBreakdown;
		assertEquals(1_000_000, Tracker.net(1_000_000, b, OFF));
		assertEquals(646_000, Tracker.net(1_000_000, b, ON));
		assertEquals("1 Chilled Pristine Potato, 2 Cold Resistance potu", b.usedText());
		// Toplam has it too, and a deleted session takes it out again.
		History.Session s = tracker.record(2000);
		assertEquals(354_000, tracker.totalBreakdown.usedCoins());
		tracker.remove(s);
		assertNull(tracker.totalBreakdown.usedText());
		assertEquals(0, tracker.totalBreakdown.usedCoins());
	}

	@Test
	void usedBeforeTheSessionCountsWhenStillActive() {
		used.used(Reminder.Food.FILET, tracker, PRICES);
		used.used(Reminder.Food.POTATO, tracker, PRICES);
		assertFalse(used.tick(tracker, PRICES, (f) -> true));
		tracker.start(1000);
		assertTrue(used.tick(tracker, PRICES, (f) -> f == Reminder.Food.FILET));
		assertFalse(used.tick(tracker, PRICES, (f) -> true));
		assertEquals("1 Filet O' Fortune", tracker.sessionBreakdown.usedText());
	}

	@Test
	void savesFromBeforeHaveNone() {
		Breakdown old = new com.google.gson.Gson().fromJson("{\"cats\":{},\"used\":null}", Breakdown.class);
		assertEquals(0, old.usedCost(ON));
		assertNull(old.copy().usedText());
		old.addUsed("X", 1, 5);
		assertEquals(5, old.usedCoins());
	}

	@Test
	void historyShowsItLikeTheKeysOnlyWhileTakenOff() {
		tracker.start(1000);
		used.used(Reminder.Food.FILET, tracker, PRICES);
		used.used(Reminder.Food.POTATO, tracker, PRICES);
		History.Session s = tracker.record(2000);
		assertTrue(History.lines(s, "x", OFF).stream().noneMatch((l) -> l.text().startsWith("Yemek")));
		History.Line l = History.lines(s, "x", ON).stream().filter((x) -> x.text().startsWith("Yemek")).findFirst().orElseThrow();
		assertEquals("Yemek ve pot: 1 Pristine Potato, 1 Filet", l.text());
		assertEquals("-" + Format.coins(350_000), l.right());
		assertEquals(History.BAD, l.color());
	}
}
