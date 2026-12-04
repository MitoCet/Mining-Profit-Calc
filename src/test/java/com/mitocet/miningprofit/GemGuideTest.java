package com.mitocet.miningprofit;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GemGuideTest {
	@Test
	void readsSackItem() {
		GemGuide.Held h = GemGuide.parse("§cRuby Gemstones", List.of("§7Stored in sacks:", " §fRough: §e78,999 §7(78,999)",
			" §aFlawed: §e604 §7(48,320)", " §9Fine: §e35 §7(224,000)", "", "§eClick to pickup!"), null);
		assertNotNull(h);
		assertEquals("RUBY", h.type());
		assertEquals("Ruby", h.name());
		assertEquals(78999, h.rough());
		assertEquals(604, h.flawed());
		assertEquals(35, h.fine());
		assertNull(GemGuide.parse("Close", List.of(), null));
		assertNull(GemGuide.parse("Go Back", List.of("§7To Sack of Sacks"), null));
	}

	@Test
	void filteredSackUsesAmount() {
		assertEquals("Flawed", GemGuide.filter(List.of("§7Filter:", " §a▶ Flawed", " §7Fine")));
		assertNull(GemGuide.filter(List.of(" ▶ No filter")));
		GemGuide.Held h = GemGuide.parse("Flawed Jade Gemstone", List.of(" Amount: 1.2k"), "Flawed");
		assertEquals(1200, h.flawed());
		assertEquals(0, h.rough());
	}

	@Test
	void flawlessWhenItPaysAndOneIsMade() {
		// 80 Fine = 1 Flawless; Flawless pays more than 80 Fine.
		GemGuide.Held h = new GemGuide.Held("RUBY", "Ruby", 6400 * 2 + 30, 0, 160);
		GemGuide.Plan p = GemGuide.plan(h, new Prices.GemSale(30_000, false, 2_500_000, false));
		assertTrue(p.flawless());
		assertEquals(160, p.madeFlawed());
		assertEquals(2, p.madeFine());
		assertEquals(2, p.madeFlawless());
		assertEquals(2, p.sellFlawless());
		assertEquals(2, p.sellFine());
		assertEquals(30, p.leftRough());
		assertEquals(2 * 2_500_000 + 2 * 30_000, p.total(), 1e-6);
		assertEquals("→ Flawless'a · Bazaar", GemGuide.head(p));
		assertEquals("Craftla: 160 Flawed, 2 Fine, 2 Flawless · Sat: 2 Flawless, 2 Fine · Kalan: 30 Rough", GemGuide.detail(p));
		assertEquals("recipe ruby", GemGuide.command(p));
	}

	@Test
	void fineWhenFlawlessShort() {
		GemGuide.Held h = new GemGuide.Held("JADE", "Jade", 0, 0, 33);
		GemGuide.Plan p = GemGuide.plan(h, new Prices.GemSale(30_000, false, 2_500_000, false));
		assertFalse(p.flawless());
		assertEquals(47, p.shortFine());
		assertEquals("→ Fine'a (Flawless'a 47 Fine eksik) · Bazaar", GemGuide.head(p));
	}

	@Test
	void tieGoesToFlawlessOnlyWhenOneIsMade() {
		Prices.GemSale npc = new Prices.GemSale(38_400, true, 3_072_000, true);
		GemGuide.Plan many = GemGuide.plan(new GemGuide.Held("PERIDOT", "Peridot", 0, 0, 100), npc);
		assertTrue(many.flawless());
		assertTrue(many.npc());
		assertTrue(GemGuide.head(many).contains("NPC"));
		GemGuide.Plan few = GemGuide.plan(new GemGuide.Held("PERIDOT", "Peridot", 0, 0, 12), npc);
		assertFalse(few.flawless());
		assertEquals(12 * 38_400, few.total(), 1e-6);
	}

	@Test
	void fineWhenFinePaysMore() {
		GemGuide.Plan p = GemGuide.plan(new GemGuide.Held("AMBER", "Amber", 0, 0, 200), new Prices.GemSale(40_000, false, 2_000_000, false));
		assertFalse(p.flawless());
		assertEquals(200, p.sellFine());
		assertEquals(0, p.shortFine());
	}

	@Test
	void tooLittleAndNoPrices() {
		GemGuide.Plan small = GemGuide.plan(new GemGuide.Held("TOPAZ", "Topaz", 50, 3, 0), new Prices.GemSale(30_000, false, 2_500_000, false));
		assertEquals(0, small.total(), 1e-9);
		assertEquals("Fine'a yetmiyor", GemGuide.head(small));
		assertEquals("Kalan: 50 Rough, 3 Flawed", GemGuide.detail(small));
		GemGuide.Plan none = GemGuide.plan(new GemGuide.Held("OPAL", "Opal", 0, 0, 5), null);
		assertEquals("fiyat yok", GemGuide.head(none));
	}

	@Test
	void plansSortedByCoins() {
		List<GemGuide.Plan> l = GemGuide.plans(List.of(
			new GemGuide.Held("A", "A", 0, 0, 1), new GemGuide.Held("B", "B", 0, 0, 10), new GemGuide.Held("C", "C", 0, 0, 0)),
			(t) -> new Prices.GemSale(1000, false, Double.NaN, false));
		assertEquals(2, l.size());
		assertEquals("B", l.get(0).held().name());
	}

	@Test
	void pricesReadGems() {
		Prices p = Prices.parse("{\"ts\":1,\"items\":{},\"gems\":{\"RUBY\":{\"fine\":{\"v\":30000},\"flawless\":{\"v\":3072000,\"npc\":true}}}}");
		Prices.GemSale s = p.gem("RUBY");
		assertEquals(30000, s.fine(), 1e-9);
		assertFalse(s.fineNpc());
		assertTrue(s.flawlessNpc());
		assertNull(p.gem("JADE"));
		assertNull(Prices.parse("{\"items\":{}}").gem("RUBY"));
	}
}
