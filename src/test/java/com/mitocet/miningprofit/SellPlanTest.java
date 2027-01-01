package com.mitocet.miningprofit;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The sack sell plan: the site's ways, the best one for the amount held. */
class SellPlanTest {
	private static final String JSON = "{\"items\":{"
		+ "\"GLACITE\":{\"v\":30,\"fam\":\"GLACITE\",\"name\":\"Glacite\"},\"ENCHANTED_GLACITE\":{\"v\":4800,\"fam\":\"GLACITE\",\"name\":\"Enchanted Glacite\"},"
		+ "\"GLACITE_AMALGAMATION\":{\"v\":2000000,\"name\":\"Glacite Amalgamation\"},\"ENCHANTED_COAL\":{\"v\":1900,\"fam\":\"ORE_COAL\",\"name\":\"Enchanted Coal\"},"
		+ "\"COAL\":{\"v\":12,\"fam\":\"ORE_COAL\",\"name\":\"Coal\"},\"SULPHURIC_COAL\":{\"v\":8000,\"name\":\"Sulphuric Coal\"},\"ENCHANTED_SULPHUR\":{\"v\":9000,\"name\":\"Enchanted Sulphur\"},"
		+ "\"ENCHANTED_COAL_BLOCK\":{\"v\":300000,\"fam\":\"ORE_COAL\",\"name\":\"Enchanted Block of Coal\"},"
		+ "\"TUNGSTEN_PLATE\":{\"v\":13000000,\"name\":\"Tungsten Plate\"},\"UMBER_PLATE\":{\"v\":14000000,\"name\":\"Umber Plate\"},\"MITHRIL_PLATE\":{\"v\":9000000,\"name\":\"Mithril Plate\"},"
		+ "\"PERFECT_PLATE\":{\"v\":40000000,\"name\":\"Perfect Plate\"},\"TUNGSTEN_KEY\":{\"v\":3000000,\"name\":\"Tungsten Key\"}},"
		+ "\"gems\":{\"RUBY\":{\"fine\":{\"v\":20000},\"flawless\":{\"v\":1700000,\"npc\":true}}},"
		+ "\"sell\":{\"mats\":["
		+ "{\"fam\":\"GLACITE\",\"raw\":{\"GLACITE\":1},\"routes\":[{\"r\":\"refined\",\"v\":2000000,\"steps\":[[\"ENCHANTED_GLACITE\",160,1],[\"GLACITE_AMALGAMATION\",256,1,true,[[\"SULPHURIC_COAL\",2,8000]]]]}]},"
		+ "{\"fam\":\"ORE_COAL\",\"raw\":{\"COAL\":1,\"COAL_BLOCK\":9},\"routes\":[{\"r\":\"ench\",\"v\":1300,\"steps\":[[\"ENCHANTED_COAL\",160,1]]},"
		+ "{\"r\":\"sulphuric\",\"v\":8000,\"steps\":[[\"ENCHANTED_COAL\",160,1],[\"SULPHURIC_COAL\",12,4,false,[[\"ENCHANTED_SULPHUR\",1,9000]]]]}]},"
		+ "{\"fam\":\"TUNGSTEN\",\"raw\":{\"TUNGSTEN\":1},\"routes\":[{\"r\":\"key\",\"v\":3000000,\"steps\":[[\"ENCHANTED_TUNGSTEN\",160,1],[\"TUNGSTEN_KEY\",192,1,true,[]]]},"
		+ "{\"r\":\"plate\",\"v\":13000000,\"steps\":[[\"ENCHANTED_TUNGSTEN\",160,1],[\"REFINED_TUNGSTEN\",160,1,true,[]],[\"TUNGSTEN_PLATE\",4,1,true,[]]]},"
		+ "{\"r\":\"perfect\",\"v\":13000000,\"steps\":[[\"ENCHANTED_TUNGSTEN\",160,1],[\"REFINED_TUNGSTEN\",160,1,true,[]],[\"TUNGSTEN_PLATE\",4,1,true,[]]]}]},"
		+ "{\"fam\":\"UMBER\",\"raw\":{\"UMBER\":1},\"routes\":[{\"r\":\"plate\",\"v\":14000000,\"steps\":[[\"ENCHANTED_UMBER\",160,1],[\"REFINED_UMBER\",160,1,true,[]],[\"UMBER_PLATE\",4,1,true,[]]]},"
		+ "{\"r\":\"perfect\",\"v\":14000000,\"steps\":[[\"ENCHANTED_UMBER\",160,1],[\"REFINED_UMBER\",160,1,true,[]],[\"UMBER_PLATE\",4,1,true,[]]]}]},"
		+ "{\"fam\":\"MITHRIL\",\"raw\":{\"MITHRIL_ORE\":1},\"routes\":[{\"r\":\"raw\",\"v\":15,\"steps\":[]},{\"r\":\"ench\",\"v\":2300,\"steps\":[[\"ENCHANTED_MITHRIL\",160,1]]}]}"
		+ "],\"perfect\":{\"id\":\"PERFECT_PLATE\",\"v\":40000000,\"buy\":[[\"MITHRIL_PLATE\",1,9000000]],\"plates\":{\"TUNGSTEN\":[\"TUNGSTEN_PLATE\",13500000],\"UMBER\":[\"UMBER_PLATE\",14500000]}}}}";
	private static final Prices P = Prices.parse(JSON);

	private static SellPlan plan(Map<String, Long> sacks) {
		SellPlan s = new SellPlan();
		s.setBase(sacks, 0);
		return s;
	}

	private static String acts(SellPlan.Entry e) {
		StringBuilder b = new StringBuilder();
		for (SellPlan.Act a : e.acts()) b.append(a.kind()).append(' ').append(a.n()).append(' ').append(a.name()).append("; ");
		return b.toString();
	}

	private static SellPlan.Entry only(SellPlan s) {
		List<SellPlan.Entry> all = s.entries(P);
		assertEquals(1, all.size(), all.toString());
		return all.get(0);
	}

	@Test
	void glaciteGoesToAmalgamationAndTheRestStays() {
		SellPlan.Entry e = only(plan(Map.of("GLACITE", 1700L, "ENCHANTED_GLACITE", 510L)));
		assertEquals("c 10 Enchanted Glacite; b 4 Sulphuric Coal; f 2 Glacite Amalgamation; s 2 Glacite Amalgamation; ", acts(e));
		assertEquals(2 * 2_000_000 - 4 * 8_000, e.coins());
		assertEquals(List.of("100 Glacite", "8 Enchanted Glacite"), e.left());
	}

	@Test
	void tooLittleIsNotSoldAnotherWay() {
		assertTrue(plan(Map.of("ENCHANTED_GLACITE", 200L)).entries(P).isEmpty());
	}

	@Test
	void coalNeverCountsItsEnchantedBlocks() {
		SellPlan.Entry e = only(plan(Map.of("ENCHANTED_COAL", 24L, "ENCHANTED_COAL_BLOCK", 50L)));
		assertEquals("b 2 Enchanted Sulphur; c 8 Sulphuric Coal; s 8 Sulphuric Coal; ", acts(e));
		assertEquals(8 * 8000 - 2 * 9000, e.coins());
		// Fewer than one Sulphuric craft: sold as Enchanted Coal.
		assertEquals("s 11 Enchanted Coal; ", acts(only(plan(Map.of("ENCHANTED_COAL", 11L)))));
	}

	@Test
	void platesOfBothMetalsMakePerfectPlates() {
		List<SellPlan.Entry> all = plan(Map.of("ENCHANTED_TUNGSTEN", 1280L, "ENCHANTED_UMBER", 640L)).entries(P);
		// 2 Tungsten and 1 Umber Plate: one pair, and a bought Umber Plate pays more than selling the Tungsten one.
		SellPlan.Entry t = all.get(0), u = all.get(1);
		assertEquals("f 8 Refined Tungsten; f 2 Tungsten Plate; b 1 Umber Plate; b 2 Mithril Plate; f 2 Perfect Plate (Umber Plate ile); s 2 Perfect Plate; ", acts(t));
		assertEquals("f 4 Refined Umber; f 1 Umber Plate; i 0 1 Umber Plate Tungsten'daki Perfect Plate'e gider; ", acts(u));
		// 2 x 40M less 2 Mithril Plates and the Umber Plate bought.
		assertEquals(2 * 40e6 - 2 * 9e6 - 14.5e6, t.coins() + u.coins(), 1);
	}

	@Test
	void rawSoldAsItIsWhenThatPaysMore() {
		SellPlan.Entry e = only(plan(Map.of("MITHRIL_ORE", 1000L, "ENCHANTED_MITHRIL", 3L)));
		assertEquals("s 1000 Mithril Ore; s 3 Enchanted Mithril; ", acts(e));
		assertEquals(15_000 + 6_900, e.coins());
	}

	@Test
	void gemsGoByTheGemGuide() {
		SellPlan.Entry e = only(plan(Map.of("ROUGH_RUBY_GEM", 90L, "FINE_RUBY_GEM", 85L)));
		assertEquals("g 1 Flawed Ruby Gemstone; g 1 Flawless Ruby Gemstone; n 1 Flawless Ruby Gemstone; s 5 Fine Ruby Gemstone; ", acts(e));
		assertEquals(1_800_000, e.coins());
	}

	@Test
	void sackMessagesAndInventoryMoveIt() {
		SellPlan s = plan(Map.of("ENCHANTED_COAL", 11L));
		s.onSackMessage(List.of("+1 Enchanted Coal (Mining Sack)", "+1 Enchanted Coal (Mining Sack)"), P, 0);
		assertEquals("b 1 Enchanted Sulphur; c 4 Sulphuric Coal; s 4 Sulphuric Coal; ", acts(only(s)));
		s.onChatLine("Moved 12 Enchanted Coal from your Sacks to your inventory.", P);
		// A key in the inventory is for a corpse, not for sale; ingredients held are not bought again.
		s.setInventory(List.of(Map.entry("Enchanted Coal", 12), Map.entry("Tungsten Key", 1), Map.entry("Enchanted Sulphur", 1)), P);
		assertEquals("c 4 Sulphuric Coal; s 4 Sulphuric Coal; ", acts(only(s)));
	}

	private static List<String> texts(SellPlan s, String family) {
		return s.details(SellPlan.find(s.entries(P), family), P).stream().map((l) -> l.text() + (l.right().isEmpty() ? "" : " | " + l.right())).toList();
	}

	@Test
	void detailsListTheWaysAndTheSteps() {
		SellPlan s = plan(Map.of("ENCHANTED_COAL", 25L));
		assertEquals(List.of("Coal | 46k", "Sende: 25 Enchanted Coal", "", "Yöntem (tıkla, seç)", "● Otomatik (en kârlı) | 46k",
			"○ Sulphuric Coal yap, sat §6★ en kârlı | 46k", "○ Enchanted yap, sat | 32,5k", "", "Yapılacaklar (tıkla: tarif ya da Bazaar)",
			"1. Satın al: Enchanted Sulphur | 2", "2. Craftla: Sulphuric Coal | 8", "3. Bazaar'a sat: Sulphuric Coal | 8", "Sende kalır: 1 Enchanted Coal"),
			texts(s, "ORE_COAL").stream().map((x) -> x.replace("46,0k", "46k")).toList());
		SellPlan.Entry e = only(s);
		assertEquals("bz Enchanted Sulphur", SellPlan.command(e.acts().get(0)));
		assertEquals("viewrecipe SULPHURIC_COAL", SellPlan.command(e.acts().get(1)));
	}

	@Test
	void aChosenWayIsUsedUntilThereIsTooLittle() {
		SellPlan s = plan(Map.of("ENCHANTED_COAL", 25L));
		s.choose("ORE_COAL", "ench");
		SellPlan.Entry e = only(s);
		assertEquals("s 25 Enchanted Coal; ", acts(e));
		assertEquals(25 * 1300, e.coins());
		assertTrue(e.mine());
		assertTrue(texts(s, "ORE_COAL").contains("● Enchanted yap, sat | 32,5k"));
		s.choose("ORE_COAL", null);
		assertFalse(only(s).mine());

		SellPlan few = plan(Map.of("ENCHANTED_COAL", 11L));
		few.choose("ORE_COAL", "sulphuric");
		assertEquals("s 11 Enchanted Coal; ", acts(only(few)));
		assertTrue(only(few).missed());
		assertTrue(texts(few, "ORE_COAL").contains("● Sulphuric Coal yap, sat | yetmiyor"));
		// A way the site no longer has is no choice.
		few.choose("ORE_COAL", "charcoal");
		assertFalse(only(few).missed());
		assertTrue(texts(few, "ORE_COAL").get(4).startsWith("● Otomatik"));
	}

	@Test
	void aMetalThatGoesAnotherWayGivesNoPlates() {
		SellPlan s = plan(Map.of("ENCHANTED_TUNGSTEN", 1280L, "ENCHANTED_UMBER", 640L));
		s.choose("TUNGSTEN", "plate");
		List<SellPlan.Entry> all = s.entries(P);
		assertEquals("f 8 Refined Tungsten; f 2 Tungsten Plate; s 2 Tungsten Plate; ", acts(SellPlan.find(all, "TUNGSTEN")));
		// The Tungsten Plate for Umber's Perfect Plate is bought.
		assertEquals("f 4 Refined Umber; f 1 Umber Plate; b 1 Tungsten Plate; b 1 Mithril Plate; f 1 Perfect Plate; s 1 Perfect Plate; ", acts(SellPlan.find(all, "UMBER")));
		assertEquals(40e6 - 9e6 - 13.5e6, SellPlan.find(all, "UMBER").coins(), 1);
	}

	@Test
	void heldPiecesBetweenTheStepsCountButKeysDoNot() {
		// 156 Enchanted short of a Refined: the Refined held still make a Plate; keys in a sack are for corpses.
		SellPlan s = plan(Map.of("REFINED_TUNGSTEN", 4L, "TUNGSTEN_KEY", 30L));
		s.choose("TUNGSTEN", "plate");
		assertEquals("f 1 Tungsten Plate; s 1 Tungsten Plate; ", acts(only(s)));
		assertTrue(plan(Map.of("TUNGSTEN_KEY", 30L)).entries(P).isEmpty());
	}

	@Test
	void gemTierCanBeChosen() {
		SellPlan s = plan(Map.of("FINE_RUBY_GEM", 85L));
		s.choose("GEM_RUBY", GemGuide.FINE);
		assertEquals("s 85 Fine Ruby Gemstone; ", acts(only(s)));
		assertTrue(only(s).mine());
		SellPlan few = plan(Map.of("FINE_RUBY_GEM", 5L));
		few.choose("GEM_RUBY", GemGuide.FLAWLESS);
		assertTrue(only(few).missed());
	}

	@Test
	void openSackIsReadAndShownInTheGuide() {
		SellPlan s = new SellPlan();
		assertEquals("ENCHANTED_COAL", s.onSackItem("§aEnchanted Coal", List.of("§8Enchanted", "§7Stored: §e1,225§7/60.5k"), P, 1000));
		assertNull(s.onSackItem("Glacite", List.of("Stored: 0/60.5k"), P, 1000));
		assertNull(s.onSackItem("Go Back", List.of("To Sack of Sacks"), P, 1000));
		// The sack message of the same changes comes later; one 31 s on counts.
		s.onSackMessage(List.of("+5 Enchanted Coal (Enchanted Mining Sack)"), P, 20_000);
		assertEquals(1, s.guide(java.util.Set.of("ENCHANTED_COAL"), P).size());
		SellPlan.Guide g = s.guide(java.util.Set.of("ENCHANTED_COAL"), P).get(0);
		assertEquals("→ Sulphuric Coal · Bazaar", g.head());
		assertEquals("Al: 102 Enchanted Sulphur · Craftla: 408 Sulphuric · Sat: 408 Sulphuric · Kalan: 1 Enchanted", g.detail());
		s.onSackMessage(List.of("+5 Enchanted Coal (Enchanted Mining Sack)"), P, 40_000);
		assertTrue(s.guide(java.util.Set.of("ENCHANTED_COAL"), P).get(0).detail().endsWith("Kalan: 6 Enchanted"));
		assertTrue(s.guide(java.util.Set.of("GLACITE"), P).isEmpty());
		// The API may be behind what was just read.
		s.setBase(Map.of("ENCHANTED_COAL", 7L, "GLACITE", 10L), 60_000);
		assertTrue(s.guide(java.util.Set.of("ENCHANTED_COAL"), P).get(0).detail().endsWith("Kalan: 6 Enchanted"));
	}

	@Test
	void olderSiteDataHasNoWays() {
		assertTrue(Prices.parse("{\"items\":{}}").ways().mats().isEmpty());
		assertTrue(Prices.parse("{\"items\":{},\"sell\":{\"mats\":5}}").ways().mats().isEmpty());
	}
}
