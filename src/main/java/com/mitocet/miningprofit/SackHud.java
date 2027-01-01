package com.mitocet.miningprofit;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Sack guide drawn while a sack with mining materials is open (Mito, 2027-01-01), like the gem guide: what to do with
 * each material in it, the way chosen in /kazanc satis first (SellPlan). A row opens the sell screen on that
 * material, the wheel scrolls, [x] turns it off (/kazanc satis rehber). Place and size: config sackX/sackY/sackScale.
 */
public final class SackHud extends GuideBox {
	/** Materials shown at a time: the room above a menu is small. */
	private static final int SHOWN = 3;
	private int first;

	public SackHud(MiningProfitClient mod) {
		super(mod);
	}

	@Override
	protected Integer savedX() {
		return mod.config.sackX;
	}

	@Override
	protected Integer savedY() {
		return mod.config.sackY;
	}

	@Override
	protected float savedScale() {
		return mod.config.sackScale;
	}

	@Override
	protected void put(Integer x, Integer y, float scale) {
		mod.config.sackX = x;
		mod.config.sackY = y;
		mod.config.sackScale = scale;
	}

	@Override
	protected void close() {
		mod.runCommand("satis rehber");
	}

	@Override
	protected boolean build(AbstractContainerScreen<?> screen) {
		Prices prices = mod.prices();
		long now = System.currentTimeMillis();
		Set<String> ids = new HashSet<>();
		// Read also while the guide is off: the sell screen counts with it.
		for (Slot slot : menuSlots(screen)) {
			String id = mod.sellPlan.onSackItem(slot.getItem().getHoverName().getString(), lore(slot.getItem()), prices, now);
			if (id != null) ids.add(id);
		}
		if (!mod.config.sackGuide || ids.isEmpty()) return false;
		List<SellPlan.Guide> all = mod.sellPlan.guide(ids, prices);
		if (all.isEmpty()) return false;
		first = Math.max(0, Math.min(first, all.size() - SHOWN));
		lines.add(new Line("§6Sack rehberi", CLOSE));
		double total = 0;
		for (SellPlan.Guide e : all) total += e.coins();
		for (SellPlan.Guide e : all.subList(first, Math.min(all.size(), first + SHOWN))) {
			lines.add(new Line("§f§l" + e.title() + "§r §f" + e.head(), (Format.loss(e.coins()) ? "§c" : "§a") + Format.coins(e.coins()),
				"§eTıkla: satış ekranında aç", () -> mod.openSellFromSack(e.family())));
			if (!e.detail().isEmpty()) lines.add(new Line("§7  " + e.detail(), ""));
		}
		if (all.size() > SHOWN) lines.add(new Line("§7" + (first + 1) + "–" + (first + SHOWN) + " / " + all.size() + " malzeme (tekerlekle kaydır)", ""));
		lines.add(new Line("§fToplam", "§a" + Format.coins(total)));
		if (mod.sellPlan.loadedAt == 0) lines.add(new Line("§eAçmadığın sack'ler sayılmadı: /kazanc satis", ""));
		return true;
	}

	/** The mouse wheel over the box. */
	public boolean scroll(double mx, double my, double amount) {
		if (!inside(mx, my) || amount == 0) return false;
		first = Math.max(0, first - (int) Math.signum(amount));
		return true;
	}

	/** A sack was opened: from the top again. */
	public void opened() {
		first = 0;
	}
}
