package com.mitocet.miningprofit;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.Set;

/** What is kept between game restarts: totals, the current session, box position and tab. */
public final class Config {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public double totalCoins;
	public long totalMs;
	public double sessionCoins;
	public long sessionMs;
	/** When the current session started (ms). */
	public long sessionStart;
	/** Every ended session (/kazanc gecmis); Toplam is their sum plus the current session. */
	public History history;
	/** The last API sack check of the session running now; saved with it when it ends. */
	public History.Check liveCheck;
	public int x = 4;
	public int y = 40;
	public float scale = 1f;
	public boolean sessionTab = true;
	/** Show the box also while no session runs (/kazanc goster, /kazanc gizle). */
	public boolean showStopped;
	/** Big box: earnings per category above the totals. Small box: only earned and per hour. */
	public boolean big;
	/** Categories opened in the big box. */
	public Set<String> open = new HashSet<>();
	/** Write what the mod reads to mining-profit-calc-debug.log (/kazanc kayit). */
	public boolean debugLog;
	/**
	 * Paid corpse types whose loot counts (/kazanc corpse), of Breakdown.PAID. null = saved before
	 * this was its own setting (until v1.0.60), when keyCost turned all of them on.
	 */
	public Set<String> paidCorpses;
	/** Take the corpse keys used off the earnings (/kazanc anahtar). Only the keys of the types in paidCorpses. */
	public boolean keyCost;
	/** Take what the mining food and potions used cost off the earnings (/kazanc yemek); they are recorded either way. */
	public boolean foodCost;
	/** Tell in a Vanguard mineshaft that the RNG Meter is full with no drop selected (/kazanc hatirlat meter). */
	public boolean remindMeter = true;
	/** Seconds with nothing earned after which the time stops (/kazanc bosta); 0 = never. */
	public int idleSeconds = 90;
	/** Hide [Sacks] messages from chat (/kazanc sackmesaj); the mod still reads them. */
	public boolean hideSackMessages;
	/** Hypixel API key for the sack check (/kazanc api). Stays only in this file on this computer. */
	public String apiKey;
	/** When the API key was saved (ms; 0 = unknown, saved before this was kept). A Development Key lasts 3 days. */
	public long apiKeySetAt;
	/** When the key was deleted by hand (/kazanc api sil), 0 = not: the site then brings back only a newer one. */
	public long apiKeyRemovedAt;
	/** Browsers paired with "Modla eşleştir" on the site: hashes of their codes (KeyShare), newest last. */
	public java.util.List<String> sitePairs;
	/** Sack check against the Hypixel API: base counts and what was read since. */
	public SackCheck sackCheck;
	/**
	 * Sack items the API shows but no sack message did (e.g. leaving a Mineshaft before the
	 * message came): false = added only with Düzelt in /kazanc gecmis, true = added on their own, and the
	 * API is checked ~3 min after a server change (Oto düzelt button in /kazanc gecmis).
	 */
	public boolean autoFix;
	/** On the first SkyBlock entry of a game, ask whether to download a newer jar (/kazanc update bildirim). */
	public boolean updateNotify = true;
	/** The forge plan's shopping list as the site copied it (/kazanc forge yukle); null = none. */
	public String listText;
	/** Whether the list box is shown on the left (/kazanc forge). Independent of earnings counting. */
	public boolean listVisible;
	/** Gemstone guide beside the Gemstones Sack (/kazanc gemrehber), on by default. */
	public boolean gemGuide = true;
	/** Where the player put the gem guide; null = default (above the sack menu, Mito 2026-12-04). */
	public Integer gemX;
	public Integer gemY;
	public float gemScale = 1f;
	/** Ways chosen in /kazanc satis: family -> way (SellPlan.choose); the others go the best way. */
	public java.util.Map<String, String> sellWays = new java.util.HashMap<>();
	/** The Bazaar tax (%) and 'Toplama kat' boxes of the site, for the sell screen's total (SellPlan.useSite); null = never told. */
	public Double siteTax;
	public java.util.Map<String, Boolean> siteTicks = new java.util.HashMap<>();
	/** Sack guide over an open sack (/kazanc satis rehber) and where the player put it, as for the gem guide. */
	public boolean sackGuide = true;
	public Integer sackX;
	public Integer sackY;
	public float sackScale = 1f;
	/** Glacite Mineshaft check (/kazanc mineshaft): tell on entering whether it is worth mining. */
	public boolean mineshaftNotify = true;
	/** Least Lapis corpses per mineshaft code as the site sent it (0 = always, -1 = never); null = default 1 for all. */
	public java.util.Map<String, Integer> mineshaftMin;
	/** Mining food and loadout reminders (/kazanc hatirlat, Reminder). */
	public boolean remindFood = true;
	public boolean remindLoadout = true;
	/** Names of the loadouts for mining a mineshaft and for finding one, as in "You equipped shaft mine!". */
	public String mineLoadout = "shaft mine";
	public String spawnLoadout = "shaft spawn";
	/** The last loadout equipped; null = not seen yet. */
	public String wornLoadout;
	/** What is left of each food or potion in ms (Reminder.saved); null = nothing known yet. */
	public java.util.Map<String, Long> effectsLeft;
	/** Frozen Corpse RNG Meter, milestone and selected drop for the site (RngMeter). */
	public RngMeter.State meter = new RngMeter.State();
	/** What was put into the forge for that plan (ShoppingList.Placed); null = nothing yet. */
	public ShoppingList.Placed listPlaced;
	/**
	 * The session the game ended when it was closed (or found unfinished after a crash), to tell
	 * about it and start a new session on the next join. null = nothing to tell.
	 */
	public Previous previous;
	public Breakdown sessionBreakdown;
	public Breakdown totalBreakdown;
	/**
	 * Which Coal fix ran (Coal counted so far valued again): 1 = v1.0.48 (Enchanted Charcoal route),
	 * 2 = only crafts from Enchanted Coal (Mito, 2026-11-29, later). 0 = none.
	 */
	public int coalFix;
	/** Old flag of fix 1 (v1.0.48); read into coalFix. */
	public boolean coalRevalued;

	public Set<String> paidCorpses() {
		return paidCorpses != null ? paidCorpses : keyCost ? Set.copyOf(Breakdown.PAID) : Set.of();
	}

	/** When a setting the site can change too was last changed (ms), by its name in HistorySync; the later change stays. */
	public java.util.Map<String, Long> setAt;

	public long setAt(String key) {
		return setAt == null ? 0 : setAt.getOrDefault(key, 0L);
	}

	public void changed(String key, long at) {
		if (setAt == null) setAt = new java.util.HashMap<>();
		setAt.put(key, at);
	}

	public void setKeyCost(boolean on, long at) {
		paidCorpses = new HashSet<>(paidCorpses()); // keep them on when they still followed the old single setting
		keyCost = on;
		changed("keys", at);
	}

	public void setFoodCost(boolean on, long at) {
		foodCost = on;
		changed("food", at);
	}

	public void setAutoFix(boolean on, long at) {
		autoFix = on;
		changed("autoFix", at);
	}

	/** Turns one paid corpse type on or off. */
	public void togglePaidCorpse(String type) {
		Set<String> s = new HashSet<>(paidCorpses());
		if (!s.remove(type)) s.add(type);
		paidCorpses = s;
	}

	/** Which corpses count, from both settings. */
	public Breakdown.Corpses corpses() {
		return new Breakdown.Corpses(paidCorpses(), keyCost, foodCost);
	}

	/** A session ended because the game was closed. */
	public static final class Previous {
		public double coins;
		public long ms;
		public long endedAt;
		/** Closed by a crash: found unfinished when the game started again. */
		public boolean crashed;
	}

	public static Config load(Path file) {
		try {
			if (Files.exists(file)) {
				Config c = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), Config.class);
				if (c != null) return c;
			}
		} catch (Exception e) {
			MiningProfitClient.LOG.warn("Could not read {}", file, e);
			// Keep the unreadable file: the next save would write over the whole history.
			try {
				Files.copy(file, file.resolveSibling(file.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
			} catch (Exception e2) {
				MiningProfitClient.LOG.warn("Could not keep a copy of {}", file, e2);
			}
		}
		return new Config();
	}

	/** Written to a temporary file first, so a crash while saving never leaves half a file (the history is in it). */
	public void save(Path file) {
		try {
			writeSafely(file, GSON.toJson(this));
		} catch (Exception e) {
			MiningProfitClient.LOG.warn("Could not write {}", file, e);
		}
	}

	/** Through a temporary file, so the old one stays whole until the new one is; also for the kept prices. */
	static void writeSafely(Path file, String json) throws IOException {
		Files.createDirectories(file.getParent());
		Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
		Files.writeString(tmp, json, StandardCharsets.UTF_8);
		try {
			Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException e) {
			// The file is held open by something (Windows): write it directly, as before.
			Files.writeString(file, json, StandardCharsets.UTF_8);
			Files.deleteIfExists(tmp);
		}
	}
}
