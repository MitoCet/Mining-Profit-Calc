package com.mitocet.miningprofit;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Step by step, how to sell what is in the sacks for the most coins (/kazanc satis, Mito 2027-01-01): per material
 * what to craft, what to put into the forge, what to buy for it and where to sell. The ways come from the site
 * (mod-values.json "sell", the same routes as its Mining cards and as the mod's own values: Glacite only as
 * Amalgamation, Coal never as Enchanted Coal Block, ores only as Enchanted Block, Tungsten, Umber and Hard Stone never
 * raw or Enchanted, the NPC compared like every other way). The one that earns most from the amount held is used,
 * unless the player chose another (Mito). Gems go by {@link GemGuide}. What is too little for one more craft stays
 * and counts as nothing. Shown by SellScreen and, over an open sack, by SackHud.
 *
 * The same things as in the site's 'Seçtiklerimin toplamı' (Mito, 2027-01-01): crafted forms already held (Refined,
 * Plate, key, Amalgamation) are sold as they are, apart from the ways; then the drop groups, the blocks of the other
 * islands and what is in the forge, with the site's Bazaar tax and 'Toplama kat' boxes. Only for this screen: what a
 * session earns is counted by Tracker as before.
 *
 * Only shows; a click runs one command (recipe or Bazaar search). The idea of a list sorted by gain is from Surveyor's
 * sell plan (github.com/forenick/Surveyor, LGPL-3.0); own code.
 *
 * Held = sacks (Hypixel API, an open sack menu, then every sack message) + the inventory; crafted forms and drops also
 * in the ender chest, storage and personal vault (API, or the page that is open), as the site counts them. No Minecraft classes, so it
 * can be tested.
 */
public final class SellPlan {
	private static final Pattern MOVED = Pattern.compile("^Moved ([\\d,]+) (.+?) from your Sacks to your inventory\\.?$");
	/** "Stored: 28,183/60.5k" in a sack menu (SkyHanni SackApi data.sacks.number, LGPL-2.1, github.com/hannibal002/SkyHanni). */
	private static final Pattern STORED = Pattern.compile("^ *Stored: ([\\d.,]+[kKmM]?)/[\\d.,]+[kKmMbB]?.*$");
	/** A sack message tells the changes of the last 30 s: a count read in the menu since then already has them. */
	static final long MESSAGE_MS = 31_000;
	/** The API can be some minutes behind: counts read in a menu just before stay. */
	static final long API_LAG_MS = 5 * 60_000;

	// ---------- the site's ways ----------

	/** An ingredient bought for one craft. */
	public record Buy(String id, int count, double unit) {}

	/** per pieces of the step before (and what is bought) make out of this; forge = in the forge, not at a crafting table. */
	public record Step(String id, int per, int out, boolean forge, List<Buy> buy) {
		double cost() {
			double t = 0;
			for (Buy b : buy) t += b.count * b.unit;
			return t;
		}
	}

	/** v = net coins for one of the last step's product, or for one raw without steps. */
	public record Route(String name, double v, boolean npc, boolean ah, List<Step> steps) {
		/** What a choice is saved as. */
		String key() {
			return npc ? name + "-npc" : name;
		}
	}

	/** raw = the forms that count as raw, with their raw units (a Block of Coal is 9). */
	public record Mat(String family, Map<String, Integer> raw, List<Route> routes) {}

	/** Both metals' Plates and what is bought make one Perfect Plate; plates: family -> Plate id, buyPlate its price. */
	public record Perfect(String id, double v, List<Buy> buy, Map<String, String> plates, Map<String, Double> buyPlate) {}

	/** A crafted form, or a finished forge: what it sells for. */
	public record Sale(String id, double v, boolean ah) {}

	/** A way to sell a drop: as it is (p null), or k of it made into out of p with cost coins of other things. off = never by itself. */
	public record Way(String p, int k, int out, double v, double cost, boolean npc, boolean ah, boolean forge, boolean off) {
		/** What n pieces earn; those that make no full craft are sold as they are. */
		double coins(long n, double asIs) {
			long crafts = n / k;
			return p == null ? n * v : crafts * (v * out - cost) + (n - crafts * k) * asIs;
		}
	}

	/** keep = not in the total unless ticked on the site. */
	public record Drop(String id, boolean keep, List<Way> ways) {}

	public record Group(String id, String name, List<Drop> items) {}

	/** A block of another island: ratio raw make one ench (ench null: sold raw); block = its Cube / Block, sold apart. */
	public record Block(String id, Map<String, Integer> raw, String ench, int ratio, List<Way> ways, String block, List<Way> blockWays) {}

	/** tax = the Bazaar tax (%) taken off every v that is no NPC or Auction House sale; names: id -> name and back (Prices.key). */
	public record Ways(List<Mat> mats, Perfect perfect, double tax, Map<String, List<Sale>> held, Map<String, Sale> forge, List<Group> groups,
		List<Block> blocks, Map<String, String> names, Map<String, String> ids) {
		public static final Ways NONE = new Ways(List.of(), null, 1.25, Map.of(), Map.of(), List.of(), List.of(), Map.of(), Map.of());

		/** The same with another Bazaar tax. */
		Ways taxed(double percent) {
			double f = (100 - percent) / (100 - tax);
			if (f == 1) return this;
			List<Mat> m = new ArrayList<>();
			for (Mat x : mats) {
				m.add(new Mat(x.family, x.raw, x.routes.stream().map((r) -> new Route(r.name, r.npc || r.ah ? r.v : r.v * f, r.npc, r.ah, r.steps)).toList()));
			}
			Map<String, List<Sale>> h = new HashMap<>();
			held.forEach((k, v) -> h.put(k, v.stream().map((x) -> sale(x, f)).toList()));
			Map<String, Sale> fo = new HashMap<>();
			forge.forEach((k, v) -> fo.put(k, sale(v, f)));
			return new Ways(m, perfect == null ? null : new Perfect(perfect.id, perfect.v * f, perfect.buy, perfect.plates, perfect.buyPlate), percent, h, fo,
				groups.stream().map((g) -> new Group(g.id, g.name, g.items.stream().map((d) -> new Drop(d.id, d.keep, ways(d.ways, f))).toList())).toList(),
				blocks.stream().map((b) -> new Block(b.id, b.raw, b.ench, b.ratio, ways(b.ways, f), b.block, ways(b.blockWays, f))).toList(), names, ids);
		}

		private static Sale sale(Sale s, double f) {
			return s.ah ? s : new Sale(s.id, s.v * f, false);
		}

		private static List<Way> ways(List<Way> all, double f) {
			return all.stream().map((w) -> w.npc || w.ah ? w : new Way(w.p, w.k, w.out, w.v * f, w.cost, false, false, w.forge, w.off)).toList();
		}
	}

	/** mod-values.json "sell"; a part that can't be read leaves the plan empty, never the prices. */
	static Ways parse(JsonObject o) {
		try {
			List<Mat> mats = new ArrayList<>();
			for (JsonElement e : o.getAsJsonArray("mats")) {
				JsonObject m = e.getAsJsonObject();
				Map<String, Integer> raw = new LinkedHashMap<>();
				for (Map.Entry<String, JsonElement> r : m.getAsJsonObject("raw").entrySet()) raw.put(r.getKey(), r.getValue().getAsInt());
				List<Route> routes = new ArrayList<>();
				for (JsonElement x : m.getAsJsonArray("routes")) {
					JsonObject r = x.getAsJsonObject();
					List<Step> steps = new ArrayList<>();
					for (JsonElement y : r.getAsJsonArray("steps")) {
						JsonArray s = y.getAsJsonArray();
						steps.add(new Step(s.get(0).getAsString(), s.get(1).getAsInt(), s.get(2).getAsInt(),
							s.size() > 3 && s.get(3).isJsonPrimitive() && s.get(3).getAsBoolean(), s.size() > 4 ? buys(s.get(4).getAsJsonArray()) : List.of()));
					}
					routes.add(new Route(r.get("r").getAsString(), r.get("v").getAsDouble(), flag(r, "npc"), flag(r, "ah"), steps));
				}
				if (!routes.isEmpty()) mats.add(new Mat(m.get("fam").getAsString(), raw, routes));
			}
			Perfect perfect = null;
			if (o.has("perfect")) {
				JsonObject p = o.getAsJsonObject("perfect");
				Map<String, String> plates = new LinkedHashMap<>();
				Map<String, Double> buyPlate = new HashMap<>();
				for (Map.Entry<String, JsonElement> e : p.getAsJsonObject("plates").entrySet()) {
					JsonArray a = e.getValue().getAsJsonArray();
					plates.put(e.getKey(), a.get(0).getAsString());
					if (a.size() > 1 && a.get(1).isJsonPrimitive()) buyPlate.put(e.getKey(), a.get(1).getAsDouble());
				}
				perfect = new Perfect(p.get("id").getAsString(), p.get("v").getAsDouble(), buys(p.getAsJsonArray("buy")), plates, buyPlate);
			}
			Map<String, List<Sale>> held = new HashMap<>();
			if (o.has("held")) for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("held").entrySet()) {
				List<Sale> list = new ArrayList<>();
				for (JsonElement x : e.getValue().getAsJsonArray()) list.add(sale(x.getAsJsonObject().get("id").getAsString(), x.getAsJsonObject()));
				held.put(e.getKey(), list);
			}
			Map<String, Sale> forge = new HashMap<>();
			if (o.has("forge")) for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("forge").entrySet()) forge.put(e.getKey(), sale(e.getKey(), e.getValue().getAsJsonObject()));
			List<Group> groups = new ArrayList<>();
			if (o.has("groups")) for (JsonElement e : o.getAsJsonArray("groups")) {
				JsonObject g = e.getAsJsonObject();
				List<Drop> items = new ArrayList<>();
				for (JsonElement x : g.getAsJsonArray("items")) {
					JsonObject d = x.getAsJsonObject();
					items.add(new Drop(d.get("id").getAsString(), flag(d, "keep"), ways(d.getAsJsonArray("ways"))));
				}
				groups.add(new Group(g.get("id").getAsString(), g.get("name").getAsString(), items));
			}
			List<Block> blocks = new ArrayList<>();
			if (o.has("blocks")) for (JsonElement e : o.getAsJsonArray("blocks")) {
				JsonObject b = e.getAsJsonObject();
				Map<String, Integer> raw = new LinkedHashMap<>();
				for (Map.Entry<String, JsonElement> x : b.getAsJsonObject("raw").entrySet()) raw.put(x.getKey(), x.getValue().getAsInt());
				blocks.add(new Block(b.get("id").getAsString(), raw, b.has("ench") ? b.get("ench").getAsString() : null, b.has("ratio") ? b.get("ratio").getAsInt() : 1,
					ways(b.getAsJsonArray("ways")), b.has("block") ? b.get("block").getAsString() : null, b.has("blockWays") ? ways(b.getAsJsonArray("blockWays")) : List.of()));
			}
			Map<String, String> names = new HashMap<>(), ids = new HashMap<>();
			if (o.has("names")) for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("names").entrySet()) {
				names.put(e.getKey(), e.getValue().getAsString());
				ids.put(Prices.key(e.getValue().getAsString()), e.getKey());
			}
			return new Ways(mats, perfect, o.has("tax") ? o.get("tax").getAsDouble() : 1.25, held, forge, groups, blocks, names, ids);
		} catch (RuntimeException e) {
			return Ways.NONE;
		}
	}

	private static boolean flag(JsonObject o, String name) {
		return o.has(name) && o.get(name).getAsBoolean();
	}

	private static Sale sale(String id, JsonObject o) {
		return new Sale(id, o.get("v").getAsDouble(), flag(o, "ah"));
	}

	private static List<Way> ways(JsonArray a) {
		List<Way> out = new ArrayList<>();
		for (JsonElement e : a) {
			JsonObject w = e.getAsJsonObject();
			boolean made = w.has("p");
			out.add(new Way(made ? w.get("p").getAsString() : null, made ? w.get("k").getAsInt() : 1, made ? w.get("out").getAsInt() : 1, w.get("v").getAsDouble(),
				made ? w.get("cost").getAsDouble() : 0, flag(w, "npc"), flag(w, "ah"), flag(w, "forge"), flag(w, "off")));
		}
		return out;
	}

	private static List<Buy> buys(JsonArray a) {
		List<Buy> out = new ArrayList<>();
		for (JsonElement e : a) {
			JsonArray b = e.getAsJsonArray();
			out.add(new Buy(b.get(0).getAsString(), b.get(1).getAsInt(), b.get(2).getAsDouble()));
		}
		return out;
	}

	// ---------- what is held ----------

	private final Map<String, Long> sacks = new HashMap<>();
	private final Map<String, Long> inventory = new HashMap<>();
	/** Ender chest page, backpack or vault (ShoppingList.storageKey), or "essence" -> id -> count. */
	private final Map<String, Map<String, Long>> storage = new HashMap<>();
	/** Item -> how many are in the forge (API). */
	private Map<String, Integer> forging = Map.of();
	/** From the site: the Bazaar tax in % (null = the default one) and its 'Toplama kat' boxes that were changed. */
	private Double tax;
	private Map<String, Boolean> ticks = Map.of();
	private Ways taxedFrom, taxed;
	private List<Map.Entry<String, Integer>> stacks = List.of();
	private Prices stacksFor;
	/** When a count was last read in an open sack menu (ms). */
	private final Map<String, Long> readAt = new HashMap<>();
	/** When the API's sack counts came in (ms); 0 = not yet, only the sacks looked into are known. */
	public long loadedAt;
	/** Family (GEM_RUBY for a gem) -> the way the player chose (Route.key, GemGuide.FINE / FLAWLESS); the config's own map. */
	private Map<String, String> chosen = new HashMap<>();

	public void useChoices(Map<String, String> choices) {
		chosen = choices;
	}

	/** The way chosen for a family, or null. */
	public String choice(String family) {
		return chosen.get(family);
	}

	/** {@code way} null = the best one again. */
	public void choose(String family, String way) {
		if (way == null) chosen.remove(family);
		else chosen.put(family, way);
	}

	/** The site's tax and boxes; keys as on the site: a family, HELD_family, GEM, FORGE, a group, CD_item, BLK_block. */
	public void useSite(Double percent, Map<String, Boolean> boxes) {
		tax = percent;
		ticks = boxes == null ? Map.of() : boxes;
		taxedFrom = null;
	}

	public Double siteTax() {
		return tax;
	}

	/** What the site tells when it asks for the meter: "tax=1.125", "off=A,B", "on=C". Null = an older site, nothing told. */
	public record Site(double tax, Map<String, Boolean> ticks) {
		static Site parse(String text) {
			Double tax = null;
			Map<String, Boolean> ticks = new HashMap<>();
			for (String line : text.split("\n")) {
				int eq = line.indexOf('=');
				if (eq < 0) continue;
				String value = line.substring(eq + 1).trim();
				switch (line.substring(0, eq)) {
					case "tax" -> {
						try {
							double t = Double.parseDouble(value);
							if (t >= 0 && t <= 5) tax = t;
						} catch (NumberFormatException e) {
							return null;
						}
					}
					case "on", "off" -> {
						for (String k : value.split(",")) if (k.matches("[A-Z0-9_:;]{1,60}") && ticks.size() < 300) ticks.put(k, line.startsWith("on"));
					}
					default -> {}
				}
			}
			return tax == null ? null : new Site(tax, ticks);
		}
	}

	private boolean on(String key) {
		return ticks.getOrDefault(key, true);
	}

	private Ways ways(Prices p) {
		if (tax == null) return p.ways();
		if (taxedFrom != p.ways()) {
			taxedFrom = p.ways();
			taxed = taxedFrom.taxed(tax);
		}
		return taxed;
	}

	private Prices.GemSale gem(Prices p, String type) {
		Prices.GemSale g = p.gem(type);
		if (g == null || tax == null) return g;
		double f = (100 - tax) / (100 - p.ways().tax);
		return new Prices.GemSale(g.fineNpc() ? g.fine() : g.fine() * f, g.fineNpc(), g.flawlessNpc() ? g.flawless() : g.flawless() * f, g.flawlessNpc());
	}

	/** What the player's member object of a profile answer says about storage (ShoppingList.parseStorage), essences and the forge. */
	public record Profile(Map<String, Map<String, Long>> storage, Map<String, Integer> forging) {
		static Profile parse(JsonObject member, Map<String, Map<String, Long>> storage) {
			Map<String, Map<String, Long>> all = new HashMap<>(storage);
			Map<String, Integer> forging = new LinkedHashMap<>();
			try {
				Map<String, Long> essence = new HashMap<>();
				JsonObject e = member.has("currencies") ? member.getAsJsonObject("currencies").getAsJsonObject("essence") : null;
				if (e != null) for (String x : List.of("GOLD", "DIAMOND")) {
					if (e.has(x) && e.getAsJsonObject(x).has("current")) essence.put("ESSENCE_" + x, (long) e.getAsJsonObject(x).get("current").getAsDouble());
				}
				all.put("essence", essence);
				JsonObject f = member.has("forge") ? member.getAsJsonObject("forge").getAsJsonObject("forge_processes") : null;
				if (f != null) for (Map.Entry<String, JsonElement> group : f.entrySet()) {
					for (Map.Entry<String, JsonElement> slot : group.getValue().getAsJsonObject().entrySet()) {
						JsonObject job = slot.getValue().getAsJsonObject();
						if (job.has("id")) forging.merge(job.get("id").getAsString(), 1, Integer::sum);
					}
				}
			} catch (RuntimeException x) {
				// Extra to the sacks: without it they still count.
			}
			return new Profile(all, forging);
		}
	}

	public void setProfile(Profile p) {
		storage.clear();
		storage.putAll(p.storage);
		forging = p.forging;
	}

	/** An open storage page: its stacks by name. */
	public void setStoragePage(String key, List<Map.Entry<String, Integer>> page, Prices p) {
		Map<String, Long> now = new HashMap<>();
		for (Map.Entry<String, Integer> s : page) {
			String id = id(s.getKey(), p);
			if (id != null) now.merge(id, (long) s.getValue(), Long::sum);
		}
		// The items of a page arrive a moment after it opens.
		if (!page.isEmpty()) storage.put(key, now);
	}

	private static String id(String name, Prices p) {
		Prices.Item item = p.byName(name);
		return item != null ? item.id() : p.ways().ids.get(Prices.key(name));
	}

	public void setBase(Map<String, Long> sackCounts, long now) {
		Map<String, Long> read = new HashMap<>();
		readAt.forEach((id, at) -> {
			if (now - at < API_LAG_MS && sacks.containsKey(id)) read.put(id, sacks.get(id));
		});
		sacks.clear();
		sacks.putAll(sackCounts);
		sacks.putAll(read);
		loadedAt = now;
	}

	/** The count in an item's lore in a sack menu, -1 = none. */
	static long stored(List<String> lore) {
		for (String raw : lore) {
			Matcher m = STORED.matcher(Tracker.strip(raw));
			if (m.matches()) return GemGuide.amount(m.group(1));
		}
		return -1;
	}

	/** An item of an open sack menu; returns its id when it is one with a count above 0. */
	public String onSackItem(String name, List<String> lore, Prices p, long now) {
		long n = stored(lore);
		if (n < 0) return null;
		Prices.Item item = p.byName(name);
		if (item == null) return null;
		read(item.id(), n, now);
		return n > 0 ? item.id() : null;
	}

	/** The gems of an open Gemstones Sack (without a filter). */
	public void onGems(List<GemGuide.Held> gems, long now) {
		for (GemGuide.Held h : gems) {
			read("ROUGH_" + h.type() + "_GEM", h.rough(), now);
			read("FLAWED_" + h.type() + "_GEM", h.flawed(), now);
			read("FINE_" + h.type() + "_GEM", h.fine(), now);
		}
	}

	private void read(String id, long n, long now) {
		sacks.put(id, n);
		readAt.put(id, now);
	}

	private boolean known(String id) {
		return loadedAt > 0 || sacks.containsKey(id);
	}

	/** One sack message with its hover texts; the same hover comes on several pieces of it. */
	public void onSackMessage(List<String> hoverTexts, Prices p, long now) {
		for (String hover : new LinkedHashSet<>(hoverTexts)) {
			for (String line : hover.split("\n")) {
				Matcher m = Tracker.SACK_LINE.matcher(Tracker.strip(line));
				if (!m.matches()) continue;
				Prices.Item item = p.byName(m.group(2));
				if (item == null || !known(item.id()) || readAt.containsKey(item.id()) && now - readAt.get(item.id()) < MESSAGE_MS) continue;
				sacks.merge(item.id(), Long.parseLong(m.group(1).replace(",", "").replace(".", "").replace("+", "")), Long::sum);
			}
		}
	}

	/** "Moved 64 X from your Sacks to your inventory." has no sack message. */
	public void onChatLine(String stripped, Prices p) {
		Matcher m = MOVED.matcher(stripped.trim());
		if (!m.matches()) return;
		Prices.Item item = p.byName(m.group(2));
		if (item != null && known(item.id())) sacks.merge(item.id(), -Long.parseLong(m.group(1).replace(",", "")), Long::sum);
	}

	/** The inventory now: display name -> count per stack. */
	public void setInventory(List<Map.Entry<String, Integer>> now, Prices p) {
		if (p == stacksFor && now.equals(stacks)) return;
		stacks = now;
		stacksFor = p;
		inventory.clear();
		for (Map.Entry<String, Integer> s : now) {
			String id = id(s.getKey(), p);
			if (id != null) inventory.merge(id, (long) s.getValue(), Long::sum);
		}
	}

	private long held(String id) {
		return Math.max(0, sacks.getOrDefault(id, 0L)) + inventory.getOrDefault(id, 0L);
	}

	/** Also in the ender chest, storage and personal vault: crafted forms and drops. */
	private long everywhere(String id) {
		long n = held(id);
		for (Map<String, Long> page : storage.values()) n += page.getOrDefault(id, 0L);
		return n;
	}

	// ---------- the plan ----------

	/** What one way makes of what is held: made[i] crafts' pieces of step i, left[i] what stays of the form before it. */
	private record Run(Route route, long[] made, long[] left, long sell, double coins) {}

	/**
	 * One material: way = the way used (Route.key), mine = the player's choice, missed = there is too little for that choice.
	 * ready = what the crafted forms already held sell for (coins has it too); acts from readyFrom on are theirs.
	 * counted = the part of coins that is in the total (the site's 'Toplama kat'). items: a group's lines, else null.
	 */
	record Entry(String family, String title, double coins, List<Act> acts, List<String> left, String way, String label, String target, boolean npc, boolean mine, boolean missed,
		double ready, int readyFrom, double counted, List<Item> items) {}

	/** A line of a group (drops, blocks, forge); its act has the same place in acts. */
	record Item(String text, double coins, boolean counted) {}

	/** kind: c craft, f forge, b buy, s sell at the Bazaar, a at the Auction House, n to the NPC, g gem recipes, i information. */
	record Act(char kind, String id, String name, long n) {}

	private Run run(Mat mat, Route r) {
		long raw = 0;
		for (Map.Entry<String, Integer> e : mat.raw.entrySet()) raw += held(e.getKey()) * e.getValue();
		int n = r.steps.size();
		long[] made = new long[n], left = new long[n + 1];
		long have = raw;
		double cost = 0;
		for (int i = 0; i < n; i++) {
			Step s = r.steps.get(i);
			long times = have / s.per;
			left[i] = have % s.per;
			made[i] = times * s.out;
			cost += times * s.cost();
			// Enchanted held goes on; of the later forms only an ore's Enchanted Blocks (the others are sold as they are: ready()).
			have = made[i] + (i == 0 || mat.family.startsWith("ORE_") && !mat.family.equals("ORE_COAL") ? held(s.id) : 0);
		}
		return new Run(r, made, left, have, have * r.v - cost);
	}

	/** Raw sells best as it is, but some is already Enchanted: that part goes this way. */
	private static Route enchanted(Mat mat) {
		Route next = null;
		for (Route x : mat.routes) if (x.steps.size() == 1 && (next == null || x.v > next.v)) next = x;
		return next;
	}

	private double coins(Mat mat, Run r) {
		Route next = r.route.steps.isEmpty() ? enchanted(mat) : null;
		return r.coins + (next == null ? 0 : held(next.steps.get(0).id) * next.v);
	}

	/** The way that earns most from what is held. */
	private Run best(Mat mat) {
		Run best = null;
		for (Route r : mat.routes) {
			if (r.name.equals("perfect")) continue;
			Run x = run(mat, r);
			if (x.sell > 0 && coins(mat, x) > 0 && (best == null || coins(mat, x) > coins(mat, best))) best = x;
		}
		return best;
	}

	private static Route route(Mat mat, String key) {
		for (Route r : mat.routes) if (r.key().equals(key)) return r;
		return null;
	}

	/** One metal's Plates on the way to Perfect Plates: with the other metal's own, with bought ones, sold as Plates. */
	private record Pair(Run plates, long own, long bought, double coins) {
		long perfect() {
			return own + bought;
		}
	}

	/** force: the player chose Perfect Plates, also when Plates earn more. */
	private Pair pair(Ways w, Mat mat, long otherPlates, boolean force) {
		Perfect p = w.perfect;
		Route plate = null;
		for (Route r : mat.routes) if (r.name.equals("perfect")) plate = r;
		if (p == null || plate == null || !p.plates.containsKey(mat.family)) return null;
		String other = null;
		for (String f : p.plates.keySet()) if (!f.equals(mat.family)) other = f;
		double otherV = Double.NaN;
		for (Mat m : w.mats) if (m.family.equals(other)) for (Route r : m.routes) if (r.name.equals("perfect")) otherV = r.v;
		if (Double.isNaN(otherV)) return null;
		double buy = 0;
		for (Buy b : p.buy) buy += b.count * b.unit;
		Run x = run(mat, plate);
		// The gain over selling both Plates is split between the two metals, as on the site's cards.
		double value = plate.v + (p.v - buy - plate.v - otherV) / 2;
		Double otherBuy = p.buyPlate.get(other);
		double valueBuy = otherBuy == null ? Double.NEGATIVE_INFINITY : p.v - buy - otherBuy;
		long own = force || value > plate.v ? Math.min(x.sell, otherPlates) : 0;
		long bought = (force ? otherBuy != null : valueBuy > plate.v) ? x.sell - own : 0;
		if (own + bought == 0) return null;
		return new Pair(x, own, bought, x.coins + own * (value - plate.v) + bought * (valueBuy - plate.v));
	}

	private long plates(Mat mat) {
		for (Route r : mat.routes) if (r.name.equals("perfect")) return run(mat, r).sell;
		return 0;
	}

	/** Every material that can be sold, most coins first. */
	List<Entry> entries(Prices p) {
		List<Entry> out = entries(p, chosen);
		groups(out, p);
		sort(out);
		return out;
	}

	private static void sort(List<Entry> all) {
		all.sort(Comparator.comparingDouble(Entry::coins).reversed().thenComparing(Entry::title));
	}

	/** The crafted forms of a family that are held, each sold as it is. */
	private List<Act> ready(Ways w, String family, Prices p) {
		List<Act> out = new ArrayList<>();
		for (Sale s : w.held.getOrDefault(family, List.of())) {
			long n = everywhere(s.id);
			if (n > 0) out.add(new Act(s.ah ? 'a' : 's', s.id, name(p, s.id), n));
		}
		return out;
	}

	private double readyCoins(Ways w, String family) {
		double t = 0;
		for (Sale s : w.held.getOrDefault(family, List.of())) t += everywhere(s.id) * s.v;
		return t;
	}

	/** The way that earns most from n pieces, of those n is enough for; null = none. */
	private static Way best(List<Way> ways, long n) {
		double asIs = asIs(ways);
		Way best = null;
		for (Way x : ways) if (!x.off && n >= x.k && (best == null || x.coins(n, asIs) > best.coins(n, asIs))) best = x;
		return best;
	}

	private static double asIs(List<Way> ways) {
		double t = 0;
		for (Way x : ways) if (x.p == null) t = Math.max(t, x.v);
		return t;
	}

	/** The site's rows for drops, blocks of other islands and the forge. */
	private void groups(List<Entry> out, Prices p) {
		Ways w = ways(p);
		for (Group g : w.groups) {
			List<Item> items = new ArrayList<>();
			List<Act> acts = new ArrayList<>();
			for (Drop d : g.items) sell(items, acts, d.id, everywhere(d.id), d.ways, ticks.getOrDefault("CD_" + d.id, !d.keep), p);
			group(out, "DROP_" + g.id, g.name, items, acts, on(g.id));
		}
		List<Item> items = new ArrayList<>();
		List<Act> acts = new ArrayList<>();
		for (Block b : w.blocks) {
			long raw = 0;
			for (Map.Entry<String, Integer> e : b.raw.entrySet()) raw += held(e.getKey()) * e.getValue();
			boolean on = on("BLK_" + b.id);
			String main = b.ench == null ? b.raw.keySet().iterator().next() : b.ench;
			sell(items, acts, main, b.ench == null ? raw : held(b.ench) + raw / b.ratio, b.ways, on, p);
			if (b.block != null) sell(items, acts, b.block, held(b.block), b.blockWays, on, p);
		}
		group(out, "DROP_BLOCK", "Diğer adalar", items, acts, on("BLOCK"));
		items = new ArrayList<>();
		acts = new ArrayList<>();
		for (Map.Entry<String, Integer> e : forging.entrySet()) {
			Sale s = w.forge.get(e.getKey());
			if (s == null) continue;
			items.add(new Item(e.getValue() + " " + name(p, s.id), e.getValue() * s.v, true));
			acts.add(new Act(s.ah ? 'a' : 's', s.id, name(p, s.id), e.getValue()));
		}
		group(out, "DROP_FORGE", "Forgedekiler", items, acts, on("FORGE"));
	}

	private void sell(List<Item> items, List<Act> acts, String id, long n, List<Way> ways, boolean on, Prices p) {
		Way w = n > 0 ? best(ways, n) : null;
		if (w == null) return;
		String text = Format.count(n) + " " + name(p, id);
		Act act;
		if (w.p == null) act = new Act(w.npc ? 'n' : w.ah ? 'a' : 's', id, name(p, id), n);
		else {
			text += " → " + name(p, w.p) + (w.forge ? " forgela" : " craftla");
			act = new Act(w.forge ? 'f' : 'c', w.p, name(p, w.p), n / w.k * w.out);
		}
		items.add(new Item(text + (w.npc ? ", NPC'ye sat" : w.ah ? ", AH'de sat" : ""), w.coins(n, asIs(ways)), on));
		acts.add(act);
	}

	private static void group(List<Entry> out, String family, String title, List<Item> items, List<Act> acts, boolean on) {
		if (items.isEmpty()) return;
		List<Integer> order = new ArrayList<>();
		for (int i = 0; i < items.size(); i++) order.add(i);
		order.sort(Comparator.comparingDouble((Integer i) -> items.get(i).coins).reversed());
		List<Item> sorted = new ArrayList<>();
		List<Act> sortedActs = new ArrayList<>();
		List<String> names = new ArrayList<>();
		double coins = 0;
		for (int i : order) {
			Item x = items.get(i);
			sorted.add(x);
			sortedActs.add(acts.get(i));
			if (!x.counted) continue;
			coins += x.coins;
			int arrow = x.text.indexOf(" → ");
			names.add(arrow < 0 ? x.text.split(", (?=NPC|AH)")[0] : x.text.substring(0, arrow));
		}
		// Only things kept (unticked on the site): no row there either.
		if (names.isEmpty()) return;
		out.add(new Entry(family, title, coins, sortedActs, List.of(), "", String.join(", ", names), null, false, false, false, 0, sortedActs.size(), on ? coins : 0, sorted));
	}

	private List<Entry> entries(Prices p, Map<String, String> choices) {
		Ways w = ways(p);
		List<Entry> out = new ArrayList<>();
		Map<String, Run> runs = new HashMap<>();
		// Families that go the chosen way, or wanted to and have too little.
		java.util.Set<String> mine = new java.util.HashSet<>(), missed = new java.util.HashSet<>(), force = new java.util.HashSet<>();
		for (Mat m : w.mats) {
			Route want = route(m, choices.get(m.family));
			if (want != null && want.name.equals("perfect")) force.add(m.family);
			else if (want != null) {
				Run r = run(m, want);
				if (r.sell > 0) {
					runs.put(m.family, r);
					mine.add(m.family);
				} else missed.add(m.family);
			}
			if (!mine.contains(m.family)) runs.put(m.family, best(m));
		}
		// Perfect Plates need both metals: without the other one going the same way its Plates are not there.
		Map<String, Pair> pairs = new HashMap<>();
		if (w.perfect != null) {
			List<Mat> metals = new ArrayList<>();
			for (Mat m : w.mats) if (w.perfect.plates.containsKey(m.family)) metals.add(m);
			if (metals.size() == 2) {
				Mat a = metals.get(0), b = metals.get(1);
				boolean fa = force.contains(a.family), fb = force.contains(b.family);
				boolean canA = !mine.contains(a.family), canB = !mine.contains(b.family);
				Pair pa = canA ? better(pair(w, a, canB ? plates(b) : 0, fa), a, runs, fa) : null;
				Pair pb = canB ? better(pair(w, b, canA ? plates(a) : 0, fb), b, runs, fb) : null;
				if (pa == null && pb != null) pb = better(pair(w, b, 0, fb), b, runs, fb);
				if (pb == null && pa != null) pa = better(pair(w, a, 0, fa), a, runs, fa);
				if (pa != null) pairs.put(a.family, pa);
				if (pb != null) pairs.put(b.family, pb);
			}
		}
		for (String f : force) (pairs.containsKey(f) ? mine : missed).add(f);
		boolean ownTold = false;
		for (Mat m : w.mats) {
			Pair pair = pairs.get(m.family);
			Run r = pair != null ? pair.plates : runs.get(m.family);
			List<Act> ready = ready(w, m.family, p);
			double readyCoins = readyCoins(w, m.family);
			if (r == null && ready.isEmpty()) continue;
			List<Act> acts = new ArrayList<>();
			double coins = 0;
			if (r != null) {
				coins = pair != null ? pair.coins : coins(m, r);
				steps(acts, m, r, p);
				String id = r.route.steps.isEmpty() ? m.raw.keySet().iterator().next() : r.route.steps.get(r.route.steps.size() - 1).id;
				long sell = r.sell;
				if (pair != null) {
					perfect(acts, w.perfect, m, pair, ownTold, p);
					ownTold |= pair.own > 0;
					sell -= pair.perfect();
				}
				if (sell > 0) acts.add(new Act(r.route.npc ? 'n' : r.route.ah ? 'a' : 's', id, name(p, id), sell));
				Route next = r.route.steps.isEmpty() ? enchanted(m) : null;
				if (next != null && held(next.steps.get(0).id) > 0) {
					acts.add(new Act(next.npc ? 'n' : 's', next.steps.get(0).id, name(p, next.steps.get(0).id), held(next.steps.get(0).id)));
				}
			}
			int readyFrom = acts.size();
			acts.addAll(ready);
			List<String> names = new ArrayList<>();
			for (Act x : ready) names.add(Format.count(x.n) + " " + x.name);
			String label = (r == null ? "" : label(m, r.route, p) + (ready.isEmpty() ? "" : " · ")) + (ready.isEmpty() ? "" : "hazır: " + String.join(", ", names));
			out.add(new Entry(m.family, Breakdown.rowName(m.family), coins + readyCoins, acts, r == null ? raws(m, p) : left(m, r, p), r == null ? "" : r.route.key(), label,
				r == null ? null : target(m, r.route, p), r != null && r.route.npc, mine.contains(m.family), missed.contains(m.family),
				readyCoins, readyFrom, (on(m.family) ? coins : 0) + (on("HELD_" + m.family) ? readyCoins : 0), null));
		}
		gems(out, p, choices);
		sort(out);
		return out;
	}

	private Pair better(Pair pair, Mat m, Map<String, Run> runs, boolean force) {
		Run other = runs.get(m.family);
		return pair != null && (force || other == null || pair.coins > coins(m, other)) ? pair : null;
	}

	/** What a way makes, short: "Refined", "Perfect Plate"; null = sold as it is. */
	private static String target(Mat m, Route r, Prices p) {
		if (r.steps.isEmpty()) return null;
		String last = r.steps.get(r.steps.size() - 1).id;
		return switch (r.name) {
			case "ench" -> "Enchanted";
			case "refined" -> last.startsWith("REFINED_") ? "Refined" : last.equals("GLACITE_AMALGAMATION") ? "Amalgamation" : name(p, last);
			case "plate" -> "Plate";
			case "perfect" -> "Perfect Plate";
			case "eblock" -> "Enchanted Block";
			default -> name(p, last);
		};
	}

	/** The way's name in the list of ways. */
	private static String label(Mat m, Route r, Prices p) {
		String t = target(m, r, p);
		return (t == null ? "Olduğu gibi" : t + " yap,") + (r.npc ? " NPC'ye" : "") + " sat";
	}

	private void steps(List<Act> acts, Mat m, Run r, Prices p) {
		if (!r.route.steps.isEmpty() && r.made[0] > 0) {
			String raw = m.raw.keySet().iterator().next();
			for (Map.Entry<String, Integer> e : m.raw.entrySet()) {
				if (e.getValue() > 1 && held(e.getKey()) > 0) acts.add(new Act('c', raw, name(p, raw) + " (" + Format.count(held(e.getKey())) + " " + name(p, e.getKey()) + ")", held(e.getKey()) * e.getValue()));
			}
		}
		for (int i = 0; i < r.made.length; i++) {
			if (r.made[i] == 0) continue;
			Step s = r.route.steps.get(i);
			buy(acts, s.buy, r.made[i] / s.out, p);
			acts.add(new Act(s.forge ? 'f' : 'c', s.id, name(p, s.id), r.made[i]));
		}
	}

	private void buy(List<Act> acts, List<Buy> buys, long times, Prices p) {
		for (Buy b : buys) {
			// Crafted forms held are already in the 'hazır' part, to be sold.
			boolean ready = p.ways().held.values().stream().anyMatch((l) -> l.stream().anyMatch((x) -> x.id.equals(b.id)));
			long need = b.count * times - (ready ? 0 : inventory.getOrDefault(b.id, 0L));
			if (need > 0) acts.add(new Act('b', b.id, name(p, b.id), need));
		}
	}

	/** The pair made of both metals' own Plates is written under the first of them only. */
	private void perfect(List<Act> acts, Perfect f, Mat m, Pair pair, boolean ownTold, Prices p) {
		String other = null;
		for (String x : f.plates.keySet()) if (!x.equals(m.family)) other = x;
		String otherName = Breakdown.rowName(other);
		long here = ownTold ? pair.bought : pair.perfect();
		if (ownTold) acts.add(new Act('i', null, Format.count(pair.own) + " " + name(p, f.plates.get(m.family)) + " " + otherName + "'daki Perfect Plate'e gider", 0));
		if (here == 0) return;
		if (pair.bought > 0) buy(acts, List.of(new Buy(f.plates.get(other), 1, 0)), pair.bought, p);
		buy(acts, f.buy, here, p);
		acts.add(new Act('f', f.id, name(p, f.id) + (pair.own > 0 && !ownTold ? " (" + otherName + " Plate ile)" : ""), here));
		acts.add(new Act('s', f.id, name(p, f.id), here));
	}

	/** Raw and Enchanted that are not enough for any way. */
	private List<String> raws(Mat m, Prices p) {
		java.util.Set<String> ids = new LinkedHashSet<>(m.raw.keySet());
		for (Route r : m.routes) if (!r.steps.isEmpty()) ids.add(r.steps.get(0).id);
		List<String> out = new ArrayList<>();
		for (String id : ids) if (held(id) > 0) out.add(Format.count(held(id)) + " " + name(p, id));
		return out;
	}

	/** What is too little for one more craft. */
	private List<String> left(Mat m, Run r, Prices p) {
		List<String> out = new ArrayList<>();
		String from = m.raw.keySet().iterator().next();
		for (int i = 0; i < r.route.steps.size(); i++) {
			if (r.left[i] > 0) out.add(Format.count(r.left[i]) + " " + name(p, from));
			from = r.route.steps.get(i).id;
		}
		return out;
	}

	private void gems(List<Entry> out, Prices p, Map<String, String> choices) {
		List<GemGuide.Held> gems = new ArrayList<>();
		for (String type : p.gemTypes()) {
			gems.add(new GemGuide.Held(type, Breakdown.title(type), held("ROUGH_" + type + "_GEM"), held("FLAWED_" + type + "_GEM"), held("FINE_" + type + "_GEM")));
		}
		for (GemGuide.Plan g : GemGuide.plans(gems, (type) -> gem(p, type), (type) -> choices.get("GEM_" + type))) {
			if (g.total() <= 0) continue;
			String gem = g.held().name() + " Gemstone";
			Prices.GemSale sale = p.gem(g.held().type());
			List<Act> acts = new ArrayList<>();
			if (g.madeFlawed() > 0) acts.add(new Act('g', g.held().name(), "Flawed " + gem, g.madeFlawed()));
			if (g.madeFine() > 0) acts.add(new Act('g', g.held().name(), "Fine " + gem, g.madeFine()));
			if (g.madeFlawless() > 0) acts.add(new Act('g', g.held().name(), "Flawless " + gem, g.madeFlawless()));
			if (g.sellFlawless() > 0) acts.add(new Act(sale.flawlessNpc() ? 'n' : 's', null, "Flawless " + gem, g.sellFlawless()));
			if (g.sellFine() > 0) acts.add(new Act(sale.fineNpc() ? 'n' : 's', null, "Fine " + gem, g.sellFine()));
			List<String> left = new ArrayList<>();
			if (g.leftRough() > 0) left.add(Format.count(g.leftRough()) + " Rough");
			if (g.leftFlawed() > 0) left.add(Format.count(g.leftFlawed()) + " Flawed");
			out.add(new Entry("GEM_" + g.held().type(), g.held().name(), g.total(), acts, left,
				g.flawless() ? GemGuide.FLAWLESS : GemGuide.FINE, g.flawless() ? FLAWLESS_LABEL : FINE_LABEL, g.flawless() ? "Flawless" : "Fine", g.npc(), g.mine(),
				!g.mine() && choices.get("GEM_" + g.held().type()) != null, 0, acts.size(), on("GEM") ? g.total() : 0, null));
		}
	}

	private static String name(Prices p, String id) {
		Prices.Item i = p.byId(id);
		return i != null && i.name() != null ? i.name() : p.ways().names.getOrDefault(id, Breakdown.title(id));
	}

	// ---------- what is shown ----------
	private static final String FLAWLESS_LABEL = "Flawless'a craftla, sat";
	private static final String FINE_LABEL = "Fine'a craftla, sat";

	/** A way to choose; coins NaN = too little for it. */
	record Option(String way, String label, double coins) {}

	/** Every way of a family with what all of it earns that way, most first. */
	List<Option> options(String family, Prices p) {
		Map<String, String> ways = new LinkedHashMap<>();
		if (family.startsWith("GEM_")) {
			ways.put(GemGuide.FLAWLESS, FLAWLESS_LABEL);
			ways.put(GemGuide.FINE, FINE_LABEL);
		} else {
			for (Mat m : p.ways().mats) if (m.family.equals(family)) for (Route r : m.routes) ways.put(r.key(), label(m, r, p));
		}
		List<Option> out = new ArrayList<>();
		ways.forEach((way, label) -> {
			Entry e = with(family, way, p);
			out.add(new Option(way, label, e == null || e.missed ? Double.NaN : e.coins - e.ready));
		});
		out.sort(Comparator.comparingDouble((Option o) -> Double.isNaN(o.coins) ? Double.NEGATIVE_INFINITY : o.coins).reversed());
		return out;
	}

	/** The family's entry if this way was chosen (null = the best). */
	private Entry with(String family, String way, Prices p) {
		Map<String, String> c = new HashMap<>(chosen);
		if (way == null) c.remove(family);
		else c.put(family, way);
		return find(entries(p, c), family);
	}

	static Entry find(List<Entry> all, String family) {
		for (Entry e : all) if (e.family.equals(family)) return e;
		return null;
	}

	/** The forms of a family held: "1.400 Enchanted Tungsten, 30 Tungsten". */
	private String heldText(String family, Prices p) {
		List<String> ids = new ArrayList<>();
		if (family.startsWith("GEM_")) {
			for (String tier : List.of("FINE", "FLAWED", "ROUGH")) ids.add(tier + "_" + family.substring(4) + "_GEM");
		} else {
			for (Mat m : p.ways().mats) if (m.family.equals(family)) ids.addAll(forms(m));
			java.util.Collections.reverse(ids);
		}
		List<String> out = new ArrayList<>();
		for (String id : ids) if (shownCount(family, id, p) > 0) out.add(Format.count(shownCount(family, id, p)) + " " + (family.startsWith("GEM_") ? Breakdown.title(id.substring(0, id.indexOf('_'))) : name(p, id)));
		return String.join(", ", out);
	}

	/** Crafted forms wherever they are, the others in the sacks and the inventory. */
	private long shownCount(String family, String id, Prices p) {
		for (Sale s : p.ways().held.getOrDefault(family, List.of())) if (s.id.equals(id)) return everywhere(id);
		return held(id);
	}

	/** Every form of a material, raw first. */
	private static java.util.Set<String> forms(Mat m) {
		java.util.Set<String> out = new LinkedHashSet<>(m.raw.keySet());
		for (Route r : m.routes) for (Step s : r.steps) out.add(s.id);
		return out;
	}

	/** A click on a way / on a step in the details (History.Line.click). */
	static final String WAY = "way:", STEP = "step:";

	/** The right side of the sell screen for one material. */
	List<History.Line> details(Entry e, Prices p) {
		List<History.Line> out = new ArrayList<>();
		out.add(new History.Line(e.title, Format.coins(e.coins), History.HEAD, Format.loss(e.coins) ? History.BAD : History.GOOD));
		if (e.items != null) return groupDetails(out, e);
		out.add(History.Line.of("Sende: " + heldText(e.family, p), History.MUTED));
		out.add(History.Line.of("", History.TEXT));
		out.add(History.Line.of("Yöntem (tıkla, seç)", History.HEAD));
		String mine = chosen.get(e.family);
		Entry best = with(e.family, null, p);
		List<Option> options = options(e.family, p);
		// A choice the site has no way for any more counts as none.
		boolean auto = options.stream().noneMatch((o) -> o.way.equals(mine));
		out.add(option("Otomatik (en kârlı)", best == null ? Double.NaN : best.coins - best.ready, auto, ""));
		for (Option o : options) out.add(option(o.label + (best != null && !Double.isNaN(o.coins) && o.way.equals(best.way) ? " §6★ en kârlı" : ""), o.coins, o.way.equals(mine), o.way));
		if (e.missed) out.add(History.Line.of("Seçtiğin yönteme yetmiyor, en kârlısı yazıyor.", History.WARN));
		out.add(History.Line.of("", History.TEXT));
		if (e.readyFrom > 0) {
			out.add(History.Line.of("Yapılacaklar (tıkla: tarif ya da Bazaar)", History.HEAD));
			int n = 0;
			for (int i = 0; i < e.readyFrom; i++) {
				if (e.acts.get(i).kind == 'i') out.add(History.Line.of(e.acts.get(i).name, History.MUTED));
				else out.add(step(e, i, ++n + ". "));
			}
		}
		if (e.readyFrom < e.acts.size()) {
			if (e.readyFrom > 0) out.add(History.Line.of("", History.TEXT));
			out.add(new History.Line("Elindeki hazır (olduğu gibi sat)", Format.coins(e.ready), History.HEAD, History.GOOD));
			for (int i = e.readyFrom; i < e.acts.size(); i++) out.add(step(e, i, ""));
		}
		if (!e.left.isEmpty()) out.add(History.Line.of("Sende kalır: " + String.join(", ", e.left), History.MUTED));
		return out;
	}

	private static History.Line step(Entry e, int i, String number) {
		Act a = e.acts.get(i);
		return new History.Line(number + verb(a.kind) + a.name, Format.count(a.n), History.WARN, History.WARN, command(a) == null ? null : STEP + i);
	}

	private static List<History.Line> groupDetails(List<History.Line> out, Entry e) {
		boolean forge = e.family.equals("DROP_FORGE");
		out.add(History.Line.of(forge ? "Bitince satılınca ne eder" : "En kârlı yolla; ek malzeme satın alınır", History.MUTED));
		out.add(History.Line.of("", History.TEXT));
		out.add(History.Line.of("İtemler (tıkla: tarif ya da satış yeri)", History.HEAD));
		for (int i = 0; i < e.items.size(); i++) {
			Item x = e.items.get(i);
			out.add(new History.Line(x.text + (x.counted ? "" : " (toplamda yok)"), Format.coins(x.coins), x.counted ? History.TEXT : History.MUTED,
				!x.counted ? History.MUTED : Format.loss(x.coins) ? History.BAD : History.GOOD, command(e.acts.get(i)) == null ? null : STEP + i));
		}
		return out;
	}

	private static History.Line option(String label, double coins, boolean on, String way) {
		boolean none = Double.isNaN(coins);
		return new History.Line((on ? "● " : "○ ") + label, none ? "yetmiyor" : Format.coins(coins), on ? History.TEXT : none ? History.MUTED : History.TEXT,
			none ? History.MUTED : Format.loss(coins) ? History.BAD : History.GOOD, WAY + way);
	}

	private static String verb(char kind) {
		return switch (kind) {
			case 'c', 'g' -> "Craftla: ";
			case 'f' -> "Forge: ";
			case 'b' -> "Satın al: ";
			case 's' -> "Bazaar'a sat: ";
			case 'n' -> "NPC'ye sat: ";
			case 'a' -> "AH'de sat: ";
			default -> "";
		};
	}

	/** The one command a click on a step runs, null = none. */
	static String command(Act a) {
		return switch (a.kind) {
			// Pets (with ';') have no recipe under that id.
			case 'c', 'f' -> a.id.indexOf(';') >= 0 ? null : "viewrecipe " + a.id;
			case 'a' -> "ahs " + a.name;
			case 'g' -> "recipe " + a.id.toLowerCase(java.util.Locale.ROOT);
			case 'b', 's' -> "bz " + a.name;
			default -> null;
		};
	}

	/** One material in the box over an open sack: its name, what to make of it and where to sell, then how. */
	public record Guide(String family, String title, String head, double coins, String detail) {}

	/** The materials with one of these items (what the open sack holds), most coins first. Gems have their own guide. */
	public List<Guide> guide(java.util.Set<String> ids, Prices p) {
		java.util.Set<String> families = new java.util.HashSet<>();
		for (Mat m : p.ways().mats) for (String id : forms(m)) if (ids.contains(id)) families.add(m.family);
		List<Guide> out = new ArrayList<>();
		for (Entry e : entries(p)) {
			if (!families.contains(e.family)) continue;
			String head = e.way.isEmpty() ? "→ Hazır olanı sat · Bazaar" : "→ " + (e.target == null ? "Olduğu gibi" : e.target) + " · " + (e.npc ? "§eNPC§f" : "Bazaar")
				+ (e.mine ? " §e(senin seçimin)" : e.missed ? " §e(seçtiğine yetmiyor)" : "");
			out.add(new Guide(e.family, e.title, head, e.coins, detail(e)));
		}
		return out;
	}

	private static String detail(Entry e) {
		List<String> parts = new ArrayList<>();
		for (String kinds : List.of("b", "cg", "f", "sna", "i")) {
			List<String> names = new ArrayList<>();
			for (Act a : e.acts) if (kinds.indexOf(a.kind) >= 0) names.add(a.kind == 'i' ? a.name : Format.count(a.n) + " " + brief(a.name, e.title));
			if (names.isEmpty()) continue;
			String word = switch (kinds) {
				case "b" -> "Al: ";
				case "cg" -> "Craftla: ";
				case "f" -> "Forge: ";
				case "sna" -> "Sat: ";
				default -> "";
			};
			parts.add(word + String.join(", ", names));
		}
		List<String> left = new ArrayList<>();
		for (String l : e.left) left.add(brief(l, e.title));
		if (!left.isEmpty()) parts.add("Kalan: " + String.join(", ", left));
		return String.join(" · ", parts);
	}

	/** "Refined Tungsten" under Tungsten is "Refined"; a name that is only the material stays. */
	private static String brief(String name, String title) {
		if (name.endsWith(" " + title)) {
			String rest = name.substring(0, name.length() - title.length() - 1);
			return rest.matches("[\\d.,]+") ? name : rest;
		}
		return name.startsWith(title + " ") && !name.contains("(") ? name.substring(title.length() + 1) : name;
	}
}
