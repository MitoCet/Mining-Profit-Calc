package com.mitocet.miningprofit;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The checkboxes of /kazanc gecmis (Mito, 2026-12-29): which sessions are ticked, by the id of
 * their list row. Only rows shown now can be ticked, so a filter never hides a session that a
 * button for all ticked ones (Sil…) would still change. No Minecraft classes, so it can be tested.
 */
public final class Selection {
	private final Set<Long> ids = new HashSet<>();
	/** The row ticked or unticked last: Shift + click goes from there. */
	private Long anchor;

	public boolean has(long id) {
		return ids.contains(id);
	}

	public int size() {
		return ids.size();
	}

	public boolean isEmpty() {
		return ids.isEmpty();
	}

	public void clear() {
		ids.clear();
		anchor = null;
	}

	/** A click on a box; with {@code shift} every row between the last clicked one and this gets the same state. */
	public void click(List<Long> rows, long id, boolean shift) {
		boolean on = !ids.contains(id);
		int to = rows.indexOf(id);
		int from = shift && anchor != null ? rows.indexOf(anchor) : -1;
		if (to < 0) return;
		if (from < 0) from = to;
		for (long r : rows.subList(Math.min(from, to), Math.max(from, to) + 1)) {
			if (on) ids.add(r);
			else ids.remove(r);
		}
		anchor = id;
	}

	/** Every shown row is ticked. */
	public boolean all(Collection<Long> rows) {
		return !rows.isEmpty() && ids.containsAll(rows);
	}

	/** The "Hepsini seç" box: ticks every shown row, or none if all were ticked. */
	public void toggleAll(Collection<Long> rows) {
		if (all(rows)) clear();
		else ids.addAll(rows);
	}

	/** Unticks what is not in the list any more (filtered out, deleted, the running session ended). */
	public void keepOnly(Collection<Long> rows) {
		ids.retainAll(new HashSet<>(rows));
	}
}
