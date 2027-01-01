package com.mitocet.miningprofit;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * /kazanc gecmis: every saved session on the left (newest first, the running one on top), the
 * chosen one's details on the right (what it earned from, the API sack check), and buttons to
 * add what the check found missing (Düzelt), check again, delete it or delete them all.
 * Ticking the boxes shows the total of those sessions instead, and the buttons change all of them.
 */
public final class HistoryScreen extends Screen {
	private static final int ROW = 22;
	private static final int LINE = 11;
	/** The "Hepsini seç" row on top of the list. */
	private static final int ALL_ROW = 16;
	/** Side of a checkbox, and the width left of the row text that a click ticks. */
	private static final int BOX = 9;
	private static final int BOX_W = 20;
	private static final int PANEL = 0xC0000000;
	private static final int BORDER = 0xFF555555;
	private static final int SELECTED = 0xFF3D5A8A;
	/** Mining Fiesta mark (gold). */
	static final int FIESTA = 0xFFFFAA00;

	private final MiningProfitClient mod;
	/** Chosen session: its start, or LIVE for the session running now. */
	private long chosen = Long.MIN_VALUE;
	private static final long LIVE = -1;
	private final Selection picked = new Selection();
	/** The details show the ticked sessions together (else the clicked row). */
	private boolean showPicked;
	private double listScroll;
	private double detailScroll;
	private Button fixButton;
	private Button checkButton;
	private Button deleteButton;
	private Button autoFixButton;
	private Button keyCostButton;
	private Button tagButton;
	/** Shown instead of Düzelt and Kontrol et while the ticked sessions are shown. */
	private Button fiestaAllButton;
	private Button fixAllButton;
	private Button filterButton;
	private Button fiestaButton;
	/** The list starts lower than the details: the method filter button sits above it. */
	private int listTop;
	/** The detail lines drawn last and the first one shown, for clicks on a family (hand-put items). */
	private List<History.Line> shownLines = List.of();
	private int shownStart;
	private History.Check shownCheck;

	// Layout, set in init().
	private int listX;
	private int listW;
	private int detailX;
	private int detailW;
	private int top;
	private int bottom;
	/** The list ends higher: the Paralı corpse, Anahtar and Oto düzelt buttons sit under it. */
	private int listBottom;

	public HistoryScreen(MiningProfitClient mod) {
		super(Component.literal("Kazanç geçmişi"));
		this.mod = mod;
		// Tag reminder (Mito, 2026-12-19): open on the newest session saved without a tag.
		History.Session ask = mod.history().newestNeedsTag();
		if (ask != null) chosen = ask.start;
	}

	/** Opens with the "delete all" question first (/kazanc sifirla). */
	public static Screen confirmAll(MiningProfitClient mod) {
		HistoryScreen s = new HistoryScreen(mod);
		return s.confirmAllScreen();
	}

	@Override
	protected void init() {
		listX = 10;
		listW = Math.max(150, Math.min(240, width * 38 / 100));
		detailX = listX + listW + 8;
		detailW = width - detailX - 10;
		top = 32;
		bottom = height - 32;
		listBottom = height - 114;
		listTop = top + 24;
		int y = height - 26;
		// Mining method filter (Mito, 2026-11-29): only that tag's sessions, with their total and per hour.
		filterButton = addRenderableWidget(Button.builder(filterText(), (b) ->
			Minecraft.getInstance().gui.setScreen(new TagScreen(mod, null, TagScreen.Mode.FILTER, this)))
			.pos(listX, top).size(listW - fiestaW() - 4, 20).build());
		filterButton.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
			"Sadece bir yöntemin (etiketin) sessionlarını göster; üstte o yöntemin toplam kazancı, süresi ve saatliği yazar.")));
		// Mining Fiesta filter (Mito, 2026-12-06): Hepsi → Var → Yok.
		fiestaButton = addRenderableWidget(Button.builder(fiestaText(), (b) -> {
			mod.menuNextFiestaFilter();
			b.setMessage(fiestaText());
		}).pos(listX + listW - fiestaW(), top).size(fiestaW(), 20).build());
		fiestaButton.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
			"Var: sadece Mining Fiesta sırasında geçen sessionlar (süresinin en az yarısı). Yok: Fiesta'sız olanlar. Üstte onların toplamı ve saatliği yazar.")));
		// Same settings as /kazanc corpse and /kazanc anahtar; the list and details are drawn with it every frame,
		// so the totals change at once (retroactive).
		int third = (listW - 4) / 3;
		for (int i = 0; i < Breakdown.PAID.size(); i++) {
			String type = Breakdown.PAID.get(i);
			Button p = addRenderableWidget(Button.builder(paidCorpseText(type), (b) -> {
				mod.menuTogglePaidCorpse(type);
				b.setMessage(paidCorpseText(type));
				keyCostButton.setMessage(SettingsScreen.keyCostText(mod.config));
				keyCostButton.active = !mod.config.paidCorpses().isEmpty();
			}).pos(listX + i * (third + 2), height - 98).size(third, 20).build());
			p.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
				Breakdown.title(type) + " corpse loot'u kazanca sayılsın mı. Yeşil: sayılıyor, gri: ne loot'u ne anahtarı sayılıyor. Bütün sessionlar ve Toplam için; türü bilinmeyen eski loot sadece üçü de açıkken sayılır.")));
		}
		keyCostButton = addRenderableWidget(Button.builder(SettingsScreen.keyCostText(mod.config), (b) -> {
			mod.menuToggleKeyCost();
			b.setMessage(SettingsScreen.keyCostText(mod.config));
		}).pos(listX, height - 74).size((listW - 2) / 2, 20).build());
		keyCostButton.active = !mod.config.paidCorpses().isEmpty();
		// Food and potions off the earnings, on and off (Mito, 2027-01-01).
		Button food = addRenderableWidget(Button.builder(SettingsScreen.foodCostText(mod.config), (b) -> {
			mod.menuToggleFoodCost();
			b.setMessage(SettingsScreen.foodCostText(mod.config));
		}).pos(listX + (listW - 2) / 2 + 2, height - 74).size(listW - (listW - 2) / 2 - 2, 20).build());
		food.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
			"Kullandığın Chilled Pristine Potato, Filet O' Fortune ve Cold Resistance potunun maliyeti kazançtan ve saatlikten düşülsün mü. Bütün sessionlar ve Toplam için.")));
		autoFixButton = addRenderableWidget(Button.builder(autoFixText(), (b) -> {
			mod.menuToggleAutoFix();
			b.setMessage(autoFixText());
		}).pos(listX, height - 50).size(listW, 20).build());
		addRenderableWidget(Button.builder(Component.literal("§cHepsini sil (sıfırla)"),
			(b) -> Minecraft.getInstance().gui.setScreen(confirmAllScreen())).pos(listX, y).size(listW, 20).build());
		int gap = 4;
		int bw = (detailW - 4 * gap) / 5;
		tagButton = addRenderableWidget(Button.builder(Component.literal("Etiket"), (b) -> {
			if (showPicked) Minecraft.getInstance().gui.setScreen(new TagScreen(mod, pickedSaved(), picked.has(LIVE), this));
			else if (chosen == LIVE) Minecraft.getInstance().gui.setScreen(new TagScreen(mod, null, TagScreen.Mode.LIVE, this));
			else {
				History.Session s = chosenSession();
				if (s != null) Minecraft.getInstance().gui.setScreen(new TagScreen(mod, s, TagScreen.Mode.SESSION, this));
			}
		}).pos(detailX, y).size(bw, 20).build());
		tagButton.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
			"Seçili session'a (kutucuk işaretliyse hepsine) yöntem etiketi koy (BP5 Gemstone → Mineshaft, Dwarven Metals…). Süren session bitince etiketiyle kaydedilir.")));
		fixButton = addRenderableWidget(Button.builder(Component.literal("Düzelt"), (b) -> {
			mod.menuFix(chosenSession());
		}).pos(detailX + (bw + gap), y).size(bw, 20).build());
		checkButton = addRenderableWidget(Button.builder(Component.literal("Kontrol et"), (b) -> {
			mod.menuCheck();
		}).pos(detailX + 2 * (bw + gap), y).size(bw, 20).build());
		fiestaAllButton = addRenderableWidget(Button.builder(Component.literal("Fiesta"), (b) ->
			mod.menuSetFiestaAll(pickedSaved(), picked.has(LIVE), History.nextHand(pickedAll(System.currentTimeMillis()))))
			.pos(detailX + (bw + gap), y).size(bw, 20).build());
		fiestaAllButton.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
			"İşaretli sessionların hepsini elle Fiesta'lı yapar; tekrar basınca Hayır, sonra otomatik (modun algıladığı).")));
		fixAllButton = addRenderableWidget(Button.builder(Component.literal("Düzelt"), (b) ->
			mod.menuFixAll(pickedSaved(), picked.has(LIVE)))
			.pos(detailX + 2 * (bw + gap), y).size(bw, 20).build());
		fixAllButton.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
			"İşaretli sessionların sack kontrolünde bulunan eksiklerini hepsine ve Toplam'a ekler.")));
		deleteButton = addRenderableWidget(Button.builder(Component.literal("§cSil"), (b) -> {
			if (showPicked) {
				List<History.Session> list = pickedSaved();
				if (!list.isEmpty()) Minecraft.getInstance().gui.setScreen(confirmDeleteAll(list));
				return;
			}
			History.Session s = chosenSession();
			if (s != null) Minecraft.getInstance().gui.setScreen(confirmDelete(s));
		}).pos(detailX + 3 * (bw + gap), y).size(bw, 20).build());
		addRenderableWidget(Button.builder(Component.literal("Kapat"), (b) -> Minecraft.getInstance().gui.setScreen(null))
			.pos(detailX + 4 * (bw + gap), y).size(detailW - 4 * (bw + gap), 20).build());
	}

	private Component filterText() {
		String f = mod.history().activeFilter();
		return Component.literal("Yöntem: " + (f == null ? "Hepsi" : (f.equals(History.UNTAGGED) ? "§7" : "§d") + History.filterName(f)));
	}

	private int fiestaW() {
		return Math.max(70, listW * 2 / 5);
	}

	private Component fiestaText() {
		String f = mod.history().activeFiestaFilter();
		return Component.literal("Fiesta: " + (f == null ? "Hepsi" : f.equals(History.FIESTA_YES) ? "§6Var" : "§7Yok"));
	}

	/** Green while its loot counts, grey while not (the buttons are too narrow for more). */
	private Component paidCorpseText(String type) {
		return Component.literal((mod.config.paidCorpses().contains(type) ? "§a" : "§7") + Breakdown.title(type));
	}

	private Component autoFixText() {
		return Component.literal("Oto düzelt: " + (mod.config.autoFix ? "§aAçık" : "Kapalı"));
	}

	private Screen confirmAllScreen() {
		long now = System.currentTimeMillis();
		int n = mod.history().sessions.size();
		double total = Tracker.net(mod.tracker.totalCoins, mod.tracker.totalBreakdown, mod.config.corpses());
		return new ConfirmScreen((yes) -> {
			if (yes) mod.menuDeleteAll();
			Minecraft.getInstance().gui.setScreen(this);
		}, Component.literal("Bütün sessionlar silinsin mi?"),
			Component.literal(n + " session ve Toplam (" + Format.count(total) + ", " + Format.time(mod.tracker.totalMs(now))
				+ ") silinir" + (mod.hasLiveSession(now) ? "; şu anki session kalır" : "") + ". Geri alınamaz."));
	}

	private Screen confirmDelete(History.Session s) {
		double coins = Tracker.net(s.coins, s.breakdown, mod.config.corpses());
		double total = Tracker.net(mod.tracker.totalCoins, mod.tracker.totalBreakdown, mod.config.corpses());
		return new ConfirmScreen((yes) -> {
			if (yes) {
				mod.menuDelete(s);
				chosen = Long.MIN_VALUE;
			}
			Minecraft.getInstance().gui.setScreen(this);
		}, Component.literal("Bu session silinsin mi?"),
			Component.literal(History.date(s.start) + " · " + Format.time(s.ms) + " · " + Format.count(coins) + " coin. Toplam "
				+ Format.count(total) + " → " + Format.count(Math.max(0, total - coins)) + " olur. Geri alınamaz."));
	}

	private Screen confirmDeleteAll(List<History.Session> list) {
		History.Sum sum = History.sumOf(list, mod.config.corpses());
		double total = Tracker.net(mod.tracker.totalCoins, mod.tracker.totalBreakdown, mod.config.corpses());
		return new ConfirmScreen((yes) -> {
			if (yes) for (History.Session s : list) mod.menuDelete(s);
			Minecraft.getInstance().gui.setScreen(this);
		}, Component.literal("Seçilen " + list.size() + " session silinsin mi?"),
			Component.literal(Format.time(sum.ms()) + " · " + Format.count(sum.coins()) + " coin"
				+ (picked.has(LIVE) ? " (şu anki session kalır)" : "") + ". Toplam "
				+ Format.count(total) + " → " + Format.count(Math.max(0, total - sum.coins())) + " olur. Geri alınamaz."));
	}

	private static List<Long> ids(List<History.Session> rows) {
		List<Long> out = new ArrayList<>();
		for (History.Session s : rows) out.add(id(s));
		return out;
	}

	/** The ticked saved sessions, newest first. */
	private List<History.Session> pickedSaved() {
		List<History.Session> out = new ArrayList<>();
		for (History.Session s : mod.history().newestFirst()) if (picked.has(s.start)) out.add(s);
		return out;
	}

	/** The ticked sessions with the running one if it is ticked. */
	private List<History.Session> pickedAll(long now) {
		List<History.Session> out = pickedSaved();
		if (picked.has(LIVE)) out.add(0, mod.liveRecord(now));
		return out;
	}

	/** The rows of the list (only the chosen method's): null = the session running now. */
	private List<History.Session> entries(long now) {
		List<History.Session> out = new ArrayList<>();
		String f = mod.history().activeFilter();
		String fi = mod.history().activeFiestaFilter();
		if (mod.hasLiveSession(now) && History.matches(mod.history().liveTag, f) && History.matchesFiesta(mod.liveRecord(now), fi)) out.add(null);
		for (History.Session s : mod.history().newestFirst()) if (History.matches(s.tag, f) && History.matchesFiesta(s, fi)) out.add(s);
		return out;
	}

	/** The chosen saved session (null = the live one or none). */
	private History.Session chosenSession() {
		return chosen == LIVE || chosen == Long.MIN_VALUE ? null : mod.history().find(chosen);
	}

	private static long id(History.Session s) {
		return s == null ? LIVE : s.start;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		long now = System.currentTimeMillis();
		List<History.Session> rows = entries(now);
		// Nothing chosen yet (or it was deleted): the newest.
		boolean found = false;
		for (History.Session s : rows) if (id(s) == chosen) found = true;
		if (!found) chosen = rows.isEmpty() ? Long.MIN_VALUE : id(rows.get(0));
		List<Long> rowIds = ids(rows);
		picked.keepOnly(rowIds);
		if (picked.isEmpty()) showPicked = false;
		List<History.Session> many = pickedAll(now);
		boolean live = chosen == LIVE;
		History.Session sel = live ? mod.liveRecord(now) : chosenSession();

		double missing = sel != null && sel.check != null ? sel.check.missingCoins() : 0;
		fixButton.active = missing > 0;
		fixButton.setMessage(Component.literal(missing > 0 ? "Düzelt: +" + Format.coins(missing) : "Düzelt"));
		checkButton.active = mod.canCheck(live ? null : sel);
		deleteButton.active = !live && sel != null;
		tagButton.active = sel != null;
		tagButton.setMessage(Component.literal(!live && History.needsTag(sel) ? "§eEtiket koy!" : "Etiket"));
		fixButton.visible = checkButton.visible = !showPicked;
		fiestaAllButton.visible = fixAllButton.visible = showPicked;
		if (showPicked) {
			// The buttons change every ticked session.
			int saved = many.size() - (picked.has(LIVE) ? 1 : 0);
			double all = History.missingOf(many);
			tagButton.active = true;
			tagButton.setMessage(Component.literal("Etiket (" + many.size() + ")"));
			fiestaAllButton.setMessage(Component.literal("Fiesta (" + many.size() + ")"));
			fixAllButton.active = all > 0;
			fixAllButton.setMessage(Component.literal(all > 0 ? "Düzelt: +" + Format.coins(all) : "Düzelt"));
			deleteButton.active = saved > 0;
			deleteButton.setMessage(Component.literal("§cSil (" + saved + ")"));
		} else {
			deleteButton.setMessage(Component.literal("§cSil"));
		}
		filterButton.setMessage(filterText());
		fiestaButton.setMessage(fiestaText());

		super.extractRenderState(g, mouseX, mouseY, a);

		double total = Tracker.net(mod.tracker.totalCoins, mod.tracker.totalBreakdown, mod.config.corpses());
		g.centeredText(font, title, width / 2, 8, History.HEAD);
		long totalMs = mod.tracker.totalMs(now);
		// Overall hourly profit: Toplam coins over Toplam active time (same as the HUD's Toplam tab).
		String filter = mod.history().activeFilter();
		String fiesta = mod.history().activeFiestaFilter();
		if (!many.isEmpty()) {
			History.Sum sum = History.sumOf(many, mod.config.corpses());
			g.centeredText(font, Component.literal("§bSeçilen " + sum.count() + " session" + sumText(sum, total, totalMs)), width / 2, 19, History.MUTED);
		} else if (filter == null && fiesta == null) {
			g.centeredText(font, Component.literal("Toplam: " + (Format.loss(total) ? "§c" : "") + Format.count(total) + "§r coin · " + Format.time(totalMs)
				+ " · " + (Format.loss(total) ? "§c" : "§e") + Format.coins(Tracker.perHour(total, totalMs)) + "/sa§r · " + mod.history().sessions.size() + " session"),
				width / 2, 19, History.MUTED);
		} else {
			// Only this method / Fiesta or not: those sessions (the running one too if it passes) added up.
			History.Sum sum = mod.history().sum(filter, fiesta, mod.hasLiveSession(now) ? mod.liveRecord(now) : null, mod.config.corpses());
			String name = filter == null ? "" : filter.equals(History.UNTAGGED) ? "§7Etiketsiz" : "§d" + filter;
			if (fiesta != null) name += (name.isEmpty() ? "" : "§7 + ") + (fiesta.equals(History.FIESTA_YES) ? "§6Fiesta'lı" : "§7Fiesta'sız");
			g.centeredText(font, Component.literal(name + " §7(" + sum.count() + " session)" + sumText(sum, total, totalMs)),
				width / 2, 19, History.MUTED);
		}

		g.text(font, "Sayılan paralı corpse'lar:", listX + 2, height - 109, History.MUTED, true);

		// List.
		box(g, listX, listTop, listW, listBottom - listTop);
		int rowsTop = listTop + ALL_ROW;
		int visible = (listBottom - rowsTop - 4) / ROW;
		if (!rows.isEmpty()) {
			checkbox(g, listX + 6, listTop + 4, picked.all(rowIds), !picked.isEmpty());
			String n = clearText();
			int nx = listX + listW - 6 - font.width(n);
			if (picked.isEmpty() || listX + BOX_W + font.width("Hepsini seç") + 6 <= nx) g.text(font, "Hepsini seç", listX + BOX_W, listTop + 5, History.TEXT, true);
			if (!picked.isEmpty()) g.text(font, n, nx, listTop + 5, History.CAT, true);
			g.fill(listX + 2, rowsTop, listX + listW - 2, rowsTop + 1, BORDER);
		}
		listScroll = Math.max(0, Math.min(listScroll, Math.max(0, rows.size() - visible)));
		int first = (int) listScroll;
		if (rows.isEmpty()) g.text(font, filter == null && fiesta == null ? "Kayıtlı session yok." : "Bu filtrede session yok.", listX + 6, listTop + 6, History.MUTED, true);
		for (int i = first; i < rows.size() && i < first + visible; i++) {
			History.Session s = rows.get(i);
			int y = rowsTop + 2 + (i - first) * ROW;
			if (!showPicked && id(s) == chosen) g.fill(listX + 2, y, listX + listW - 2, y + ROW - 1, SELECTED);
			History.Session r = s == null ? mod.liveRecord(now) : s;
			double coins = Tracker.net(r.coins, r.breakdown, mod.config.corpses());
			String name = s == null ? (mod.tracker.running() ? "Şu anki session" : "Şu anki (durdu)") : History.date(s.start);
			String value = Format.coins(coins);
			int valueX = listX + listW - 6 - font.width(value);
			int textX = listX + BOX_W;
			checkbox(g, listX + 6, y + 6, picked.has(id(s)), false);
			g.text(font, name, textX, y + 2, s == null ? History.HEAD : History.TEXT, true);
			g.text(font, value, valueX, y + 2, Format.loss(coins) ? History.BAD : History.GOOD, true);
			// Method tag next to the date (first row), cut short so it never reaches the coins. Filtered, every row
			// has the same tag, so it is left out there.
			// Mining Fiesta mark right after the date ("Fiesta" / "Fiesta %40"), then the tag.
			int tagX = textX + font.width(name + "  ");
			String mark = History.fiestaMark(r);
			if (mark != null && tagX + font.width(mark) <= valueX - 6) {
				g.text(font, mark, tagX, y + 2, FIESTA, true);
				tagX += font.width(mark + "  ");
			}
			if (History.needsTag(s) && tagX + font.width("etiket yok!") <= valueX - 6) {
				g.text(font, "etiket yok!", tagX, y + 2, History.WARN, true);
			} else if (filter == null && r.tag != null && !r.tag.isEmpty()) {
				g.text(font, fit(r.tag, valueX - 6 - tagX), tagX, y + 2, TagScreen.TAG, true);
			}
			String info = Format.time(r.ms) + " · " + Format.coinsRed(Tracker.perHour(coins, r.ms)) + "/sa";
			g.text(font, fit(info, listX + listW - 6 - textX), textX, y + 12, History.MUTED, true);
			String st = History.status(r.check);
			int stX = textX + font.width(info + "  ");
			if (stX + font.width(st) <= listX + listW - 6) g.text(font, st, stX, y + 12, History.statusColor(r.check), true);
		}

		// Details.
		box(g, detailX, top, detailW, bottom - top);
		shownLines = List.of();
		shownCheck = null;
		List<History.Line> lines;
		if (showPicked) {
			lines = History.sumLines(many, mod.config.corpses());
		} else {
			if (sel == null) return;
			String head = live ? "Şu anki session · " + Format.time(sel.ms)
				: History.date(sel.start) + " – " + History.clock(sel.end) + " · " + Format.time(sel.ms);
			if (sel.check != null) sel.check.fillFamilies(mod.prices());
			lines = History.lines(sel, head, mod.config.corpses());
		}
		int fits = (bottom - top - 8) / LINE;
		detailScroll = Math.max(0, Math.min(detailScroll, Math.max(0, lines.size() - fits)));
		int start = (int) detailScroll;
		shownLines = lines;
		shownStart = start;
		shownCheck = showPicked ? null : sel.check;
		int x = detailX + 6;
		int right = detailX + detailW - 6;
		for (int i = start; i < lines.size() && i < start + fits; i++) {
			History.Line l = lines.get(i);
			int y = top + 5 + (i - start) * LINE;
			int rw = l.right().isEmpty() ? 0 : font.width(l.right());
			g.text(font, fit(l.text(), right - x - rw - 6), x, y, l.color(), true);
			if (rw > 0) g.text(font, l.right(), right - rw, y, l.rightColor(), true);
		}
		if (lines.size() > fits) g.text(font, "↕", right - font.width("↕"), bottom - 11, History.MUTED, true);
	}

	/** ": coins · time · per hour (Hepsi: …)" of a group, after its name in the title line. */
	private static String sumText(History.Sum sum, double total, long totalMs) {
		return "§7: " + (Format.loss(sum.coins()) ? "§c" : "") + Format.count(sum.coins()) + "§7 coin · " + Format.time(sum.ms()) + " · "
			+ (Format.loss(sum.coins()) ? "§c" : "§e") + Format.coins(sum.perHour()) + "/sa  §8(Hepsi: "
			+ (Format.loss(total) ? "§c" : "") + Format.coins(total) + "§8 · "
			+ (Format.loss(total) ? "§c" : "") + Format.coins(Tracker.perHour(total, totalMs)) + "/sa§8)";
	}

	private String clearText() {
		return picked.size() + " seçili · temizle";
	}

	/** A small checkbox: ticked, partly ({@code some}: a dash) or empty. */
	private static void checkbox(GuiGraphicsExtractor g, int x, int y, boolean on, boolean some) {
		g.fill(x, y, x + BOX, y + BOX, 0xFFAAAAAA);
		g.fill(x + 1, y + 1, x + BOX - 1, y + BOX - 1, 0xFF000000);
		if (on) {
			int[] tick = {3, 4, 5, 4, 3, 2};
			for (int i = 0; i < tick.length; i++) g.fill(x + 2 + i, y + tick[i], x + 3 + i, y + tick[i] + 2, History.GOOD);
		} else if (some) {
			g.fill(x + 2, y + 4, x + BOX - 2, y + 5, History.GOOD);
		}
	}

	private static void box(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		g.fill(x - 1, y - 1, x + w + 1, y + h + 1, BORDER);
		g.fill(x, y, x + w, y + h, PANEL);
	}

	/** Cuts text to a width (with "…"). */
	private String fit(String s, int w) {
		if (w <= 0) return "";
		if (font.width(s) <= w) return s;
		String dots = "…";
		int n = s.length();
		while (n > 0 && font.width(s.substring(0, n) + dots) > w) n--;
		return s.substring(0, n) + dots;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
		if (super.mouseClicked(e, doubleClick)) return true;
		double mx = e.x();
		double my = e.y();
		if (mx >= listX && mx < listX + listW && my >= listTop && my < listTop + ALL_ROW) {
			// "Hepsini seç" on the left; on the right "N seçili" shows their total again, "temizle" unticks all.
			List<Long> rows = ids(entries(System.currentTimeMillis()));
			int right = listX + listW - 6;
			if (!picked.isEmpty() && mx >= right - font.width("temizle")) picked.clear();
			else if (picked.isEmpty() || mx < right - font.width(clearText())) picked.toggleAll(rows);
			showPicked = !picked.isEmpty();
			detailScroll = 0;
			return true;
		}
		int rowsTop = listTop + ALL_ROW;
		if (mx >= listX && mx < listX + listW && my >= rowsTop + 2 && my < listBottom) {
			int i = (int) listScroll + (int) ((my - rowsTop - 2) / ROW);
			List<History.Session> rows = entries(System.currentTimeMillis());
			// Below the last whole row nothing is drawn, so nothing is clicked.
			if (i >= (int) listScroll + (listBottom - rowsTop - 4) / ROW) return true;
			if (i >= 0 && i < rows.size()) {
				if (mx < listX + BOX_W) {
					picked.click(ids(rows), id(rows.get(i)), e.hasShiftDown());
					showPicked = !picked.isEmpty();
				} else {
					showPicked = false;
					chosen = id(rows.get(i));
				}
				detailScroll = 0;
			}
			return true;
		}
		// The Fiesta line: mark the session by hand (as detected → Evet → Hayır).
		if (mx >= detailX && mx < detailX + detailW && my >= top + 5 && my < bottom) {
			int i = shownStart + (int) ((my - top - 5) / LINE);
			if (i >= 0 && i < shownLines.size() && History.FIESTA_CLICK.equals(shownLines.get(i).click())) {
				mod.menuToggleFiesta(chosen == LIVE ? null : chosenSession());
				return true;
			}
		}
		// A family with items put into the sacks by hand: take them off Düzelt (or count them again).
		if (shownCheck != null && mx >= detailX && mx < detailX + detailW && my >= top + 5 && my < bottom) {
			int i = shownStart + (int) ((my - top - 5) / LINE);
			if (i >= 0 && i < shownLines.size() && shownLines.get(i).click() != null) {
				mod.menuToggleHand(shownCheck, shownLines.get(i).click());
				return true;
			}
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
