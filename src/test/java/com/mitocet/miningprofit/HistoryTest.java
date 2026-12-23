package com.mitocet.miningprofit;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HistoryTest {
	private static final Prices PRICES = Prices.parse("""
		{"ts":1,"items":{
		 "TUNGSTEN":{"v":100,"fam":"TUNGSTEN","name":"Tungsten"},
		 "ROUGH_RUBY_GEM":{"v":5,"fam":"GEM_RUBY","name":"Rough Ruby Gemstone"}
		}}""");

	private static Tracker tracker() {
		return new Tracker(() -> PRICES);
	}

	/** Earns like a fix does (same bookkeeping as sack earnings), for a quick session. */
	private static History.Session session(Tracker t, long start, String id, double count) {
		t.start(start);
		t.addFix(PRICES.byId(id), count, true);
		History.Session r = t.record(start + 600_000);
		t.end(start + 600_000);
		return r;
	}

	@Test
	void totalIsTheSumAndDeletingTakesOut() {
		Tracker t = tracker();
		History h = new History();
		h.sessions.add(session(t, 1_000, "TUNGSTEN", 10));      // 1000
		h.sessions.add(session(t, 2_000_000, "ROUGH_RUBY_GEM", 40)); // 200
		assertEquals(1200, t.totalCoins, 1e-9);
		assertEquals(2, h.sessions.size());
		assertEquals(1_000, h.sessions.get(0).start);

		History.Session first = h.find(1_000);
		h.sessions.remove(first);
		t.remove(first);
		assertEquals(200, t.totalCoins, 1e-9);
		assertEquals(0, t.totalBreakdown.total(Breakdown.METAL), 1e-9);
		assertEquals(200, t.totalBreakdown.total(Breakdown.GEMSTONE), 1e-9);
		assertTrue(t.totalBreakdown.cats.get(Breakdown.METAL) == null);
	}

	@Test
	void savedBreakdownIsACopy() {
		Tracker t = tracker();
		History.Session r = session(t, 1_000, "TUNGSTEN", 10);
		t.start(5_000_000);
		t.addFix(PRICES.byId("TUNGSTEN"), 5, true);
		assertEquals(1000, r.breakdown.total(Breakdown.METAL), 1e-9);
		assertEquals(1000, r.coins, 1e-9);
	}

	@Test
	void resetKeepsOnlyTheRunningSession() {
		Tracker t = tracker();
		session(t, 1_000, "TUNGSTEN", 10);
		t.start(2_000_000);
		t.addFix(PRICES.byId("TUNGSTEN"), 3, true);
		t.resetTotal(2_100_000);
		assertEquals(300, t.totalCoins, 1e-9);
		assertEquals(300, t.totalBreakdown.total(Breakdown.METAL), 1e-9);
		// The running session ends later: deleting it leaves Toplam at 0, not below.
		History.Session r = t.record(2_200_000);
		t.end(2_200_000);
		t.remove(r);
		assertEquals(0, t.totalCoins, 1e-9);
	}

	@Test
	void checkAndFixGoToTheSession() {
		Tracker t = tracker();
		History.Session r = session(t, 1_000, "TUNGSTEN", 10);
		SackCheck.Result res = new SackCheck.Result(false,
			List.of(new SackCheck.Diff("TUNGSTEN", 14, 10), new SackCheck.Diff("ROUGH_RUBY_GEM", 0, 2)), 3);
		r.check = History.check(res, 1000, PRICES, 9_000);
		// Ruby went down: never taken off, so the Fark is what Düzelt adds.
		assertEquals(400, r.check.diffCoins, 1e-9);
		assertEquals(Map.of("TUNGSTEN", 4L), r.check.missing);
		assertEquals(400, r.check.missingCoins(), 1e-9);
		assertTrue(History.status(r.check).startsWith("⚠ sack farkı +"));

		t.addFixTo(r, PRICES.byId("TUNGSTEN"), 4, 100);
		r.check.fixedCoins = 400;
		r.check.missing.clear();
		assertEquals(1400, r.coins, 1e-9);
		assertEquals(1400, t.totalCoins, 1e-9);
		assertEquals("✔ düzeltildi (+400)", History.status(r.check));
		List<History.Line> lines = History.lines(r, "x", Breakdown.Corpses.LAPIS);
		assertTrue(lines.stream().anyMatch((l) -> l.text().contains("Düzelt ile eklendi")));
		assertTrue(lines.stream().anyMatch((l) -> l.text().contains("Tungsten: gerçek +14, mod +10")));
	}

	@Test
	void savedWithGson() {
		Tracker t = tracker();
		Config c = new Config();
		c.history = new History();
		c.history.sessions.add(session(t, 1_000, "TUNGSTEN", 10));
		com.google.gson.Gson g = new com.google.gson.Gson();
		Config back = g.fromJson(g.toJson(c), Config.class);
		assertEquals(1000, back.history.sessions.get(0).coins, 1e-9);
		assertEquals(1000, back.history.sessions.get(0).breakdown.total(Breakdown.METAL), 1e-9);
	}

	/**
	 * Mito's session of 14 Kas 00:23 (v1.0.33): the menu showed Fark +2,04M but Düzelt +14,38M. Netted
	 * per family both are ~7,59M: the Enchanted Glacite that a lost Supercraft message hid (+10,3M)
	 * minus the Glacite it used (-6,6M), and the 2 Flawless Onyx from corpse loot that stayed in the
	 * inventory are no longer a -5,7M difference.
	 */
	@Test
	void oldCheckIsNettedPerFamily() throws Exception {
		java.nio.file.Path dir = java.nio.file.Path.of("src/test/resources/history");
		Prices p = Prices.parse(java.nio.file.Files.readString(dir.resolve("eski-kontrol-fiyat.json")));
		History.Check c = new com.google.gson.Gson().fromJson(
			java.nio.file.Files.readString(dir.resolve("eski-kontrol.json")), History.Check.class);
		assertEquals(14_383_445, c.missingCoins(), 1);
		assertTrue(c.renet(p));
		assertEquals(c.diffCoins, c.missingCoins(), 0.001);
		assertEquals(7_594_482, c.diffCoins, 1);
		assertEquals(-229_863L, c.missing.get("GLACITE"));
		assertEquals(2_240L, c.missing.get("ENCHANTED_GLACITE"));
		// Onyx went down overall (the Flawless ones): not added, never taken off.
		assertTrue(!c.missing.containsKey("FLAWLESS_ONYX_GEM") && !c.missing.containsKey("FINE_ONYX_GEM"));
		// Düzelt adds one line per family, never negative counts.
		List<SackCheck.Fix> fixes = SackCheck.fixes(c.missing, p, id -> p.byId(id).value());
		double sum = 0;
		for (SackCheck.Fix f : fixes) {
			assertTrue(f.count() > 0);
			sum += f.coins();
		}
		assertEquals(c.diffCoins, sum, 1);
		// Done once.
		assertTrue(!c.renet(p));
	}

	@Test
	void farkIsGroupedByCategoryAndFamily() throws Exception {
		java.nio.file.Path dir = java.nio.file.Path.of("src/test/resources/history");
		Prices p = Prices.parse(java.nio.file.Files.readString(dir.resolve("eski-kontrol-fiyat.json")));
		History.Check c = new com.google.gson.Gson().fromJson(
			java.nio.file.Files.readString(dir.resolve("eski-kontrol.json")), History.Check.class);
		c.renet(p);
		c.fillFamilies(p);
		List<History.Line> out = new java.util.ArrayList<>();
		History.fark(out, c);
		List<String> text = new java.util.ArrayList<>();
		for (History.Line l : out) text.add(l.text().strip() + (l.right().isEmpty() ? "" : " | " + l.right()));
		// Categories first with their total, families with their net under them.
		int gem = -1, other = -1, glacite = -1, onyx = -1;
		for (int i = 0; i < text.size(); i++) {
			if (text.get(i).startsWith("Gemstone | +")) gem = i;
			if (text.get(i).startsWith("Diğer | ")) other = i;
			if (text.get(i).startsWith("Glacite | +3,69M")) glacite = i;
			if (text.get(i).equals("Onyx | mod fazla · çıkarılmaz")) onyx = i;
		}
		assertTrue(gem >= 0 && other > gem && glacite > other && onyx > gem && onyx < other, String.join("\n", text));
		assertTrue(text.get(glacite + 1).startsWith("Glacite: gerçek -6.540"), text.get(glacite + 1));
		assertTrue(text.get(glacite + 2).startsWith("Enchanted: gerçek +1.990"), text.get(glacite + 2));
		// Category totals add up to the Fark.
		double sum = 0;
		for (History.Line l : out) if (l.color() == History.CAT && !l.right().isEmpty()) sum += Double.parseDouble(l.right().replace(".", ""));
		assertEquals(c.diffCoins, sum, 3);
	}

	/** Mining method tags (Mito, 2026-11-29): filter + total/per hour of one method, rename, delete. */
	@Test
	void tagsFilterAndSum() {
		Tracker t = tracker();
		History h = new History();
		assertEquals(List.of("BP5 Gemstone → Mineshaft", "Dwarven Metals", "Coal mining"), h.tags);
		History.Session a = session(t, 1_000, "TUNGSTEN", 10);          // 1000, 10 min
		History.Session b = session(t, 2_000_000, "ROUGH_RUBY_GEM", 40); // 200, 10 min
		History.Session c = session(t, 4_000_000, "TUNGSTEN", 5);       // 500, 10 min
		h.sessions.addAll(List.of(a, b, c));
		for (History.Session x : h.sessions) x.ms = 600_000;
		a.tag = "Dwarven Metals";
		c.tag = "Dwarven Metals";
		b.tag = h.addTag("  bp5 gemstone →   mineshaft ");
		assertEquals("BP5 Gemstone → Mineshaft", b.tag);
		assertEquals(3, h.tags.size());

		History.Sum s = h.sum("Dwarven Metals", null, Breakdown.Corpses.LAPIS);
		assertEquals(1500, s.coins(), 1e-9);
		assertEquals(1_200_000, s.ms());
		assertEquals(2, s.count());
		assertEquals(4500, s.perHour(), 1e-6);
		assertEquals(1700, h.sum(null, null, Breakdown.Corpses.LAPIS).coins(), 1e-9);
		assertEquals(0, h.sum(History.UNTAGGED, null, Breakdown.Corpses.LAPIS).count());

		// The running session counts in its method's total.
		History.Session live = t.record(4_000_000);
		live.coins = 300;
		live.ms = 600_000;
		live.tag = "Dwarven Metals";
		assertEquals(1800, h.sum("Dwarven Metals", live, Breakdown.Corpses.LAPIS).coins(), 1e-9);

		h.filter = "Dwarven Metals";
		h.liveTag = "Dwarven Metals";
		assertTrue(h.renameTag("Dwarven Metals", "Metals"));
		assertEquals("Metals", a.tag);
		assertEquals("Metals", h.filter);
		assertEquals("Metals", h.liveTag);
		assertTrue(!h.renameTag("Metals", "coal MINING"));

		h.removeTag("Metals");
		assertEquals(3, h.sessions.size());
		assertEquals(null, a.tag);
		assertEquals(null, h.filter);
		assertEquals(null, h.liveTag);
		assertEquals(2, h.sum(History.UNTAGGED, null, Breakdown.Corpses.LAPIS).count());
		assertTrue(History.matches(null, History.UNTAGGED));
		assertTrue(!History.matches("Coal mining", History.UNTAGGED));
	}

	/** A config saved before tags gets the starting list; a list emptied by hand stays empty. */
	@Test
	void tagsFromOldConfig() {
		com.google.gson.Gson g = new com.google.gson.Gson();
		History old = g.fromJson("{\"sessions\":[{\"start\":5,\"coins\":10}]}", History.class);
		assertEquals(3, old.tags.size());
		assertEquals(null, old.sessions.get(0).tag);
		History empty = g.fromJson("{\"sessions\":[],\"tags\":[]}", History.class);
		assertEquals(0, empty.tags.size());
	}

	/** Tag reminder (Mito, 2026-12-19): only sessions saved untagged with it, until a tag or "Etiketsiz" is picked. */
	@Test
	void tagReminder() {
		History h = new History();
		History.Session a = new History.Session();
		a.start = 1;
		a.tagAsk = true;
		History.Session b = new History.Session();
		b.start = 2;
		b.tagAsk = true;
		History.Session old = new History.Session();
		old.start = 3;
		h.sessions.add(a);
		h.sessions.add(b);
		h.sessions.add(old);
		assertTrue(History.needsTag(a));
		assertTrue(!History.needsTag(old));
		assertTrue(!History.needsTag(null));
		assertEquals(b, h.newestNeedsTag());
		b.tag = "Coal mining";
		assertTrue(!History.needsTag(b));
		assertEquals(a, h.newestNeedsTag());
		a.tagAsk = false;
		assertEquals(null, h.newestNeedsTag());
		assertTrue(History.lines(b, "x", Breakdown.Corpses.LAPIS).get(0).text().equals("x"));
		b.tag = null;
		b.tagAsk = true;
		assertTrue(History.lines(b, "x", Breakdown.Corpses.LAPIS).get(0).text().startsWith("⚠"));
		History fromOld = new com.google.gson.Gson().fromJson("{\"sessions\":[{\"start\":5,\"coins\":10}]}", History.class);
		assertEquals(null, fromOld.newestNeedsTag());
	}
}
