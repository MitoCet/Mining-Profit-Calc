package com.mitocet.miningprofit;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;

import java.util.ArrayList;
import java.util.List;

/**
 * Gemstone guide drawn while the Gemstones Sack is open (Mito, 2026-12-04): per gem what to craft up to and where to
 * sell (GemGuide), the way chosen in /kazanc satis first. A gem row runs /recipe <gem>, [x] turns it off
 * (/kazanc gemrehber). Place and size: config gemX/gemY/gemScale.
 */
public final class GemHud extends GuideBox {
	public GemHud(MiningProfitClient mod) {
		super(mod);
	}

	@Override
	protected Integer savedX() {
		return mod.config.gemX;
	}

	@Override
	protected Integer savedY() {
		return mod.config.gemY;
	}

	@Override
	protected float savedScale() {
		return mod.config.gemScale;
	}

	@Override
	protected void put(Integer x, Integer y, float scale) {
		mod.config.gemX = x;
		mod.config.gemY = y;
		mod.config.gemScale = scale;
	}

	@Override
	protected void close() {
		mod.runCommand("gemrehber");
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

	@Override
	protected boolean build(AbstractContainerScreen<?> screen) {
		List<Slot> slots = menuSlots(screen);
		String filter = filter(slots);
		List<GemGuide.Held> gems = read(slots, filter);
		// The sell plan counts on with what is read here (a filter shows one tier only).
		if (filter == null) mod.sellPlan.onGems(gems, System.currentTimeMillis());
		if (!mod.config.gemGuide) return false;
		Prices prices = mod.prices();
		List<GemGuide.Plan> plans = GemGuide.plans(gems, prices::gem, (type) -> mod.sellPlan.choice("GEM_" + type));
		lines.add(new Line("§6Gemstone rehberi", CLOSE));
		double total = 0;
		for (GemGuide.Plan p : plans) {
			lines.add(new Line(GemGuide.color(p.held().type()) + "§l" + p.held().name() + "§r §f" + GemGuide.head(p),
				p.total() > 0 ? "§a" + Format.coins(p.total()) : "", "§eTıkla: /" + GemGuide.command(p), () -> mod.gemClick(p)));
			String d = GemGuide.detail(p);
			if (!d.isEmpty()) lines.add(new Line("§7  " + d, ""));
			total += p.total();
		}
		if (plans.isEmpty()) lines.add(new Line("§7Sack'te gem yok (ya da okunamadı).", ""));
		else lines.add(new Line("§fToplam", "§a" + Format.coins(total)));
		if (!plans.isEmpty() && (!prices.loaded() || plans.stream().allMatch((p) -> p.noPrice() && p.total() == 0))) {
			lines.add(new Line("§cFiyat yok: /kazanc fiyat ile yenile.", ""));
		}
		if (filter != null) lines.add(new Line("§eSack'te filtre açık (" + filter + "): sadece o tier sayıldı.", ""));
		return true;
	}
}
