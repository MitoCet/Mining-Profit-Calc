package com.mitocet.miningprofit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KeyShareTest {
	private static final String CODE = "0123456789abcdef0123456789abcdef";
	private static final String OTHER = "ffffffffffffffffffffffffffffffff";
	private static final KeyShare.Key KEY = new KeyShare.Key("11111111-2222-3333-4444-555555555555", 42);

	@Test
	void readsTheSitesKey() {
		KeyShare.Key k = KeyShare.parse(KeyShare.HEADER + "\n" + KEY.key() + "\n500", 1000);
		assertEquals(KEY.key(), k.key());
		assertEquals(500, k.setAt());
		// A missing, odd or future time counts from now.
		assertEquals(1000, KeyShare.parse(KeyShare.HEADER + "\n" + KEY.key(), 1000).setAt());
		assertEquals(1000, KeyShare.parse(KeyShare.HEADER + "\n" + KEY.key() + "\nx", 1000).setAt());
		assertEquals(1000, KeyShare.parse(KeyShare.HEADER + "\n" + KEY.key() + "\n9999", 1000).setAt());
		assertThrows(IllegalArgumentException.class, () -> KeyShare.parse(KEY.key(), 1000));
		assertThrows(IllegalArgumentException.class, () -> KeyShare.parse(KeyShare.HEADER + "\nnot a key!", 1000));
		assertFalse(k.toString().contains(k.key()));
	}

	@Test
	void givenOnceOnlyToThePageThatAsked() {
		KeyShare s = new KeyShare();
		int q = s.ask(CODE, 0);
		assertTrue(q > 0);
		assertEquals("ok bekle", s.take(CODE, 1));
		assertTrue(s.answer(q, KEY, 2));
		assertEquals("ok bitti", s.take(OTHER, 3));
		assertEquals("ok anahtar\n" + KEY.key() + "\n42", s.take(CODE, 4));
		assertEquals("ok bitti", s.take(CODE, 5));
		assertFalse(s.answer(q, KEY, 6));
	}

	@Test
	void refusedOrTooLate() {
		KeyShare s = new KeyShare();
		int q = s.ask(CODE, 0);
		assertTrue(s.answer(q, null, 1));
		assertEquals("ok hayir", s.take(CODE, 2));

		int late = s.ask(CODE, 10);
		assertFalse(s.answer(late, KEY, 10 + KeyShare.WAIT_MS));
		assertEquals("ok bitti", s.take(CODE, 10 + KeyShare.WAIT_MS));

		int given = s.ask(CODE, 0);
		assertTrue(s.answer(given, KEY, 1));
		assertEquals("ok bitti", s.take(CODE, 1 + KeyShare.WAIT_MS));
	}

	@Test
	void oneQuestionAtATime() {
		KeyShare s = new KeyShare();
		assertEquals(0, s.ask("short", 0));
		int q = s.ask(CODE, 0);
		assertEquals(0, s.ask(OTHER, 1));
		// The old question's button does nothing for a newer one.
		int next = s.ask(OTHER, KeyShare.WAIT_MS);
		assertTrue(next > 0);
		assertFalse(s.answer(q, KEY, KeyShare.WAIT_MS + 1));
		assertEquals("ok bekle", s.take(OTHER, KeyShare.WAIT_MS + 1));
	}
}
