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
		// Ingredients held are not bought again.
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

	/** The same with what the site adds for its own total. */
	private static final Prices FULL = Prices.parse(JSON.substring(0, JSON.length() - 2) + ",\"tax\":1.25,"
		+ "\"held\":{\"TUNGSTEN\":[{\"id\":\"REFINED_TUNGSTEN\",\"v\":2500000},{\"id\":\"TUNGSTEN_KEY\",\"v\":3000000}]},"
		+ "\"forge\":{\"TUNGSTEN_KEY\":{\"v\":3000000}},"
		+ "\"groups\":[{\"id\":\"CORPSE\",\"name\":\"Corpse dropları\",\"items\":["
		+ "{\"id\":\"GOBLIN_EGG\",\"ways\":[{\"v\":1000},{\"v\":400,\"npc\":true},{\"p\":\"GOBLIN_OMELETTE\",\"k\":96,\"out\":1,\"v\":900000,\"cost\":4000,\"ah\":true,\"forge\":true},"
		+ "{\"p\":\"THIN\",\"k\":1,\"out\":1,\"v\":99000000,\"cost\":0,\"off\":true}]},"
		+ "{\"id\":\"SKELETON_KEY\",\"keep\":true,\"ways\":[{\"v\":5000000}]}]}],"
		+ "\"blocks\":[{\"id\":\"END\",\"raw\":{\"ENDER_STONE\":1},\"ench\":\"ENCHANTED_ENDSTONE\",\"ratio\":160,\"ways\":[{\"v\":900},{\"v\":320,\"npc\":true}]}],"
		+ "\"names\":{\"GOBLIN_EGG\":\"Goblin Egg\",\"SKELETON_KEY\":\"Skeleton Key\",\"GOBLIN_OMELETTE\":\"Goblin Omelette\",\"ENCHANTED_ENDSTONE\":\"Enchanted End Stone\"}}}");

	@Test
	void craftedFormsHeldAreSoldAsTheyAre() {
		SellPlan s = plan(Map.of("REFINED_TUNGSTEN", 7L, "TUNGSTEN_KEY", 2L, "TUNGSTEN", 50L));
		s.setProfile(new SellPlan.Profile(Map.of("ender", Map.of("TUNGSTEN_KEY", 1L, "TUNGSTEN", 9999L)), Map.of()));
		SellPlan.Entry e = s.entries(FULL).get(0);
		assertEquals("s 7 Refined Tungsten; s 3 Tungsten Key; ", acts(e));
		assertEquals(7 * 2.5e6 + 3 * 3e6, e.coins());
		assertEquals("hazır: 7 Refined Tungsten, 3 Tungsten Key", e.label());
		assertEquals(List.of("50 Tungsten"), e.left());
		// Next to what is made of the raw, which the Refined held don't go into.
		s = plan(Map.of("REFINED_TUNGSTEN", 7L, "ENCHANTED_TUNGSTEN", 192L));
		e = s.entries(FULL).get(0);
		assertEquals("f 1 Tungsten Key; s 1 Tungsten Key; s 7 Refined Tungsten; ", acts(e));
		assertEquals(3e6 + 7 * 2.5e6, e.coins());
		assertTrue(s.options("TUNGSTEN", FULL).stream().anyMatch((o) -> o.coins() == 3e6), "ways without the held ones");
		assertTrue(s.details(e, FULL).stream().anyMatch((l) -> l.text().equals("Elindeki hazır (olduğu gibi sat)")));
	}

	@Test
	void dropsBlocksAndForgeAreRowsOfTheirOwn() {
		SellPlan s = plan(Map.of("GOBLIN_EGG", 100L, "SKELETON_KEY", 1L, "ENDER_STONE", 330L, "ENCHANTED_ENDSTONE", 3L));
		s.setProfile(new SellPlan.Profile(Map.of(), Map.of("TUNGSTEN_KEY", 2)));
		List<SellPlan.Entry> all = s.entries(FULL);
		SellPlan.Entry c = SellPlan.find(all, "DROP_CORPSE");
		// One Omelette and 4 eggs as they are; the Skeleton Key is usually kept: shown, not counted.
		assertEquals(896_000 + 4_000, c.counted());
		assertEquals("100 Goblin Egg", c.label());
		assertEquals(2, c.items().size());
		assertEquals("viewrecipe GOBLIN_OMELETTE", SellPlan.command(c.acts().get(1)));
		assertEquals(5 * 900, SellPlan.find(all, "DROP_BLOCK").counted());
		assertEquals(6e6, SellPlan.find(all, "DROP_FORGE").counted());
		// Too few for a craft.
		assertEquals(95_000, SellPlan.find(plan(Map.of("GOBLIN_EGG", 95L)).entries(FULL), "DROP_CORPSE").coins());
		assertTrue(plan(Map.of("SKELETON_KEY", 1L)).entries(FULL).isEmpty());
	}

	@Test
	void theSitesTaxAndBoxesAreUsed() {
		SellPlan.Site t = SellPlan.Site.parse("MPC-METER 1\ntax=1.125\noff=HELD_TUNGSTEN,BLOCK,GEM\non=CD_SKELETON_KEY");
		SellPlan s = plan(Map.of("TUNGSTEN_KEY", 2L, "ENCHANTED_ENDSTONE", 3L, "SKELETON_KEY", 1L, "FINE_RUBY_GEM", 80L));
		s.useSite(t.tax(), t.ticks());
		double f = 98.875 / 98.75;
		List<SellPlan.Entry> all = s.entries(FULL);
		assertEquals(6e6 * f, SellPlan.find(all, "TUNGSTEN").coins(), 0.01);
		assertEquals(0, SellPlan.find(all, "TUNGSTEN").counted());
		assertEquals(0, SellPlan.find(all, "DROP_BLOCK").counted());
		assertEquals(5e6 * f, SellPlan.find(all, "DROP_CORPSE").counted(), 0.01);
		// To the NPC there is no tax.
		assertEquals(1_700_000, SellPlan.find(all, "GEM_RUBY").coins());
		assertNull(SellPlan.Site.parse("MPC-METER 1"));
		assertNull(SellPlan.Site.parse("tax=90"));
		assertNull(SellPlan.Site.parse("tax=x"));
	}

	@Test
	void profileHasTheForgeAndEssences() {
		SellPlan.Profile p = SellPlan.Profile.parse(com.google.gson.JsonParser.parseString("{\"currencies\":{\"essence\":{\"GOLD\":{\"current\":12}}},"
			+ "\"forge\":{\"forge_processes\":{\"forge_1\":{\"1\":{\"id\":\"TUNGSTEN_KEY\"},\"2\":{\"id\":\"TUNGSTEN_KEY\"}}}}}").getAsJsonObject(), Map.of());
		assertEquals(Map.of("TUNGSTEN_KEY", 2), p.forging());
		assertEquals(12L, p.storage().get("essence").get("ESSENCE_GOLD"));
		assertTrue(SellPlan.Profile.parse(new com.google.gson.JsonObject(), Map.of()).forging().isEmpty());
	}

	@Test
	void anOpenStoragePageReplacesTheApis() {
		SellPlan s = new SellPlan();
		s.setProfile(new SellPlan.Profile(Map.of("Ender Chest 1", Map.of("GOBLIN_EGG", 5L)), Map.of()));
		s.setStoragePage("Ender Chest 1", List.of(Map.entry("Goblin Egg", 2), Map.entry("Dirt", 64)), FULL);
		assertEquals(2000, SellPlan.find(s.entries(FULL), "DROP_CORPSE").coins());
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
