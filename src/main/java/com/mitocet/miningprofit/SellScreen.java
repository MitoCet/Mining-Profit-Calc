package com.mitocet.miningprofit;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * /kazanc satis (Mito, 2027-01-01), laid out like the history menu: the materials held on the left, most coins first;
 * as in the site's total also the drop groups, blocks of other islands and the forge; on the right the chosen one's ways as on the site, each with what it earns, and the steps of the way used
 * (SellPlan). A click on a way chooses it, a click on a step runs its one command.
 */
public final class SellScreen extends Screen {
	private static final int ROW = 22;
	private static final int LINE = 11;
	private static final int PANEL = 0xC0000000;
	private static final int BORDER = 0xFF555555;
	private static final int SELECTED = 0xFF3D5A8A;
	private static final int HOVER = 0x30FFFFFF;

	private final MiningProfitClient mod;
	/** The open material's family; null = the first one. */
	private String chosen;
	private double listScroll;
	private double detailScroll;
	private Button sacksButton;
	private Button pricesButton;
	private Button autoButton;
	/** Drawn last, for clicks. */
	private SellPlan.Entry shown;
	private List<History.Line> shownLines = List.of();
	private int shownStart;

	// Layout, set in init().
	private int listX;
	private int listW;
	private int detailX;
	private int detailW;
	private int top;
	private int bottom;

	public SellScreen(MiningProfitClient mod, String family) {
		super(Component.literal("Satış planı"));
		this.mod = mod;
		this.chosen = family;
	}

	@Override
	protected void init() {
		listX = 10;
		listW = Math.max(150, Math.min(240, width * 38 / 100));
		detailX = listX + listW + 8;
		detailW = width - detailX - 10;
		top = 32;
		bottom = height - 32;
		int gap = 4;
		int bw = (width - 20 - 3 * gap) / 4;
		int y = height - 26;
		pricesButton = button(0, bw, gap, y, "Fiyatları yenile", "Fiyatları siteden hemen yeniden alır (/kazanc fiyat ile aynı).", mod::sellPrices);
		sacksButton = button(1, bw, gap, y, "Sack'leri yenile", "Sack sayılarını Hypixel API'den yeniden alır (anahtar gerekir). Bir sack'i açınca içindekiler de okunur.", mod::sellSacks);
		autoButton = button(2, bw, gap, y, "Hepsini en kârlıya al", "Bütün yöntem seçimlerini kaldırır.", mod::sellAuto);
		button(3, bw, gap, y, "Kapat", null, () -> Minecraft.getInstance().gui.setScreen(null));
	}

	private Button button(int i, int w, int gap, int y, String text, String tip, Runnable press) {
		Button b = addRenderableWidget(Button.builder(Component.literal(text), (x) -> press.run()).pos(10 + i * (w + gap), y).size(w, 20).build());
		if (tip != null) b.setTooltip(Tooltip.create(Component.literal(tip)));
		return b;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		SellPlan plan = mod.sellPlan;
		Prices prices = mod.prices();
		sacksButton.active = mod.hasApiKey() && !mod.sellLoading;
		pricesButton.active = !mod.sellPricesLoading;
		autoButton.active = !mod.config.sellWays.isEmpty();
		super.extractRenderState(g, mouseX, mouseY, a);

		List<SellPlan.Entry> all = plan.entries(prices);
		double total = 0;
		for (SellPlan.Entry e : all) total += e.counted();
		g.centeredText(font, title, width / 2, 8, History.HEAD);
		String info = "Hepsi satılınca: " + (Format.loss(total) ? "§c" : "§a") + Format.coins(total) + "§r"
			+ (plan.siteTax() == null ? "" : " · Vergi: %" + (plan.siteTax() + "").replaceAll("\\.0$", "").replace('.', ',') + " (siteden)") + " · Fiyatlar: "
			+ (mod.sellPricesLoading ? "§ealınıyor…§r" : prices.timestamp > 0 ? History.clock(prices.timestamp * 1000) : "—") + " · Sack'ler: "
			+ (mod.sellLoading ? "§ealınıyor…" : plan.loadedAt > 0 ? History.clock(plan.loadedAt) : mod.hasApiKey() ? "—" : "§eAPI anahtarı yok (/kazanc api)");
		g.centeredText(font, Component.literal(mod.sellError != null ? "§c" + mod.sellError : info), width / 2, 19, History.MUTED);

		box(g, listX, top, listW, bottom - top);
		box(g, detailX, top, detailW, bottom - top);
		shown = null;
		shownLines = List.of();
		if (all.isEmpty()) {
			String why = mod.sellLoading ? "Sack'ler alınıyor…" : prices.ways().mats().isEmpty() ? "Satış yolları siteden gelmedi." : "Satılacak bir şey yok.";
			g.text(font, fit(why, listW - 12), listX + 6, top + 6, History.MUTED, true);
			return;
		}
		shown = SellPlan.find(all, chosen == null ? "" : chosen);
		if (shown == null) shown = all.get(0);

		// Materials.
		int visible = visibleRows();
		listScroll = Math.max(0, Math.min(listScroll, Math.max(0, all.size() - visible)));
		int first = (int) listScroll;
		for (int i = first; i < all.size() && i < first + visible; i++) {
			SellPlan.Entry e = all.get(i);
			int y = top + 2 + (i - first) * ROW;
			if (e == shown) g.fill(listX + 2, y, listX + listW - 2, y + ROW - 1, SELECTED);
			String value = Format.coins(e.coins());
			int valueX = listX + listW - 6 - font.width(value);
			g.text(font, fit(e.title(), valueX - listX - 12), listX + 6, y + 2, History.TEXT, true);
			g.text(font, value, valueX, y + 2, Format.loss(e.coins()) ? History.BAD : History.GOOD, true);
			int x = listX + 6;
			int room = listW - 12;
			String way = fit(e.label(), room);
			g.text(font, way, x, y + 12, History.MUTED, true);
			String mark = e.mine() ? " · senin seçimin" : e.missed() ? " · seçtiğine yetmiyor" : "";
			if (e.counted() < e.coins() - 0.5) mark += " · toplamda yok";
			if (!mark.isEmpty()) g.text(font, fit(mark, room - font.width(way)), x + font.width(way), y + 12, History.WARN, true);
		}

		// The chosen one's ways and steps.
		List<History.Line> lines = plan.details(shown, prices);
		int fits = (bottom - top - 8) / LINE;
		detailScroll = Math.max(0, Math.min(detailScroll, Math.max(0, lines.size() - fits)));
		shownStart = (int) detailScroll;
		shownLines = lines;
		int x = detailX + 6;
		int right = detailX + detailW - 6;
		String on = SellPlan.WAY + (mod.config.sellWays.getOrDefault(shown.family(), ""));
		for (int i = shownStart; i < lines.size() && i < shownStart + fits; i++) {
			History.Line l = lines.get(i);
			int y = top + 5 + (i - shownStart) * LINE;
			if (on.equals(l.click())) g.fill(detailX + 2, y - 1, detailX + detailW - 2, y + LINE - 1, SELECTED);
			else if (l.click() != null && mouseX >= detailX && mouseX < detailX + detailW && mouseY >= y - 1 && mouseY < y + LINE - 1) {
				g.fill(detailX + 2, y - 1, detailX + detailW - 2, y + LINE - 1, HOVER);
			}
			int rw = l.right().isEmpty() ? 0 : font.width(l.right());
			g.text(font, fit(l.text(), right - x - rw - 6), x, y, l.color(), true);
			if (rw > 0) g.text(font, l.right(), right - rw, y, l.rightColor(), true);
		}
		if (lines.size() > fits) g.text(font, "↕", right - font.width("↕"), bottom - 11, History.MUTED, true);
	}

	private int visibleRows() {
		return (bottom - top - 4) / ROW;
	}

	private static void box(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		g.fill(x - 1, y - 1, x + w + 1, y + h + 1, BORDER);
		g.fill(x, y, x + w, y + h, PANEL);
	}

	/** Cuts text to a width (with "…"). */
	private String fit(String s, int w) {
		if (w <= 0) return "";
		if (font.width(s) <= w) return s;
		int n = s.length();
		while (n > 0 && font.width(s.substring(0, n) + "…") > w) n--;
		return s.substring(0, n) + "…";
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
		if (super.mouseClicked(e, doubleClick)) return true;
		double mx = e.x();
		double my = e.y();
		if (shown == null) return false;
		if (mx >= listX && mx < listX + listW && my >= top + 2 && my < bottom) {
			int row = (int) ((my - top - 2) / ROW);
			List<SellPlan.Entry> all = mod.sellPlan.entries(mod.prices());
			int i = (int) listScroll + row;
			if (row < visibleRows() && i < all.size()) {
				chosen = all.get(i).family();
				detailScroll = 0;
			}
			return true;
		}
		if (mx >= detailX && mx < detailX + detailW && my >= top + 4 && my < bottom) {
			int i = shownStart + (int) ((my - top - 4) / LINE);
			if (i >= shownStart + (bottom - top - 8) / LINE || i >= shownLines.size()) return true;
			String click = shownLines.get(i).click();
			if (click == null) return true;
			// Stay on this material when its place in the list changes.
			chosen = shown.family();
			if (click.startsWith(SellPlan.WAY)) mod.sellChoose(shown.family(), click.substring(SellPlan.WAY.length()));
			else if (click.startsWith(SellPlan.STEP)) mod.sellStep(shown.acts().get(Integer.parseInt(click.substring(SellPlan.STEP.length()))));
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
		if (mx < detailX) listScroll -= scrollY;
		else detailScroll -= scrollY * 3;
		return true;
	}
}
