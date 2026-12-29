package com.mitocet.miningprofit;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Pattern;

/**
 * Keeps the Hypixel API key the same on the site and in the mod (Mito, 2026-12-23: both ways, by
 * itself), over the local listener ({@link MineshaftServer}), so a renewed key is typed in only one.
 *
 * Pairing, once per browser: the site asks with a random code it made up, the player is asked in chat
 * ([Ver] / [Verme]), and after [Ver] the mod remembers the code's hash. Only a page that knows its code
 * gets anything from then on, so another program on the computer can't ask for the key silently.
 *
 * Then an open page says every few seconds how its key stands (a hash and a time, not the key), and
 * {@link #sync} decides who hands over: a working key beats a missing or refused one, else the newer
 * one wins. The mod tries the site's key at Hypixel before taking it. The key is never logged or put in an address.
 */
public final class KeyShare {
	public static final String HEADER = "MPC-KEY 1";
	/** How long the question in chat stands, and how long the answer waits for the page. */
	public static final long WAIT_MS = 60_000;
	private static final Pattern KEY = Pattern.compile("[A-Za-z0-9-]{8,64}");
	private static final Pattern CODE = Pattern.compile("[0-9a-f]{32}");

	/** setAt = when the key was first entered (ms), 0 = unknown; the 3 day warning counts from it. */
	public record Key(String key, long setAt) {
		/** Records print their fields; this one must not end up in a log. */
		@Override
		public String toString() {
			return "Key[****]";
		}
	}

	/** One side's key: at = when it was entered, or (without a key) when it was deleted by hand, 0 = unknown / never. */
	public record Side(String hash, long at, boolean refused, boolean old) {
		boolean usable() {
			return hash != null && !refused && !old;
		}

		/** This side's key should replace the other's. A key deleted by hand only comes back as a newer one. */
		boolean beats(Side o) {
			if (!usable()) return false;
			return o.usable() ? at > o.at : o.hash != null || at >= o.at;
		}
	}

	public enum Sync { SAME, TAKE, GIVE, SITE_REFUSED, MOD_REFUSED }

	/** What the page sent: its code and the lines after it. */
	public record Message(String code, String[] rest) {}

	private enum State { ASKED, YES, NO }

	private String code;
	private int id;
	private State state;
	private long until;

	/** The site's key that is being tried at Hypixel, and the last one refused there (hashes), before the mod takes it. */
	private String trying;
	private String refused;
	private long refusedAt;
	/** A refused key of the site isn't tried again for this long. */
	private static final long REFUSED_MS = 5 * 60_000L;

	/** {@link #sync}, also minding a site key being tried or refused just now. */
	public synchronized Sync decide(Side site, Side mod, long now) {
		if (site.hash != null && !site.refused && site.hash.equals(refused) && now - refusedAt < REFUSED_MS) return Sync.MOD_REFUSED;
		Sync s = sync(site, mod);
		return s == Sync.TAKE && site.hash.equals(trying) ? Sync.SAME : s;
	}

	/** The site's key arrived and is about to be tried; false while it already is. */
	public synchronized boolean startTry(String hash) {
		if (hash.equals(trying)) return false;
		trying = hash;
		return true;
	}

	public synchronized void endTry(String hash, boolean bad, long now) {
		if (hash.equals(trying)) trying = null;
		if (bad) {
			refused = hash;
			refusedAt = now;
		}
	}

	/** Header, code, then what the path needs. Throws with a message for the site. */
	public static Message read(String text) {
		String[] l = text.strip().split("\\R");
		if (l.length < 2 || !l[0].strip().equals(HEADER) || !CODE.matcher(l[1].strip()).matches()) {
			throw new IllegalArgumentException("Mesaj okunamadı.");
		}
		String[] rest = new String[l.length - 2];
		for (int i = 0; i < rest.length; i++) rest[i] = l[i + 2].strip();
		return new Message(l[1].strip(), rest);
	}

	/** Key and time lines. A missing, odd or future time counts from now. */
	public static Key key(String[] rest, long now) {
		if (rest.length < 1 || !KEY.matcher(rest[0]).matches()) throw new IllegalArgumentException("Bu bir API anahtarına benzemiyor.");
		long at = rest.length > 1 ? time(rest[1], now) : 0;
		return new Key(rest[0], at > 0 ? at : now);
	}

	/** State (ok, bad = refused by Hypixel, old = over 3 days, none), hash and time lines. */
	public static Side side(String[] rest, long now) {
		if (rest.length < 3) throw new IllegalArgumentException("Mesaj okunamadı.");
		return new Side(rest[0].equals("none") ? null : rest[1], time(rest[2], now), rest[0].equals("bad"), rest[0].equals("old"));
	}

	/** The mod's own side. bad = the key Hypixel last refused, or null. */
	public static Side side(String key, long setAt, String bad, long removedAt, long now) {
		if (key == null || key.isBlank()) return new Side(null, removedAt, false, false);
		return new Side(hash(key.trim()), setAt, key.trim().equals(bad), setAt > 0 && now - setAt >= KeyCheck.DEV_KEY_MS);
	}

	private static long time(String s, long now) {
		try {
			long t = Long.parseLong(s);
			return t > 0 && t <= now ? t : 0;
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	/** Who hands over its key: TAKE = the mod takes the site's, GIVE = the site gets the mod's. */
	public static Sync sync(Side site, Side mod) {
		if (site.hash != null && site.hash.equals(mod.hash)) {
			// The same key: whoever knows that Hypixel refused it tells the other.
			if (site.refused == mod.refused) return Sync.SAME;
			return site.refused ? Sync.SITE_REFUSED : Sync.MOD_REFUSED;
		}
		if (site.beats(mod)) return Sync.TAKE;
		return mod.beats(site) ? Sync.GIVE : Sync.SAME;
	}

	public static String hash(String s) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e); // every Java has SHA-256
		}
	}

	/** A page wants to pair. Returns the number of the question for the chat buttons, or 0 while another one is open. */
	public synchronized int ask(String askCode, long now) {
		if (state == State.ASKED && now < until) return 0;
		code = askCode;
		state = State.ASKED;
		until = now + WAIT_MS;
		return ++id;
	}

	/** The player clicked. Returns the page's code, or null when that question is over. */
	public synchronized String answer(int question, boolean yes, long now) {
		if (question != id || state != State.ASKED || now >= until) return null;
		state = yes ? State.YES : State.NO;
		until = now + WAIT_MS;
		return code;
	}

	/** The page looks for the player's answer. */
	public synchronized String result(String askCode, long now) {
		if (state == null || !askCode.equals(code) || now >= until) return "ok bitti";
		return switch (state) {
			case ASKED -> "ok bekle";
			case YES -> "ok eslesti";
			case NO -> "ok hayir";
		};
	}
}
