package com.mitocet.miningprofit;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The checkboxes of /kazanc gecmis and the total of the ticked sessions. */
class SelectionTest {
	private static final List<Long> ROWS = List.of(50L, 40L, 30L, 20L, 10L);

	@Test
	void clickTicksAndUnticks() {
		Selection s = new Selection();
		s.click(ROWS, 40, false);
		s.click(ROWS, 20, false);
		assertTrue(s.has(40) && s.has(20) && !s.has(30));
		s.click(ROWS, 40, false);
		assertFalse(s.has(40));
		assertEquals(1, s.size());
	}

	@Test
	void shiftTicksEverythingBetweenInBothDirections() {
		Selection s = new Selection();
		s.click(ROWS, 20, false);
		s.click(ROWS, 40, true);
		assertEquals(3, s.size());
		assertTrue(s.has(30));
		// Shift on a ticked one unticks the range.
		s.click(ROWS, 20, true);
		assertTrue(s.isEmpty());
		// No click before: only that row.
		s.clear();
		s.click(ROWS, 30, true);
		assertEquals(1, s.size());
	}

	@Test
	void allFollowsTheShownRows() {
		Selection s = new Selection();
		s.click(ROWS, 30, false);
		assertFalse(s.all(ROWS));
		s.toggleAll(ROWS);
		assertTrue(s.all(ROWS));
		// A filter hides rows: they are not changed by the buttons any more.
		s.keepOnly(List.of(50L, 10L));
		assertEquals(2, s.size());
		s.toggleAll(List.of(50L, 10L));
		assertTrue(s.isEmpty());
		assertFalse(s.all(List.of()));
	}

	private static History.Session session(double tungsten, double ruby, long ms, String tag) {
		History.Session r = new History.Session();
		r.ms = ms;
		r.tag = tag;
		r.coins = tungsten + ruby;
		if (tungsten > 0) {
			r.breakdown.addCoins(Breakdown.METAL, "Tungsten", tungsten);
			r.breakdown.addCount(Breakdown.METAL, "Tungsten", "", tungsten / 100);
		}
		if (ruby > 0) r.breakdown.addCoins(Breakdown.GEMSTONE, "Ruby", ruby);
		return r;
	}

	@Test
	void linesAddTheSessionsUp() {
		History.Session a = session(1000, 0, 600_000, "Dwarven Metals");
		History.Session b = session(500, 200, 1_200_000, null);
		List<History.Session> list = List.of(a, b);
		History.Sum sum = History.sumOf(list, Breakdown.Corpses.LAPIS);
		assertEquals(1700, sum.coins(), 1e-9);
		assertEquals(1_800_000, sum.ms());
		assertEquals(3400, sum.perHour(), 1e-6);

		List<String> text = new ArrayList<>();
		for (History.Line l : History.sumLines(list, Breakdown.Corpses.LAPIS)) text.add(l.text() + "|" + l.right());
		assertTrue(text.get(0).startsWith("Seçilen 2 session"), text.toString());
		assertTrue(text.contains("Kazanç|1.700"), text.toString());
		assertTrue(text.contains(Breakdown.METAL + "|1.500"), text.toString());
		assertTrue(text.contains("  Tungsten: 15 · 1,5k|"), text.toString());
		assertTrue(text.contains(Breakdown.GEMSTONE + "|200"), text.toString());
		// The sessions themselves are not changed.
		assertEquals(1000, a.breakdown.total(Breakdown.METAL), 1e-9);
	}

	@Test
	void fiestaMarkOfAll() {
		History.Session a = session(1, 0, 1, null);
		History.Session b = session(1, 0, 1, null);
		b.fiestaHand = false;
		List<History.Session> list = List.of(a, b);
		assertEquals(Boolean.TRUE, History.nextHand(list));
		a.fiestaHand = b.fiestaHand = true;
		assertEquals(Boolean.FALSE, History.nextHand(list));
		a.fiestaHand = b.fiestaHand = false;
		assertNull(History.nextHand(list));
	}
}
