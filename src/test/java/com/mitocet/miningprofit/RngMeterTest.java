package com.mitocet.miningprofit;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Menu texts are the wiki's (Template:RNG_Meter/UI/Corpses, Grandpa_Wolf/UI), corpse messages are from a real log. */
class RngMeterTest {
	private final RngMeter.State s = new RngMeter.State();
	private final RngMeter meter = new RngMeter(s);

	private static RngMeter.Item item(String name, String... lore) {
		return new RngMeter.Item(name, List.of(lore));
	}

	private void menu(long xp, String drop, long now) {
		meter.onMenu(new RngMeter.Reading(xp, drop, null), true, now);
	}

	private void corpse(String type, long now, String... loot) {
		meter.onChatLine("  " + type + " CORPSE LOOT! ", now);
		meter.onChatLine("  +1 bonus drop! ", now);
		meter.onChatLine("  REWARDS", now);
		for (String l : loot) meter.onChatLine("    " + l, now);
		meter.onChatLine("▬▬▬▬▬▬▬▬", now);
	}

	@Test
	void readsMenuWithoutSelection() {
		RngMeter.Reading r = RngMeter.read(List.of(
			item("RNG Meter", "Frozen Corpses", "", "You don't have an RNG drop", "selected. Choose one to start", "", "Stored Frozen Corpse XP: 852,500"),
			item("☠ Flawless Onyx Gemstone", "Frozen Corpse XP: 60,000/60,000", "", "Click to select!")));
		assertEquals(852_500L, r.xp());
		assertEquals("", r.drop());
		assertNull(r.milestone());
	}

	@Test
	void readsSelectedDrop() {
		RngMeter.Reading r = RngMeter.read(List.of(
			item("RNG Meter", "Selected Drop", "Shattered Locket", "", "Progress: 34.1%"),
			item("Shattered Locket", "Frozen Corpse XP: 852,500/2,500,000", "", "SELECTED"),
			item("Caged Wisp", "Frozen Corpse XP: 852,500/1,250,000", "", "Click to select!")));
		assertEquals(852_500L, r.xp());
		assertEquals("shatteredlocket", r.drop());
		assertEquals("icecold", RngMeter.key("Enchanted Book (Ice Cold I)"));
	}

	@Test
	void milestoneIsTheOneBeforeTheFirstOpen() {
		List<RngMeter.Item> items = new ArrayList<>();
		String[] roman = {"I", "II", "III", "IV", "V", "VI", "VII"};
		String[] progress = {"10/10", "25/25", "50/50", "100/100", "250/250", "412/500", "412/1k"};
		for (int i = 0; i < 7; i++) items.add(item("Milestone " + roman[i] + " Rewards", "Lapis Progress: 82%", "         " + progress[i]));
		assertEquals(5, RngMeter.read(items).milestone());
		assertNull(RngMeter.read(items.subList(0, 4)).milestone()); // not all there yet
		items.set(5, item("Milestone VI Rewards", "  500/500"));
		items.set(6, item("Milestone VII Rewards", "  1k/1k"));
		assertEquals(7, RngMeter.read(items).milestone());
	}

	@Test
	void corpsesAddXp() {
		corpse("LAPIS", 1, "Glacite Jewel x3");
		assertNull(s.xp); // nothing to count from yet
		menu(850_000, "shatteredlocket", 10);
		corpse("LAPIS", 20, "Glacite Powder x5,550");
		corpse("TUNGSTEN", 30, "Caged Wisp");
		corpse("VANGUARD", 40, "Glacite Amalgamation x4");
		assertEquals(850_000 + 500 + 2_500 + 25_000, s.xp);
		assertEquals(40, s.xpAt);
	}

	@Test
	void selectedDropEmptiesTheMeter() {
		menu(850_000, "shatteredlocket", 10);
		corpse("VANGUARD", 20, "Shattered Locket", "Shattered Locket");
		assertEquals(25_000, s.xp);
		menu(2_510_000, "shatteredlocket", 30);
		corpse("VANGUARD", 40, "Shattered Locket");
		assertEquals(35_000, s.xp);
	}

	@Test
	void dropOutsideCorpseLootIsIgnored() {
		menu(850_000, "umberkey", 10);
		meter.onChatLine("Umber Key", 20);
		corpse("UMBER", 30, "Refined Umber x2");
		meter.onChatLine("Umber Key", 31);
		assertEquals(852_500, s.xp);
	}

	@Test
	void selectionFromChat() {
		menu(1_000, "", 10);
		assertTrue(meter.onChatLine("You set your Frozen Corpses RNG Meter to drop ☠ Flawless Onyx Gemstone!", 20));
		assertEquals("flawlessonyxgemstone", s.drop);
		assertFalse(meter.onChatLine("You set your Crystal Nucleus RNG Meter to drop Jade Dye!", 30));
		assertTrue(meter.onChatLine("You reset your selected drop for your Frozen Corpses RNG Meter!", 40));
		assertEquals("", s.drop);
	}

	@Test
	void menuCorrectsAndFindsThePityAttribute() {
		menu(100_000, "", 10);
		corpse("VANGUARD", 20);
		corpse("VANGUARD", 30);
		menu(153_500, "", 40); // 7% more than counted
		assertEquals(153_500, s.xp);
		assertEquals(7, s.pity);
		corpse("VANGUARD", 50);
		assertEquals(153_500 + 26_750, s.xp);
		menu(230_250, "", 60); // milestone reward in between: no sensible percent, kept
		assertEquals(7, s.pity);
	}

	private static final long HOUR = 3_600_000;

	private static com.google.gson.JsonObject member(String onyx, int lapis) {
		return com.google.gson.JsonParser.parseString("{'skill_tree':{'nodes':{'mining':{'gifts_from_the_departed':40}}},'player_data':{'perks':{'resourceful':3}},"
			+ "'mining_core':{'crystals':{'onyx_crystal':{'state':'" + onyx + "'},'opal_crystal':{'state':'FOUND'}}},"
			+ "'glacite_player_data':{'corpses_looted':{'lapis':" + lapis + ",'umber':12,'tungsten':11,'vanguard':1}}}").getAsJsonObject();
	}

	@Test
	void profileFillsPerksCrystalsAndMilestone() {
		assertTrue(meter.onProfile(member("NOT_FOUND", 120), HOUR));
		assertEquals("ok\nmilestone=4\nmilestoneAt=3600000\ncrystalAQUAMARINE=0\ncrystalAQUAMARINEAt=3600000\ncrystalCITRINE=0\ncrystalCITRINEAt=3600000"
			+ "\ncrystalONYX=0\ncrystalONYXAt=3600000\ncrystalOPAL=1\ncrystalOPALAt=3600000\ncrystalPERIDOT=0\ncrystalPERIDOTAt=3600000"
			+ "\ngift=40\ngiftAt=3600000\nresourceful=3\nresourcefulAt=3600000", meter.answer());
		assertFalse(meter.onProfile(member("NOT_FOUND", 40), 2 * HOUR)); // same again; a milestone is never lost
		assertEquals(4, s.milestone);
		assertFalse(meter.onProfile(new com.google.gson.JsonObject(), 3 * HOUR)); // API settings off
	}

	private static com.google.gson.JsonObject looted(int lapis, int umber, int tungsten, int vanguard) {
		return com.google.gson.JsonParser.parseString("{'glacite_player_data':{'corpses_looted':{'lapis':" + lapis + ",'umber':" + umber
			+ ",'tungsten':" + tungsten + ",'vanguard':" + vanguard + "}}}").getAsJsonObject();
	}

	@Test
	void corpseMessagesRaiseTheMilestone() {
		meter.onProfile(looted(400, 25, 25, 4), HOUR);
		assertEquals(4, s.milestone);
		menu(100_000, "", HOUR);
		corpse("LAPIS", 2 * HOUR);
		assertEquals(4, s.milestone);
		assertEquals(HOUR, s.milestoneAt);
		corpse("VANGUARD", 3 * HOUR); // the fifth: milestone V
		assertEquals(5, s.milestone);
		assertEquals(3 * HOUR, s.milestoneAt); // newer than what the site has
		// The profile is still the one from before: nothing goes back, and the corpses are not counted twice.
		assertFalse(meter.onProfile(looted(400, 25, 25, 4), 3 * HOUR + 1));
		assertArrayEquals(new int[] {401, 25, 25, 5}, s.looted);
		meter.onProfile(looted(401, 25, 25, 5), 4 * HOUR);
		assertArrayEquals(new int[] {401, 25, 25, 5}, s.looted);
		assertEquals(5, s.milestone);
	}

	@Test
	void milestoneXpIsNotTakenForThePityAttribute() {
		meter.onProfile(looted(499, 50, 50, 20), HOUR);
		menu(100_000, "", HOUR);
		for (int i = 0; i < 20; i++) corpse("VANGUARD", 2 * HOUR + i);
		corpse("LAPIS", 3 * HOUR); // milestone VI: +50,000 meter XP, about 10% of what came
		assertEquals(6, s.milestone);
		menu(100_000 + 500_500 + 50_050, "", 4 * HOUR);
		assertNull(s.pity);
	}

	@Test
	void milestoneNeedsTheCountsFromTheProfile() {
		corpse("VANGUARD", HOUR);
		assertNull(s.milestone);
		assertNull(s.looted);
		meter.onProfile(looted(9, 0, 0, 0), 2 * HOUR); // the meter menu was never opened: the milestone still goes up
		assertEquals(0, s.milestone);
		assertTrue(meter.onChatLine("  LAPIS CORPSE LOOT! ", 3 * HOUR));
		assertEquals(1, s.milestone);
	}

	@Test
	void crystalFromCorpseBeforeTheProfileKnows() {
		meter.onProfile(member("NOT_FOUND", 120), HOUR);
		corpse("LAPIS", 2 * HOUR, "Onyx Crystal", "Umber Key");
		assertEquals(1, s.facts.get("crystalONYX"));
		meter.onProfile(member("NOT_FOUND", 120), 2 * HOUR + 60_000);
		assertEquals(1, s.facts.get("crystalONYX"));
		meter.onProfile(member("NOT_FOUND", 120), 3 * HOUR); // used up in a Perfect gemstone
		assertEquals(0, s.facts.get("crystalONYX"));
	}

	@Test
	void omeletteFromDrillLore() {
		assertFalse(meter.onInventory(List.of(), 1));
		assertTrue(meter.onInventory(List.of(item("Divan's Drill", "Blue Cheese Goblin Omelette Part", "Adds +1 Level", "MYTHIC DRILL")), 2));
		assertFalse(meter.onInventory(List.of(), 3)); // drill put away: keep
		assertTrue(meter.onInventory(List.of(item("Titanium Drill DR-X655", "a LEGENDARY DRILL a")), 4));
		assertEquals(0, s.facts.get("omelette"));
	}

	@Test
	void lookingAtARightValueStillCountsAsChecked() {
		menu(5_000, "", 10);
		assertTrue(meter.onMenu(new RngMeter.Reading(5_000L, "", null), true, 20));
		assertEquals(20, s.xpAt);
		assertFalse(meter.onMenu(new RngMeter.Reading(5_000L, "", null), false, 30));
		assertEquals("ok\nxp=5000\nxpAt=20\ndrop=\ndropAt=20", meter.answer());
	}

	@Test
	void fullMeterWithoutADropNamesTheLastOneSelected() {
		Prices p = Prices.parse("{\"items\":{\"SHATTERED_PENDANT\":{\"v\":500000000,\"name\":\"Shattered Locket\"},\"SKELETON_KEY\":{\"v\":40000000,\"name\":\"Skeleton Key\"},"
			+ "\"REFINED_UMBER\":{\"v\":2900000,\"name\":\"Refined Umber\"}}}");
		RngMeter.State st = new RngMeter.State();
		RngMeter m = new RngMeter(st);
		assertNull(m.fullFor(p)); // the menu was never opened
		m.onMenu(new RngMeter.Reading(2_400_000L, "", null), true, 1);
		assertNull(m.fullFor(p)); // best per XP: the Locket, not full yet
		m.onMenu(new RngMeter.Reading(2_500_000L, "", null), true, 2);
		assertEquals("Shattered Locket", m.fullFor(p));
		m.onChatLine("You set your Frozen Corpses RNG Meter to drop Skeleton Key!", 3);
		assertNull(m.fullFor(p));
		m.onChatLine("You reset your selected drop for your Frozen Corpses RNG Meter!", 4);
		assertEquals("Skeleton Key", m.fullFor(p));
		m.onChatLine("You set your Frozen Corpses RNG Meter to drop Refined Umber!", 5);
		m.onChatLine("You reset your selected drop for your Frozen Corpses RNG Meter!", 6);
		assertEquals("Refined Umber", m.fullFor(p));
	}

	@Test
	void vanguardCorpseWaits() {
		assertTrue(Mineshaft.vanguardWaits(java.util.List.of("§b§lFrozen Corpses:", " §rVanguard: §cNOT LOOTED")));
		assertFalse(Mineshaft.vanguardWaits(java.util.List.of(" Vanguard: LOOTED", " Lapis: NOT LOOTED")));
	}
}
