package com.mitocet.miningprofit;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrackerTest {
	private static final Prices PRICES = Prices.parse("""
		{"ts":1,"items":{
		 "TUNGSTEN":{"v":100,"fam":"TUNGSTEN","name":"Tungsten"},
		 "ENCHANTED_TUNGSTEN":{"v":16000,"fam":"TUNGSTEN","name":"Enchanted Tungsten"},
		 "ROUGH_ONYX_GEM":{"v":5,"fam":"GEM_ONYX","name":"Rough Onyx Gemstone"},
		 "FLAWED_ONYX_GEM":{"v":400,"fam":"GEM_ONYX","name":"Flawed Onyx Gemstone"},
		 "GLOSSY_GEMSTONE":{"v":1000000,"fam":"GLOSSY_GEMSTONE","name":"Glossy Gemstone"},
		 "GLACITE":{"v":10,"fam":"GLACITE","name":"Glacite"},
		 "ENCHANTED_GLACITE":{"v":1600,"fam":"GLACITE","name":"Enchanted Glacite"},
		 "UMBER_KEY":{"v":50000,"name":"Umber Key"},
		 "ENCHANTED_BREAD":{"v":300,"name":"Enchanted Bread"},
		 "GLACITE_AMALGAMATION":{"v":2000000,"name":"Glacite Amalgamation"},
		 "ESSENCE_FOSSIL":{"v":1500},
		 "TUSK_FOSSIL":{"v":120000,"name":"Tusk Fossil"},
		 "FOSSIL_THE_FISH":{"v":38000,"name":"Fossil the Fish"},
		 "ENCHANTMENT_PALEONTOLOGIST_1":{"v":2000},
		 "DYE_FOSSIL":{"v":12000000},
		 "ENCHANTMENT_ICE_COLD_1":{"v":5000000},
		 "DYE_FROSTBITTEN":{"v":290000000},
		 "DEAD_MANS_CHESTPLATE":{"v":147000},
		 "GLACITE_JEWEL":{"v":100000,"name":"Glacite Jewel"},
		 "FINE_ONYX_GEM":{"v":30000,"fam":"GEM_ONYX","name":"Fine Onyx Gemstone"}
		}}""");

	private Tracker running() {
		Tracker t = new Tracker(() -> PRICES);
		t.start(0);
		return t;
	}

	@Test
	void settledApiDifferenceDropsOnlyItsWarning() {
		Tracker t = running();
		t.warn("Sack mesajı okunamadı");
		t.warn(Tracker.API_WARNING + "15 itemde fark: mod 4,92M, gerçek ~6,22M");
		assertTrue(t.clearApiWarnings());
		assertEquals(List.of("Sack mesajı okunamadı"), t.warnings);
		assertFalse(t.clearApiWarnings());
	}

	@Test
	void endClearsSessionKeepsTotal() {
		Tracker t = running();
		t.onSackMessage(List.of("  +1,000 Tungsten (Mining Sack)"), 1000);
		t.end(60_000);
		assertFalse(t.running());
		assertEquals(0, t.sessionCoins, 1e-9);
		assertEquals(0, t.sessionMs(120_000));
		assertEquals(1000 * 100, t.totalCoins, 1e-9);
		assertEquals(60_000, t.totalMs(120_000));
	}

	@Test
	void sackAddsMiningItems() {
		Tracker t = running();
		double c = t.onSackMessage(List.of("Added items:\n  +1,000 Tungsten (Mining Sack)\n  +20 Rough Onyx Gemstone (Gemstone Sack)\n  +5 Enchanted Bread (Agronomy Sack)"), 1000);
		assertEquals(1000 * 100 + 20 * 5, c, 1e-9);
		assertEquals(c, t.sessionCoins, 1e-9);
	}

	@Test
	void sameHoverOnTwoPiecesCountsOnce() {
		Tracker t = running();
		String added = "Added items:\n  +1,000 Tungsten (Mining Sack)\n  +3 Enchanted Tungsten (Mining Sack)";
		String removed = "Removed items:\n  -10 Rough Onyx Gemstone (Gemstone Sack)";
		double c = t.onSackMessage(List.of(added, added, removed, removed), 1000);
		assertEquals(1000 * 100 + 3 * 16000, c, 1e-9);
	}

	@Test
	void compactingIsNotCounted() {
		Tracker t = running();
		double c = t.onSackMessage(List.of("  +1 Enchanted Tungsten (Mining Sack)", "  -160 Tungsten (Mining Sack)"), 1000);
		assertEquals(0, c, 1e-9);
	}

	@Test
	void takingOutIsNotNegative() {
		Tracker t = running();
		double c = t.onSackMessage(List.of("  +10 Rough Onyx Gemstone (Gemstone Sack)", "  -5 Enchanted Tungsten (Mining Sack)"), 1000);
		assertEquals(50, c, 1e-9);
	}

	@Test
	void corpseLootCountsOnceWithSack() {
		Tracker t = running();
		String loot = """
			▬▬▬▬▬▬▬▬▬▬▬▬▬▬
			  UMBER CORPSE LOOT!\s
			  REWARDS
			    Umber Key x2
			    Tungsten x300
			    +2,000 Glacite Powder
			▬▬▬▬▬▬▬▬▬▬▬▬▬▬""";
		double c = 0;
		for (String line : Tracker.lines(loot)) c += t.onChatLine(line, 1000);
		assertEquals(2 * 50000 + 300 * 100, c, 1e-9);
		// The Tungsten from the corpse arrives in the sacks with 200 mined ones.
		double s = t.onSackMessage(List.of("  +500 Tungsten (Mining Sack)"), 20_000);
		assertEquals(200 * 100, s, 1e-9);
		assertEquals(c + s, t.sessionCoins, 1e-9);
	}

	@Test
	void pristineCountsOnceWithSack() {
		Tracker t = running();
		// As SkyHanni's REGEX-TEST, with the symbol before the gem name.
		double c = t.onChatLine("§d§lPRISTINE! §r§fYou found §r§a☘ Flawed Onyx Gemstone §r§8x20§r§f!", 1000);
		assertEquals(20 * 400, c, 1e-9);
		// The sack message shows the 20 Flawed with 5 more from elsewhere and mined Rough.
		double s = t.onSackMessage(List.of("  +25 Flawed Onyx Gemstone (Gemstone Sack)\n  +100 Rough Onyx Gemstone (Gemstone Sack)"), 20_000);
		assertEquals(5 * 400 + 100 * 5, s, 1e-9);
		assertEquals(c + s, t.sessionCoins, 1e-9);
	}

	@Test
	void pristineCountsWhenSackMessageIsLost() {
		Tracker t = running();
		t.onChatLine("PRISTINE! You found ❈ Flawed Onyx Gemstone x3!", 1000);
		t.onChatLine("PRISTINE! You found ❈ Flawed Onyx Gemstone x1,200!", 2000);
		t.onWorldChange(3000);
		assertEquals(1203 * 400, t.sessionCoins, 1e-9);
		// Long after: a new sack message counts in full.
		assertEquals(10 * 400, t.onSackMessage(List.of("  +10 Flawed Onyx Gemstone (Gemstone Sack)"), 200_000), 1e-9);
	}

	@Test
	void pristineInInventoryCountsOnce() {
		Tracker t = running();
		t.onInventory(inv("Diamond Pickaxe", 1), 0);
		t.onChatLine("PRISTINE! You found ☘ Flawed Onyx Gemstone x4!", 10_000);
		// Sacks full: the 4 land in the inventory.
		t.onInventory(inv("Diamond Pickaxe", 1, "Flawed Onyx Gemstone", 4), 10_500);
		assertEquals(4 * 400, t.sessionCoins, 1e-9);
	}

	@Test
	void pristineTellsSackCheck() {
		Tracker t = new Tracker(() -> PRICES);
		java.util.Map<String, Long> seen = new java.util.HashMap<>();
		t.corpseMining = (id, n) -> seen.merge(id, n, Long::sum);
		// Stopped: no coins, but the sack check still hears of it.
		assertEquals(0, t.onChatLine("PRISTINE! You found ☘ Flawed Onyx Gemstone x7!", 1000), 1e-9);
		assertEquals(Map.of("FLAWED_ONYX_GEM", 7L), seen);
	}

	@Test
	void pristineHiddenInShortSackListIsKnown() {
		Tracker t = running();
		t.onChatLine("PRISTINE! You found ☘ Flawed Onyx Gemstone x20!", 1000);
		t.onSackMessage(List.of("  +100 Rough Onyx Gemstone (Gemstone Sack)\n+20 other items."), 20_000);
		assertFalse(t.truncatedUnknown);
		assertEquals(20 * 400 + 100 * 5, t.sessionCoins, 1e-9);
	}

	private static List<Map.Entry<String, Integer>> inv(Object... nameCount) {
		java.util.ArrayList<Map.Entry<String, Integer>> out = new java.util.ArrayList<>();
		for (int i = 0; i < nameCount.length; i += 2) out.add(Map.entry((String) nameCount[i], (Integer) nameCount[i + 1]));
		return out;
	}

	@Test
	void putFromInventoryIsNotCounted() {
		Tracker t = running();
		t.onInventory(inv("§aTungsten", 500, "Diamond Pickaxe", 1), 1000);
		t.onInventory(inv("Diamond Pickaxe", 1), 2000);
		// 500 came from the inventory, 200 were mined.
		double c = t.onSackMessage(List.of("  +700 Tungsten (Mining Sack)"), 20_000);
		assertEquals(200 * 100, c, 1e-9);
		// Used up: the next message counts in full.
		assertEquals(300 * 100, t.onSackMessage(List.of("  +300 Tungsten (Mining Sack)"), 40_000), 1e-9);
	}

	@Test
	void fromStashIsCounted() {
		Tracker t = running();
		t.onInventory(inv("Diamond Pickaxe", 1), 1000);
		t.onInventory(inv("Diamond Pickaxe", 1), 2000);
		assertEquals(2000 * 10, t.onSackMessage(List.of("  +2,000 Glacite (Glacite Sack)"), 20_000), 1e-9);
	}

	@Test
	void oldInventoryChangeIsForgotten() {
		Tracker t = running();
		t.onInventory(inv("Tungsten", 500), 1000);
		t.onInventory(inv(), 2000);
		assertEquals(500 * 100, t.onSackMessage(List.of("  +500 Tungsten (Mining Sack)"), 2000 + Tracker.INVENTORY_MS + 1), 1e-9);
	}

	@Test
	void craftingGlaciteFromSacksChangesNothing() {
		Tracker t = running();
		t.onInventory(inv(), 0);
		// 1,600 Glacite crafted out of the sacks into 10 Enchanted Glacite (lands in the inventory),
		// while 1,000 Glacite were mined.
		t.onInventory(inv("Enchanted Glacite", 10), 5000);
		double a = t.onSackMessage(List.of("  +1,000 Glacite (Glacite Sack)\n  -1,600 Glacite (Glacite Sack)"), 10_000);
		assertEquals(1000 * 10, a, 1e-9);
		// The Enchanted Glacite is put back into the sacks while 500 more are mined.
		t.onInventory(inv(), 15_000);
		double b = t.onSackMessage(List.of("  +500 Glacite (Glacite Sack)\n  +10 Enchanted Glacite (Glacite Sack)"), 30_000);
		assertEquals(500 * 10, b, 1e-9);
		assertEquals("Glacite: 1.500 · 15,0k", Breakdown.rowText("Glacite", t.sessionBreakdown.rows(Breakdown.OTHER).get(0).getValue()));
	}

	@Test
	void craftAndPutBackInOneSackMessage() {
		Tracker t = running();
		t.onInventory(inv(), 0);
		t.onInventory(inv("Enchanted Glacite", 10), 5000);
		t.onInventory(inv(), 8000);
		double c = t.onSackMessage(List.of("  +1,000 Glacite (Glacite Sack)\n  -1,600 Glacite (Glacite Sack)\n  +10 Enchanted Glacite (Glacite Sack)"), 20_000);
		assertEquals(1000 * 10, c, 1e-9);
	}

	@Test
	void craftPutBackComesBeforeTakeOutMessage() {
		Tracker t = running();
		t.onInventory(inv(), 0);
		t.onInventory(inv("Enchanted Glacite", 10), 5000);
		t.onInventory(inv(), 8000);
		// Put back message first, then the taking out one.
		assertEquals(0, t.onSackMessage(List.of("  +10 Enchanted Glacite (Glacite Sack)"), 10_000), 1e-9);
		assertEquals(300 * 10, t.onSackMessage(List.of("  +300 Glacite (Glacite Sack)\n  -1,600 Glacite (Glacite Sack)"), 20_000), 1e-9);
	}

	@Test
	void craftInSacksOverTwoMessages() {
		Tracker t = running();
		// /craft takes 1,600 Glacite from the sacks and puts 10 Enchanted Glacite back in.
		assertEquals(1000 * 10, t.onSackMessage(List.of("  +1,000 Glacite (Glacite Sack)\n  -1,600 Glacite (Glacite Sack)"), 10_000), 1e-9);
		assertEquals(500 * 10, t.onSackMessage(List.of("  +500 Glacite (Glacite Sack)\n  +10 Enchanted Glacite (Glacite Sack)"), 30_000), 1e-9);
	}

	@Test
	void usingAHigherTierDoesNotCostMinedItems() {
		Tracker t = running();
		// A forge takes Enchanted Glacite from the sacks while Glacite is mined.
		assertEquals(1000 * 10, t.onSackMessage(List.of("  -256 Enchanted Glacite (Glacite Sack)\n  +1,000 Glacite (Glacite Sack)"), 10_000), 1e-9);
	}

	@Test
	void stashPutIntoSacksIsCounted() {
		Tracker t = running();
		t.onInventory(inv(), 0);
		t.onChatLine("You picked up 2,000 items from your material stash!", 1000);
		// Counted as it comes into the inventory, not again when put into the sacks.
		assertEquals(2000 * 10, t.onInventory(inv("Glacite", 2000), 1500), 1e-9);
		t.onInventory(inv(), 8000);
		assertEquals(0, t.onSackMessage(List.of("  +2,000 Glacite (Glacite Sack)"), 20_000), 1e-9);
		assertEquals(2000 * 10, t.sessionCoins, 1e-9);
	}

	@Test
	void stashCraftedInInventoryIsCounted() {
		Tracker t = running();
		t.onInventory(inv(), 0);
		t.onStashPickup(1000);
		t.onInventory(inv("Glacite", 1600), 1500);
		t.onInventory(inv("Enchanted Glacite", 10), 30_000);
		t.onInventory(inv(), 40_000);
		assertEquals(0, t.onSackMessage(List.of("  +10 Enchanted Glacite (Glacite Sack)"), 50_000), 1e-9);
		assertEquals(10 * 1600, t.sessionCoins, 1e-9);
	}

	@Test
	void stashCraftedInAGridIsCounted() {
		Tracker t = running();
		t.onInventory(inv(), 0);
		t.onStashPickup(1000);
		t.onInventory(inv("Glacite", 1600), 1500);
		// Glacite goes into a crafting grid (a menu), later the Enchanted Glacite comes out.
		t.onMenu(true, 19_000);
		t.onInventory(inv(), 20_000);
		t.onInventory(inv("Enchanted Glacite", 10), 25_000);
		t.onMenu(false, 26_000);
		t.onInventory(inv(), 30_000);
		assertEquals(0, t.onSackMessage(List.of("  +10 Enchanted Glacite (Glacite Sack)"), 40_000), 1e-9);
		assertEquals(10 * 1600, t.sessionCoins, 1e-9);
	}

	@Test
	void takenOutOfTheSacksWithoutAMenuIsTakenBack() {
		Tracker t = running();
		t.onInventory(inv(), 0);
		// Came into the inventory with no menu and no "Moved" message: counted for now…
		assertEquals(500 * 10, t.onInventory(inv("Glacite", 500), 1000), 1e-9);
		// …until the sack message shows it came out of the sacks.
		assertEquals(0, t.onSackMessage(List.of("  -500 Glacite (Glacite Sack)"), 20_000), 1e-9);
		assertEquals(0, t.sessionCoins, 1e-9);
		assertTrue(t.sessionBreakdown.rows(Breakdown.OTHER).isEmpty() || t.sessionBreakdown.total(Breakdown.OTHER) < 1e-9);
	}

	@Test
	void nothingCountedWhenStopped() {
		Tracker t = new Tracker(() -> PRICES);
		assertEquals(0, t.onSackMessage(List.of("  +1,000 Tungsten (Mining Sack)"), 0), 1e-9);
	}

	@Test
	void breakdownByCategory() {
		Tracker t = running();
		// Pristine drops Flawed gems, Compact drops Enchanted items: both counted with their own value.
		t.onSackMessage(List.of("  +1,200 Rough Onyx Gemstone (Gemstone Sack)\n  +15 Flawed Onyx Gemstone (Gemstone Sack)",
			"  +3,200 Tungsten (Mining Sack)\n  +12 Enchanted Tungsten (Mining Sack)\n  +1 Glossy Gemstone (Mining Sack)"), 1000);
		Breakdown b = t.sessionBreakdown;
		assertEquals(List.of(Breakdown.FIESTA, Breakdown.METAL, Breakdown.GEMSTONE), b.categories());
		assertEquals(1200 * 5 + 15 * 400, b.total(Breakdown.GEMSTONE), 1e-9);
		assertEquals("Onyx: 1.200 Rough, 15 Flawed · 12,0k", Breakdown.rowText("Onyx", b.rows(Breakdown.GEMSTONE).get(0).getValue()));
		assertEquals("Tungsten: 3.200, 12 Enchanted · 512,0k", Breakdown.rowText("Tungsten", b.rows(Breakdown.METAL).get(0).getValue()));
		assertEquals(t.totalCoins, t.totalBreakdown.total(Breakdown.METAL) + t.totalBreakdown.total(Breakdown.FIESTA) + t.totalBreakdown.total(Breakdown.GEMSTONE), 1e-9);
		// A new session starts an empty breakdown; the total keeps it.
		t.start(2000);
		assertEquals(List.of(), t.sessionBreakdown.categories());
		assertEquals(3, t.totalBreakdown.categories().size());
	}

	@Test
	void corpseLootHasItsOwnCategory() {
		Tracker t = running();
		for (String line : Tracker.lines("  UMBER CORPSE LOOT!\n  REWARDS\n    Umber Key x2\n    Tungsten x300")) t.onChatLine(line, 1000);
		t.onSackMessage(List.of("  +500 Tungsten (Mining Sack)"), 20_000);
		Breakdown b = t.sessionBreakdown.view(Breakdown.Corpses.ALL_LESS_KEYS);
		assertEquals(List.of(Breakdown.CORPSE, Breakdown.METAL), b.categories());
		assertEquals(2 * 50000 + 300 * 100, b.total(Breakdown.CORPSE), 1e-9);
		assertEquals("Tungsten: 200 · 20,0k", Breakdown.rowText("Tungsten", b.rows(Breakdown.METAL).get(0).getValue()));
	}

	@Test
	void categories() {
		assertEquals(Breakdown.METAL, Breakdown.category("UMBER"));
		assertEquals(Breakdown.OTHER, Breakdown.category("GLACITE"));
		assertEquals(Breakdown.OTHER, Breakdown.category("SUSPICIOUS_SCRAP"));
		assertEquals(Breakdown.FIESTA, Breakdown.category("REFINED_MINERAL"));
		assertEquals("Hard Stone", Breakdown.rowName("HARD_STONE"));
		assertEquals("Flawless", Breakdown.unit("FLAWLESS_RUBY_GEM", "GEM_RUBY"));
	}

	@Test
	void timeHasSeconds() {
		assertEquals("42sn", Format.time(42_500));
		assertEquals("5dk 07sn", Format.time(307_000));
		assertEquals("1sa 05dk 07sn", Format.time(3_907_000));
	}

	@Test
	void perHour() {
		assertEquals(2_000_000, Tracker.perHour(1_000_000, 1_800_000), 1e-6);
	}

	@Test
	void unreadableSackMessageWarns() {
		Tracker t = running();
		t.onSackMessage(List.of("Something new: 1,000 Tungsten"), 1000);
		assertEquals(List.of("Sack mesajı okunamadı (biçim farklı)"), t.warnings);
	}

	@Test
	void sameSackMessageTwiceWarns() {
		Tracker t = running();
		t.onSackMessage(List.of("  +10 Tungsten (Mining Sack)"), 1000);
		t.onSackMessage(List.of("  +10 Tungsten (Mining Sack)"), 2000);
		assertEquals(List.of("Aynı sack mesajı iki kez geldi"), t.warnings);
		t.onSackMessage(List.of("  +10 Tungsten (Mining Sack)"), 30_000);
		assertEquals(1, t.warnings.size());
	}

	@Test
	void unknownMiningItemAndCutListWarn() {
		Tracker t = running();
		t.onSackMessage(List.of("Added items:\n  +5 Flawless Onyx Gemstone (Gemstone Sack)\n  +3 Wheat (Agronomy Sack)\n  and 12 other items"), 1000);
		assertEquals(List.of("Tanınmayan item: Flawless Onyx Gemstone",
			"Sack listesi kısa kesilmiş: 12 item görünmedi (mining itemi varsa /kazanc kontrol bulur)"), t.warnings);
		assertTrue(t.truncatedUnknown);
	}

	@Test
	void cutListHidingOnlyCorpseLootDoesNotWarn() {
		Tracker t = running();
		t.onChatLine("  UMBER CORPSE LOOT! ", 1000);
		t.onChatLine("  REWARDS", 1000);
		t.onChatLine("    \u2618 Flawed Onyx Gemstone x40", 1000);
		t.onChatLine("    Green Goblin Egg x2", 1000);
		t.onChatLine("    Glacite Powder x5,550", 1000);
		t.onChatLine("\u25ac\u25ac\u25ac", 1000);
		double corpse = t.sessionCoins;
		assertEquals(40 * 400, corpse, 1e-9);
		// The list shows the Tungsten mined, hides the 40 Onyx and the 2 eggs from the loot.
		double c = t.onSackMessage(List.of("Added items:\n  +1,000 Tungsten (Mining Sack)\n  +42 other items.\n"), 5000);
		assertEquals(1000 * 100, c, 1e-9);
		assertEquals(List.of(), t.warnings);
		assertFalse(t.truncatedUnknown);
		// The loot was the hidden part: a later sack message showing Onyx counts it as mined.
		assertEquals(10 * 400, t.onSackMessage(List.of("Added items:\n  +10 \u2618 Flawed Onyx Gemstone (Gemstones Sack)"), 9000), 1e-9);
	}

	@Test
	void cutListHidingMoreThanCorpseLootWarns() {
		Tracker t = running();
		t.onChatLine("  UMBER CORPSE LOOT! ", 1000);
		t.onChatLine("  REWARDS", 1000);
		t.onChatLine("    Flawed Onyx Gemstone x40", 1000);
		t.onChatLine("\u25ac\u25ac\u25ac", 1000);
		t.onSackMessage(List.of("Added items:\n  +1,000 Tungsten (Mining Sack)\n  +100 other items.\n"), 5000);
		assertEquals(List.of("Sack listesi kısa kesilmiş: 60 item görünmedi (mining itemi varsa /kazanc kontrol bulur)"), t.warnings);
		assertTrue(t.truncatedUnknown);
	}

	@Test
	void realCutListAfterLapisCorpseDoesNotWarn() throws Exception {
		java.nio.file.Path f = java.nio.file.Path.of("src/test/resources/replay/gercek-kisa-liste-corpse.jsonl");
		Replay.Result r = Replay.run(java.nio.file.Files.readAllLines(f, java.nio.charset.StandardCharsets.UTF_8));
		assertEquals(List.of(), r.mismatches());
		assertEquals(List.of(), r.tracker().warnings);
	}

	@Test
	void corpseWithoutRewardsWarns() {
		Tracker t = running();
		for (String line : Tracker.lines("  UMBER CORPSE LOOT!\n  Something else\n")) t.onChatLine(line, 1000);
		t.onChatLine("", 1100);
		assertEquals(List.of("Corpse ödülleri okunamadı"), t.warnings);
		Tracker ok = running();
		for (String line : Tracker.lines("  UMBER CORPSE LOOT!\n  REWARDS\n    Umber Key x2\n")) ok.onChatLine(line, 1000);
		ok.onChatLine("", 1100);
		assertEquals(List.of(), ok.warnings);
	}

	@Test
	void startClearsWarnings() {
		Tracker t = running();
		t.onSackMessage(List.of("nothing"), 1000);
		t.start(2000);
		assertEquals(List.of(), t.warnings);
	}

	@Test
	void timeStopsWhileIdleAndGoesOnWithTheNextEarning() {
		Tracker t = running();
		t.onSackMessage(List.of("  +10 Tungsten (Mining Sack)"), 30_000);
		// Nothing for a long while: the time stops 90 s after the last earning.
		assertFalse(t.idle(100_000));
		assertTrue(t.idle(200_000));
		assertEquals(120_000, t.sessionMs(200_000));
		assertEquals(120_000, t.sessionMs(500_000));
		// Earning again starts the time from there.
		t.onSackMessage(List.of("  +10 Tungsten (Mining Sack)"), 500_000);
		assertFalse(t.idle(500_000));
		assertEquals(130_000, t.sessionMs(510_000));
		assertEquals(130_000, t.totalMs(510_000));
		t.stop(520_000);
		assertEquals(140_000, t.sessionMs(900_000));
	}

	@Test
	void idlePauseCanBeOff() {
		Tracker t = running();
		t.idleMs = 0;
		assertFalse(t.idle(1_000_000));
		assertEquals(1_000_000, t.sessionMs(1_000_000));
	}

	@Test
	void supercraftedItemsAreNotCounted() {
		Tracker t = running();
		t.onSackMessage(List.of("  -1,600 Glacite (Glacite Sack)"), 1000);
		t.onChatLine("You Supercrafted Enchanted Glacite x10!", 2000);
		double c = t.onSackMessage(List.of("  +10 Enchanted Glacite (Glacite Sack)\n  +50 Glacite (Glacite Sack)"), 20_000);
		assertEquals(50 * 10, c, 1e-9);
		// Only that one sack message: later Enchanted Glacite (e.g. from Compact) counts again.
		assertEquals(1600, t.onSackMessage(List.of("  +1 Enchanted Glacite (Glacite Sack)"), 50_000), 1e-9);
	}

	@Test
	void oldSupercraftIsForgotten() {
		Tracker t = running();
		t.onChatLine("You Supercrafted Enchanted Glacite!", 1000);
		assertEquals(1600, t.onSackMessage(List.of("  +1 Enchanted Glacite (Glacite Sack)"), 40_000), 1e-9);
	}

	@Test
	void nothingCountedThroughTheSackMenu() {
		Tracker t = running();
		t.onSackMenu(true, 1000);
		assertEquals(0, t.onSackMessage(List.of("  +100 Tungsten (Mining Sack)"), 2000), 1e-9);
		t.onSackMenu(false, 3000);
		assertEquals(0, t.onSackMessage(List.of("  +100 Tungsten (Mining Sack)"), 10_000), 1e-9);
		assertEquals(100 * 100, t.onSackMessage(List.of("  +100 Tungsten (Mining Sack)"), 20_000), 1e-9);
		assertTrue(Tracker.isSackMenu("Mining Sack"));
		assertTrue(Tracker.isSackMenu("Sack of Sacks"));
		assertFalse(Tracker.isSackMenu("Chest"));
	}

	@Test
	void stashStillCountsThroughTheSackMenu() {
		Tracker t = running();
		t.onInventory(List.of(), 0);
		t.onStashPickup(1000);
		assertEquals(100 * 100, t.onInventory(List.of(Map.entry("Tungsten", 100)), 1500), 1e-9);
		t.onSackMenu(true, 2000);
		t.onMenu(true, 2000);
		t.onInventory(List.of(), 2500);
		assertEquals(0, t.onSackMessage(List.of("  +100 Tungsten (Mining Sack)"), 3000), 1e-9);
		assertEquals(100 * 100, t.sessionCoins, 1e-9);
	}

	private static void corpse(Tracker t, String type, long now) {
		for (String line : Tracker.lines("  " + type + " CORPSE LOOT!\n  REWARDS\n    Tungsten x10")) t.onChatLine(line, now);
		t.onChatLine("", now + 100);
	}

	@Test
	void paidCorpsesCountPerType() {
		Tracker t = running();
		corpse(t, "UMBER", 1000);
		corpse(t, "LAPIS", 20_000);
		corpse(t, "VANGUARD", 40_000);
		Breakdown b = t.sessionBreakdown.copy();
		assertEquals(3000, t.sessionCoins, 1e-9);
		double vanguardKey = b.paidKeys.get("VANGUARD") == null ? 0 : b.paidKeys.get("VANGUARD").coins;
		// Umber on, Vanguard off: neither the Vanguard loot nor its key counts.
		Breakdown.Corpses umber = new Breakdown.Corpses(java.util.Set.of("UMBER"), true);
		assertEquals(2000 - 50_000, Tracker.net(3000, b, umber), 1e-9);
		assertEquals(2000, b.view(umber).total(Breakdown.CORPSE), 1e-9);
		assertEquals("Anahtar: 1 Umber Key · -50,0k", b.view(umber).keyText());
		assertEquals(2000, Tracker.net(3000, b, new Breakdown.Corpses(java.util.Set.of("UMBER"), false)), 1e-9);
		// Nothing paid counts: only Lapis, also with the key setting left on.
		Breakdown.Corpses none = new Breakdown.Corpses(java.util.Set.of(), true);
		assertEquals(1000, Tracker.net(3000, b, none), 1e-9);
		assertEquals(null, b.view(none).keyText());
		assertEquals(3000 - 50_000 - vanguardKey, Tracker.net(3000, b, Breakdown.Corpses.ALL_LESS_KEYS), 1e-9);
		// Corpse Loot per corpse type, with the number looted and its own key.
		List<Breakdown.CorpseGroup> g = b.corpseGroups(umber);
		assertEquals(List.of("Lapis (1 corpse)", "Umber (1 corpse)"), g.stream().map(Breakdown.CorpseGroup::title).toList());
		assertEquals(1000, g.get(0).coins(), 1e-9);
		assertEquals(1000 - 50_000, g.get(1).coins(), 1e-9);
		assertEquals("Anahtar: 1 Umber Key · -50,0k", g.get(1).loot().keyText());
		assertEquals(3, b.corpseGroups(Breakdown.Corpses.ALL).size());
		assertEquals(List.of("Lapis (1 corpse)"), b.corpseGroups(none).stream().map(Breakdown.CorpseGroup::title).toList());
		// A deleted session takes its typed keys out of Toplam too.
		Breakdown total = t.totalBreakdown.copy();
		total.subtract(b);
		assertTrue(total.paidKeys.isEmpty());
		assertTrue(total.corpses.isEmpty());
		assertEquals(0, total.keyCoins, 1e-9);
	}

	@Test
	void oldPaidLootWithoutTypeCountsOnlyWithAllTypes() {
		Breakdown b = new Breakdown();
		b.addCoins(Breakdown.KEYED, "Tungsten", 700);
		b.addCoins(Breakdown.CORPSE, "Tungsten", 300);
		b.keys.put("Skeleton Key", 1.0);
		b.keyCoins = 400;
		b.paidKeys = null;
		assertEquals(300, Tracker.net(1000, b, new Breakdown.Corpses(java.util.Set.of("UMBER", "VANGUARD"), true)), 1e-9);
		assertEquals(600, Tracker.net(1000, b, Breakdown.Corpses.ALL_LESS_KEYS), 1e-9);
		assertEquals(List.of("Lapis", "Türü bilinmeyen (eski)"),
			b.corpseGroups(Breakdown.Corpses.ALL_LESS_KEYS).stream().map(Breakdown.CorpseGroup::title).toList());
		assertEquals(300, b.corpseGroups(Breakdown.Corpses.ALL_LESS_KEYS).get(1).coins(), 1e-9);
		assertEquals("Anahtar: 1 Skeleton Key · -400", b.view(Breakdown.Corpses.ALL_LESS_KEYS).keyText());
	}

	@Test
	void corpseKeysAreKeptApart() {
		Tracker t = running();
		corpse(t, "UMBER", 1000);
		corpse(t, "LAPIS", 20_000);
		corpse(t, "UMBER", 40_000);
		Breakdown b = t.sessionBreakdown;
		// Every corpse is read; what shows depends on /kazanc corpse and /kazanc anahtar.
		assertEquals(3 * 10 * 100, t.sessionCoins, 1e-9);
		assertEquals(2 * 50000, b.keyCoins, 1e-9);
		assertEquals("Anahtar: 2 Umber Key · -100,0k", b.keyText());
		// Off: only the Lapis corpse counts, keys not taken off.
		assertEquals(1000, Tracker.net(t.sessionCoins, b, Breakdown.Corpses.LAPIS), 1e-9);
		Breakdown off = b.view(Breakdown.Corpses.LAPIS);
		assertEquals(List.of(Breakdown.CORPSE), off.categories());
		assertEquals(1000, off.total(Breakdown.CORPSE), 1e-9);
		assertEquals(null, off.keyText());
		// On: all three count, less the two keys, all under Corpse Loot.
		assertEquals(3000 - 100_000, Tracker.net(t.sessionCoins, b, Breakdown.Corpses.ALL_LESS_KEYS), 1e-9);
		Breakdown on = b.view(Breakdown.Corpses.ALL_LESS_KEYS);
		assertEquals(List.of(Breakdown.CORPSE), on.categories());
		assertEquals(3000, on.total(Breakdown.CORPSE), 1e-9);
		assertEquals("Tungsten: 30 · 3,0k", Breakdown.rowText("Tungsten", on.rows(Breakdown.CORPSE).get(0).getValue()));
		assertEquals("Anahtar: 2 Umber Key · -100,0k", on.keyText());
		// Loot counted but keys not taken off (/kazanc corpse on, /kazanc anahtar off).
		assertEquals(3000, Tracker.net(t.sessionCoins, b, Breakdown.Corpses.ALL), 1e-9);
		Breakdown all = b.view(Breakdown.Corpses.ALL);
		assertEquals(3000, all.total(Breakdown.CORPSE), 1e-9);
		assertEquals(null, all.keyText());
		assertEquals(2 * 50000, t.totalBreakdown.keyCoins, 1e-9);
		t.end(60_000);
		assertEquals(0, t.sessionBreakdown.keyCoins, 1e-9);
		assertEquals(null, t.sessionBreakdown.keyText());
		assertEquals(2 * 50000, t.totalBreakdown.keyCoins, 1e-9);
	}

	@Test
	void resourcefulKeepsTheKey() {
		Tracker t = running();
		// Before the loot...
		t.onChatLine("LUCKY! Your Resourceful perk saved your key from being consumed!", 1000);
		corpse(t, "UMBER", 1500);
		assertEquals(0, t.sessionBreakdown.keyCoins, 1e-9);
		// ...or among its lines.
		t.onChatLine("  UMBER CORPSE LOOT!", 30_000);
		t.onChatLine("LUCKY! Your Resourceful perk saved your key from being consumed!", 30_100);
		t.onChatLine("  REWARDS", 30_200);
		t.onChatLine("    Tungsten x10", 30_300);
		t.onChatLine("", 30_400);
		assertEquals(0, t.sessionBreakdown.keyCoins, 1e-9);
		// A kept key still makes it a keyed corpse: its loot counts only with key costs on.
		assertEquals(0, Tracker.net(t.sessionCoins, t.sessionBreakdown, Breakdown.Corpses.LAPIS), 1e-9);
		assertEquals(2000, Tracker.net(t.sessionCoins, t.sessionBreakdown, Breakdown.Corpses.ALL_LESS_KEYS), 1e-9);
		// The next corpse uses its key again.
		corpse(t, "UMBER", 32_000);
		assertEquals(50000, t.sessionBreakdown.keyCoins, 1e-9);
	}

	@Test
	void droppedAndPickedUpAgainIsNotCountedTwice() {
		Tracker t = running();
		t.onInventory(inv(), 0);
		assertEquals(500 * 10, t.onInventory(inv("Glacite", 500), 1000), 1e-9);
		// Q: 200 dropped on the ground (no menu open), picked up again 5 s later.
		t.onInventory(inv("Glacite", 300), 2000);
		assertEquals(0, t.onInventory(inv("Glacite", 500), 7000), 1e-9);
		// Newly mined ones still count.
		assertEquals(100 * 10, t.onInventory(inv("Glacite", 600), 8000), 1e-9);
		assertEquals(600 * 10, t.sessionCoins, 1e-9);
	}

	@Test
	void droppedFromOwnInventoryScreenIsNotCountedTwice() {
		Tracker t = running();
		t.onInventory(inv(), 0);
		t.onInventory(inv("Glacite", 500), 1000);
		// Dragged out of the E inventory onto the ground, picked up after it was closed.
		t.onMenu(true, 2000, true);
		t.onInventory(inv(), 2500);
		t.onMenu(false, 3000, true);
		assertEquals(0, t.onInventory(inv("Glacite", 500), 6000), 1e-9);
		assertEquals(500 * 10, t.sessionCoins, 1e-9);
	}

	@Test
	void putIntoChestIsNotADrop() {
		Tracker t = running();
		t.onInventory(inv(), 0);
		t.onInventory(inv("Glacite", 500), 1000);
		// Into a chest (other menu): leaving then is not a drop, and mined ones later count.
		t.onMenu(true, 2000);
		t.onInventory(inv(), 2500);
		t.onMenu(false, 3000);
		assertEquals(500 * 10, t.onInventory(inv("Glacite", 500), 10_000), 1e-9);
	}

	@Test
	void droppedLongAgoCountsAgain() {
		Tracker t = running();
		t.onInventory(inv(), 0);
		t.onInventory(inv("Glacite", 500), 1000);
		t.onInventory(inv(), 2000);
		assertEquals(500 * 10, t.onInventory(inv("Glacite", 500), 2000 + Tracker.DROP_MS + 1), 1e-9);
	}

	@Test
	void rareMobDropCountsFromChat() {
		Tracker t = running();
		assertEquals(2_000_000, t.onChatLine("§6§lRARE DROP! §r§6Glacite Amalgamation §r§b(+§r§b120% §r§b✯ Magic Find§r§b)", 1000), 1e-9);
		assertEquals(100_000, t.onChatLine("RARE DROP! Glacite Jewel", 2000), 1e-9);
		assertEquals(200_000, t.onChatLine("RARE DROP! Glacite Jewel x2 (+120 ✯ Magic Find)", 3000), 1e-9);
		assertEquals(2_300_000, t.sessionBreakdown.total(Breakdown.MOB), 1e-9);
		assertEquals(2_300_000, t.sessionCoins, 1e-9);
	}

	@Test
	void rareDropOfOtherItemsIgnored() {
		Tracker t = running();
		assertEquals(0, t.onChatLine("RARE DROP! Enchanted Bread", 1000), 1e-9);
		assertEquals(0, t.sessionCoins, 1e-9);
	}

	@Test
	void rareDropFineGemIsMobDropAndNotCountedAgainFromSack() {
		Tracker t = running();
		assertEquals(30_000, t.onChatLine("RARE DROP! Fine Onyx Gemstone (+120% ✯ Magic Find)", 1000), 1e-9);
		assertEquals(30_000, t.sessionBreakdown.total(Breakdown.MOB), 1e-9);
		assertEquals(0, t.sessionBreakdown.total(Breakdown.GEMSTONE), 1e-9);
		// It goes into the Gemstone Sack: that sack line adds only what was mined besides it.
		assertEquals(20 * 5, t.onSackMessage(List.of("  +1 Fine Onyx Gemstone (Gemstone Sack)\n  +20 Rough Onyx Gemstone (Gemstone Sack)"), 20_000), 1e-9);
		assertEquals(30_000 + 20 * 5, t.sessionCoins, 1e-9);
	}

	@Test
	void mobDropInInventoryOrCorpseLootNotCountedAgain() {
		Tracker t = running();
		t.onInventory(List.of(), 0);
		t.onChatLine("RARE DROP! Glacite Amalgamation", 1000);
		// It lands in the inventory, or a Glacite Jewel goes to the sacks: nothing more.
		assertEquals(0, t.onInventory(List.of(Map.entry("Glacite Amalgamation", 1)), 2000), 1e-9);
		assertEquals(0, t.onSackMessage(List.of("  +1 Glacite Jewel (Dwarven Sack)"), 3000), 1e-9);
		assertEquals(2_000_000, t.sessionCoins, 1e-9);
	}

	@Test
	void rareDropNotCountedWhileStopped() {
		Tracker t = new Tracker(() -> PRICES);
		assertEquals(0, t.onChatLine("RARE DROP! Glacite Amalgamation", 1000), 1e-9);
	}

	@Test
	void fossilEssenceFromExcavatorCounts() {
		Tracker t = running();
		double c = 0;
		for (String l : List.of("§a§l▬▬▬▬▬▬▬▬", "  §r§6§lEXCAVATION COMPLETE ", "", "    §r§dFossil Essence §r§8x20",
			"    §r§fFlawed Onyx Gemstone §r§8x40", "§a§l▬▬▬▬▬▬▬▬")) c += t.onChatLine(l, 1000);
		assertEquals(20 * 1500, c, 1e-9);
		assertEquals(20 * 1500, t.sessionCoins, 1e-9);
		assertEquals(20, t.sessionBreakdown.cats.get(Breakdown.OTHER).get("Fossil Essence").counts.get(""), 1e-9);
		assertTrue(t.warnings.isEmpty());
		// The gems are counted once, from the sacks.
		assertEquals(40 * 400, t.onSackMessage(List.of("  +40 Flawed Onyx Gemstone (Gemstone Sack)"), 5000), 1e-9);
	}

	@Test
	void fossilEssenceOutsideExcavationOrWhileStoppedNotCounted() {
		Tracker t = running();
		assertEquals(0, t.onChatLine("[Bazaar] Bought 100x Fossil Essence for 160,000 coins!", 1000), 1e-9);
		assertEquals(0, t.onChatLine("Fossil Essence x20", 1000), 1e-9);
		t.onChatLine("EXCAVATION COMPLETE", 2000);
		t.onChatLine("▬▬▬▬▬▬▬▬", 2000);
		assertEquals(0, t.onChatLine("Fossil Essence x20", 2100), 1e-9);
		t.stop(3000);
		t.onChatLine("EXCAVATION COMPLETE", 4000);
		assertEquals(0, t.onChatLine("Fossil Essence x20", 4000), 1e-9);
		assertEquals(0, t.sessionCoins, 1e-9);
	}

	@Test
	void corpseLootRightAfterExcavationStillReads() {
		Tracker t = running();
		t.onChatLine("EXCAVATION COMPLETE", 1000);
		t.onChatLine("LAPIS CORPSE LOOT!", 2000);
		t.onChatLine("REWARDS", 2000);
		assertEquals(300, t.onChatLine("Enchanted Bread", 2000), 1e-9);
	}

	@Test
	void fossilBlocksCountWithTheExcavatorInOneRow() {
		Tracker t = running();
		long[] seen = {0};
		t.essenceSeen = (n) -> seen[0] += n;
		assertEquals(12_000, t.onFossilBlocks(8, 1000), 1e-9);
		t.onChatLine("EXCAVATION COMPLETE", 2000);
		assertEquals(30_000, t.onChatLine("Fossil Essence x20", 2000), 1e-9);
		// Düzelt goes to the same row.
		t.addFix(PRICES.byId("ESSENCE_FOSSIL"), 2, true);
		Breakdown.Row r = t.sessionBreakdown.cats.get(Breakdown.OTHER).get("Fossil Essence");
		assertEquals(30, r.counts.get(""), 1e-9);
		assertEquals(45_000, r.coins, 1e-9);
		// Stopped: no earning, but the API check still hears of it.
		t.stop(3000);
		assertEquals(0, t.onFossilBlocks(4, 4000), 1e-9);
		assertEquals(32, seen[0]);
	}

	@Test
	void otherExcavatorRewardsCountOnce() {
		Tracker t = running();
		double c = 0;
		for (String l : List.of("  §r§6§lEXCAVATION COMPLETE ", "    §r§6Tusk Fossil", "    §r§fFossil the Fish §r§8x2",
			"    §r§fEnchanted Book (Paleontologist I§r§f)", "    §r§fEnchanted Book", "    §r§5Fossil Dye",
			"    §r§bGlacite Powder §r§8x1,000", "    §r§aEnchanted Glacite §r§8x4", "§a§l▬▬▬▬▬▬▬▬")) c += t.onChatLine(l, 1000);
		assertEquals(120_000 + 2 * 38_000 + 2 * 2000 + 12_000_000, c, 1e-9);
		assertEquals(c, t.sessionBreakdown.total(Breakdown.OTHER), 1e-9);
		assertEquals(1, t.sessionBreakdown.cats.get(Breakdown.OTHER).get("Tusk Fossil").counts.get(""), 1e-9);
		// The fossil lands in the inventory: nothing more. Outside the list the name alone is no reward.
		t.onInventory(inv(), 1000);
		assertEquals(0, t.onInventory(inv("Tusk Fossil", 1), 5000), 1e-9);
		assertEquals(0, t.onChatLine("Tusk Fossil", 5000), 1e-9);
		// Enchanted Glacite counts from the sacks.
		assertEquals(4 * 1600, t.onSackMessage(List.of("  +4 Enchanted Glacite (Dwarven Sack)"), 6000), 1e-9);
	}

	@Test
	void corpseLootWithoutNameInTheValuesCounts() {
		Tracker t = running();
		t.onChatLine("LAPIS CORPSE LOOT!", 1000);
		t.onChatLine("REWARDS", 1000);
		assertEquals(5_000_000, t.onChatLine("    §r§fEnchanted Book (Ice Cold I§r§f)", 1000), 1e-9);
		assertEquals(290_000_000, t.onChatLine("    §r§9Frostbitten Dye", 1000), 1e-9);
		assertEquals(147_000, t.onChatLine("    §r§6Dead Man's Chestplate", 1000), 1e-9);
		assertEquals(295_147_000, t.sessionBreakdown.total(Breakdown.CORPSE), 1e-9);
	}

	@Test
	void corpseRightAfterExcavationIsCorpseLoot() {
		Tracker t = running();
		t.onChatLine("EXCAVATION COMPLETE", 1000);
		t.onChatLine("LAPIS CORPSE LOOT!", 2000);
		t.onChatLine("REWARDS", 2000);
		t.onChatLine("Glacite Jewel", 2000);
		assertEquals(100_000, t.sessionBreakdown.total(Breakdown.CORPSE), 1e-9);
		assertEquals(0, t.sessionBreakdown.total(Breakdown.OTHER), 1e-9);
	}
}
