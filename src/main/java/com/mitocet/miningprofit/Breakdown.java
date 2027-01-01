package com.mitocet.miningprofit;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * What was earned from what, for the big box: categories (Gemstone, Dwarven Metal…), and in each
 * one a row per material (Ruby, Tungsten…) with counts per kind (Rough, Flawed, Enchanted…).
 * Kept with Gson between game restarts. No Minecraft classes, so it can be tested on its own.
 */
public final class Breakdown {
	public static final String GEMSTONE = "Gemstone";
	public static final String METAL = "Dwarven Metal";
	public static final String OTHER = "Diğer";
	public static final String FIESTA = "Fiesta";
	public static final String CORPSE = "Corpse Loot";
	/** Rare drops of Glacite Mineshaft mobs (Glacite Amalgamation, Glacite Jewel…), Mito 2026-12-05. */
	public static final String MOB = "Mob Drop";
	/** Classic ores (Coal, Iron, Gold, Diamond, Lapis, Redstone, Emerald, Quartz, Obsidian). */
	public static final String ORE = "Ore";
	/**
	 * Loot of corpses that need a key, saved before the corpse type was kept (until v1.0.60): it
	 * cannot be told apart, so it counts only while all paid corpses count (/kazanc corpse), and
	 * then shows under Corpse Loot.
	 */
	public static final String KEYED = "Corpse Loot (anahtarlı)";
	/** Corpses that need a key, as their chat header names them (Lapis needs none). */
	public static final List<String> PAID = List.of("TUNGSTEN", "UMBER", "VANGUARD");

	/** Category of the loot of a paid corpse type; shows under Corpse Loot while that type counts. */
	public static String paidCat(String type) {
		return "Corpse Loot (" + title(type) + ")";
	}

	/**
	 * Which paid corpses count (/kazanc corpse, a type each) and whether the keys of those are
	 * taken off (/kazanc anahtar). Keys of corpses that do not count are never taken off. Mito, 2026-12-23.
	 * food: what the mining food and potions cost is taken off too (/kazanc yemek). Mito, 2027-01-01.
	 */
	public record Corpses(Set<String> paid, boolean keys, boolean food) {
		public Corpses(Set<String> paid, boolean keys) {
			this(paid, keys, false);
		}

		public static final Corpses LAPIS = new Corpses(Set.of(), false);
		public static final Corpses ALL = new Corpses(Set.copyOf(PAID), false);
		public static final Corpses ALL_LESS_KEYS = new Corpses(Set.copyOf(PAID), true);

		boolean all() {
			return paid.containsAll(PAID);
		}

		/** Whether a category counts: all but the loot of paid corpses that are turned off. */
		boolean counts(String cat) {
			if (cat.equals(KEYED)) return all();
			for (String type : PAID) if (cat.equals(paidCat(type))) return paid.contains(type);
			return true;
		}
	}

	/** Order of the kinds inside a row: raw first, then Enchanted; gem tiers low to high. */
	private static final List<String> UNIT_ORDER = List.of("", "Block", "Enchanted", "Enchanted Block", "Rough", "Flawed", "Fine", "Flawless");

	public static final class Row {
		public double coins;
		public Map<String, Double> counts = new HashMap<>();
	}

	public Map<String, Map<String, Row>> cats = new HashMap<>();
	/** Corpse keys used (name -> count) and what they were worth when used. */
	public Map<String, Double> keys = new HashMap<>();
	public double keyCoins;
	/** The same keys per corpse type (part of keys and keyCoins; what is missing here was saved before types were kept). */
	public Map<String, Row> paidKeys = new HashMap<>();

	/** Corpses looted per type (LAPIS, TUNGSTEN…), kept since the type is (after v1.0.60). */
	public Map<String, Double> corpses = new HashMap<>();

	/** Mining food and potions used (name -> count and what they cost), see {@link Consumables}; null in older saves. */
	public Map<String, Row> used = new HashMap<>();

	public void clear() {
		cats.clear();
		keys = new HashMap<>();
		keyCoins = 0;
		paidKeys = new HashMap<>();
		corpses = new HashMap<>();
		used = new HashMap<>();
	}

	/** A separate copy (a saved session keeps what it earned from, apart from the live one). */
	public Breakdown copy() {
		Breakdown c = new Breakdown();
		c.add(this, 1);
		return c;
	}

	/** Adds what {@code o} earned to this one (the total of the sessions ticked in the history). */
	public void plus(Breakdown o) {
		if (o != null) add(o, 1);
	}

	/** Takes what {@code o} earned from out of this one (a deleted session leaves Toplam). Never below 0. */
	public void subtract(Breakdown o) {
		if (o != null) add(o, -1);
	}

	private void add(Breakdown o, int sign) {
		for (Map.Entry<String, Map<String, Row>> c : o.cats.entrySet()) {
			for (Map.Entry<String, Row> r : c.getValue().entrySet()) {
				Row to = row(c.getKey(), r.getKey());
				to.coins = Math.max(0, to.coins + sign * r.getValue().coins);
				r.getValue().counts.forEach((u, n) -> {
					double v = to.counts.getOrDefault(u, 0.0) + sign * n;
					if (v > 1e-9) to.counts.put(u, v);
					else to.counts.remove(u);
				});
				if (to.coins <= 1e-9 && to.counts.isEmpty()) cats.get(c.getKey()).remove(r.getKey());
			}
			if (cats.containsKey(c.getKey()) && cats.get(c.getKey()).isEmpty()) cats.remove(c.getKey());
		}
		if (keys == null) keys = new HashMap<>();
		if (o.keys != null) o.keys.forEach((k, n) -> {
			double v = keys.getOrDefault(k, 0.0) + sign * n;
			if (v > 1e-9) keys.put(k, v);
			else keys.remove(k);
		});
		keyCoins = Math.max(0, keyCoins + sign * o.keyCoins);
		if (o.corpses != null) o.corpses.forEach((type, n) -> addCorpse(type, sign * n));
		if (o.paidKeys != null) o.paidKeys.forEach((type, r) -> r.counts.forEach((k, n) -> addPaidKey(type, k, sign * n, 0)));
		if (o.paidKeys != null) o.paidKeys.forEach((type, r) -> addPaidKey(type, null, 0, sign * r.coins));
		if (o.used != null) o.used.forEach((name, r) -> addUsed(name, sign * r.counts.getOrDefault("", 0.0), sign * r.coins));
	}

	/** A food or potion was used (n negative: taken out again). */
	public void addUsed(String name, double n, double coins) {
		if (used == null) used = new HashMap<>();
		Row r = used.computeIfAbsent(name, (k) -> new Row());
		r.coins = Math.max(0, r.coins + coins);
		if (r.counts.merge("", n, Double::sum) <= 1e-9) used.remove(name);
	}

	/** What the food and potions used cost, whether taken off or not. */
	public double usedCoins() {
		double t = 0;
		if (used != null) for (Row r : used.values()) t += r.coins;
		return t;
	}

	/** What is taken off for them: nothing while /kazanc yemek is off. */
	public double usedCost(Corpses set) {
		return set.food() ? usedCoins() : 0;
	}

	/** "2 Chilled Pristine Potato, 1 Filet O' Fortune" or null when nothing was used. */
	public String usedText() {
		if (used == null || used.isEmpty()) return null;
		List<String> out = new ArrayList<>();
		used.entrySet().stream().sorted(Comparator.comparingDouble((Map.Entry<String, Row> e) -> e.getValue().coins).reversed().thenComparing(Map.Entry::getKey))
			.forEach((e) -> out.add(Format.count(e.getValue().counts.getOrDefault("", 0.0)) + " " + e.getKey()));
		return String.join(", ", out);
	}

	/** A key used on a corpse of this type (n = 1), or given back (n = -1, coins negative). */
	public void addKey(String type, String name, int n, double coins) {
		addPaidKey(type, name, n, coins);
		if (keys == null) keys = new HashMap<>();
		keys.merge(name, (double) n, Double::sum);
		if (keys.get(name) <= 0) keys.remove(name);
		keyCoins = Math.max(0, keyCoins + coins);
	}

	/** A corpse of this type was looted. */
	public void addCorpse(String type, double n) {
		if (corpses == null) corpses = new HashMap<>();
		if (corpses.merge(type, n, Double::sum) <= 1e-9) corpses.remove(type);
	}

	private void addPaidKey(String type, String name, double n, double coins) {
		if (paidKeys == null) paidKeys = new HashMap<>();
		Row r = paidKeys.computeIfAbsent(type, (k) -> new Row());
		if (name != null && r.counts.merge(name, n, Double::sum) <= 1e-9) r.counts.remove(name);
		r.coins = Math.max(0, r.coins + coins);
		if (r.counts.isEmpty() && r.coins <= 1e-9) paidKeys.remove(type);
	}

	/**
	 * Corpse Loot of one corpse type (Mito, 2026-12-23): its loot rows and the keys taken off.
	 * {@code cat} is the category it is kept under; {@code opened} is 0 for loot saved before.
	 */
	public record CorpseGroup(String cat, String name, double opened, Breakdown loot) {
		public double coins() {
			return loot.total(CORPSE) - loot.keyCoins;
		}

		/** "Vanguard (2 corpse)". */
		public String title() {
			return opened > 0 ? name + " (" + Format.count(opened) + " corpse)" : name;
		}
	}

	/** What counts of Corpse Loot, one group per corpse type: Lapis, then the paid ones, then old loot without a type. */
	public List<CorpseGroup> corpseGroups(Corpses corpses) {
		List<CorpseGroup> out = new ArrayList<>();
		group(out, corpses, CORPSE, "LAPIS", "Lapis");
		for (String type : PAID) group(out, corpses, paidCat(type), type, title(type));
		group(out, corpses, KEYED, null, "Türü bilinmeyen (eski)");
		return out;
	}

	private void group(List<CorpseGroup> out, Corpses corpses, String cat, String type, String name) {
		if (!corpses.counts(cat)) return;
		Breakdown g = new Breakdown();
		if (cats.containsKey(cat)) g.cats.put(CORPSE, cats.get(cat));
		if (corpses.keys() && cat.equals(KEYED)) {
			// Keys saved before the type was kept: all keys less the ones with a type.
			g.keys = keys();
			g.keyCoins = keyCoins;
			if (paidKeys != null) for (Row r : paidKeys.values()) {
				r.counts.forEach((k, n) -> {
					if (g.keys.merge(k, -n, Double::sum) <= 1e-9) g.keys.remove(k);
				});
				g.keyCoins = Math.max(0, g.keyCoins - r.coins);
			}
			if (g.keys.isEmpty()) g.keyCoins = 0;
		} else if (corpses.keys() && type != null && paidKeys != null && paidKeys.containsKey(type)) {
			g.keys = new HashMap<>(paidKeys.get(type).counts);
			g.keyCoins = paidKeys.get(type).coins;
		}
		if (g.total(CORPSE) <= 0 && g.keys.isEmpty()) return;
		out.add(new CorpseGroup(cat, name, type == null || this.corpses == null ? 0 : this.corpses.getOrDefault(type, 0.0), g));
	}

	/** Coins of the loot of paid corpses that do not count. */
	public double hiddenLoot(Corpses corpses) {
		double t = 0;
		for (String cat : cats.keySet()) if (!corpses.counts(cat)) t += total(cat);
		return t;
	}

	/** What the keys taken off were worth: only those of the corpse types that count. */
	public double keyCost(Corpses corpses) {
		if (!corpses.keys()) return 0;
		if (corpses.all()) return keyCoins;
		double t = 0;
		if (paidKeys != null) for (String type : corpses.paid()) if (paidKeys.containsKey(type)) t += paidKeys.get(type).coins;
		return t;
	}

	/** "Anahtar: 2 Tungsten Key, 1 Umber Key · -8,4M" or null when no key was used. */
	public String keyText() {
		if (keys == null || keys.isEmpty()) return null;
		List<String> names = new ArrayList<>(keys.keySet());
		names.sort(null);
		StringBuilder sb = new StringBuilder("Anahtar:");
		boolean first = true;
		for (String n : names) {
			sb.append(first ? " " : ", ").append(Format.count(keys.get(n))).append(' ').append(n);
			first = false;
		}
		return sb.append(" · -").append(Format.coins(keyCoins)).toString();
	}

	private Row row(String cat, String row) {
		return cats.computeIfAbsent(cat, (k) -> new HashMap<>()).computeIfAbsent(row, (k) -> new Row());
	}

	public void addCount(String cat, String row, String unit, double count) {
		row(cat, row).counts.merge(unit, count, Double::sum);
	}

	public void addCoins(String cat, String row, double coins) {
		row(cat, row).coins += coins;
	}

	/**
	 * What the box shows: loot of the paid corpses that count joins Corpse Loot, the rest is
	 * left out; the keys only show when they are taken off.
	 */
	public Breakdown view(Corpses corpses) {
		Breakdown v = new Breakdown();
		v.keyCoins = keyCost(corpses);
		if (corpses.keys() && corpses.all()) v.keys = keys();
		else if (corpses.keys() && paidKeys != null) {
			for (String type : corpses.paid()) {
				if (paidKeys.containsKey(type)) paidKeys.get(type).counts.forEach((k, n) -> v.keys.merge(k, n, Double::sum));
			}
		}
		for (Map.Entry<String, Map<String, Row>> c : cats.entrySet()) {
			if (!corpses.counts(c.getKey())) continue;
			String cat = c.getKey().startsWith(CORPSE) ? CORPSE : c.getKey();
			for (Map.Entry<String, Row> r : c.getValue().entrySet()) {
				Row to = v.row(cat, r.getKey());
				to.coins += r.getValue().coins;
				r.getValue().counts.forEach((u, n) -> to.counts.merge(u, n, Double::sum));
			}
		}
		return v;
	}

	private Map<String, Double> keys() {
		return keys == null ? new HashMap<>() : new HashMap<>(keys);
	}

	public double total(String cat) {
		Map<String, Row> rows = cats.get(cat);
		double t = 0;
		if (rows != null) for (Row r : rows.values()) t += r.coins;
		return t;
	}

	/** Categories that earned something, most coins first. */
	public List<String> categories() {
		List<String> out = new ArrayList<>();
		for (String c : cats.keySet()) if (total(c) > 0) out.add(c);
		out.sort(Comparator.comparingDouble(this::total).reversed());
		return out;
	}

	/** Rows of a category that earned something, most coins first. */
	public List<Map.Entry<String, Row>> rows(String cat) {
		List<Map.Entry<String, Row>> out = new ArrayList<>();
		Map<String, Row> rows = cats.get(cat);
		if (rows != null) for (Map.Entry<String, Row> e : rows.entrySet()) if (e.getValue().coins > 0) out.add(e);
		out.sort(Comparator.comparingDouble((Map.Entry<String, Row> e) -> e.getValue().coins).reversed());
		return out;
	}

	/** "Ruby: 1.200 Rough, 15 Flawed · 45,0k" or "Tungsten: 3.200, 12 Enchanted · 250,0k". */
	public static String rowText(String name, Row r) {
		List<String> units = new ArrayList<>(r.counts.keySet());
		units.sort(Comparator.comparingInt((String u) -> {
			int i = UNIT_ORDER.indexOf(u);
			return i < 0 ? UNIT_ORDER.size() : i;
		}));
		StringBuilder sb = new StringBuilder(name).append(':');
		boolean first = true;
		for (String u : units) {
			double n = r.counts.get(u);
			if (n <= 0) continue;
			sb.append(first ? " " : ", ").append(Format.count(n));
			if (!u.isEmpty()) sb.append(' ').append(u);
			first = false;
		}
		return sb.append(" · ").append(Format.coinsRed(r.coins)).toString();
	}

	// ---------- where a mining item goes ----------
	/** Category of a mining family (fam in mod-values.json). */
	public static String category(String family) {
		if (family.startsWith("GEM_")) return GEMSTONE;
		if (family.startsWith("ORE_")) return ORE;
		return switch (family) {
			case "MITHRIL", "TITANIUM", "TUNGSTEN", "UMBER" -> METAL;
			case "GLOSSY_GEMSTONE", "REFINED_MINERAL" -> FIESTA;
			default -> OTHER; // Glacite, Hard Stone, Suspicious Scrap, Fossil Essence
		};
	}

	/** Row name of a family: GEM_RUBY → Ruby, HARD_STONE → Hard Stone. */
	public static String rowName(String family) {
		return title(family.startsWith("GEM_") || family.startsWith("ORE_") ? family.substring(4) : family);
	}

	/** Kind of an item inside its row: Rough/Flawed/Fine/Flawless for gems, Enchanted or raw ("") otherwise. */
	public static String unit(String id, String family) {
		if (family.startsWith("GEM_")) return title(id.substring(0, id.indexOf('_')));
		if (family.startsWith("ORE_")) {
			boolean ench = id.startsWith("ENCHANTED_");
			if (id.endsWith("_BLOCK")) return ench ? "Enchanted Block" : "Block";
			return ench ? "Enchanted" : "";
		}
		return id.startsWith("ENCHANTED_") ? "Enchanted" : "";
	}

	static String title(String id) {
		StringBuilder sb = new StringBuilder();
		for (String w : id.toLowerCase(Locale.ROOT).split("_")) {
			if (w.isEmpty()) continue;
			if (sb.length() > 0) sb.append(' ');
			sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
		}
		return sb.toString();
	}
}
