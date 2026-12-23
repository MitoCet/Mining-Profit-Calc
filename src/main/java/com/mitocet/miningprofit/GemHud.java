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
 * Gemstone guide drawn while the Gemstones Sack is open (Mito, 2026-12-04): per gem what to craft up to and where to
 * sell (GemGuide). By default it sits above the menu, centred (Mito); without room there on the left of the menu, then
 * on its right. Dragged from anywhere but a gem row it moves (then stays where it was put, config gemX/gemY), its
 * bottom right corner resizes it (gemScale), a gem row runs /recipe <gem>, [x] turns it off (/kazanc gemrehber).
 */
public final class GemHud {
	private static final int PAD = 4;
	private static final int LINE = 10;
	private static final int BG = 0x90000000;
	private static final int HOVER = 0x40FFFFFF;
	private static final int HANDLE = 6;
	private static final int HANDLE_COLOR = 0xFFAAAAAA;
	private static final int GAP = 2;
	static final float MIN_SCALE = 0.5f;
	static final float MAX_SCALE = 3f;
	private static final String TITLE = "§6Gemstone rehberi";
	private static final String CLOSE = "§7[x]";
	private static final String DRAG_HINT = "§7Sürükle: taşı · sağ alt köşe: boyut";

	private final MiningProfitClient mod;

	/** One drawn line; plan is set on a gem's first line (clickable). */
	private record Line(String text, String right, GemGuide.Plan plan) {}

	private List<Line> lines = new ArrayList<>();
	private int width;
	private int height;
	private int x;
	private int y;
	private float scale = 1f;
	private boolean visible;
	private boolean dragging;
	private boolean resizing;
	private double grabX;
	private double grabY;

	public GemHud(MiningProfitClient mod) {
		this.mod = mod;
	}

	/** The gems in the open sack menu (container slots only, not the player's inventory). */
	private static List<Slot> menuSlots(AbstractContainerScreen<?> screen) {
		Minecraft mc = Minecraft.getInstance();
		Inventory inv = mc.player != null ? mc.player.getInventory() : null;
		List<Slot> slots = new ArrayList<>();
		for (Slot slot : screen.getMenu().slots) if (slot.container != inv && !slot.getItem().isEmpty()) slots.add(slot);
		return slots;
	}

	/** The sack's quality filter (Rough/Flawed/Fine), or null for none. */
	private static String filter(List<Slot> slots) {
		String filter = null;
		for (Slot slot : slots) {
			String f = GemGuide.filter(lore(slot.getItem()));
			if (f != null) filter = f;
		}
		return filter;
	}

	private static List<GemGuide.Held> read(List<Slot> slots, String filter) {
		List<GemGuide.Held> out = new ArrayList<>();
		for (Slot slot : slots) {
			GemGuide.Held h = GemGuide.parse(slot.getItem().getHoverName().getString(), lore(slot.getItem()), filter);
			if (h != null) out.add(h);
		}
		return out;
	}

	private static List<String> lore(ItemStack stack) {
		ItemLore lore = stack.get(DataComponents.LORE);
		List<String> out = new ArrayList<>();
		if (lore != null) for (Component c : lore.lines()) out.add(c.getString());
		return out;
	}

	private void build(List<GemGuide.Plan> plans, boolean pricesLoaded, String filterNote) {
		lines = new ArrayList<>();
		lines.add(new Line(TITLE, CLOSE, null));
		double total = 0;
		for (GemGuide.Plan p : plans) {
			lines.add(new Line(GemGuide.color(p.held().type()) + "§l" + p.held().name() + "§r §f" + GemGuide.head(p),
				p.total() > 0 ? "§a" + Format.coins(p.total()) : "", p));
			String d = GemGuide.detail(p);
			if (!d.isEmpty()) lines.add(new Line("§7  " + d, "", null));
			total += p.total();
		}
		if (plans.isEmpty()) lines.add(new Line("§7Sack'te gem yok (ya da okunamadı).", "", null));
		else lines.add(new Line("§fToplam", "§a" + Format.coins(total), null));
		if (!plans.isEmpty() && (!pricesLoaded || plans.stream().allMatch((p) -> p.noPrice() && p.total() == 0))) {
			lines.add(new Line("§cFiyat yok: /kazanc fiyat ile yenile.", "", null));
		}
		if (filterNote != null) lines.add(new Line(filterNote, "", null));
	}

	/** Room for one hint line is always kept at the bottom, so the box doesn't jump while hovering. */
	private void measure(Font font) {
		int w = font.width(DRAG_HINT);
		for (Line l : lines) w = Math.max(w, font.width(l.text()) + (l.right().isEmpty() ? 0 : 12 + font.width(l.right())));
		for (Line l : lines) if (l.plan() != null) w = Math.max(w, font.width(hint(l.plan())));
		width = w + 2 * PAD;
		height = (lines.size() + 1) * LINE + 2 * PAD;
	}

	private static String hint(GemGuide.Plan p) {
		return "§eTıkla: /" + GemGuide.command(p);
	}

	/** Drawn after the sack menu each frame. */
	public void renderInScreen(GuiGraphicsExtractor g, AbstractContainerScreen<?> screen, double mx, double my) {
		Config cfg = mod.config;
		visible = cfg.gemGuide;
		if (!visible) return;
		Font font = Minecraft.getInstance().font;
		List<Slot> slots = menuSlots(screen);
		String filter = filter(slots);
		Prices prices = mod.prices();
		build(GemGuide.plans(read(slots, filter), prices::gem), prices.loaded(), filter != null ? "§eSack'te filtre açık (" + filter + "): sadece o tier sayıldı." : null);
		if (dragging || resizing) drag(mx, my);
		measure(font);
		place(screen);
		Line hover = lineAt(mx, my);
		String hint = hover != null && hover.plan() != null ? hint(hover.plan()) : inside(mx, my) ? DRAG_HINT : null;
		draw(g, font, hover, hint);
	}

	/** Where the box goes: where the player put it, else above the menu (centred), else left of it, else right of it. */
	private void place(AbstractContainerScreen<?> screen) {
		Config cfg = mod.config;
		float userScale = cfg.gemScale >= MIN_SCALE && cfg.gemScale <= MAX_SCALE ? cfg.gemScale : 1f;
		if (cfg.gemX != null && cfg.gemY != null) {
			scale = userScale;
			x = Math.max(0, Math.min(cfg.gemX, screen.width - Math.round(width * scale)));
			y = Math.max(0, Math.min(cfg.gemY, screen.height - Math.round(height * scale)));
			return;
		}
		int left = screen.leftPos, top = screen.topPos, w = screen.imageWidth, h = screen.imageHeight;
		// Above: between the screen top and the menu.
		float s = Math.min(userScale, ListHud.Layout.fit(width, height, screen.width - 2 * GAP, top - 2 * GAP));
		if (s >= MIN_SCALE) {
			scale = s;
			x = Math.max(GAP, Math.min(left + w / 2 - Math.round(width * s / 2), screen.width - GAP - Math.round(width * s)));
			y = top - GAP - Math.round(height * s);
			return;
		}
		// Left of the menu, level with its top.
		s = Math.min(userScale, ListHud.Layout.fit(width, height, left - 2 * GAP, screen.height - 2 * GAP));
		float sr = Math.min(userScale, ListHud.Layout.fit(width, height, screen.width - left - w - 2 * GAP, screen.height - 2 * GAP));
		if (s >= MIN_SCALE || sr < MIN_SCALE) {
			scale = Math.max(s, MIN_SCALE);
			x = Math.max(0, left - GAP - Math.round(width * scale));
		} else {
			scale = sr;
			x = left + w + GAP;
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
			if (l == hover && l.plan() != null) g.fill(0, ly - 1, width, ly + LINE - 1, HOVER);
			g.text(font, l.text(), PAD, ly, 0xFFFFFFFF, true);
			if (!l.right().isEmpty()) g.text(font, l.right(), width - PAD - font.width(l.right()), ly, 0xFFFFFFFF, true);
		}
		if (hint != null) g.text(font, hint, PAD, PAD + lines.size() * LINE, 0xFFFFFFFF, true);
		for (int i = 0; i < HANDLE; i++) g.fill(width - 1 - i, height - HANDLE + i, width, height - HANDLE + i + 1, HANDLE_COLOR);
		g.pose().popMatrix();
	}

	private boolean inside(double mx, double my) {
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
		Config cfg = mod.config;
		if (lx >= width - HANDLE - 2 && ly >= height - HANDLE - 2) {
			resizing = true;
			startMoved();
			return true;
		}
		Line l = lineAt(mx, my);
		if (l != null && lines.indexOf(l) == 0 && lx >= width - PAD - Minecraft.getInstance().font.width(CLOSE) - 2) {
			mod.runCommand("gemrehber");
			return true;
		}
		if (l != null && l.plan() != null) {
			mod.gemClick(l.plan());
			return true;
		}
		dragging = true;
		startMoved();
		grabX = mx - cfg.gemX;
		grabY = my - cfg.gemY;
		return true;
	}

	/** From now on the box stays where the player puts it. */
	private void startMoved() {
		Config cfg = mod.config;
		cfg.gemX = x;
		cfg.gemY = y;
		cfg.gemScale = scale;
	}

	private void drag(double mx, double my) {
		Config cfg = mod.config;
		if (resizing) {
			float s = (float) Math.max((mx - cfg.gemX) / width, (my - cfg.gemY) / height);
			cfg.gemScale = Math.round(Math.max(MIN_SCALE, Math.min(MAX_SCALE, s)) * 20) / 20f;
		} else if (dragging) {
			cfg.gemX = (int) Math.round(mx - grabX);
			cfg.gemY = (int) Math.round(my - grabY);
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
