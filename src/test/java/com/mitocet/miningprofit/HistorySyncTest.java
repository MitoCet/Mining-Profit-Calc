package com.mitocet.miningprofit;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The site's Geçmiş tab: what it gets, and whose change stays when both sides changed something. */
class HistorySyncTest {
	private final Config config = new Config();
	private final List<String> done = new ArrayList<>();
	private History.Session live;
	private boolean canFixLive = true;
	private final HistorySync sync = sync("/games/a");

	private HistorySync sync(String folder) {
		return new HistorySync(new HistorySync.Host() {
			public Config config() { return config; }
			public Prices prices() { return Prices.EMPTY; }
			public String game() { return "a"; }
			public History.Session live(long now) { return live; }
			public boolean running() { return live != null; }
			public boolean canCheck(History.Session s) { return s == null && live != null; }
			public void delete(History.Session s) { config.history.sessions.remove(s); }
			public boolean fix(History.Session s) { done.add("fix " + (s == null ? "live" : s.start)); return s != null || canFixLive; }
			public void check() { done.add("check"); }
			public void save() { }
		}, folder);
	}

	@BeforeEach
	void sessions() {
		config.history = new History();
		for (long start : new long[] {1000, 2000}) config.history.sessions.add(session(start));
	}

	private static History.Session session(long start) {
		History.Session s = new History.Session();
		s.start = start;
		s.end = start + 500;
		s.ms = 400;
		s.coins = 50;
		s.breakdown.addCoins(Breakdown.GEMSTONE, "Ruby", 50);
		return s;
	}

	private static JsonObject ask(HistorySync sync, String id, String rev, String ops, long now) {
		String a = sync.answer(HistorySync.HEADER + "\n{\"id\":\"" + id + "\",\"rev\":\"" + rev + "\",\"ops\":[" + ops + "]}", now);
		assertTrue(a.startsWith("ok\n"), a);
		return JsonParser.parseString(a.substring(3)).getAsJsonObject();
	}

	private String id() {
		return ask(sync, "", "", "", 1).get("id").getAsString();
	}

	/** Sends one change made at {@code at}; returns the reasons for what was not applied. */
	private String change(String fields, long at) {
		return ask(sync, id(), "", "{\"at\":" + at + "," + fields + "}", 100_000).get("skipped").toString();
	}

	@Test
	void sendsTheListOnlyWhenSomethingChanged() {
		JsonObject first = ask(sync, "", "", "", 1);
		assertEquals(2, first.getAsJsonArray("sessions").size());
		String id = first.get("id").getAsString(), rev = first.get("rev").getAsString();
		assertFalse(ask(sync, id, rev, "", 2).has("sessions"));
		config.history.sessions.get(0).setTag("X", 5);
		assertTrue(ask(sync, id, rev, "", 3).has("sessions"));
	}

	@Test
	void copiedGameFolderIsAnotherHistory() {
		String id = id();
		JsonObject b = ask(sync("/games/b"), id, "", "{\"at\":5,\"type\":\"delete\",\"starts\":[1000]}", 10);
		assertNotEquals(id, b.get("id").getAsString());
		assertFalse(b.get("took").getAsBoolean());
		assertEquals(2, config.history.sessions.size());
	}

	@Test
	void laterChangeStays() {
		config.history.find(1000).setTag("Oyun", 50);
		assertTrue(change("\"type\":\"tag\",\"start\":1000,\"value\":\"Site\"", 40).contains("oyundaki kaldı"));
		assertEquals("Oyun", config.history.find(1000).tag);
		assertEquals("[]", change("\"type\":\"tag\",\"start\":1000,\"value\":\"Site\"", 60));
		assertEquals("Site", config.history.find(1000).tag);
		assertTrue(config.history.tags.contains("Site"));
		assertEquals("[]", change("\"type\":\"tag\",\"start\":1000,\"value\":null", 70));
		assertNull(config.history.find(1000).tag);
		assertEquals("[]", change("\"type\":\"fiesta\",\"start\":1000,\"value\":true", 60));
		assertEquals(Boolean.TRUE, config.history.find(1000).fiestaHand);
	}

	@Test
	void deleteKeepsWhatTheGameChangedLater() {
		config.history.find(2000).setFiesta(true, 90);
		assertTrue(change("\"type\":\"delete\",\"starts\":[1000,2000,3000]", 80).contains("silinmedi"));
		assertNull(config.history.find(1000));
		assertNotNull(config.history.find(2000));
	}

	@Test
	void runningSessionIsFoundByItsStart() {
		live = session(9000);
		change("\"type\":\"tag\",\"start\":9000,\"value\":\"Site\"", 60);
		assertEquals("Site", config.history.liveTag);
		change("\"type\":\"check\",\"start\":9000", 99_000);
		change("\"type\":\"check\",\"start\":9000", 1000); // too old by now
		assertEquals(List.of("check"), done);
		// It ended before the change was sent: goes to the saved one.
		config.history.sessions.add(live);
		live = null;
		change("\"type\":\"tag\",\"start\":9000,\"value\":\"Sonra\"", 70);
		assertEquals("Sonra", config.history.find(9000).tag);
	}

	@Test
	void fixOnlyWhatThePageSaw() {
		History.Check c = new History.Check();
		c.at = 50;
		History.Item i = new History.Item();
		i.id = "X";
		i.name = "X";
		i.api = 3;
		i.value = 10;
		c.items.add(i);
		c.missing.put("X", 3L);
		config.history.find(1000).check = c;
		assertTrue(change("\"type\":\"fix\",\"start\":1000", 40).contains("yeniden kontrol"));
		assertEquals("[]", change("\"type\":\"fix\",\"start\":1000", 60));
		assertEquals(List.of("fix 1000"), done);
		c.missing.clear();
		change("\"type\":\"fix\",\"start\":1000", 60); // the answer was lost, sent again
		assertEquals(1, done.size());
	}

	@Test
	void settingsAndTags() {
		assertEquals("[]", change("\"type\":\"set\",\"key\":\"VANGUARD\",\"on\":true", 60));
		change("\"type\":\"set\",\"key\":\"VANGUARD\",\"on\":true", 60);
		assertTrue(config.paidCorpses().contains("VANGUARD"));
		config.setKeyCost(true, 90);
		assertTrue(change("\"type\":\"set\",\"key\":\"keys\",\"on\":false", 80).contains("oyundaki kaldı"));
		assertTrue(config.keyCost);
		config.history.find(1000).setTag("Coal mining", 90);
		assertTrue(change("\"type\":\"tagRemove\",\"name\":\"Coal mining\"", 80).contains("silinmedi"));
		change("\"type\":\"tagRename\",\"old\":\"Coal mining\",\"name\":\"Coal\"", 95);
		assertEquals("Coal", config.history.find(1000).tag);
	}

	@Test
	void unreadableChangeDoesNotHoldUpTheRest() {
		JsonObject a = ask(sync, id(), "", "{\"type\":\"tag\"},{\"at\":5,\"type\":\"delete\",\"starts\":[1000]}", 10);
		assertTrue(a.get("took").getAsBoolean());
		assertEquals(1, config.history.sessions.size());
		assertEquals("Mesaj okunamadı.", sync.answer("x", 1));
	}

	@Test
	void foodCostIsASettingOfBothSides() {
		config.history.find(1000).breakdown.addUsed("Filet O' Fortune", 1, 100_000);
		JsonObject a = ask(sync, "", "", "", 1);
		assertFalse(a.getAsJsonObject("set").get("food").getAsBoolean());
		assertTrue(a.get("sessions").toString().contains("\"used\":{\"Filet O' Fortune\":{\"coins\":100000.0,\"counts\":{\"\":1.0}}}"), a.toString());
		String rev = a.get("rev").getAsString();
		assertEquals("[]", change("\"type\":\"set\",\"key\":\"food\",\"on\":true", 40));
		assertTrue(config.foodCost);
		assertTrue(ask(sync, id(), rev, "", 50).has("sessions"));
	}
}
