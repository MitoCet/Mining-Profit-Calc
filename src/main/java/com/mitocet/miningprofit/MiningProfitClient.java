package com.mitocet.miningprofit;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Mining Profit Calc: counts what mining earns, valued like the skyblock-forge-flip site's
 * Mining tab. It only reads chat messages and shows a box; it never does anything in the game.
 */
public final class MiningProfitClient implements ClientModInitializer {
	public static final Logger LOG = LoggerFactory.getLogger("miningprofit");
	private static final long PRICE_REFRESH_MIN = 15;

	private volatile Prices prices = Prices.EMPTY;
	public final Tracker tracker = new Tracker(() -> prices);
	public Config config;
	private Path configFile;
	private Path pricesFile;
	private DebugLog debug;
	private volatile String pricesJson;
	/** The site asking to be paired ("Modla eşleştir"). */
	private final KeyShare keyShare = new KeyShare();
	/** The key Hypixel last refused (expired or wrong), null = none in this game. */
	private volatile String badKey;
	/** The key Hypixel last accepted, and when. */
	private volatile String okKey;
	private volatile long okAt;
	private boolean keyChecking;
	/** Entered SkyBlock: say if the key doesn't work, once Hypixel has answered. */
	private boolean tellKey;
	private long keyToldAt;
	/** The "key refused" message is waiting for the site ({@link #SITE_KEY_WAIT_MS}). */
	private boolean keyRefusedWaiting;
	/** A key from the site that Hypixel couldn't be asked about yet. */
	private String siteKeyUnsure;
	/** What to say about the site's key on entering SkyBlock (it came in the main menu). */
	private String keyNote;
	private static final int SITE_KEY_TRIES = 3;
	private static final long SITE_KEY_RETRY_MS = 5_000;
	/** When a paired site page last looked in (KeyShare); 0 = not in this game. */
	private volatile long siteSeenAt;
	/** How long a paired site gets to bring a working key before the player is told. */
	private static final long SITE_KEY_WAIT_MS = 25_000;
	private String lastInventoryLogged;
	private final java.util.Set<net.minecraft.client.gui.screens.Screen> openMenus =
		java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
	// The world the inventory was last read in: a new one means the inventory is sent again.
	private Object lastLevel;
	private Hud hud;
	private ListHud listHud;
	private GemHud gemHud;
	/** The forge plan's shopping list (/kazanc forge); null = none loaded. */
	public ShoppingList shoppingList;
	private SackHud sackHud;
	/** What to do with what is in the sacks (/kazanc satis, and the guide over an open sack). */
	final SellPlan sellPlan = new SellPlan();
	/** What the sell screen's refresh buttons are doing; the error of the last try, or null. */
	boolean sellLoading;
	boolean sellPricesLoading;
	String sellError;
	private final Consumables consumables = new Consumables();
	/** The open ender chest page / backpack / vault ("ec:2"…), read with the inventory; null = none open. */
	private String storageOpen;
	private boolean listBaseAsked;
	private int ticks;
	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
	private Updater updater;
	/** Opens the /kazanc menu; set in Options → Controls. */
	private net.minecraft.client.KeyMapping menuKey;
	private volatile boolean updating;
	private boolean updateChecked;
	/** In SkyBlock by the sidebar title (kept while there is no sidebar, e.g. right after a server change). */
	private boolean inSkyBlock;
	/** Mining Fiesta detection (tab list, election, Fiesta drops); see {@link Fiesta}. */
	public final Fiesta fiesta = new Fiesta();
	/** Session time at the last Fiesta tick (-1 = take a new sample), and its Fiesta drops so far. */
	private long fiestaSample = -1;
	private double fiestaDropsSeen;
	private volatile boolean electionLoading;
	/** When the API key was last tested (ms), so island hops don't test it again and again. */
	private long keyCheckedAt;
	/** The yellow "runs out soon" line was shown in this game. */
	private boolean keySoonShown;

	/** False until values were downloaded in this game session (only the saved ones are in use). */
	public volatile boolean pricesFresh;

	public Prices prices() {
		return prices;
	}

	@Override
	public void onInitializeClient() {
		configFile = FabricLoader.getInstance().getConfigDir().resolve("mining-profit-calc.json");
		config = Config.load(configFile);
		rngMeter = new RngMeter(config.meter);
		corpseLog = new CorpseLog(FabricLoader.getInstance().getConfigDir().resolve("mining-profit-calc-corpses.json"));
		corpseLog.importOld(FabricLoader.getInstance().getGameDir(), System.currentTimeMillis());
		// Start with the values saved last time, so the box works at once (and offline) until the
		// fresh ones arrive.
		pricesFile = FabricLoader.getInstance().getConfigDir().resolve("mining-profit-calc-values.json");
		try {
			if (Files.exists(pricesFile)) {
				pricesJson = Files.readString(pricesFile, StandardCharsets.UTF_8);
				prices = Prices.parse(pricesJson);
			}
		} catch (Exception e) {
			LOG.warn("Could not read saved mining values: {}", e.toString());
		}
		debug = new DebugLog(FabricLoader.getInstance().getConfigDir().resolve("mining-profit-calc-debug.log"));
		debug.startFresh();
		tracker.totalCoins = config.totalCoins;
		tracker.totalMs = config.totalMs;
		tracker.sessionCoins = config.sessionCoins;
		tracker.sessionMs = config.sessionMs;
		tracker.sessionStart = config.sessionStart;
		if (config.history == null) config.history = new History();
		if (config.history.sessions == null) config.history.sessions = new ArrayList<>();
		if (config.sessionBreakdown != null) tracker.sessionBreakdown = config.sessionBreakdown;
		if (config.totalBreakdown != null) tracker.totalBreakdown = config.totalBreakdown;
		if (config.open == null) config.open = new java.util.HashSet<>();
		tracker.idleMs = Math.max(0, config.idleSeconds) * 1000L;
		if (config.sackCheck == null) config.sackCheck = new SackCheck();
		if (config.sackCheck.read == null) config.sackCheck.read = new java.util.HashMap<>();
		if (config.sackCheck.corpse == null) config.sackCheck.corpse = new java.util.HashMap<>();
		if (config.sackCheck.hand == null) config.sackCheck.hand = new java.util.HashMap<>();
		if (config.sackCheck.handPending == null) config.sackCheck.handPending = new java.util.HashMap<>();
		tracker.corpseMining = (id, n) -> config.sackCheck.onCorpseItem(id, n);
		tracker.essenceSeen = (n) -> config.sackCheck.onEssence(n);
		renetChecks();
		// A session still here means the game did not close normally (crash): end it the same way.
		endOnExit(System.currentTimeMillis(), true);
		setUpUpdater();

		ScheduledExecutorService pool = Executors.newSingleThreadScheduledExecutor((r) -> {
			Thread t = new Thread(r, "miningprofit-prices");
			t.setDaemon(true);
			return t;
		});
		pool.scheduleAtFixedRate(() -> refreshPrices(), 0, PRICE_REFRESH_MIN, TimeUnit.MINUTES);

		// [Sacks] messages can be hidden from chat (/kazanc sackmesaj, idea from Skysoft's 'Hide Sacks
		// Messages', github.com/Akinsoft/Skysoft, LGPL-3.0): they are still read, from GAME_CANCELED.
		// The text above the hotbar (overlay) is read here, before another mod can shorten it.
		ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> {
			if (overlay) countFossil(fossilBlocks.onActionBar(message.getString()));
			return overlay || !hiddenSackMessage(message);
		});
		// Fossil blocks in a mineshaft; PASS: the player's click is left as it is.
		net.fabricmc.fabric.api.event.player.AttackBlockCallback.EVENT.register((player, world, hand, pos, side) -> {
			if (world.isClientSide()) {
				fossilWatch.onAttack(world, pos);
				blockHit = true;
			}
			return net.minecraft.world.InteractionResult.PASS;
		});
		// A food in the hand was used: a quick click is over before a tick sees the key down.
		net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.register((player, world, hand) -> {
			if (world.isClientSide()) useAt = System.currentTimeMillis();
			return net.minecraft.world.InteractionResult.PASS;
		});
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			if (!overlay) onMessage(message);
		});
		ClientReceiveMessageEvents.GAME_CANCELED.register((message, overlay) -> {
			// Only the ones hidden for this setting: what other mods hide is left as before.
			if (!overlay && hiddenSackMessage(message)) onMessage(message);
		});

		// /pickupstash (typed or clicked in chat): what it brings into the inventory is from the stash.
		ClientSendMessageEvents.COMMAND.register((command) -> {
			if (command.trim().toLowerCase(java.util.Locale.ROOT).startsWith("pickupstash")) {
				long now = System.currentTimeMillis();
				tracker.onStashPickup(now);
				if (config.debugLog) debug.simple("stash", now);
			}
		});

		hud = new Hud(this);
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("miningprofit", "box"), hud::render);
		if (config.listText != null) {
			try { shoppingList = ShoppingList.parse(config.listText); } catch (IllegalArgumentException e) { config.listText = null; }
			if (shoppingList != null) {
				if (config.listPlaced != null) shoppingList.placed = config.listPlaced;
				config.listPlaced = shoppingList.placed;
			}
		}
		listHud = new ListHud(this);
		gemHud = new GemHud(this);
		sackHud = new SackHud(this);
		if (config.sellWays == null) config.sellWays = new java.util.HashMap<>();
		sellPlan.useChoices(config.sellWays);
		sellPlan.useSite(config.siteTax, config.siteTicks);
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("miningprofit", "list"), listHud::render);
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("miningprofit", "mineshaft"), this::renderShaftBanner);
		// The site's "Moda gönder" button sends the mineshaft settings here, its API key sync (KeyShare) too (127.0.0.1 only).
		new MineshaftServer(Map.of(
			// The Geçmiş tab: saved sessions to the site, changes made there back (HistorySync), on the game's thread.
			"/history", (text) -> {
				try {
					return Minecraft.getInstance().submit(() -> historySync.answer(text, System.currentTimeMillis())).get(3, java.util.concurrent.TimeUnit.SECONDS);
				} catch (Exception e) {
					LOG.warn("Could not answer the site's history request: {}", e.toString());
					return "okunamadı";
				}
			},
			"/mineshaft", (text) -> {
				try {
					Map<String, Integer> m = Mineshaft.parse(text);
					Minecraft.getInstance().execute(() -> setMineshaft(m, "siteden geldi"));
					return "ok " + m.size();
				} catch (IllegalArgumentException e) {
					return e.getMessage();
				}
			},
			// The forge plan, the same text "Mod için kopyala" puts on the clipboard.
			"/forge", (text) -> {
				try {
					ShoppingList l = ShoppingList.parse(text);
					Minecraft.getInstance().execute(() -> planFromSite(l, text));
					return "ok " + l.rows.size();
				} catch (IllegalArgumentException e) {
					return e.getMessage();
				} catch (RuntimeException e) {
					return "Plan okunamadı.";
				}
			},
			// The Vanguard corpse tab asks for the RNG Meter; answered on the game's thread, which writes it.
			"/meter", (text) -> {
				try {
					return Minecraft.getInstance().submit(() -> {
						siteTotals(text);
						return rngMeter.answer();
					}).get(2, java.util.concurrent.TimeUnit.SECONDS);
				} catch (Exception e) {
					return "okunamadı";
				}
			},
			// Its "Corpse kârlarım" asks for the corpses opened.
			"/corpses", (text) -> {
				try {
					return Minecraft.getInstance().submit(() -> corpseLog.answer(text)).get(2, java.util.concurrent.TimeUnit.SECONDS);
				} catch (Exception e) {
					return "okunamadı";
				}
			},
			"/key/pair", (text) -> keyRoute(text, (m, now) -> sitePairs(m.code(), now)),
			"/key/paired", (text) -> keyRoute(text, (m, now) -> keyShare.result(m.code(), now)),
			"/key/unpair", (text) -> keyRoute(text, (m, now) -> siteUnpairs(m.code())),
			"/key/sync", (text) -> keyRoute(text, this::siteSyncs),
			"/key/put", (text) -> keyRoute(text, this::siteSendsKey)
		)).start();
		ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
			// Any menu but chat: what comes into the inventory meanwhile is not mined (ores).
			// A screen is initialised again on resize, so each one is counted once; Fabric drops its listeners
			// then (new events per init), so the close listener is added every time.
			if (!(screen instanceof ChatScreen)) {
				// The own inventory (E): items can be dropped from it (dropped and picked up again is not a gain).
				boolean own = screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen
					|| screen instanceof net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
				String kind = own ? "ownmenu" : "menu";
				if (openMenus.add(screen)) {
					tracker.onMenu(true, System.currentTimeMillis(), own);
					if (config.debugLog) debug.simple(kind + "-open", System.currentTimeMillis());
				}
				ScreenEvents.remove(screen).register((s) -> {
					if (!openMenus.remove(s)) return;
					tracker.onMenu(false, System.currentTimeMillis(), own);
					if (config.debugLog) debug.simple(kind + "-close", System.currentTimeMillis());
				});
			}
			// An ender chest page, backpack or vault: its items count for the shopping list while it is open.
			String storage = ShoppingList.storageKey(screen.getTitle().getString());
			if (storage != null) {
				storageOpen = storage;
				ScreenEvents.remove(screen).register((s) -> {
					if (storage.equals(storageOpen)) storageOpen = null;
				});
			}
			// Frozen Corpse RNG Meter or milestones: read while open.
			if (RngMeter.isMenu(Tracker.strip(screen.getTitle().getString()))) {
				meterMenu = screen;
				meterFirst = true;
				meterLogged = false;
				ScreenEvents.remove(screen).register((s) -> {
					if (meterMenu == s) meterMenu = null;
				});
			}
			// /effects: which foods are active and for how long.
			if (Reminder.isEffectsMenu(screen.getTitle().getString())) {
				effectsMenu = screen;
				effectsItems = effectsRead = List.of();
				ScreenEvents.remove(screen).register((s) -> {
					if (effectsMenu == s) effectsMenu = null;
				});
			}
			// The Forge: what is in its slots counts for the forge plan (2/4 …) while it is open.
			if (FORGE_MENU.equals(Tracker.strip(screen.getTitle().getString()).trim())) {
				forgeOpen = true;
				ScreenEvents.remove(screen).register((s) -> forgeOpen = false);
			}
			// While a Sack menu is open (and just after), sack changes are not mining.
			if (Tracker.isSackMenu(screen.getTitle().getString())) {
				tracker.onSackMenu(true, System.currentTimeMillis());
				if (config.debugLog) debug.simple("sackmenu-open", System.currentTimeMillis());
				ScreenEvents.remove(screen).register((s) -> {
					tracker.onSackMenu(false, System.currentTimeMillis());
					if (config.debugLog) debug.simple("sackmenu-close", System.currentTimeMillis());
				});
				// Gemstones Sack: what to craft up to and where to sell each gem (Mito, 2026-12-04).
				if (GemGuide.isMenu(screen.getTitle().getString()) && screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> menu) {
					ScreenEvents.afterExtract(screen).register((s, g, mx, my, delta) -> gemHud.renderInScreen(g, menu, mx, my));
					ScreenMouseEvents.allowMouseClick(screen).register((s, e) -> !gemHud.click(e.x(), e.y(), e.button()));
					ScreenMouseEvents.allowMouseRelease(screen).register((s, e) -> !gemHud.release());
					ScreenEvents.remove(screen).register((s) -> gemHud.release());
					// The guide may need the room on the left: no forge list there while it is on.
					if (config.gemGuide) return;
				} else if (screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> menu) {
					// Another sack: what to do with the mining materials in it (Mito, 2027-01-01).
					sackHud.opened();
					ScreenEvents.afterExtract(screen).register((s, g, mx, my, delta) -> sackHud.renderInScreen(g, menu, mx, my));
					ScreenMouseEvents.allowMouseClick(screen).register((s, e) -> !sackHud.click(e.x(), e.y(), e.button()));
					ScreenMouseEvents.allowMouseRelease(screen).register((s, e) -> !sackHud.release());
					ScreenMouseEvents.allowMouseScroll(screen).register((s, mx, my, dx, dy) -> !sackHud.scroll(mx, my, dy));
					ScreenEvents.remove(screen).register((s) -> sackHud.release());
				}
			}
			// An inventory or menu (forge, chest, sack…): the forge list is drawn flush on its left and clickable.
			if (screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> menu) {
				listHud.container = menu;
				boolean sack = Tracker.isSackMenu(screen.getTitle().getString());
				ScreenEvents.afterExtract(screen).register((s, g, mx, my, delta) -> {
					if (!sack || !sackHud.onLeft()) listHud.renderInScreen(g, menu, mx, my);
				});
				ScreenMouseEvents.allowMouseClick(screen).register((s, e) -> sack && sackHud.onLeft() || !listHud.click(e.x(), e.y(), e.button()));
				ScreenEvents.remove(screen).register((s) -> {
					if (listHud.container == s) listHud.container = null;
				});
			}
			if (!(screen instanceof ChatScreen)) return;
			hud.chatOpen = true;
			listHud.chatOpen = true;
			ScreenMouseEvents.allowMouseClick(screen).register((s, e) -> !hud.click(e.x(), e.y(), e.button()) && !listHud.click(e.x(), e.y(), e.button())
				&& !closeReminder(e.x(), e.y(), e.button()));
			ScreenMouseEvents.allowMouseRelease(screen).register((s, e) -> !hud.release());
			ScreenEvents.afterExtract(screen).register((s, g, mx, my, delta) -> {
				hud.drag(mx, my);
				listHud.hover(mx, my);
				reminderMouseX = mx;
				reminderMouseY = my;
			});
			ScreenEvents.remove(screen).register((s) -> {
				hud.chatOpen = false;
				listHud.chatOpen = false;
				hud.release();
			});
		});

		menuKey = net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.registerKeyMapping(new net.minecraft.client.KeyMapping(
			"key.miningprofit.menu", com.mojang.blaze3d.platform.InputConstants.Type.KEYBOARD,
			com.mojang.blaze3d.platform.InputConstants.UNKNOWN.getValue(),
			// Own section in Controls → Key Binds, like other mods (label: key.category.miningprofit.main).
			net.minecraft.client.KeyMapping.Category.register(Identifier.fromNamespaceAndPath("miningprofit", "main"))));

		// Closing the game ends the session like /kazanc bitir; the next join tells about it (no new session).
		ClientLifecycleEvents.CLIENT_STOPPING.register((client) -> {
			endOnExit(System.currentTimeMillis(), false);
			corpseLog.close(System.currentTimeMillis());
			save();
			updater.onGameClosing();
		});
		// Save every 30 seconds while running, so a crash loses little.
		ClientTickEvents.END_CLIENT_TICK.register((client) -> {
			fossilWatch.onTick(client);
			if (client.options.keyUse.isDown()) useAt = System.currentTimeMillis();
			// Look at the inventory twice a second: items put from it into the sacks are not earnings.
			if (ticks % 10 == 0) readInventory(client);
			if (ticks % 10 == 5) {
				shaftTick(client);
				reminderTick(client);
			}
			// Every tick: a claimed slot is seen empty before a new job is put there.
			if (forgeOpen && shoppingList != null && client.player != null) readForge(client.player);
			if (meterMenu != null && client.player != null && ticks % 5 == 0) readMeter(client.player);
			if (effectsMenu != null && client.player != null && ticks % 4 == 0) readEffects(client.player);
			if (client.player != null && ticks % 100 == 50) readDrills(client.player);
			autoCheckTick(client);
			// The menu key (Controls → Mining Profit Calc, unbound by default).
			while (menuKey.consumeClick()) {
				if (client.player != null) client.gui.setScreen(new SettingsScreen(this));
			}
			// A screen opened from a chat command: after the chat has closed.
			if (pendingScreen != null) {
				java.util.function.Supplier<net.minecraft.client.gui.screens.Screen> open = pendingScreen;
				pendingScreen = null;
				client.gui.setScreen(open.get());
			}
			// Everything the mod says on joining waits until the player is in SkyBlock (Mito), not a lobby.
			if (ticks % 20 == 0) {
				skyBlockTick(client);
				keyTick();
			}
			if (ticks % 20 == 10) fiestaTick(client);
			if (inSkyBlock && client.player != null) {
				if (!joined) joined = onFirstJoin();
				// The shopping list's sacks and storage come from the API once per game.
				if (!listBaseAsked && shoppingList != null && config.listVisible && hasKey()) {
					listBaseAsked = true;
					loadListBase(null, false);
				}
				if (keyNote != null) {
					chat(Component.literal("§6[Kazanç] §r" + keyNote));
					keyNote = null;
				}
				if (revalueNote != null) {
					chat(Component.literal(revalueNote));
					revalueNote = null;
				}
				if (!updateChecked) {
					updateChecked = true;
					if (config.updateNotify) checkUpdateOnJoin();
				}
			}
			if (++ticks >= 600) {
				ticks = 0;
				if (tracker.running()) save();
			}
		});

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> dispatcher.register(
			ClientCommands.literal("kazanc")
				.executes((c) -> {
					// Every command and setting as buttons (Mito); the summary moved to /kazanc ozet.
					lastSrc = c.getSource();
					pendingScreen = () -> new SettingsScreen(this);
					return Command.SINGLE_SUCCESS;
				})
				.then(ClientCommands.literal("ozet").executes(this::status))
				.then(ClientCommands.literal("baslat").executes((c) -> {
					long now = System.currentTimeMillis();
					// The previous game's session is still being checked: that check gives the new base.
					boolean prevCheck = config.sackCheck.previousPending && hasKey();
					// A session still running (or stopped) goes to the history first: its coins are in Toplam,
					// which is the sum of the saved sessions and the running one.
					History.Session kept = null;
					if (hasLiveSession(now)) {
						long endedId = config.sackCheck.endedId;
						kept = endSession(now);
						if (prevCheck) config.sackCheck.endedId = endedId;
					}
					tracker.start(now);
					resetLiveFiesta();
					config.liveCheck = null;
					if (!prevCheck) {
						config.sackCheck.endedCoins = null;
						config.sackCheck.endedId = 0;
						config.sackCheck.previousPending = false;
					}
					logControl("start", now);
					save();
					refreshPricesAsync();
					if (kept != null) {
						say(c, "Önceki session geçmişe kaydedildi: "
							+ Format.coins(Tracker.net(kept.coins, kept.breakdown, config.corpses())) + " (" + Format.time(kept.ms) + ").");
						if (History.needsTag(kept)) c.getSource().sendFeedback(tagReminder());
					}
					done(c, "Yeni session başladı.");
					if (hasKey() && !prevCheck) takeBase(c.getSource(), fromMenu ? null : BASE_TAKEN);
					return Command.SINGLE_SUCCESS;
				}))
				.then(ClientCommands.literal("dur").executes((c) -> {
					long now = System.currentTimeMillis();
					tracker.stop(now);
					logControl("stop", now);
					save();
					if (fromMenu) return Command.SINGLE_SUCCESS;
					status(c);
					return say(c, "Durduruldu. Devam etmek için /kazanc devam, yeni session için /kazanc baslat.");
				}))
				.then(ClientCommands.literal("bitir").executes((c) -> {
					long now = System.currentTimeMillis();
					// Nothing to end: keep what /kazanc kontrol and Düzelt know about the last ended session.
					if (!hasLiveSession(now)) return say(c, "Süren session yok. Yeni session için /kazanc baslat.");
					long ms = tracker.sessionMs(now);
					double coins = Tracker.net(tracker.sessionCoins, tracker.sessionBreakdown, config.corpses());
					History.Session savedRec = endSession(now);
					boolean saved = savedRec != null;
					// /kazanc kontrol after this still compares the session that just ended.
					config.sackCheck.endedCoins = coins;
					config.sackCheck.previousPending = false;
					logControl("end", now);
					save();
					say(c, "Session bitti: " + Format.coins(coins) + " (" + Format.time(ms) + ", "
						+ Format.coins(Tracker.perHour(coins, ms)) + "/sa). "
						+ (saved ? "Geçmişe kaydedildi (/kazanc gecmis)." : "Kazanç olmadığı için kaydedilmedi.")
						+ " Yeni session için /kazanc baslat.");
					if (History.needsTag(savedRec)) c.getSource().sendFeedback(tagReminder());
					if (hasKey() && config.sackCheck.hasBase()) {
						check(c.getSource(), false);
						// Hypixel often saves the last items minutes later: look again on its own.
						if (config.autoFix) {
							autoCheckAt = now + AUTO_CHECK_MS;
							autoTries = 0;
						}
					}
					return Command.SINGLE_SUCCESS;
				}))
				.then(ClientCommands.literal("devam").executes((c) -> {
					long now = System.currentTimeMillis();
					if (!hasLiveSession(now)) return say(c, "Devam edecek session yok. Yeni session için /kazanc baslat.");
					tracker.resume(now);
					logControl("resume", now);
					save();
					return done(c, "Session devam ediyor.");
				}))
				.then(ClientCommands.literal("sifirla").executes((c) -> {
					// Asks first, in the history menu (Mito: deleting all needs a yes).
					lastSrc = c.getSource();
					pendingScreen = () -> HistoryScreen.confirmAll(this);
					return Command.SINGLE_SUCCESS;
				}))
				.then(ClientCommands.literal("gecmis").executes((c) -> {
					lastSrc = c.getSource();
					pendingScreen = () -> new HistoryScreen(this);
					return Command.SINGLE_SUCCESS;
				}))
				.then(ClientCommands.literal("etiket")
					// Mining method tag of the running session (Mito, 2026-11-29); saved sessions are tagged in /kazanc gecmis.
					.executes((c) -> {
						lastSrc = c.getSource();
						if (!hasLiveSession(System.currentTimeMillis())) return say(c, noLiveTagText());
						pendingScreen = () -> new TagScreen(this, null, TagScreen.Mode.LIVE);
						return Command.SINGLE_SUCCESS;
					})
					.then(ClientCommands.argument("ad", com.mojang.brigadier.arguments.StringArgumentType.greedyString()).executes((c) ->
						say(c, setLiveTag(com.mojang.brigadier.arguments.StringArgumentType.getString(c, "ad"))))))
				.then(ClientCommands.literal("fiesta").executes((c) -> say(c, fiestaStatus(System.currentTimeMillis()))))
				.then(ClientCommands.literal("sekme").executes((c) -> {
					config.sessionTab = !config.sessionTab;
					save();
					return done(c, "Kutuda " + (config.sessionTab ? "Session" : "Toplam") + " gösteriliyor.");
				}))
				.then(ClientCommands.literal("gizle").executes((c) -> {
					config.showStopped = false;
					save();
					return done(c, "Kutu sadece session çalışırken görünecek.");
				}))
				.then(ClientCommands.literal("goster").executes((c) -> {
					config.showStopped = true;
					save();
					return done(c, "Kutu session durmuşken de görünecek.");
				}))
				.then(ClientCommands.literal("buyuk").executes((c) -> {
					config.big = true;
					save();
					return done(c, "Kutu büyük.");
				}))
				.then(ClientCommands.literal("kucuk").executes((c) -> {
					config.big = false;
					save();
					return done(c, "Kutu küçük.");
				}))
				.then(ClientCommands.literal("kayit").executes((c) -> {
					config.debugLog = !config.debugLog;
					save();
					if (config.debugLog) {
						long now = System.currentTimeMillis();
						lastInventoryLogged = null;
						if (pricesJson != null) debug.prices(pricesJson, now);
						if (tracker.running()) debug.simple("start", now);
						return done(c, "Hata kaydı açık (config/" + debug.file().getFileName() + ").");
					}
					return done(c, "Hata kaydı kapalı.");
				}))
				.then(ClientCommands.literal("uyari").executes((c) -> {
					if (tracker.warnings.isEmpty()) return say(c, "Bu session'da uyarı yok.");
					say(c, "Bu session'daki uyarılar (ham mesajlar " + debug.file().getFileName() + " dosyasında):");
					for (String w : tracker.warnings) say(c, "⚠ " + w);
					return Command.SINGLE_SUCCESS;
				}))
				.then(ClientCommands.literal("corpse")
					.executes((c) -> say(c, paidCorpsesText()))
					.then(ClientCommands.argument("tur", com.mojang.brigadier.arguments.StringArgumentType.word()).executes((c) ->
						done(c, corpseCommand(com.mojang.brigadier.arguments.StringArgumentType.getString(c, "tur").toLowerCase(java.util.Locale.ROOT))))))
				.then(ClientCommands.literal("anahtar").executes((c) -> {
					return done(c, toggleKeyCost());
				}))
				.then(ClientCommands.literal("yemek").executes((c) -> done(c, toggleFoodCost())))
				.then(ClientCommands.literal("satis")
					.executes((c) -> {
						lastSrc = c.getSource();
						openSell(null);
						return Command.SINGLE_SUCCESS;
					})
					.then(ClientCommands.argument("islem", com.mojang.brigadier.arguments.StringArgumentType.greedyString()).executes((c) ->
						sellCommand(c, com.mojang.brigadier.arguments.StringArgumentType.getString(c, "islem").trim().toLowerCase(java.util.Locale.ROOT)))))
				.then(ClientCommands.literal("sackmesaj").executes((c) -> done(c, toggleSackMessages())))
				.then(ClientCommands.literal("bosta")
					.executes((c) -> say(c, config.idleSeconds > 0
						? config.idleSeconds + " sn kazanç gelmezse süre durur, ilk kazançta devam eder. Değiştirmek için /kazanc bosta <sn> (0 = hiç durmasın)."
						: "Boşta süre durmuyor. Açmak için /kazanc bosta <sn> (ör. 90)."))
					.then(ClientCommands.argument("sn", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 3600)).executes((c) -> {
						config.idleSeconds = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "sn");
						tracker.idleMs = config.idleSeconds * 1000L;
						save();
						return done(c, config.idleSeconds > 0
							? config.idleSeconds + " sn kazanç gelmezse süre durur."
							: "Boşta süre durmayacak.");
					})))
				.then(ClientCommands.literal("api")
					.executes(this::sayKey)
					.then(ClientCommands.argument("anahtar", com.mojang.brigadier.arguments.StringArgumentType.word()).executes((c) -> {
						String key = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "anahtar").trim();
						if (key.equalsIgnoreCase("sil")) {
							config.apiKey = null;
							config.apiKeySetAt = 0;
							config.apiKeyRemovedAt = System.currentTimeMillis();
							save();
							return done(c, "API anahtarı silindi." + (config.sitePairs == null || config.sitePairs.isEmpty() ? "" : " Sitedeki duruyor; yeni bir anahtar girilince yine eşitlenir."));
						}
						// The [Ver] / [Verme] buttons of the site's question (see askPair).
						java.util.regex.Matcher site = SITE_ANSWER.matcher(key);
						if (site.matches()) return say(c, answerSite(site.group(1).equals("ver"), Integer.parseInt(site.group(2))));
						if (!key.equals(config.apiKey)) config.apiKeySetAt = System.currentTimeMillis();
						config.apiKey = key;
						config.apiKeyRemovedAt = 0;
						save();
						done(c, "API anahtarı kaydedildi, deneniyor...");
						tryKey(c.getSource());
						return Command.SINGLE_SUCCESS;
					})))
				.then(ClientCommands.literal("kontrol").executes((c) -> {
					if (!hasKey()) return say(c, "Önce API anahtarını gir: /kazanc api <anahtar>");
					if (!config.sackCheck.hasBase()) {
						say(c, "Karşılaştırma için başlangıç sayısı yoktu, şimdi alınıyor. Biraz kazdıktan sonra tekrar /kazanc kontrol yaz.");
						takeBase(c.getSource(), BASE_TAKEN);
						return Command.SINGLE_SUCCESS;
					}
					check(c.getSource(), false);
					return Command.SINGLE_SUCCESS;
				}))
				.then(ClientCommands.literal("update")
					.executes((c) -> {
						update(c.getSource(), false);
						return Command.SINGLE_SUCCESS;
					})
					.then(ClientCommands.argument("ayar", com.mojang.brigadier.arguments.StringArgumentType.word()).executes((c) -> {
						String arg = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "ayar").toLowerCase(java.util.Locale.ROOT);
						// Mito: never download without a yes; [Evet] in the question runs "/kazanc update evet".
						if (arg.equals("evet")) {
							update(c.getSource(), true);
							return Command.SINGLE_SUCCESS;
						}
						if (arg.equals("hayir") || arg.equals("hayır")) return say(c, "Tamam, indirilmedi. İstersen sonra /kazanc update yaz.");
						if (!arg.equals("bildirim")) return say(c, "Kullanım: /kazanc update (yeni sürüm var mı bakar, indirmeden önce sorar) ya da /kazanc update bildirim (açılışta haber vermeyi aç/kapa).");
						config.updateNotify = !config.updateNotify;
						save();
						return done(c, "Güncelleme haberi " + (config.updateNotify ? "açık." : "kapalı."));
					})))
				.then(ClientCommands.literal("forge")
					.executes((c) -> listToggle(c))
					.then(ClientCommands.argument("islem", com.mojang.brigadier.arguments.StringArgumentType.word()).executes((c) ->
						listCommand(c, com.mojang.brigadier.arguments.StringArgumentType.getString(c, "islem").toLowerCase(java.util.Locale.ROOT)))))
				.then(ClientCommands.literal("mineshaft")
					.executes((c) -> done(c, toggleMineshaft()))
					.then(ClientCommands.argument("islem", com.mojang.brigadier.arguments.StringArgumentType.word()).executes((c) ->
						say(c, mineshaftCommand(com.mojang.brigadier.arguments.StringArgumentType.getString(c, "islem").toLowerCase(java.util.Locale.ROOT))))))
				.then(ClientCommands.literal("hatirlat")
					.executes((c) -> say(c, reminderStatus()))
					.then(ClientCommands.argument("islem", com.mojang.brigadier.arguments.StringArgumentType.greedyString()).executes((c) ->
						reminderCommand(c, com.mojang.brigadier.arguments.StringArgumentType.getString(c, "islem").trim()))))
				.then(ClientCommands.literal("gemrehber")
					.executes((c) -> done(c, toggleGemGuide()))
					.then(ClientCommands.argument("islem", com.mojang.brigadier.arguments.StringArgumentType.word()).executes((c) ->
						done(c, gemGuideCommand(com.mojang.brigadier.arguments.StringArgumentType.getString(c, "islem").toLowerCase(java.util.Locale.ROOT))))))
				.then(ClientCommands.literal("help").executes(this::help))
				.then(ClientCommands.literal("yardim").executes(this::help))
				.then(ClientCommands.literal("fiyat").executes((c) -> {
					FabricClientCommandSource src = c.getSource();
					refreshPricesAsync((err) -> say(src, err == null ? prices.doneText(System.currentTimeMillis()) : "§cFiyatlar alınamadı (" + err + "). Eski fiyatlarla devam ediliyor."));
					return done(c, "Fiyatlar siteden yeniden alınıyor.");
				}))
		));
	}

	private void onMessage(Component message) {
		long now = System.currentTimeMillis();
		String text = message.getString();
		if (Tracker.strip(text).contains("[Sacks]")) {
			List<String> hovers = new ArrayList<>();
			collectHovers(message, hovers);
			long warned = tracker.warningCount;
			config.sackCheck.onSackMessage(hovers, prices);
			if (shoppingList != null) shoppingList.onSackMessage(hovers);
			sellPlan.onSackMessage(hovers, prices, now);
			double coins = tracker.onSackMessage(hovers, now);
			// With the log on everything goes in; with it off only messages that gave a warning.
			if (config.debugLog || tracker.warningCount != warned) debug.sack(hovers, coins, now);
			logWarnings(warned, now);
			// A list cut short that hid more than known corpse loot: let the API say what it was.
			if (tracker.truncatedUnknown && config.autoFix && hasKey() && config.sackCheck.hasBase() && autoCheckAt < 0) {
				autoCheckAt = now + AUTO_CHECK_MS;
				autoTries = 0;
			}
			return;
		}
		for (String line : Tracker.lines(text)) {
			config.sackCheck.onChatLine(Tracker.strip(line), now);
			if (shoppingList != null) shoppingList.onChatLine(Tracker.strip(line));
			sellPlan.onChatLine(Tracker.strip(line), prices);
			if (rngMeter.onChatLine(Tracker.strip(line), now)) save();
			corpseLog.onChatLine(Tracker.strip(line), prices, now);
			reminder.onChatLine(line);
			if (Reminder.coldBuff(line)) {
				reminder.onCold(coldPotionMs, now);
				if (!Reminder.splashedByOther(line)) used(Reminder.Food.COLD, now);
			}
			String loadout = Reminder.equipped(line);
			if (loadout != null) {
				config.wornLoadout = loadout;
				save();
			}
			boolean corpse = tracker.corpseOpen();
			long warned = tracker.warningCount;
			double coins = tracker.onChatLine(line, now);
			String low = Tracker.strip(line).toLowerCase(java.util.Locale.ROOT);
			boolean related = corpse || tracker.corpseOpen() || tracker.excavationOpen(now) || coins > 0
				|| low.contains("fossil essence") || low.contains("stash") || low.contains("pristine") || low.contains("rare drop") || low.contains("supercrafted") || low.contains("resourceful")
				|| low.contains("milestone"); // the text of the corpse milestone message is not known yet
			if (related && (config.debugLog || tracker.warningCount != warned)) debug.chat(line, coins, now);
			logWarnings(warned, now);
		}
	}

	/** Writes the warnings given since {@code before} to the log (always, even with the log off). */
	private void logWarnings(long before, long now) {
		long added = tracker.warningCount - before;
		List<String> w = tracker.warnings;
		for (int i = (int) Math.max(0, w.size() - added); i < w.size(); i++) debug.warn(w.get(i), now);
	}

	private void logControl(String kind, long now) {
		if (!config.debugLog) return;
		if (kind.equals("start") && pricesJson != null) debug.prices(pricesJson, now);
		debug.simple(kind, now);
	}

	private void readInventory(Minecraft client) {
		LocalPlayer player = client.player;
		if (player == null) {
			tracker.onInventory(null, System.currentTimeMillis());
			lastMining = null;
			return;
		}
		if (client.level != lastLevel) {
			lastLevel = client.level;
			tracker.onWorldChange(System.currentTimeMillis());
			fossilBlocks.reset();
			config.sackCheck.onWorldChange(System.currentTimeMillis());
			lastMining = null;
			if (config.debugLog) debug.simple("world", System.currentTimeMillis());
		}
		List<Map.Entry<String, Integer>> stacks = new ArrayList<>();
		Inventory inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) add(stacks, inv.getItem(i));
		// The item held on the cursor in a menu still belongs to the inventory.
		add(stacks, player.containerMenu.getCarried());
		long now = System.currentTimeMillis();
		sellPlan.setInventory(stacks, prices);
		if (shoppingList != null) shoppingList.setInventory(stacks);
		if (storageOpen != null) {
			// Only the menu's own slots, not the player's inventory shown under them.
			List<Map.Entry<String, Integer>> page = new ArrayList<>();
			for (net.minecraft.world.inventory.Slot slot : player.containerMenu.slots) {
				if (slot.container != inv) add(page, slot.getItem());
			}
			sellPlan.setStoragePage(storageOpen, page, prices);
			if (shoppingList != null) shoppingList.setStoragePage(storageOpen, page);
		}
		double ore = tracker.onInventory(stacks, now); // mining items picked up into the inventory
		handDeposits(stacks, now);
		if (config.debugLog && ore > 0) debug.simple("inv-earn " + Math.round(ore), now);
		if (config.debugLog) {
			// Only mining items, and only when they changed.
			List<Map.Entry<String, Integer>> mining = new ArrayList<>();
			for (Map.Entry<String, Integer> e : stacks) {
				Prices.Item item = prices.byName(e.getKey());
				if (item != null && item.mining()) mining.add(e);
			}
			String sig = mining.toString();
			if (!sig.equals(lastInventoryLogged)) {
				lastInventoryLogged = sig;
				debug.inventory(mining, now);
			}
		}
	}

	/** Title of the forge menu (Dwarven Mines / Forge basecamp). */
	static final String FORGE_MENU = "The Forge";
	private boolean forgeOpen;

	/** The Forge menu: items in its working slots are the ones whose lore says "Time Remaining:" (NEU reads it the same way). */
	private void readForge(LocalPlayer player) {
		Inventory inv = player.getInventory();
		Map<Integer, String> forging = new java.util.HashMap<>();
		boolean filled = false;
		for (net.minecraft.world.inventory.Slot slot : player.containerMenu.slots) {
			if (slot.container == inv) continue;
			ItemStack stack = slot.getItem();
			if (stack.isEmpty()) continue;
			filled = true;
			net.minecraft.world.item.component.ItemLore lore = stack.get(net.minecraft.core.component.DataComponents.LORE);
			if (lore == null) continue;
			for (Component line : lore.lines()) {
				if (Tracker.strip(line.getString()).trim().startsWith("Time Remaining:")) {
					forging.put(slot.index, stack.getHoverName().getString());
					break;
				}
			}
		}
		// The menu's items arrive a moment after it opens: an empty menu is not "nothing in the forge".
		if (filled && shoppingList.onForgeMenu(forging)) save();
	}

	private RngMeter rngMeter;
	private CorpseLog corpseLog;
	/** The open RNG Meter or milestone menu, and whether it was not read yet since it opened. */
	private net.minecraft.client.gui.screens.Screen meterMenu;
	private boolean meterFirst;
	private boolean meterLogged;

	private static RngMeter.Item meterItem(net.minecraft.world.item.ItemStack stack) {
		net.minecraft.world.item.component.ItemLore lore = stack.get(net.minecraft.core.component.DataComponents.LORE);
		List<String> lines = lore == null ? List.of() : lore.lines().stream().map((l) -> Tracker.strip(l.getString())).toList();
		return new RngMeter.Item(Tracker.strip(stack.getHoverName().getString()), lines);
	}

	/** Is there a Blue Cheese Goblin Omelette in a drill (one more level of Gifts from the Departed). */
	private void readDrills(LocalPlayer player) {
		List<RngMeter.Item> items = new java.util.ArrayList<>();
		Inventory inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			net.minecraft.world.item.ItemStack stack = inv.getItem(i);
			if (!stack.isEmpty() && stack.getHoverName().getString().contains("Drill")) items.add(meterItem(stack));
		}
		if (rngMeter.onInventory(items, System.currentTimeMillis())) save();
	}

	/** Perks, crystals and milestone for the site, from a profile fetched for something else (not on the game's thread). */
	private void readProfile(String json, String uuid) {
		com.google.gson.JsonObject member;
		try {
			member = SackCheck.parseMember(json, uuid);
		} catch (RuntimeException e) {
			return; // the caller tells why
		}
		SellPlan.Profile profile = SellPlan.Profile.parse(member, ShoppingList.parseStorage(json, uuid));
		Minecraft.getInstance().execute(() -> {
			sellPlan.setProfile(profile);
			if (rngMeter.onProfile(member, System.currentTimeMillis())) save();
		});
	}

	/** The open /effects menu (Mito opens it), and its items at the last look. */
	private net.minecraft.client.gui.screens.Screen effectsMenu;
	private List<RngMeter.Item> effectsItems = List.of();
	/** What was read last: the times in the menu stand still, so the same items are not read twice. */
	private List<RngMeter.Item> effectsRead = List.of();

	private void readEffects(LocalPlayer player) {
		List<RngMeter.Item> items = menuItems(player);
		// They arrive a moment after it opens: read once two looks show as many.
		boolean ready = !items.isEmpty() && items.size() == effectsItems.size();
		effectsItems = items;
		if (!ready || items.equals(effectsRead)) return;
		effectsRead = items;
		long now = System.currentTimeMillis();
		String title = effectsMenu.getTitle().getString();
		if (config.debugLog) for (RngMeter.Item i : items) debug.simple("effect " + title + " | " + i.name() + " | " + String.join(" | ", i.lore()), now);
		reminder.onEffectsMenu(title, items, now);
	}

	/** What is in the open menu itself, without the empty panes. */
	private static List<RngMeter.Item> menuItems(LocalPlayer player) {
		List<RngMeter.Item> items = new java.util.ArrayList<>();
		for (net.minecraft.world.inventory.Slot slot : player.containerMenu.slots) {
			if (slot.container == player.getInventory() || slot.getItem().isEmpty()) continue;
			RngMeter.Item item = meterItem(slot.getItem());
			if (!item.name().isBlank()) items.add(item);
		}
		return items;
	}

	private void readMeter(LocalPlayer player) {
		Inventory inv = player.getInventory();
		List<RngMeter.Item> items = new java.util.ArrayList<>();
		for (net.minecraft.world.inventory.Slot slot : player.containerMenu.slots) {
			if (slot.container == inv || slot.getItem().isEmpty()) continue;
			items.add(meterItem(slot.getItem()));
		}
		if (items.isEmpty()) return; // they arrive a moment after it opens
		long now = System.currentTimeMillis();
		if (config.debugLog && !meterLogged) {
			meterLogged = true;
			for (RngMeter.Item i : items) if (!i.lore().isEmpty()) debug.simple("meterItem " + i.name() + " | " + String.join(" | ", i.lore()), now);
		}
		RngMeter.Reading r = RngMeter.read(items);
		if (rngMeter.onMenu(r, meterFirst, now)) {
			save();
			if (config.debugLog) debug.simple("meter " + rngMeter.answer().replace('\n', ' '), now);
		}
		if (r.xp() != null || r.milestone() != null) meterFirst = false;
	}

	// Mining items in the inventory at the last look (item id -> count), null = not known.
	private Map<String, Long> lastMining;

	/** Mining items that left the inventory while a Sack menu was open went into the sacks by hand. */
	private void handDeposits(List<Map.Entry<String, Integer>> stacks, long now) {
		Map<String, Long> cur = new java.util.HashMap<>();
		for (Map.Entry<String, Integer> e : stacks) {
			Prices.Item item = prices.byName(e.getKey());
			if (item != null && item.mining()) cur.merge(item.id(), (long) e.getValue(), Long::sum);
		}
		if (lastMining != null && tracker.sackMenuNow(now)) {
			for (Map.Entry<String, Long> e : lastMining.entrySet()) {
				long gone = e.getValue() - cur.getOrDefault(e.getKey(), 0L);
				if (gone > 0) {
					config.sackCheck.onHandDeposit(e.getKey(), gone, now);
					if (config.debugLog) debug.simple("hand " + e.getKey() + " " + gone, now);
				}
			}
		}
		lastMining = cur;
		config.sackCheck.tick(now);
	}

	private static void add(List<Map.Entry<String, Integer>> out, ItemStack stack) {
		if (!stack.isEmpty()) out.add(Map.entry(stack.getHoverName().getString(), stack.getCount()));
	}

	private static void collectHovers(Component c, List<String> out) {
		HoverEvent hover = c.getStyle().getHoverEvent();
		if (hover instanceof HoverEvent.ShowText show) out.add(show.value().getString());
		for (Component child : c.getSiblings()) collectHovers(child, out);
	}

	private int status(CommandContext<FabricClientCommandSource> c) {
		long now = System.currentTimeMillis();
		long sms = tracker.sessionMs(now);
		long tms = tracker.totalMs(now);
		double s = Tracker.net(tracker.sessionCoins, tracker.sessionBreakdown, config.corpses());
		double t = Tracker.net(tracker.totalCoins, tracker.totalBreakdown, config.corpses());
		say(c, "Session: " + Format.coins(s) + " (" + Format.time(sms) + ", "
			+ Format.coins(Tracker.perHour(s, sms)) + "/sa)"
			+ (tracker.running() ? (tracker.idle(now) ? " · boşta" : "") : " · durdu"));
		say(c, "Toplam: " + Format.coins(t) + " (" + Format.time(tms) + ", "
			+ Format.coins(Tracker.perHour(t, tms)) + "/sa)"
			+ (config.keyCost && !config.paidCorpses().isEmpty() ? " · anahtarlar düşüldü" : "")
			+ (config.foodCost ? " · yemek ve pot düşüldü" : ""));
		return say(c, "§7Tüm komutlar: /kazanc help");
	}

	/** /kazanc help: every command with a short line; hover for details, click to type it. */
	private int help(CommandContext<FabricClientCommandSource> c) {
		FabricClientCommandSource src = c.getSource();
		src.sendFeedback(Component.literal("§6§l[Kazanç] Komutlar"));
		src.sendFeedback(Component.literal("§7" + Help.INTRO));
		for (Help.Group group : Help.GROUPS) {
			src.sendFeedback(Component.literal("§e" + group.title() + ":"));
			for (Help.Entry e : group.entries()) {
				// Commands that take an argument are typed with a trailing space, the rest in full.
				String typed = "/kazanc" + (e.command().isEmpty() ? "" : " " + e.command())
					+ (e.usage().contains("<") || e.usage().contains("[") ? " " : "");
				Component hover = Component.literal("§b" + e.usage() + "\n§r" + e.details() + "\n§7Tıkla: sohbete yaz");
				MutableComponent line = Component.literal(" §b" + e.usage() + " §7- §r" + e.shortText())
					.setStyle(Style.EMPTY
						.withHoverEvent(new HoverEvent.ShowText(hover))
						.withClickEvent(new ClickEvent.SuggestCommand(typed)));
				src.sendFeedback(line);
			}
		}
		for (String note : Help.NOTES) src.sendFeedback(Component.literal("§7• " + note));
		return Command.SINGLE_SUCCESS;
	}

	private int say(CommandContext<FabricClientCommandSource> c, String text) {
		lastSrc = c.getSource();
		c.getSource().sendFeedback(Component.literal("§6[Kazanç] §r" + text));
		return Command.SINGLE_SUCCESS;
	}

	/** True while a button of the /kazanc menu runs its command (Fabric runs it before sendCommand returns). */
	private boolean fromMenu;

	/**
	 * Confirms a change in chat, only when the command was typed: the menu's buttons already show
	 * the new value (Mito, 2026-12-24). Results and errors use {@link #say}, they are always written.
	 */
	private int done(CommandContext<FabricClientCommandSource> c, String text) {
		if (!fromMenu) return say(c, text);
		lastSrc = c.getSource();
		return Command.SINGLE_SUCCESS;
	}

	// ---------- Glacite Mineshaft check (/kazanc mineshaft) ----------
	private net.minecraft.client.multiplayer.ClientLevel shaftLevel;
	private String shaftCode;
	private long shaftSeenAt;
	private long shaftStableAt;
	private Mineshaft.Count shaftLast;
	private boolean shaftDone;
	/** This mineshaft was found worth mining (also with the notice off, for the reminders). */
	private boolean shaftWorth;
	private String shaftBanner;
	private long shaftBannerUntil;

	private String toggleMineshaft() {
		config.mineshaftNotify = !config.mineshaftNotify;
		save();
		return "Mineshaft bildirimi " + (config.mineshaftNotify ? "açık." : "kapalı.");
	}

	private String mineshaftCommand(String op) {
		switch (op) {
			case "yukle", "yükle" -> {
				String text;
				try {
					text = Minecraft.getInstance().keyboardHandler.getClipboard();
				} catch (RuntimeException e) {
					text = null;
				}
				try {
					setMineshaft(Mineshaft.parse(text), null);
					return "Mineshaft ayarı panodan yüklendi: " + config.mineshaftMin.size() + " tür.";
				} catch (IllegalArgumentException e) {
					return "§c" + e.getMessage();
				}
			}
			case "liste" -> {
				StringBuilder b = new StringBuilder("Mineshaft ayarı" + (config.mineshaftMin == null ? " (siteden gelmedi, hepsi değmez)" : "") + ":");
				for (Map.Entry<String, String> t : Mineshaft.TYPES.entrySet()) b.append("\n§7").append(t.getValue()).append(": §r").append(Mineshaft.minText(Mineshaft.min(config.mineshaftMin, t.getKey() + "_1")));
				return b.toString();
			}
			default -> {
				return "Kullanım: /kazanc mineshaft (bildirim aç/kapa), /kazanc mineshaft yukle | liste";
			}
		}
	}

	/** New least-Lapis values from the site (button) or the clipboard; note = said in chat when not from a command. */
	private void setMineshaft(Map<String, Integer> m, String note) {
		config.mineshaftMin = new java.util.LinkedHashMap<>(m);
		save();
		if (note != null) chat(Component.literal("§6[Kazanç] §rMineshaft ayarı " + note + ": " + m.size() + " tür."));
	}

	/**
	 * Twice a second: in a new world, look for a mineshaft code on the scoreboard; once found, wait
	 * until the Frozen Corpses tab lines stay the same for 1.5 s (at most 10 s), then tell once.
	 */
	private final FossilBlocks fossilBlocks = new FossilBlocks();
	private final FossilWatch fossilWatch = new FossilWatch(this::onFossilBreak);

	/** Fossil blocks went by the player's mining; quartz outside a mineshaft is not a fossil. */
	private void onFossilBreak(int count) {
		if (Mineshaft.codeFromSidebar(sidebarLines(Minecraft.getInstance())) == null) return;
		countFossil(fossilBlocks.onBreak(count));
	}

	private void countFossil(long essence) {
		if (essence <= 0) return;
		long now = System.currentTimeMillis();
		double coins = tracker.onFossilBlocks(essence, now);
		if (config.debugLog) debug.fossil(essence, fossilBlocks.toString(), coins, now);
	}

	private void shaftTick(Minecraft client) {
		if (client.player == null || client.level == null) return;
		if (client.level != shaftLevel) {
			shaftLevel = client.level;
			shaftCode = null;
			shaftLast = null;
			shaftDone = false;
			shaftWorth = false;
		}
		if (shaftDone) return;
		long now = System.currentTimeMillis();
		if (shaftCode == null) {
			shaftCode = Mineshaft.codeFromSidebar(sidebarLines(client));
			if (shaftCode == null) return;
			shaftSeenAt = now;
		}
		Mineshaft.Count c = Mineshaft.count(tabLines(client));
		if (!c.equals(shaftLast)) {
			shaftLast = c;
			shaftStableAt = now;
			return;
		}
		boolean stable = c.all() > 0 && now - shaftStableAt >= 1500;
		if (!stable && now - shaftSeenAt < 10_000) return;
		shaftDone = true;
		int min = Mineshaft.min(config.mineshaftMin, shaftCode);
		shaftWorth = (c.all() > 0 || min == 0) && Mineshaft.worth(c.lapis(), min);
		if (!config.mineshaftNotify) return;
		chat(Component.literal("§6[Kazanç] §r" + Mineshaft.message(shaftCode, c, min)));
		shaftBanner = Mineshaft.banner(c, min);
		shaftBannerUntil = now + 4000;
		if (config.debugLog) debug.simple("mineshaft " + shaftCode + " lapis " + c.lapis() + "/" + c.all() + " min " + min, now);
	}

	// ---------- mining food and loadout reminders (/kazanc hatirlat) ----------
	private final Reminder reminder = new Reminder();
	private List<String> reminderLines = List.of();
	/** A block was hit since the last look (one that breaks at once is never seen being mined). */
	private boolean blockHit;
	private final Map<Reminder.Food, Integer> foodCounts = new java.util.EnumMap<>(Reminder.Food.class);
	private Reminder.Food foodHeld;
	/** Length of the last Cold Resistance potion in the hand (ms). */
	private long coldPotionMs;
	private boolean unreadableTold;
	private boolean effectsLoaded;

	/** Twice a second, after shaftTick. */
	private void reminderTick(Minecraft client) {
		boolean hit = blockHit;
		blockHit = false;
		if (client.player == null || client.level == null || !inSkyBlock) {
			reminderLines = List.of();
			foodCounts.clear();
			return;
		}
		long now = System.currentTimeMillis();
		if (!effectsLoaded) {
			effectsLoaded = true;
			reminder.load(config.effectsLeft, now);
		}
		reminder.onTime(now);
		// Also with the reminders off, so they know everything when turned on.
		readFood(client, now);
		// The text under the tab list; the field is opened like in skyhanni.classtweaker (LGPL-2.1).
		Component footer = client.gui.hud.getTabList().footer;
		List<String> tab = tabLines(client);
		reminder.onPetTab(tab);
		reminder.onEffects(Reminder.fromTab(tab), footer == null ? null : Reminder.fromFooter(footer.getString()), now);
		if (consumables.tick(tracker, prices, reminder::active)) save();
		if (Reminder.changed(config.effectsLeft, reminder.saved())) save();
		List<String> sidebar = sidebarLines(client);
		if ((hit || client.gameMode != null && client.gameMode.isDestroying()) && miningTool(client.player.getMainHandItem())
			&& sidebar.stream().noneMatch((l) -> l.contains("The Catacombs"))) reminder.onMining(now);
		boolean shaft = shaftCode != null;
		reminder.onPlace(shaft, !shaft && !sidebar.isEmpty(), shaftWorth, now);

		Reminder.Lines l = reminder.lines(config.remindFood, config.remindLoadout, config.wornLoadout, config.mineLoadout, config.spawnLoadout, now);
		reminderLines = l.lines();
		meterTick(client, tab, now);
		if (!l.ended().isEmpty()) {
			shaftBanner = "§c" + String.join(", ", l.ended().stream().map((f) -> f.title).toList()) + " bitti!";
			shaftBannerUntil = now + 4000;
			client.player.playSound(net.minecraft.sounds.SoundEvents.EXPERIENCE_ORB_PICKUP, 1f, 0.6f);
		}
		if (config.remindFood && !unreadableTold && reminder.unreadable(now) && now - joinedLevelAt(client, now) > 15_000) {
			unreadableTold = true;
			chat(Component.literal("§6[Kazanç] §eYemek ve potların aktif mi bilinmiyor§r: bir kez /effects yazıp menüyü aç (birden çok sayfaysa hepsine bak). §7(kapatmak için /kazanc hatirlat yemek)"));
		}
	}

	/** The mineshaft (its level) the full RNG Meter was told in, so the big text comes once. */
	private net.minecraft.client.multiplayer.ClientLevel meterTold;

	/** A Vanguard corpse waits, the meter is full and no drop is selected: its loot would not use the meter (Mito, 2027-01-01). */
	private void meterTick(Minecraft client, List<String> tab, long now) {
		if (!config.remindMeter || shaftCode == null || !Mineshaft.vanguardWaits(tab)) return;
		String drop = rngMeter.fullFor(prices);
		if (drop == null) return;
		String line = "§6RNG Meter dolu, drop seç: §f" + drop + " §b(/rng)";
		if (!reminder.closed(line)) {
			List<String> lines = new ArrayList<>(reminderLines);
			lines.add(0, line);
			reminderLines = lines;
		}
		if (meterTold == client.level) return;
		meterTold = client.level;
		shaftBanner = "§cRNG Meter dolu, drop seçili değil!";
		shaftBannerUntil = now + 4000;
		client.player.playSound(net.minecraft.sounds.SoundEvents.EXPERIENCE_ORB_PICKUP, 1f, 0.6f);
	}

	/** A food or potion of the player's own was used: its cost goes to the session (/kazanc yemek takes it off). */
	private void used(Reminder.Food f, long now) {
		consumables.used(f, tracker, prices);
		save();
		if (config.debugLog) debug.simple("used " + f.name() + (tracker.running() ? " " + Math.round(Consumables.cost(f, prices)) : " (no session)"), now);
	}

	private net.minecraft.client.multiplayer.ClientLevel reminderLevel;
	private long reminderLevelAt;

	/** When this world was first seen: its tab list needs some seconds. */
	private long joinedLevelAt(Minecraft client, long now) {
		if (client.level != reminderLevel) {
			reminderLevel = client.level;
			reminderLevelAt = now;
		}
		return reminderLevelAt;
	}

	/** The last right click with an item, and how long after it a food gone from the hand was eaten (as Surveyor). */
	private long useAt;
	private static final long USE_MS = 2_500;

	/** One less of a food that was in the hand, with no menu open: it was eaten. */
	private void readFood(Minecraft client, long now) {
		Inventory inv = client.player.getInventory();
		boolean menu = client.player.containerMenu != client.player.inventoryMenu;
		for (Reminder.Food f : Reminder.Food.values()) {
			int n = 0;
			for (int i = 0; i < inv.getContainerSize(); i++) {
				net.minecraft.world.item.ItemStack stack = inv.getItem(i);
				if (!stack.isEmpty() && Tracker.strip(stack.getHoverName().getString()).trim().equals(f.title)) n += stack.getCount();
			}
			Integer before = foodCounts.put(f, n);
			if (before != null && n == before - 1 && foodHeld == f && !menu) {
				reminder.onEaten(f, now);
				// Dropped (Q) also leaves the hand: only after a right click was it eaten.
				if (now - useAt <= USE_MS) used(f, now);
			}
		}
		net.minecraft.world.item.component.ItemLore lore = client.player.getMainHandItem().get(net.minecraft.core.component.DataComponents.LORE);
		long potion = lore == null ? 0 : Reminder.potionTime(lore.lines().stream().map(Component::getString).toList());
		if (potion > 0) coldPotionMs = potion;
		String held = Tracker.strip(client.player.getMainHandItem().getHoverName().getString()).trim();
		foodHeld = null;
		for (Reminder.Food f : Reminder.Food.values()) if (f.title.equals(held)) foodHeld = f;
	}

	/** Pickaxes, drills and gauntlets say their Breaking Power. */
	private static boolean miningTool(net.minecraft.world.item.ItemStack stack) {
		if (stack.isEmpty()) return false;
		net.minecraft.world.item.component.ItemLore lore = stack.get(net.minecraft.core.component.DataComponents.LORE);
		return lore != null && lore.lines().stream().anyMatch((l) -> l.getString().contains("Breaking Power"));
	}

	private String reminderStatus() {
		Map<String, Long> left = reminder.saved();
		String foods = String.join(", ", java.util.Arrays.stream(Reminder.Food.values()).map((f) -> f.title + ": "
			+ (!reminder.known(f) ? "§ebilinmiyor (/effects aç)§r" : reminder.active(f) ? "§a" + Math.max(1, left.get(f.name()) / 60_000) + " dk§r" : "aktif değil")).toList());
		return foods + ". Yemek ve pot hatırlatma " + (config.remindFood ? "§aaçık§r" : "kapalı") + ", loadout hatırlatma " + (config.remindLoadout ? "§aaçık§r" : "kapalı")
			+ ". Kazma: " + config.mineLoadout + ", spawn: " + config.spawnLoadout + ", üstündeki: " + (config.wornLoadout == null ? "bilinmiyor" : config.wornLoadout)
			+ ". §7(/kazanc hatirlat yemek | loadout | meter | kazma <ad> | spawn <ad>)";
	}

	/** yemek, loadout: on/off; kazma, spawn: the loadout's name, without one the loadout worn now. */
	private int reminderCommand(CommandContext<FabricClientCommandSource> c, String arg) {
		String[] p = arg.split("\\s+", 2);
		String op = p[0].toLowerCase(java.util.Locale.ROOT);
		switch (op) {
			case "yemek" -> {
				config.remindFood = !config.remindFood;
				save();
				return done(c, "Yemek ve pot hatırlatma " + (config.remindFood ? "açık." : "kapalı."));
			}
			case "loadout" -> {
				config.remindLoadout = !config.remindLoadout;
				save();
				return done(c, "Loadout hatırlatma " + (config.remindLoadout ? "açık." : "kapalı."));
			}
			case "meter" -> {
				config.remindMeter = !config.remindMeter;
				save();
				return done(c, "Vanguard'da RNG Meter uyarısı " + (config.remindMeter ? "açık." : "kapalı."));
			}
			case "kazma", "spawn" -> {
				String name = p.length > 1 ? p[1].trim() : config.wornLoadout;
				if (name == null) return say(c, "§cÜstündeki loadout bilinmiyor.§r Önce oyunda o loadout'u giy, sonra tekrar bas (ya da /kazanc hatirlat " + op + " <ad>).");
				if (op.equals("kazma")) config.mineLoadout = name;
				else config.spawnLoadout = name;
				save();
				return done(c, (op.equals("kazma") ? "Kazma" : "Spawn") + " loadout'u: " + name + ".");
			}
			default -> {
				return say(c, "Kullanım: /kazanc hatirlat yemek | loadout | meter (aç/kapa), /kazanc hatirlat kazma <ad> | spawn <ad>");
			}
		}
	}

	private static List<String> sidebarLines(Minecraft client) {
		List<String> out = new ArrayList<>();
		var sb = client.level.getScoreboard();
		var obj = sb.getDisplayObjective(net.minecraft.world.scores.DisplaySlot.SIDEBAR);
		if (obj == null) return out;
		for (var e : sb.listPlayerScores(obj)) {
			if (e.isHidden()) continue;
			var team = sb.getPlayersTeam(e.owner());
			out.add(net.minecraft.world.scores.PlayerTeam.formatNameForTeam(team, e.ownerName()).getString());
		}
		return out;
	}

	private static List<String> tabLines(Minecraft client) {
		List<String> out = new ArrayList<>();
		var conn = client.getConnection();
		if (conn == null) return out;
		for (var p : conn.getListedOnlinePlayers()) {
			Component d = p.getTabListDisplayName();
			if (d != null) out.add(d.getString());
		}
		return out;
	}

	/** "Kazmaya değer · 2 Lapis" big in the middle of the screen for 4 s. */
	private static final String REMINDER_CLOSE = " §7[x]";
	private static final String REMINDER_CLOSE_HOVER = " §c[x]";
	private static final int REMINDER_TOP = 22;
	private static final int REMINDER_STEP = 14;
	private static final float REMINDER_SCALE = 1.3f;
	private double reminderMouseX = -1;
	private double reminderMouseY = -1;

	/** The reminder line whose [x] is at this place, as renderShaftBanner draws them; -1 = none. */
	private int reminderCloseAt(double mx, double my) {
		Minecraft mc = Minecraft.getInstance();
		double top = my - mc.getWindow().getGuiScaledHeight() / 4f - REMINDER_TOP + 2;
		int i = (int) Math.floor(top / REMINDER_STEP);
		if (i < 0 || i >= reminderLines.size()) return -1;
		double right = mc.getWindow().getGuiScaledWidth() / 2f + mc.font.width(reminderLines.get(i) + REMINDER_CLOSE) * REMINDER_SCALE / 2;
		return mx <= right + 2 && mx >= right - mc.font.width("[x]") * REMINDER_SCALE - 2 ? i : -1;
	}

	/** A click on a line's [x] closes that line (Mito, 2026-12-31). */
	private boolean closeReminder(double mx, double my, int button) {
		int i = button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT ? reminderCloseAt(mx, my) : -1;
		if (i < 0) return false;
		String line = reminderLines.get(i);
		reminder.close(line);
		reminderLines = reminderLines.stream().filter((l) -> !l.equals(line)).toList();
		return true;
	}

	private void renderShaftBanner(net.minecraft.client.gui.GuiGraphicsExtractor g, net.minecraft.client.DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		int w = mc.getWindow().getGuiScaledWidth();
		int h = mc.getWindow().getGuiScaledHeight();
		// The reminders stay below the banner's place until each is done.
		for (int i = 0; i < reminderLines.size(); i++) {
			String line = reminderLines.get(i);
			// With the chat open the mouse is free: each line can be closed.
			if (hud.chatOpen) line += reminderCloseAt(reminderMouseX, reminderMouseY) == i ? REMINDER_CLOSE_HOVER : REMINDER_CLOSE;
			g.pose().pushMatrix();
			g.pose().translate(w / 2f, h / 4f + REMINDER_TOP + i * REMINDER_STEP);
			g.pose().scale(REMINDER_SCALE, REMINDER_SCALE);
			g.text(mc.font, line, -mc.font.width(line) / 2, 0, 0xFFFFFFFF, true);
			g.pose().popMatrix();
		}
		String text = shaftBanner;
		if (text == null || System.currentTimeMillis() > shaftBannerUntil) return;
		g.pose().pushMatrix();
		g.pose().translate(w / 2f, h / 4f);
		g.pose().scale(2f, 2f);
		g.text(mc.font, text, -mc.font.width(text) / 2, 0, 0xFFFFFFFF, true);
		g.pose().popMatrix();
	}

	// ---------- forge plan shopping list (/kazanc forge) ----------
	private int listToggle(CommandContext<FabricClientCommandSource> c) {
		if (shoppingList == null) return say(c, "Yüklü liste yok. Sitede Forge planı sekmesi → 'Moda gönder' (olmazsa 'Mod için kopyala', sonra /kazanc forge yukle).");
		config.listVisible = !config.listVisible;
		save();
		if (config.listVisible && !shoppingList.baseLoaded && hasKey()) loadListBase(c.getSource(), !fromMenu);
		return done(c, config.listVisible ? "Forge listesi gösteriliyor." : "Forge listesi gizlendi (/kazanc forge ile açılır).");
	}

	/** A new plan replaces the loaded one and is shown. */
	private void setPlan(ShoppingList l, String text) {
		shoppingList = l;
		config.listText = text.trim();
		config.listPlaced = l.placed;
		config.listVisible = true;
		save();
	}

	/** The site's "Moda gönder" on the forge plan (Mito, 2026-12-26): like /kazanc forge yukle, one short line in chat. */
	private void planFromSite(ShoppingList l, String text) {
		setPlan(l, text);
		// Not in SkyBlock yet: the sack and storage counts are asked for on joining.
		listBaseAsked = inSkyBlock && Minecraft.getInstance().player != null && hasKey();
		if (listBaseAsked) loadListBase(joinSource(), false);
		chat(Component.literal("§6[Kazanç] §rForge planı siteden geldi: " + l.rows.size() + " satır."
			+ (hasKey() ? "" : " §eAPI anahtarı yok (/kazanc api), sadece envanter sayılır.")));
	}

	private int listCommand(CommandContext<FabricClientCommandSource> c, String op) {
		switch (op) {
			case "yukle", "yükle" -> {
				String text;
				try {
					text = Minecraft.getInstance().keyboardHandler.getClipboard();
				} catch (RuntimeException e) {
					text = null;
				}
				ShoppingList l;
				try {
					l = ShoppingList.parse(text);
				} catch (IllegalArgumentException e) {
					return say(c, "§c" + e.getMessage());
				}
				setPlan(l, text);
				say(c, "Forge planı yüklendi: " + l.rows.size() + " satır. Liste solda; envanteri (E) ya da bir menüyü açınca menünün soluna yapışır, satırlara oradan tıkla.");
				if (hasKey()) loadListBase(c.getSource(), true);
				else say(c, "§eAPI anahtarı yok (/kazanc api): sack ve storage sayılamaz, sadece envanter sayılır.");
				return Command.SINGLE_SUCCESS;
			}
			case "yenile" -> {
				if (shoppingList == null) return say(c, "Yüklü liste yok.");
				if (!hasKey()) return say(c, "§cAPI anahtarı yok (/kazanc api).");
				loadListBase(c.getSource(), true);
				return done(c, "Sack ve storage sayıları API'den yeniden alınıyor.");
			}
			case "sil" -> {
				shoppingList = null;
				config.listText = null;
				config.listPlaced = null;
				config.listVisible = false;
				save();
				return done(c, "Liste silindi.");
			}
			case "goster", "göster" -> {
				if (shoppingList == null) return say(c, "Yüklü liste yok.");
				config.listVisible = true;
				save();
				return done(c, "Liste gösteriliyor.");
			}
			case "gizle" -> {
				config.listVisible = false;
				save();
				return done(c, "Liste gizlendi.");
			}
			default -> {
				return say(c, "Kullanım: /kazanc forge (aç/kapa), /kazanc forge yukle | yenile | sil");
			}
		}
	}

	// ---------- sack sell plan (/kazanc satis) ----------
	/** The sell screen; the sack counts are asked for on opening unless they just came. */
	private void openSell(String family) {
		pendingScreen = () -> new SellScreen(this, family);
		sellError = null;
		if (hasKey() && System.currentTimeMillis() - sellPlan.loadedAt > 60_000) sellSacks();
	}

	/** A row of the guide over an open sack: that menu closes first, as with Esc. */
	void openSellFromSack(String family) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) return;
		player.closeContainer();
		openSell(family);
	}

	/** /kazanc satis rehber [yer]: the guide over an open sack on or off, or back to its default place and size. */
	private int sellCommand(CommandContext<FabricClientCommandSource> c, String op) {
		if (op.equals("rehber")) {
			config.sackGuide = !config.sackGuide;
			save();
			return done(c, config.sackGuide ? "Sack rehberi açık." : "Sack rehberi kapalı (/kazanc satis rehber ile açılır).");
		}
		if (op.equals("rehber yer")) {
			config.sackX = null;
			config.sackY = null;
			config.sackScale = 1f;
			save();
			return done(c, "Sack rehberi varsayılan yerine döndü.");
		}
		return say(c, "Kullanım: /kazanc satis (ekranı aç), /kazanc satis rehber (sack üstündeki kutu aç/kapa), /kazanc satis rehber yer (yerini sıfırla)");
	}

	/** "Sack'leri yenile"; an error is shown in the screen. */
	void sellSacks() {
		if (sellLoading || !hasKey()) return;
		sellLoading = true;
		sellError = null;
		fetchSacks((counts) -> {
			sellLoading = false;
			sellPlan.setBase(counts, System.currentTimeMillis());
		}, (err) -> {
			sellLoading = false;
			sellError = err;
		});
	}

	/** "Fiyatları yenile" in the sell screen. */
	void sellPrices() {
		if (sellPricesLoading) return;
		sellPricesLoading = true;
		sellError = null;
		refreshPricesAsync((err) -> {
			sellPricesLoading = false;
			if (err != null) sellError = "Fiyatlar alınamadı (" + err + "), eski fiyatlar duruyor.";
		});
	}

	/** {@code way} "" = the best one again. */
	void sellChoose(String family, String way) {
		sellPlan.choose(family, way.isEmpty() ? null : way);
		save();
	}

	/** The site's tax and 'Toplama kat' boxes come along when it asks for the meter; an older site sends none. */
	private void siteTotals(String text) {
		SellPlan.Site s = SellPlan.Site.parse(text);
		if (s == null || Double.valueOf(s.tax()).equals(config.siteTax) && s.ticks().equals(config.siteTicks)) return;
		config.siteTax = s.tax();
		config.siteTicks = s.ticks();
		sellPlan.useSite(config.siteTax, config.siteTicks);
		save();
	}

	void sellAuto() {
		config.sellWays.clear();
		save();
	}

	/** A click on a step: its one command; the amount to buy goes to the clipboard. */
	void sellStep(SellPlan.Act a) {
		Minecraft mc = Minecraft.getInstance();
		String command = SellPlan.command(a);
		if (mc.player == null || command == null) return;
		if (a.kind() == 'b') mc.keyboardHandler.setClipboard(String.valueOf(a.n()));
		mc.player.connection.sendCommand(command);
	}

	/** A click on a list row: one command, only on the player's click. */
	public void listClick(ShoppingList.Row r) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		if (r.action() == 'c') {
			mc.player.connection.sendCommand("viewrecipe " + r.id());
		} else if (r.action() == 'b') {
			long left = shoppingList.left(r);
			mc.keyboardHandler.setClipboard(String.valueOf(left));
			mc.player.connection.sendCommand("bz " + r.name());
		}
	}

	/** Sacks and storage for the shopping list from the Hypixel API ({@code src} null = quiet; {@code tellDone} false = only errors in chat). */
	private void loadListBase(FabricClientCommandSource src, boolean tellDone) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		ShoppingList list = shoppingList;
		if (player == null || list == null || !hasKey()) return;
		String uuid = player.getUUID().toString().replace("-", "");
		String key = config.apiKey.trim();
		Thread t = new Thread(() -> {
			String err = null;
			Map<String, Long> sacks = null;
			Map<String, Map<String, Long>> storage = null;
			try {
				HttpRequest req = HttpRequest.newBuilder(URI.create(SackCheck.URL + uuid))
					.header("API-Key", key).timeout(Duration.ofSeconds(30)).GET().build();
				HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
				readProfile(res.body(), uuid);
				sacks = SackCheck.parseSacks(res.body(), uuid);
				storage = ShoppingList.parseStorage(res.body(), uuid);
			} catch (IllegalStateException e) {
				err = e.getMessage();
			} catch (Exception e) {
				LOG.warn("Hypixel API failed: {}", e.toString());
				err = "Hypixel API'ye ulaşılamadı (" + e.getClass().getSimpleName() + ").";
			}
			Map<String, Long> s = sacks;
			Map<String, Map<String, Long>> st = storage;
			String e = err;
			mc.execute(() -> {
				if (s != null) {
					list.setBase(s, st);
					if (src != null && tellDone) src.sendFeedback(Component.literal("§6[Kazanç] §rListe: sack ve storage sayıları API'den alındı" + (st.isEmpty() ? " (storage gelmedi, açınca okunur)." : ".")));
				} else if (src != null) src.sendFeedback(Component.literal("§6[Kazanç] §c" + e));
				else LOG.warn("Shopping list base: {}", e);
			});
		}, "miningprofit-list");
		t.setDaemon(true);
		t.start();
	}

	// ---------- sack check against the Hypixel API ----------
	/** A gem row of the Gemstones Sack guide: Hypixel's recipe search for that gem shows all its tiers. */
	public void gemClick(GemGuide.Plan p) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) mc.player.connection.sendCommand(GemGuide.command(p));
	}

	/** Turns the Gemstones Sack guide on or off (/kazanc gemrehber, [x] on the box). */
	private String toggleGemGuide() {
		config.gemGuide = !config.gemGuide;
		save();
		return config.gemGuide ? "Gemstone rehberi açık." : "Gemstone rehberi kapalı (/kazanc gemrehber ile açılır).";
	}

	/** /kazanc gemrehber yer: back to the default place (above the sack menu) and size. */
	private String gemGuideCommand(String arg) {
		if (!arg.equals("yer")) return "Kullanım: /kazanc gemrehber (aç/kapa) ya da /kazanc gemrehber yer (yerini ve boyutunu sıfırla).";
		config.gemX = null;
		config.gemY = null;
		config.gemScale = 1f;
		save();
		return "Gemstone rehberi varsayılan yerine döndü.";
	}

	/** Runs /kazanc <sub> as if typed (Fabric runs it on the client). */
	public void runCommand(String sub) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) mc.player.connection.sendCommand("kazanc " + sub);
	}

	/** A button in the /kazanc menu: the same command, without confirming the change in chat (see {@link #done}). */
	public void runFromMenu(String sub) {
		fromMenu = true;
		try {
			runCommand(sub);
		} finally {
			fromMenu = false;
		}
	}

	public boolean hasApiKey() {
		return hasKey();
	}

	/** "1.0.59+26.3", short for the menu button. */
	public String version() {
		if (updater == null) return "?";
		String mc = gameVersion();
		return updater.currentVersion() + (mc == null ? "" : "+" + mc);
	}

	private boolean hasKey() {
		return config.apiKey != null && !config.apiKey.isBlank();
	}

	/** Tries the key just saved; with no base yet, the answer becomes the base. */
	private void tryKey(FabricClientCommandSource src) {
		if (!config.sackCheck.hasBase()) takeBase(src, "Anahtar çalışıyor.");
		else fetchSacks(src, (counts) -> say(src, "Anahtar çalışıyor."));
	}

	// ---------- API key between the site and the mod (KeyShare) ----------

	private static final java.util.regex.Pattern SITE_ANSWER = java.util.regex.Pattern.compile("(ver|verme)-(\\d{1,9})");

	/** Listener thread: reads the page's message; a bad one is answered with its error. */
	private static String keyRoute(String text, java.util.function.BiFunction<KeyShare.Message, Long, String> then) {
		try {
			return then.apply(KeyShare.read(text), System.currentTimeMillis());
		} catch (IllegalArgumentException e) {
			return e.getMessage();
		}
	}

	private boolean paired(String code) {
		java.util.List<String> pairs = config.sitePairs;
		return pairs != null && pairs.contains(KeyShare.hash(code));
	}

	private KeyShare.Side keySide(long now) {
		return KeyShare.side(config.apiKey, config.apiKeySetAt, badKey, config.apiKeyRemovedAt, now);
	}

	/** "Modla eşleştir" on the site (listener thread): the player is asked in chat, once per browser. */
	private String sitePairs(String code, long now) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return "oyunda degil";
		int question = keyShare.ask(code, now);
		if (question == 0) return "mesgul";
		mc.execute(() -> chat(askPair(question)));
		return "ok";
	}

	private static Component askPair(int question) {
		return Component.literal("§6[Kazanç] §eSite modla eşleşmek istiyor; API anahtarı ikisi arasında kendiliğinden paylaşılacak. İzin ver? ")
			.append(button("§a§l[Ver]", "/kazanc api ver-" + question, "Bir kez sorulur; sonra anahtar iki yönde kendiliğinden eşitlenir"))
			.append(Component.literal(" "))
			.append(button("§c§l[Verme]", "/kazanc api verme-" + question, "Eşleşmez, anahtar verilmez"))
			.append(Component.literal(" §7(T'ye bas, tıkla; 1 dk geçerli. Sitede 'Modla eşleştir'e sen basmadıysan Verme de.)"));
	}

	private String answerSite(boolean yes, int question) {
		String code = keyShare.answer(question, yes, System.currentTimeMillis());
		if (code == null) return "Bu sorunun süresi geçti. Sitede yeniden 'Modla eşleştir'e bas.";
		if (!yes) return "Tamam, eşleşmedi, anahtar verilmedi.";
		// A new list each time: the listener thread reads it.
		java.util.List<String> pairs = new java.util.ArrayList<>(config.sitePairs == null ? java.util.List.of() : config.sitePairs);
		pairs.add(KeyShare.hash(code));
		while (pairs.size() > 5) pairs.remove(0); // old browsers
		config.sitePairs = pairs;
		save();
		return "Site modla eşleşti. API anahtarı artık kendiliğinden eşitlenir (site açıkken).";
	}

	private String siteUnpairs(String code) {
		Minecraft.getInstance().execute(() -> {
			if (!paired(code)) return;
			java.util.List<String> pairs = new java.util.ArrayList<>(config.sitePairs);
			pairs.remove(KeyShare.hash(code));
			config.sitePairs = pairs;
			save();
		});
		return "ok";
	}

	/** An open, paired page says how its key stands (listener thread); the answer says who hands over. */
	private String siteSyncs(KeyShare.Message m, long now) {
		if (!paired(m.code())) return "eslesme yok";
		KeyShare.Side site = KeyShare.side(m.rest(), now);
		siteSeenAt = now;
		String key = config.apiKey;
		long setAt = config.apiKeySetAt;
		switch (keyShare.decide(site, KeyShare.side(key, setAt, badKey, config.apiKeyRemovedAt, now), now)) {
			case TAKE:
				return "ok gonder";
			case GIVE:
				Minecraft.getInstance().execute(() -> chat(Component.literal("§6[Kazanç] §rAPI anahtarı siteye de gönderildi.")));
				return "ok anahtar\n" + key.trim() + "\n" + setAt;
			case MOD_REFUSED:
				return "ok reddedildi";
			case SITE_REFUSED:
				badKey = key.trim();
				return "ok ayni";
			default:
				return "ok ayni";
		}
	}

	/** The page's key, after "ok gonder" (listener thread): tried at Hypixel first, so it can't push out a working one. */
	private String siteSendsKey(KeyShare.Message m, long now) {
		if (!paired(m.code())) return "eslesme yok";
		KeyShare.Key k = KeyShare.key(m.rest(), now);
		Minecraft.getInstance().execute(() -> {
			KeyShare.Side site = new KeyShare.Side(KeyShare.hash(k.key()), k.setAt(), false, false);
			if (keyShare.decide(site, keySide(now), now) != KeyShare.Sync.TAKE || !keyShare.startTry(site.hash())) return;
			String uuid = playerId();
			Thread t = new Thread(() -> {
				KeyCheck.Result r = KeyCheck.askUntilSure(() -> KeyCheck.ask(http, KeyCheck.URL, uuid, k.key()), SITE_KEY_TRIES, SITE_KEY_RETRY_MS);
				Minecraft.getInstance().execute(() -> siteKeyTried(k, site, r));
			}, "miningprofit-site-key");
			t.setDaemon(true);
			t.start();
		});
		return "ok";
	}

	/** Game thread: Hypixel's answer about the site's key. */
	private void siteKeyTried(KeyShare.Key k, KeyShare.Side site, KeyCheck.Result r) {
		long now = System.currentTimeMillis();
		keyShare.endTry(site.hash(), r == KeyCheck.Result.INVALID, now);
		if (KeyShare.sync(site, keySide(now)) != KeyShare.Sync.TAKE) return; // typed in the game meanwhile: the newer one stays
		KeyCheck.State mine = keyState();
		if (r == KeyCheck.Result.INVALID) {
			if (keyRefusedWaiting) return; // its message comes and says that the site has no working key either
			tell("§cSitedeki API anahtarı çalışmıyor, Hypixel kabul etmedi. §r" + (mine == KeyCheck.State.WORKS ? "Moddaki çalışan anahtar duruyor." : "Yenisini siteye ya da oyuna yaz."));
			return;
		}
		// Hypixel can't be asked now: a working key stays, the page offers its own again in a few seconds.
		if (r == KeyCheck.Result.UNKNOWN && mine == KeyCheck.State.WORKS) return;
		config.apiKey = k.key();
		config.apiKeySetAt = k.setAt();
		config.apiKeyRemovedAt = 0;
		save();
		keyCheckedAt = now;
		noteKey(k.key(), r);
		if (r == KeyCheck.Result.OK) {
			tell("§aAPI anahtarı siteden geldi ve çalışıyor.");
			keyWorks();
		} else {
			siteKeyUnsure = k.key();
			tell("§eAPI anahtarı siteden geldi ama Hypixel'e sorulamadı, çalışıp çalışmadığı belli değil. §rMod denemeye devam ediyor.");
		}
	}

	/** Chat, or on entering SkyBlock when still in the main menu. */
	private void tell(String text) {
		if (Minecraft.getInstance().player != null) chat(Component.literal("§6[Kazanç] §r" + text));
		else keyNote = text;
	}

	/** A new key works: what the old one couldn't load is loaded now. */
	private void keyWorks() {
		FabricClientCommandSource src = joinSource();
		if (src == null || Minecraft.getInstance().player == null) return; // done on entering SkyBlock
		if (!config.sackCheck.hasBase()) {
			takeBase(src, null);
		} else if (config.sackCheck.previousPending && joined) {
			prevTries = 0;
			prevCheckAt = System.currentTimeMillis();
		}
		if (shoppingList != null && !shoppingList.baseLoaded) listBaseAsked = false;
	}

	/**
	 * Hypixel refused the saved key on entering SkyBlock. Paired: an open site page first gets the time to
	 * bring its own; only if that doesn't help either the player is told (Mito, 2026-12-23).
	 */
	private void keyRefused() {
		String renew = "developer.hypixel.net → Regenerate, sonra /kazanc api <yeni anahtar> §b[tıkla]";
		if (config.sitePairs == null || config.sitePairs.isEmpty()) {
			chat(clickable("§cHypixel API anahtarın çalışmıyor (süresi bitmiş ya da geçersiz). §rSack kontrolü yapılamaz. " + renew, "/kazanc api "));
			return;
		}
		long since = System.currentTimeMillis();
		keyRefusedWaiting = true;
		java.util.concurrent.CompletableFuture.delayedExecutor(SITE_KEY_WAIT_MS, java.util.concurrent.TimeUnit.MILLISECONDS).execute(() ->
			Minecraft.getInstance().execute(() -> {
				keyRefusedWaiting = false;
				if (!hasKey() || !config.apiKey.trim().equals(badKey)) return; // a new key came
				chat(clickable(siteSeenAt >= since
					? "§cHypixel API anahtarı çalışmıyor, sitede de çalışan anahtar yok. §rYenisini siteye ya da oyuna yaz, öbürüne kendiliğinden geçer: " + renew
					: "§cHypixel API anahtarın çalışmıyor, site de açık değil. §rSitede yeni anahtar varsa siteyi aç, kendiliğinden gelir; yoksa " + renew, "/kazanc api "));
			}));
	}

	/** Remembers what Hypixel said about a key, for the site ({@link KeyShare#sync}). */
	private void noteKey(String key, KeyCheck.Result r) {
		if (r == KeyCheck.Result.INVALID) badKey = key;
		else if (r == KeyCheck.Result.OK) {
			okAt = System.currentTimeMillis();
			okKey = key;
			if (key.equals(badKey)) badKey = null;
		}
	}

	private KeyCheck.State keyState() {
		return KeyCheck.state(config.apiKey, config.apiKeySetAt, okKey, okAt, badKey, System.currentTimeMillis());
	}

	/** The key's line in the menu: whether it works, not only that there is one (Mito, 2026-12-29). */
	public String keyLine() {
		return switch (keyState()) {
			case NONE -> "§7yok";
			case WORKS -> "§açalışıyor";
			case REFUSED -> "§cçalışmıyor";
			case OLD -> keyChecking ? "§edeneniyor..." : "§eeskimiş";
			case UNTESTED -> keyChecking ? "§edeneniyor..." : "§edenenemedi";
		};
	}

	/** The menu opened: a test older than 5 minutes is done again. */
	public void refreshKey() {
		if (hasKey() && System.currentTimeMillis() - keyCheckedAt >= KeyCheck.RECHECK_MS) checkKey(null);
	}

	/** The account's id, known in the main menu too. */
	private static String playerId() {
		return Minecraft.getInstance().getUser().getProfileId().toString().replace("-", "");
	}

	private static String mask(String key) {
		return key.length() <= 4 ? "****" : "****" + key.substring(key.length() - 4);
	}

	private static void say(FabricClientCommandSource src, String text) {
		src.sendFeedback(Component.literal("§6[Kazanç] §r" + text));
	}

	private static final String BASE_TAKEN = "Sack sayıları API'den alındı, kontrol bunlarla karşılaştırır.";

	/** Takes the API's sack counts as the new base of the check, then says {@code done} (null = nothing); errors are always said. */
	private void takeBase(FabricClientCommandSource src, String done) {
		fetchSacks(src, (counts) -> {
			config.sackCheck.setBase(counts, System.currentTimeMillis());
			save();
			if (done != null) say(src, done);
		});
	}

	/** Earnings the check compares: the running session's, or right after /kazanc bitir the ended one's. */
	private double checkedCoins(long now) {
		boolean ended = !tracker.running() && tracker.sessionMs(now) == 0 && config.sackCheck.endedCoins != null;
		return ended ? config.sackCheck.endedCoins : Tracker.net(tracker.sessionCoins, tracker.sessionBreakdown, config.corpses());
	}

	/**
	 * Compares the API's sack counts now with the base and what the mod read since. {@code auto}:
	 * started by the mod itself (after a server change), so it stays quiet unless items are added.
	 */
	private void check(FabricClientCommandSource src, boolean auto) {
		// The session the previous game ended is checked first; the new one gets its base after.
		boolean previous = config.sackCheck.previousPending;
		if (!auto) say(src, previous ? "Önceki session'ın sack sayıları API ile karşılaştırılıyor..."
			: "Sack sayıları API'den karşılaştırılıyor...");
		fetchSacks(src, auto, (counts) -> {
			long now = System.currentTimeMillis();
			// Something else (e.g. /kazanc baslat) took over meanwhile.
			if (previous != config.sackCheck.previousPending) return;
			Double ended = config.sackCheck.endedCoins;
			double modCoins = previous ? (ended != null ? ended : 0) : checkedCoins(now);
			SackCheck.Result r = config.sackCheck.compare(counts, prices);
			if (r.apiUnchanged() && previous) {
				if (prevTries++ < PREV_TRIES) {
					if (prevTries == 1) say(src, "Hypixel önceki session'ın sack verisini henüz güncellemedi; birkaç dakika içinde kendiliğinden tekrar bakılacak.");
					prevCheckAt = now + AUTO_CHECK_MS;
					return;
				}
				// Gave up: the base stays, so /kazanc kontrol compares both sessions together.
				config.sackCheck.previousPending = false;
				save();
				say(src, "Hypixel ~10 dk'dır güncellemedi, önceki session ayrı kontrol edilemedi. /kazanc kontrol önceki ve bu session'ı birlikte karşılaştırır.");
				return;
			}
			report(src, auto, r, config.sackCheck.essence(counts), modCoins, now, previous);
			if (previous) {
				// The API now (after the previous session) is where the new session starts.
				config.sackCheck.rebase(counts, now);
				save();
				say(src, "Sack sayıları API'den yeniden alındı; yeni session bundan sonrasıyla karşılaştırılır.");
			}
		});
	}

	/** Tells what a check found (and adds the missing items when Oto düzelt is on in the menu). */
	private void report(FabricClientCommandSource src, boolean auto, SackCheck.Result r, SackCheck.Essence essence, double modCoins, long now, boolean previous) {
		String who = previous ? "Önceki session: " : "";
		if (r.apiUnchanged()) {
			if (auto) {
				// Hypixel has not saved yet: look once more a bit later.
				if (autoTries++ < 2) autoCheckAt = now + AUTO_CHECK_MS;
				return;
			}
			say(src, "Hypixel sack verisini henüz güncellemedi (birkaç dakika gecikebiliyor). 2-3 dk sonra /kazanc kontrol yaz.");
			return;
		}
		config.sackCheck.setMissing(r.diffs(), prices, previous);
		// Kept with the session it belongs to, for /kazanc gecmis.
		History.Check hc = History.check(r, modCoins, prices, now);
		if (essence != null) {
			hc.essenceApi = essence.api();
			hc.essenceRead = essence.read();
		}
		if (endedState(previous, now)) {
			History.Session rec = config.history.find(config.sackCheck.endedId);
			if (rec != null) {
				History.addHand(hc, config.sackCheck, rec.check, config.autoFix, prices);
				rec.check = hc;
			}
		} else {
			History.addHand(hc, config.sackCheck, config.liveCheck, config.autoFix, prices);
			config.liveCheck = hc;
		}
		if (r.diffs().isEmpty()) {
			config.sackCheck.lastReport = null;
			tracker.clearApiWarnings();
			save();
			if (!auto) say(src, who + "§aSack sayıları tutuyor§r: API ile modun okuduğu aynı (" + r.matched() + " item). Kazanç: " + Format.coins(modCoins) + ".");
			return;
		}
		// Netted per family, the same amount Düzelt adds.
		double missingCoins = SackCheck.missingCoins(SackCheck.familyMissing(r.diffs(), prices), prices);
		if (config.autoFix) {
			fix(src, true);
			return;
		}
		// Fossil Essence is checked without a word in chat (Mito, 2027-01-01); /kazanc gecmis shows both numbers.
		List<SackCheck.Diff> told = r.diffs().stream().filter(d -> !d.id().equals(Prices.FOSSIL_ESSENCE)).toList();
		if (told.isEmpty()) {
			config.sackCheck.lastReport = null;
			tracker.clearApiWarnings();
			save();
			if (!auto) say(src, who + "§aSack sayıları tutuyor§r: API ile modun okuduğu aynı (" + r.matched() + " item). Kazanç: " + Format.coins(modCoins) + ".");
			return;
		}
		boolean canFix = !config.sackCheck.missing.isEmpty();
		// The same differences as the last check: one line, no new warning.
		if (r.key().equals(config.sackCheck.lastReport)) {
			if (!auto) {
				say(src, who + "Önceki kontrolle aynı, değişen yok: " + told.size() + " itemde fark. Mod: "
					+ Format.coins(modCoins) + " → API'ye göre gerçek: §a~" + Format.coins(modCoins + missingCoins) + "§r.");
				if (canFix) src.sendFeedback(fixHint());
			}
			return;
		}
		config.sackCheck.lastReport = r.key();
		save();
		say(src, who + "§e⚠ Fark var§r (" + r.matched() + " item tutuyor). Gerçek (API) / modun okuduğu:");
		int shown = 0;
		for (SackCheck.Diff d : told) {
			Prices.Item item = prices.byId(d.id());
			double value = item != null ? item.value() : 0;
			if (++shown > 12) continue;
			String name = item != null && item.name() != null ? item.name() : d.id();
			say(src, "⚠ " + name + ": gerçek " + signed(d.api()) + ", mod " + signed(d.read())
				+ " (fark " + signed(d.missing()) + ", " + (d.missing() * value >= 0 ? "+" : "")
				+ Format.coins(d.missing() * value) + ")");
		}
		if (shown > 12) say(src, "... ve " + (shown - 12) + " item daha.");
		say(src, "Mod: " + Format.coins(modCoins) + " → API'ye göre gerçek: §a~" + Format.coins(modCoins + missingCoins)
			+ "§r (fark " + (missingCoins >= 0 ? "+" : "") + Format.coins(missingCoins) + ").");
		if (canFix) src.sendFeedback(fixHint());
		if (!hc.hand.isEmpty()) say(src, "§6⚠ Sack'e elle koyduğun itemlerin sack mesajı gelmedi; Fark'a girmiş olabilirler. /kazanc gecmis'te o aileye tıklayıp Düzelt'ten çıkarabilirsin.");
		say(src, "Fark Hypixel'in gecikmesinden de olabilir: 2-3 dk sonra /kazanc kontrol ile tekrar bak. Sunucu ya da Mineshaft değiştirince son sack mesajı gelmeyebilir; kalıcı fark çoğu zaman budur (ya da mesaj iki kez okunmuştur, /kazanc kayit). Envanterden sack'e koyduğun ya da sack'ten sattığın itemler de API farkına girer.");
		long before = tracker.warningCount;
		// Only the newest difference stays in the warnings.
		tracker.clearApiWarnings();
		tracker.warn(Tracker.API_WARNING + told.size() + " itemde fark: mod " + Format.coins(modCoins)
			+ ", gerçek ~" + Format.coins(modCoins + missingCoins));
		logWarnings(before, now);
	}

	/** Adds the items the last check found missing to the earnings (Düzelt in the menu, or on its own). */
	private void fix(FabricClientCommandSource src, boolean auto) {
		long now = System.currentTimeMillis();
		// After /kazanc bitir the items belong to the ended session, which is in the history.
		boolean session = !config.sackCheck.missingEnded
			&& (tracker.running() || tracker.sessionMs(now) > 0 || config.sackCheck.endedCoins == null);
		if (!session) {
			History.Session rec = config.history.find(config.sackCheck.endedId);
			if (rec == null || rec.check == null) {
				config.sackCheck.takeMissing();
				save();
				if (!auto) say(src, "Eklenecek eksik yok (session kaydedilmemiş ya da silinmiş). Önce /kazanc kontrol yaz.");
				return;
			}
			fixRecord(src, rec, auto);
			return;
		}
		Map<String, Long> missing = config.sackCheck.takeMissing();
		// Hand-put items clicked off in /kazanc gecmis (all with Oto düzelt) are not added.
		if (config.liveCheck != null) missing = config.liveCheck.withoutHand(missing);
		double coins = 0;
		List<String> parts = new ArrayList<>();
		for (SackCheck.Fix f : SackCheck.fixes(missing, prices, id -> prices.byId(id).value())) {
			tracker.addFix(f.item(), f.count(), true);
			coins += f.coins();
			parts.add(fixText(f));
		}
		if (coins > 0) tracker.clearApiWarnings();
		if (config.liveCheck != null) {
			config.liveCheck.fixedCoins += coins;
			if (coins > 0) missing.forEach((id, n) -> config.liveCheck.fixed.merge(id, n, Long::sum));
			config.liveCheck.missing = new java.util.HashMap<>();
		}
		save();
		if (config.debugLog) debug.simple("fix", now);
		if (coins <= 0) {
			if (!auto) say(src, "Eklenecek eksik yok. Önce /kazanc kontrol yaz.");
			return;
		}
		say(src, (auto ? "Sack mesajı gelmeyen itemler API'den eklendi: §a+" : "Eklendi: §a+") + Format.coins(coins) + "§r ("
			+ String.join(", ", parts) + ")." + (auto ? " Kapatmak için: /kazanc gecmis → Oto düzelt" : ""));
	}

	/**
	 * Checks saved by an older version: Fark and Düzelt are netted per family now (they did not agree
	 * before). The ended session's items waiting in the sack check follow its saved check.
	 */
	private void renetChecks() {
		if (config.liveCheck != null) {
			config.liveCheck.renet(prices);
			config.liveCheck.fillFamilies(prices);
		}
		for (History.Session rec : config.history.sessions) {
			if (rec.check != null) rec.check.fillFamilies(prices);
			if (rec.check == null || !rec.check.renet(prices)) continue;
			if (config.sackCheck.endedId != 0 && rec.start == config.sackCheck.endedId && rec.check.missing != null) {
				config.sackCheck.missing = new java.util.HashMap<>(rec.check.missing);
			}
		}
	}

	/** "+803 Enchanted Glacite" for a Düzelt line (a family's net, in its item that went up the most). */
	private static String fixText(SackCheck.Fix f) {
		String name = f.item().name() != null ? f.item().name() : f.item().id();
		return "+" + Format.count(Math.round(f.count())) + " " + name;
	}

	/** Adds what a saved session's check found missing to that session and to Toplam. */
	private double fixRecord(FabricClientCommandSource src, History.Session rec, boolean auto) {
		long now = System.currentTimeMillis();
		History.Check c = rec.check;
		double coins = 0;
		List<String> parts = new ArrayList<>();
		if (c != null && c.missing != null) {
			Map<String, Double> stored = new java.util.HashMap<>();
			for (History.Item i : c.items) if (i.value > 0) stored.put(i.id, i.value);
			for (History.Item h : c.hand) if (h.value > 0) stored.putIfAbsent(h.id, h.value);
			for (SackCheck.Fix f : SackCheck.fixes(c.withoutHand(c.missing), prices,
				id -> stored.getOrDefault(id, prices.byId(id).value()))) {
				double added = tracker.addFixTo(rec, f.item(), f.count(), f.coins() / f.count());
				if (added <= 0) continue;
				coins += added;
				parts.add(fixText(f));
			}
			c.fixedCoins += coins;
			if (coins > 0) {
				if (c.fixed == null) c.fixed = new java.util.HashMap<>();
				c.withoutHand(c.missing).forEach((id, n) -> c.fixed.merge(id, n, Long::sum));
			}
			c.missing = new java.util.HashMap<>();
		}
		if (coins > 0) tracker.clearApiWarnings();
		// The same items wait in the sack check too: added now, so not again.
		if (rec.start == config.sackCheck.endedId) {
			config.sackCheck.takeMissing();
			if (config.sackCheck.endedCoins != null) config.sackCheck.endedCoins += coins;
		}
		save();
		if (config.debugLog) debug.simple("fix", now);
		if (src == null) return coins;
		if (coins <= 0) {
			if (!auto) say(src, "Eklenecek eksik yok.");
			return coins;
		}
		say(src, (auto ? "Sack mesajı gelmeyen itemler API'den eklendi: §a+" : "Eklendi: §a+") + Format.coins(coins) + "§r ("
			+ String.join(", ", parts) + "), " + History.date(rec.start) + " session'ına ve Toplam'a."
			+ (auto ? " Kapatmak için: /kazanc gecmis → Oto düzelt" : ""));
		return coins;
	}

	/** The check is about a session that has ended (not the one running now). */
	private boolean endedState(boolean previous, long now) {
		return previous || (!tracker.running() && tracker.sessionMs(now) == 0 && config.sackCheck.endedCoins != null);
	}

	/**
	 * Ends the session and saves it in the history (one that earned nothing is not saved, and its
	 * time leaves Toplam too). Returns the saved session or null.
	 */
	private History.Session endSession(long now) {
		History.Session rec = tracker.record(now);
		tracker.end(now);
		History.Session saved = null;
		rec.tag = config.history.liveTag;
		rec.tagAt = config.history.liveTagAt;
		config.history.setLiveTag(null, 0);
		liveFiestaTo(rec);
		resetLiveFiesta();
		if (rec.coins > 0) {
			rec.check = config.liveCheck;
			// Untagged: remind in chat and in /kazanc gecmis until a tag is picked (Mito, 2026-12-19).
			rec.tagAsk = rec.tag == null || rec.tag.isEmpty();
			config.history.sessions.add(rec);
			saved = rec;
		} else {
			tracker.totalMs = Math.max(0, tracker.totalMs - rec.ms);
		}
		config.liveCheck = null;
		config.sackCheck.endedId = saved != null ? saved.start : 0;
		return saved;
	}

	/** What the site's Geçmiş tab does goes the same way as the buttons of /kazanc gecmis. */
	private final HistorySync historySync = new HistorySync(new HistorySync.Host() {
		@Override
		public Config config() {
			return config;
		}

		@Override
		public Prices prices() {
			return prices;
		}

		@Override
		public String game() {
			return FabricLoader.getInstance().getGameDir().toAbsolutePath().normalize().getFileName().toString();
		}

		@Override
		public History.Session live(long now) {
			return hasLiveSession(now) ? liveRecord(now) : null;
		}

		@Override
		public boolean running() {
			return tracker.running();
		}

		@Override
		public boolean canCheck(History.Session rec) {
			return MiningProfitClient.this.canCheck(rec);
		}

		@Override
		public void delete(History.Session rec) {
			menuDelete(rec);
		}

		@Override
		public boolean fix(History.Session rec) {
			if (rec == null && menuSource() == null) return false;
			menuFix(rec);
			return true;
		}

		@Override
		public void check() {
			menuCheck();
		}

		@Override
		public void save() {
			MiningProfitClient.this.save();
		}
	}, FabricLoader.getInstance().getGameDir().toAbsolutePath().normalize().toString());

	// ---------- the history menu (/kazanc gecmis) ----------
	/** A screen to open on the next tick (a chat command runs while the chat is still open). */
	private java.util.function.Supplier<net.minecraft.client.gui.screens.Screen> pendingScreen;

	public History history() {
		return config.history;
	}

	/** A session is running or stopped with something counted (shown on top of the list). */
	public boolean hasLiveSession(long now) {
		return tracker.running() || tracker.sessionMs(now) > 0 || tracker.sessionCoins > 0;
	}

	/** The session running now, as a history entry (not saved). */
	public History.Session liveRecord(long now) {
		History.Session r = tracker.record(now);
		r.check = config.liveCheck;
		r.tag = config.history.liveTag;
		liveFiestaTo(r);
		return r;
	}

	private FabricClientCommandSource menuSource() {
		return lastSrc != null ? lastSrc : joinSource();
	}

	/** Düzelt in the menu: null = the session running now. */
	public void menuFix(History.Session rec) {
		FabricClientCommandSource src = menuSource();
		if (rec == null) {
			if (src != null) fix(src, false);
			return;
		}
		fixRecord(src, rec, false);
	}

	/** Düzelt for the ticked sessions: all saved ones with one chat line, the running one ({@code live}) like its own Düzelt. */
	public void menuFixAll(List<History.Session> recs, boolean live) {
		double coins = 0;
		int n = 0;
		for (History.Session rec : recs) {
			if (rec.check == null || rec.check.missingCoins() <= 0 || !config.history.sessions.contains(rec)) continue;
			double added = fixRecord(null, rec, false);
			coins += added;
			if (added > 0) n++;
		}
		FabricClientCommandSource src = menuSource();
		if (n > 0 && src != null) say(src, "Eklendi: §a+" + Format.coins(coins) + "§r, " + n + " session'a ve Toplam'a.");
		if (live && config.liveCheck != null && config.liveCheck.missingCoins() > 0) menuFix(null);
	}

	/** Marks the ticked sessions as Fiesta or not (null = as detected). */
	public void menuSetFiestaAll(List<History.Session> recs, boolean live, Boolean hand) {
		long now = System.currentTimeMillis();
		if (live) config.history.setLiveFiesta(hand, now);
		for (History.Session rec : recs) rec.setFiesta(hand, now);
		save();
	}

	/** Same tag on the ticked sessions; null tag = none. */
	public void menuSetTagAll(List<History.Session> recs, boolean live, String tag) {
		long now = System.currentTimeMillis();
		if (live) config.history.setLiveTag(tag, now);
		for (History.Session rec : recs) rec.setTag(tag, now);
		save();
	}

	/** Kontrol et works for the session running now, or the last ended one until a new one starts. */
	public boolean canCheck(History.Session rec) {
		if (!hasKey() || !config.sackCheck.hasBase()) return false;
		long now = System.currentTimeMillis();
		if (rec == null) return hasLiveSession(now) && !endedState(config.sackCheck.previousPending, now);
		return rec.start == config.sackCheck.endedId && endedState(config.sackCheck.previousPending, now);
	}

	/** Oto düzelt in the menu: missing items are added on their own and the API is checked ~3 min after a server change. */
	/** A [Sacks] message while the setting hides them from chat (/kazanc sackmesaj). */
	private boolean hiddenSackMessage(Component message) {
		return config.hideSackMessages && Tracker.strip(message.getString()).trim().startsWith("[Sacks]");
	}

	/** Flips whether [Sacks] messages are shown in chat (/kazanc sackmesaj). They are read either way. */
	private String toggleSackMessages() {
		config.hideSackMessages = !config.hideSackMessages;
		save();
		return config.hideSackMessages
			? "[Sacks] mesajları gizli (mod yine okuyor)."
			: "[Sacks] mesajları görünür.";
	}

	/** Flips counting the loot of a paid corpse type (/kazanc corpse <tür> and its button in the menus). */
	private String togglePaidCorpse(String type) {
		config.togglePaidCorpse(type);
		config.changed(type, System.currentTimeMillis());
		save();
		return paidCorpsesText();
	}

	private String corpseCommand(String sub) {
		return switch (sub) {
			case "tungsten", "umber", "vanguard" -> togglePaidCorpse(sub.toUpperCase(java.util.Locale.ROOT));
			case "hepsi" -> setPaidCorpses(java.util.Set.copyOf(Breakdown.PAID));
			case "yok" -> setPaidCorpses(java.util.Set.of());
			default -> "Bilinmeyen: " + sub + ". Kullanım: /kazanc corpse tungsten, umber, vanguard, hepsi ya da yok.";
		};
	}

	/** Counts the loot of all paid corpses, or of none (/kazanc corpse hepsi|yok). */
	private String setPaidCorpses(java.util.Set<String> types) {
		config.paidCorpses = new java.util.HashSet<>(types);
		for (String type : Breakdown.PAID) config.changed(type, System.currentTimeMillis());
		save();
		return paidCorpsesText();
	}

	private String paidCorpsesText() {
		StringBuilder on = new StringBuilder("Lapis");
		for (String type : Breakdown.PAID) {
			if (config.paidCorpses().contains(type)) on.append(", ").append(Breakdown.title(type));
		}
		return "Loot'u sayılan corpse'lar: " + on + ".";
	}

	/** Flips taking the keys off (/kazanc anahtar and its button in the menus). Without paid corpse loot there is nothing to take off. */
	private String toggleKeyCost() {
		if (config.paidCorpses().isEmpty()) return "Paralı corpse loot'u sayılmadığı için anahtar da düşülmüyor. Önce /kazanc corpse vanguard (ya da tungsten, umber, hepsi) ile loot'u aç.";
		config.setKeyCost(!config.keyCost, System.currentTimeMillis());
		save();
		return "Anahtar fiyatı kazançtan " + (config.keyCost ? "düşülüyor." : "düşülmüyor.");
	}

	public void menuTogglePaidCorpse(String type) {
		togglePaidCorpse(type);
	}

	/** Flips taking the food and potions off (/kazanc yemek and its button in the menus). */
	private String toggleFoodCost() {
		config.setFoodCost(!config.foodCost, System.currentTimeMillis());
		save();
		return "Yemek ve pot maliyeti kazançtan " + (config.foodCost ? "düşülüyor." : "düşülmüyor.");
	}

	public void menuToggleFoodCost() {
		toggleFoodCost();
	}

	public void menuToggleKeyCost() {
		toggleKeyCost();
	}

	private static String noLiveTagText() {
		return "Süren session yok. Yeni session'a /kazanc baslat'tan sonra etiket koyabilirsin; kayıtlı sessionlara /kazanc gecmis → Etiket.";
	}

	/** /kazanc etiket <ad>: tags the running session (a new name is added to the list); "yok" takes it off. */
	private String setLiveTag(String name) {
		History h = config.history;
		String n = History.cleanTag(name);
		if (n == null || n.equalsIgnoreCase("yok")) {
			h.setLiveTag(null, System.currentTimeMillis());
			save();
			return "Şu anki session'ın etiketi kaldırıldı.";
		}
		boolean isNew = h.findTag(n) == null;
		String tag = h.addTag(n);
		h.setLiveTag(tag, System.currentTimeMillis());
		save();
		return "Şu anki session'ın yöntemi: §d" + tag + "§r" + (isNew ? " (yeni etiket eklendi)" : "") + ". Session bitince bu etiketle kaydedilir.";
	}

	/** Tag of a session in the menu: null rec = the running one; null tag = none. */
	public void menuSetTag(History.Session rec, String tag) {
		long now = System.currentTimeMillis();
		if (rec == null) config.history.setLiveTag(tag, now);
		else rec.setTag(tag, now);
		save();
	}

	/** Saves after the tag list changed (added, renamed, deleted) or the filter. */
	public void menuTagsChanged() {
		save();
	}

	// ---------- Mining Fiesta (Mito, 2026-12-06) ----------

	/** The running session's Fiesta time and marks, onto a history entry. */
	private void liveFiestaTo(History.Session r) {
		History h = config.history;
		r.fiestaMs = Math.max(0, h.liveFiestaMs);
		r.fiestaBy = h.liveFiestaBy;
		r.fiestaHand = h.liveFiestaHand;
		r.fiestaAt = h.liveFiestaAt;
	}

	private void resetLiveFiesta() {
		History h = config.history;
		h.liveFiestaMs = 0;
		h.liveFiestaBy = null;
		h.setLiveFiesta(null, 0);
		fiestaSample = -1;
		fiestaDropsSeen = 0;
	}

	/**
	 * Once a second: reads the tab list's Event widget, the election now and then, and new Fiesta
	 * drops; the session time counted since the last tick goes to the Fiesta time while it is on.
	 */
	private void fiestaTick(Minecraft client) {
		if (client.player == null) return;
		long now = System.currentTimeMillis();
		if (inSkyBlock) {
			fiesta.tab = Fiesta.fromTab(tabLines(client));
			if (!electionLoading && now - fiesta.electionAt >= Fiesta.ELECTION_MS) loadElection(now);
		}
		double drops = tracker.sessionBreakdown.total(Breakdown.FIESTA);
		if (drops > fiestaDropsSeen + 0.5) fiesta.dropAt = now;
		fiestaDropsSeen = drops;
		long ms = tracker.sessionMs(now);
		if (fiestaSample < 0 || ms < fiestaSample) fiestaSample = ms;
		long d = ms - fiestaSample;
		fiestaSample = ms;
		String why = fiesta.why(now);
		if (d > 0 && why != null) {
			config.history.liveFiestaMs += d;
			config.history.liveFiestaBy = why;
		}
	}

	/** Reads who is mayor (no API key needed) on a background thread. */
	private void loadElection(long now) {
		electionLoading = true;
		fiesta.electionAt = now;
		Thread t = new Thread(() -> {
			try {
				HttpRequest req = HttpRequest.newBuilder(URI.create(Fiesta.URL)).timeout(Duration.ofSeconds(30)).GET().build();
				HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
				if (res.statusCode() != 200) throw new IllegalStateException("HTTP " + res.statusCode());
				String who = Fiesta.fromElection(res.body());
				Minecraft.getInstance().execute(() -> fiesta.election = who);
				if (config.debugLog) debug.simple("election fiesta=" + who, System.currentTimeMillis());
			} catch (Exception e) {
				LOG.warn("Could not read the election: {}", e.toString());
				// Try again in 2 minutes; keep what we knew.
				fiesta.electionAt = System.currentTimeMillis() - Fiesta.ELECTION_MS + 120_000;
			} finally {
				electionLoading = false;
			}
		}, "miningprofit-election");
		t.setDaemon(true);
		t.start();
	}

	/** /kazanc fiesta: is it on now, why, and how much of this session was during one. */
	public String fiestaStatus(long now) {
		String why = fiesta.why(now);
		StringBuilder b = new StringBuilder("Mining Fiesta şu an: ");
		b.append(why != null ? "§6açık§r (" + why + ")" : "§7kapalı§r");
		if (!inSkyBlock) b.append(" §7(SkyBlock'ta değilsin, tab listesi okunmuyor)§r");
		if (hasLiveSession(now)) {
			History.Session r = liveRecord(now);
			b.append(". Bu session: ").append(Format.time(Math.max(0, r.fiestaMs))).append(" / ").append(Format.time(r.ms)).append(" Fiesta'da");
			if (r.fiestaHand != null) b.append(" (elle: ").append(r.fiestaHand ? "Evet" : "Hayır").append(")");
		}
		return b.append(". Geçmişte: /kazanc gecmis → Fiesta filtresi.").toString();
	}

	/** Fiesta filter button in /kazanc gecmis. */
	public void menuNextFiestaFilter() {
		config.history.nextFiestaFilter();
		save();
	}

	/** A click on the Fiesta line: as detected → Evet → Hayır (null rec = the running session). */
	public void menuToggleFiesta(History.Session rec) {
		long now = System.currentTimeMillis();
		if (rec == null) config.history.setLiveFiesta(History.nextHand(config.history.liveFiestaHand), now);
		else rec.setFiesta(History.nextHand(rec.fiestaHand), now);
		save();
	}

	/** A click on a family in /kazanc gecmis: its hand-put items off Düzelt, or counted again. */
	public void menuToggleHand(History.Check c, String fam) {
		c.toggleHand(fam);
		for (History.Session s : config.history.sessions) if (s.check == c) s.handAt = System.currentTimeMillis();
		save();
	}

	public void menuToggleAutoFix() {
		config.setAutoFix(!config.autoFix, System.currentTimeMillis());
		save();
	}

	public void menuCheck() {
		FabricClientCommandSource src = menuSource();
		if (src != null) check(src, false);
	}

	public void menuDelete(History.Session rec) {
		// Already deleted (from the site while the question was open): Toplam must not go down twice.
		if (!config.history.sessions.remove(rec)) return;
		tracker.remove(rec);
		if (rec.start == config.sackCheck.endedId) forgetEndedMissing();
		save();
	}

	public void menuDeleteAll() {
		tracker.resetTotal(System.currentTimeMillis());
		config.history.sessions.clear();
		forgetEndedMissing();
		save();
	}

	/** The deleted session's missing items must not be added by Düzelt later. */
	private void forgetEndedMissing() {
		if (config.sackCheck.endedId == 0) return;
		config.sackCheck.missing = new java.util.HashMap<>();
		config.sackCheck.endedId = 0;
		config.sackCheck.lastReport = null;
	}

	/** After a server change the last sack message may never come: the API is checked this much later. */
	private static final long AUTO_CHECK_MS = 180_000;
	/** When the mod checks the API on its own next (-1 = not planned). */
	private long autoCheckAt = -1;
	private int autoTries;
	/** Where the mod's own checks write to: the chat of the last /kazanc command. */
	private FabricClientCommandSource lastSrc;
	private LocalPlayer lastPlayer;
	/** The check of the session the previous game ended: next try (-1 = none) and tries so far. */
	private long prevCheckAt = -1;
	private int prevTries;
	private static final int PREV_TRIES = 3;
	private boolean joined;

	/**
	 * Closing the game (or, after a crash, starting it again) ends a session like /kazanc bitir:
	 * its earnings stay in Toplam, the sack check data stays saved, and the next join tells about
	 * it and checks it against the API. A new session starts only with /kazanc baslat.
	 */
	private void endOnExit(long now, boolean crashed) {
		long ms = tracker.sessionMs(now);
		if (ms <= 0 && tracker.sessionCoins <= 0) return;
		double coins = Tracker.net(tracker.sessionCoins, tracker.sessionBreakdown, config.corpses());
		endSession(now);
		config.sackCheck.endedCoins = coins;
		config.sackCheck.previousPending = config.sackCheck.hasBase() && hasKey();
		Config.Previous p = new Config.Previous();
		p.coins = coins;
		p.ms = ms;
		p.endedAt = now;
		p.crashed = crashed;
		config.previous = p;
		if (config.debugLog) debug.simple(crashed ? "end-crash" : "end-exit", now);
		save();
	}

	/** First time in SkyBlock this game: tell about the ended session and check it against the API (false = try again). */
	private boolean onFirstJoin() {
		Config.Previous p = config.previous;
		if (p == null) return true;
		FabricClientCommandSource src = joinSource();
		if (src == null) return false;
		config.previous = null;
		lastSrc = src;
		long now = System.currentTimeMillis();
		say(src, (p.crashed ? "Oyun düzgün kapanmamış; yarım kalan session bitirildi: " : "Oyun kapanırken session bitti: ")
			+ Format.coins(p.coins) + " (" + Format.time(p.ms) + ", " + Format.coins(Tracker.perHour(p.coins, p.ms))
			+ "/sa). Toplam'a eklenmişti. Yeni session için /kazanc baslat.");
		History.Session ask = config.history.newestNeedsTag();
		if (ask != null && ask.end == p.endedAt) src.sendFeedback(tagReminder());
		save();
		// Counting starts only with /kazanc baslat (Mito); the ended session is checked now.
		if (hasKey() && config.sackCheck.previousPending) {
			prevTries = 0;
			check(src, false);
		}
		return true;
	}

	/** Where chat lines outside a command go (Fabric's client command source of the connection). */
	private static FabricClientCommandSource joinSource() {
		var connection = Minecraft.getInstance().getConnection();
		return connection == null ? null : (FabricClientCommandSource) (Object) connection.getSuggestionsProvider();
	}

	/** Every tick: a new player object means a new server (Hypixel makes one at each server change). */
	private void autoCheckTick(Minecraft client) {
		long now = System.currentTimeMillis();
		LocalPlayer player = client.player;
		if (player != null && player != lastPlayer) {
			if (lastPlayer != null && config.autoFix && hasKey() && config.sackCheck.hasBase() && !config.sackCheck.previousPending
				&& (tracker.running() || config.sackCheck.endedCoins != null)) {
				autoCheckAt = now + AUTO_CHECK_MS;
				autoTries = 0;
			}
			lastPlayer = player;
		}
		if (autoCheckAt >= 0 && now >= autoCheckAt) {
			autoCheckAt = -1;
			if (lastSrc != null && player != null && config.autoFix && hasKey() && config.sackCheck.hasBase()
				&& !config.sackCheck.previousPending) check(lastSrc, true);
		}
		if (prevCheckAt >= 0 && now >= prevCheckAt && player != null) {
			prevCheckAt = -1;
			FabricClientCommandSource src = joinSource();
			if (src != null && hasKey() && config.sackCheck.previousPending) check(src, false);
		}
	}

	private static String signed(long n) {
		return (n > 0 ? "+" : "") + String.format(java.util.Locale.ROOT, "%,d", n).replace(',', '.');
	}

	/** Gets the selected profile's sack counts off the game thread; answers on the game thread. */
	private void fetchSacks(FabricClientCommandSource src, java.util.function.Consumer<Map<String, Long>> then) {
		fetchSacks(src, false, then);
	}

	/** {@code quiet}: errors go only to the log (the mod's own checks). */
	private void fetchSacks(FabricClientCommandSource src, boolean quiet, java.util.function.Consumer<Map<String, Long>> then) {
		fetchSacks(then, (err) -> {
			if (quiet) LOG.warn("Auto sack check: {}", err);
			else say(src, "§c" + err);
		});
	}

	/** {@code fail} gets the error's text; both run on the game thread. */
	private void fetchSacks(java.util.function.Consumer<Map<String, Long>> then, java.util.function.Consumer<String> fail) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (player == null) {
			fail.accept("Oyunda değilsin, API'ye bakılamadı.");
			return;
		}
		String uuid = player.getUUID().toString().replace("-", "");
		String key = config.apiKey.trim();
		Thread t = new Thread(() -> {
			Map<String, Long> counts;
			String error;
			try {
				HttpRequest req = HttpRequest.newBuilder(URI.create(SackCheck.URL + uuid))
					.header("API-Key", key).timeout(Duration.ofSeconds(30)).GET().build();
				HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
				noteKey(key, KeyCheck.result(res.statusCode(), res.body()));
				readProfile(res.body(), uuid);
				counts = SackCheck.parseCounts(res.body(), uuid);
				error = null;
			} catch (IllegalStateException e) {
				counts = null;
				error = e.getMessage();
			} catch (Exception e) {
				LOG.warn("Hypixel API failed: {}", e.toString());
				counts = null;
				error = "Hypixel API'ye ulaşılamadı (" + e.getClass().getSimpleName() + ").";
			}
			Map<String, Long> got = counts;
			String err = error;
			mc.execute(() -> {
				if (got != null) then.accept(got);
				else fail.accept(err);
			});
		}, "miningprofit-hypixel");
		t.setDaemon(true);
		t.start();
	}

	private void refreshPricesAsync() {
		refreshPricesAsync(null);
	}

	/** {@code done} (optional) runs on the game thread with null on success, or the error. */
	private void refreshPricesAsync(java.util.function.Consumer<String> done) {
		Thread t = new Thread(() -> {
			String err = refreshPrices();
			if (done != null) Minecraft.getInstance().execute(() -> done.accept(err));
		}, "miningprofit-prices-now");
		t.setDaemon(true);
		t.start();
	}

	/**
	 * @return null on success, otherwise a short error for the chat. The time in the URL skips
	 * GitHub's ~5 min raw file cache (Mito's /kazanc fiyat right after the collector ran got the old file).
	 */
	private String refreshPrices() {
		try {
			HttpRequest req = HttpRequest.newBuilder(URI.create(Prices.URL + "?t=" + System.currentTimeMillis()))
				.header("Cache-Control", "no-cache").timeout(Duration.ofSeconds(30)).GET().build();
			HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
			if (res.statusCode() != 200) throw new IllegalStateException("HTTP " + res.statusCode());
			prices = Prices.parse(res.body());
			pricesJson = res.body();
			pricesFresh = true;
			Minecraft.getInstance().execute(this::revalueCoal);
			if (config.debugLog) debug.prices(pricesJson, System.currentTimeMillis());
			try {
				Config.writeSafely(pricesFile, res.body());
			} catch (Exception e) {
				LOG.warn("Could not save mining values: {}", e.toString());
			}
			LOG.info("Mining values loaded");
			return null;
		} catch (Exception e) {
			LOG.warn("Could not load mining values: {}", e.toString());
			return e instanceof IllegalStateException ? e.getMessage() : e.getClass().getSimpleName();
		}
	}

	// ---------- /kazanc update ----------
	private void setUpUpdater() {
		var loader = FabricLoader.getInstance();
		var mod = loader.getModContainer("miningprofit");
		String version = mod.map((m) -> m.getMetadata().getVersion().getFriendlyString()).orElse("0");
		Path jar = null;
		try {
			if (mod.isPresent() && mod.get().getOrigin().getKind() == net.fabricmc.loader.api.metadata.ModOrigin.Kind.PATH) {
				for (Path p : mod.get().getOrigin().getPaths()) {
					if (Files.isRegularFile(p) && p.getFileName().toString().endsWith(".jar")) jar = p;
				}
			}
		} catch (Exception e) {
			LOG.warn("Could not find the mod jar: {}", e.toString());
		}
		updater = new Updater(loader.getGameDir().resolve("mining-profit-calc-update"), jar, version);
		updater.cleanUp();
		// Also when the game is closed without CLIENT_STOPPING (runs at most once).
		Runtime.getRuntime().addShutdownHook(new Thread(updater::onGameClosing, "miningprofit-update-exit"));
	}

	/** Said on the next SkyBlock join (null = nothing). */
	private String revalueNote;

	/**
	 * Once, when the values first say Coal is no longer valued as Enchanted Coal Block (Mito,
	 * 2026-11-29: Coal is never sold that way; it paid ~1 coin per Coal against ~9-13): the Coal
	 * counted so far, in this session, the saved sessions and Toplam, is valued again with the new
	 * values. Only raises the coins.
	 */
	private void revalueCoal() {
		if (config.coalRevalued && config.coalFix < 1) config.coalFix = 1;
		if (config.coalFix >= 2) return;
		// Values from before the rule (eblock) or from v1.0.48's (charcoal): wait for the new ones.
		String route = prices.route("COAL");
		if (route == null || route.equals("eblock") || route.equals("charcoal")) return;
		double[] add = tracker.revalueAll("ORE_COAL", prices, config.history.sessions);
		config.coalFix = 2;
		save();
		if (Math.abs(add[1]) >= 1) {
			revalueNote = "§6[Kazanç] §rCoal artık Enchanted Coal Block'a göre değil, Enchanted Coal ya da Enchanted Coal'dan craftın en kârlısına göre değerleniyor. "
				+ "Şimdiye kadarki Coal kazancı yeniden hesaplandı: bu session " + signed(add[0]) + ", Toplam " + signed(add[1]) + ".";
			if (inSkyBlock) {
				chat(Component.literal(revalueNote));
				revalueNote = null;
			}
		}
		LOG.info("Coal valued again: session +{}, total +{}", add[0], add[1]);
	}

	private static String signed(double v) {
		return (v >= 0 ? "§a+" : "§c-") + Format.coins(Math.abs(v)) + "§r";
	}

	/** Chat line outside a command (e.g. on joining a server). */
	private static void chat(Component c) {
		// Fabric makes the connection's suggestion provider the client command source (as in its own test mod).
		FabricClientCommandSource src = joinSource();
		if (src != null) src.sendFeedback(c);
	}

	/** Missing items are added from the history menu (Mito: no /kazanc duzelt command any more). */
	private static Component fixHint() {
		return clickable("Eksikleri kazanca eklemek için §b/kazanc gecmis§r → session'ı seç → §bDüzelt§r. (Tıkla)", "/kazanc gecmis");
	}

	private static Component clickable(String text, String command) {
		return Component.literal("§6[Kazanç] §r" + text).setStyle(Style.EMPTY
			.withHoverEvent(new HoverEvent.ShowText(Component.literal("Tıkla: " + command + " sohbete yazılır, Enter'a bas")))
			.withClickEvent(new ClickEvent.SuggestCommand(command)));
	}

	/**
	 * Once a second: is the player in SkyBlock? Entering it (first time in a game, or again from a
	 * lobby or another game; island hops don't count) tests the API key.
	 */
	private void skyBlockTick(Minecraft client) {
		if (client.player == null || client.level == null) return;
		var sidebar = client.level.getScoreboard().getDisplayObjective(net.minecraft.world.scores.DisplaySlot.SIDEBAR);
		if (sidebar == null) return; // not shown yet after a server change: keep what we knew
		boolean now = KeyCheck.isSkyBlockTitle(sidebar.getDisplayName().getString());
		long ms = System.currentTimeMillis();
		if (now && !inSkyBlock && hasKey() && ms - keyToldAt >= KeyCheck.RECHECK_MS) {
			keyToldAt = ms;
			tellKey = true;
			refreshKey();
		}
		inSkyBlock = now;
	}

	/**
	 * Once a second, in the main menu too: a key Hypixel hasn't answered about is tested (first at game
	 * start, so an expired one isn't shown as fine), and in SkyBlock the answer is told: no longer
	 * works (every time), or runs out soon (once a game).
	 */
	private void keyTick() {
		if (!hasKey() || keyChecking) return;
		String key = config.apiKey.trim();
		boolean ok = key.equals(okKey);
		if (!ok && !key.equals(badKey)) {
			if (System.currentTimeMillis() - keyCheckedAt >= KeyCheck.RETRY_MS) checkKey(null);
			return;
		}
		if (siteKeyUnsure != null) {
			boolean same = key.equals(siteKeyUnsure);
			siteKeyUnsure = null;
			if (same && ok) {
				tell("§aSiteden gelen API anahtarı denendi, çalışıyor.");
				keyWorks();
			} else if (same) {
				tellKey = true;
			}
		}
		if (!tellKey || !inSkyBlock || Minecraft.getInstance().player == null) return;
		tellKey = false;
		if (!ok) {
			keyRefused();
			return;
		}
		long h = KeyCheck.hoursLeftToWarn(config.apiKeySetAt, System.currentTimeMillis());
		if (h > 0 && !keySoonShown) {
			keySoonShown = true;
			chat(clickable("§eAPI anahtarı çalışıyor ama ~" + h + " saat içinde bitebilir (Development Key 3 gün sürer). "
				+ "§rYenileyince /kazanc api <yeni anahtar> §b[tıkla]", "/kazanc api "));
		}
	}

	/** Asks Hypixel whether the saved key works; {@code then} (optional) gets the answer on the game thread. */
	private void checkKey(java.util.function.Consumer<KeyCheck.Result> then) {
		keyCheckedAt = System.currentTimeMillis();
		keyChecking = true;
		String uuid = playerId();
		String key = config.apiKey.trim();
		Thread t = new Thread(() -> {
			KeyCheck.Result r = KeyCheck.ask(http, KeyCheck.URL, uuid, key);
			if (r == KeyCheck.Result.UNKNOWN) LOG.warn("API key check: no clear answer from Hypixel");
			Minecraft.getInstance().execute(() -> {
				noteKey(key, r);
				keyChecking = false;
				if (then != null) then.accept(r);
			});
		}, "miningprofit-key-check");
		t.setDaemon(true);
		t.start();
	}

	/** /kazanc api: whether there is a key and whether it works now. */
	private int sayKey(CommandContext<FabricClientCommandSource> c) {
		if (!hasKey()) return say(c, "API anahtarı yok. /kazanc api <anahtar> ile gir (developer.hypixel.net). Sadece bu bilgisayarda saklanır.");
		String name = "API anahtarı (" + mask(config.apiKey.trim()) + ") ";
		FabricClientCommandSource src = c.getSource();
		checkKey((r) -> say(src, name + switch (r) {
			case OK -> "§açalışıyor.§r";
			case INVALID -> "§cçalışmıyor (süresi bitmiş ya da geçersiz).§r";
			case UNKNOWN -> "§ekayıtlı ama Hypixel'e sorulamadı, çalışıp çalışmadığı belli değil.§r";
		} + " Değiştirmek için /kazanc api <anahtar>, silmek için /kazanc api sil."));
		return Command.SINGLE_SUCCESS;
	}

	/** First time in SkyBlock in a game: if a newer jar is on the Releases page, ask (don't download) with [Evet]/[Hayır]. */
	private void checkUpdateOnJoin() {
		Minecraft mc = Minecraft.getInstance();
		Thread t = new Thread(() -> {
			try {
				Path waiting = updater.pending();
				if (waiting != null) {
					String v = Updater.labelOf(waiting);
					mc.execute(() -> chat(Component.literal("§6[Kazanç] §r" + v + " indirildi, oyunu kapatıp açınca yüklenecek.")));
					return;
				}
				Updater.Release r = updater.latest();
				if (!updater.isNewer(r.version())) return;
				// A jar for another Minecraft version would stop the game from starting: only tell, don't offer.
				if (!Updater.fitsGame(r.minecraft(), gameVersion())) {
					mc.execute(() -> chat(Component.literal("§6[Kazanç] §r" + otherGameText(r))));
					return;
				}
				mc.execute(() -> chat(askDownload(r)));
			} catch (Exception e) {
				LOG.warn("Update check failed: {}", e.toString());
			}
		}, "miningprofit-update-check");
		t.setDaemon(true);
		t.start();
	}

	/**
	 * "Yeni sürüm var ... İndirilsin mi? [Evet] [Hayır]". Clicking runs the command right away (RunCommand),
	 * like SkyHanni's clickable chat prompts, which run their own client command on click.
	 */
	private Component askDownload(Updater.Release r) {
		String version = Updater.label(r.version(), r.minecraft());
		return Component.literal("§6[Kazanç] §eYeni sürüm var: " + version + ", sende " + currentLabel() + ". İndirilsin mi? ")
			.append(button("§a§l[Evet]", "/kazanc update evet", version + " indirilir, oyunu kapatıp açınca yüklenir"))
			.append(Component.literal(" "))
			.append(button("§c§l[Hayır]", "/kazanc update hayir", "İndirilmez"));
	}

	/** The running Minecraft version (26.3), or null if Fabric doesn't say. */
	private static String gameVersion() {
		return FabricLoader.getInstance().getModContainer("minecraft")
			.map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse(null);
	}

	/** "v1.0.59+26.3": the running mod and game version. */
	private String currentLabel() {
		return Updater.label(updater.currentVersion(), gameVersion());
	}

	/** The newest release is for another Minecraft version: say so instead of offering it. */
	private String otherGameText(Updater.Release r) {
		return "§eYeni sürüm v" + r.version() + " Minecraft " + r.minecraft() + " için, oyunun "
			+ gameVersion() + ". İndirilmedi (bu oyunda açılmaz). Minecraft " + r.minecraft()
			+ " kurunca yeni jar'ı da koy. §rSende " + currentLabel() + ".";
	}

	/** Chat line after an untagged session is saved (Mito, 2026-12-19): click opens /kazanc gecmis on it. */
	private static Component tagReminder() {
		return Component.literal("§6[Kazanç] §eBu session'a etiket koymadın. ")
			.append(button("§b[Etiket koymak için tıkla]", "/kazanc gecmis", "Geçmiş açılır, bu session seçili gelir; Etiket koy!'a bas"));
	}

	private static Component button(String text, String command, String hover) {
		return Component.literal(text).setStyle(Style.EMPTY
			.withHoverEvent(new HoverEvent.ShowText(Component.literal(hover)))
			.withClickEvent(new ClickEvent.RunCommand(command)));
	}

	/** confirmed = the player clicked [Evet] (or typed /kazanc update evet); otherwise only check and ask. */
	private void update(FabricClientCommandSource src, boolean confirmed) {
		if (!updater.canUpdate()) {
			say(src, "§cMod jar'ı bulunamadı, kendiliğinden güncellenemiyor. Elle indir: " + Updater.RELEASES_PAGE);
			return;
		}
		if (updating) {
			say(src, "Güncelleme zaten indiriliyor, bekle.");
			return;
		}
		updating = true;
		say(src, (confirmed ? "İndirmeye hazırlanıyor... Sende " : "Yeni sürüm aranıyor... Sende ") + currentLabel() + ".");
		Minecraft mc = Minecraft.getInstance();
		Thread t = new Thread(() -> {
			String answer;
			try {
				Updater.Release r = updater.latest();
				Path waiting = updater.pending();
				if (!updater.isNewer(r.version())) {
					answer = "Zaten en yeni sürüm: " + currentLabel() + ".";
				} else if (!Updater.fitsGame(r.minecraft(), gameVersion())) {
					answer = otherGameText(r);
				} else if (waiting != null && Updater.compare(Updater.versionOf(waiting), r.version()) >= 0) {
					answer = Updater.labelOf(waiting) + " zaten indirildi. §eOyunu kapatıp açınca yüklenir.";
				} else if (!confirmed) {
					mc.execute(() -> src.sendFeedback(askDownload(r)));
					answer = null;
				} else {
					mc.execute(() -> say(src, Updater.label(r.version(), r.minecraft()) + " indiriliyor..."));
					updater.download(r);
					answer = "§a" + Updater.label(r.version(), r.minecraft()) + " indirildi. §eOyunu kapatıp aç: §rkapanınca eski jar (v"
						+ updater.currentVersion() + ") silinir, yenisi mods klasörüne konur.";
				}
			} catch (Exception e) {
				LOG.warn("Update failed: {}", e.toString());
				answer = "§cGüncellenemedi: " + e.getMessage() + " §rElle: " + Updater.RELEASES_PAGE;
			} finally {
				updating = false;
			}
			String text = answer;
			if (text != null) mc.execute(() -> say(src, text));
		}, "miningprofit-update");
		t.setDaemon(true);
		t.start();
	}

	public void save() {
		long now = System.currentTimeMillis();
		config.totalCoins = tracker.totalCoins;
		config.totalMs = tracker.totalMs(now);
		config.sessionCoins = tracker.sessionCoins;
		config.sessionMs = tracker.sessionMs(now);
		config.sessionStart = tracker.sessionStart;
		config.sessionBreakdown = tracker.sessionBreakdown;
		config.totalBreakdown = tracker.totalBreakdown;
		if (effectsLoaded) config.effectsLeft = reminder.saved();
		config.save(configFile);
	}
}
