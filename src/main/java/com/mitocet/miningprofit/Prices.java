package com.mitocet.miningprofit;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.text.Normalizer;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Unit values from the site's price collector (mod-values.json on the data branch).
 * Mining materials and gemstones carry a family (fam): they are valued by the site's best
 * route, and they are the only items counted from sack messages.
 */
public final class Prices {
	public static final String URL = "https://raw.githubusercontent.com/MitoCet/skyblock-forge-flip/data/mod-values.json";

	/**
	 * Fossil Essence: its values carry no name or family, so they are set here. It goes to the essence
	 * storage, never to a sack or the inventory; the API check compares it with the essence total.
	 */
	public static final String FOSSIL_ESSENCE = "ESSENCE_FOSSIL";

	/**
	 * Corpse loot whose values carry no name (NEU has none for books and
	 * dyes, nor the site for this chestplate): the name in the chat list, or they would not count.
	 */
	private static final Map<String, String> LOOT_NAMES = Map.of(
		"ENCHANTMENT_ICE_COLD_1", "Ice Cold I",
		"DYE_FROSTBITTEN", "Frostbitten Dye",
		"DEAD_MANS_CHESTPLATE", "Dead Man's Chestplate");
	/** "Enchanted Book (Ice Cold I)" in a loot list, as SkyHanni's ItemUtils.readBookType reads it (LGPL-2.1). */
	private static final Pattern BOOK = Pattern.compile("^Enchanted Book \\((.+)\\)$");

	public record Item(String id, String name, double value, String family) {
		public boolean mining() {
			return family != null;
		}
	}

	private final Map<String, Item> byName;
	private final Map<String, Item> byId;
	/** Route the site values a mining item by (e.g. COAL -> charcoal), when the values say it. */
	private final Map<String, String> routes;
	/** Gem type (RUBY…) -> net sale of one Fine and one Flawless, for the Gemstones Sack guide. */
	private final Map<String, GemSale> gems;
	/** How each mining material is turned into what sells best, for /kazanc satis (SellPlan). */
	private final SellPlan.Ways ways;
	public final long timestamp;

	/**
	 * Net coins for one Fine and one Flawless of a gem (NaN = no price) and whether that is the NPC's price
	 * (it pays more than the Bazaar). Site collector: mod-values.json "gems".
	 */
	public record GemSale(double fine, boolean fineNpc, double flawless, boolean flawlessNpc) {}

	private Prices(Map<String, Item> byName, Map<String, Item> byId, Map<String, String> routes, Map<String, GemSale> gems, SellPlan.Ways ways, long timestamp) {
		this.byName = byName;
		this.byId = byId;
		this.routes = routes;
		this.gems = gems;
		this.ways = ways;
		this.timestamp = timestamp;
	}

	public static final Prices EMPTY = new Prices(Map.of(), Map.of(), Map.of(), Map.of(), SellPlan.Ways.NONE, 0);

	public static Prices parse(String json) {
		JsonObject root = JsonParser.parseString(json).getAsJsonObject();
		Map<String, Item> byName = new HashMap<>();
		Map<String, Item> byId = new HashMap<>();
		Map<String, String> routes = new HashMap<>();
		for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("items").entrySet()) {
			JsonObject o = e.getValue().getAsJsonObject();
			String name = o.has("name") ? o.get("name").getAsString() : null;
			if (name == null) name = LOOT_NAMES.get(e.getKey());
			String fam = o.has("fam") ? o.get("fam").getAsString() : null;
			if (e.getKey().equals(FOSSIL_ESSENCE)) {
				if (name == null) name = "Fossil Essence";
				if (fam == null) fam = "FOSSIL_ESSENCE";
			}
			Item item = new Item(e.getKey(), name, o.get("v").getAsDouble(), fam);
			byId.put(item.id, item);
			if (o.has("route")) routes.put(item.id, o.get("route").getAsString());
			if (name != null) {
				// Mining items win a name clash: they are the ones counted from the sacks.
				Item old = byName.get(key(name));
				if (old == null || (!old.mining() && item.mining())) byName.put(key(name), item);
			}
		}
		Map<String, GemSale> gems = new HashMap<>();
		if (root.has("gems")) {
			for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("gems").entrySet()) {
				JsonObject o = e.getValue().getAsJsonObject();
				JsonObject fine = o.has("fine") ? o.getAsJsonObject("fine") : null;
				JsonObject flawless = o.has("flawless") ? o.getAsJsonObject("flawless") : null;
				gems.put(e.getKey(), new GemSale(
					fine != null ? fine.get("v").getAsDouble() : Double.NaN, fine != null && fine.has("npc") && fine.get("npc").getAsBoolean(),
					flawless != null ? flawless.get("v").getAsDouble() : Double.NaN, flawless != null && flawless.has("npc") && flawless.get("npc").getAsBoolean()));
			}
		}
		SellPlan.Ways ways = root.has("sell") && root.get("sell").isJsonObject() ? SellPlan.parse(root.getAsJsonObject("sell")) : SellPlan.Ways.NONE;
		return new Prices(byName, byId, routes, gems, ways, root.has("ts") ? root.get("ts").getAsLong() : 0);
	}

	public boolean loaded() {
		return !byId.isEmpty();
	}

	public int size() {
		return byId.size();
	}

	/** Chat line after /kazanc fiyat succeeded: item count and how old the site's data is. */
	public String doneText(long now) {
		String text = "Fiyatlar yenilendi: " + size() + " item.";
		if (timestamp > 0) {
			long min = Math.max(0, (now - timestamp * 1000) / 60_000);
			text += min < 1 ? " Veri az önce toplanmış." : " Veri " + min + " dk önce toplanmış.";
		}
		return text;
	}

	public Item byName(String name) {
		Matcher book = BOOK.matcher(name.replaceAll("§.", "").trim());
		return byName.get(key(book.matches() ? book.group(1) : name));
	}

	public Item byId(String id) {
		return byId.get(id);
	}

	/** The route an item is valued by (site's mod-values "route"), or null. */
	public String route(String id) {
		return routes.get(id);
	}

	/** Fine/Flawless sale of a gem type (RUBY…), or null when the values have none (older site data). */
	public GemSale gem(String type) {
		return gems.get(type);
	}

	public java.util.Collection<Item> all() {
		return byId.values();
	}

	/** Gem types with a sale price (RUBY…). */
	public java.util.Set<String> gemTypes() {
		return gems.keySet();
	}

	/** The sell plan's ways; empty with older site data. */
	public SellPlan.Ways ways() {
		return ways;
	}

	/** Every item of a mining family (fam), e.g. ORE_COAL: Coal, Block of Coal, Enchanted… */
	public java.util.List<Item> family(String family) {
		java.util.List<Item> out = new java.util.ArrayList<>();
		for (Item i : byId.values()) if (family.equals(i.family())) out.add(i);
		return out;
	}

	/** Name as a lookup key: no colour codes, symbols or case. */
	public static String key(String name) {
		String s = name.replaceAll("§.", "");
		s = Normalizer.normalize(s, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
		s = s.replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
		return s;
	}
}
