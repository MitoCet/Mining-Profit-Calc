package com.mitocet.miningprofit;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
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
 *
 * The tab's other fields fill themselves too (Mito: everything automatic), see {@link #facts}: crystals already owned,
 * Gifts from the Departed, Resourceful and the milestone from the profile the mod fetches anyway for its sack check
 * (field names as in skyblock-pv and zikeji/node-hypixel), the milestone also from every corpse message after that
 * (Mito, 2026-12-31: it should go up by itself), a crystal also from the corpse that gave it, the Blue
 * Cheese Goblin Omelette from the drill's lore.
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
	/** Hypixel saves profiles late: for this long a crystal seen in a corpse counts more than the profile. */
	private static final long PROFILE_LATE_MS = 10 * 60_000;
	private static final List<String> CRYSTALS = List.of("AQUAMARINE", "CITRINE", "ONYX", "OPAL", "PERIDOT");
	private static final List<String> TYPES = List.of("LAPIS", "UMBER", "TUNGSTEN", "VANGUARD");
	/** Corpses each milestone needs, in the order of {@link #TYPES} (wiki, Frozen_Corpses). */
	private static final int[][] MILESTONES = {{10, 0, 0, 0}, {25, 1, 1, 0}, {50, 5, 5, 0}, {100, 10, 10, 1}, {250, 25, 25, 5}, {500, 50, 50, 10}, {1000, 100, 100, 20}};

	/** What is saved. */
	public static final class State {
		/** Stored XP; null = the menu was never opened, nothing to count from. */
		public Long xp;
		/** {@link #key} of the selected drop, "" = none selected, null = not known. */
		public String drop;
		/** The last drop that was selected, kept while none is: the one the player fills the meter for; null = not seen yet. */
		public String last;
		/** Frozen Corpse Milestone 0-7, null = that menu was not opened. */
		public Integer milestone;
		/** Corpses looted so far, in the order of {@link #TYPES}: from the profile, then one more per corpse message; null = not known yet. */
		public int[] looted;
		/** Pity attribute: percent more meter XP, found out from two looks at the menu; null = not yet. */
		public Integer pity;
		/** When each last changed or was seen in its menu (ms): the site only takes over what is newer than it has. */
		public long xpAt, dropAt, milestoneAt;
		/** Value at the last look, and XP (without the attribute) of the corpses since; seen = null when a drop came between. */
		public Long seen;
		public long since;
		/** gift, resourceful, omelette (0/1), crystalONYX… (0/1), and when each last changed. */
		public Map<String, Integer> facts = new TreeMap<>();
		public Map<String, Long> factsAt = new TreeMap<>();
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
	private boolean dropSeen;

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
			lootUntil = now + LOOT_MS;
			boolean counted = s.looted != null;
			if (counted) s.looted[TYPES.indexOf(head.group(1))]++;
			if (s.xp == null) return raiseMilestone(now) | counted; // no meter XP to count from
			int base = CORPSE_XP.get(head.group(1));
			before = s.xp;
			gain = Math.round(base * (100 + (s.pity == null ? 0 : s.pity)) / 100.0);
			s.xp = before + gain;
			s.since += base;
			s.xpAt = now;
			dropSeen = false;
			raiseMilestone(now);
			return true;
		}
		if (now > lootUntil) return false;
		if (line.startsWith("▬")) {
			lootUntil = 0;
			return false;
		}
		String item = key(line);
		boolean crystal = false;
		for (String c : CRYSTALS) {
			if (item.equals(c.toLowerCase(Locale.ROOT) + "crystal")) crystal = fact("crystal" + c, 1, now);
		}
		if (s.xp == null || dropSeen || s.drop == null || s.drop.isEmpty() || !item.equals(s.drop)) return crystal;
		// The selected drop came: a full meter pays for it, else it starts again. Only once per corpse.
		Long need = NEED.get(s.drop);
		s.xp = (need != null && before >= need ? before - need : 0) + gain;
		s.seen = null;
		s.xpAt = now;
		dropSeen = true;
		return true;
	}

	/** The dear drops, by name: of these the site's Vanguard tab picks the best one by what it is worth per XP. */
	private static final List<String> DEAR = List.of("Shattered Locket", "Frostbitten Dye", "Caged Wisp", "Skeleton Key", "Frozen Scute",
		"Umber Plate", "Tungsten Plate", "Mithril Plate");

	/**
	 * The drop to select when the meter is full for it and none is selected (Mito, 2027-01-01), else null. Without a
	 * selection the meter fills for no drop in particular, so it is the last one selected, or if that was never seen
	 * the one worth most per XP. Like Surveyor, which goes by the last pick too (MeterReminder, RngMeter.off;
	 * github.com/forenick/Surveyor, LGPL-3.0; own code).
	 */
	public String fullFor(Prices p) {
		if (s.xp == null || s.drop == null || !s.drop.isEmpty()) return null;
		String name = s.last == null ? null : title(s.last, p);
		if (name == null) {
			double best = 0;
			for (String d : DEAR) {
				Prices.Item i = p.byName(d);
				double per = i == null ? 0 : i.value() / NEED.get(key(d));
				if (per > best) {
					best = per;
					name = d;
				}
			}
		}
		return name != null && s.xp >= NEED.get(key(name)) ? name : null;
	}

	/** A drop's name from its {@link #key}; null = not one of the meter's drops. */
	private static String title(String drop, Prices p) {
		if (!NEED.containsKey(drop)) return null;
		for (String d : DEAR) if (key(d).equals(drop)) return d;
		for (Prices.Item i : p.all()) if (i.name() != null && key(i.name()).equals(drop)) return i.name();
		return null;
	}

	private boolean select(String drop, long now) {
		if (!drop.isEmpty()) s.last = drop;
		else if (s.drop != null && !s.drop.isEmpty()) s.last = s.drop;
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

	/** Takes over a value if it changed. */
	private boolean fact(String name, int value, long now) {
		if (Integer.valueOf(value).equals(s.facts.get(name))) return false;
		s.facts.put(name, value);
		s.factsAt.put(name, now);
		return true;
	}

	/** Lore of the drills in the inventory: is a Blue Cheese Goblin Omelette in one of them. */
	public boolean onInventory(List<Item> items, long now) {
		boolean drill = false, omelette = false;
		for (Item item : items) {
			for (String l : item.lore) {
				String line = l.trim();
				if (line.endsWith(" DRILL") || line.contains(" DRILL ")) drill = true;
				if (line.startsWith("Blue Cheese Goblin Omelette Part")) omelette = drill = true;
			}
		}
		return drill && fact("omelette", omelette ? 1 : 0, now);
	}

	/** The player's member object of a profile answer. */
	public boolean onProfile(JsonObject member, long now) {
		boolean changed = false;
		JsonObject core = obj(member, "mining_core");
		JsonObject nodes = obj(obj(member, "skill_tree"), "nodes");
		nodes = nodes != null ? obj(nodes, "mining") : obj(core, "nodes");
		if (nodes != null) changed |= fact("gift", number(nodes, "gifts_from_the_departed"), now);
		JsonObject perks = obj(obj(member, "player_data"), "perks");
		if (perks != null) changed |= fact("resourceful", number(perks, "resourceful"), now);
		JsonObject crystals = obj(core, "crystals");
		if (crystals != null) {
			for (String c : CRYSTALS) {
				JsonObject o = obj(crystals, c.toLowerCase(Locale.ROOT) + "_crystal");
				String state = o == null || !o.has("state") ? "NOT_FOUND" : o.get("state").getAsString();
				if (now - s.factsAt.getOrDefault("crystal" + c, 0L) < PROFILE_LATE_MS) continue;
				changed |= fact("crystal" + c, state.equals("NOT_FOUND") ? 0 : 1, now);
			}
		}
		JsonObject looted = obj(obj(member, "glacite_player_data"), "corpses_looted");
		if (looted != null) {
			int[] have = new int[TYPES.size()];
			for (int i = 0; i < have.length; i++) {
				have[i] = number(looted, TYPES.get(i).toLowerCase(Locale.ROOT));
				// Hypixel saves profiles late: corpses seen since then are not in it yet.
				if (s.looted != null) have[i] = Math.max(have[i], s.looted[i]);
			}
			if (!Arrays.equals(have, s.looted)) {
				s.looted = have;
				changed = true;
			}
			changed |= raiseMilestone(now);
		}
		return changed;
	}

	/**
	 * The milestone the counted corpses reach. No source gives the text of Hypixel's own milestone message, so it is not
	 * waited for. Milestones are never lost and the menu may already have shown a newer one, so it only goes up.
	 */
	private boolean raiseMilestone(long now) {
		if (s.looted == null) return false;
		int n = 0;
		for (int i = 0; i < MILESTONES.length; i++) {
			boolean all = true;
			for (int k = 0; k < s.looted.length; k++) all &= s.looted[k] >= MILESTONES[i][k];
			if (all) n = i + 1;
		}
		if (s.milestone != null && n <= s.milestone) return false;
		// A milestone gives meter XP of its own: the next look at the menu must not take it for the Pity attribute.
		if (s.milestone != null) s.seen = null;
		s.milestone = n;
		s.milestoneAt = now;
		return true;
	}

	private static JsonObject obj(JsonObject o, String name) {
		JsonElement e = o == null ? null : o.get(name);
		return e != null && e.isJsonObject() ? e.getAsJsonObject() : null;
	}

	/** A missing perk or count is 0. */
	private static int number(JsonObject o, String name) {
		JsonElement e = o.get(name);
		return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber() ? e.getAsInt() : 0;
	}

	/** What the site gets: "ok", then name=value lines with the time of each (only what is known). */
	public String answer() {
		StringBuilder b = new StringBuilder("ok");
		if (s.xp != null) b.append("\nxp=").append(s.xp).append("\nxpAt=").append(s.xpAt);
		if (s.pity != null) b.append("\npity=").append(s.pity);
		if (s.drop != null) b.append("\ndrop=").append(s.drop).append("\ndropAt=").append(s.dropAt);
		if (s.milestone != null) b.append("\nmilestone=").append(s.milestone).append("\nmilestoneAt=").append(s.milestoneAt);
		s.facts.forEach((name, v) -> b.append('\n').append(name).append('=').append(v).append('\n').append(name).append("At=").append(s.factsAt.getOrDefault(name, 0L)));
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
