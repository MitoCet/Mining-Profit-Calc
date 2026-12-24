package com.mitocet.miningprofit;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * Sees which fossil blocks the player breaks: a block being mined that is gone while (or right
 * after) it was hit, and the fossil blocks touching it that went with it (Mining Spread). Only
 * looks, changes nothing about the click.
 *
 * Adapted from Surveyor's BlockWatch (github.com/forenick/Surveyor, LGPL-3.0), cut down to fossil blocks.
 */
final class FossilWatch {
	/** A block can go this many ticks after the last hit (server delay). */
	private static final int LATE_TICKS = 10;
	/** The player's own last blocks, else they count again as spread of the next one. */
	private static final int OWN_TICKS = 20;
	/** The shortest break; one that went sooner next to another was spread. */
	private static final int MIN_TICKS = 4;

	private static final class Target {
		final BlockPos pos;
		final Block block;
		final int since;
		Block[] around;
		int lastHit;

		Target(BlockPos pos, Block block, int since, Block[] around) {
			this.pos = pos;
			this.block = block;
			this.since = since;
			this.around = around;
			this.lastHit = since;
		}

		int ticks() {
			return lastHit - since + 1;
		}
	}

	private record Own(BlockPos pos, int tick) {}

	/** Told how many fossil blocks went with one break (the block and its spread). */
	private final IntConsumer onBreak;
	private final List<Target> left = new ArrayList<>();
	private final Deque<Own> own = new ArrayDeque<>();
	private final List<Target> went = new ArrayList<>();
	private Target target;
	private ClientLevel level;
	private int tick;

	FossilWatch(IntConsumer onBreak) {
		this.onBreak = onBreak;
	}

	/** The player started to hit a block. */
	void onAttack(Level world, BlockPos pos) {
		if (target != null && target.pos.equals(pos)) {
			target.lastHit = tick;
			return;
		}
		if (target != null) left.add(target);
		target = null;
		Block block = world.getBlockState(pos).getBlock();
		for (Iterator<Target> it = left.iterator(); it.hasNext();) {
			Target old = it.next();
			if (!old.pos.equals(pos)) continue;
			it.remove();
			if (old.block != block) break;
			old.lastHit = tick;
			target = old;
			return;
		}
		if (isFossil(block)) target = new Target(pos.immutable(), block, tick, around(world, pos));
	}

	void onTick(Minecraft client) {
		if (client.level != level) {
			level = client.level;
			target = null;
			left.clear();
			own.clear();
		}
		if (level == null) {
			tick++;
			return;
		}
		// The attack event comes once per block, so ask the game whether it is still being mined.
		if (target != null && client.gameMode != null && client.gameMode.isDestroying()) target.lastHit = tick;
		if (target != null && target.lastHit < tick) {
			left.add(target);
			target = null;
		}
		went.clear();
		if (target != null && gone(target)) {
			went.add(target);
			target = null;
		} else if (target != null) {
			target.around = around(level, target.pos);
		}
		for (Iterator<Target> it = left.iterator(); it.hasNext();) {
			Target old = it.next();
			if (gone(old)) {
				went.add(old);
				it.remove();
			} else if (tick - old.lastHit > LATE_TICKS) {
				it.remove();
			}
		}
		// Longest first, else a block that went as spread counts as the one that was mined.
		went.sort((a, b) -> Integer.compare(b.ticks(), a.ticks()));
		List<BlockPos> counted = new ArrayList<>();
		for (Target t : went) {
			if (t.ticks() < MIN_TICKS && touches(t.pos, counted)) continue;
			own.addLast(new Own(t.pos, tick));
			onBreak.accept(1 + spread(t));
			counted.add(t.pos);
		}
		went.clear();
		while (!own.isEmpty() && tick - own.peekFirst().tick() > OWN_TICKS) own.removeFirst();
		tick++;
	}

	private boolean gone(Target t) {
		return level.getBlockState(t.pos).getBlock() != t.block;
	}

	/** Fossil blocks around it that went at the same time and were not mined themselves. */
	private int spread(Target t) {
		int n = 0;
		int i = 0;
		for (BlockPos pos : BlockPos.betweenClosed(t.pos.offset(-1, -1, -1), t.pos.offset(1, 1, 1))) {
			if (pos.equals(t.pos)) continue;
			Block before = t.around[i++];
			if (before == null || level.getBlockState(pos).getBlock() == before || isOwn(pos)) continue;
			n++;
		}
		return n;
	}

	private boolean isOwn(BlockPos pos) {
		for (Own o : own) if (o.pos().equals(pos)) return true;
		for (Target t : left) if (t.pos.equals(pos) && t.ticks() >= MIN_TICKS) return true;
		for (Target t : went) if (t.pos.equals(pos) && t.ticks() >= MIN_TICKS) return true;
		return target != null && target.pos.equals(pos);
	}

	private static boolean touches(BlockPos pos, List<BlockPos> others) {
		for (BlockPos o : others) {
			if (Math.abs(pos.getX() - o.getX()) <= 1 && Math.abs(pos.getY() - o.getY()) <= 1
				&& Math.abs(pos.getZ() - o.getZ()) <= 1) return true;
		}
		return false;
	}

	/** The 26 blocks around; null = not a fossil block. */
	private static Block[] around(Level world, BlockPos center) {
		Block[] out = new Block[26];
		int i = 0;
		for (BlockPos pos : BlockPos.betweenClosed(center.offset(-1, -1, -1), center.offset(1, 1, 1))) {
			if (pos.equals(center)) continue;
			Block b = world.getBlockState(pos).getBlock();
			out[i++] = isFossil(b) ? b : null;
		}
		return out;
	}

	private static boolean isFossil(Block block) {
		return FossilBlocks.BLOCKS.contains(BuiltInRegistries.BLOCK.getKey(block).getPath());
	}
}
