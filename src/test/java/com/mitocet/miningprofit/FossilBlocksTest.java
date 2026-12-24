package com.mitocet.miningprofit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The texts are the ones in Surveyor's FossilEssenceTest (github.com/forenick/Surveyor, LGPL-3.0). */
class FossilBlocksTest {
	private static final String FOUR = "§r§64,167/3,792     §d+4 Fossil Essence     §b811/919 §3400     §4120/132     ";
	private static final String EIGHT = "§r§64,167/3,792     §250,498/100k Drill Fuel     §d+8 Fossil Essence";
	private static final String NONE = "§r§63,822/3,447     §3+515.4 Combat (89%)     §b777/914 §3400     §4120/120     ";

	@Test
	void sameAmountAgainStillCounts() {
		FossilBlocks f = new FossilBlocks();
		long sum = 0;
		for (int i = 0; i < 5; i++) {
			sum += f.onBreak(1);
			sum += f.onActionBar(EIGHT);
			sum += f.onActionBar(EIGHT); // sent again for the same block
		}
		assertEquals(40, sum);
	}

	@Test
	void blocksWhoseTextWasNotSeenGetTheAverage() {
		FossilBlocks f = new FossilBlocks();
		assertEquals(0, f.onBreak(1));
		assertEquals(4, f.onActionBar(FOUR));
		assertEquals(4, f.onBreak(1));
		assertEquals(4, f.onActionBar(EIGHT)); // 2 blocks × 6
		assertEquals(12, f.onBreak(2)); // spread: 4 × 6
	}

	@Test
	void averageGoingDownTakesNothingBack() {
		FossilBlocks f = new FossilBlocks();
		f.onBreak(2);
		assertEquals(16, f.onActionBar(EIGHT));
		assertEquals(8, f.onBreak(1));
		assertEquals(0, f.onActionBar(FOUR)); // 3 × 6 = 18 < 24
		assertEquals(0, f.onBreak(1)); // 4 × 6 = 24
		assertEquals(6, f.onBreak(1));
	}

	@Test
	void textWithoutABrokenBlockOrOtherTextNotCounted() {
		FossilBlocks f = new FossilBlocks();
		assertEquals(0, f.onActionBar(EIGHT));
		f.onBreak(1);
		assertEquals(0, f.onActionBar(NONE));
		f.reset();
		assertEquals(0, f.onActionBar(EIGHT));
	}
}
