package com.mitocet.miningprofit;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.List;

/**
 * A box drawn over an open sack menu: the gem guide (GemHud) and the sack guide (SackHud). By default it sits above the
 * menu, centred (Mito, 2026-12-04); without room there on the left of the menu, then on its right. Dragged from
 * anywhere but a clickable row it moves (then stays where it was put), its bottom right corner resizes it, a row
 * runs its click, [x] turns it off.
 */
abstract class GuideBox {
	private static final int PAD = 4;
	private static final int LINE = 10;
	private static final int BG = 0x90000000;
	private static final int HOVER = 0x40FFFFFF;
	private static final int HANDLE = 6;
	private static final int HANDLE_COLOR = 0xFFAAAAAA;
	private static final int GAP = 2;
	static final float MIN_SCALE = 0.5f;
	static final float MAX_SCALE = 3f;
	static final String CLOSE = "§7[x]";
	private static final String DRAG_HINT = "§7Sürükle: taşı · sağ alt köşe: boyut";

	protected final MiningProfitClient mod;

	/** One drawn line; click != null: what a click on it does, with hint at the bottom while the mouse is on it. */
	protected record Line(String text, String right, String hint, Runnable click) {
		Line(String text, String right) {
			this(text, right, null, null);
		}
	}

	protected List<Line> lines = new ArrayList<>();
	private int width;
	private int height;
	private int x;
	private int y;
	private float scale = 1f;
	private boolean visible;
	private boolean left;
	private boolean dragging;
	private boolean resizing;
	private double grabX;
	private double grabY;

	protected GuideBox(MiningProfitClient mod) {
		this.mod = mod;
	}

	/** Where the player put it; null = the default place. */
	protected abstract Integer savedX();

	protected abstract Integer savedY();

	protected abstract float savedScale();

	protected abstract void put(Integer x, Integer y, float scale);

	/** [x] was clicked. */
	protected abstract void close();

	/** Reads the menu and fills lines; false = nothing to show. */
	protected abstract boolean build(AbstractContainerScreen<?> screen);

	/** Takes up the room left of the menu, where the forge list would be. */
	public boolean onLeft() {
		return visible && left;
	}

	/** The items in the open sack menu (container slots only, not the player's inventory). */
	protected static List<Slot> menuSlots(AbstractContainerScreen<?> screen) {
		Minecraft mc = Minecraft.getInstance();
		Inventory inv = mc.player != null ? mc.player.getInventory() : null;
		List<Slot> slots = new ArrayList<>();
		for (Slot slot : screen.getMenu().slots) if (slot.container != inv && !slot.getItem().isEmpty()) slots.add(slot);
		return slots;
	}

	protected static List<String> lore(ItemStack stack) {
		ItemLore lore = stack.get(DataComponents.LORE);
		List<String> out = new ArrayList<>();
		if (lore != null) for (Component c : lore.lines()) out.add(c.getString());
		return out;
	}

	/** Room for one hint line is always kept at the bottom, so the box doesn't jump while hovering. */
	private void measure(Font font) {
		int w = font.width(DRAG_HINT);
		for (Line l : lines) {
			w = Math.max(w, font.width(l.text()) + (l.right().isEmpty() ? 0 : 12 + font.width(l.right())));
			if (l.hint() != null) w = Math.max(w, font.width(l.hint()));
		}
		width = w + 2 * PAD;
		height = (lines.size() + 1) * LINE + 2 * PAD;
	}

	/** Drawn after the sack menu each frame. */
	public void renderInScreen(GuiGraphicsExtractor g, AbstractContainerScreen<?> screen, double mx, double my) {
		lines = new ArrayList<>();
		visible = build(screen);
		if (!visible) return;
		Font font = Minecraft.getInstance().font;
		if (dragging || resizing) drag(mx, my);
		measure(font);
		place(screen);
		Line hover = lineAt(mx, my);
		String hint = hover != null && hover.hint() != null ? hover.hint() : inside(mx, my) ? DRAG_HINT : null;
		draw(g, font, hover, hint);
	}

	/** Where the box goes: where the player put it, else above the menu (centred), else left of it, else right of it. */
	private void place(AbstractContainerScreen<?> screen) {
		float userScale = savedScale() >= MIN_SCALE && savedScale() <= MAX_SCALE ? savedScale() : 1f;
		left = false;
		if (savedX() != null && savedY() != null) {
			scale = userScale;
			x = Math.max(0, Math.min(savedX(), screen.width - Math.round(width * scale)));
			y = Math.max(0, Math.min(savedY(), screen.height - Math.round(height * scale)));
			return;
		}
		int menuX = screen.leftPos, top = screen.topPos, w = screen.imageWidth, h = screen.imageHeight;
		// Above: between the screen top and the menu.
		float s = Math.min(userScale, ListHud.Layout.fit(width, height, screen.width - 2 * GAP, top - 2 * GAP));
		if (s >= MIN_SCALE) {
			scale = s;
			x = Math.max(GAP, Math.min(menuX + w / 2 - Math.round(width * s / 2), screen.width - GAP - Math.round(width * s)));
			y = top - GAP - Math.round(height * s);
			return;
		}
		// Left of the menu, level with its top.
		s = Math.min(userScale, ListHud.Layout.fit(width, height, menuX - 2 * GAP, screen.height - 2 * GAP));
		float sr = Math.min(userScale, ListHud.Layout.fit(width, height, screen.width - menuX - w - 2 * GAP, screen.height - 2 * GAP));
		if (s >= MIN_SCALE || sr < MIN_SCALE) {
			scale = Math.max(s, MIN_SCALE);
			left = true;
			x = Math.max(0, menuX - GAP - Math.round(width * scale));
		} else {
			scale = sr;
			x = menuX + w + GAP;
		}
		y = ListHud.Layout.top(top, Math.round(height * scale), screen.height, GAP);
	}

	private void draw(GuiGraphicsExtractor g, Font font, Line hover, String hint) {
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(scale, scale);
		g.fill(0, 0, width, height, BG);
		for (int i = 0; i < lines.size(); i++) {
			Line l = lines.get(i);
			int ly = PAD + i * LINE;
			if (l == hover && l.click() != null) g.fill(0, ly - 1, width, ly + LINE - 1, HOVER);
			g.text(font, l.text(), PAD, ly, 0xFFFFFFFF, true);
			if (!l.right().isEmpty()) g.text(font, l.right(), width - PAD - font.width(l.right()), ly, 0xFFFFFFFF, true);
		}
		if (hint != null) g.text(font, hint, PAD, PAD + lines.size() * LINE, 0xFFFFFFFF, true);
		for (int i = 0; i < HANDLE; i++) g.fill(width - 1 - i, height - HANDLE + i, width, height - HANDLE + i + 1, HANDLE_COLOR);
		g.pose().popMatrix();
	}

	protected boolean inside(double mx, double my) {
		return visible && mx >= x && mx < x + width * scale && my >= y && my < y + height * scale;
	}

	private Line lineAt(double mx, double my) {
		if (!inside(mx, my)) return null;
		double ly = (my - y) / scale;
		int idx = (int) Math.floor((ly - PAD) / LINE);
		return ly >= PAD && idx >= 0 && idx < lines.size() ? lines.get(idx) : null;
	}

	/** Mouse down in the sack menu. Returns true when the box took the click. */
	public boolean click(double mx, double my, int button) {
		if (button != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT || !inside(mx, my)) return false;
		double lx = (mx - x) / scale;
		double ly = (my - y) / scale;
		if (lx >= width - HANDLE - 2 && ly >= height - HANDLE - 2) {
			resizing = true;
			startMoved();
			return true;
		}
		Line l = lineAt(mx, my);
		if (l != null && lines.indexOf(l) == 0 && lx >= width - PAD - Minecraft.getInstance().font.width(CLOSE) - 2) {
			close();
			return true;
		}
		if (l != null && l.click() != null) {
			l.click().run();
			return true;
		}
		dragging = true;
		startMoved();
		grabX = mx - savedX();
		grabY = my - savedY();
		return true;
	}

	/** From now on the box stays where the player puts it. */
	private void startMoved() {
		put(x, y, scale);
	}

	private void drag(double mx, double my) {
		if (resizing) {
			float s = (float) Math.max((mx - savedX()) / width, (my - savedY()) / height);
			put(savedX(), savedY(), Math.round(Math.max(MIN_SCALE, Math.min(MAX_SCALE, s)) * 20) / 20f);
		} else if (dragging) {
			put((int) Math.round(mx - grabX), (int) Math.round(my - grabY), savedScale());
		}
	}

	public boolean release() {
		if (!dragging && !resizing) return false;
		dragging = false;
		resizing = false;
		mod.save();
		return true;
	}
}
