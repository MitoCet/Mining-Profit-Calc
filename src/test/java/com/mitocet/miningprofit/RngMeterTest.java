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

	@Test
	void lookingAtARightValueStillCountsAsChecked() {
		menu(5_000, "", 10);
		assertTrue(meter.onMenu(new RngMeter.Reading(5_000L, "", null), true, 20));
		assertEquals(20, s.xpAt);
		assertFalse(meter.onMenu(new RngMeter.Reading(5_000L, "", null), false, 30));
		assertEquals("ok\nxp=5000\nxpAt=20\ndrop=\ndropAt=20", meter.answer());
	}
}
