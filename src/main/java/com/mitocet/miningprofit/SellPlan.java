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
 * Only shows; a click runs one command (recipe or Bazaar search). The idea of a list sorted by gain is from Surveyor's
 * sell plan (github.com/forenick/Surveyor, LGPL-3.0); own code.
 *
 * Held = sacks (Hypixel API, an open sack menu, then every sack message) + the inventory. No Minecraft classes, so it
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
	public record Route(String name, double v, boolean npc, List<Step> steps) {
		/** What a choice is saved as. */
		String key() {
			return npc ? name + "-npc" : name;
		}
	}

	/** raw = the forms that count as raw, with their raw units (a Block of Coal is 9). */
	public record Mat(String family, Map<String, Integer> raw, List<Route> routes) {}

	/** Both metals' Plates and what is bought make one Perfect Plate; plates: family -> Plate id, buyPlate its price. */
	public record Perfect(String id, double v, List<Buy> buy, Map<String, String> plates, Map<String, Double> buyPlate) {}

	public record Ways(List<Mat> mats, Perfect perfect) {
		public static final Ways NONE = new Ways(List.of(), null);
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
					routes.add(new Route(r.get("r").getAsString(), r.get("v").getAsDouble(), r.has("npc") && r.get("npc").getAsBoolean(), steps));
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
			return new Ways(mats, perfect);
		} catch (RuntimeException e) {
			return Ways.NONE;
		}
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
			Prices.Item item = p.byName(s.getKey());
			if (item != null) inventory.merge(item.id(), (long) s.getValue(), Long::sum);
		}
	}

	private long held(String id) {
		// Keys are for corpses: the ones already there are not for sale.
		if (id.endsWith("_KEY")) return 0;
		return Math.max(0, sacks.getOrDefault(id, 0L)) + inventory.getOrDefault(id, 0L);
	}

	// ---------- the plan ----------

	/** What one way makes of what is held: made[i] crafts' pieces of step i, left[i] what stays of the form before it. */
	private record Run(Route route, long[] made, long[] left, long sell, double coins) {}

	/** One material: way = the way used (Route.key), mine = the player's choice, missed = there is too little for that choice. */
	record Entry(String family, String title, double coins, List<Act> acts, List<String> left, String way, String label, String target, boolean npc, boolean mine, boolean missed) {}

	/** kind: c craft, f forge, b buy, s sell at the Bazaar, n sell to the NPC, g gem recipes, i information. */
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
			have = made[i] + held(s.id);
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
		return entries(p, chosen);
	}

	private List<Entry> entries(Prices p, Map<String, String> choices) {
		Ways w = p.ways();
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
			if (r == null) continue;
			List<Act> acts = new ArrayList<>();
			steps(acts, m, r, p);
			String id = r.route.steps.isEmpty() ? m.raw.keySet().iterator().next() : r.route.steps.get(r.route.steps.size() - 1).id;
			long sell = r.sell;
			if (pair != null) {
				perfect(acts, w.perfect, m, pair, ownTold, p);
				ownTold |= pair.own > 0;
				sell -= pair.perfect();
			}
			if (sell > 0) acts.add(new Act(r.route.npc ? 'n' : 's', id, name(p, id), sell));
			Route next = r.route.steps.isEmpty() ? enchanted(m) : null;
			if (next != null && held(next.steps.get(0).id) > 0) {
				acts.add(new Act(next.npc ? 'n' : 's', next.steps.get(0).id, name(p, next.steps.get(0).id), held(next.steps.get(0).id)));
			}
			out.add(new Entry(m.family, Breakdown.rowName(m.family), pair != null ? pair.coins : coins(m, r), acts, left(m, r, p),
				r.route.key(), label(m, r.route, p), target(m, r.route, p), r.route.npc, mine.contains(m.family), missed.contains(m.family)));
		}
		gems(out, p, choices);
		out.sort(Comparator.comparingDouble(Entry::coins).reversed().thenComparing(Entry::title));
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
			long need = b.count * times - inventory.getOrDefault(b.id, 0L);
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
		for (GemGuide.Plan g : GemGuide.plans(gems, p::gem, (type) -> choices.get("GEM_" + type))) {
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
				!g.mine() && choices.get("GEM_" + g.held().type()) != null));
		}
	}

	private static String name(Prices p, String id) {
		Prices.Item i = p.byId(id);
		return i != null && i.name() != null ? i.name() : Breakdown.title(id);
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
			out.add(new Option(way, label, e == null || e.missed ? Double.NaN : e.coins));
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
		for (String id : ids) if (held(id) > 0) out.add(Format.count(held(id)) + " " + (family.startsWith("GEM_") ? Breakdown.title(id.substring(0, id.indexOf('_'))) : name(p, id)));
		return String.join(", ", out);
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
		out.add(History.Line.of("Sende: " + heldText(e.family, p), History.MUTED));
		out.add(History.Line.of("", History.TEXT));
		out.add(History.Line.of("Yöntem (tıkla, seç)", History.HEAD));
		String mine = chosen.get(e.family);
		Entry best = with(e.family, null, p);
		List<Option> options = options(e.family, p);
		// A choice the site has no way for any more counts as none.
		boolean auto = options.stream().noneMatch((o) -> o.way.equals(mine));
		out.add(option("Otomatik (en kârlı)", best == null ? Double.NaN : best.coins, auto, ""));
		for (Option o : options) out.add(option(o.label + (best != null && o.way.equals(best.way) ? " §6★ en kârlı" : ""), o.coins, o.way.equals(mine), o.way));
		if (e.missed) out.add(History.Line.of("Seçtiğin yönteme yetmiyor, en kârlısı yazıyor.", History.WARN));
		out.add(History.Line.of("", History.TEXT));
		out.add(History.Line.of("Yapılacaklar (tıkla: tarif ya da Bazaar)", History.HEAD));
		int n = 0;
		for (int i = 0; i < e.acts.size(); i++) {
			Act a = e.acts.get(i);
			if (a.kind == 'i') out.add(History.Line.of(a.name, History.MUTED));
			else out.add(new History.Line(++n + ". " + verb(a.kind) + a.name, Format.count(a.n), History.WARN, History.WARN, command(a) == null ? null : STEP + i));
		}
		if (!e.left.isEmpty()) out.add(History.Line.of("Sende kalır: " + String.join(", ", e.left), History.MUTED));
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
			default -> "";
		};
	}

	/** The one command a click on a step runs, null = none. */
	static String command(Act a) {
		return switch (a.kind) {
			case 'c', 'f' -> "viewrecipe " + a.id;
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
			String head = "→ " + (e.target == null ? "Olduğu gibi" : e.target) + " · " + (e.npc ? "§eNPC§f" : "Bazaar")
				+ (e.mine ? " §e(senin seçimin)" : e.missed ? " §e(seçtiğine yetmiyor)" : "");
			out.add(new Guide(e.family, e.title, head, e.coins, detail(e)));
		}
		return out;
	}

	private static String detail(Entry e) {
		List<String> parts = new ArrayList<>();
		for (String kinds : List.of("b", "cg", "f", "sn", "i")) {
			List<String> names = new ArrayList<>();
			for (Act a : e.acts) if (kinds.indexOf(a.kind) >= 0) names.add(a.kind == 'i' ? a.name : Format.count(a.n) + " " + brief(a.name, e.title));
			if (names.isEmpty()) continue;
			String word = switch (kinds) {
				case "b" -> "Al: ";
				case "cg" -> "Craftla: ";
				case "f" -> "Forge: ";
				case "sn" -> "Sat: ";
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
