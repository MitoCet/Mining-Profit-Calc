package com.mitocet.miningprofit;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Corpse messages are from a real log; the old records have the shape of SkyHanni's and Skyblocker's files, with made-up numbers. */
class CorpseLogTest {
	private static final Prices PRICES = Prices.parse("""
		{"ts":1,"items":{
		"SKELETON_KEY":{"v":1000,"name":"Skeleton Key"},"TUNGSTEN_KEY":{"v":100,"name":"Tungsten Key"},
		"GLACITE_JEWEL":{"v":10,"name":"Glacite Jewel","fam":"X"},"DEAD_MANS_CHESTPLATE":{"v":7},"ENCHANTMENT_ICE_COLD_1":{"v":50}}}""");
	private static final String SKYHANNI = """
		{"storage":{"players":{"p":{"profiles":{"lime":{"mining":{"mineshaft":{"corpseProfitTracker":{
		"corpsesLooted":{"LAPIS":5,"VANGUARD":3},"keysSaved":{"VANGUARD":1},
		"bucketedItems":{"LAPIS":{"GLACITE_JEWEL":{"timesGained":2,"totalAmount":4,"hidden":false}},
		"VANGUARD":{"ICE_COLD;1":{"timesGained":1,"totalAmount":2,"hidden":false}}}}}}},"emil":{"mining":{"mineshaft":{}}}}}}}}""";
	private static final String SKYBLOCKER = """
		{"p":{"profile":[
		{"corpseType":"vanguard","rewards":[{"amount":2,"itemId":"UMBER_KEY","pricePerUnit":30.0},{"amount":9,"itemId":"GLACITE_POWDER","pricePerUnit":0.0}],"timestamp":500,"profit":-40.0},
		{"corpseType":"lapis","rewards":[{"amount":1,"itemId":"GLACITE_JEWEL","pricePerUnit":8.0}],"timestamp":400,"profit":8.0}]}}""";

	@TempDir
	Path dir;
	private Path game, file;
	private CorpseLog log;

	@BeforeEach
	void setUp() {
		game = dir.resolve("bu profil");
		file = game.resolve("config/mining-profit-calc-corpses.json");
		log = new CorpseLog(file);
	}

	private static void put(Path p, String text) throws IOException {
		Files.createDirectories(p.getParent());
		Files.writeString(p, text);
	}

	private void corpse(String type, long now, String... loot) {
		log.onChatLine("▬▬▬▬▬▬▬▬", PRICES, now);
		log.onChatLine("  " + type + " CORPSE LOOT! ", PRICES, now);
		log.onChatLine("  +1 bonus drop! ", PRICES, now);
		log.onChatLine("  REWARDS", PRICES, now);
		for (String l : loot) log.onChatLine("    " + l, PRICES, now);
		log.onChatLine("▬▬▬▬▬▬▬▬", PRICES, now);
	}

	@Test
	void keepsEveryCorpseWithLootAndKey() {
		corpse("LAPIS", 1000, "Glacite Jewel x2", "Glacite Powder x5,962");
		corpse("VANGUARD", 2000, "Tungsten Key x8", "Dead Man's Chestplate", "Enchanted Book (Ice Cold I)", "Onyx Crystal", "Yeni Item x3");
		CorpseLog.Corpse lapis = log.state().list.get(0), vanguard = log.state().list.get(1);
		assertEquals(20, lapis.coins);
		assertEquals(0, lapis.key);
		assertEquals(java.util.Map.of("GLACITE_JEWEL", 2.0), lapis.items);
		assertEquals(857, vanguard.coins);
		assertEquals(1000, vanguard.key);
		assertEquals(1, vanguard.items.get("ONYX_CRYSTAL"));
		assertEquals(3, vanguard.items.get("Yeni Item"));
		assertEquals(2, new CorpseLog(file).state().list.size(), "saved at once");
	}

	@Test
	void resourcefulKeepsTheKey() {
		String lucky = "LUCKY! Your Resourceful perk saved your key from being consumed!";
		log.onChatLine(lucky, PRICES, 900);
		corpse("LAPIS", 1000, "Glacite Jewel");
		corpse("TUNGSTEN", 2000, "Glacite Jewel");
		corpse("TUNGSTEN", 3000, "Glacite Jewel");
		log.onChatLine("  VANGUARD CORPSE LOOT! ", PRICES, 4000);
		log.onChatLine(lucky, PRICES, 4000);
		log.close(4001);
		assertFalse(log.state().list.get(0).saved);
		assertTrue(log.state().list.get(1).saved);
		assertEquals(0, log.state().list.get(1).key);
		assertEquals(100, log.state().list.get(2).key);
		assertEquals(0, log.state().list.get(3).key);
	}

	@Test
	void corpseWithoutAnEndIsKept() {
		log.onChatLine("LAPIS CORPSE LOOT!", PRICES, 1000);
		log.onChatLine("REWARDS", PRICES, 1000);
		log.onChatLine("Glacite Jewel", PRICES, 1000);
		log.onChatLine("Glacite Jewel x50", PRICES, 9000);
		assertEquals(10, log.state().list.get(0).coins);
	}

	@Test
	void readsOldRecordsOnce() throws IOException {
		put(game.resolve("config/skyhanni/config.json"), SKYHANNI);
		put(game.resolve("config/skyblocker/reward-trackers/corpse-profits.json"), SKYBLOCKER.replace("400", "450"));
		put(dir.resolve("eski/config/skyblocker/reward-trackers/corpse-profits.json"), SKYBLOCKER);
		put(dir.resolve("kopya/config/skyblocker/reward-trackers/corpse-profits.json"), SKYBLOCKER);
		log.importOld(game, 10_000);
		CorpseLog.State s = log.state();
		assertEquals(5, s.skyhanni.get("LAPIS").n);
		assertEquals(4, s.skyhanni.get("LAPIS").items.get("GLACITE_JEWEL"));
		assertEquals(1, s.skyhanni.get("VANGUARD").saved);
		assertEquals(2, s.skyhanni.get("VANGUARD").items.get("ENCHANTMENT_ICE_COLD_1"));
		assertEquals(2, s.list.size(), "a copy counts once, this profile's history is in SkyHanni's totals");
		assertEquals("LAPIS", s.list.get(0).type);
		assertEquals(60, s.list.get(1).coins);
		assertEquals(100, s.list.get(1).key);
		assertEquals(1, s.list.get(1).items.size());

		corpse("LAPIS", 20_000, "Glacite Jewel");
		put(game.resolve("config/skyhanni/config.json"), SKYHANNI.replace("\"LAPIS\":5", "\"LAPIS\":6"));
		CorpseLog again = new CorpseLog(file);
		again.importOld(game, 30_000);
		assertEquals(5, again.state().skyhanni.get("LAPIS").n, "not read again, so the new corpse counts once");
		assertEquals(3, again.state().list.size());
	}

	@Test
	void worksWithoutOldRecords() {
		log.importOld(game, 10_000);
		assertTrue(log.state().skyhanni.isEmpty());
		assertEquals(10_000, log.state().importedAt);
	}

	@Test
	void unreadableFileIsKeptAndOldRecordsNotReadAgain() throws IOException {
		put(file, "{bozuk");
		put(game.resolve("config/skyhanni/config.json"), SKYHANNI);
		CorpseLog broken = new CorpseLog(file);
		broken.importOld(game, 10_000);
		assertTrue(broken.state().skyhanni.isEmpty());
		assertTrue(Files.exists(file.resolveSibling(file.getFileName() + ".broken")));
	}

	@Test
	void answersOnlyWhatIsNew() {
		corpse("LAPIS", 1000, "Glacite Jewel");
		String all = log.answer(CorpseLog.ASK);
		assertTrue(all.startsWith("ok\n"));
		JsonObject o = JsonParser.parseString(all.substring(3)).getAsJsonObject();
		assertEquals(1, o.getAsJsonArray("list").size());
		assertEquals("ok same", log.answer(CorpseLog.ASK + " " + o.get("rev").getAsLong()));
		assertFalse(log.answer("başka").startsWith("ok"));
		corpse("LAPIS", 1000, "Glacite Jewel");
		assertNotEquals("ok same", log.answer(CorpseLog.ASK + " " + o.get("rev").getAsLong()), "same ms");
	}

	@Test
	void tooManyAreAddedUp() {
		for (int i = 0; i < 5; i++) log.state().list.add(new CorpseLog.Corpse());
		log.state().list.forEach((c) -> c.type = "UMBER");
		for (int i = 0; i < CorpseLog.MAX; i++) {
			CorpseLog.Corpse c = new CorpseLog.Corpse();
			c.type = "LAPIS";
			log.state().list.add(c);
		}
		corpse("TUNGSTEN", 1000, "Glacite Jewel");
		assertEquals(CorpseLog.MAX, log.state().list.size());
		assertEquals(5, log.state().past.get("UMBER").n);
		assertEquals(1, log.state().past.get("LAPIS").n);
		assertEquals("TUNGSTEN", log.state().list.get(CorpseLog.MAX - 1).type);
	}
}
