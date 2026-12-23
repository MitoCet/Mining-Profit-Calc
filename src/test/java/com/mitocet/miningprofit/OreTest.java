package com.mitocet.miningprofit;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Ores (ORE_* families): counted when they come into the inventory, mostly with full sacks. */
class OreTest {
	private static final Prices PRICES = Prices.parse("""
		{"ts":1,"items":{
		 "COAL":{"v":6,"fam":"ORE_COAL","name":"Coal"},
		 "COAL_BLOCK":{"v":54,"fam":"ORE_COAL","name":"Block of Coal"},
		 "ENCHANTED_COAL":{"v":960,"fam":"ORE_COAL","name":"Enchanted Coal"},
		 "ENCHANTED_COAL_BLOCK":{"v":153600,"fam":"ORE_COAL","name":"Enchanted Coal Block"},
		 "INK_SACK:4":{"v":5,"fam":"ORE_LAPIS","name":"Lapis Lazuli"},
		 "TUNGSTEN":{"v":100,"fam":"TUNGSTEN","name":"Tungsten"},
		 "ENCHANTED_TUNGSTEN":{"v":16000,"fam":"TUNGSTEN","name":"Enchanted Tungsten"}
		}}""");

	private Tracker running() {
		Tracker t = new Tracker(() -> PRICES);
		t.start(0);
		return t;
	}

	private static List<Map.Entry<String, Integer>> inv(Object... nameCount) {
		java.util.ArrayList<Map.Entry<String, Integer>> out = new java.util.ArrayList<>();
		for (int i = 0; i < nameCount.length; i += 2) out.add(Map.entry((String) nameCount[i], (Integer) nameCount[i + 1]));
		return out;
	}

	/** Coal already held when the values first arrive (or get a new ore) was not picked up now. */
	@Test
	void heldItemsNewInTheValuesAreNotEarned() {
		Prices[] p = {Prices.EMPTY};
		Tracker t = new Tracker(() -> p[0]);
		t.start(0);
		t.onInventory(inv("Coal", 200), 1000);
		p[0] = PRICES;
		assertEquals(0, t.onInventory(inv("Coal", 200), 1500), 1e-9);
		// What came in between those two looks still counts.
		p[0] = Prices.EMPTY;
		t.onInventory(inv("Coal", 200), 2000);
		p[0] = PRICES;
		assertEquals(10 * 6, t.onInventory(inv("Coal", 210), 2500), 1e-9);
	}

	@Test
	void sackOresCount() {
		Tracker t = running();
		assertEquals(1000 * 6 + 10 * 5, t.onSackMessage(List.of("  +1,000 Coal (Mining Sack)\n  +10 Lapis Lazuli (Mining Sack)"), 30_000), 1e-9);
		assertEquals(1000 * 6 + 10 * 5, t.sessionBreakdown.total(Breakdown.ORE), 1e-9);
	}

	@Test
	void fullSacksOresInInventoryCount() {
		Tracker t = running();
		t.onInventory(inv("Diamond Pickaxe", 1), 1000);
		// Sacks full: what is mined lands in the inventory.
		assertEquals(200 * 6, t.onInventory(inv("Diamond Pickaxe", 1, "Coal", 200), 1500), 1e-9);
		assertEquals(150 * 6, t.onInventory(inv("Diamond Pickaxe", 1, "Coal", 350), 2000), 1e-9);
		assertEquals(350 * 6, t.sessionCoins, 1e-9);
		Breakdown.Row row = t.sessionBreakdown.cats.get(Breakdown.ORE).get("Coal");
		assertEquals(350, row.counts.get(""), 1e-9);
	}

	@Test
	void craftingInTheInventoryAddsNothingMore() {
		Tracker t = running();
		t.onInventory(inv(), 1000);
		t.onInventory(inv("Coal", 320), 1500);
		// Two Enchanted Coal made in a crafting menu: nothing changes.
		t.onMenu(true, 2000);
		t.onInventory(inv("Enchanted Coal", 2), 2500);
		t.onMenu(false, 3000);
		t.onInventory(inv("Enchanted Coal", 2), 5000);
		assertEquals(320 * 6, t.sessionCoins, 1e-9);
		// Mining goes on: only the new Coal counts.
		assertEquals(100 * 6, t.onInventory(inv("Enchanted Coal", 2, "Coal", 100), 6000), 1e-9);
		assertEquals((320 + 100) * 6, t.sessionCoins, 1e-9);
	}

	@Test
	void compactorSameLookCountsOnlyNew() {
		Tracker t = running();
		t.onInventory(inv("Coal", 150), 1000);
		// 50 more mined; 160 of the 200 compacted into one Enchanted Coal at once.
		assertEquals(50 * 6, t.onInventory(inv("Coal", 40, "Enchanted Coal", 1), 1500), 1e-9);
	}

	@Test
	void puttingCountedOresIntoSacksDoesNotCountAgain() {
		Tracker t = running();
		t.onInventory(inv(), 1000);
		t.onInventory(inv("Enchanted Coal", 5), 1500);
		assertEquals(5 * 960, t.sessionCoins, 1e-9);
		// Space in the sacks again: put in by hand.
		t.onInventory(inv(), 10_000);
		assertEquals(300 * 6, t.onSackMessage(List.of("  +5 Enchanted Coal (Mining Sack)\n  +300 Coal (Mining Sack)"), 30_000), 1e-9);
		assertEquals(5 * 960 + 300 * 6, t.sessionCoins, 1e-9);
	}

	@Test
	void sellingOrDroppingDoesNotLowerEarnings() {
		Tracker t = running();
		t.onInventory(inv(), 1000);
		t.onInventory(inv("Coal", 500), 1500);
		t.onMenu(true, 2000);
		t.onInventory(inv(), 2500);
		t.onMenu(false, 3000);
		t.onInventory(inv(), 5000);
		assertEquals(500 * 6, t.sessionCoins, 1e-9);
	}

	@Test
	void boughtOrTakenInAMenuIsNotCounted() {
		Tracker t = running();
		t.onInventory(inv(), 1000);
		t.onMenu(true, 2000); // Bazaar, storage, Sack menu…
		assertEquals(0, t.onInventory(inv("Enchanted Coal", 64), 2500), 1e-9);
		t.onMenu(false, 3000);
		// Just after closing (cursor item dropped back) still not.
		assertEquals(0, t.onInventory(inv("Enchanted Coal", 64, "Coal", 10), 3500), 1e-9);
		assertEquals(10 * 6, t.onInventory(inv("Enchanted Coal", 64, "Coal", 20), 3000 + Tracker.MENU_MS + 500), 1e-9);
	}

	@Test
	void movedFromSacksIsNotCounted() {
		Tracker t = running();
		t.onInventory(inv(), 1000);
		t.onChatLine("§aMoved §r§e64 Coal§r§a from your Sacks to your inventory.", 1200);
		assertEquals(0, t.onInventory(inv("Coal", 64), 1500), 1e-9);
		// Its sack message (-64) changes nothing either.
		assertEquals(0, t.onSackMessage(List.of("  -64 Coal (Mining Sack)"), 20_000), 1e-9);
		assertEquals(0, t.sessionCoins, 1e-9);
	}

	@Test
	void worldChangeIsNotCounted() {
		Tracker t = running();
		t.onInventory(inv("Coal", 500), 1000);
		t.onWorldChange(2000);
		t.onInventory(inv(), 2100);
		assertEquals(0, t.onInventory(inv("Coal", 500), 2600), 1e-9);
		assertEquals(0, t.sessionCoins, 1e-9);
	}

	@Test
	void stoppedOrBeforeStartIsNotCounted() {
		Tracker t = new Tracker(() -> PRICES);
		t.onInventory(inv(), 1000);
		assertEquals(0, t.onInventory(inv("Coal", 100), 1500), 1e-9);
	}

	@Test
	void otherMiningItemsInTheInventoryCountToo() {
		Tracker t = running();
		t.onInventory(inv(), 1000);
		assertEquals(100 * 100, t.onInventory(inv("Tungsten", 100), 1500), 1e-9);
	}

	@Test
	void stashOresCountOnceWhenTheyComeIn() {
		Tracker t = running();
		t.onInventory(inv(), 1000);
		t.onStashPickup(1100);
		assertEquals(400 * 6, t.onInventory(inv("Coal", 400), 1500), 1e-9);
		t.onInventory(inv(), 5000);
		assertEquals(0, t.onSackMessage(List.of("  +400 Coal (Mining Sack)"), 20_000), 1e-9);
		assertEquals(400 * 6, t.sessionCoins, 1e-9);
	}

	@Test
	void craftedInTheInventoryGoesStraightToTheSacks() {
		Tracker t = running();
		t.onInventory(inv(), 1000);
		// Sacks full: 400 Coal into the inventory, counted.
		assertEquals(400 * 6, t.onInventory(inv("Coal", 400), 1500), 1e-9);
		// Two Enchanted Coal crafted from it in a menu; Hypixel puts them into the sacks.
		t.onMenu(true, 2000);
		t.onInventory(inv("Coal", 80), 2500);
		t.onMenu(false, 3000);
		assertEquals(0, t.onSackMessage(List.of("  +2 Enchanted Coal (Mining Sack)"), 30_000), 1e-9);
		assertEquals(400 * 6, t.sessionCoins, 1e-9);
		// Mining goes on into the (now not full) sacks: counted.
		assertEquals(100 * 6, t.onSackMessage(List.of("  +100 Coal (Mining Sack)"), 60_000), 1e-9);
	}

	@Test
	void craftedFromSomeHeldAndSomeMinedCountsTheRest() {
		Tracker t = running();
		t.onInventory(inv(), 1000);
		t.onInventory(inv("Coal", 160), 1500);
		t.onInventory(inv(), 2500); // crafted: +1 Enchanted Coal to the sacks
		// The same message also has 200 Coal mined into the sacks.
		assertEquals(200 * 6, t.onSackMessage(List.of("  +1 Enchanted Coal (Mining Sack)\n  +200 Coal (Mining Sack)"), 30_000), 1e-9);
	}

	@Test
	void higherFormLeavingDoesNotCostMinedLowerForm() {
		Tracker t = running();
		t.onInventory(inv("Enchanted Coal", 3), 1000);
		t.onInventory(inv(), 2000); // e.g. sold or used elsewhere
		assertEquals(500 * 6, t.onSackMessage(List.of("  +500 Coal (Mining Sack)"), 20_000), 1e-9);
	}

	@Test
	void autoCraftInTheInventoryToTheSacksIsNotCountedAgain() {
		Tracker t = running();
		t.onInventory(inv("Tungsten", 100), 1000);
		// 60 more fell into the inventory (counted), then 160 were auto-crafted:
		// Hypixel puts the Enchanted Tungsten straight into the sacks.
		assertEquals(60 * 100, t.onInventory(inv("Tungsten", 160), 1500), 1e-9);
		t.onInventory(inv(), 2000);
		assertEquals(0, t.onSackMessage(List.of("  +1 Enchanted Tungsten (Mining Sack)"), 30_000), 1e-9);
		// Supercraft (/craft) products are not counted either.
		t.onChatLine("You Supercrafted Enchanted Tungsten x2!", 40_000);
		assertEquals(0, t.onSackMessage(List.of("  +2 Enchanted Tungsten (Mining Sack)\n  -320 Tungsten (Mining Sack)"), 50_000), 1e-9);
		// Mined into the sacks: counted.
		assertEquals(300 * 100, t.onSackMessage(List.of("  +300 Tungsten (Mining Sack)"), 80_000), 1e-9);
	}

	@Test
	void oreUnitsInTheBox() {
		assertEquals(Breakdown.ORE, Breakdown.category("ORE_LAPIS"));
		assertEquals("Lapis", Breakdown.rowName("ORE_LAPIS"));
		assertEquals("", Breakdown.unit("COAL", "ORE_COAL"));
		assertEquals("Block", Breakdown.unit("COAL_BLOCK", "ORE_COAL"));
		assertEquals("Enchanted", Breakdown.unit("ENCHANTED_COAL", "ORE_COAL"));
		assertEquals("Enchanted Block", Breakdown.unit("ENCHANTED_COAL_BLOCK", "ORE_COAL"));
	}
	@Test
	void coalValuedAgainWithNewRoute() {
		// Counted while Coal was valued as Enchanted Coal Block (~1 coin per Coal).
		Prices old = Prices.parse("""
			{"ts":1,"items":{
			 "COAL":{"v":1,"fam":"ORE_COAL","route":"eblock","name":"Coal"},
			 "ENCHANTED_COAL":{"v":160,"fam":"ORE_COAL","route":"eblock","name":"Enchanted Coal"}
			}}""");
		Prices now = Prices.parse("""
			{"ts":2,"items":{
			 "COAL":{"v":13,"fam":"ORE_COAL","route":"charcoal","name":"Coal"},
			 "COAL_BLOCK":{"v":117,"fam":"ORE_COAL","route":"charcoal","name":"Block of Coal"},
			 "ENCHANTED_COAL":{"v":2080,"fam":"ORE_COAL","route":"charcoal","name":"Enchanted Coal"},
			 "ENCHANTED_COAL_BLOCK":{"v":332800,"fam":"ORE_COAL","route":"charcoal","name":"Enchanted Coal Block"}
			}}""");
		assertEquals("charcoal", now.route("COAL"));
		Prices[] cur = {old};
		Tracker t = new Tracker(() -> cur[0]);
		t.start(0);
		t.onSackMessage(List.of("  +1,000 Coal (Mining Sack)\n  +2 Enchanted Coal (Mining Sack)"), 30_000);
		assertEquals(1000 + 320, t.sessionCoins, 1e-9);
		History.Session saved = new History.Session();
		saved.breakdown = new Breakdown();
		saved.breakdown.addCount(Breakdown.ORE, "Coal", "", 500);
		saved.breakdown.addCoins(Breakdown.ORE, "Coal", 500);
		saved.coins = 700; // also earned 200 from something else
		t.totalBreakdown.addCount(Breakdown.ORE, "Coal", "", 500);
		t.totalBreakdown.addCoins(Breakdown.ORE, "Coal", 500);
		t.totalCoins += 500;

		double[] add = t.revalueAll("ORE_COAL", now, List.of(saved));
		assertEquals(1000 * 13 + 2 * 2080 - 1320, add[0], 1e-9);
		assertEquals(1000 * 13 + 2 * 2080, t.sessionCoins, 1e-9);
		assertEquals(500 * 13 - 500 + 700, saved.coins, 1e-9);
		assertEquals(1500 * 13 + 2 * 2080, t.totalCoins, 1e-9);
		assertEquals(1000 * 13 + 2 * 2080, t.sessionBreakdown.total(Breakdown.ORE), 1e-9);
		// Again: nothing more.
		assertEquals(0, t.revalueAll("ORE_COAL", now, List.of(saved))[1], 1e-9);
		// Valued too high before (e.g. v1.0.48's Charcoal route): lowered to the new value.
		Prices lower = Prices.parse("""
			{"ts":3,"items":{
			 "COAL":{"v":10,"fam":"ORE_COAL","route":"sulphuric","name":"Coal"},
			 "ENCHANTED_COAL":{"v":1600,"fam":"ORE_COAL","route":"sulphuric","name":"Enchanted Coal"}
			}}""");
		double[] down = t.revalueAll("ORE_COAL", lower, List.of(saved));
		assertEquals(1000 * 10 + 2 * 1600 - (1000 * 13 + 2 * 2080), down[0], 1e-9);
		assertEquals(1000 * 10 + 2 * 1600, t.sessionCoins, 1e-9);
		assertEquals(500 * 10 + 200, saved.coins, 1e-9);
		assertEquals(1500 * 10 + 2 * 1600, t.totalCoins, 1e-9);
	}
}
