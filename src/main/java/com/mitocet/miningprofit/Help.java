package com.mitocet.miningprofit;

import java.util.List;

/**
 * The text of /kazanc help (and /kazanc yardim): every command, grouped, with a short line
 * shown in chat and a longer explanation shown on hover. Kept as plain data so a test can
 * check that every registered command is listed here.
 */
public final class Help {
	private Help() {}

	/** One command line: what to type, what is shown in chat, what is shown on hover. */
	public record Entry(String command, String usage, String shortText, String details) {}

	public record Group(String title, List<Entry> entries) {}

	public static final String INTRO =
		"Mining yaparken kazandığın parayı sayar ve kutuda gösterir. Sadece sohbet mesajlarını okur, oyunda hiçbir şey yapmaz."
		+ " Komutun üstüne gel: ayrıntı. Tıkla: komut sohbete yazılır.";

	public static final List<Group> GROUPS = List.of(
		new Group("Session", List.of(
			new Entry("baslat", "/kazanc baslat", "Yeni session başlatır",
				"Süren ya da durdurulmuş session varsa önce geçmişe kaydedilir, sonra yeni session sıfırdan başlar. Fiyatlar siteden yenilenir. API anahtarı varsa Hypixel'den başlangıç sack sayıları alınır (/kazanc kontrol için)."),
			new Entry("dur", "/kazanc dur", "Durdurur, özeti yazar",
				"Sayım ve süre durur, session silinmez. /kazanc devam ile kaldığın yerden sürer."),
			new Entry("devam", "/kazanc devam", "Durdurulan session'a devam eder",
				"/kazanc dur ile durdurulan session'ın sayımı ve süresi kaldığı yerden sürer."),
			new Entry("bitir", "/kazanc bitir", "Session'ı bitirir ve sıfırlar",
				"Durdurur, özeti (kazanç, süre, saatlik) sohbete yazar, session'ı geçmişe kaydeder (/kazanc gecmis) ve sıfırlar. Kazancı olmayan session kaydedilmez. Yeni session kendiliğinden başlamaz. API anahtarı varsa sack kontrolü de yapılır. Session açıkken oyunu kapatırsan (ya da oyun çökerse) aynısı kendiliğinden olur: sonraki açışta özet sohbete yazılır, API anahtarı varsa önceki session'ın sack kontrolü kendiliğinden yapılır; yeni session yine /kazanc baslat ile başlar."),
			new Entry("", "/kazanc", "Ayar menüsü: her komutun butonu",
				"Bütün komutlar ve ayarlar butonlarla: üstte Session ve Toplam özeti; Forge planı: Panodan yükle, Yenile, Liste (göster/gizle), Planı sil; Mineshaft: bildirim, Panodan yükle, Ayarları yaz, yemek ve loadout hatırlatma; Başlat, Durdur/Devam, Bitir, Geçmiş, Etiket, Sack kontrolü, Uyarılar, Özet, Fiesta; kutu boyu, sekme, durmuşken kutu, anahtarlı corpse, oto düzelt, boşta durma (−/+ 30 sn); API anahtarı (kutuya yapıştır, Kaydet), fiyat yenileme, güncelleme, güncelleme haberi, hata kaydı, yardım, sack mesajları (görünür/gizli), hepsini sil. Butonlar aynı komutları çalıştırır; ayar değişince sohbete mesaj yazılmaz (yeni değer butonda görünür), sadece sonuçlar ve hatalar yazılır; fareyi butonun üstünde tutunca ne yaptığı yazar. Kısayol tuşu: Ayarlar → Kontroller → Tuş atamaları → Mining Profit Calc → 'Kazanç menüsü' (varsayılan boş)."),
			new Entry("ozet", "/kazanc ozet", "Session ve Toplam özeti",
				"Session ve Toplam kazancı, süresi ve saatliği sohbete yazar (eskiden sadece /kazanc yazınca çıkıyordu)."),
			new Entry("gecmis", "/kazanc gecmis", "Session geçmişi menüsü",
				"Kayıtlı bütün sessionlar (en yeni üstte, süren session en üstte): tarih, süre, kazanç, saatlik, neyden ne kadar kazanıldığı ve API sack kontrolünün sonucu (mod ile gerçek farkı; Ne kazandım başlıklarına ve ailelere ayrılmış, her ailenin net farkı yanında: Glacite + Enchanted Glacite, bir gemin Rough/Flawed/Fine/Flawless'ı…). Düzelt: kontrolün bulduğu eksikleri o session'a ve Toplam'a ekler. Anahtarlı corpse (listenin altında): /kazanc anahtar ile aynı ayar, basınca tutarlar hemen değişir. Oto düzelt (listenin altında, varsayılan kapalı): açıkken kontrolde bulunan eksikler kendiliğinden eklenir ve sunucu değişiminden, /kazanc bitir'den ya da kısa kesilmiş bir sack listesinden ~3 dk sonra kontrol kendiliğinden yapılır. Kontrol et: süren ya da son biten session'ı API ile tekrar karşılaştırır. Etiket: session'a yöntem etiketi koyar; üstteki Yöntem butonu listeyi o yönteme süzer ve o yöntemin toplamını, saatliğini gösterir (/kazanc etiket). Fiesta: tarihin yanında 'Fiesta' yazan sessionlar Mining Fiesta sırasında geçti; üstteki Fiesta butonu Hepsi / Var / Yok diye süzer, detaydaki Fiesta satırına tıklayınca elle değişir (/kazanc fiesta). Sil: session'ı siler, Toplam'dan da çıkar (onay sorar). Kutucuklar: her satırın solundaki kutucuğu işaretle, işaretli sessionların toplam kazancı, süresi, saatliği ve neyden ne kadar kazanıldığı birlikte görünür; Etiket, Fiesta, Düzelt ve Sil hepsine birden uygulanır. 'Hepsini seç' sadece o an listede görünenleri işaretler, Shift basılıyken tıklamak aradakileri de işaretler, 'temizle' hepsini kaldırır. Toplam = kayıtlı sessionlar + süren session."),
			new Entry("etiket", "/kazanc etiket [ad|yok]", "Şu anki session'ın yöntem etiketi",
				"Session'a hangi yöntemle kazdığını yazan bir etiket koyar (ör. BP5 Gemstone → Mineshaft, Dwarven Metals, Coal mining). Adsız yazınca seçim ekranı açılır; ad yazınca o etiket konur (listede yoksa eklenir), 'yok' etiketi kaldırır. Session bitince etiketiyle kaydedilir. Kayıtlı sessionlara /kazanc gecmis'te Etiket butonuyla konur. Geçmişte üstteki 'Yöntem' butonuyla sadece o etiketin sessionları görünür, üstte o yöntemin toplam kazancı, süresi ve saatliği yazar. Etiket ekranında yeni etiket eklenir, adı değiştirilir ya da silinir (silinen etiketin sessionları kalır, sadece etiketsiz olur). Menüde 'Etiket…'."),
			new Entry("fiesta", "/kazanc fiesta", "Mining Fiesta şu an açık mı, bu session'ın ne kadarı Fiesta'da",
				"Her session'da Mining Fiesta sırasında geçen süre kaydedilir (sadece sayılan süre, boşta durma hariç). Fiesta'yı şunlardan biri gösterirse açık sayılır: tab listesindeki Event kısmında 'Mining Fiesta' ve 'Ends In' yazması (SkyHanni'nin okuduğu gibi), Hypixel'in mayor bilgisinde Cole'un Mining Fiesta perk'inin açık olması (API anahtarı gerekmez, 10 dk'da bir bakılır) ya da son 10 dk'da Glossy Gemstone / Refined Mineral düşmesi. /kazanc gecmis'te listede tarihin yanında 'Fiesta' (bir kısmıysa 'Fiesta %40') yazar; üstteki 'Fiesta' butonu Hepsi / Var / Yok diye süzer, süresinin en az yarısı Fiesta'da geçen session Fiesta'lı sayılır ve üstte onların toplamı, saatliği yazar. Detaydaki Fiesta satırına tıklayınca elle Evet / Hayır / otomatik diye değişir. Eski kayıtlarda Fiesta dropı varsa Evet sayılır. Menüde 'Fiesta' butonu bu durumu sohbete yazar."),
			new Entry("sifirla", "/kazanc sifirla", "Bütün sessionları siler (onaylı)",
				"Geçmiş menüsünde onay sorar; evet dersen bütün kayıtlı sessionlar silinir ve Toplam sıfırlanır. Süren session silinmez. Menüdeki 'Hepsini sil' ile aynı."))),
		new Group("Kutu", List.of(
			new Entry("sekme", "/kazanc sekme", "Session / Toplam sekmesi",
				"Kutuda Session (bu session) ile Toplam (tüm zamanlar) arasında geçer. Kutudaki yazıya tıklayarak da değişir."),
			new Entry("buyuk", "/kazanc buyuk", "Büyük kutu: başlıklara ayrılmış",
				"Kazanç Gemstone, Dwarven Metal, Corpse Loot, Mob Drop, Fiesta, Diğer başlıklarına ayrılır. Mob Drop: mob'ların nadir dropları (Glacite Amalgamation, Glacite Jewel, Glacite Chunk, Littlefoot Fluff, Fine gem'ler), sohbetteki RARE DROP! mesajından sayılır. Fossil Essence (Fossil Excavator'dan ve Mineshaft'taki fosil bloklarından) Diğer başlığında sayılır. T ile sohbeti açıp başlığa tıklayınca neyden kaç tane geldiği yazar. Kutudaki [+] de aynısını yapar."),
			new Entry("kucuk", "/kazanc kucuk", "Küçük kutu: kazanç, saatlik, süre",
				"Kutuda sadece kazanç, saatlik ve süre görünür. Kutudaki [-] de aynısını yapar."),
			new Entry("goster", "/kazanc goster", "Durmuşken de kutuyu göster",
				"Session durmuşken de kutu görünür. Çalışırken kutu zaten hep görünür."),
			new Entry("gizle", "/kazanc gizle", "Durmuşken kutuyu gizle",
				"Kutu sadece session çalışırken görünür."))),
		new Group("Sayım ayarları", List.of(
			new Entry("bosta", "/kazanc bosta [sn]", "Boşta süre durması",
				"Bu kadar saniye hiç kazanç gelmezse süre durur, ilk kazançta devam eder; saatlik sadece aktif süreyle hesaplanır. Varsayılan 90, 0 = hiç durmasın. Sayı yazmazsan şu anki ayarı söyler."),
			new Entry("corpse", "/kazanc corpse [tungsten|umber|vanguard|hepsi|yok]", "Hangi paralı corpse'ların loot'u sayılsın",
				"Tür yazınca o corpse'un loot'unu saymayı açar/kapatır; hepsi ya da yok hepsini birden ayarlar; tek başına şu anki ayarı söyler. Varsayılan: hiçbiri, sadece kazdıkların ve Lapis corpse loot'u. Kapalı türün loot'u da anahtarı da kazanca girmez; açık olanların anahtarının düşülmesi ayrı ayar (/kazanc anahtar). Geriye dönük: eski sessionlar ve Toplam da değişir. v1.0.60 ve öncesinde corpse türü kaydedilmediği için o loot sadece üç tür de açıkken sayılır. /kazanc menüsünde ve /kazanc gecmis'te her tür için buton var. Kutuda ve geçmişte Corpse Loot, corpse türüne göre (Lapis, Tungsten, Umber, Vanguard) kaç corpse açıldığıyla ayrı yazar; kutuda türe tıklayınca loot'u açılır."),
			new Entry("anahtar", "/kazanc anahtar", "Paralı corpse anahtarını kazançtan düş (aç/kapa)",
				"Sadece loot'u sayılan türler için (/kazanc corpse). Açıkken kullanılan Tungsten/Umber/Skeleton Key'lerin fiyatı kazançtan düşülür (büyük kutuda Corpse Loot altında), kapalıyken düşülmez. Resourceful anahtarı kurtarırsa düşülmez. Geriye dönük. /kazanc menüsünde ve /kazanc gecmis'te \"Anahtarı düş\" butonu."),
			new Entry("sackmesaj", "/kazanc sackmesaj", "[Sacks] mesajlarını sohbette gizle/göster",
				"Açınca Hypixel'in 30 saniyede bir gelen [Sacks] mesajları sohbette görünmez; mod onları yine okur ve sayar, sadece sohbet temiz kalır. Tekrar yazınca geri gelir. Menüde 'Sack mesajları' butonu."),
			new Entry("fiyat", "/kazanc fiyat", "Fiyatları hemen yenile",
				"Değerler siteden yeniden alınır (normalde 15 dakikada bir kendiliğinden yenilenir). Bitince sohbete 'Fiyatlar yenilendi' (item sayısı, verinin yaşı) ya da hata yazılır. Eski fiyat kullanılıyorsa kutuda '⚠ Fiyatlar güncel değil' yazar."))),
		new Group("Forge planı", List.of(
			new Entry("forge", "/kazanc forge [yukle|yenile|sil]", "Forge planı alışveriş listesi (aç/kapa)",
				"Sitede Forge planı sekmesinde planı yap, oyun açıkken 'Moda gönder'e bas: plan hemen gelir. Olmazsa 'Mod için kopyala'ya bas, oyunda /kazanc forge yukle yaz (menüde 'Panodan yükle'). Solda liste çıkar; envanter (E) ya da bir menü (forge, chest, sack…) açıkken o menünün tam soluna yapışır, yer yoksa küçülür, çok dar kalırsa gizlenir. Satırlar: Craftla (tıkla: o itemin tarif ekranı açılır, /viewrecipe; Supercraft oradan), Satın al (tıkla: Bazaar'da o item açılır, /bz, alınacak miktar panoya kopyalanır, yapıştırabilirsin), Sende yeterli. Yeteri kadar olunca yeşil ✔. Forge'a koyulacak satırları forge'a koyduklarını sayar (2/4); forge menüsünü (The Forge) açınca slotlar okunur, hepsi konunca 4/4 ✔ ve 'Hepsi forge'da' yazar. Plan yüklenmeden önce forge'da olanlar sayılmaz. Aynı itemin craftlanacak ve alınacak kısmı ayrı satırda. Sayılanlar: sack'ler, ender chest, backpack'ler, personal vault (yüklerken API'den; açtığın sayfa okunur) ve envanter. /kazanc forge: göster/gizle (kazanç sayımından bağımsız, kutudaki [x] de gizler). yenile: sack/storage sayılarını API'den tekrar alır. sil: listeyi siler. Tıklamak için envanteri (E) ya da herhangi bir menüyü aç, satıra tıkla (T ile sohbet de olur)."))),
		new Group("Gemstone rehberi", List.of(
			new Entry("gemrehber", "/kazanc gemrehber [yer]", "Gemstones Sack'te ne craftlanıp nasıl satılacağı (aç/kapa)",
				"Gemstones Sack'i açınca menünün üstünde bir kutu çıkar (yer yoksa soluna/sağına geçer). Her gem için sitedeki 'Elimdeki gemstone'lar' gibi: Fine'a mı Flawless'a mı craftlanacağı (eşit kazandırıyorsa Flawless), Bazaar'a mı NPC'ye mi satılacağı, kaç tane craftlanıp satılacağı ve kazanç. Fine'a yetmeyen Rough/Flawed 'Kalan' diye yazar, hesaba katılmaz. Sayılar sadece sack'ten okunur (envanterdeki Flawless'lar sayılmaz). Gem satırına tıklayınca /recipe <gem> gider, o gemin bütün tierleri görünür. Kutuyu sürükleyip taşıyabilir, sağ alt köşesinden büyütüp küçültebilirsin; [x] kapatır. /kazanc gemrehber: aç/kapa. yer: varsayılan yerine ve boyutuna döndürür. Menüde 'Gem rehberi' butonları."))),
		new Group("Mineshaft", List.of(
			new Entry("mineshaft", "/kazanc mineshaft [yukle|liste]", "Mineshaft'e girince kazmaya değer mi (aç/kapa)",
				"Glacite Mineshaft'e girince türünü (scoreboard'daki kod, ör. TUNG_1, RUBY_C) ve tab listesindeki 'Frozen Corpses' kısmından Lapis corpse sayısını okur; sohbete 'Kazmaya değer, 2 Lapis corpse' ya da 'Kazmaya değmez, 0 Lapis corpse' yazar, ekranın ortasında da kısa yazı çıkar. Her gemstone için (Ruby, Jade…; Ruby 1, Ruby 2, Ruby Crystal aynı ayarı kullanır; Tungsten, Umber, Titanium, Vanguard, Littlefoot's Den hep değmez) en az kaç Lapis corpse gerektiği sitedeki Mineshaft sekmesinde ayarlanır. Oyun açıkken sitede 'Moda gönder'e basınca yeni değerler hemen gelir (mod sadece bu bilgisayardan, 127.0.0.1:" + MineshaftServer.PORT + " ile alır). Olmazsa 'Mod için kopyala' + /kazanc mineshaft yukle (panodan). Varsayılan hepsi 'değmez'; sitede istediklerine en az kaç Lapis (0–4) gerektiğini yazarsın. /kazanc mineshaft: bildirimi aç/kapa. liste: ayarları sohbete yazar. Tab'da Frozen Corpses görünmüyorsa sayı okunamaz, mod bunu söyler. Menüde 'Mineshaft' butonları. Ayrıca (komut gerekmez): Frozen Corpses RNG Meter ve Frozen Corpse Milestones menülerini açınca mod pity'ni, seçili dropu ve milestone'unu okur, sonra açtığın her corpse'un XP'sini ekler. Corpse'ları türüne göre sayar, yeni milestone'a yetince milestone'u kendisi yükseltir (ilk sayı profilden gelir). Sende olan crystal'lar, Gifts from the Departed, Resourceful ve milestone mod profili çektiğinde (API anahtarı varken /kazanc baslat, bitir, kontrol), Blue Cheese Goblin Omelette drill envanterindeyken okunur; sitedeki 'Vanguard corpse' sekmesi bunları kendiliğinden alır."),
			new Entry("hatirlat", "/kazanc hatirlat [yemek|loadout|kazma <ad>|spawn <ad>]", "Kazarken yemek ve loadout hatırlatması",
				"Ekranın ortasında yazar, yapınca satır kendiliğinden kaybolur. Kazmaya değer mineshaft'e girince: kazma loadout'unu giy, Chilled Pristine Potato (+0.1 Pristine) ve Filet O' Fortune (+20 Mining Fortune) aktif değilse ye, Cold Resistance potu aktif değilse Parrot'u tak (potlar %40'a kadar uzun sürer) ve potu iç. Aktif olanlar yazmaz; mineshaft'in içinde biterse yeniden yazar. Bir satırı kapatmak için sohbeti aç (T), yanındaki [x]'e tıkla: sonraki mineshaft'e ya da o yemek/pot yeniden bitene kadar yazmaz. Mineshaft'ten çıkınca üstünde hâlâ kazma loadout'u varsa: spawn loadout'una dön. Herhangi bir yerde kazarken Filet O' Fortune aktif değilse: ye. Kazarken bir yemek biterse 'bitti!' yazar ve ses çalar (patates ve pot sadece kazmaya değer mineshaft'te). Loadout satırları en fazla 3 dk kalır. Hangilerinin aktif olduğu ve kalan süre /effects menüsünü açınca okunur (bir kez aç, birden çok sayfaysa hepsine bak); sonra süreyi mod sayar (sadece SkyBlock'tayken), yediklerini ve içtiğin potu kendisi görür. /kazanc hatirlat kalan süreleri yazar; yanlışsa /effects'i tekrar aç. Mod menüyü kendisi açmaz. Tab listesinde 'Effects' kısmı varsa o da okunur. Loadout ve pet sohbet mesajlarından (pet tab'daki 'Pet' kısmından da) okunur; mod kendisi yemek yemez, loadout değiştirmez. yemek, loadout: aç/kapa. kazma, spawn: loadout adları (varsayılan shaft mine, shaft spawn); ad yazmazsan üstündeki loadout alınır. Menüde Mineshaft başlığında."))),
		new Group("Kontrol ve sorunlar", List.of(
			new Entry("api", "/kazanc api <anahtar>", "Hypixel API anahtarını kaydet",
				"developer.hypixel.net anahtarı sadece bu bilgisayardaki mod ayarına kaydedilir. /kazanc api sil siler, /kazanc api anahtarın şu an çalışıp çalışmadığını söyler. Sack kontrolü için gerekir. Siteyle eşitleme: sitede Profil ve ayarlar → 'Modla eşleştir'e bas, oyunda sohbette [Ver]'e tıkla (tarayıcı başına bir kez). Sonra site ve oyun açıkken anahtar iki yönde kendiliğinden geçer: birinde yoksa ya da çalışmıyorsa öbüründen gelir, ikisinde de varsa yeni girilen kalır. /kazanc api sil ile silinen anahtar geri gelmez, ancak yenisi girilince. Siteden gelen anahtar önce Hypixel'de denenir, çalışmıyorsa moddakinin yerine geçmez. Mod oyun açılınca ve SkyBlock'a her girince anahtarın hâlâ çalışıp çalışmadığına bakar; bitmişse (eşleşmişse önce siteye bakar, orada da çalışan yoksa) kırmızı, 12 saatten az kaldıysa (oyun başına bir kez) sarı uyarı verir."),
			new Entry("kontrol", "/kazanc kontrol", "Sack sayılarını API ile karşılaştır",
				"Modun okuduğu sack değişimi ve Fossil Essence Hypixel API'deki gerçek sayılarla item item karşılaştırılır. Fark varsa 'gerçek X, mod Y' ve API'ye göre gerçek kazanç yazılır. Hypixel birkaç dakika geç günceller; 2-3 dk sonra tekrar dene. Sack mesajı gelmeden Mineshaft'tan ya da sunucudan çıkarsan son ~30 sn'nin itemleri sack'e girer ama mod göremez; kontrol bunları bulur. Eksik çıkanlar /kazanc gecmis'te session seçilip Düzelt'e basınca eklenir (mesajdaki /kazanc gecmis'e tıklayabilirsin). Tekrar kontrol edince eklenecek miktar yeni sonuca göre değişir; önceden eklenen tekrar eklenmez. Not: envanterden sack'e elle koyduğun itemler de fark olarak görünür."),
			new Entry("uyari", "/kazanc uyari", "Bu session'daki uyarılar",
				"Kutuda '⚠ Emin değilim' yazıyorsa nedenini söyler: okunamayan ya da iki kez gelen sack mesajı, kısa kesilmiş liste ('+N other items'; gizli kısım az önceki corpse loot'uysa uyarı çıkmaz), tanınmayan item gibi."),
			new Entry("kayit", "/kazanc kayit", "Hata kaydı (aç/kapa)",
				"Açıkken okunan sack mesajları, corpse satırları ve sayılan coinler config/mining-profit-calc-debug.log dosyasına yazılır. Oyun her açılışta yeni dosya başlar; bir önceki oyunun kaydı .old dosyasında kalır. Sayım yanlışsa bu dosyayı gönder."),
			new Entry("update", "/kazanc update", "Modu en yeni sürüme güncelle",
				"GitHub Releases'ta yeni sürüm var mı bakar; varsa sohbette 'İndirilsin mi? [Evet] [Hayır]' diye sorar, sormadan indirmez. [Evet]'e basınca indirir. Oyun açıkken eski jar kullanımda olduğu için hemen değişmez: oyunu kapatınca eski jar silinir, yenisi mods klasörüne konur, tekrar açınca yeni sürüm çalışır. Oyunu açıp SkyBlock'a ilk girince de yeni sürüm varsa aynı soruyu sorar; /kazanc update bildirim bu soruyu açar/kapatır."),
			new Entry("help", "/kazanc help", "Bu liste",
				"/kazanc yardim da aynı listeyi gösterir."))));

	/** Things the mod does on its own, so the player knows what is and isn't counted. */
	public static final List<String> NOTES = List.of(
		"Sayılır: sack mesajlarındaki mining itemleri ve gemler, frozen corpse loot'u (Lapis hep, paralı olanlar /kazanc corpse ayarına göre), envantere düşen her mining itemi (sack doluyken, /pickupstash ile…).",
		"Açtığın her corpse, session dursa da, sitedeki Vanguard corpse sekmesinin 'Corpse kârlarım' kısmı için ayrıca kaydedilir.",
		"Oyunu kapatınca session biter ve geçmişe kaydedilir; sonraki açışta SkyBlock'a girince özeti ve sack kontrolü gelir, yeni session /kazanc baslat ile başlar.",
		"Sayılmaz: envanterden ya da Sack menüsünden sack'e koyulanlar, /craft ile yapılanlar, sack'ten alınanlar, Q ile yere atıp 30 sn içinde geri aldıkların.",
		"Değerler sitedeki Mining sekmesinin en kârlı yoluyla hesaplanır. Kutuyu T ile sohbeti açıp sürükleyebilir, köşesinden büyütebilirsin.");
}
