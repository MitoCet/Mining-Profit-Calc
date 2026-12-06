package com.mitocet.miningprofit;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Is a Mining Fiesta on now (Mito, 2026-12-06: each session records whether it was during one)?
 * Since 2026-08-25 (0.27.1) the Fiesta lasts Cole's whole term when his Mining Fiesta perk is on,
 * or while Jerry's Perkpocalypse has rotated to it (wiki: Mining Fiesta). Any one of these says yes:
 * <ul>
 * <li>the tab list's Event widget: "Event: Mining Fiesta" with an " Ends In: …" line (the way
 * SkyHanni reads active tab list events: TabWidget.EVENT "Event: (?&lt;event&gt;.*)" and
 * ScoreboardPattern.eventTimeEndsPattern "\s+Ends In: (?&lt;time&gt;.*)"; SkyHanni,
 * github.com/hannibal002/SkyHanni, LGPL-2.1). " Starts In: …" means it has not started;</li>
 * <li>Hypixel's election resource (no API key): the mayor has the Mining Fiesta perk, or the
 * minister's perk is Mining Fiesta;</li>
 * <li>a Fiesta-only drop (Glossy Gemstone, Refined Mineral) was counted in the last {@link #DROP_MS}.</li>
 * </ul>
 * Pure logic, tested without the game.
 */
public final class Fiesta {
	public static final String URL = "https://api.hypixel.net/v2/resources/skyblock/election";
	/** How often the election is read again while in SkyBlock (a term ends at the election). */
	public static final long ELECTION_MS = 10 * 60_000L;
	/** A Fiesta drop counts as "Fiesta on" for this long. */
	public static final long DROP_MS = 10 * 60_000L;
	static final String NAME = "mining fiesta";

	private static final Pattern EVENT = Pattern.compile("^\\s*Event: (?<event>.*)$");
	private static final Pattern ENDS = Pattern.compile("^\\s+Ends In: (?<time>.*)$", Pattern.CASE_INSENSITIVE);
	private static final Pattern STARTS = Pattern.compile("^\\s+Starts In: (?<time>.*)$", Pattern.CASE_INSENSITIVE);

	/** Last tab list answer: TRUE on, FALSE the widget shows it is not on, null not shown. */
	public Boolean tab;
	/** From the election: who gives the Fiesta ("Cole (mayor)"), or null for none / not read. */
	public String election;
	/** When the election was last read (or tried); 0 = never. */
	public long electionAt;
	/** When a Fiesta drop was last counted; 0 = never. */
	public long dropAt;

	/**
	 * Reads the tab list (plain text lines). TRUE: "Event: Mining Fiesta" followed by " Ends In".
	 * FALSE: the Event widget is shown but the Fiesta is not running in it. null: no Event widget.
	 */
	public static Boolean fromTab(List<String> lines) {
		if (lines == null) return null;
		boolean widget = false;
		for (int i = 0; i < lines.size(); i++) {
			Matcher m = EVENT.matcher(lines.get(i));
			if (!m.matches()) continue;
			widget = true;
			if (!m.group("event").trim().toLowerCase(Locale.ROOT).contains(NAME)) continue;
			// The next timing line says whether it is running or still to come.
			for (int j = i + 1; j < lines.size() && j <= i + 3; j++) {
				String l = lines.get(j);
				if (ENDS.matcher(l).matches()) return true;
				if (STARTS.matcher(l).matches()) break;
				if (EVENT.matcher(l).matches()) break;
			}
		}
		return widget ? Boolean.FALSE : null;
	}

	/** Who gives a Mining Fiesta in the election resource ("Cole (mayor)", "Cole (minister)"), null = nobody. */
	public static String fromElection(String json) {
		JsonObject root = JsonParser.parseString(json).getAsJsonObject();
		if (root.has("success") && !root.get("success").getAsBoolean()) throw new IllegalStateException("success=false");
		JsonObject mayor = obj(root, "mayor");
		if (mayor == null) return null;
		JsonElement perks = mayor.get("perks");
		if (perks instanceof JsonArray a) {
			for (JsonElement p : a) {
				if (p.isJsonObject() && isFiesta(str(p.getAsJsonObject(), "name"))) return str(mayor, "name") + " (mayor)";
			}
		}
		JsonObject minister = obj(mayor, "minister");
		if (minister != null) {
			JsonObject perk = obj(minister, "perk");
			if (perk != null && isFiesta(str(perk, "name"))) return str(minister, "name") + " (minister)";
		}
		return null;
	}

	private static boolean isFiesta(String perk) {
		return perk != null && perk.trim().toLowerCase(Locale.ROOT).equals(NAME);
	}

	private static JsonObject obj(JsonObject o, String k) {
		JsonElement e = o.get(k);
		return e != null && e.isJsonObject() ? e.getAsJsonObject() : null;
	}

	private static String str(JsonObject o, String k) {
		JsonElement e = o.get(k);
		return e != null && e.isJsonPrimitive() ? e.getAsString() : "?";
	}

	/** Whether a Fiesta is on now, by any of the three. */
	public boolean active(long now) {
		return why(now) != null;
	}

	/** Why the Fiesta counts as on ("tab listesi", "Cole (mayor)", "Fiesta dropı"), null = off. */
	public String why(long now) {
		if (Boolean.TRUE.equals(tab)) return "tab listesi";
		if (election != null) return election;
		if (dropAt > 0 && now - dropAt < DROP_MS) return "Fiesta dropı";
		return null;
	}
}
