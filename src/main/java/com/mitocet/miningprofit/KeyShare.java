package com.mitocet.miningprofit;

import java.util.regex.Pattern;

/**
 * Hands the Hypixel API key between the site and the mod (Mito, 2026-12-23), over the local listener
 * ({@link MineshaftServer}), so a renewed key is typed in only one of them.
 *
 * Site to mod: the site posts its key, the mod saves it. Mod to site: the site only asks; the player is
 * asked in chat ([Ver] / [Verme]) and the key leaves the mod only after [Ver], once, and only to the
 * page that asked (it proves itself with the random code it made up when asking). So another program
 * on the computer can't read the key silently. The key is never logged or put in an address.
 */
public final class KeyShare {
	public static final String HEADER = "MPC-KEY 1";
	/** How long the question in chat stands, and how long a given key waits for the page. */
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

	private enum State { ASKED, GIVEN, REFUSED }

	private String code;
	private int id;
	private State state;
	private long until;
	private Key given;

	/** Body of the site's "Moda gönder": header, key, time it was entered. Throws with a message for the site. */
	public static Key parse(String text, long now) {
		String[] l = text.strip().split("\\R");
		if (l.length < 2 || !l[0].strip().equals(HEADER)) throw new IllegalArgumentException("Anahtar okunamadı.");
		String key = l[1].strip();
		if (!KEY.matcher(key).matches()) throw new IllegalArgumentException("Bu bir API anahtarına benzemiyor.");
		long at = 0;
		try {
			if (l.length > 2) at = Long.parseLong(l[2].strip());
		} catch (NumberFormatException e) {
			// unknown time
		}
		return new Key(key, at > 0 && at <= now ? at : now);
	}

	/** A page asks for the key. Returns the number of the question for the chat buttons, or 0 if refused (bad code, or another question is open). */
	public synchronized int ask(String askCode, long now) {
		if (askCode == null || !CODE.matcher(askCode.strip()).matches()) return 0;
		if (state == State.ASKED && now < until) return 0;
		code = askCode.strip();
		state = State.ASKED;
		until = now + WAIT_MS;
		given = null;
		return ++id;
	}

	/** The player clicked: key = [Ver], null = [Verme]. False when that question is over. */
	public synchronized boolean answer(int question, Key key, long now) {
		if (question != id || state != State.ASKED || now >= until) return false;
		state = key == null ? State.REFUSED : State.GIVEN;
		given = key;
		until = now + WAIT_MS;
		return true;
	}

	/** The page looks for its answer. The key is handed out once and then forgotten here. */
	public synchronized String take(String askCode, long now) {
		if (code == null || askCode == null || !code.equals(askCode.strip()) || now >= until) {
			if (now >= until) clear();
			return "ok bitti";
		}
		switch (state) {
			case ASKED:
				return "ok bekle";
			case REFUSED:
				clear();
				return "ok hayir";
			default:
				String answer = "ok anahtar\n" + given.key() + "\n" + given.setAt();
				clear();
				return answer;
		}
	}

	private void clear() {
		code = null;
		state = null;
		given = null;
		until = 0;
	}
}
