package com.mitocet.miningprofit;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Frozen Corpse RNG Meter ("pity") for the site's Vanguard corpse tab (Mito, 2026-12-23): the menu gives the exact
 * value and the selected drop, every corpse looted after that adds its XP. The Hypixel API has neither. Kept in the
 * config, so what changed while the site was closed gets there when it opens; the open page asks every few seconds
 * ({@link #answer}).
 *
 * Rules from the wiki (hypixelskyblock.minecraft.wiki, RNG_Meters and Frozen_Corpses): the selected drop takes its
 * needed XP off a full meter, or sets a meter that was not full back to 0; other drops leave it alone. The corpse
 * message says nothing about XP (seen in Mito's log), so it is counted from the corpse type.
 */
public final class RngMeter {
	private static final Map<String, Integer> CORPSE_XP = Map.of("LAPIS", 500, "UMBER", 2500, "TUNGSTEN", 2500, "VANGUARD", 25_000);
	/** XP each drop needs, by {@link #key}. */
	private static final Map<String, Long> NEED = Map.ofEntries(
		Map.entry("deadmanschestplate", 12_000L),
		Map.entry("flawlessonyxgemstone", 60_000L), Map.entry("flawlesscitrinegemstone", 60_000L),
		Map.entry("flawlessperidotgemstone", 60_000L), Map.entry("flawlessaquamarinegemstone", 60_000L),
		Map.entry("refinedumber", 60_000L), Map.entry("refinedtungsten", 60_000L), Map.entry("glaciteamalgamation", 60_000L),
		Map.entry("icecold", 60_000L), Map.entry("bluegoblinegg", 60_000L),
		Map.entry("opalcrystal", 75_000L), Map.entry("onyxcrystal", 75_000L), Map.entry("peridotcrystal", 75_000L),
		Map.entry("aquamarinecrystal", 75_000L), Map.entry("citrinecrystal", 75_000L), Map.entry("dwarvenosmetallicminis", 75_000L),
		Map.entry("umberkey", 100_000L), Map.entry("tungstenkey", 100_000L), Map.entry("mithrilplate", 150_000L),
		Map.entry("umberplate", 300_000L), Map.entry("tungstenplate", 300_000L), Map.entry("frozenscute", 750_000L),
		Map.entry("cagedwisp", 1_250_000L), Map.entry("skeletonkey", 1_250_000L), Map.entry("shatteredlocket", 2_500_000L),
		Map.entry("frostbittendye", 5_000_000L));

	private static final Pattern HEADER = Pattern.compile("(LAPIS|UMBER|TUNGSTEN|VANGUARD) CORPSE LOOT!");
	private static final Pattern AMOUNT = Pattern.compile("\\s+x[\\d,]+$");
	private static final Pattern SET = Pattern.compile("You set your Frozen Corpses? RNG Meter to drop (.+)!");
	private static final Pattern RESET = Pattern.compile("You reset your selected drop for your Frozen Corpses? RNG Meter!");
	private static final Pattern STORED = Pattern.compile("Stored Frozen Corpse XP: ([\\d,]+)");
	private static final Pattern ITEM_XP = Pattern.compile("Frozen Corpse XP: ([\\d,]+)/[\\d,]+");
	private static final Pattern MILESTONE = Pattern.compile("Milestone (I|II|III|IV|V|VI|VII) Rewards");
	private static final Pattern PROGRESS = Pattern.compile("([\\d,.]+)([kK]?)/([\\d,.]+)([kK]?)$");
	private static final List<String> ROMAN = List.of("I", "II", "III", "IV", "V", "VI", "VII");
	private static final long LOOT_MS = 3_000;

	/** What is saved. */
	public static final class State {
		/** Stored XP; null = the menu was never opened, nothing to count from. */
		public Long xp;
		/** {@link #key} of the selected drop, "" = none selected, null = not known. */
		public String drop;
		/** Frozen Corpse Milestone 0-7, null = that menu was not opened. */
		public Integer milestone;
		/** Pity attribute: percent more meter XP, found out from two looks at the menu; null = not yet. */
		public Integer pity;
		/** When each last changed or was seen in its menu (ms): the site only takes over what is newer than it has. */
		public long xpAt, dropAt, milestoneAt;
		/** Value at the last look, and XP (without the attribute) of the corpses since; seen = null when a drop came between. */
		public Long seen;
		public long since;
	}

	/** One item of a menu: its name and lore lines, without colour codes. */
	public record Item(String name, List<String> lore) {}

	/** What a menu said; null parts were not there. */
	public record Reading(Long xp, String drop, Integer milestone) {}

	private final State s;
	// The corpse message being read.
	private long lootUntil;
	private long before;
	private long gain;

	public RngMeter(State state) {
		s = state;
	}

	/** Letters and digits only, so a gem's symbol or an apostrophe doesn't matter. */
	static String key(String name) {
		String k = AMOUNT.matcher(name.trim()).replaceAll("").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
		return k.contains("icecold") ? "icecold" : k; // "Enchanted Book (Ice Cold I)" in the menu
	}

	/** Menus that show the meter or the milestones. */
	public static boolean isMenu(String title) {
		String t = title.trim();
		return t.startsWith("Frozen Corpses RNG Meter") || t.startsWith("Frozen Corpse RNG Meter") || t.startsWith("Frozen Corpse Milestones");
	}

	/** Every chat line, without colour codes. True = something changed. */
	public boolean onChatLine(String raw, long now) {
		String line = raw.trim();
		Matcher set = SET.matcher(line);
		if (set.matches()) return select(key(set.group(1)), now);
		if (RESET.matcher(line).matches()) return select("", now);
		Matcher head = HEADER.matcher(line);
		if (head.matches()) {
			if (s.xp == null) return false;
			int base = CORPSE_XP.get(head.group(1));
			before = s.xp;
			gain = Math.round(base * (100 + (s.pity == null ? 0 : s.pity)) / 100.0);
			s.xp = before + gain;
			s.since += base;
			s.xpAt = now;
			lootUntil = now + LOOT_MS;
			return true;
		}
		if (now > lootUntil) return false;
		if (line.startsWith("▬")) {
			lootUntil = 0;
			return false;
		}
		if (s.drop == null || s.drop.isEmpty() || !key(line).equals(s.drop)) return false;
		// The selected drop came: a full meter pays for it, else it starts again. Only once per corpse.
		Long need = NEED.get(s.drop);
		s.xp = (need != null && before >= need ? before - need : 0) + gain;
		s.seen = null;
		s.xpAt = now;
		lootUntil = 0;
		return true;
	}

	private boolean select(String drop, long now) {
		s.drop = drop;
		s.dropAt = now;
		return true;
	}

	/** Reads a menu's items. */
	public static Reading read(List<Item> items) {
		Long xp = null, most = null;
		String drop = null;
		int panes = 0, open = 0;
		for (Item item : items) {
			String under = null;
			for (int i = 0; i < item.lore.size(); i++) {
				String line = item.lore.get(i).trim();
				Matcher m = STORED.matcher(line);
				if (m.find()) xp = number(m.group(1));
				m = ITEM_XP.matcher(line);
				if (m.matches()) {
					long v = number(m.group(1));
					most = most == null ? v : Math.max(most, v);
				}
				if (line.startsWith("You don't have an RNG drop")) drop = "";
				else if (line.equals("SELECTED")) drop = key(item.name);
				else if (line.startsWith("Selected Drop")) {
					// The name is on the same line or the next one.
					String rest = line.substring("Selected Drop".length()).replaceFirst("^:", "").trim();
					under = !rest.isEmpty() ? rest : i + 1 < item.lore.size() ? item.lore.get(i + 1).trim() : "";
				}
			}
			if (under != null && NEED.containsKey(key(under))) drop = key(under);
			Matcher m = MILESTONE.matcher(item.name.trim());
			if (m.matches()) {
				panes++;
				int n = ROMAN.indexOf(m.group(1)) + 1;
				for (String l : item.lore) {
					Matcher p = PROGRESS.matcher(l.trim());
					if (p.find() && amount(p.group(1), p.group(2)) < amount(p.group(3), p.group(4)) && (open == 0 || n < open)) open = n;
				}
			}
		}
		// Items arrive one by one: the milestone is only known with all seven there.
		Integer milestone = panes < ROMAN.size() ? null : open == 0 ? ROMAN.size() : open - 1;
		return new Reading(xp != null ? xp : most, drop, milestone);
	}

	/**
	 * Takes over what the menu says. first = the first look since the menu was opened: it counts as checked now, also
	 * when all was right, so the site corrects what it has. True = something to save.
	 */
	public boolean onMenu(Reading r, boolean first, long now) {
		boolean changed = false;
		if (r.xp != null && (first || !r.xp.equals(s.xp))) {
			if (s.seen != null && s.since >= 10_000) {
				double more = ((double) (r.xp - s.seen) / s.since - 1) * 100;
				long whole = Math.round(more);
				if (whole >= 0 && whole <= 10 && Math.abs(more - whole) < 0.1) s.pity = (int) whole;
			}
			s.xp = r.xp;
			s.xpAt = now;
			s.seen = r.xp;
			s.since = 0;
			changed = true;
		}
		if (r.drop != null && (first || !r.drop.equals(s.drop))) changed = select(r.drop, now);
		if (r.milestone != null && (first || !r.milestone.equals(s.milestone))) {
			s.milestone = r.milestone;
			s.milestoneAt = now;
			changed = true;
		}
		return changed;
	}

	/** What the site gets: "ok", then name=value lines with the time of each (only what is known). */
	public String answer() {
		StringBuilder b = new StringBuilder("ok");
		if (s.xp != null) b.append("\nxp=").append(s.xp).append("\nxpAt=").append(s.xpAt);
		if (s.pity != null) b.append("\npity=").append(s.pity);
		if (s.drop != null) b.append("\ndrop=").append(s.drop).append("\ndropAt=").append(s.dropAt);
		if (s.milestone != null) b.append("\nmilestone=").append(s.milestone).append("\nmilestoneAt=").append(s.milestoneAt);
		return b.toString();
	}

	private static long number(String n) {
		return Long.parseLong(n.replace(",", ""));
	}

	/** "1.2" + "k" = 1200. */
	private static double amount(String n, String k) {
		return Double.parseDouble(n.replace(",", "")) * (k.isEmpty() ? 1 : 1000);
	}
}
