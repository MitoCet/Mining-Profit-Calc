package com.mitocet.miningprofit;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FiestaTest {
	@Test
	void tabRunning() {
		assertEquals(Boolean.TRUE, Fiesta.fromTab(List.of("Area: Dwarven Mines", "Event: Mining Fiesta", " Ends In: 4d 2h", "")));
	}

	@Test
	void tabStartsLaterOrOtherEvent() {
		assertEquals(Boolean.FALSE, Fiesta.fromTab(List.of("Event: Mining Fiesta", " Starts In: 52min")));
		assertEquals(Boolean.FALSE, Fiesta.fromTab(List.of("Event: Spooky Festival", " Ends In: 1h")));
	}

	@Test
	void tabWithoutEventWidget() {
		assertNull(Fiesta.fromTab(List.of("Area: Dwarven Mines", "Frozen Corpses:", " Lapis: NOT LOOTED")));
	}

	@Test
	void electionMayorPerk() {
		String json = "{\"success\":true,\"mayor\":{\"key\":\"mining\",\"name\":\"Cole\",\"perks\":[{\"name\":\"Mining Fiesta\",\"description\":\"x\"},{\"name\":\"Prospection\"}],"
			+ "\"minister\":{\"key\":\"farming\",\"name\":\"Finnegan\",\"perk\":{\"name\":\"Pelt-pocalypse\"}}}}";
		assertEquals("Cole (mayor)", Fiesta.fromElection(json));
	}

	@Test
	void electionMinisterPerk() {
		String json = "{\"success\":true,\"mayor\":{\"name\":\"Diana\",\"perks\":[{\"name\":\"Lucky!\"}],\"minister\":{\"name\":\"Cole\",\"perk\":{\"name\":\"Mining Fiesta\"}}}}";
		assertEquals("Cole (minister)", Fiesta.fromElection(json));
	}

	@Test
	void electionNoFiesta() {
		String json = "{\"success\":true,\"mayor\":{\"name\":\"Cole\",\"perks\":[{\"name\":\"Prospection\"}],\"minister\":{\"name\":\"Diana\",\"perk\":{\"name\":\"Lucky!\"}}}}";
		assertNull(Fiesta.fromElection(json));
	}

	@Test
	void anySourceTurnsItOn() {
		Fiesta f = new Fiesta();
		assertFalse(f.active(1000));
		f.dropAt = 1000;
		assertEquals("Fiesta dropı", f.why(1000 + 60_000));
		assertFalse(f.active(1000 + Fiesta.DROP_MS));
		f.election = "Cole (mayor)";
		assertEquals("Cole (mayor)", f.why(5_000_000));
		f.tab = true;
		assertEquals("tab listesi", f.why(5_000_000));
	}

	@Test
	void sessionShareMarkAndFilter() {
		History.Session s = new History.Session();
		s.ms = 100 * 60_000L;
		s.fiestaMs = 100 * 60_000L;
		assertEquals("Fiesta", History.fiestaMark(s));
		assertTrue(History.matchesFiesta(s, History.FIESTA_YES));
		s.fiestaMs = 40 * 60_000L;
		assertEquals("Fiesta %40", History.fiestaMark(s));
		assertTrue(History.matchesFiesta(s, History.FIESTA_NO));
		s.fiestaMs = 0;
		assertNull(History.fiestaMark(s));
		s.fiestaHand = true;
		assertEquals("Fiesta", History.fiestaMark(s));
		assertTrue(History.matchesFiesta(s, History.FIESTA_YES));
		assertTrue(History.matchesFiesta(s, null));
	}

	@Test
	void oldSessionUsesFiestaDrops() {
		History.Session s = new History.Session();
		s.ms = 60 * 60_000L;
		assertEquals(-1, s.fiestaMs);
		assertFalse(History.isFiesta(s));
		s.breakdown.addCoins(Breakdown.FIESTA, "Glossy Gemstone", 5000);
		assertTrue(History.isFiesta(s));
	}

	@Test
	void oldConfigWithoutFieldLoadsAsUnknown() {
		History.Session s = new com.google.gson.Gson().fromJson("{\"start\":1,\"ms\":5}", History.Session.class);
		assertEquals(-1, s.fiestaMs);
		assertNull(s.fiestaHand);
	}

	@Test
	void sumWithFiestaFilter() {
		History h = new History();
		History.Session a = new History.Session();
		a.start = 1; a.ms = 3_600_000; a.coins = 100; a.fiestaMs = 3_600_000;
		History.Session b = new History.Session();
		b.start = 2; b.ms = 3_600_000; b.coins = 50; b.fiestaMs = 0;
		h.sessions.add(a);
		h.sessions.add(b);
		assertEquals(100, h.sum(null, History.FIESTA_YES, null, Breakdown.Corpses.LAPIS).coins(), 0.01);
		assertEquals(50, h.sum(null, History.FIESTA_NO, null, Breakdown.Corpses.LAPIS).coins(), 0.01);
		assertEquals(150, h.sum(null, null, null, Breakdown.Corpses.LAPIS).coins(), 0.01);
		h.nextFiestaFilter();
		assertEquals(History.FIESTA_YES, h.activeFiestaFilter());
		h.nextFiestaFilter();
		assertEquals(History.FIESTA_NO, h.activeFiestaFilter());
		h.nextFiestaFilter();
		assertNull(h.activeFiestaFilter());
	}
}
