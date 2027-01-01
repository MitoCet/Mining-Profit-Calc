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
 * raw or Enchanted, the NPC compared like every other way); the best one is picked for the amount held, as on the
 * cards. Gems go by {@link GemGuide}. What is too little for one more craft stays and counts as nothing.
 *
 * Only shows; a click runs one command (recipe or Bazaar search). The idea of a list sorted by gain with one material
 * open at a time is from Surveyor's sell plan (github.com/forenick/Surveyor, LGPL-3.0); own code.
 *
 * Held = sacks (Hypixel API, then every sack message) + the inventory. No Minecraft classes, so it can be tested.
 */
public final class SellPlan {
	private static final Pattern MOVED = Pattern.compile("^Moved ([\\d,]+) (.+?) from your Sacks to your inventory\\.?$");
	/** Rows of the list on one page: the box has to fit beside a menu. */
	static final int PAGE = 10;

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
	public record Route(String name, double v, boolean npc, List<Step> steps) {}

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
	/** The API's sack counts are in. */
	public boolean loaded;
	/** Family that is open; null = the first one of the list. "" = none. */
	private String open;
	private int page;

	public void setBase(Map<String, Long> sackCounts) {
		sacks.clear();
		sacks.putAll(sackCounts);
		loaded = true;
	}

	/** One sack message with its hover texts; the same hover comes on several pieces of it. */
	public void onSackMessage(List<String> hoverTexts, Prices p) {
		if (!loaded) return;
		for (String hover : new LinkedHashSet<>(hoverTexts)) {
			for (String line : hover.split("\n")) {
				Matcher m = Tracker.SACK_LINE.matcher(Tracker.strip(line));
				if (!m.matches()) continue;
				Prices.Item item = p.byName(m.group(2));
				if (item != null) sacks.merge(item.id(), Long.parseLong(m.group(1).replace(",", "").replace(".", "").replace("+", "")), Long::sum);
			}
		}
	}

	/** "Moved 64 X from your Sacks to your inventory." has no sack message. */
	public void onChatLine(String stripped, Prices p) {
		if (!loaded) return;
		Matcher m = MOVED.matcher(stripped.trim());
		if (!m.matches()) return;
		Prices.Item item = p.byName(m.group(2));
		if (item != null) sacks.merge(item.id(), -Long.parseLong(m.group(1).replace(",", "")), Long::sum);
	}

	/** The inventory now: display name -> count per stack. */
	public void setInventory(List<Map.Entry<String, Integer>> stacks, Prices p) {
		inventory.clear();
		for (Map.Entry<String, Integer> s : stacks) {
			Prices.Item item = p.byName(s.getKey());
			// Keys are for corpses: one in the inventory is not there to be sold.
			if (item != null && !item.id().endsWith("_KEY")) inventory.merge(item.id(), (long) s.getValue(), Long::sum);
		}
	}

	private long held(String id) {
		return Math.max(0, sacks.getOrDefault(id, 0L)) + inventory.getOrDefault(id, 0L);
	}

	// ---------- the plan ----------

	/** What one way makes of what is held: made[i] crafts' pieces of step i, left[i] what stays of the form before it. */
	private record Run(Route route, long[] made, long[] left, long sell, double coins) {}

	/** One line of a material; row = what a click does, null = nothing. */
	record Entry(String family, String title, double coins, List<Act> acts, List<String> left) {}

	/** kind: c craft, f forge, b buy, s sell at the Bazaar, n sell to the NPC, g gem recipes, i information. */
	record Act(char kind, String id, String name, long n) {}

	/** all = also the forged and crafted pieces already held between the steps (else raw and Enchanted only). */
	private Run run(Mat mat, Route r, boolean all) {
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
			have = made[i] + (all || i == 0 ? held(s.id) : 0);
		}
		return new Run(r, made, left, have, have * r.v - cost);
	}

	/** The way that earns most from the raw and Enchanted held; when those make nothing, from everything held. */
	private Run best(Mat mat, boolean all) {
		Run best = null;
		for (Route r : mat.routes) {
			if (r.name.equals("perfect")) continue;
			Run x = run(mat, r, all);
			// Raw as it is: what is already Enchanted would be left out, so it is compared by its share (as on the site).
			double coins = r.steps.isEmpty() && mat.routes.size() > 1 ? x.coins + enchOf(mat) * r.v : x.coins;
			if (x.sell > 0 && coins > 0 && (best == null || coins > best.coins)) best = new Run(r, x.made, x.left, x.sell, coins);
		}
		return best;
	}

	/** Raw units of the Enchanted held. */
	private long enchOf(Mat mat) {
		for (Route r : mat.routes) if (!r.steps.isEmpty()) return held(r.steps.get(0).id) * r.steps.get(0).per / r.steps.get(0).out;
		return 0;
	}

	private Run choose(Mat mat) {
		Run b = best(mat, false);
		if (b == null) return best(mat, true);
		return b.route.steps.isEmpty() ? b : run(mat, b.route, true);
	}

	/** One metal's Plates on the way to Perfect Plates: with the other metal's own, with bought ones, sold as Plates. */
	private record Pair(Run plates, long own, long bought, double coins) {
		long perfect() {
			return own + bought;
		}
	}

	private Pair pair(Ways w, Mat mat, long otherPlates) {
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
		Run x = run(mat, plate, true);
		// The gain over selling both Plates is split between the two metals, as on the site's cards.
		double value = plate.v + (p.v - buy - plate.v - otherV) / 2;
		Double otherBuy = p.buyPlate.get(other);
		double valueBuy = otherBuy == null ? Double.NEGATIVE_INFINITY : p.v - buy - otherBuy;
		long own = value > plate.v ? Math.min(x.sell, otherPlates) : 0;
		long bought = valueBuy > plate.v ? x.sell - own : 0;
		if (own + bought == 0) return null;
		return new Pair(x, own, bought, x.coins + own * (value - plate.v) + bought * (valueBuy - plate.v));
	}

	private long plates(Mat mat) {
		for (Route r : mat.routes) if (r.name.equals("perfect")) return run(mat, r, true).sell;
		return 0;
	}

	/** Every material that can be sold, most coins first. */
	List<Entry> entries(Prices p) {
		Ways w = p.ways();
		List<Entry> out = new ArrayList<>();
		Map<String, Run> chosen = new LinkedHashMap<>();
		for (Mat m : w.mats) chosen.put(m.family, choose(m));
		// Perfect Plates need both metals: without the other one going the same way its Plates are not there.
		Map<String, Pair> pairs = new LinkedHashMap<>();
		if (w.perfect != null) {
			List<Mat> metals = new ArrayList<>();
			for (Mat m : w.mats) if (w.perfect.plates.containsKey(m.family)) metals.add(m);
			if (metals.size() == 2) {
				Mat a = metals.get(0), b = metals.get(1);
				Pair pa = better(pair(w, a, plates(b)), chosen.get(a.family)), pb = better(pair(w, b, plates(a)), chosen.get(b.family));
				if (pa == null && pb != null) pb = better(pair(w, b, 0), chosen.get(b.family));
				if (pb == null && pa != null) pa = better(pair(w, a, 0), chosen.get(a.family));
				if (pa != null) pairs.put(a.family, pa);
				if (pb != null) pairs.put(b.family, pb);
			}
		}
		boolean ownTold = false;
		for (Mat m : w.mats) {
			Pair pair = pairs.get(m.family);
			Run r = pair != null ? pair.plates : chosen.get(m.family);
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
			double coins = pair != null ? pair.coins : r.route.steps.isEmpty() ? r.sell * r.route.v : r.coins;
			// Raw sells best as it is, but some is already Enchanted: that part goes the next best way.
			if (r.route.steps.isEmpty() && m.routes.size() > 1) {
				Route next = null;
				for (Route x : m.routes) if (x.steps.size() == 1 && (next == null || x.v > next.v)) next = x;
				long ench = next == null ? 0 : held(next.steps.get(0).id);
				if (ench > 0) {
					acts.add(new Act(next.npc ? 'n' : 's', next.steps.get(0).id, name(p, next.steps.get(0).id), ench));
					coins += ench * next.v;
				}
			}
			out.add(new Entry(m.family, Breakdown.rowName(m.family), coins, acts, left(m, r, p)));
		}
		gems(out, p);
		out.sort(Comparator.comparingDouble(Entry::coins).reversed().thenComparing(Entry::title));
		return out;
	}

	private static Pair better(Pair pair, Run other) {
		return pair != null && (other == null || pair.coins > other.coins) ? pair : null;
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

	private void gems(List<Entry> out, Prices p) {
		List<GemGuide.Held> gems = new ArrayList<>();
		for (String type : p.gemTypes()) {
			gems.add(new GemGuide.Held(type, Breakdown.title(type), held("ROUGH_" + type + "_GEM"), held("FLAWED_" + type + "_GEM"), held("FINE_" + type + "_GEM")));
		}
		for (GemGuide.Plan g : GemGuide.plans(gems, p::gem)) {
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
			out.add(new Entry("GEM_" + g.held().type(), g.held().name(), g.total(), acts, left));
		}
	}

	private static String name(Prices p, String id) {
		Prices.Item i = p.byId(id);
		return i != null && i.name() != null ? i.name() : Breakdown.title(id);
	}

	// ---------- what the box shows ----------

	/** Click on a material: opens it, or closes the open one. Click on "… daha": the next page. */
	public void toggle(String family, Prices p) {
		if (family.isEmpty()) {
			page++;
			open = null;
			return;
		}
		List<Entry> all = entries(p);
		String now = open != null ? open : first(all);
		open = family.equals(now) ? "" : family;
	}

	/** The first material of the page is open by itself, so the next one opens when it is sold. */
	private String first(List<Entry> all) {
		int from = from(all);
		return from < all.size() ? all.get(from).family : "";
	}

	private int from(List<Entry> all) {
		if (page * PAGE >= all.size()) page = 0;
		return page * PAGE;
	}

	/** Lines for the box on the left (ListHud), the same kind as the forge plan's. */
	public List<ShoppingList.Line> lines(Prices p, boolean hasKey) {
		List<ShoppingList.Line> out = new ArrayList<>();
		out.add(new ShoppingList.Line("Sack satış planı", "[x]", ShoppingList.HEAD, null));
		if (!loaded) {
			out.add(new ShoppingList.Line(hasKey ? "Sack sayıları API'den alınıyor…" : "API anahtarı yok: /kazanc api", "", hasKey ? ShoppingList.MUTED : ShoppingList.BAD, null));
			return out;
		}
		if (p.ways().mats.isEmpty()) {
			out.add(new ShoppingList.Line("Satış yolları siteden gelmedi: /kazanc fiyat", "", ShoppingList.BAD, null));
			return out;
		}
		List<Entry> all = entries(p);
		if (all.isEmpty()) {
			out.add(new ShoppingList.Line("Satılacak bir şey yok", "", ShoppingList.GOOD, null));
			return out;
		}
		double total = 0;
		for (Entry e : all) total += e.coins;
		out.add(new ShoppingList.Line("Hepsi satılınca", Format.coins(total), ShoppingList.GOOD, null));
		int from = from(all);
		String now = open != null && (open.isEmpty() || all.stream().anyMatch((e) -> e.family.equals(open))) ? open : first(all);
		for (Entry e : all.subList(from, Math.min(all.size(), from + PAGE))) {
			boolean is = e.family.equals(now);
			out.add(new ShoppingList.Line((is ? "▼ " : "▶ ") + e.title, Format.coins(e.coins), ShoppingList.GOOD, row('m', e.family, e.title, 0)));
			if (!is) continue;
			int n = 0;
			for (Act a : e.acts) {
				String text = switch (a.kind) {
					case 'c', 'g' -> "Craftla: ";
					case 'f' -> "Forge: ";
					case 'b' -> "Satın al: ";
					case 's' -> "Bazaar'a sat: ";
					case 'n' -> "NPC'ye sat: ";
					default -> "";
				};
				boolean plain = a.kind == 'i';
				out.add(new ShoppingList.Line("   " + (plain ? "" : ++n + ". ") + text + a.name, plain ? "" : Format.count(a.n), ShoppingList.TODO,
					plain || a.kind == 'n' ? null : row(a.kind, a.id, a.name, a.n)));
			}
			if (!e.left.isEmpty()) out.add(new ShoppingList.Line("   Sende kalır: " + String.join(", ", e.left), "", ShoppingList.MUTED, null));
		}
		if (all.size() > PAGE) out.add(new ShoppingList.Line((page + 1) * PAGE < all.size() ? "… " + (all.size() - from - PAGE) + " tane daha" : "… başa dön", "", ShoppingList.MUTED, row('m', "", "", 0)));
		return out;
	}

	private static ShoppingList.Row row(char kind, String id, String name, long n) {
		return new ShoppingList.Row(kind, id, name, n, n, "", "");
	}

	/** The one command a click runs, null = none (a material's own line only opens). */
	public static String command(ShoppingList.Row r) {
		return switch (r.action()) {
			case 'c', 'f' -> "viewrecipe " + r.id();
			case 'g' -> "recipe " + r.id().toLowerCase(java.util.Locale.ROOT);
			case 'b', 's' -> "bz " + r.name();
			default -> null;
		};
	}

	/** The line under the box while the mouse is on a row. */
	public static String hint(ShoppingList.Row r) {
		if (r.action() == 'm') return r.id().isEmpty() ? "Tıkla: sonraki sayfa" : "Tıkla: adımlarını aç/kapa";
		if (r.action() == 's') return "Tıkla: /bz · fiyatlar sell offer'a göre";
		return "Tıkla: /" + command(r) + (r.action() == 'b' ? " · " + Format.count(r.n()) + " panoya" : "");
	}
}
