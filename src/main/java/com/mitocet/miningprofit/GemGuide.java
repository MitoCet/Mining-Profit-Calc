package com.mitocet.miningprofit;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What to do with the gems in the Gemstones Sack: craft up to Fine or Flawless and sell at the Bazaar or the NPC,
 * the same way as the site's 'Elimdeki gemstone'lar' (gemPlan in js/app.js): gems only craft upward (80 of a tier
 * make one of the next), the better of Fine and Flawless is picked by what the held amounts earn (exact tie ->
 * Flawless when at least one gets made, Mito 2026-12-04), and Rough/Flawed left over below one Fine are not
 * counted (their prices don't hold on a large sale). Pure, so it is tested without the game.
 *
 * The sack menu is read like SkyHanni's SackApi (Gemstones Sack, item "Ruby Gemstones", lore " Rough: 78,999 (78,999)",
 * filter " ▶ Rough" with " Amount: N"); patterns adapted from SkyHanni, LGPL-2.1, github.com/hannibal002/SkyHanni.
 */
public final class GemGuide {
	private GemGuide() {}

	public static final String MENU = "Gemstones Sack";
	static final int STEP = 80;
	/** The ways to choose from in /kazanc satis. */
	static final String FINE = "fine";
	static final String FLAWLESS = "flawless";

	// SkyHanni SackApi gemstone.name.colorless / gemstone.count.colorless / gemstone.filter.colorless (LGPL-2.1).
	private static final Pattern NAME = Pattern.compile("^(?:. )?(?:(?:Rough|Flawed|Fine) )?(\\S+) Gemstones?$");
	private static final Pattern COUNT = Pattern.compile("^ *([A-Za-z]+): (\\d[\\d.,]*[kKmM]?)(?: \\([\\d.,]+[kKmM]?\\))?$");
	private static final Pattern FILTER = Pattern.compile("^ *▶ (.+)$");

	public static boolean isMenu(String title) {
		return Tracker.strip(title).trim().startsWith(MENU);
	}

	/** Rough, Flawed and Fine of one gem in the sack. type = RUBY, name = Ruby. */
	public record Held(String type, String name, long rough, long flawed, long fine) {
		boolean any() {
			return rough > 0 || flawed > 0 || fine > 0;
		}
	}

	/** The sack's quality filter (Rough/Flawed/Fine) from an item's lore, or null for no filter / not the filter item. */
	public static String filter(List<String> lore) {
		for (String raw : lore) {
			Matcher m = FILTER.matcher(Tracker.strip(raw));
			if (m.matches()) {
				String q = m.group(1).trim();
				return q.equals("Rough") || q.equals("Flawed") || q.equals("Fine") ? q : null;
			}
		}
		return null;
	}

	/** One gem item of the sack menu, or null when it is not one. filter = the menu's quality filter (for "Amount:"). */
	public static Held parse(String itemName, List<String> lore, String filter) {
		Matcher n = NAME.matcher(Tracker.strip(itemName).trim());
		if (!n.matches()) return null;
		String name = n.group(1);
		long[] q = new long[3];
		boolean found = false;
		for (String raw : lore) {
			Matcher m = COUNT.matcher(Tracker.strip(raw));
			if (!m.matches()) continue;
			String quality = m.group(1).equals("Amount") ? filter : m.group(1);
			int i = quality == null ? -1 : switch (quality) {
				case "Rough" -> 0;
				case "Flawed" -> 1;
				case "Fine" -> 2;
				default -> -1;
			};
			if (i < 0) continue;
			q[i] = amount(m.group(2));
			found = true;
		}
		if (!found) return null;
		return new Held(name.toUpperCase(Locale.ROOT), name, q[0], q[1], q[2]);
	}

	static long amount(String s) {
		String t = s.replace(",", "");
		double mul = 1;
		char last = Character.toLowerCase(t.charAt(t.length() - 1));
		if (last == 'k') mul = 1e3;
		else if (last == 'm') mul = 1e6;
		if (mul > 1) t = t.substring(0, t.length() - 1);
		try {
			return Math.round(Double.parseDouble(t) * mul);
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	/**
	 * The plan for one gem. flawless = target is Flawless (else Fine). made = crafted Flawed, Fine, Flawless;
	 * sellFine/sellFlawless = what is sold; leftRough/leftFlawed stay (not counted); shortFine = Fine still
	 * missing for one Flawless when Flawless pays more but cannot be made; npc = the target tier sells to the NPC;
	 * mine = the tier the player chose in /kazanc satis.
	 */
	public record Plan(Held held, boolean flawless, long madeFlawed, long madeFine, long madeFlawless, long sellFine,
		long sellFlawless, long leftRough, long leftFlawed, long shortFine, boolean npc, boolean noPrice, double total, boolean mine) {}

	public static Plan plan(Held h, Prices.GemSale s) {
		return plan(h, s, null);
	}

	/** {@code way}: FINE or FLAWLESS as chosen in /kazanc satis; null, or too few gems for it: the better one. */
	public static Plan plan(Held h, Prices.GemSale s, String way) {
		long madeFlawed = h.rough / STEP;
		long leftRough = h.rough % STEP;
		long flawed = h.flawed + madeFlawed;
		long madeFine = flawed / STEP;
		long leftFlawed = flawed % STEP;
		long fine = h.fine + madeFine;
		double vf = s == null ? Double.NaN : s.fine();
		double vl = s == null ? Double.NaN : s.flawless();
		boolean hasF = !Double.isNaN(vf), hasL = !Double.isNaN(vl);
		long madeFlawless = fine / STEP;
		long leftFine = fine % STEP;
		double fineTotal = hasF ? fine * vf : 0;
		double flawlessTotal = (hasL ? madeFlawless * vl : 0) + (hasF ? leftFine * vf : 0);
		// By price alone (one Flawless against the 80 Fine it is made from), equal -> Flawless.
		boolean flawlessPays = hasL && (!hasF || vl > vf * STEP || same(vl, vf * STEP));
		boolean toFlawless;
		if (!hasL) toFlawless = false;
		else if (!hasF) toFlawless = true;
		else if (same(flawlessTotal, fineTotal)) toFlawless = madeFlawless > 0;
		else toFlawless = flawlessTotal > fineTotal;
		boolean mine = FLAWLESS.equals(way) && hasL && madeFlawless > 0 || FINE.equals(way) && hasF && fine > 0;
		if (mine) toFlawless = way.equals(FLAWLESS);
		long shortFine = flawlessPays && !toFlawless && fine < STEP ? STEP - fine : 0;
		boolean npc = s != null && (toFlawless ? s.flawlessNpc() : s.fineNpc());
		if (toFlawless) {
			return new Plan(h, true, madeFlawed, madeFine, madeFlawless, leftFine, madeFlawless, leftRough, leftFlawed, 0, npc,
				s == null || !hasF && leftFine > 0, flawlessTotal, mine);
		}
		return new Plan(h, false, madeFlawed, madeFine, 0, fine, 0, leftRough, leftFlawed, shortFine, npc, !hasF, fineTotal, mine);
	}

	/** Coin amounts the same up to float rounding (equal NPC prices give an exact tie), as the site's sameCoins. */
	static boolean same(double a, double b) {
		return Math.abs(a - b) <= Math.max(Math.abs(a), Math.abs(b)) * 1e-9;
	}

	/** Plans for every held gem, most coins first. */
	public static List<Plan> plans(List<Held> held, java.util.function.Function<String, Prices.GemSale> sales) {
		return plans(held, sales, (type) -> null);
	}

	/** {@code ways}: gem type -> the chosen way (see plan). */
	public static List<Plan> plans(List<Held> held, java.util.function.Function<String, Prices.GemSale> sales, java.util.function.Function<String, String> ways) {
		List<Plan> out = new ArrayList<>();
		for (Held h : held) if (h.any()) out.add(plan(h, sales.apply(h.type), ways.apply(h.type)));
		out.sort(Comparator.comparingDouble(Plan::total).reversed().thenComparing((p) -> p.held.name));
		return out;
	}

	/** First line after the gem's name: target tier and where to sell. */
	public static String head(Plan p) {
		if (p.noPrice() && p.total() == 0) return "fiyat yok";
		if (!p.flawless() && p.sellFine() == 0) return "Fine'a yetmiyor";
		String where = p.npc() ? "§eNPC§f" : "Bazaar";
		String tier = p.flawless() ? "Flawless'a" : "Fine'a";
		if (p.shortFine() > 0) tier += " (Flawless'a " + Format.count(p.shortFine()) + " Fine eksik)";
		return "→ " + tier + " · " + where + (p.mine() ? " §e(senin seçimin)" : "");
	}

	/** Second line: what to craft, what to sell, what stays. */
	public static String detail(Plan p) {
		List<String> parts = new ArrayList<>();
		List<String> craft = new ArrayList<>();
		if (p.madeFlawed() > 0) craft.add(Format.count(p.madeFlawed()) + " Flawed");
		if (p.madeFine() > 0) craft.add(Format.count(p.madeFine()) + " Fine");
		if (p.madeFlawless() > 0) craft.add(Format.count(p.madeFlawless()) + " Flawless");
		if (!craft.isEmpty()) parts.add("Craftla: " + String.join(", ", craft));
		List<String> sell = new ArrayList<>();
		if (p.sellFlawless() > 0) sell.add(Format.count(p.sellFlawless()) + " Flawless");
		if (p.sellFine() > 0) sell.add(Format.count(p.sellFine()) + " Fine");
		if (!sell.isEmpty()) parts.add("Sat: " + String.join(", ", sell));
		List<String> left = new ArrayList<>();
		if (p.leftRough() > 0) left.add(Format.count(p.leftRough()) + " Rough");
		if (p.leftFlawed() > 0) left.add(Format.count(p.leftFlawed()) + " Flawed");
		if (!left.isEmpty()) parts.add("Kalan: " + String.join(", ", left));
		return String.join(" · ", parts);
	}

	/** Chat command a row runs: Hypixel's recipe search shows every tier of the gem (SkyHanni HypixelCommands.recipe). */
	public static String command(Plan p) {
		return "recipe " + p.held().name().toLowerCase(Locale.ROOT);
	}

	/** Name colour of each gem, as Hypixel colours them. */
	public static String color(String type) {
		return switch (type) {
			case "RUBY" -> "§c";
			case "AMBER" -> "§6";
			case "SAPPHIRE" -> "§b";
			case "JADE" -> "§a";
			case "AMETHYST" -> "§5";
			case "TOPAZ" -> "§e";
			case "JASPER" -> "§d";
			case "OPAL" -> "§f";
			case "ONYX" -> "§8";
			case "AQUAMARINE" -> "§3";
			case "CITRINE" -> "§4";
			case "PERIDOT" -> "§2";
			default -> "§f";
		};
	}
}
