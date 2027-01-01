package com.mitocet.miningprofit;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * /kazanc (or its key in Controls): every command and setting as a button. Each button runs the
 * same /kazanc command, so the menu and the chat commands always do the same thing.
 * Labels show the setting as it is now, so changes are not confirmed in chat (Mito, 2026-12-24);
 * only results and errors are written there.
 */
public final class SettingsScreen extends Screen {
	private static final int ROW = 22;
	private static final int H = 20;
	/** Room above the forge plan buttons for their heading. */
	private static final int FORGE_HEAD = 12;

	private final MiningProfitClient mod;

	private Button start;
	private Button pause;
	private Button end;
	private Button check;
	private Button warnings;
	private Button tag;
	private Button size;
	private Button tab;
	private Button stopped;
	/** One per Breakdown.PAID. */
	private final Button[] paidCorpses = new Button[Breakdown.PAID.size()];
	private Button keyCost;
	private Button foodCost;
	private Button meter;
	private Button sackGuide;
	private Button sackMsg;
	private Button autoFix;
	private Button idle;
	private Button idleDown;
	private Button keySave;
	private Button keyDelete;
	private Button notify;
	private Button log;
	private Button list;
	private Button listRefresh;
	private Button listDelete;
	private Button gem;
	private Button shaft;
	private Button food;
	private Button loadout;
	private Button mineLoadout;
	private Button spawnLoadout;
	private Button fiesta;
	private EditBox keyBox;

	private int colW;
	private int[] colX;
	private int top;

	public SettingsScreen(MiningProfitClient mod) {
		super(Component.literal("Mining Profit Calc — Ayarlar"));
		this.mod = mod;
	}

	private Button add(int col, int row, Component text, String tip, Button.OnPress press) {
		return add(colX[col], top + row * ROW, colW, text, tip, press);
	}

	private Button add(int x, int y, int w, Component text, String tip, Button.OnPress press) {
		Button b = addRenderableWidget(Button.builder(text, press).pos(x, y).size(w, H).build());
		if (tip != null) b.setTooltip(Tooltip.create(Component.literal(tip)));
		return b;
	}

	/** Runs /kazanc <sub> without a confirmation in chat (results and errors still come). */
	private void run(String sub) {
		mod.runFromMenu(sub);
	}

	/** Runs /kazanc <sub> with the menu closed, for answers that are read in chat. */
	private void runInChat(String sub) {
		Minecraft.getInstance().gui.setScreen(null);
		mod.runCommand(sub);
	}

	@Override
	protected void init() {
		mod.refreshKey();
		int gap = 8;
		colW = Math.min(170, (width - 20 - 2 * gap) / 3);
		int x0 = (width - 3 * colW - 2 * gap) / 2;
		colX = new int[] { x0, x0 + colW + gap, x0 + 2 * (colW + gap) };
		top = 46;
		int half = (colW - 4) / 2;
		int wide = colW * 3 / 5;

		// Session.
		start = add(colX[0], top, half, Component.literal("Başlat"),
			"Yeni session başlatır (/kazanc baslat).", (b) -> run("baslat"));
		pause = add(colX[0] + half + 4, top, colW - half - 4, Component.literal("Durdur"),
			"Durdurur ya da durdurulan session'a devam eder (/kazanc dur, /kazanc devam).",
			(b) -> run(mod.tracker.running() ? "dur" : "devam"));
		end = add(0, 1, Component.literal("Bitir (geçmişe kaydet)"),
			"Session'ı bitirir, özeti sohbete yazar ve geçmişe kaydeder (/kazanc bitir).", (b) -> run("bitir"));
		add(colX[0], top + 2 * ROW, half, Component.literal("Geçmiş…"), "Session geçmişi menüsü (/kazanc gecmis).", (b) -> run("gecmis"));
		tag = add(colX[0] + half + 4, top + 2 * ROW, colW - half - 4, Component.literal("Etiket…"),
			"Şu anki session'a yöntem etiketi koy (/kazanc etiket). Bitince etiketiyle kaydedilir; geçmişte yönteme göre süzülür.",
			(b) -> run("etiket"));
		check = add(0, 3, Component.literal("Sack kontrolü (API)"),
			"Sack sayılarını Hypixel API ile karşılaştırır (/kazanc kontrol). API anahtarı gerekir.", (b) -> run("kontrol"));
		warnings = add(0, 4, Component.literal("Uyarılar"),
			"Bu session'daki uyarıları sohbete yazar (/kazanc uyari).", (b) -> runInChat("uyari"));
		add(colX[0], top + 5 * ROW, half, Component.literal("Özet"),
			"Session ve Toplam özetini sohbete yazar (/kazanc ozet).", (b) -> runInChat("ozet"));
		fiesta = add(colX[0] + half + 4, top + 5 * ROW, colW - half - 4, Component.empty(),
			"Mining Fiesta şu an açık mı (tab listesi, Cole'un perk'i ya da Fiesta dropı) ve bu session'ın ne kadarı Fiesta'da geçti; sohbete yazar (/kazanc fiesta). Geçmişte Fiesta filtresi var.",
			(b) -> runInChat("fiesta"));

		// Box and counting.
		size = add(1, 0, Component.empty(), "Büyük: kazanç başlıklara ayrılmış. Küçük: kazanç, saatlik, süre (/kazanc buyuk, /kazanc kucuk).",
			(b) -> run(mod.config.big ? "kucuk" : "buyuk"));
		tab = add(1, 1, Component.empty(), "Kutuda Session ile Toplam arasında geçer (/kazanc sekme).", (b) -> run("sekme"));
		stopped = add(1, 2, Component.empty(), "Session durmuşken kutu görünsün mü (/kazanc goster, /kazanc gizle).",
			(b) -> run(mod.config.showStopped ? "gizle" : "goster"));
		keyCost = add(colX[1], top + 3 * ROW, half, Component.empty(),
			"Paralı corpse'larda kullanılan anahtarların fiyatı kazançtan düşülsün mü (/kazanc anahtar). Sadece aşağıda açık olan türlerin anahtarı. Geriye dönük.",
			(b) -> run("anahtar"));
		// Mito, 2027-01-01.
		foodCost = add(colX[1] + half + 4, top + 3 * ROW, colW - half - 4, Component.empty(),
			"Yediğin Chilled Pristine Potato, Filet O' Fortune ve içtiğin Cold Resistance potunun maliyeti kazançtan ve saatlikten düşülsün mü (/kazanc yemek). Kapalıyken de kaydedilir, istediğin zaman açınca eski sessionlarda da düşer.",
			(b) -> run("yemek"));
		autoFix = add(1, 4, Component.empty(),
			"Açıkken sack kontrolünde bulunan eksikler kendiliğinden eklenir (geçmiş menüsündeki ile aynı).",
			(b) -> mod.menuToggleAutoFix());
		idleDown = add(colX[1], top + 5 * ROW, 20, Component.literal("−"), "30 sn azalt (0 = hiç durmasın).",
			(b) -> run("bosta " + Math.max(0, mod.config.idleSeconds - 30)));
		idle = add(colX[1] + 22, top + 5 * ROW, colW - 44, Component.empty(),
			"Bu kadar süre kazanç gelmezse süre durur, ilk kazançta devam eder (/kazanc bosta <sn>).", (b) -> {});
		add(colX[1] + colW - 20, top + 5 * ROW, 20, Component.literal("+"), "30 sn artır.",
			(b) -> run("bosta " + Math.min(3600, mod.config.idleSeconds + 30)));

		// Forge plan shopping list (from the site), independent of counting. Own heading like the columns (Mito, 2026-11-15).
		int forgeY = forgeTop();
		// Each column split in two so every forge subcommand has a button (rule: every command in the menu).
		add(colX[0], forgeY, half, Component.literal("Panodan yükle"),
			"Forge planını panodan yükler (sitedeki 'Moda gönder' çalışırsa gerekmez). Sitede Forge planı sekmesi → 'Mod için kopyala'dan sonra bas: alışveriş listesi solda açılır (/kazanc forge yukle). Sack ve storage sayıları API'den alınır (/kazanc forge yenile).",
			(b) -> runInChat("forge yukle"));
		listRefresh = add(colX[0] + half + 4, forgeY, colW - half - 4, Component.literal("Yenile"),
			"Listedeki sack ve storage sayılarını API'den tekrar alır (/kazanc forge yenile). API anahtarı gerekir.",
			(b) -> run("forge yenile"));
		list = add(colX[1], forgeY, half, Component.empty(),
			"Forge planı listesini solda göster/gizle (/kazanc forge). Kazanç sayımından bağımsız. Envanter/menü açıkken menünün soluna yapışır, satıra tıkla: craft → tarif ekranı, al → Bazaar + miktar panoya.",
			(b) -> run("forge"));
		listDelete = add(colX[1] + half + 4, forgeY, colW - half - 4, Component.literal("Planı sil"),
			"Yüklü forge planını ve soldaki listeyi siler (/kazanc forge sil).", (b) -> run("forge sil"));
		// Gemstones Sack guide, under the forge buttons.
		gem = add(colX[0], forgeY + ROW, wide, Component.empty(),
			"Gemstones Sack'i açınca her gemin neye craftlanıp nereye satılacağını gösteren kutu (/kazanc gemrehber). Satıra tıkla: /recipe <gem>.",
			(b) -> run("gemrehber"));
		add(colX[0] + wide + 4, forgeY + ROW, colW - wide - 4, Component.literal("Yerini sıfırla"),
			"Kutuyu varsayılan yerine (sack menüsünün üstü) ve boyutuna döndürür (/kazanc gemrehber yer).", (b) -> run("gemrehber yer"));
		add(colX[1], forgeY + ROW, colW, Component.literal("Satış planı"),
			"Sack'lerindekileri en kârlı nasıl satacağın: malzemeler, sitedeki yöntemler (seçebilirsin) ve adımlar (/kazanc satis). Sack sayıları için API anahtarı gerekir.",
			(b) -> run("satis"));
		sackGuide = add(colX[2], forgeY + ROW, wide, Component.empty(),
			"Bir sack'i açınca içindeki mining malzemeleriyle ne yapacağını gösteren kutu (/kazanc satis rehber). Satıra tıkla: satış ekranında açılır.",
			(b) -> run("satis rehber"));
		add(colX[2] + wide + 4, forgeY + ROW, colW - wide - 4, Component.literal("Yerini sıfırla"),
			"Sack rehberini varsayılan yerine (sack menüsünün üstü) ve boyutuna döndürür (/kazanc satis rehber yer).", (b) -> run("satis rehber yer"));

		// Mineshaft check, under its own heading below the forge plan.
		int shaftY = shaftTop();
		shaft = add(colX[0], shaftY, colW, Component.empty(),
			"Mineshaft'e girince türünü ve Lapis corpse sayısını okuyup kazmaya değer mi yazar (/kazanc mineshaft). En az kaç Lapis gerektiği sitede: Mineshaft sekmesi → 'Moda gönder'.",
			(b) -> run("mineshaft"));
		add(colX[1], shaftY, half, Component.literal("Panodan yükle"),
			"Sitede 'Mod için kopyala'dan sonra bas (/kazanc mineshaft yukle). 'Moda gönder' butonu çalışıyorsa gerekmez.",
			(b) -> runInChat("mineshaft yukle"));
		add(colX[1] + half + 4, shaftY, colW - half - 4, Component.literal("Ayarları yaz"),
			"Her gemstone için en az kaç Lapis corpse gerektiğini sohbete yazar (/kazanc mineshaft liste).",
			(b) -> runInChat("mineshaft liste"));
		// Food and loadout reminders (Mito, 2026-12-25).
		food = add(colX[2], shaftY, colW, Component.empty(),
			"Kazmaya değer mineshaft'te Chilled Pristine Potato ve Cold Resistance potu (Parrot takılıyken), herhangi bir yerde kazarken Filet O' Fortune aktif değilse ekranda yazar; kazarken biterse sesli uyarır (/kazanc hatirlat yemek).",
			(b) -> run("hatirlat yemek"));
		mineLoadout = add(colX[0], shaftY + ROW, colW, Component.empty(),
			"Mineshaft kazarken giydiğin loadout. Değiştirmek için o loadout'u oyunda giy, sonra buna bas (/kazanc hatirlat kazma <ad>).", (b) -> run("hatirlat kazma"));
		spawnLoadout = add(colX[1], shaftY + ROW, colW, Component.empty(),
			"Mineshaft ararken giydiğin loadout. Değiştirmek için o loadout'u oyunda giy, sonra buna bas (/kazanc hatirlat spawn <ad>).", (b) -> run("hatirlat spawn"));
		loadout = add(colX[2], shaftY + ROW, half, Component.empty(),
			"Kazmaya değer mineshaft'e girince kazma loadout'unu, çıkınca (kazma loadout'u üstündeyse) spawn loadout'unu hatırlatır (/kazanc hatirlat loadout).", (b) -> run("hatirlat loadout"));
		meter = add(colX[2] + half + 4, shaftY + ROW, colW - half - 4, Component.empty(),
			"Vanguard corpse'lu mineshaft'te RNG Meter dolu ama drop seçili değilse ekranda yazar, bir kez sesli uyarır (/kazanc hatirlat meter). Meter'ı bilmesi için RNG Meter menüsünü bir kez açman yeter.",
			(b) -> run("hatirlat meter"));

		// Paid corpses, one button per type (Mito, 2026-12-23).
		for (int i = 0; i < paidCorpses.length; i++) {
			String type = Breakdown.PAID.get(i);
			paidCorpses[i] = add(colX[i], corpseTop(), colW, Component.empty(),
				Breakdown.title(type) + " corpse loot'u kazanca sayılsın mı (/kazanc corpse " + type.toLowerCase(java.util.Locale.ROOT)
					+ "). Kapalıysa loot'u da anahtarı da sayılmaz. Geriye dönük; türü bilinmeyen eski loot sadece üçü de açıkken sayılır.",
				(b) -> run("corpse " + type.toLowerCase(java.util.Locale.ROOT)));
		}

		// API and other.
		keyBox = new EditBox(font, colX[2], top + 10, colW, 16, Component.literal("API anahtarı"));
		keyBox.setMaxLength(64);
		keyBox.setTooltip(Tooltip.create(Component.literal("developer.hypixel.net anahtarını buraya yapıştır, Kaydet'e bas (/kazanc api <anahtar>). Sadece bu bilgisayarda saklanır. Siteyle eşitlemek için: sitede Profil ve ayarlar → 'Modla eşleştir'.")));
		addRenderableWidget(keyBox);
		keySave = add(colX[2], top + 30, half, Component.literal("Kaydet"), "Kutudaki anahtarı kaydeder ve dener.", (b) -> {
			String k = keyBox.getValue().trim();
			if (k.isEmpty()) return;
			keyBox.setValue("");
			run("api " + k);
		});
		keyDelete = add(colX[2] + half + 4, top + 30, colW - half - 4, Component.literal("Sil"),
			"Kayıtlı API anahtarını siler (/kazanc api sil).", (b) -> run("api sil"));
		add(colX[2], top + 30 + ROW, colW, Component.literal("Fiyatları yenile"),
			"Fiyatları siteden hemen yeniden alır (/kazanc fiyat).", (b) -> run("fiyat"));
		add(colX[2], top + 30 + 2 * ROW, colW, Component.literal("Güncelle (v" + mod.version() + ")"),
			"Yeni sürüm var mı bakar; varsa sohbette indirilsin mi diye sorar, [Evet]'e basınca indirir (/kazanc update).", (b) -> run("update"));
		notify = add(colX[2], top + 30 + 3 * ROW, colW, Component.empty(),
			"Oyun açılınca yeni sürüm varsa indirilsin mi diye sorsun mu (/kazanc update bildirim).", (b) -> run("update bildirim"));
		log = add(colX[2], top + 30 + 4 * ROW, colW, Component.empty(),
			"Okunan mesajları config klasöründeki kayıt dosyasına yazar (/kazanc kayit).", (b) -> run("kayit"));
		add(colX[2], top + 30 + 5 * ROW, colW, Component.literal("Yardım (komut listesi)"),
			"Bütün komutları sohbete yazar (/kazanc help).", (b) -> runInChat("help"));
		sackMsg = add(colX[2], top + 30 + 6 * ROW, colW, Component.empty(),
			"[Sacks] mesajları sohbette görünsün mü (/kazanc sackmesaj). Gizliyken de mod okur ve sayar.", (b) -> run("sackmesaj"));

		// Bottom.
		int y = height - 26;
		int bw = (3 * colW + 2 * gap - gap) / 2;
		add(colX[0], y, bw, Component.literal("§cHepsini sil (sıfırla)"),
			"Bütün kayıtlı sessionları siler, onay sorar (/kazanc sifirla).", (b) -> run("sifirla"));
		add(colX[0] + bw + gap, y, 3 * colW + 2 * gap - bw - gap, Component.literal("Kapat"), null,
			(b) -> Minecraft.getInstance().gui.setScreen(null));
		refresh();
	}

	/** The forge plan buttons sit under their own heading, below the Session and box columns. */
	private int forgeTop() {
		return top + 6 * ROW + FORGE_HEAD;
	}

	/** The mineshaft buttons sit under their own heading, below the forge plan and gem guide rows. */
	private int shaftTop() {
		return forgeTop() + 2 * ROW + FORGE_HEAD;
	}

	/** Paid corpse types, under their own heading below the mineshaft buttons. */
	private int corpseTop() {
		return shaftTop() + 2 * ROW + FORGE_HEAD;
	}

	private static Component onOff(String name, boolean on) {
		return Component.literal(name + ": " + (on ? "§aAçık" : "Kapalı"));
	}

	/** "Anahtarı düş" button, also in the history menu; no state while paid corpses do not count. */
	static Component keyCostText(Config c) {
		return c.paidCorpses().isEmpty() ? Component.literal("Anahtarı düş: —") : onOff("Anahtarı düş", c.keyCost);
	}

	/** "Yemek/pot düş" button, also in the history menu. */
	static Component foodCostText(Config c) {
		return onOff("Yemek/pot düş", c.foodCost);
	}

	/** Labels and active states from the settings as they are now (commands change them). */
	private void refresh() {
		long now = System.currentTimeMillis();
		boolean running = mod.tracker.running();
		boolean counted = running || mod.tracker.sessionMs(now) > 0;
		start.active = !running;
		pause.setMessage(Component.literal(running ? "Durdur" : "Devam"));
		pause.active = counted;
		end.active = counted;
		tag.active = mod.hasLiveSession(now);
		check.active = mod.hasApiKey();
		int n = mod.tracker.warnings.size();
		warnings.setMessage(Component.literal(n > 0 ? "Uyarılar (" + n + ")" : "Uyarılar"));
		warnings.active = n > 0;
		size.setMessage(Component.literal("Kutu: " + (mod.config.big ? "Büyük" : "Küçük")));
		tab.setMessage(Component.literal("Sekme: " + (mod.config.sessionTab ? "Session" : "Toplam")));
		stopped.setMessage(Component.literal("Durmuşken kutu: " + (mod.config.showStopped ? "Görünür" : "Gizli")));
		for (int i = 0; i < paidCorpses.length; i++) {
			String type = Breakdown.PAID.get(i);
			paidCorpses[i].setMessage(onOff(Breakdown.title(type) + " corpse", mod.config.paidCorpses().contains(type)));
		}
		keyCost.setMessage(keyCostText(mod.config));
		keyCost.active = !mod.config.paidCorpses().isEmpty();
		foodCost.setMessage(foodCostText(mod.config));
		autoFix.setMessage(onOff("Oto düzelt", mod.config.autoFix));
		idle.setMessage(Component.literal(mod.config.idleSeconds > 0 ? "Boşta durma: " + mod.config.idleSeconds + " sn" : "Boşta durma: yok"));
		idle.active = false;
		idleDown.active = mod.config.idleSeconds > 0;
		keySave.active = !keyBox.getValue().isBlank();
		keyDelete.active = mod.hasApiKey();
		notify.setMessage(onOff("Güncelleme haberi", mod.config.updateNotify));
		log.setMessage(onOff("Hata kaydı", mod.config.debugLog));
		sackMsg.setMessage(Component.literal("Sack mesajları: " + (mod.config.hideSackMessages ? "Gizli" : "Görünür")));
		list.setMessage(onOff("Liste", mod.config.listVisible && mod.shoppingList != null));
		list.active = mod.shoppingList != null;
		listRefresh.active = mod.shoppingList != null && mod.hasApiKey();
		listDelete.active = mod.shoppingList != null;
		gem.setMessage(onOff("Gem rehberi", mod.config.gemGuide));
		food.setMessage(onOff("Yemek/pot hatırlatma", mod.config.remindFood));
		loadout.setMessage(onOff("Loadout", mod.config.remindLoadout));
		meter.setMessage(onOff("Meter", mod.config.remindMeter));
		sackGuide.setMessage(onOff("Sack rehberi", mod.config.sackGuide));
		mineLoadout.setMessage(Component.literal("Kazma: " + mod.config.mineLoadout));
		spawnLoadout.setMessage(Component.literal("Spawn: " + mod.config.spawnLoadout));
		shaft.setMessage(onOff("Mineshaft bildirimi", mod.config.mineshaftNotify));
		fiesta.setMessage(Component.literal("Fiesta: " + (mod.fiesta.active(now) ? "§6Açık" : "§7Kapalı")));
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		refresh();
		super.extractRenderState(g, mouseX, mouseY, a);
		long now = System.currentTimeMillis();
		g.centeredText(font, title, width / 2, 8, History.HEAD);
		double s = Tracker.net(mod.tracker.sessionCoins, mod.tracker.sessionBreakdown, mod.config.corpses());
		double t = Tracker.net(mod.tracker.totalCoins, mod.tracker.totalBreakdown, mod.config.corpses());
		long sms = mod.tracker.sessionMs(now);
		String state = mod.tracker.running() ? (mod.tracker.idle(now) ? "§7(boşta)" : "§a(sayıyor)") : "§7(durdu)";
		String sc = Format.loss(s) ? "§c" : "§e";
		g.centeredText(font, Component.literal("Session: " + sc + Format.coins(s) + "§r · " + sc + Format.coins(Tracker.perHour(s, sms))
			+ "/sa§r · " + Format.time(sms) + " " + state + "§r  |  Toplam: " + (Format.loss(t) ? "§c" : "§e") + Format.coins(t)), width / 2, 20, History.TEXT);
		g.text(font, "Session", colX[0] + 2, top - 11, History.HEAD, true);
		g.text(font, "Kutu ve sayım", colX[1] + 2, top - 11, History.HEAD, true);
		g.text(font, "API ve diğer", colX[2] + 2, top - 11, History.HEAD, true);
		g.text(font, "Forge planı, gem rehberi, satış planı", colX[0] + 2, forgeTop() - 11, History.HEAD, true);
		g.text(font, "Mineshaft", colX[0] + 2, shaftTop() - 11, History.HEAD, true);
		g.text(font, "Paralı corpse loot'u", colX[0] + 2, corpseTop() - 11, History.HEAD, true);
		g.text(font, "API anahtarı: " + mod.keyLine(), colX[2] + 2, top, History.TEXT, true);
	}
}
