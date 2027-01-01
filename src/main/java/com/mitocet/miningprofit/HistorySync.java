package com.mitocet.miningprofit;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The session history on the site's "Geçmiş" tab (Mito, 2026-12-24: taken from the mod, changes from both sides), over
 * the local listener ({@link MineshaftServer}). This config is the original; the page keeps a copy to show while the
 * game is closed, and a list of the changes made there that it sends until they are answered.
 *
 * An open page asks every few seconds: "MPC-HISTORY 1" and {id, rev, ops}. The answer has the whole list only when
 * something changed since rev, and the running session every time. Nothing is lost when one side is closed:
 * a change is applied when both are open, and applying the same one twice changes nothing (the answer may get lost).
 * When the same thing was changed on both sides the later one stays (tagAt, fiestaAt, handAt, Config.setAt), and a
 * session changed in the game after it was deleted on the site is kept.
 *
 * No Minecraft classes, so it can be tested on its own. Runs on the game's thread, which writes all of this.
 */
public final class HistorySync {
	public static final String HEADER = "MPC-HISTORY 1";
	/** Part of every rev: raise it when the answer's shape changes, so pages take the whole list again. */
	private static final String FORMAT = "2-";
	/** Kontrol et is only for now: one that waited longer (page or game closed meanwhile) is dropped. */
	private static final long CHECK_MS = 60_000;
	/** Nulls are written: "no tag" must replace an old one on the page. */
	private static final Gson GSON = new GsonBuilder().serializeNulls().create();

	/** What the game does for a change (MiningProfitClient). */
	public interface Host {
		Config config();

		Prices prices();

		/** Name of this game folder (modpack profile). */
		String game();

		/** The session running now, null = none. */
		History.Session live(long now);

		boolean running();

		boolean canCheck(History.Session rec);

		void delete(History.Session rec);

		/** Düzelt; null = the running session. False when it can't be done now. */
		boolean fix(History.Session rec);

		void check();

		void save();
	}

	private final Host host;
	/** Tells copies of a game folder apart: they start with the same saved history id. */
	private final String folder;

	public HistorySync(Host host, String folderPath) {
		this.host = host;
		folder = Integer.toHexString(folderPath.hashCode());
	}

	/** One line of the sack check: text, right side, their colors, indent, family a click toggles and whether it is off. */
	private record CheckLine(String t, String r, String c, String rc, int in, String k, Boolean off) {}

	private record CheckView(String status, String tone, double missing, List<CheckLine> lines) {}

	private record SessionView(long start, long end, long ms, double coins, Breakdown bd, String tag, boolean tagAsk,
		long fiestaMs, String fiestaBy, Boolean fiestaHand, CheckView check) {}

	private record Settings(Set<String> paid, boolean keys, boolean autoFix, boolean food) {}

	/** Answers the page: applies its changes, then sends what it doesn't have. */
	public String answer(String text, long now) {
		JsonObject q;
		try {
			String[] parts = text.split("\\R", 2);
			if (parts.length < 2 || !parts[0].strip().equals(HEADER)) return "Mesaj okunamadı.";
			q = JsonParser.parseString(parts[1]).getAsJsonObject();
		} catch (JsonParseException | IllegalStateException e) {
			return "Mesaj okunamadı.";
		}
		Config config = host.config();
		History h = config.history;
		if (h.id == null) {
			h.id = UUID.randomUUID().toString();
			host.save();
		}
		String id = h.id + "-" + folder;
		// Changes made on another game profile's list wait on the page until that one is open.
		boolean took = id.equals(string(q, "id"));
		List<String> skipped = new ArrayList<>();
		if (took && q.get("ops") instanceof JsonArray ops && !ops.isEmpty()) {
			for (JsonElement e : ops) {
				try {
					String why = apply(e.getAsJsonObject(), now);
					if (why != null) skipped.add(why);
				} catch (RuntimeException bad) {
					// One unreadable change must not hold up the others behind it.
					skipped.add("Bir değişiklik okunamadı.");
				}
			}
			host.save();
		}
		JsonObject a = new JsonObject();
		String rev = rev(config);
		a.addProperty("id", id);
		a.addProperty("game", host.game());
		a.addProperty("rev", rev);
		a.addProperty("took", took);
		a.add("skipped", GSON.toJsonTree(skipped));
		History.Session live = host.live(now);
		a.add("live", GSON.toJsonTree(live == null ? null : view(live)));
		a.addProperty("running", host.running());
		long checkable = 0;
		if (live != null && host.canCheck(null)) checkable = live.start;
		for (History.Session s : h.sessions) if (host.canCheck(s)) checkable = s.start;
		a.addProperty("checkable", checkable);
		if (!took || !rev.equals(string(q, "rev"))) {
			a.add("tags", GSON.toJsonTree(h.tags == null ? List.of() : h.tags));
			a.add("set", GSON.toJsonTree(new Settings(config.paidCorpses(), config.keyCost, config.autoFix, config.foodCost)));
			List<SessionView> all = new ArrayList<>();
			for (History.Session s : h.sessions) all.add(view(s));
			a.add("sessions", GSON.toJsonTree(all));
		}
		return "ok\n" + GSON.toJson(a);
	}

	/** Changes with anything the page shows of the saved sessions, tags and settings; cheap, asked every few seconds. */
	String rev(Config config) {
		long r = 17;
		History h = config.history;
		for (History.Session s : h.sessions) {
			r = 31 * r + java.util.Objects.hash(s.start, s.end, s.ms, s.coins, s.tag, s.tagAsk, s.fiestaMs, s.fiestaBy, s.fiestaHand);
			History.Check c = s.check;
			if (c != null) r = 31 * r + java.util.Objects.hash(c.at, c.fixedCoins, c.diffCoins, c.handOff, c.missing);
		}
		r = 31 * r + java.util.Objects.hash(h.tags, config.paidCorpses(), config.keyCost, config.autoFix, config.foodCost, host.prices().loaded());
		return FORMAT + Long.toHexString(r);
	}

	private SessionView view(History.Session s) {
		return new SessionView(s.start, s.end, s.ms, s.coins, s.breakdown, s.tag, s.tagAsk, s.fiestaMs, s.fiestaBy, s.fiestaHand, view(s.check));
	}

	/** The check as the game's menu writes it, so both always say the same. */
	private CheckView view(History.Check c) {
		if (c == null) return null;
		c.fillFamilies(host.prices());
		List<CheckLine> out = new ArrayList<>();
		for (History.Line l : History.checkLines(c)) {
			String t = Tracker.strip(l.text());
			int in = (t.length() - t.stripLeading().length()) / 2;
			String fam = l.click();
			out.add(new CheckLine(t.strip(), Tracker.strip(l.right()), color(l.color()), color(l.rightColor()), in, fam, fam == null ? null : c.handOff(fam)));
		}
		return new CheckView(History.status(c), color(History.statusColor(c)), c.missingCoins(), out);
	}

	private static String color(int c) {
		return switch (c) {
			case History.HEAD, History.WARN -> "head";
			case History.MUTED -> "muted";
			case History.GOOD -> "good";
			case History.BAD -> "bad";
			case History.CAT -> "cat";
			case History.HAND -> "hand";
			default -> "text";
		};
	}

	// ---------- changes made on the page ----------

	/** Applies one change; returns why it was not (for the page), or null. */
	private String apply(JsonObject o, long now) {
		Config config = host.config();
		History h = config.history;
		long at = Math.min(o.get("at").getAsLong(), now);
		switch (string(o, "type")) {
			case "delete": {
				String kept = null;
				for (JsonElement e : o.getAsJsonArray("starts")) {
					History.Session s = h.find(e.getAsLong());
					if (s == null) continue; // already gone
					if (Math.max(s.tagAt, Math.max(s.fiestaAt, s.handAt)) > at) kept = History.date(s.start) + " session'ı silinmedi: sen sildikten sonra oyunda değiştirilmiş.";
					else host.delete(s);
				}
				return kept;
			}
			case "tagAdd":
				h.addTag(string(o, "name"));
				return null;
			case "tagRename": {
				String old = string(o, "old");
				// Renamed or deleted in the game meanwhile, or sent twice.
				if (h.tags == null || !h.tags.contains(old)) return null;
				return h.renameTag(old, string(o, "name")) ? null : "'" + old + "' etiketinin adı değişmedi: yeni ad oyunda zaten var.";
			}
			case "tagRemove": {
				String name = string(o, "name");
				boolean used = h.liveTagAt > at && name.equals(h.liveTag);
				for (History.Session s : h.sessions) if (s.tagAt > at && name.equals(s.tag)) used = true;
				if (used) return "'" + name + "' etiketi silinmedi: oyunda sonradan bir session'a koymuşsun.";
				h.removeTag(name);
				return null;
			}
			case "set":
				return set(config, string(o, "key"), o.get("on").getAsBoolean(), at);
			default:
				return session(o, at, now);
		}
	}

	private String set(Config config, String key, boolean on, long at) {
		if (config.setAt(key) > at) return "Bir ayar oyunda sonradan değiştirilmiş, oyundaki kaldı.";
		if (key.equals("keys")) config.setKeyCost(on, at);
		else if (key.equals("food")) config.setFoodCost(on, at);
		else if (key.equals("autoFix")) config.setAutoFix(on, at);
		else if (Breakdown.PAID.contains(key)) {
			if (config.paidCorpses().contains(key) != on) config.togglePaidCorpse(key);
			config.changed(key, at);
		}
		return null;
	}

	/** Changes of one session. The running one is found by its start too, also when it has ended since. */
	private String session(JsonObject o, long at, long now) {
		History h = host.config().history;
		long start = o.get("start").getAsLong();
		History.Session s = h.find(start);
		History.Session live = s == null ? host.live(now) : null;
		if (s == null && (live == null || live.start != start)) return "Değiştirdiğin bir session oyunda artık yok (silinmiş).";
		String when = s == null ? "Süren session" : History.date(start) + " session'ı";
		switch (string(o, "type")) {
			case "tag": {
				if ((s == null ? h.liveTagAt : s.tagAt) > at) return when + ": etiket oyunda sonradan değiştirilmiş, oyundaki kaldı.";
				String tag = h.addTag(string(o, "value"));
				if (s == null) h.setLiveTag(tag, at);
				else s.setTag(tag, at);
				return null;
			}
			case "fiesta": {
				if ((s == null ? h.liveFiestaAt : s.fiestaAt) > at) return when + ": Fiesta işareti oyunda sonradan değiştirilmiş, oyundaki kaldı.";
				Boolean hand = o.get("value").isJsonNull() ? null : (Boolean) o.get("value").getAsBoolean();
				if (s == null) h.setLiveFiesta(hand, at);
				else s.setFiesta(hand, at);
				return null;
			}
			case "hand": {
				History.Session rec = s == null ? live : s;
				History.Check c = rec.check;
				if (c == null) return null;
				if (rec.handAt > at) return when + ": elle konan itemler oyunda sonradan değiştirilmiş, oyundaki kaldı.";
				String fam = string(o, "fam");
				if (c.handOff(fam) != o.get("off").getAsBoolean()) c.toggleHand(fam);
				if (s != null) s.handAt = at;
				return null;
			}
			case "fix": {
				History.Check c = s == null ? live.check : s.check;
				// A newer check than the one seen on the page: its amount was not looked at yet.
				if (c != null && c.at > at) return when + ": sonradan yeniden kontrol edilmiş, yeni farka bakıp tekrar Düzelt'e bas.";
				if (c == null || c.missingCoins() <= 0) return null; // already added
				return host.fix(s) ? null : "Süren session'ı düzeltmek için SkyBlock'ta ol, sonra tekrar Düzelt'e bas.";
			}
			case "check":
				if (now - at <= CHECK_MS && host.canCheck(s)) host.check();
				return null;
			default:
				return "Moddaki sürüm eski, bir değişikliği tanımadı.";
		}
	}

	private static String string(JsonObject o, String key) {
		JsonElement e = o.get(key);
		return e == null || e.isJsonNull() ? null : e.getAsString();
	}
}
