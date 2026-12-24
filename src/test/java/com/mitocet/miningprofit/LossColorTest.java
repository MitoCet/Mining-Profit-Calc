package com.mitocet.miningprofit;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Losses are red in the box and in the history menu (Mito, 2026-12-24). */
class LossColorTest {
	@Test
	void lossIsRed() {
		assertEquals("§c-4,44M§r", Format.coinsRed(-4_444_500));
		assertEquals("4,44M", Format.coinsRed(4_444_500));
		assertEquals("0", Format.coinsRed(0));
		History.Line l = History.Line.money("  Vanguard (1 corpse)", -4_444_500, History.GOOD);
		assertEquals("-4.444.500", l.right());
		assertEquals(History.BAD, l.rightColor());
		assertEquals(History.GOOD, History.Line.money("x", 5, History.GOOD).rightColor());
	}

	/** What the detail pane shows for a session that lost coins. */
	@Test
	void sessionThatLostCoins() {
		History.Session s = new History.Session();
		s.coins = -1000;
		s.ms = 3_600_000;
		List<History.Line> lines = History.lines(s, "t", new Config().corpses());
		for (String name : List.of("Kazanç", "Saatlik")) {
			History.Line l = lines.stream().filter((x) -> x.text().equals(name)).findFirst().orElseThrow();
			assertEquals(History.BAD, l.rightColor(), name + " " + l.right());
		}
	}
}
