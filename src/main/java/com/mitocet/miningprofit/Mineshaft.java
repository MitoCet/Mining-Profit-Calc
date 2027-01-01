package com.mitocet.miningprofit;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Glacite Mineshaft check (Mito, 2026-12-04): on entering a mineshaft, its type is read from the
 * scoreboard (TUNG_1, RUBY_C…) and its Lapis corpses from the tab list's Frozen Corpses widget;
 * the player is told whether it is worth mining by the least Lapis corpse count set per type on
 * the site's Mineshaft tab, per type (RUBY covers RUBY_1, RUBY_2, RUBY_C). Pure logic, so it is tested without the game.
 *
 * How the type and the corpses are read follows SkyHanni (MineshaftDetection: the scoreboard line
 * holding the type code; CorpseFinder: tab widget lines " Lapis: NOT LOOTED"), SkyHanni is
 * LGPL-2.1, https://github.com/hannibal002/SkyHanni. The list of types is from the wiki
 * (hypixelskyblock.minecraft.wiki/w/Glacite_Mineshafts).
 */
public final class Mineshaft {
	private Mineshaft() {}

	/** Least Lapis corpses: 0 = always worth it, NEVER = never. */
	public static final int NEVER = -1;
	/** Used for a type the site sent nothing for: never worth it until Mito sets a number (Mito, 2026-12-04). */
	public static final int DEFAULT_MIN = NEVER;
	/** First line of the text the site sends (button or clipboard). */
	public static final String HEADER = "MPC-MINESHAFT 1";

	/** Every mineshaft on the wiki (29), code → name. */
	public static final Map<String, String> NAMES = new LinkedHashMap<>();
	static {
		String[][] all = {
			{ "TITA_1", "Titanium" }, { "TUNG_1", "Tungsten" }, { "UMBE_1", "Umber" },
			{ "JADE_1", "Jade" }, { "AMBE_1", "Amber" }, { "TOPA_1", "Topaz" }, { "SAPP_1", "Sapphire" },
			{ "AMET_1", "Amethyst" }, { "JASP_1", "Jasper" }, { "JASP_C", "Jasper Crystal" },
			{ "RUBY_1", "Ruby 1" }, { "RUBY_2", "Ruby 2" }, { "RUBY_C", "Ruby Crystal" },
			{ "OPAL_1", "Opal" }, { "OPAL_C", "Opal Crystal" },
			{ "ONYX_1", "Onyx 1" }, { "ONYX_2", "Onyx 2" }, { "ONYX_C", "Onyx Crystal" },
			{ "PERI_1", "Peridot 1" }, { "PERI_2", "Peridot 2" }, { "PERI_C", "Peridot Crystal" },
			{ "CITR_1", "Citrine 1" }, { "CITR_2", "Citrine 2" }, { "CITR_C", "Citrine Crystal" },
			{ "AQUA_1", "Aquamarine 1" }, { "AQUA_2", "Aquamarine 2" }, { "AQUA_C", "Aquamarine Crystal" },
			{ "FAIR_1", "Vanguard" }, { "LITT_L", "Littlefoot's Den" },
		};
		for (String[] a : all) NAMES.put(a[0], a[1]);
	}

	/** Gemstone types as the site lists them (Mito, 2026-12-04: only gemstones, set per gemstone, not per variant); other shafts are never worth it. */
	public static final Map<String, String> TYPES = new LinkedHashMap<>();
	static {
		String[][] all = {
			{ "JADE", "Jade" }, { "AMBE", "Amber" },
			{ "TOPA", "Topaz" }, { "SAPP", "Sapphire" }, { "AMET", "Amethyst" }, { "JASP", "Jasper" }, { "RUBY", "Ruby" },
			{ "OPAL", "Opal" }, { "ONYX", "Onyx" }, { "PERI", "Peridot" }, { "CITR", "Citrine" }, { "AQUA", "Aquamarine" },
		};
		for (String[] a : all) TYPES.put(a[0], a[1]);
	}

	private static final Pattern CODE = Pattern.compile("[A-Z]{4}_[0-9A-Z]");
	/** A key the site sends: a type (RUBY) or, from older copies, one variant (RUBY_C). */
	private static final Pattern KEY = Pattern.compile("[A-Z]{4}(?:_[0-9A-Z])?");
	private static final Pattern COLOR = Pattern.compile("§.");
	/** A Frozen Corpses tab line, e.g. " Lapis: NOT LOOTED" (SkyHanni CorpseFinder). */
	private static final Pattern CORPSE = Pattern.compile("\\s*(\\w+): (?:NOT )?LOOTED\\s*");

	private static String prefix(String code) {
		return code.substring(0, 4);
	}

	private static boolean knownPrefix(String code) {
		for (String k : NAMES.keySet()) if (k.startsWith(prefix(code))) return true;
		return false;
	}

	/** The mineshaft code in the sidebar lines, or null when not in a mineshaft. */
	public static String codeFromSidebar(List<String> lines) {
		for (String line : lines) {
			for (String word : COLOR.matcher(line).replaceAll("").trim().split("\\s+")) {
				if (CODE.matcher(word).matches() && knownPrefix(word)) return word;
			}
		}
		return null;
	}

	/** Name to show; a variant the wiki doesn't list (SkyHanni has e.g. TOPA_2) gets its type's name and number. */
	public static String name(String code) {
		String n = NAMES.get(code);
		if (n != null) return n;
		for (Map.Entry<String, String> e : NAMES.entrySet()) {
			if (e.getKey().startsWith(prefix(code))) return e.getValue().replaceAll(" [0-9]$", "") + " " + code.substring(5);
		}
		return code;
	}

	/** Least Lapis corpses for this code: its type's value (RUBY for RUBY_C), else its own, else the type's _1, else the default. */
	public static int min(Map<String, Integer> mins, String code) {
		if (mins != null) {
			Integer v = mins.get(prefix(code));
			if (v != null) return v;
			v = mins.get(code);
			if (v != null) return v;
			for (Map.Entry<String, Integer> e : mins.entrySet()) {
				if (e.getKey().startsWith(prefix(code)) && e.getKey().endsWith("_1")) return e.getValue();
			}
		}
		return DEFAULT_MIN;
	}

	public static boolean worth(int lapis, int min) {
		return min != NEVER && lapis >= min;
	}

	/** Corpses in the tab list: Lapis ones and all of them (-1 all = widget not shown). */
	public record Count(int lapis, int all) {}

	public static Count count(List<String> tabLines) {
		int lapis = 0, all = 0;
		for (String raw : tabLines) {
			var m = CORPSE.matcher(COLOR.matcher(raw).replaceAll(""));
			if (!m.matches()) continue;
			all++;
			if (m.group(1).equals("Lapis")) lapis++;
		}
		return new Count(lapis, all);
	}

	/** A Vanguard corpse line of the widget that is not looted yet. */
	private static final Pattern VANGUARD = Pattern.compile("\\s*Vanguard: NOT LOOTED\\s*");

	/** A Vanguard corpse still waits in this mineshaft (tab list). */
	public static boolean vanguardWaits(List<String> tabLines) {
		for (String raw : tabLines) if (VANGUARD.matcher(COLOR.matcher(raw).replaceAll("")).matches()) return true;
		return false;
	}

	/**
	 * Reads what the site sent: HEADER, then one "CODE=n" per line (n = 0 always, -1 never).
	 * Throws IllegalArgumentException with a Turkish message when it is not that text.
	 */
	public static Map<String, Integer> parse(String text) {
		if (text == null || !text.trim().startsWith(HEADER)) {
			throw new IllegalArgumentException("Panoda mineshaft ayarı yok. Sitede Mineshaft sekmesi → 'Mod için kopyala'ya bas, sonra tekrar dene.");
		}
		Map<String, Integer> out = new LinkedHashMap<>();
		for (String line : text.trim().split("\\R")) {
			line = line.trim();
			if (line.isEmpty() || line.startsWith(HEADER)) continue;
			int eq = line.indexOf('=');
			if (eq < 0) continue;
			String code = line.substring(0, eq).trim();
			if (!KEY.matcher(code).matches()) continue;
			try {
				int n = Integer.parseInt(line.substring(eq + 1).trim());
				if (n < NEVER || n > 10) continue;
				out.put(code, n);
			} catch (NumberFormatException e) {
				// skip a broken line
			}
		}
		if (out.isEmpty()) throw new IllegalArgumentException("Mineshaft ayarında hiç satır yok.");
		return out;
	}

	/** "en az 2", "en az 0", "ayar: değmez". */
	public static String minText(int min) {
		return min == NEVER ? "ayar: değmez" : "en az " + min;
	}

	/** The chat line (without the [Kazanç] prefix). all < 1 means the corpse widget was not seen. */
	public static String message(String code, Count c, int min) {
		String head = "Mineshaft: §e" + name(code) + " §7(" + code + ")§r · ";
		if (c.all() < 1) {
			return head + "§eLapis corpse sayısı okunamadı§r: tab listesinde 'Frozen Corpses' görünmüyor, tab ayarlarından o widget'ı aç. §7(" + minText(min) + ")";
		}
		boolean ok = worth(c.lapis(), min);
		return head + (ok ? "§aKazmaya değer" : "§cKazmaya değmez") + "§r, §9" + c.lapis() + " Lapis corpse§r §7("
			+ c.all() + " corpse'tan; " + minText(min) + ")";
	}

	/** The short line shown in the middle of the screen. */
	public static String banner(Count c, int min) {
		if (c.all() < 1) return "§eLapis corpse okunamadı";
		return (worth(c.lapis(), min) ? "§aKazmaya değer" : "§cKazmaya değmez") + " §f· §9" + c.lapis() + " Lapis";
	}

	/** Codes in wiki order, for the help text and tests. */
	public static List<String> codes() {
		return new ArrayList<>(NAMES.keySet());
	}
}
