package com.mitocet.miningprofit;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Mining method tags (Mito, 2026-11-29): pick the tag of a session (saved or running) or the
 * history menu's filter. Click a row to mark it, double click (or Seç) to use it. Tags are typed
 * in the box (Ekle), renamed or deleted here; deleting one leaves its sessions, untagged.
 */
public final class TagScreen extends Screen {
	public enum Mode { FILTER, SESSION, LIVE, MANY }

	private static final int ROW = 20;
	private static final int PANEL = 0xC0000000;
	private static final int BORDER = 0xFF555555;
	private static final int SELECTED = 0xFF3D5A8A;
	public static final int TAG = 0xFFD9A6FF;

	private final MiningProfitClient mod;
	/** The saved session to tag (Mode.SESSION). */
	private final History.Session target;
	/** The ticked saved sessions to tag together, and whether the running one is ticked too (Mode.MANY). */
	private final List<History.Session> targets;
	private final boolean withLive;
	private final Mode mode;
	/** Where Seç / Geri go back to; null = close. */
	private final Screen back;
	/** The marked row's value (see {@link #rows()}). */
	private String marked;
	private double scroll;

	private EditBox nameBox;
	private Button addButton;
	private Button pickButton;
	private Button renameButton;
	private Button deleteButton;

	private int boxX;
	private int boxW;
	private int top;
	private int listBottom;

	/** Marker for the "Hepsi" row of the filter. */
	private static final String ALL = "\u0000all";

	public TagScreen(MiningProfitClient mod, History.Session target, Mode mode, Screen back) {
		super(Component.literal(title(target, mode)));
		this.mod = mod;
		this.target = target;
		this.targets = List.of();
		this.withLive = false;
		this.mode = mode;
		this.back = back;
		History h = mod.history();
		String now = mode == Mode.FILTER ? h.activeFilter() : mode == Mode.LIVE ? h.liveTag : target.tag;
		marked = mode == Mode.FILTER && now == null ? ALL : now == null ? History.UNTAGGED : now;
	}

	public TagScreen(MiningProfitClient mod, History.Session target, Mode mode) {
		this(mod, target, mode, null);
	}

	/** One tag for all ticked sessions. Starts on the tag they share; nothing is marked if they differ. */
	public TagScreen(MiningProfitClient mod, List<History.Session> targets, boolean withLive, Screen back) {
		super(Component.literal("Seçilen " + (targets.size() + (withLive ? 1 : 0)) + " session'ın yöntemi"));
		this.mod = mod;
		this.target = null;
		this.targets = List.copyOf(targets);
		this.withLive = withLive;
		this.mode = Mode.MANY;
		this.back = back;
		java.util.Set<String> now = new java.util.HashSet<>();
		if (withLive) now.add(mod.history().liveTag == null ? History.UNTAGGED : mod.history().liveTag);
		for (History.Session s : targets) now.add(s.tag == null ? History.UNTAGGED : s.tag);
		marked = now.size() == 1 ? now.iterator().next() : null;
	}

	private static String title(History.Session target, Mode mode) {
		return switch (mode) {
			case FILTER -> "Geçmişte hangi yöntem görünsün?";
			case LIVE -> "Şu anki session'ın yöntemi";
			case SESSION -> History.date(target.start) + " session'ının yöntemi";
			case MANY -> "";
		};
	}

	/** Row values: (filter only) ALL, then UNTAGGED, then the tags. */
	private List<String> rows() {
		List<String> out = new ArrayList<>();
		if (mode == Mode.FILTER) out.add(ALL);
		out.add(History.UNTAGGED);
		if (mod.history().tags != null) out.addAll(mod.history().tags);
		return out;
	}

	private boolean markedIsTag() {
		return marked != null && !marked.equals(ALL) && !marked.equals(History.UNTAGGED) && mod.history().tags.contains(marked);
	}

	@Override
	protected void init() {
		boxW = Math.min(320, width - 20);
		boxX = (width - boxW) / 2;
		top = 30;
		int y = height - 26;
		listBottom = height - 26 - 3 * 24 - 4;
		int half = (boxW - 4) / 2;
		nameBox = new EditBox(font, boxX, listBottom + 6, boxW - 84, 18, Component.literal("Etiket adı"));
		nameBox.setMaxLength(History.TAG_MAX);
		nameBox.setHint(Component.literal("Yeni etiket adı…"));
		nameBox.setTooltip(Tooltip.create(Component.literal("Yöntemin adını yaz (ör. BP5 Gemstone → Mineshaft), Ekle'ye bas. Adını değiştir de bu kutudaki adı kullanır.")));
		addRenderableWidget(nameBox);
		addButton = addRenderableWidget(Button.builder(Component.literal("Ekle"), (b) -> addTag())
			.pos(boxX + boxW - 80, listBottom + 5).size(80, 20).build());
		renameButton = addRenderableWidget(Button.builder(Component.literal("Adını değiştir"), (b) -> rename())
			.pos(boxX, listBottom + 30).size(half, 20).build());
		renameButton.setTooltip(Tooltip.create(Component.literal("Seçili etiketin adını kutudaki adla değiştirir; o etiketteki bütün sessionlar yeni adı alır.")));
		deleteButton = addRenderableWidget(Button.builder(Component.literal("§cEtiketi sil"), (b) -> confirmDelete())
			.pos(boxX + half + 4, listBottom + 30).size(boxW - half - 4, 20).build());
		deleteButton.setTooltip(Tooltip.create(Component.literal("Etiket listeden silinir; o etiketteki sessionlar silinmez, sadece etiketsiz olur.")));
		pickButton = addRenderableWidget(Button.builder(Component.literal("Seç"), (b) -> pick())
			.pos(boxX, y).size(half, 20).build());
		addRenderableWidget(Button.builder(Component.literal("Geri"), (b) -> close())
			.pos(boxX + half + 4, y).size(boxW - half - 4, 20).build());
	}

	private void addTag() {
		String n = History.cleanTag(nameBox.getValue());
		if (n == null) return;
		marked = mod.history().addTag(n);
		nameBox.setValue("");
		mod.menuTagsChanged();
	}

	private void rename() {
		if (!markedIsTag()) return;
		String n = History.cleanTag(nameBox.getValue());
		if (n != null && mod.history().renameTag(marked, n)) {
			marked = n;
			nameBox.setValue("");
			mod.menuTagsChanged();
		}
	}

	private void confirmDelete() {
		if (!markedIsTag()) return;
		String tag = marked;
		int n = mod.history().tagCount(tag);
		Minecraft.getInstance().gui.setScreen(new ConfirmScreen((yes) -> {
			if (yes) {
				mod.history().removeTag(tag);
				marked = History.UNTAGGED;
				mod.menuTagsChanged();
			}
			Minecraft.getInstance().gui.setScreen(this);
		}, Component.literal("'" + tag + "' etiketi silinsin mi?"),
			Component.literal(n + " session'dan etiket kalkar; sessionlar silinmez, kazançları aynı kalır.")));
	}

	/** Uses the marked row: sets the filter or the session's tag, then goes back. */
	private void pick() {
		if (marked == null) return;
		History h = mod.history();
		if (mode == Mode.FILTER) {
			h.filter = marked.equals(ALL) ? null : marked;
			mod.menuTagsChanged();
		} else if (mode == Mode.MANY) {
			mod.menuSetTagAll(targets, withLive, marked.equals(History.UNTAGGED) ? null : marked);
		} else {
			mod.menuSetTag(mode == Mode.LIVE ? null : target, marked.equals(History.UNTAGGED) ? null : marked);
		}
		close();
	}

	private void close() {
		Minecraft.getInstance().gui.setScreen(back);
	}

	@Override
	public void onClose() {
		close();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		List<String> rows = rows();
		if (marked != null && !rows.contains(marked)) marked = rows.get(0);
		boolean tag = markedIsTag();
		String typed = History.cleanTag(nameBox.getValue());
		addButton.active = typed != null && mod.history().findTag(typed) == null;
		renameButton.active = tag && typed != null;
		deleteButton.active = tag;
		pickButton.active = marked != null;
		super.extractRenderState(g, mouseX, mouseY, a);
		g.centeredText(font, title, width / 2, 6, History.HEAD);
		g.centeredText(font, Component.literal("Tıkla: işaretle · çift tıkla ya da Seç: kullan"), width / 2, 17, History.MUTED);

		g.fill(boxX - 1, top - 1, boxX + boxW + 1, listBottom + 1, BORDER);
		g.fill(boxX, top, boxX + boxW, listBottom, PANEL);
		int visible = (listBottom - top - 4) / ROW;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, rows.size() - visible)));
		int first = (int) scroll;
		History h = mod.history();
		for (int i = first; i < rows.size() && i < first + visible; i++) {
			String r = rows.get(i);
			int y = top + 2 + (i - first) * ROW;
			if (r.equals(marked)) g.fill(boxX + 2, y, boxX + boxW - 2, y + ROW - 1, SELECTED);
			String name = r.equals(ALL) ? "Hepsi" : r.equals(History.UNTAGGED) ? "Etiketsiz" : r;
			int color = r.equals(ALL) || r.equals(History.UNTAGGED) ? History.TEXT : TAG;
			g.text(font, name, boxX + 6, y + 6, color, true);
			String count;
			if (r.equals(ALL)) count = h.sessions.size() + " session";
			else if (r.equals(History.UNTAGGED)) {
				int n = 0;
				for (History.Session s : h.sessions) if (History.matches(s.tag, History.UNTAGGED)) n++;
				count = n + " session";
			} else count = h.tagCount(r) + " session";
			g.text(font, count, boxX + boxW - 6 - font.width(count), y + 6, History.MUTED, true);
		}
		if (rows.size() > visible) g.text(font, "↕", boxX + boxW - 10, listBottom - 11, History.MUTED, true);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
		if (super.mouseClicked(e, doubleClick)) return true;
		double mx = e.x();
		double my = e.y();
		if (mx >= boxX && mx < boxX + boxW && my >= top + 2 && my < listBottom) {
			int i = (int) scroll + (int) ((my - top - 2) / ROW);
			List<String> rows = rows();
			if (i >= 0 && i < rows.size()) {
				marked = rows.get(i);
				if (doubleClick) pick();
			}
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
		scroll -= scrollY;
		return true;
	}
}
