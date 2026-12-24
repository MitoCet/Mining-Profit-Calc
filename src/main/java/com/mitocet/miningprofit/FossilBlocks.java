package com.mitocet.miningprofit;

import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fossil Essence from the fossil blocks of one Glacite Mineshaft (Mito, 2026-12-24). The game only
 * shows it above the hotbar ("+8 Fossil Essence"), and that text does not change when the next
 * block gives the same amount, so counting the texts misses blocks. Instead the broken blocks are
 * counted and valued with the average of the amounts shown after a break: 43 blocks, 17 amounts
 * read, 112 in all = 43 × 112 / 17 = 283.
 *
 * The method is Surveyor's (ShaftTracker, Shaft and FossilYield, github.com/forenick/Surveyor,
 * LGPL-3.0). Pure logic, so it is tested without the game; {@link FossilWatch} sees the blocks.
 */
public final class FossilBlocks {
	/** What fossils are made of (wiki: quartz blocks, stairs and slabs). */
	public static final Set<String> BLOCKS = Set.of("quartz_block", "quartz_stairs", "quartz_slab");
	/** Anywhere in the text above the hotbar: "4,167/3,792   +8 Fossil Essence   811/919". */
	private static final Pattern SHOWN = Pattern.compile("(?:^|\\s)\\+([\\d,]+) Fossil Essence(?:\\s|$)");

	private int blocks;
	private int samples;
	private long shown;
	/** A block was broken and no amount was read since. */
	private boolean pending;
	private long counted;

	/** Another mineshaft (or any other world): starts over. */
	public void reset() {
		blocks = 0;
		samples = 0;
		shown = 0;
		pending = false;
		counted = 0;
	}

	/** Fossil blocks the player broke; returns the essence to count now. */
	public long onBreak(int count) {
		if (count <= 0) return 0;
		blocks += count;
		pending = true;
		return uncounted();
	}

	/**
	 * The text above the hotbar; returns the essence to count now. Only the first amount after a
	 * break is read, the game keeps sending the same one for a while.
	 */
	public long onActionBar(String text) {
		if (!pending) return 0;
		Matcher m = SHOWN.matcher(Tracker.strip(text));
		if (!m.find()) return 0;
		samples++;
		shown += Math.round(Tracker.number(m.group(1)));
		pending = false;
		return uncounted();
	}

	/** Essence of every block so far, less what was counted; an average that went down takes nothing back. */
	private long uncounted() {
		if (samples == 0) return 0;
		long add = Math.max(0, Math.round((double) blocks * shown / samples) - counted);
		counted += add;
		return add;
	}

	/** For the debug log. */
	@Override
	public String toString() {
		return blocks + " blocks, " + samples + " amounts read, " + shown + " shown, " + counted + " counted";
	}
}
