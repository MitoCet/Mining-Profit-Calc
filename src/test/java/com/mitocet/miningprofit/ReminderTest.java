package com.mitocet.miningprofit;

import com.mitocet.miningprofit.Reminder.Effects;
import com.mitocet.miningprofit.Reminder.Food;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ReminderTest {
	private static final Effects NONE = new Effects(Map.of(), true);
	private static final Effects PARTIAL = new Effects(Map.of(), false);

	private final Reminder r = new Reminder();

	private static Effects with(Food f, long left) {
		return new Effects(Map.of(f, left), true);
	}

	private Reminder.Lines lines(String worn, long now) {
		return r.lines(true, true, worn, "shaft mine", "shaft spawn", now);
	}

	private void mine(long from) {
		for (int i = 0; i < Reminder.MINE_SAMPLES; i++) r.onMining(from + i * 500L);
	}

	@Test
	void readsTheTabWidget() {
		Effects e = Reminder.fromTab(List.of("Info", "§a§lActive Effects: §r(3)", " God Potion: 19h",
			" §aChilled Pristine Potato I§r: §f45m", " Filet O' Fortune I: 1h 2m", "", "Other: 5m"));
		assertTrue(e.complete());
		assertEquals(46 * 60_000L, e.shown().get(Food.POTATO));
		assertEquals(63 * 60_000L, e.shown().get(Food.FILET));
		assertNull(Reminder.fromTab(List.of("Info", " Lapis: NOT LOOTED")));
		assertFalse(Reminder.fromTab(List.of("Active Effects: (3)", " God Potion: 19h")).complete());
		assertTrue(Reminder.fromTab(List.of("Active Effects: (0)")).complete());
	}

	/** The footer says how many there are but names only one (Surveyor's recorded footers). */
	@Test
	void readsTheFooter() {
		String footer = "\n§a§lActive Effects\n§r§7You have §e6 §7non-god effects.\n§r§aChilled Pristine Potato I §f45m\n§r§s\n§d§lCookie Buff\n§r§f4 days, 2 hours";
		Effects e = Reminder.fromFooter(footer);
		assertEquals(Map.of(Food.POTATO, 46 * 60_000L), e.shown());
		assertFalse(e.complete());
		assertTrue(Reminder.fromFooter(footer.replace("6", "1")).complete());
		assertNull(Reminder.fromFooter("Cookie Buff"));
	}

	/** Lines from Mito's game log. */
	@Test
	void readsTheLoadout() {
		assertEquals("shaft mine", Reminder.equipped("You equipped shaft mine!"));
		assertEquals("shaft spawn", Reminder.equipped("§aYou equipped shaft spawn! (2)"));
		assertNull(Reminder.equipped("§aYou equipped a §r§dSnowy Gillsplash Cloak§r§a!"));
		assertNull(Reminder.equipped("§cAutopet §eequipped your §7[Lvl 100] §6Scatha§e! §a§lVIEW RULE"));
	}

	@Test
	void mineshaftWorthMining() {
		r.onEffects(NONE, null, 0);
		r.onEffects(NONE, null, 3_000);
		r.onPlace(true, false, false, 3_000);
		assertEquals(List.of(), lines("shaft spawn", 3_000).lines());
		r.onPlace(true, false, true, 4_000);
		assertEquals(List.of("§6Pet: §fParrot §6tak §b(pot daha uzun sürer)",
			"§6İç: §fCold Resistance potu §b(+10 Cold Resistance)", "§6Loadout: §fshaft mine §6giy", "§6Ye: §fChilled Pristine Potato §b(+0.1 Pristine)",
			"§6Ye: §fFilet O' Fortune §b(+20 Fortune)"), lines("shaft spawn", 4_000).lines());
		// Each line goes away when it is done, at once also while the tab list is behind.
		r.onEaten(Food.POTATO, 5_000);
		r.onCold(0, 5_000);
		r.onEffects(NONE, null, 9_000);
		assertEquals(List.of("§6Ye: §fFilet O' Fortune §b(+20 Fortune)"), lines("Shaft Mine", 9_000).lines());
		r.onEffects(with(Food.FILET, 60_000), null, 10_000);
		assertEquals(List.of(), lines("shaft mine", 10_000).lines());
	}

	@Test
	void backToSpawnOnlyInTheMiningLoadout() {
		r.onPlace(true, false, false, 0);
		r.onPlace(false, false, false, 1_000); // the server is loading
		r.onPlace(false, true, false, 2_000);
		assertEquals(List.of(), lines("shaft mine", 2_000).lines());
		r.onPlace(false, true, false, 5_000);
		assertEquals(List.of("§6Loadout: §fshaft spawn §6(geri dön)"), lines("shaft mine", 5_000).lines());
		assertEquals(List.of(), lines("shaft spawn", 6_000).lines());
		// Putting it on again later, without a mineshaft in between, says nothing.
		assertEquals(List.of(), lines("shaft mine", 7_000).lines());
	}

	@Test
	void leavingInAnotherLoadoutSaysNothing() {
		r.onPlace(true, false, true, 0);
		r.onPlace(false, true, false, 1_000);
		r.onPlace(false, true, false, 4_000);
		assertEquals(List.of(), lines("Commision Claim", 4_000).lines());
		assertEquals(List.of(), lines(null, 4_000).lines());
	}

	@Test
	void filetWhileMiningAnywhere() {
		r.onEffects(NONE, null, 0);
		r.onEffects(NONE, null, 3_000);
		r.onMining(3_000);
		assertEquals(List.of(), lines(null, 3_000).lines());
		mine(4_000);
		assertEquals(List.of("§6Ye: §fFilet O' Fortune §b(+20 Fortune)"), lines(null, 7_000).lines());
		assertEquals(List.of(), lines(null, 7_000 + Reminder.MINING_MS).lines());
	}

	@Test
	void tellsOnceWhenAFoodRunsOut() {
		r.onEffects(with(Food.FILET, 2_000), null, 0);
		mine(0);
		assertEquals(List.of(), lines(null, 3_000).ended());
		r.onEffects(NONE, null, 3_000);
		assertEquals(List.of(Food.FILET), lines(null, 3_000).ended());
		assertEquals(List.of(), lines(null, 3_500).ended());
	}

	/** A partial list never says a food is missing; its own time does. */
	@Test
	void partialList() {
		mine(0);
		r.onEffects(PARTIAL, null, 0);
		r.onEffects(PARTIAL, null, 60_000);
		assertTrue(r.unreadable(3_000));
		assertEquals(List.of(), lines(null, 3_000).lines());
		r.onEffects(null, with(Food.FILET, 60_000), 61_000);
		assertFalse(r.unreadable(3_000));
		r.onEffects(PARTIAL, null, 100_000);
		assertTrue(r.active(Food.FILET));
		r.onEffects(PARTIAL, null, 121_000);
		assertFalse(r.active(Food.FILET));
	}

	/** Mito's log: Parrot, then the potion; the loadout brings its own pet back. */
	@Test
	void coldResistanceWithTheParrot() {
		String parrot = "§6Pet: §fParrot §6tak §b(pot daha uzun sürer)", drink = "§6İç: §fCold Resistance potu §b(+10 Cold Resistance)";
		r.onEffects(with(Food.POTATO, 9_000_000), null, 0);
		r.onEffects(new Effects(Map.of(Food.POTATO, 9_000_000L, Food.FILET, 9_000_000L), true), null, 3_000);
		assertEquals(List.of(), lines("shaft mine", 3_000).lines());
		r.onPlace(true, false, true, 3_000);
		assertEquals(List.of(parrot, drink), lines("shaft mine", 3_000).lines());
		r.onChatLine("§aYou summoned your §7[Lvl 100] §6Parrot§a!");
		assertEquals(List.of(drink), lines("shaft mine", 4_000).lines());
		assertTrue(Reminder.coldBuff("§a§lBUFF! §fYou have gained §bCold Resistance IV§f! Press TAB or type /effects to view your active effects!"));
		assertFalse(Reminder.coldBuff("Yum! You gain +1 Cold Resistance for 48 hours!"));
		r.onCold(Reminder.potionTime(List.of("", "§bCold Resistance IV §f(51:12)")), 5_000);
		assertEquals(List.of(), lines("shaft mine", 5_000).lines());
		// Runs out inside (51:12 + 40%): told once, then reminded again.
		r.onChatLine("§cAutopet §eequipped your §7[Lvl 100] §6Mammoth§e! §a§lVIEW RULE");
		long end = 5_000 + 3_072_000L * 14 / 10;
		r.onEffects(null, null, end - 1);
		assertTrue(r.active(Food.COLD));
		r.onEffects(null, null, end);
		Reminder.Lines l = lines("shaft mine", end);
		assertTrue(l.ended().contains(Food.COLD));
		assertTrue(l.lines().containsAll(List.of(parrot, drink)));
	}

	@Test
	void readsColdResistanceAndThePetInTheTab() {
		assertEquals(Map.of(Food.COLD, 72 * 60_000L), Reminder.fromTab(List.of("Active Effects: (1)", " Cold Resistance IV: 1h 11m")).shown());
		r.onPlace(true, false, true, 0);
		r.onEffects(NONE, null, 0);
		r.onEffects(NONE, null, 3_000);
		r.onPetTab(List.of("Pet:", " [Lvl 100] Parrot"));
		assertFalse(lines("shaft mine", 3_000).lines().stream().anyMatch((x) -> x.contains("Parrot")));
		r.onChatLine("You equipped shaft mine!");
		assertTrue(lines("shaft mine", 3_000).lines().stream().anyMatch((x) -> x.contains("Parrot")));
	}

	/** The potato only works in a mineshaft: running out elsewhere is not told, nor later. */
	@Test
	void potatoRunsOutOutside() {
		r.onEffects(with(Food.POTATO, 1_000), null, 0);
		r.onEffects(null, null, 2_000);
		assertEquals(List.of(), lines(null, 2_000).ended());
		r.onPlace(true, false, true, 3_000);
		Reminder.Lines l = lines("shaft mine", 3_000);
		assertEquals(List.of(), l.ended());
		assertEquals(List.of("§6Ye: §fChilled Pristine Potato §b(+0.1 Pristine)"), l.lines());
	}

	private static RngMeter.Item item(String name, String... lore) {
		return new RngMeter.Item(name, List.of(lore));
	}

	@Test
	void readsTheEffectsMenu() {
		assertTrue(Reminder.isEffectsMenu("§8(1/2) Active Effects"));
		assertTrue(Reminder.isEffectsMenu("Active Effects"));
		assertFalse(Reminder.isEffectsMenu("Toggle Potion Effects"));
		assertEquals(((105 * 60 + 1) * 60 + 34) * 1000L, Reminder.menuTime(List.of("§7Gain", "§7Remaining: §f105:01:34")));
		assertEquals(((49 * 60) + 6) * 1000L, Reminder.menuTime(List.of("Remaining: 49:06")));
		assertEquals(-1, Reminder.menuTime(List.of("Gain +10 Cold Resistance.")));
		r.onEffectsMenu("Active Effects", List.of(item("§aFilet O' Fortune I", "§7Remaining: §f49:06"), item("Close")), 0);
		assertTrue(r.active(Food.FILET));
		assertEquals(2_946_000, r.left(Food.FILET, 0));
		assertTrue(r.known(Food.POTATO) && !r.active(Food.POTATO));
		// Counted down after the menu closed; the tab list has no effects.
		r.onEffects(null, null, 2_945_000);
		assertTrue(r.active(Food.FILET));
		r.onEffects(null, null, 2_946_000);
		assertFalse(r.active(Food.FILET));
	}

	/** A food is only missing once every page was seen. */
	@Test
	void effectsMenuPages() {
		r.onEffectsMenu("(1/2) Active Effects", List.of(item("Cold Resistance IV", "Remaining: 12:34")), 0);
		assertTrue(r.active(Food.COLD));
		assertFalse(r.known(Food.POTATO));
		r.onEffectsMenu("(2/2) Active Effects", List.of(item("Chilled Pristine Potato I", "Remaining: 5:00")), 5_000);
		assertTrue(r.active(Food.COLD) && r.active(Food.POTATO));
		assertTrue(r.known(Food.FILET) && !r.active(Food.FILET));
		Reminder other = new Reminder();
		other.onEffectsMenu("(1/2) Active Effects", List.of(item("Speed II")), 0);
		other.onEffectsMenu("(2/2) Active Effects", List.of(item("Haste IV")), Reminder.PAGES_MS + 1);
		assertFalse(other.known(Food.COLD));
		other.onEffectsMenu("Active Effects", List.of(item("Speed II"), item("Next Page")), 200_000);
		assertFalse(other.known(Food.COLD));
	}

	/** Time does not pass while the game is closed (Mito). */
	@Test
	void keptOverARestart() {
		r.onTime(0);
		r.onEffectsMenu("Active Effects", List.of(item("Filet O' Fortune I", "Remaining: 30:00")), 0);
		for (long t = 0; t <= 60_000; t += 500) r.onTime(t);
		// Closing the game from a lobby long after: only the minute in SkyBlock counts.
		Reminder next = new Reminder();
		long later = 86_400_000;
		next.load(r.saved(), later);
		next.onTime(later);
		assertTrue(next.active(Food.FILET));
		assertEquals(29 * 60_000, next.left(Food.FILET, later));
		assertTrue(next.known(Food.COLD) && !next.active(Food.COLD));
		assertFalse(Reminder.changed(r.saved(), r.saved()));
		assertTrue(Reminder.changed(null, r.saved()));
		assertFalse(Reminder.changed(null, new Reminder().saved()));
		assertTrue(Reminder.changed(Map.of("FILET", 30_000L), Map.of("FILET", 0L)));
	}

	/** Nor while in a lobby or another game. */
	@Test
	void stopsOutsideSkyBlock() {
		r.onTime(0);
		r.onEffectsMenu("Active Effects", List.of(item("Filet O' Fortune I", "Remaining: 10:00")), 0);
		r.onTime(500);
		r.onTime(3_600_500);
		r.onEffects(null, null, 3_600_500);
		assertTrue(r.active(Food.FILET));
		assertEquals(599_500, r.left(Food.FILET, 3_600_500));
		r.onChatLine("§aYou cleared all of your active effects!");
		assertFalse(r.active(Food.FILET));
	}

	/** [x]: only that line, until the next mineshaft or until the food runs out again. */
	@Test
	void closedLines() {
		String filet = "§6Ye: §fFilet O' Fortune §b(+20 Fortune)", mine = "§6Loadout: §fshaft mine §6giy";
		r.onEffects(new Effects(Map.of(Food.POTATO, 9_000_000L, Food.COLD, 9_000_000L), true), null, 0);
		r.onEffects(new Effects(Map.of(Food.POTATO, 9_000_000L, Food.COLD, 9_000_000L), true), null, 3_000);
		r.onPlace(true, false, true, 3_000);
		assertEquals(List.of(mine, filet), lines("shaft spawn", 3_000).lines());
		r.close(filet);
		assertEquals(List.of(mine), lines("shaft spawn", 3_500).lines());
		// Eaten later and run out: told again.
		r.onEaten(Food.FILET, 4_000);
		r.onEffects(PARTIAL, null, 4_000 + Reminder.FOOD_MS);
		Reminder.Lines l = lines("shaft mine", 4_000 + Reminder.FOOD_MS);
		assertEquals(List.of(Food.FILET), l.ended());
		assertEquals(List.of(filet), l.lines());
		r.close(filet);
		long t = 5_000 + Reminder.FOOD_MS;
		assertEquals(List.of(), lines("shaft mine", t).lines());
		// Still away after leaving, back in the next mineshaft.
		r.onPlace(false, true, false, t);
		r.onPlace(false, true, false, t + 3_000);
		mine(t + 3_000);
		assertEquals(List.of(), lines("shaft spawn", t + 6_000).lines());
		r.onPlace(true, false, true, t + 7_000);
		assertEquals(List.of(filet), lines("shaft mine", t + 7_000).lines());
	}
}
