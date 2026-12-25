package com.mitocet.miningprofit;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reminds about mining food and loadouts (Mito, 2026-12-25). In a mineshaft worth mining: wear the
 * mining loadout and eat the Chilled Pristine Potato. After leaving it, still in the mining loadout:
 * go back to the spawn loadout. Also there: put the Parrot on (its Repeat ability makes potions last up
 * to 40% longer) and use the Cold Resistance potion. While mining anywhere: eat the Filet O' Fortune. A food that runs
 * out while it is needed is told once. Only tells, never eats or changes anything. Pure logic, so it
 * is tested without the game.
 *
 * The foods and their hour are from the wiki (hypixelskyblock.minecraft.wiki). The effect lines of
 * the tab list and its footer, and "You equipped <loadout>!", are read the way Surveyor does it
 * (github.com/forenick/Surveyor, LGPL-3.0: EffectText, patterns.txt); the effect names are also
 * SkyHanni's (NonGodPotEffect, EffectApi; LGPL-2.1, github.com/hannibal002/SkyHanni).
 */
public final class Reminder {
	public enum Food {
		POTATO("Chilled Pristine Potato", "Chilled Pristine Potato", "+0.1 Pristine"),
		FILET("Filet O' Fortune", "Filet O' Fortune", "+20 Fortune"),
		/** A potion, told by its BUFF! chat line when used. +10 is tier IV. */
		COLD("Cold Resistance", "Cold Resistance potu", "+10 Cold Resistance");

		/** Its name in the effect lists. */
		final String effect;
		public final String title;
		public final String gives;

		Food(String effect, String title, String gives) {
			this.effect = effect;
			this.title = title;
			this.gives = gives;
		}
	}

	/** Both foods last an hour; a potion of unknown length is taken as that long too. */
	static final long FOOD_MS = 3_600_000;
	/** A complete effect list has to lack a food this long before it counts as gone (the tab list comes in pieces). */
	static final long GONE_MS = 3_000;
	/** The tab list needs a moment to show a food just eaten. */
	static final long EATEN_MS = 15_000;
	/** This many samples (half a second each) of hitting blocks within MINE_WINDOW_MS is mining... */
	static final int MINE_SAMPLES = 6;
	static final long MINE_WINDOW_MS = 30_000;
	/** ...and it lasts this long after the last one. */
	static final long MINING_MS = 60_000;
	/** Out of a mineshaft for this long (the scoreboard fills line by line). */
	static final long LEFT_MS = 3_000;
	/** A loadout line goes away after this, for a player who changes gear without a loadout. */
	static final long LOADOUT_MS = 180_000;

	private static final Pattern COLOR = Pattern.compile("§.");
	/** Header of the tab list's Effects widget. */
	private static final Pattern WIDGET = Pattern.compile("Active Effects: \\((\\d+)\\)");
	/** " Filet O' Fortune I: 45m" in the widget, "Filet O' Fortune I 45m" in the footer. */
	private static final Pattern EFFECT = Pattern.compile("(.+?)(?: [IVX]+)?:? ((?:\\d+[dhms] ?)+)");
	private static final Pattern FOOTER_COUNT = Pattern.compile("You have (\\d+) (?:non-god |active )?effects?[.!].*");
	private static final Pattern TIME = Pattern.compile("(\\d+)([dhms])");
	private static final Pattern EQUIPPED = Pattern.compile("You equipped (.+)!(?: \\(\\d+\\))?");

	/** The effects a list shows with their time left (ms, rounded up), and whether it shows all of them. */
	public record Effects(Map<Food, Long> shown, boolean complete) {}

	// ---------- reading ----------

	/** The Effects widget in the tab list; null = it isn't there. */
	public static Effects fromTab(List<String> lines) {
		int count = -1;
		int seen = 0;
		Map<Food, Long> shown = new EnumMap<>(Food.class);
		for (String raw : lines) {
			String line = COLOR.matcher(raw).replaceAll("");
			if (count < 0) {
				Matcher m = WIDGET.matcher(line.trim());
				if (m.matches()) count = Integer.parseInt(m.group(1));
				continue;
			}
			// The widget's lines are indented; the list goes on in the next column under an "Info" line.
			if (line.isBlank() || line.trim().equals("Info")) continue;
			if (!line.startsWith(" ") || !effect(line.trim(), shown)) break;
			seen++;
		}
		return count < 0 ? null : new Effects(shown, seen >= count);
	}

	/** The text under the tab list. It names only one of the effects, so it is seldom complete. null = no effects part. */
	public static Effects fromFooter(String footer) {
		boolean in = false;
		int count = -1;
		int seen = 0;
		Map<Food, Long> shown = new EnumMap<>(Food.class);
		for (String raw : COLOR.matcher(footer).replaceAll("").split("\\R")) {
			String line = raw.trim();
			if (!in) {
				in = line.equals("Active Effects");
				continue;
			}
			if (line.isEmpty()) {
				if (seen > 0 || count >= 0) break;
				continue;
			}
			Matcher m = FOOTER_COUNT.matcher(line);
			if (m.matches()) count = Integer.parseInt(m.group(1));
			else if (effect(line, shown)) seen++;
		}
		return in ? new Effects(shown, count >= 0 && seen >= count) : null;
	}

	/** Reads one effect line into shown if it is a food; false = not an effect line. */
	private static boolean effect(String line, Map<Food, Long> shown) {
		Matcher m = EFFECT.matcher(line);
		if (!m.matches()) return false;
		for (Food f : Food.values()) if (f.effect.equals(m.group(1).trim())) shown.put(f, time(m.group(2)));
		return true;
	}

	/** "1h 5m" in ms, up to the end of its last unit: "45m" can still be 45:59. */
	static long time(String text) {
		long sum = 0, unit = 0;
		Matcher m = TIME.matcher(text);
		while (m.find()) {
			unit = switch (m.group(2)) {
				case "d" -> 86_400_000L;
				case "h" -> 3_600_000L;
				case "m" -> 60_000L;
				default -> 1_000L;
			};
			sum += Long.parseLong(m.group(1)) * unit;
		}
		return sum + unit;
	}

	private static final Pattern BUFF = Pattern.compile("BUFF! You (?:have gained|splashed yourself with|were splashed by .+ with) Cold Resistance [IVX]+!.*");
	/** "Cold Resistance IV (51:12)" in the potion's lore. */
	private static final Pattern POTION_TIME = Pattern.compile("Cold Resistance [IVX]+ \\((?:(\\d+):)?(\\d+):(\\d\\d)\\)");
	/** From Mito's log; Hypixel's older line has no level (SkyHanni CurrentPetApi). */
	private static final Pattern PET = Pattern.compile("(?:You summoned your|Autopet equipped your) (?:\\[Lvl \\d+] )?(.+?)(?: ✦)?!.*");
	private static final Pattern PET_TAB = Pattern.compile("\\[Lvl \\d+] (?:\\[.*?] )?(.+?)(?: ✦)?");

	/** The chat line of using (or being splashed with) a Cold Resistance potion. */
	public static boolean coldBuff(String line) {
		return BUFF.matcher(COLOR.matcher(line).replaceAll("").trim()).matches();
	}

	/** How long the potion with this lore lasts (ms); 0 = it is not a Cold Resistance potion. */
	public static long potionTime(List<String> lore) {
		for (String raw : lore) {
			Matcher m = POTION_TIME.matcher(COLOR.matcher(raw).replaceAll("").trim());
			if (!m.matches()) continue;
			long h = m.group(1) == null ? 0 : Long.parseLong(m.group(1));
			return ((h * 60 + Long.parseLong(m.group(2))) * 60 + Long.parseLong(m.group(3))) * 1000;
		}
		return 0;
	}

	/** Reads the pet from chat; a loadout can bring another pet without telling which. */
	public void onChatLine(String line) {
		String text = COLOR.matcher(line).replaceAll("").trim();
		Matcher m = PET.matcher(text);
		if (m.matches()) parrot = m.group(1).equals("Parrot");
		else if (text.startsWith("You despawned your ") || equipped(line) != null) parrot = false;
	}

	/** The tab list's Pet widget, when it is there, knows better than the chat. */
	public void onPetTab(List<String> lines) {
		for (int i = 0; i + 1 < lines.size(); i++) {
			if (!COLOR.matcher(lines.get(i)).replaceAll("").trim().equals("Pet:")) continue;
			Matcher m = PET_TAB.matcher(COLOR.matcher(lines.get(i + 1)).replaceAll("").trim());
			if (m.matches()) parrot = m.group(1).equals("Parrot");
			return;
		}
	}

	/** The loadout in "You equipped shaft mine!"; null for other lines, also "You equipped a <item>!". */
	public static String equipped(String line) {
		Matcher m = EQUIPPED.matcher(COLOR.matcher(line).replaceAll("").trim());
		return m.matches() && !m.group(1).matches("an? .+") ? m.group(1).trim() : null;
	}

	static boolean same(String a, String b) {
		return a != null && b != null && a.trim().toLowerCase(Locale.ROOT).equals(b.trim().toLowerCase(Locale.ROOT));
	}

	// ---------- foods ----------

	private static final class State {
		/** When it runs out; 0 = never seen active. */
		long until;
		boolean active;
		/** Neither seen active nor missing from a complete list yet. */
		boolean known;
		long missingSince = -1;
		long eatenAt = Long.MIN_VALUE / 2;
	}

	/** The Parrot is the pet that is out. */
	private boolean parrot;
	private final Map<Food, State> foods = new EnumMap<>(Food.class);
	/** Foods that ran out and are not told yet. */
	private final List<Food> ended = new ArrayList<>();

	{
		for (Food f : Food.values()) foods.put(f, new State());
	}

	/** Twice a second with what the tab list and its footer show now (null = not there). */
	public void onEffects(Effects tab, Effects footer, long now) {
		for (Food f : Food.values()) {
			State s = foods.get(f);
			Long left = tab != null ? tab.shown.get(f) : null;
			if (left == null && footer != null) left = footer.shown.get(f);
			boolean missing = left == null && (tab != null && tab.complete || footer != null && footer.complete);
			if (left != null) {
				s.until = now + left;
				s.missingSince = -1;
				s.active = s.known = true;
				continue;
			}
			if (!missing) {
				s.missingSince = -1;
			} else {
				if (s.missingSince < 0) s.missingSince = now;
				if (now - s.missingSince >= GONE_MS && now - s.eatenAt >= EATEN_MS) {
					end(f, s);
					continue;
				}
			}
			if (s.active && now >= s.until) end(f, s);
		}
	}

	private void end(Food f, State s) {
		if (s.active) ended.add(f);
		s.active = false;
		s.known = true;
	}

	/** The player ate one: its count in the inventory went down in the hand. */
	public void onEaten(Food f, long now) {
		start(f, FOOD_MS, now);
	}

	/** A Cold Resistance potion was used; ms = its length (0 = not known), longer with the Parrot. */
	public void onCold(long ms, long now) {
		start(Food.COLD, ms <= 0 ? FOOD_MS : parrot ? ms * 14 / 10 : ms, now);
	}

	private void start(Food f, long ms, long now) {
		State s = foods.get(f);
		s.active = s.known = true;
		s.until = now + ms;
		s.eatenAt = now;
		s.missingSince = -1;
	}

	public boolean active(Food f) {
		return foods.get(f).active;
	}

	/** False while nothing told whether it is active; then nothing is reminded either. */
	public boolean known(Food f) {
		return foods.get(f).known;
	}

	// ---------- mining ----------

	private final java.util.ArrayDeque<Long> hits = new java.util.ArrayDeque<>();
	private long miningUntil;

	/** Twice a second while a mining tool hits blocks. */
	public void onMining(long now) {
		hits.add(now);
		while (now - hits.peek() > MINE_WINDOW_MS) hits.poll();
		if (hits.size() >= MINE_SAMPLES) miningUntil = now + MINING_MS;
	}

	public boolean mining(long now) {
		return now < miningUntil;
	}

	// ---------- mineshaft and loadout ----------

	private boolean inShaft;
	private boolean worth;
	private long worthAt;
	private long outSince = -1;
	/** When the player was seen out of the mineshaft; -1 = nothing to go back for. */
	private long leftAt = -1;

	/**
	 * Twice a second: shaft = its code is on the scoreboard, out = the scoreboard is there without one
	 * (neither while a server loads); worthIt = the corpses were read and it is worth mining.
	 */
	public void onPlace(boolean shaft, boolean out, boolean worthIt, long now) {
		if (shaft) {
			outSince = -1;
			leftAt = -1;
			if (worthIt && !worth) worthAt = now;
			inShaft = true;
			worth = worthIt;
		} else if (out && inShaft) {
			if (outSince < 0) outSince = now;
			if (now - outSince < LEFT_MS) return;
			inShaft = worth = false;
			leftAt = now;
		}
	}

	/** Line kinds on the screen, in order. */
	public record Lines(List<String> lines, List<Food> ended) {}

	/**
	 * What to show now. ended = foods that just ran out and are needed, returned once. worn = the last
	 * loadout equipped (null = not known: told to wear the mining one, not to go back).
	 */
	public Lines lines(boolean food, boolean loadout, String worn, String mine, String spawn, long now) {
		List<String> out = new ArrayList<>();
		// The potion comes before the loadout, whose own pet then takes the Parrot's place.
		if (food && worth && known(Food.COLD) && !active(Food.COLD)) {
			if (!parrot) out.add("§6Pet: §fParrot §6tak §b(pot daha uzun sürer)");
			out.add("§6İç: §f" + Food.COLD.title + " §b(" + Food.COLD.gives + ")");
		}
		if (loadout && worth && !same(worn, mine) && now - worthAt < LOADOUT_MS) out.add("§6Loadout: §f" + mine + " §6giy");
		if (leftAt >= 0 && !same(worn, mine)) leftAt = -1;
		if (loadout && leftAt >= 0 && now - leftAt < LOADOUT_MS) out.add("§6Loadout: §f" + spawn + " §6(geri dön)");
		List<Food> told = new ArrayList<>();
		for (Food f : Food.values()) {
			boolean needed = food && (f == Food.FILET ? worth || mining(now) : worth);
			if (!needed) continue;
			if (ended.contains(f)) told.add(f);
			if (f != Food.COLD && known(f) && !active(f)) out.add("§6Ye: §f" + f.title + " §b(" + f.gives + ")");
		}
		ended.clear();
		return new Lines(out, told);
	}

	/** A food is needed now but nothing shows whether it is active. */
	public boolean unreadable(long now) {
		return worth && !(known(Food.POTATO) && known(Food.COLD)) || (worth || mining(now)) && !known(Food.FILET);
	}
}
