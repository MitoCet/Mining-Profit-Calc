package com.mitocet.miningprofit;

import com.mitocet.miningprofit.KeyShare.Side;
import com.mitocet.miningprofit.KeyShare.Sync;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class KeyShareTest {
	private static final String CODE = "0123456789abcdef0123456789abcdef";
	private static final String OTHER = "ffffffffffffffffffffffffffffffff";
	private static final String KEY = "11111111-2222-3333-4444-555555555555";
	private static final String NEWER = "99999999-2222-3333-4444-555555555555";
	private static final long NOW = 10 * KeyCheck.DEV_KEY_MS;

	private static Side site(String state, String key, long at) {
		return KeyShare.side(new String[] {state, key == null ? "-" : KeyShare.hash(key), "" + at}, NOW);
	}

	private static Side mod(String key, long at, String bad, long removedAt) {
		return KeyShare.side(key, at, bad, removedAt, NOW);
	}

	@Test
	void readsMessages() {
		KeyShare.Message m = KeyShare.read(KeyShare.HEADER + "\n" + CODE + "\n" + KEY + "\n500");
		assertEquals(CODE, m.code());
		KeyShare.Key k = KeyShare.key(m.rest(), 1000);
		assertEquals(KEY, k.key());
		assertEquals(500, k.setAt());
		assertFalse(k.toString().contains(KEY));
		for (String odd : new String[] {"x", "9999", "-1"}) assertEquals(1000, KeyShare.key(new String[] {KEY, odd}, 1000).setAt());
		assertThrows(IllegalArgumentException.class, () -> KeyShare.key(new String[] {"not a key!"}, 1000));
		assertThrows(IllegalArgumentException.class, () -> KeyShare.read(KeyShare.HEADER + "\nshort"));
		assertThrows(IllegalArgumentException.class, () -> KeyShare.read(CODE));
	}

	@Test
	void missingKeyComesFromTheOtherSide() {
		assertEquals(Sync.TAKE, KeyShare.sync(site("ok", KEY, NOW - 9), mod(null, 0, null, 0)));
		assertEquals(Sync.GIVE, KeyShare.sync(site("none", null, 0), mod(KEY, NOW - 9, null, 0)));
		assertEquals(Sync.GIVE, KeyShare.sync(site("none", null, 0), mod(KEY, 0, null, 0))); // saved before times were kept
		assertEquals(Sync.SAME, KeyShare.sync(site("none", null, 0), mod(null, 0, null, 0)));
	}

	@Test
	void newerKeyWinsAndNeverBouncesBack() {
		assertEquals(Sync.TAKE, KeyShare.sync(site("ok", NEWER, NOW - 5), mod(KEY, NOW - 9, null, 0)));
		assertEquals(Sync.GIVE, KeyShare.sync(site("ok", KEY, NOW - 9), mod(NEWER, NOW - 5, null, 0)));
		assertEquals(Sync.SAME, KeyShare.sync(site("ok", KEY, NOW - 5), mod(KEY, NOW - 9, null, 0)));
	}

	@Test
	void workingKeyBeatsARefusedOrOldOne() {
		assertEquals(Sync.TAKE, KeyShare.sync(site("ok", KEY, NOW - 9), mod(NEWER, NOW - 5, NEWER, 0)));
		assertEquals(Sync.GIVE, KeyShare.sync(site("bad", NEWER, NOW - 5), mod(KEY, NOW - 9, null, 0)));
		assertEquals(Sync.GIVE, KeyShare.sync(site("old", NEWER, 5), mod(KEY, NOW - 9, null, 0)));
		assertEquals(Sync.SAME, KeyShare.sync(site("bad", NEWER, NOW - 5), mod(KEY, NOW - KeyCheck.DEV_KEY_MS, null, 0)));
		// Same key, only one side knows it was refused.
		assertEquals(Sync.SITE_REFUSED, KeyShare.sync(site("bad", KEY, 5), mod(KEY, 5, null, 0)));
		assertEquals(Sync.MOD_REFUSED, KeyShare.sync(site("ok", KEY, 5), mod(KEY, 5, KEY, 0)));
	}

	@Test
	void deletedKeyComesBackOnlyAsANewerOne() {
		assertEquals(Sync.SAME, KeyShare.sync(site("ok", KEY, NOW - 9), mod(null, 0, null, NOW - 5)));
		assertEquals(Sync.TAKE, KeyShare.sync(site("ok", NEWER, NOW - 2), mod(null, 0, null, NOW - 5)));
		assertEquals(Sync.SAME, KeyShare.sync(site("none", null, NOW - 5), mod(KEY, NOW - 9, null, 0)));
	}

	@Test
	void pairingNeedsThePlayersYes() {
		KeyShare s = new KeyShare();
		assertEquals("ok bitti", s.result(CODE, 0));
		int q = s.ask(CODE, 0);
		assertEquals(0, s.ask(OTHER, 1)); // one question at a time
		assertEquals("ok bekle", s.result(CODE, 1));
		assertEquals("ok bitti", s.result(OTHER, 1));
		assertEquals(CODE, s.answer(q, true, 2));
		assertEquals("ok eslesti", s.result(CODE, 3));
		assertNull(s.answer(q, true, 4));

		int no = s.ask(OTHER, 10);
		assertEquals(OTHER, s.answer(no, false, 11));
		assertEquals("ok hayir", s.result(OTHER, 12));

		int late = s.ask(CODE, 20);
		assertNull(s.answer(late, true, 20 + KeyShare.WAIT_MS));
		int next = s.ask(OTHER, 20 + KeyShare.WAIT_MS);
		assertNull(s.answer(late, true, 21 + KeyShare.WAIT_MS)); // the old question's button
		assertEquals(OTHER, s.answer(next, true, 21 + KeyShare.WAIT_MS));
	}

	@Test
	void siteKeyIsTriedOnceAndRefusedOneIsNotTaken() {
		KeyShare share = new KeyShare();
		Side site = site("ok", NEWER, NOW - 5), mod = mod(KEY, NOW - 9, null, 0);
		assertEquals(Sync.TAKE, share.decide(site, mod, NOW));
		assertTrue(share.startTry(site.hash()));
		assertFalse(share.startTry(site.hash()));
		assertEquals(Sync.SAME, share.decide(site, mod, NOW)); // being tried: not asked for again
		share.endTry(site.hash(), true, NOW);
		assertEquals(Sync.MOD_REFUSED, share.decide(site, mod, NOW + 10)); // the page learns it, the mod keeps its own
		assertEquals(Sync.GIVE, share.decide(site("bad", NEWER, NOW - 5), mod, NOW + 20)); // and then gets the mod's
		// Hypixel couldn't be asked: offered again.
		KeyShare again = new KeyShare();
		assertTrue(again.startTry(site.hash()));
		again.endTry(site.hash(), false, NOW);
		assertEquals(Sync.TAKE, again.decide(site, mod, NOW));
	}
}
