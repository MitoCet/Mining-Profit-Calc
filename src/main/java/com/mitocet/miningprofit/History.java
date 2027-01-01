package com.mitocet.miningprofit;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Every ended session (Mito, 2026-11-13): what it earned, from what, and what the Hypixel API
 * sack check said about it. Toplam is the sum of these plus the session running now, so deleting
 * one takes it out of Toplam too. Kept in the config file with Gson; no Minecraft classes, so it
 * can be tested on its own.
 */
public final class History {
	/** Names this history to the site's copy of it (HistorySync); null = never asked for. */
	public String id;
	/** Newest last. */
	public List<Session> sessions = new ArrayList<>();

	/**
	 * Mining method tags (Mito, 2026-11-29): names typed in the tag menu, in the order added. A
	 * config from before tags has none saved, so it starts with Mito's examples.
	 */
	public List<String> tags = new ArrayList<>(List.of("BP5 Gemstone → Mineshaft", "Dwarven Metals", "Coal mining"));
	/** Tag of the session running now; saved with it when it ends. null = none. */
	public String liveTag;
	/** When that tag was picked by hand (ms), 0 = never. */
	public long liveTagAt;
	/** The history menu's filter: null = every session, {@link #UNTAGGED} = only untagged, else a tag. */
	public String filter;

	/** Filter value for the sessions with no tag. */
	public static final String UNTAGGED = "";
	/** Longest tag name. */
	public static final int TAG_MAX = 40;

	/**
	 * Mining Fiesta (Mito, 2026-12-06): counted time of the running session while a Fiesta was on,
	 * why it was on last, and a hand mark (null = as detected); saved with it when it ends.
	 */
	public long liveFiestaMs;
	public String liveFiestaBy;
	public Boolean liveFiestaHand;
	/** When it was marked by hand (ms), 0 = never. */
	public long liveFiestaAt;
	/** The history menu's Fiesta filter: null = all, {@link #FIESTA_YES}, {@link #FIESTA_NO}. */
	public String fiestaFilter;
	public static final String FIESTA_YES = "var";
	public static final String FIESTA_NO = "yok";

	public static final class Session {
		/** When it started (ms); also its id. */
		public long start;
		public long end;
		/** Counted time (idle time left out, as in the box). */
		public long ms;
		/** Raw earnings like Tracker.sessionCoins (keys are taken off only when shown, see Tracker.net). */
		public double coins;
		public Breakdown breakdown = new Breakdown();
		/** The last API sack check of this session; null = none. */
		public Check check;
		/** Mining method tag (one per session); null = none. */
		public String tag;
		/**
		 * Counted time while a Mining Fiesta was on; -1 = saved before Fiesta was recorded
		 * (then a Fiesta drop in its earnings says it was one).
		 */
		public long fiestaMs = -1;
		/** Why the Fiesta counted as on ("Cole (mayor)", "tab listesi", "Fiesta dropı"); null = never on. */
		public String fiestaBy;
		/** Marked by hand in /kazanc gecmis: TRUE Fiesta, FALSE not; null = as detected. */
		public Boolean fiestaHand;
		/**
		 * Saved without a tag and still to be reminded (Mito, 2026-12-19); off once a tag (or
		 * "Etiketsiz") is picked for it. Sessions saved before this stay false: no reminder.
		 */
		public boolean tagAsk;
		/**
		 * When the tag, the Fiesta mark and the hand-put items were last changed by hand (ms, 0 = never): the site
		 * can change them too, and the later change stays (HistorySync).
		 */
		public long tagAt, fiestaAt, handAt;

		/** Picked by hand (null = "Etiketsiz"): no more reminder for it. */
		public void setTag(String tag, long at) {
			this.tag = tag;
			tagAsk = false;
			tagAt = at;
		}

		public void setFiesta(Boolean hand, long at) {
			fiestaHand = hand;
			fiestaAt = at;
		}
	}

	/** Tag of the running session, picked by hand; null = none. */
	public void setLiveTag(String tag, long at) {
		liveTag = tag;
		liveTagAt = at;
	}

	public void setLiveFiesta(Boolean hand, long at) {
		liveFiestaHand = hand;
		liveFiestaAt = at;
	}

	// ---------- tag reminder (Mito, 2026-12-19) ----------

	/** The session was saved untagged and no tag (nor "Etiketsiz") has been picked for it yet. */
	public static boolean needsTag(Session s) {
		return s != null && s.tagAsk && (s.tag == null || s.tag.isEmpty());
	}

	/** The newest saved session still waiting for a tag; null = none. */
	public Session newestNeedsTag() {
		Session best = null;
		for (Session s : sessions) if (needsTag(s) && (best == null || s.start > best.start)) best = s;
		return best;
	}

	// ---------- Mining Fiesta ----------

	/** Share of the session's counted time during a Fiesta (0..1). */
	public static double fiestaShare(Session s) {
		if (s.fiestaHand != null) return s.fiestaHand ? 1 : 0;
		if (s.fiestaMs < 0) return fiestaDrops(s) ? 1 : 0;
		if (s.ms <= 0) return s.fiestaMs > 0 || s.fiestaBy != null ? 1 : 0;
		return Math.min(1, s.fiestaMs / (double) s.ms);
	}

	/** It earned Glossy Gemstones or Refined Minerals, which only drop during a Fiesta. */
	public static boolean fiestaDrops(Session s) {
		return s.breakdown != null && s.breakdown.total(Breakdown.FIESTA) > 0;
	}

	/** Counts as a Fiesta session in the filter: at least half of its time (or marked by hand). */
	public static boolean isFiesta(Session s) {
		return fiestaShare(s) >= 0.5;
	}

	/** List mark next to the date: "Fiesta", "Fiesta %40", or null. */
	public static String fiestaMark(Session s) {
		double f = fiestaShare(s);
		if (f <= 0) return null;
		if (f >= 0.95) return "Fiesta";
		return "Fiesta %" + Math.max(1, Math.round(f * 100));
	}

	/** Whether a session passes the Fiesta filter (null = all). */
	public static boolean matchesFiesta(Session s, String filter) {
		if (filter == null) return true;
		return isFiesta(s) == FIESTA_YES.equals(filter);
	}

	/** The Fiesta filter, or null if it holds something unknown. */
	public String activeFiestaFilter() {
		if (fiestaFilter != null && !fiestaFilter.equals(FIESTA_YES) && !fiestaFilter.equals(FIESTA_NO)) fiestaFilter = null;
		return fiestaFilter;
	}

	/** Menu button: Hepsi → Var → Yok → Hepsi. */
	public void nextFiestaFilter() {
		String f = activeFiestaFilter();
		fiestaFilter = f == null ? FIESTA_YES : f.equals(FIESTA_YES) ? FIESTA_NO : null;
	}

	/** Hand mark in the menu: as detected → Evet → Hayır → as detected. */
	public static Boolean nextHand(Boolean b) {
		return b == null ? Boolean.TRUE : b ? Boolean.FALSE : null;
	}

	/** The detail pane's Fiesta line. */
	public static String fiestaText(Session s) {
		String click = " §7(tıkla: elle değiştir)";
		if (s.fiestaHand != null) return "Fiesta: " + (s.fiestaHand ? "§6Evet" : "§7Hayır") + " §7(elle işaretlendi · tıkla: değiştir)";
		if (s.fiestaMs < 0) return fiestaDrops(s) ? "Fiesta: §6Evet §7(eski kayıt, Fiesta dropı var)" + click
			: "Fiesta: §7Hayır (eski kayıt, Fiesta dropı yok)" + click;
		double f = fiestaShare(s);
		String by = s.fiestaBy != null ? " · " + s.fiestaBy : "";
		if (f <= 0) return "Fiesta: §7Hayır" + click;
		if (f >= 0.95) return "Fiesta: §6Evet, bütün session §7(" + (by.isEmpty() ? "" : by.substring(3) + " · ") + "tıkla: elle değiştir)";
		return "Fiesta: §6Kısmen " + Format.time(s.fiestaMs) + " / " + Format.time(s.ms) + " (%" + Math.round(f * 100) + ")§7" + by + " · tıkla: elle değiştir";
	}

	/** What an API sack check found. */
	public static final class Check {
		public long at;
		/** Items whose API change matched what the mod read. */
		public long matched;
		/** Earnings the mod counted when checked. */
		public double modCoins;
		/** Value of the differences (API - mod), netted per family; only families that went up (never taken off). */
		public double diffCoins;
		public List<Item> items = new ArrayList<>();
		/** Fossil Essence gained by the profile's total and as the mod counted it (SackCheck.Essence); null = none or not known. */
		public Long essenceApi;
		public Long essenceRead;
		/** Items to add with Düzelt (differences of the families that went up, item id -> count). Empty after adding. */
		public Map<String, Long> missing = new HashMap<>();
		/** Düzelt added this much (0 = not fixed). */
		public double fixedCoins;
		/** missing and diffCoins are netted per family (checks saved before v1.0.34 were not). */
		public boolean netted;
		/** Put into the sacks by hand and no sack message showed it (see SackCheck.hand); count = amount. */
		public List<Item> hand = new ArrayList<>();
		public long handFrom;
		public long handTo;
		/** Items picked up from the material stash (a note only, they count) and when (ms, 0 = none). */
		public long stashItems;
		public long stashFrom;
		public long stashTo;
		/** What Düzelt added (item id -> count), so the Fark list still shows those families as added. */
		public Map<String, Long> fixed = new HashMap<>();
		/** Families whose hand-put items are taken off Düzelt (clicked in /kazanc gecmis). */
		public java.util.Set<String> handOff = new java.util.HashSet<>();

		/** Family key of an item as the Fark list groups it. */
		static String famKey(Item i) {
			return i.family != null ? i.family : "?" + i.id;
		}

		/** Hand-put items of a family (empty if none). */
		public List<Item> handOf(String fam) {
			List<Item> out = new ArrayList<>();
			if (hand != null) for (Item h : hand) if (famKey(h).equals(fam)) out.add(h);
			return out;
		}

		public boolean handOff(String fam) {
			return handOff != null && handOff.contains(fam);
		}

		/** Click in /kazanc gecmis: take the family's hand-put items off Düzelt, or count them again. */
		public void toggleHand(String fam) {
			if (handOff == null) handOff = new java.util.HashSet<>();
			if (!handOff.remove(fam)) handOff.add(fam);
		}

		/**
		 * {@code m} (item id -> count to add) less the hand-put items of the families clicked off.
		 * A family that is then not up any more is left out (earnings never go down).
		 */
		public Map<String, Long> withoutHand(Map<String, Long> m) {
			if (m == null) return new HashMap<>();
			if (hand == null || hand.isEmpty() || handOff == null || handOff.isEmpty()) return m;
			Map<String, String> fam = new HashMap<>();
			Map<String, Double> val = new HashMap<>();
			for (Item i : items) {
				fam.put(i.id, famKey(i));
				val.put(i.id, i.value);
			}
			java.util.Set<String> up = new java.util.HashSet<>();
			for (String id : m.keySet()) up.add(fam.getOrDefault(id, "?" + id));
			Map<String, Long> out = new HashMap<>(m);
			for (Item h : hand) {
				String f = famKey(h);
				if (!handOff.contains(f) || !up.contains(f)) continue;
				fam.putIfAbsent(h.id, f);
				val.putIfAbsent(h.id, h.value);
				out.merge(h.id, -h.api, Long::sum);
			}
			Map<String, Double> net = new HashMap<>();
			out.forEach((id, n) -> net.merge(fam.getOrDefault(id, "?" + id), n * val.getOrDefault(id, 0.0), Double::sum));
			out.entrySet().removeIf(e -> e.getValue() == 0 || net.get(fam.getOrDefault(e.getKey(), "?" + e.getKey())) < 1);
			return out;
		}

		/** Value of one item, from the check (hand-put items included). */
		double valueOf(String id) {
			for (Item i : items) if (i.id.equals(id)) return i.value;
			if (hand != null) for (Item h : hand) if (h.id.equals(id)) return h.value;
			return 0;
		}

		/** Coins the clicked-off hand-put items take off Düzelt. */
		public double handOffCoins() {
			return rawMissingCoins() - missingCoins();
		}

		private double rawMissingCoins() {
			double c = 0;
			if (missing == null) return 0;
			for (Map.Entry<String, Long> e : missing.entrySet()) c += e.getValue() * valueOf(e.getKey());
			return c;
		}

		/**
		 * A check saved by an older version kept every positive difference for Düzelt and summed all
		 * differences for the Fark, so the two did not agree. Nets them per family again, with the
		 * values stored at check time. Only while nothing was added from it.
		 */
		public boolean renet(Prices p) {
			if (netted || !p.loaded()) return false;
			netted = true;
			if (fixedCoins > 0 || items.isEmpty()) return true;
			List<SackCheck.Diff> diffs = new ArrayList<>();
			Map<String, Double> values = new HashMap<>();
			for (Item i : items) {
				diffs.add(new SackCheck.Diff(i.id, i.api, i.read));
				values.put(i.id, i.value);
			}
			missing = SackCheck.familyMissing(diffs, p, id -> values.getOrDefault(id, 0.0));
			diffCoins = missingCoins();
			return true;
		}

		/** Checks saved before v1.0.35 have no family on their items: fills it from the prices. */
		public void fillFamilies(Prices p) {
			if (!p.loaded()) return;
			for (Item i : items) {
				if (i.family != null) continue;
				Prices.Item item = p.byId(i.id);
				if (item != null) i.family = item.family();
			}
		}

		/** Coins Düzelt would add now (hand-put items clicked off are left out). */
		public double missingCoins() {
			double c = 0;
			for (Map.Entry<String, Long> e : withoutHand(missing).entrySet()) c += e.getValue() * valueOf(e.getKey());
			return c;
		}
	}

	public static final class Item {
		public String id;
		public String name;
		public long api;
		public long read;
		/** Value of one at check time. */
		public double value;
		/** Family (fam in mod-values.json) for grouping in the menu; null in checks saved before v1.0.35. */
		public String family;
	}

	public Session find(long start) {
		for (Session s : sessions) if (s.start == start) return s;
		return null;
	}

	// ---------- mining method tags ----------

	private List<String> tagList() {
		if (tags == null) tags = new ArrayList<>();
		return tags;
	}

	/** The tag of this name as already saved (any case), or null. */
	public String findTag(String name) {
		if (name == null) return null;
		String n = name.trim();
		for (String t : tagList()) if (t.equalsIgnoreCase(n)) return t;
		return null;
	}

	/** Cleans a typed name: trimmed, spaces squeezed, cut to {@link #TAG_MAX}; null if empty. */
	public static String cleanTag(String name) {
		if (name == null) return null;
		String n = name.trim().replaceAll("\\s+", " ");
		if (n.length() > TAG_MAX) n = n.substring(0, TAG_MAX).trim();
		return n.isEmpty() ? null : n;
	}

	/** Adds a tag (or finds the same one in any case); returns its saved name, null if the name is empty. */
	public String addTag(String name) {
		String n = cleanTag(name);
		if (n == null) return null;
		String have = findTag(n);
		if (have != null) return have;
		tagList().add(n);
		return n;
	}

	/** Renames a tag on every session, the running one and the filter. False if empty or the new name is another tag. */
	public boolean renameTag(String old, String name) {
		String n = cleanTag(name);
		int i = tagList().indexOf(old);
		if (n == null || i < 0) return false;
		String other = findTag(n);
		if (other != null && !other.equals(old)) return false;
		tags.set(i, n);
		for (Session s : sessions) if (old.equals(s.tag)) s.tag = n;
		if (old.equals(liveTag)) liveTag = n;
		if (old.equals(filter)) filter = n;
		return true;
	}

	/** Deletes a tag: the sessions stay, only untagged. */
	public void removeTag(String name) {
		tagList().remove(name);
		for (Session s : sessions) if (name.equals(s.tag)) s.tag = null;
		if (name.equals(liveTag)) liveTag = null;
		if (name.equals(filter)) filter = null;
	}

	/** Saved sessions with this tag. */
	public int tagCount(String name) {
		int n = 0;
		for (Session s : sessions) if (name.equals(s.tag)) n++;
		return n;
	}

	/** Whether a session (null tag = untagged) passes a filter (null = all). */
	public static boolean matches(String tag, String filter) {
		if (filter == null) return true;
		if (filter.equals(UNTAGGED)) return tag == null || tag.isEmpty();
		return filter.equals(tag);
	}

	/** What a filter is called in the menu. */
	public static String filterName(String filter) {
		return filter == null ? "Hepsi" : filter.equals(UNTAGGED) ? "Etiketsiz" : filter;
	}

	/** The filter, or null (all) if its tag was deleted meanwhile. */
	public String activeFilter() {
		if (filter == null || filter.equals(UNTAGGED) || tagList().contains(filter)) return filter;
		filter = null;
		return null;
	}

	/** Earnings, counted time and number of sessions of a group (corpses as set). */
	public record Sum(double coins, long ms, int count) {
		public double perHour() {
			return Tracker.perHour(coins, ms);
		}
	}

	/** Adds up the sessions ({@code live} may be null) that pass the filter. */
	public Sum sum(String filter, Session live, Breakdown.Corpses corpses) {
		return sum(filter, null, live, corpses);
	}

	/** {@link #sum} with the Fiesta filter too (null = all). */
	public Sum sum(String filter, String fiesta, Session live, Breakdown.Corpses corpses) {
		double c = 0;
		long ms = 0;
		int n = 0;
		List<Session> all = new ArrayList<>(sessions);
		if (live != null) all.add(live);
		for (Session s : all) {
			if (!matches(s.tag, filter) || !matchesFiesta(s, fiesta)) continue;
			c += Tracker.net(s.coins, s.breakdown, corpses);
			ms += s.ms;
			n++;
		}
		return new Sum(c, ms, n);
	}

	/** Adds up the given sessions (the ones ticked in the menu). */
	public static Sum sumOf(List<Session> list, Breakdown.Corpses corpses) {
		double c = 0;
		long ms = 0;
		for (Session s : list) {
			c += Tracker.net(s.coins, s.breakdown, corpses);
			ms += s.ms;
		}
		return new Sum(c, ms, list.size());
	}

	/** Coins Düzelt would add to these sessions together. */
	public static double missingOf(List<Session> list) {
		double c = 0;
		for (Session s : list) if (s.check != null) c += Math.max(0, s.check.missingCoins());
		return c;
	}

	/**
	 * What a click on "Fiesta (N)" marks all of them as: the next mark if they all have the same
	 * one, else Evet.
	 */
	public static Boolean nextHand(List<Session> list) {
		for (Session s : list) if (!java.util.Objects.equals(s.fiestaHand, list.get(0).fiestaHand)) return Boolean.TRUE;
		return list.isEmpty() ? null : nextHand(list.get(0).fiestaHand);
	}

	/** Newest first, for the menu. */
	public List<Session> newestFirst() {
		List<Session> out = new ArrayList<>(sessions);
		out.sort((a, b) -> Long.compare(b.start, a.start));
		return out;
	}

	/** Builds a check result from an API comparison. Prices give names and values. */
	public static Check check(SackCheck.Result r, double modCoins, Prices p, long now) {
		Check c = new Check();
		c.at = now;
		c.matched = r.matched();
		c.modCoins = modCoins;
		for (SackCheck.Diff d : r.diffs()) {
			Prices.Item item = p.byId(d.id());
			Item i = new Item();
			i.id = d.id();
			i.name = item != null && item.name() != null ? item.name() : d.id();
			i.api = d.api();
			i.read = d.read();
			i.value = item != null ? item.value() : 0;
			i.family = item != null ? item.family() : null;
			c.items.add(i);
		}
		c.missing = SackCheck.familyMissing(r.diffs(), p);
		c.diffCoins = SackCheck.missingCoins(c.missing, p);
		c.netted = true;
		return c;
	}

	/**
	 * Adds what was put into the sacks by hand (and no sack message showed) to a check. The families
	 * clicked off in the check it replaces stay off; with {@code allOff} (Oto düzelt) all are off.
	 */
	public static void addHand(Check c, SackCheck sc, Check before, boolean allOff, Prices p) {
		if (sc.hand != null) {
			for (Map.Entry<String, Long> e : sc.hand.entrySet()) {
				Prices.Item item = p.byId(e.getKey());
				Item h = new Item();
				h.id = e.getKey();
				h.name = item != null && item.name() != null ? item.name() : e.getKey();
				h.api = e.getValue();
				h.value = item != null ? item.value() : 0;
				h.family = item != null ? item.family() : null;
				c.hand.add(h);
			}
		}
		c.hand.sort((a, b) -> Double.compare(b.api * b.value, a.api * a.value));
		c.handFrom = sc.handFrom;
		c.handTo = sc.handTo;
		c.stashItems = sc.stashItems;
		c.stashFrom = sc.stashFrom;
		c.stashTo = sc.stashTo;
		if (before != null && before.handOff != null) c.handOff.addAll(before.handOff);
		if (allOff) for (Item h : c.hand) c.handOff.add(Check.famKey(h));
	}

	/** Short state for the list: "✔ sack ile aynı", "⚠ sack farkı +45,2k", "kontrol yok"… */
	public static String status(Check c) {
		if (c == null) return "kontrol yok";
		if (c.fixedCoins > 0 && c.missingCoins() <= 0) return "✔ düzeltildi (+" + Format.coins(c.fixedCoins) + ")";
		if (c.items.isEmpty()) return "✔ sack ile aynı";
		if (c.diffCoins <= 0 && c.fixedCoins <= 0) return "✔ eksik yok";
		return "⚠ sack farkı " + (c.diffCoins >= 0 ? "+" : "") + Format.coins(c.diffCoins);
	}

	private static final String[] MONTHS = {"Oca", "Şub", "Mar", "Nis", "May", "Haz", "Tem", "Ağu", "Eyl", "Eki", "Kas", "Ara"};

	/** "13 Kas 21:05" in this computer's time zone. */
	public static String date(long ms) {
		ZonedDateTime t = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault());
		return t.getDayOfMonth() + " " + MONTHS[t.getMonthValue() - 1] + " " + clock(ms);
	}

	/** "21:05". */
	public static String clock(long ms) {
		ZonedDateTime t = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault());
		return String.format(java.util.Locale.ROOT, "%02d:%02d", t.getHour(), t.getMinute());
	}

	// ---------- what the menu shows ----------
	public static final int HEAD = 0xFFFFD24A;
	/** Tag reminder (bright yellow). */
	public static final int WARN = 0xFFFFFF55;
	public static final int TEXT = 0xFFFFFFFF;
	public static final int MUTED = 0xFFAAAAAA;
	public static final int GOOD = 0xFF6BE36B;
	public static final int BAD = 0xFFFF6B6B;
	/** Category headings of the Fark list. */
	public static final int CAT = 0xFF7FD4FF;
	/** Items put into the sacks by hand. */
	public static final int HAND = 0xFFFFA040;

	/** {@link Line#click} of the Fiesta line: a click changes the hand mark. */
	public static final String FIESTA_CLICK = "\u0000fiesta";

	/** One line of the detail pane: text on the left, a value on the right (may be empty). */
	public record Line(String text, String right, int color, int rightColor, String click) {
		/** {@code click}: the family a click on this line toggles (hand-put items), null = none. */
		public Line(String text, String right, int color, int rightColor) {
			this(text, right, color, rightColor, null);
		}

		static Line of(String text, int color) {
			return new Line(text, "", color, color);
		}

		static Line kv(String text, String right, int rightColor) {
			return new Line(text, right, TEXT, rightColor);
		}

		/** Coins on the right, a loss in red (Mito, 2026-12-24). */
		static Line money(String text, double coins, int color) {
			return kv(text, Format.count(coins), Format.loss(coins) ? BAD : color);
		}
	}

	/** List color of a check state. */
	public static int statusColor(Check c) {
		if (c == null) return MUTED;
		if (c.fixedCoins > 0 && c.missingCoins() <= 0) return HEAD;
		return c.items.isEmpty() ? GOOD : BAD;
	}

	/**
	 * The detail pane of a session: times, earnings, what it was earned from (as in the big box)
	 * and the sack check. {@code title} is the first line; corpses as set.
	 */
	public static List<Line> lines(Session s, String title, Breakdown.Corpses corpses) {
		List<Line> out = new ArrayList<>();
		double coins = Tracker.net(s.coins, s.breakdown, corpses);
		if (needsTag(s)) out.add(Line.of("⚠ Bu session'a etiket koymadın. Aşağıdan \"Etiket koy!\"a bas.", WARN));
		out.add(Line.of(title, HEAD));
		out.add(new Line("Yöntem: " + (s.tag != null && !s.tag.isEmpty() ? "§d" + s.tag : "§7etiket yok (Etiket butonu)"), "", TEXT, TEXT));
		out.add(new Line(fiestaText(s), "", TEXT, TEXT, FIESTA_CLICK));
		out.add(Line.money("Kazanç", coins, GOOD));
		out.add(Line.money("Saatlik", Tracker.perHour(coins, s.ms), TEXT));
		out.add(Line.of("", TEXT));
		out.add(Line.of("Ne kazandım", HEAD));
		earned(out, s.breakdown, corpses);
		used(out, s.breakdown, corpses);
		out.add(Line.of("", TEXT));
		out.add(Line.of("Sack kontrolü (API)", HEAD));
		if (s.check == null) out.add(Line.of("  Kontrol yapılmadı (API anahtarı yoktu ya da Hypixel henüz güncellemedi).", MUTED));
		else out.addAll(checkLines(s.check));
		return out;
	}

	/** The detail pane of the ticked sessions together (newest first): their total and what it was earned from. */
	public static List<Line> sumLines(List<Session> list, Breakdown.Corpses corpses) {
		List<Line> out = new ArrayList<>();
		Sum sum = sumOf(list, corpses);
		out.add(Line.of("Seçilen " + list.size() + " session · " + Format.time(sum.ms()), HEAD));
		Breakdown bd = new Breakdown();
		Map<String, Integer> tagged = new LinkedHashMap<>();
		int fiesta = 0;
		for (Session s : list) {
			bd.plus(s.breakdown);
			tagged.merge(s.tag == null || s.tag.isEmpty() ? "§7etiketsiz" : "§d" + s.tag, 1, Integer::sum);
			if (isFiesta(s)) fiesta++;
		}
		tagged.forEach((t, n) -> out.add(Line.of("Yöntem: " + t + "§r" + (tagged.size() > 1 ? " (" + n + ")" : ""), TEXT)));
		out.add(Line.of("Fiesta: " + (fiesta == 0 ? "§7Hayır" : fiesta == list.size() ? "§6Evet" : "§6" + fiesta + " session§7, diğerleri değil"), TEXT));
		out.add(Line.money("Kazanç", sum.coins(), GOOD));
		out.add(Line.money("Saatlik", sum.perHour(), TEXT));
		out.add(Line.of("", TEXT));
		out.add(Line.of("Ne kazandım (" + list.size() + " session birlikte)", HEAD));
		earned(out, bd, corpses);
		used(out, bd, corpses);
		return out;
	}

	/** The food and potions used and their cost; gray while it is not taken off. */
	private static void used(List<Line> out, Breakdown bd, Breakdown.Corpses corpses) {
		String text = bd.usedText();
		if (text == null) return;
		boolean off = corpses.food();
		out.add(off ? Line.kv("Yemek ve pot", "-" + Format.count(bd.usedCoins()), BAD)
			: new Line("Yemek ve pot (düşülmüyor)", "-" + Format.count(bd.usedCoins()), MUTED, MUTED));
		out.add(Line.of("  " + text, MUTED));
	}

	/** Categories with their rows, as in the big box; corpses as set. */
	private static void earned(List<Line> out, Breakdown raw, Breakdown.Corpses corpses) {
		Breakdown bd = raw.view(corpses);
		List<String> cats = bd.categories();
		if (cats.isEmpty()) out.add(Line.of("  Kazanç yok", MUTED));
		for (String cat : cats) {
			if (cat.equals(Breakdown.CORPSE)) {
				// Per corpse type, each with the keys taken off, like the big box.
				out.add(Line.money(cat, bd.total(cat) - bd.keyCoins, GOOD));
				for (Breakdown.CorpseGroup g : raw.corpseGroups(corpses)) {
					out.add(Line.money("  " + g.title(), g.coins(), GOOD));
					for (Map.Entry<String, Breakdown.Row> r : g.loot().rows(cat)) out.add(Line.of("    " + Breakdown.rowText(r.getKey(), r.getValue()), MUTED));
					if (g.loot().keyText() != null) out.add(Line.of("    " + g.loot().keyText(), BAD));
				}
				continue;
			}
			out.add(Line.money(cat, bd.total(cat), GOOD));
			for (Map.Entry<String, Breakdown.Row> r : bd.rows(cat)) out.add(Line.of("  " + Breakdown.rowText(r.getKey(), r.getValue()), MUTED));
		}
	}

	/** The detail pane's sack check part; the site shows the same lines. */
	static List<Line> checkLines(Check c) {
		List<Line> out = new ArrayList<>();
		out.add(Line.kv("Kontrol zamanı", clock(c.at), MUTED));
		out.add(Line.money("Mod saydı", c.modCoins, TEXT));
		if (c.items.isEmpty()) {
			out.add(Line.of("  ✔ Sack ile aynı (" + c.matched + " item tutuyor)", GOOD));
		} else {
			out.add(Line.kv("API'ye göre gerçek", "~" + Format.count(c.modCoins + c.diffCoins), TEXT));
			out.add(new Line("Fark (" + c.items.size() + " item, " + c.matched + " item tutuyor)",
				(c.diffCoins >= 0 ? "+" : "") + Format.count(c.diffCoins), BAD, BAD));
			handWarning(out, c);
			stashNote(out, c);
			fark(out, c);
		}
		if (c.essenceApi != null && c.essenceRead != null) {
			SackCheck.Essence e = new SackCheck.Essence(c.essenceApi, c.essenceRead);
			out.add(Line.of("  Fossil Essence: " + e.numbers(), MUTED));
			if (e.note() != null) out.add(Line.of("    " + e.note(), MUTED));
		}
		if (c.fixedCoins > 0) out.add(Line.of("  ✔ Düzelt ile eklendi: +" + Format.count(c.fixedCoins), GOOD));
		double m = c.missingCoins();
		double off = c.handOffCoins();
		if (m > 0) out.add(Line.of("  Düzelt ile +" + Format.count(m) + " eklenebilir"
			+ (off >= 1 ? " (elle konan " + Format.coins(off) + " çıkarıldı)." : "."), HEAD));
		return out;
	}

	/** Material stash pickups: a gray note, not a warning (Mito: they are mined, they count). */
	static void stashNote(List<Line> out, Check c) {
		if (c.stashFrom <= 0) return;
		String when = clock(c.stashFrom) + (c.stashTo > 0 && !clock(c.stashTo).equals(clock(c.stashFrom)) ? "–" + clock(c.stashTo) : "");
		out.add(Line.of("  Not: stash'ten sack'e " + Format.count(c.stashItems) + " item geçti (" + when + "), Fark'ta sayıldı.", MUTED));
	}

	/** Tells what was put into the sacks by hand without a sack message (Mito: say what and how many). */
	static void handWarning(List<Line> out, Check c) {
		if (c.hand != null && !c.hand.isEmpty()) {
			String when = c.handFrom > 0 ? " (" + clock(c.handFrom) + (c.handTo > 0 && !clock(c.handTo).equals(clock(c.handFrom)) ? "–" + clock(c.handTo) : "") + ")" : "";
			out.add(Line.of("  ⚠ Sack'e elle koydukların" + when + ":", HAND));
			StringBuilder b = new StringBuilder();
			int n = 0;
			for (Item h : c.hand) {
				if (n > 0) b.append(" · ");
				b.append(h.name).append(": ").append(Format.count(h.api));
				if (++n == 2) {
					out.add(Line.of("    " + b, HAND));
					b.setLength(0);
					n = 0;
				}
			}
			if (n > 0) out.add(Line.of("    " + b, HAND));
			out.add(Line.of("    Sack mesajında görünmediler (sunucu değişti), Fark'a", HAND));
			out.add(Line.of("    girmiş olabilirler. Çıkarmak için \"elle konmuş\" yazan aileye tıkla.", HAND));
		}
	}

	/**
	 * The Fark list grouped like "Ne kazandım": category (Gemstone, Dwarven Metal, Diğer, Ore…) →
	 * family with its net (Glacite + Enchanted Glacite) → its items. Netting is per family, so the
	 * family line is what Düzelt adds; a family that went down shows "mod fazla · çıkarılmaz". Biggest first.
	 */
	static void fark(List<Line> out, Check c) {
		Map<String, List<Item>> fams = new LinkedHashMap<>();
		for (Item i : c.items) fams.computeIfAbsent(i.family != null ? i.family : "?" + i.id, k -> new ArrayList<>()).add(i);
		Map<String, Double> net = new HashMap<>();
		Map<String, Double> catTotal = new HashMap<>();
		Map<String, List<String>> cats = new LinkedHashMap<>();
		for (Map.Entry<String, List<Item>> e : fams.entrySet()) {
			double v = 0;
			for (Item i : e.getValue()) v += (i.api - i.read) * i.value;
			net.put(e.getKey(), v);
			String cat = e.getKey().startsWith("?") ? Breakdown.OTHER : Breakdown.category(e.getKey());
			cats.computeIfAbsent(cat, k -> new ArrayList<>()).add(e.getKey());
			if (counted(c, e.getValue())) catTotal.merge(cat, Math.max(0, v - handOffCoins(c, e.getKey())), Double::sum);
		}
		List<String> catOrder = new ArrayList<>(cats.keySet());
		catOrder.sort((a, b) -> Double.compare(catTotal.getOrDefault(b, 0.0), catTotal.getOrDefault(a, 0.0)));
		for (String cat : catOrder) {
			double t = catTotal.getOrDefault(cat, 0.0);
			out.add(new Line("  " + cat, t > 0 ? "+" + Format.count(t) : "", CAT, CAT));
			List<String> famOrder = cats.get(cat);
			famOrder.sort((a, b) -> {
				boolean ua = counted(c, fams.get(a)), ub = counted(c, fams.get(b));
				if (ua != ub) return ua ? -1 : 1;
				return Double.compare(net.get(b), net.get(a));
			});
			for (String fam : famOrder) {
				List<Item> items = fams.get(fam);
				items.sort((a, b) -> Double.compare(a.value, b.value));
				boolean up = counted(c, items);
				double v = net.get(fam);
				String name = fam.startsWith("?") ? items.get(0).name : Breakdown.rowName(fam);
				List<Item> hand = toAdd(c, items) ? c.handOf(fam) : List.of();
				boolean done = up && !toAdd(c, items);
				boolean off = up && !hand.isEmpty() && c.handOff(fam);
				double handCoins = off ? handOffCoins(c, fam) : 0;
				String tag = !up || hand.isEmpty() ? "" : off ? " §6elle konan çıkarıldı · tıkla: geri al" : " §6elle konmuş · tıkla: çıkar";
				double shown = v - handCoins;
				String right = up ? (shown >= 0 ? "+" : "") + Format.coins(Math.max(0, shown)) + (done ? " ✔" : "") : "mod fazla · çıkarılmaz";
				out.add(new Line("    " + name + tag, right, TEXT, up ? GOOD : MUTED, up && !hand.isEmpty() ? fam : null));
				for (Item i : items) {
					long d = i.api - i.read;
					String unit = fam.startsWith("?") ? "" : Breakdown.unit(i.id, fam);
					String label = unit.isEmpty() ? i.name : unit;
					String worth = up ? " · " + (d >= 0 ? "+" : "") + Format.coins(d * i.value) : "";
					out.add(Line.of("      " + label + ": gerçek " + signed(i.api) + ", mod " + signed(i.read) + worth, MUTED));
				}
				if (off) {
					StringBuilder b = new StringBuilder();
					for (Item h : hand) b.append(b.length() > 0 ? ", " : "").append(Format.count(h.api)).append(' ').append(h.name);
					out.add(new Line("      − Elle konan: " + b, "−" + Format.coins(handCoins), HAND, HAND, fam));
				}
			}
		}
	}

	/** Coins the family's clicked-off hand-put items take off what Düzelt adds (up to the family's net). */
	static double handOffCoins(Check c, String fam) {
		if (!c.handOff(fam)) return 0;
		Map<String, Long> fm = new HashMap<>();
		if (c.missing != null) c.missing.forEach((id, n) -> {
			for (Item i : c.items) if (i.id.equals(id) && Check.famKey(i).equals(fam)) fm.put(id, n);
		});
		double raw = 0;
		for (Map.Entry<String, Long> e : fm.entrySet()) raw += e.getValue() * c.valueOf(e.getKey());
		double left = 0;
		for (Map.Entry<String, Long> e : c.withoutHand(fm).entrySet()) left += e.getValue() * c.valueOf(e.getKey());
		return raw - left;
	}

	/** Whether Düzelt adds this family or already added it (it went up; netted, so every item of it is in missing). */
	private static boolean counted(Check c, List<Item> items) {
		return toAdd(c, items) || added(c, items);
	}

	/** Düzelt still adds this family. */
	private static boolean toAdd(Check c, List<Item> items) {
		if (c.missing == null) return false;
		for (Item i : items) if (c.missing.containsKey(i.id)) return true;
		return false;
	}

	/**
	 * Düzelt already added this family. Checks fixed before v1.0.40 did not keep what was added:
	 * then every family that went up was added.
	 */
	private static boolean added(Check c, List<Item> items) {
		if (c.fixed != null && !c.fixed.isEmpty()) {
			for (Item i : items) if (c.fixed.containsKey(i.id)) return true;
			return false;
		}
		if (c.fixedCoins <= 0) return false;
		double v = 0;
		for (Item i : items) v += (i.api - i.read) * i.value;
		return v >= 1;
	}

	static String signed(long n) {
		return (n > 0 ? "+" : "") + Format.count(n);
	}
}
