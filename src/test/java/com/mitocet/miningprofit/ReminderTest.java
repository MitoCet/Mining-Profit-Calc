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
		assertEquals(List.of("§6Loadout: §fshaft mine §6giy", "§6Ye: §fChilled Pristine Potato §b(+0.1 Pristine)",
			"§6Ye: §fFilet O' Fortune §b(+20 Fortune)"), lines("shaft spawn", 4_000).lines());
		// Each line goes away when it is done, at once also while the tab list is behind.
		r.onEaten(Food.POTATO, 5_000);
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
}
