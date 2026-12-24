package com.mitocet.miningprofit;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Every frozen corpse opened, one by one, for "Corpse kârlarım" in the site's Vanguard corpse tab (Mito, 2026-12-24).
 * Kept in its own file and independent of sessions: also while counting is stopped and whatever /kazanc corpse says.
 * Loot and key are valued when the corpse is opened, like the box does (a key at what selling it would give).
 *
 * Corpses from before this existed are read once, on the first start:
 * - SkyHanni's Corpse Tracker (config/skyhanni/config.json, mining.mineshaft.corpseProfitTracker): only totals per
 *   corpse type, without dates or prices, so the site values them at the price of now. SkyHanni goes on counting, but
 *   it is never read again and the first read happens before any corpse is opened, so none is counted twice.
 * - Skyblocker's corpse history (config/skyblocker/reward-trackers/corpse-profits.json): corpse by corpse with the
 *   prices of that day, from the other game profiles beside this one. The one of this profile would hold the same
 *   corpses as SkyHanni's totals, so it is only read when there are none.
 */
public final class CorpseLog {
	/** What the site sends; after it the rev it already has. */
	public static final String ASK = "MPC-CORPSES 1";
	/** Kept one by one; older ones are added up per type, so the file and the site's copy stay small. */
	static final int MAX = 3000;
	private static final long LOOT_MS = 3_000;
	private static final Gson GSON = new Gson();
	private static final Pattern HEADER = Pattern.compile("(LAPIS|UMBER|TUNGSTEN|VANGUARD) CORPSE LOOT!");
	/** Loot whose name the site's values do not have (Prices.key -> item id). */
	private static final Map<String, String> IDS = Map.of(
		"dead man s chestplate", "DEAD_MANS_CHESTPLATE",
		"aquamarine crystal", "AQUAMARINE_CRYSTAL", "citrine crystal", "CITRINE_CRYSTAL", "onyx crystal", "ONYX_CRYSTAL",
		"opal crystal", "OPAL_CRYSTAL", "peridot crystal", "PERIDOT_CRYSTAL");
	private static final String ICE_COLD = "ENCHANTMENT_ICE_COLD_1";

	/** One corpse. */
	public static final class Corpse {
		/** When (ms). */
		public long t;
		public String type;
		/** Loot and key, valued when it was opened. */
		public double coins, key;
		/** Resourceful kept the key (key is 0). */
		public boolean saved;
		/** Item id (or the name when it is not known) -> amount, without powder. */
		public Map<String, Double> items = new TreeMap<>();
		/** "skyblocker" = read from its history, null = counted by this mod. */
		public String src;
	}

	/** Corpses added up. coins and key are 0 in SkyHanni's totals, which have no prices. */
	public static final class Sum {
		public long n, saved;
		public double coins, key;
		public Map<String, Double> items = new TreeMap<>();
	}

	public static final class State {
		/** Changes with every change (ms, always higher). */
		public long rev;
		/** When the old records were read; 0 = not yet. */
		public long importedAt;
		/** SkyHanni's totals per corpse type. */
		public Map<String, Sum> skyhanni = new TreeMap<>();
		/** Corpses of the list that were too many, per type. */
		public Map<String, Sum> past = new TreeMap<>();
		/** Oldest first. */
		public List<Corpse> list = new ArrayList<>();
	}

	private final Path file;
	private State s = new State();
	/** The corpse whose loot is being read. */
	private Corpse open;
	private boolean rewards;
	private long until;
	/** Resourceful kept the key of the next corpse. */
	private boolean keySaved;

	public CorpseLog(Path file) {
		this.file = file;
		if (!Files.exists(file)) return;
		try {
			State read = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), State.class);
			if (read != null) s = read;
		} catch (Exception e) {
			MiningProfitClient.LOG.warn("Could not read {}", file, e);
			try {
				Files.copy(file, file.resolveSibling(file.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
			} catch (IOException e2) {
				MiningProfitClient.LOG.warn("Could not keep a copy of {}", file, e2);
			}
			// The old totals may already hold the corpses that were in it: do not read them again.
			s.importedAt = System.currentTimeMillis();
		}
	}

	public State state() {
		return s;
	}

	// ---------- counting ----------
	/** Every chat line, without colour codes. */
	public void onChatLine(String raw, Prices prices, long now) {
		String line = raw.trim();
		if (open != null && now > until) close(now);
		if (Tracker.KEY_SAVED.matcher(line).matches()) {
			// As the box counts it: the key of the corpse being looted, or else of the next one.
			if (open != null && !open.type.equals("LAPIS")) {
				open.saved = true;
				open.key = 0;
			} else keySaved = true;
			return;
		}
		Matcher head = HEADER.matcher(line);
		if (head.matches()) {
			if (open != null) close(now);
			open = new Corpse();
			open.t = now;
			open.type = head.group(1);
			String key = Tracker.KEYS.get(open.type);
			if (key != null) {
				open.saved = keySaved;
				keySaved = false;
				Prices.Item item = prices.byId(key);
				if (!open.saved && item != null) open.key = item.value();
			}
			rewards = false;
			until = now + LOOT_MS;
			return;
		}
		if (open == null) return;
		if (line.startsWith("▬")) {
			if (rewards) close(now);
		} else if (!rewards) rewards = line.equalsIgnoreCase("REWARDS");
		else if (!line.isEmpty()) reward(line, prices);
	}

	private void reward(String line, Prices prices) {
		Tracker.Amount a = Tracker.amount(line);
		String key = Prices.key(a.name());
		if (key.contains("powder")) return;
		Prices.Item item = prices.byName(a.name());
		String id = item != null ? item.id() : key.contains("ice cold") ? ICE_COLD : IDS.getOrDefault(key, a.name());
		if (item == null) item = prices.byId(id);
		open.items.merge(id, a.count(), Double::sum);
		if (item != null) open.coins += item.value() * a.count();
	}

	/** The loot is complete (or no more came): keep the corpse. Also called when the game closes. */
	public void close(long now) {
		if (open == null) return;
		s.list.add(open);
		open = null;
		changed(now);
	}

	private void changed(long now) {
		while (s.list.size() > MAX) {
			Corpse c = s.list.remove(0);
			Sum p = s.past.computeIfAbsent(c.type, (k) -> new Sum());
			p.n++;
			if (c.saved) p.saved++;
			p.coins += c.coins;
			p.key += c.key;
			c.items.forEach((id, n) -> p.items.merge(id, n, Double::sum));
		}
		s.rev = Math.max(s.rev + 1, now);
		save();
	}

	private void save() {
		try {
			Files.createDirectories(file.getParent());
			Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
			String json = GSON.toJson(s);
			Files.writeString(tmp, json, StandardCharsets.UTF_8);
			try {
				Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (IOException e) {
				Files.writeString(file, json, StandardCharsets.UTF_8);
				Files.deleteIfExists(tmp);
			}
		} catch (Exception e) {
			MiningProfitClient.LOG.warn("Could not write {}", file, e);
		}
	}

	// ---------- the site ----------
	/** "ok same" when the site already has this rev, else "ok" and everything as JSON on the next line. */
	public String answer(String ask) {
		if (!ask.startsWith(ASK)) return "bilinmeyen istek";
		return ask.substring(ASK.length()).trim().equals(String.valueOf(s.rev)) ? "ok same" : "ok\n" + GSON.toJson(s);
	}

	// ---------- old records ----------
	/** Reads the old records, once. gameDir is this game profile's folder. */
	public void importOld(Path gameDir, long now) {
		if (s.importedAt != 0) return;
		try {
			Path sh = gameDir.resolve("config/skyhanni/config.json");
			if (Files.exists(sh)) s.skyhanni = skyHanni(JsonParser.parseString(Files.readString(sh, StandardCharsets.UTF_8)).getAsJsonObject());
		} catch (Exception e) {
			MiningProfitClient.LOG.warn("Could not read SkyHanni's corpse totals: {}", e.toString());
		}
		Set<String> seen = new HashSet<>();
		List<Corpse> old = new ArrayList<>();
		for (Path dir : profiles(gameDir, s.skyhanni.isEmpty())) {
			try {
				Path f = dir.resolve("config/skyblocker/reward-trackers/corpse-profits.json");
				if (!Files.exists(f)) continue;
				// The same corpses are in more than one profile when its files were copied over.
				for (Corpse c : skyblocker(JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject())) {
					if (seen.add(c.t + c.type)) old.add(c);
				}
			} catch (Exception e) {
				MiningProfitClient.LOG.warn("Could not read Skyblocker's corpse history in {}: {}", dir, e.toString());
			}
		}
		s.list.addAll(old);
		s.list.sort(Comparator.comparingLong((c) -> c.t));
		s.importedAt = now;
		changed(now);
	}

	private static List<Path> profiles(Path gameDir, boolean own) {
		List<Path> out = new ArrayList<>();
		Path me = gameDir.toAbsolutePath().normalize();
		if (own) out.add(me);
		if (me.getParent() == null) return out;
		try (DirectoryStream<Path> dirs = Files.newDirectoryStream(me.getParent(), Files::isDirectory)) {
			for (Path d : dirs) if (!d.equals(me)) out.add(d);
		} catch (IOException e) {
			MiningProfitClient.LOG.warn("Could not look for other game profiles: {}", e.toString());
		}
		return out;
	}

	/** SkyHanni's totals of all SkyBlock profiles, per corpse type. */
	static Map<String, Sum> skyHanni(JsonObject config) {
		Map<String, Sum> out = new TreeMap<>();
		for (JsonObject player : children(obj(obj(config, "storage"), "players"))) {
			for (JsonObject profile : children(obj(player, "profiles"))) {
				JsonObject t = obj(obj(obj(profile, "mining"), "mineshaft"), "corpseProfitTracker");
				JsonObject looted = obj(t, "corpsesLooted");
				if (looted == null) continue;
				for (String type : looted.keySet()) {
					Sum sum = out.computeIfAbsent(type.toUpperCase(Locale.ROOT), (k) -> new Sum());
					sum.n += looted.get(type).getAsLong();
					JsonObject saved = obj(t, "keysSaved");
					if (saved != null && saved.has(type)) sum.saved += saved.get(type).getAsLong();
					JsonObject items = obj(obj(t, "bucketedItems"), type);
					if (items == null) continue;
					for (String id : items.keySet()) {
						JsonObject item = obj(items, id);
						if (item != null && item.has("totalAmount")) sum.items.merge(id.equals("ICE_COLD;1") ? ICE_COLD : id, item.get("totalAmount").getAsDouble(), Double::sum);
					}
				}
			}
		}
		out.values().removeIf((x) -> x.n <= 0);
		return out;
	}

	/** Skyblocker's corpses: its profit already has the key taken off, so the key is what is missing from the loot. */
	static List<Corpse> skyblocker(JsonObject root) {
		List<Corpse> out = new ArrayList<>();
		for (JsonObject player : children(root)) {
			for (JsonElement list : player.asMap().values()) {
				if (!list.isJsonArray()) continue;
				for (JsonElement e : list.getAsJsonArray()) {
					JsonObject o = e.getAsJsonObject();
					Corpse c = new Corpse();
					c.t = o.get("timestamp").getAsLong();
					c.type = o.get("corpseType").getAsString().toUpperCase(Locale.ROOT);
					c.src = "skyblocker";
					for (JsonElement r : o.getAsJsonArray("rewards")) {
						JsonObject item = r.getAsJsonObject();
						String id = item.get("itemId").getAsString();
						if (id.contains("POWDER")) continue;
						double n = item.get("amount").getAsDouble();
						c.items.merge(id, n, Double::sum);
						c.coins += n * item.get("pricePerUnit").getAsDouble();
					}
					if (Tracker.KEYS.containsKey(c.type)) c.key = Math.max(0, c.coins - o.get("profit").getAsDouble());
					out.add(c);
				}
			}
		}
		return out;
	}

	private static List<JsonObject> children(JsonObject o) {
		List<JsonObject> out = new ArrayList<>();
		if (o != null) for (JsonElement e : o.asMap().values()) if (e.isJsonObject()) out.add(e.getAsJsonObject());
		return out;
	}

	private static JsonObject obj(JsonObject o, String name) {
		JsonElement e = o == null ? null : o.get(name);
		return e != null && e.isJsonObject() ? e.getAsJsonObject() : null;
	}
}
