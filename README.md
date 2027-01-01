# Mining Profit Calc

Hypixel SkyBlock için Minecraft **26.3 Fabric** modu. Mining yaparken kazandığın parayı sayar ve ekranda küçük bir kutuda gösterir. Sadece sohbet mesajlarını okur ve bilgi gösterir; oyunda hiçbir şeyi kendisi yapmaz.

## Kurulum

1. [Fabric Loader](https://fabricmc.net/use/) (26.3) ve [Fabric API](https://modrinth.com/mod/fabric-api) kurulu olsun.
2. [Releases](https://github.com/MitoCet/Mining-Profit-Calc/releases) sayfasından en yeni `mining-profit-calc-1.0.X-mc26.3.jar` dosyasını indir (X = release numarası, sondaki oyun sürümü; eski sürümün jar'ını mods klasöründen sil).
3. Dosyayı `.minecraft/mods` klasörüne at.

Sonraki sürümler için elle indirmek gerekmez: oyunda `/kazanc update` yaz. Yeni sürüm varsa sohbette "İndirilsin mi? [Evet] [Hayır]" diye sorar; sormadan indirmez. [Evet]'e basınca mod en yeni jar'ı Releases'tan indirir (boyutu ve sha256'sı kontrol edilir) ve önce `mining-profit-calc-update/` klasöründe bekletir, çünkü Windows çalışan jar'ı silmeye izin vermez. Oyunu kapatınca küçük bir yardımcı işlem oyunun kapanmasını bekler, eski jar'ı siler ve yenisini mods klasörüne koyar; oyunu tekrar açınca yeni sürüm çalışır. Eski jar silinemezse yenisi konmaz (mod iki kez yüklenip oyun açılmamazlık etmesin), bir sonraki kapanışta tekrar denenir; ne olduğu `mining-profit-calc-update/update.log` dosyasında yazar. Oyunu açıp SkyBlock'a ilk girince yeni sürüm varsa aynı soru sorulur ([Evet] deyince indirilir); `/kazanc update bildirim` bu soruyu açar/kapatır.

## Kullanım

| Komut | Ne yapar |
| --- | --- |
| `/kazanc help`, `/kazanc yardim` | Bütün komutları Türkçe açıklamalarıyla listeler; komutun üstüne gelince ayrıntısı çıkar, tıklayınca komut sohbete yazılır |
| `/kazanc baslat` | Yeni session başlatır (süren ya da durmuş session önce geçmişe kaydedilir) |
| `/kazanc dur` | Durdurur ve özeti sohbete yazar |
| `/kazanc bitir` | Session'ı bitirir: durdurur, özeti sohbete yazar, geçmişe kaydeder ve session'ı sıfırlar. Session açıkken oyunu kapatınca (ya da oyun çökünce) aynısı kendiliğinden olur |
| `/kazanc devam` | Durdurulan session'a devam eder |
| `/kazanc` | **Ayar menüsü**: her komut ve ayar bir buton (aşağıya bak) |
| `/kazanc ozet` | Session ve toplam özetini sohbete yazar |
| `/kazanc sekme` | Kutuda Session / Toplam arasında geçiş |
| `/kazanc gecmis` | Session geçmişi menüsü (aşağıya bak) |
| `/kazanc sifirla` | Onay sorup bütün kayıtlı sessionları siler, Toplam sıfırlanır (süren session kalır) |
| `/kazanc goster`, `/kazanc gizle` | Session durmuşken de kutuyu gösterir / gizler (çalışırken kutu hep görünür) |
| `/kazanc buyuk`, `/kazanc kucuk` | Kutuyu büyük (başlıklara ayrılmış kazanç) ya da küçük (kazanç, saatlik, süre) yapar |
| `/kazanc fiyat` | Fiyatları siteden hemen yeniden alır; bitince "Fiyatlar yenilendi" (item sayısı, verinin yaşı) ya da hata yazar |
| `/kazanc kayit` | Kaydı açar / kapatır: mod okuduğu mesajları dosyaya yazar (aşağıya bak) |
| `/kazanc uyari` | Bu session'daki uyarıları sohbete yazar |
| `/kazanc corpse [tungsten\|umber\|vanguard\|hepsi\|yok]` | Hangi paralı corpse'ların loot'u sayılsın (varsayılan hiçbiri: sadece kazdıkların ve Lapis corpse'ları); `/kazanc` ve `/kazanc gecmis` menülerinde her tür için buton var |
| `/kazanc anahtar` | Loot'u sayılan paralı corpse'ların anahtar fiyatını düşmeyi açar / kapatır; menülerde de buton |
| `/kazanc yemek` | Yediğin Chilled Pristine Potato, Filet O' Fortune ve içtiğin Cold Resistance potunun maliyetini kazançtan ve saatlikten düşmeyi açar / kapatır; menülerde ve sitedeki Geçmiş'te de var |
| `/kazanc satis [rehber]` | Sack'tekileri en kârlı satma ekranı: yöntem seç, adımları gör; `rehber` açık sack'in üstündeki kutuyu açar / kapatır (aşağıya bak) |
| `/kazanc api <anahtar>` | Hypixel API anahtarını kaydeder (sadece bu bilgisayarda, `config/mining-profit-calc.json`); `/kazanc api sil` siler. Siteyle kendiliğinden eşitlenebilir (aşağıya bak) |
| `/kazanc kontrol` | Sack sayılarını Hypixel API ile karşılaştırır (aşağıya bak) |
| `/kazanc update` | Yeni sürüm varsa indirilsin mi diye sorar, [Evet]'e basınca indirir; oyunu kapatıp açınca yeni sürüm yüklenir (eski jar kendiliğinden silinir). `/kazanc update bildirim`: SkyBlock'a ilk girişte yeni sürüm haberini açar/kapatır |
| `/kazanc hatirlat [yemek\|loadout\|meter\|kazma <ad>\|spawn <ad>]` | Kazarken yemek ve pot (Chilled Pristine Potato, Filet O' Fortune, Cold Resistance) ve loadout hatırlatması: aç/kapa ve loadout adları (aşağıya bak) |
| `/kazanc bosta [sn]` | Kaç saniye kazanç gelmezse sürenin duracağını gösterir / ayarlar (varsayılan 90, 0 = hiç durmasın) |
| `/kazanc sackmesaj` | [Sacks] mesajlarını sohbette gizler / gösterir (mod gizliyken de okur ve sayar; menüde 'Sack mesajları' butonu) |

Kutu session çalışırken görünür. T ile sohbeti açınca kutuyu fareyle basılı tutup sürükleyebilir, sağ alt köşesinden çekerek büyütüp küçültebilir, üstteki **Session** / **Toplam** yazısına tıklayarak sekme değiştirebilirsin. Sağ üstteki **[+]** / **[-]** kutuyu büyütür ya da küçültür.

Büyük kutuda kazanç başlıklara ayrılır: Gemstone, Dwarven Metal (Mithril, Titanium, Tungsten, Umber), Corpse Loot, Fiesta (Glossy Gemstone, Refined Mineral), Ore (Coal, Iron, Gold, Diamond, Lapis, Redstone, Emerald, Quartz, Obsidian), Diğer (Glacite, Hard Stone, Suspicious Scrap, Fossil Essence). En çok kazandıran üstte, kazancı olmayan başlık görünmez. Başlığa tıklayınca açılır ve neyden kaç tane geldiği yazar (ör. `Ruby: 1.200 Rough, 15 Flawed · 45,0k`). Session sekmesi bu session'ı, Toplam sekmesi tüm zamanları gösterir. Açık başlıklar ve kutu boyu oyun kapanınca da hatırlanır.

### Ayar menüsü (`/kazanc`)

`/kazanc` yazınca (ya da atadığın tuşa basınca) bir menü açılır: üstte Session ve Toplam özeti, altında her komutun ve ayarın butonu. Session: Başlat, Durdur/Devam, Bitir, Geçmiş, Sack kontrolü, Uyarılar, Özeti sohbete yaz. Kutu ve sayım: kutu boyu, sekme, durmuşken kutu, Anahtarı düş, Oto düzelt, Boşta durma (−/+ 30 sn). Paralı corpse loot'u: Tungsten, Umber, Vanguard ayrı ayrı. API ve diğer: API anahtarı kutusu (yapıştır, Kaydet / Sil), Fiyatları yenile, Güncelle, Güncelleme haberi, Hata kaydı, Yardım, Sack mesajları; en altta Hepsini sil ve Kapat. Butonlar aynı `/kazanc` komutlarını çalıştırır; ayar değişince sohbete mesaj yazılmaz (yeni değer butonda görünür), sadece sonuçlar ve hatalar yazılır; fareyi butonun üstünde tutunca ne yaptığı çıkar. Komutlar da aynen çalışır.

Kısayol tuşu: Ayarlar → Kontroller → Tuş atamaları → Mining Profit Calc → **Kazanç menüsü** (varsayılan atanmamış).

### Yemek ve loadout hatırlatması (`/kazanc hatirlat`)

- Kazmaya değer mineshaft'e girince ekranda: kazma loadout'unu giy, Chilled Pristine Potato ve Filet O' Fortune aktif değilse ye, Cold Resistance potu aktif değilse Parrot'u tak ve potu iç (Parrot potları %40'a kadar uzatır). Aktif olanlar yazmaz, içeride biterse yeniden yazar. Yapınca satır kendiliğinden kaybolur.
- Bir satırı kapatmak için sohbeti aç (T) ve yanındaki **[x]**'e tıkla: sonraki mineshaft'e ya da o yemek/pot yeniden bitene kadar yazmaz.
- Mineshaft'ten çıkınca üstünde hâlâ kazma loadout'u varsa: spawn loadout'una dön. Loadout satırları en fazla 3 dk kalır.
- Herhangi bir yerde kazarken Filet O' Fortune aktif değilse: ye. Kazarken bir yemek biterse "bitti!" yazar ve ses çalar.
- Neyin aktif olduğu ve kalan süre **/effects** menüsünü açınca okunur (SkyHanni gibi). Bir kez açman yeter (birden çok sayfaysa hepsine bak); hiç bilinmiyorsa mod bir kez sohbete yazar, menüyü kendisi açmaz. Sonra süreyi mod sayar; oyun kapalıyken ya da SkyBlock dışındayken süre durur, dönünce kaldığı yerden devam eder. Mod yediğini ve içtiğin potu kendisi görür. `/kazanc hatirlat` kalan süreleri yazar; yanlışsa /effects'i tekrar aç. Tab listesinde Effects kısmı varsa o da okunur. Loadout sohbetteki "You equipped …!" mesajından okunur. Biçimler Surveyor'dan (LGPL-3.0) ve SkyHanni'den (LGPL-2.1), yemek bilgileri [wiki](https://hypixelskyblock.minecraft.wiki/)'den. Mod sadece hatırlatır, yemek yemez, loadout değiştirmez. Oyunda denenmedi.

- **RNG Meter** (`/kazanc hatirlat meter`): mineshaft'te açılmamış Vanguard corpse varken meter dolu ama drop seçili değilse ekranda yazar, bir kez ses çalar. Doluluk en son seçtiğin drop'a göre; o hiç görülmediyse XP başına en değerli drop'a göre. Fikir Surveyor'dan (LGPL-3.0). Oyunda denenmedi.

### Yemek ve pot maliyeti (`/kazanc yemek`)

Kullanılan her yemek ve pot o session'a bir kez yazılır: Chilled Pristine Potato 250.000 ve Filet O' Fortune 100.000 (Brynmor'un fiyatı, [wiki](https://hypixelskyblock.minecraft.wiki/)), Cold Resistance potu Bazaar'daki malzemesinin üçte biri. Ayar açıkken kazançtan ve saatlikten düşülür, geçmişte anahtar gibi kırmızı satırda yazar; kapalıyken görünmez ama yine kaydedilir. Session'dan önce kullanılan, session başlayınca hâlâ aktifse ona yazılır. Yöntem Surveyor'un (LGPL-3.0). Oyunda denenmedi.

### Sack satış ekranı (`/kazanc satis`)

Geçmiş menüsü gibi bir ekran: solda sack'lerindeki ve envanterindeki malzemeler (en çok kazandıran üstte), sağda seçilenin sitedeki yöntemleri, her birinin ne kazandırdığı ve adımlar (satın al, craftla, forge, Bazaar'a / NPC'ye sat). Yönteme tıklayınca o malzeme hep onunla hesaplanır; seçilmeyenler en kârlı yoldan gider. Seçim modun saydığı kazancı değiştirmez. **Fiyatları yenile** siteden, **Sack'leri yenile** Hypixel API'sinden yeni veri alır. Yollar sitenin Mining kartlarıyla aynı (`mod-values.json`, `sell`).

Toplam, sitedeki **Seçtiklerimin toplamı** ile aynı şeyleri sayar: elindeki hazır itemler (Refined, Plate, Key, Amalgamation; olduğu gibi satılır), corpse / fosil / Crystal Hollows / Dwarven Mines dropları, diğer adaların blokları ve forge'dakiler. Hazır itemler ve droplar ender chest, storage ve personal vault'tan da sayılır. Site açıkken Bazaar vergisi ve 'Toplama kat' kutuları siteden gelir (`/meter` isteğiyle birlikte). Bu sadece bu ekran içindir: session kazancı bunları saymaz.

Adıma tıklayınca tek komut çalışır (`/viewrecipe`, `/recipe` ya da `/bz`); mod kendisi bir şey craftlamaz, satmaz.

**Sack rehberi**: içinde mining malzemesi olan bir sack açılınca menünün üstünde, Gemstone rehberi gibi, o malzemelerle ne yapılacağı seçilen yönteme göre yazar (aç/kapa: `/kazanc satis rehber`). Sayılar açık sack'ten okunur (biçim SkyHanni'den, LGPL-2.1). Fikir Surveyor'dan (LGPL-3.0). Oyunda denenmedi.

### Session geçmişi (`/kazanc gecmis`)

Biten her session (`/kazanc bitir` ya da oyunu kapatınca) kaydedilir; kazancı olmayan session kaydedilmez. **Toplam = kayıtlı sessionlar + süren session.** Menüde solda sessionlar (en yeni üstte, süren session en üstte; tarih, süre, kazanç, saatlik, sack kontrolü durumu), sağda seçilenin ayrıntısı: neyden ne kadar kazanıldığı ve API sack kontrolü (mod ne saydı, API'ye göre gerçek, fark: Ne kazandım başlıklarına (Gemstone, Dwarven Metal, Diğer, Ore…) ve ailelere ayrılmış, her başlığın toplamı ve her ailenin net farkı yanında, itemleri altında). Her session'ın son kontrol sonucu onunla birlikte saklanır.

- **Düzelt**: kontrolün bulduğu eksikleri o session'a ve Toplam'a ekler (eski sessionlarda da çalışır). Fark ve Düzelt aile bazında net hesaplanır (Glacite + Enchanted Glacite, Rough/Flawed/Fine aynı gem): kaybolan bir Supercraft mesajı "Glacite fazla, Enchanted Glacite eksik" gösterir, ikisi birbirinden düşülür. Değeri düşen aile eklenmez, kazançtan da düşülmez; menüde o aile "mod fazla · çıkarılmaz" yazar (sack API envantere düşenleri görmez, eksi fark çoğu zaman modun yanlış saydığı anlamına gelmez). Yukarıdaki Fark ile Düzelt tutarı hep aynıdır.
- Corpse loot'u envanterde kalırsa (sack doluysa ya da sack'in almadığı Flawless gem gibi) sack kontrolünde fark sayılmaz.
- **Kontrol et**: süren session'ı ya da (yeni session başlamadan) son biten session'ı API ile tekrar karşılaştırır; Hypixel eski sack sayılarını vermediği için daha eskiler tekrar kontrol edilemez, kayıtlı sonuçları görünür.
- **Tungsten / Umber / Vanguard** ve **Anahtarı düş** (listenin altında): `/kazanc corpse` ve `/kazanc anahtar` ile aynı ayarlar (yeşil = loot'u sayılıyor); basınca menüdeki tutarlar, kutu ve Toplam hemen değişir (geriye dönük).
- **Sil**: onay sorar, session'ı siler ve Toplam'dan çıkarır. **Hepsini sil** = `/kazanc sifirla`.

- **Kutucuklar**: her session'ın solundaki kutucuk işaretlenince sağda ve üstte sadece işaretlilerin toplamı görünür (kazanç, süre, saatlik, neyden ne kadar). Alttaki Etiket, Fiesta, Düzelt ve Sil butonları işaretlilerin hepsine uygulanır (Sil onay sorar, süren session silinmez). **Hepsini seç** sadece o an listede görünenleri işaretler (Yöntem ve Fiesta filtreleriyle birlikte çalışır), Shift + tıkla iki kutucuğun arasındakileri de işaretler, **temizle** hepsini kaldırır. Filtre değişince listeden çıkanların işareti kalkar. Satıra tıklamak o session'ın ayrıntısını açar; "N seçili" yazısına tıklayınca toplam geri gelir.

Geçmiş sitede de görünür ([Geçmiş sekmesi](https://mitocet.github.io/skyblock-forge-flip/#history)): oyun açıkken site onu moddan kendiliğinden alır (sadece bu bilgisayardan, 127.0.0.1). Etiket, Fiesta işareti, Düzelt, Kontrol et, Sil, etiket listesi ve paralı corpse ayarları siteden de değişir. Oyun kapalıyken sitede yapılan değişiklik bekler ve oyun açılınca uygulanır; aynı şey iki tarafta da değiştiyse sonra yapılan kalır.

### Forge planı (`/kazanc forge`)

Sitede Forge planı sekmesinde boş slotlar için plan yap (öneri gelir, değiştirebilirsin), oyun açıkken "Moda gönder"e bas: plan hemen moda geçer (sadece bu bilgisayardan, 127.0.0.1). Olmazsa "Mod için kopyala"ya bas, oyunda `/kazanc forge yukle` yaz (menüde "Panodan yükle"). Solda liste çıkar; kazanç sayımından bağımsızdır, `/kazanc forge` ile göster/gizle. Envanter (E) ya da bir menü (forge, chest, sack…) açıkken liste o menünün tam soluna yapışır, üstü menünün üstüyle hizalı; yer yoksa küçülür, yarı boyuttan da küçük kalacaksa o menüde gizlenir. Menü açıkken satırlara direkt tıklanır (T ile sohbet de olur). Menünün yeri SkyHanni'nin okuduğu alanlardan (`AbstractContainerScreen.leftPos/topPos`, skyhanni.classtweaker, LGPL-2.1).

- **Craftla**: envanter/menü açıkken tıkla → o itemin tarif ekranı açılır (`/viewrecipe`), Supercraft oradan.
- **Satın al**: tıkla → Bazaar'da item açılır (`/bz <isim>`), kalan miktar panoya kopyalanır.
- **Sende yeterli**: yeteri kadar olunca yeşil ✔. Aynı itemin craftlanacak ve alınacak kısmı ayrı satırdır.
- Sayılan: sack'ler (yüklerken API'den, sonra sack mesajlarıyla), ender chest sayfaları, backpack'ler, personal vault (yüklerken API'den, açtığın sayfa her açılışta okunur) ve envanter. `/kazanc forge yenile` API'den tekrar alır, `/kazanc forge sil` siler.
- Her tıklama tek bir komut gönderir, otomatik hiçbir şey yapılmaz. Bazaar araması + miktarı panoya kopyalama yöntemi SkyHanni'den (BazaarApi.searchForBazaarItem, LGPL-2.1).

## Neyi sayar

- **Sack mesajları** (`[Sacks] +1,234 items`): sitedeki Mining sekmesinde olan malzemeler (Tungsten, Umber, Glacite, Mithril, Titanium, Hard Stone, Refined Mineral, Glossy Gemstone, Suspicious Scrap), gemstone'lar ve ore'lar (Coal, Iron, Gold, Diamond, Lapis, Redstone, Emerald, Quartz, Obsidian; ham, Block, Enchanted, Enchanted Block). Sack'ten bir şey çıkarmak eksi yazmaz.
- **Envantere düşenler geldiği anda sayılır** (sack doluyken, `/pickupstash` vb.; Mito, 2026-11-13). Mod envanteri saniyede ~2 kez okur. Sonra envanterde craftlamak (ör. Coal → Enchanted Coal), ürünün direkt sack'e gitmesi ya da elle sack'e koymak tekrar saymaz; satmak ya da atmak düşürmez. Sayılmayanlar: bir menü açıkken (Bazaar, sack, storage, craft…) ve kapandıktan 1 sn sonrasına kadar gelenler, dünya/sunucu değişiminden sonraki 3 sn, "Moved … from your Sacks to your inventory" (`/gfs`) ile gelenler (kurallar SkyHanni'nin OwnInventoryData'sından, LGPL-2.1). Envantere gelip sonra sack mesajında sack'ten çıktığı görülen itemler kazançtan geri düşülür.
- **Ore değeri:** sadece Enchanted Block satışı (Obsidian'da Enchanted Obsidian), ham adet başına payı; her biçim kaç ham ettiyse o kadar değerlidir.
- **Craftlamak kazancı değiştirmez:** sack'teki itemleri `/craft` (Supercraft) ile craftlamak (ör. Glacite → Enchanted Glacite), envanterde craftlamak ya da oto craft (ürün Hypixel tarafından direkt sack'e gider) kazanç eklemez, kazılanlardan da düşmez. Envanterden az önce çıkan alt biçimler (ör. 160 Coal), sack'e giren üst biçimle (1 Enchanted Coal) eşleşir.
- **Frozen corpse loot'u**: ödül listesindeki fiyatı olan her item, envantere düşenler dahil (paralı corpse'lar `/kazanc corpse` ayarına göre, aşağıya bak). Fiyatı bilinmeyen bir item çıkarsa kutuda ⚠ uyarısı çıkar. Corpse'tan gelip sack'e giren itemler iki kez sayılmaz.
- **Fossil Essence**: Fossil Excavator'dan çıkan miktar, sohbetteki "EXCAVATION COMPLETE" ödül listesinden, Bazaar sell offer fiyatıyla (vergi düşülmüş) sayılır; biçim SkyHanni'nin FossilExcavatorApi'sinden (LGPL-2.1). Fosiller ve listedeki diğer itemler sayılmaz (Mito, 2026-12-25); gem'ler ve Enchanted itemler sack'ten sayılır. Kazıda harcanan Suspicious Scrap düşülmez. Mineshaft'taki fosil blokları (quartz) kırıldıkça tek tek sayılır: ekrandaki "+8 Fossil Essence" yazısı aynı miktar gelince değişmediği için yazılar değil bloklar sayılır, her blok o mineshaft'ta görünen miktarların ortalamasıyla değerlenir. Yani küçük bir sapma olabilir; `/kazanc kontrol` API'deki toplamla karşılaştırır. Yöntem ve blok takibi Surveyor'dan (github.com/forenick/Surveyor, LGPL-3.0; `FossilBlocks.java`, `FossilWatch.java`). Oyunda denenmedi.
- Compact'tan düşen Enchanted itemler ve Pristine'den düşen Flawed gemler kendi değerleriyle sayılır (sack'e de envantere de düşse).
- **Sack menüsünden koyulan/alınanlar sayılmaz:** bir Sack menüsü açıkken ve kapandıktan 10 saniye sonrasına kadar gelen sack değişimleri kazanç değildir.
- **`/craft` ile yapılanlar sayılmaz:** "You Supercrafted ..." mesajından sonraki 30 saniyede gelen ilk sack mesajında o item kazanç sayılmaz.
- **Yere atıp geri almak:** Q ile (ya da envanterden sürükleyip) yere atılan bir mining itemi 30 saniye içinde geri alınırsa yeniden sayılmaz. Fikir Skysoft'tan (github.com/Akinsoft/Skysoft, LGPL-3.0), kod bizim.
- **Boşta süre durur:** 90 saniye (`/kazanc bosta` ile değişir) hiç kazanç gelmezse süre durur, kutuda "⏸ Boşta, süre durdu" yazar; ilk kazançta kendiliğinden devam eder. Saatlik sadece aktif süreye göre hesaplanır.
- **Corpse kaydı (site için):** açılan her corpse (türü, loot'u, anahtarı, o andaki değeri) session'dan ve `/kazanc corpse` ayarından bağımsız olarak `config/mining-profit-calc-corpses.json` dosyasına yazılır; sitedeki Vanguard corpse sekmesi bunu "Corpse kârlarım" altında gösterir. Bu sürümün ilk açılışında bir kez eski kayıtlar okunur: SkyHanni'nin Corpse Tracker toplamları (tür başına, tek tek değil) ve yandaki oyun profillerindeki Skyblocker corpse geçmişi (tek tek). Dosyalar sadece okunur, bir daha okunmaz; böylece yeni corpse'lar iki kez sayılmaz.
- **Corpse'lar ve anahtarlar:** Lapis corpse loot'u hep sayılır (anahtar istemez). Tungsten, Umber ve Vanguard corpse'ların her biri `/kazanc corpse` ile ayrı açılıp kapanır (varsayılan kapalı): kapalı türün loot'u da anahtarı da kazanca girmez (sack'e girse de sayılmaz). `/kazanc anahtar` açıksa loot'u sayılan türlerde kullanılan Tungsten/Umber/Skeleton Key'ler (kullanıldıkları andaki değerle) kazançtan düşülür ve o türün altında "Anahtar: ..." satırı çıkar. Corpse Loot büyük kutuda ve geçmişte corpse türüne göre ayrı yazar (kaç corpse açıldığı, loot'u, anahtarı); kutuda türe tıklayınca loot'u açılır. Resourceful perk'i anahtarı kurtarırsa anahtar düşülmez ama loot yine sayılır. İki ayar da geriye dönüktür: açıp kapatınca toplam da değişir. v1.0.60 ve öncesinde corpse türü kaydedilmediği için o sessionların paralı loot'u ve anahtarları sadece üç tür de açıkken sayılır. v1.0.28'den önce sayılan corpse loot'u ise hep sayılı kalır. Diğer harcamalar düşülmez.

## Değerler nereden geliyor

Mod son indirdiği değerleri kaydeder; oyun açılınca önce onları kullanır, yenileri gelince onlara geçer. Kutuda eski fiyat kullanılıyorsa "⚠ Fiyatlar güncel değil" notu çıkar. Değerler [skyblock-forge-flip](https://mitocet.github.io/skyblock-forge-flip/) sitesinin fiyat toplayıcısından gelir (`mod-values.json`, 15 dakikada bir yenilenir). Mining malzemeleri sitedeki en kârlı yolla (ör. Tungsten → Plate, Glacite → Amalgamation, gemlerde Fine ya da Flawless) değerlenir; diğer itemler Bazaar sell offer ya da AH lowest BIN, vergi düşülmüş. Sitenin varsayılan ayarları kullanılır.

## Uyarılar ve kayıt

Mod bir mesajı okuyamazsa ya da bir şey yanlış görünürse sessizce saymaz; kutuda **⚠ Emin değilim: N uyarı** yazar, `/kazanc uyari` ne olduğunu söyler. Uyarı verenler:

- Sack mesajında hiçbir satır okunamadı (Hypixel biçimi değişmiş olabilir).
- Aynı sack mesajı 5 saniye içinde iki kez geldi (çift sayım riski).
- Sack listesi "+N other items" ile kısa kesilmiş ve gizli kısım az önceki corpse loot'u değil. Gizli N item önce corpse mesajından zaten sayılan itemlerle eşleştirilir (Hypixel corpse'tan gelenleri genelde listenin sonuna, gizli kısma koyuyor); onlarla kapanıyorsa uyarı çıkmaz. Kalan varsa `/kazanc kontrol` API'den bulur (`/kazanc gecmis` → Oto düzelt açıksa ~3 dk sonra kendiliğinden bakar).
- Mining'e benzeyen ama değer listesinde olmayan bir item.
- Corpse loot başlığı geldi ama ödül satırı okunamadı.

Uyarı veren mesaj ham haliyle (hover dahil) `config/mining-profit-calc-debug.log` dosyasına yazılır. `/kazanc kayit` açıkken her sack mesajı, corpse satırı, envanterdeki mining itemleri ve modun her biri için saydığı coin de yazılır (oyun her açılışta yeni dosya başlar, önceki oyunun kaydı `.old` olarak kalır; oyun açıkken dosya 5 MB'ı geçerse de `.old` olur). Bu dosya, sayım yanlışsa nedenini görmek ve gerçek mesajlarla test yazmak için kullanılır: `src/test/resources/replay/` klasörüne konan kayıtlar her derlemede baştan oynatılır (bkz. oradaki README).

## API ile sack kontrolü

Modun sack mesajlarını doğru okuyup okumadığını Hypixel API'deki gerçek sack sayılarıyla karşılaştırır. Kullanmak için [developer.hypixel.net](https://developer.hypixel.net/) anahtarını `/kazanc api <anahtar>` ile gir (Development Key 3 günde biter). SkyBlock'a her girişte (oyunu açınca ilk giriş, sonra lobiden ya da başka oyundan; ada değiştirmek sayılmaz, 5 dk'da en fazla bir kez) ve oyun açılınca, daha ana menüdeyken mod anahtarın hâlâ çalışıp çalışmadığına bakar: bitmişse ya da geçersizse sohbette kırmızı uyarı verir, kaydedildikten 3 gün dolmasına 12 saatten az kaldıysa oyun başına bir kez sarı uyarı verir; çalışıyorsa bir şey yazmaz. `/kazanc` menüsü ve `/kazanc api` anahtarın sadece kayıtlı olduğunu değil, çalışıp çalışmadığını gösterir. Anahtar sadece bu bilgisayardaki ayar dosyasında durur.

Anahtarı iki yere ayrı ayrı yazmak gerekmez. Sitede **Profil ve ayarlar** → **Modla eşleştir**'e bas, oyunda sohbetteki `[Ver]`'e tıkla (tarayıcı başına bir kez). Sonra site ve oyun açıkken anahtar iki yönde kendiliğinden geçer: birinde yoksa ya da Hypixel reddettiyse öbüründen gelir, ikisinde de varsa yeni girilen kalır. Siteden gelen anahtar önce Hypixel'de denenir, çalışmıyorsa moddakinin yerine geçmez. `/kazanc api sil` ile silinen anahtar geri gelmez, ancak yenisi girilince. Aktarma bu bilgisayarın içinde (127.0.0.1) olur ve sadece `https://mitocet.github.io` kabul edilir.

 Oyunda SkyBlock API ayarlarında Inventory/Sacks API açık olmalı.

- `/kazanc baslat`: API'den başlangıç sack sayıları alınır.
- O andan sonra mining itemlerinin her sack mesajı satırı (+ ve −, kazanç kurallarından bağımsız) toplanır, session dursa bile.
- `/kazanc bitir` ya da `/kazanc kontrol`: API'deki değişim (şimdi − başlangıç) modun okuduğuyla item item karşılaştırılır. Tutmayan itemler sohbete yazılır (`Tungsten: gerçek +1.000, mod +500 (fark +500, +53.3k)`), altında "Mod: X → API'ye göre gerçek: ~Y" satırı çıkar ve kutuda ⚠ uyarısı (`/kazanc uyari`) verilir. Aynı fark tekrar çıkarsa tek satır yazılır, yeni uyarı eklenmez. `/kazanc bitir`'den sonraki kontroller bitmiş session'ın kazancını kullanır. Corpse loot'undan sayılan mining itemleri, sack mesajı gelmese de okunmuş sayılır.
- Oyun kapanınca: açık session bitirilir, sack kontrolü için gereken her şey ayar dosyasında kalır. Sonraki açışta SkyBlock'a ilk girince (lobide değil) özet sohbete yazılır ve API anahtarı varsa önceki session'ın sack kontrolü kendiliğinden yapılır (Hypixel henüz güncellememişse 3 dk arayla 3 kez daha denenir), sonra yeni başlangıç sayıları alınır. Yeni session kendiliğinden başlamaz, `/kazanc baslat` gerekir. Önceki session'da eksik çıkanlar `/kazanc gecmis`'te Düzelt ile o session'a ve Toplam'a eklenir.
- Corpse pity: Frozen Corpses RNG Meter menüsünü açınca birikmiş XP ve seçili drop, Frozen Corpse Milestones menüsünü açınca milestone okunur. Sonra açılan her corpse'un XP'si eklenir (Lapis 500, Umber/Tungsten 2.500, Vanguard 25.000; Pity attribute'u iki menü bakışı arasındaki farktan bulunur), seçili drop çıkınca oyundaki gibi düşülür ya da sıfırlanır; menü her açıldığında değer düzeltilir. Milestone da corpse mesajlarından kendiliğinden yükselir: profildeki corpse sayılarına açılan her corpse eklenir, sayılar yeni milestone'a yetince (wiki tablosu) kaydedilir. Hypixel'in kendi milestone mesajının metni bilinmediği için o okunmaz. Ayar dosyasında saklanır, crystal'lar, Gifts from the Departed, Resourceful ve milestone sack kontrolü için zaten çekilen profilden, Omelette envanterdeki drill'den okunur; sitedeki Vanguard corpse sekmesi `127.0.0.1:47231/meter`'dan kendiliğinden alır (`RngMeter.java`). Oyunda denenmedi.
- Düzelt (`/kazanc gecmis` menüsünde; ayrı komut yok): kontrolde eksik çıkan itemler (aile bazında net, pozitif fark) kazanca eklenir; session bittiyse geçmişteki o session'a ve Toplam'a. Mineshaft'tan ya da sunucudan son sack mesajı gelmeden çıkınca Hypixel o mesajı göndermiyor, Düzelt onu telafi eder. Tekrar kontrol edince eklenecek miktar yeni sonuçla değişir, önceden eklenen tekrar eklenmez. Menüdeki Oto düzelt açıkken: eksikler kendiliğinden eklenir, sunucu değişiminden, `/kazanc bitir`'den ve kısa kesilmiş bir sack listesinden ~3 dk sonra kontrol kendiliğinden yapılır. Varsayılan kapalı.
- Elle konanlar (Mito, 2026-11-14): sack menüsü açıkken envanterden çıkan mining itemleri (örn. satın alıp sack'e attıkların) not edilir. Sack mesajı onları gösterirse sorun yok. Mesaj gelmeden sunucu değişirse ya da ~75 sn içinde hiçbir mesaj göstermezse API farkına girmiş olabilirler: kontrolde "⚠ Sack'e elle koydukların" uyarısı item ve sayısıyla çıkar, Fark'ta o ailenin yanında "elle konmuş · tıkla: çıkar" yazar. Tıklayınca sadece elle konan miktar Düzelt'ten çıkar (ailenin kalanı, yani kaybolan mesajlardan gelen gerçek kazanç yine eklenir; aile eksiye düşmez). Tekrar tıklayınca geri alınır. Oto düzelt açıkken elle konanlar kendiliğinden çıkarılır. Stash'ten sack'e geçenler için uyarı yok, sadece gri bir not çıkar ("Not: stash'ten sack'e N item geçti (saat), Fark'ta sayıldı"). Stash'e sack dolunca kazılan itemler düşer, onları saymak doğru (Mito); Hypixel hangi item olduğunu söylemiyor. Düzelt'e basınca aileler eklenen miktarla ve ✔ ile görünmeye devam eder.
- Hypixel sack verisini birkaç dakika geç kaydeder. API hiç değişmemişse "henüz güncellemedi" der; 2-3 dakika sonra `/kazanc kontrol` ile tekrar bakılır. Başlangıç sayısı da eski olabileceği için tek seferlik bir fark gecikmeden kaynaklanabilir; tekrar bakınca da kalan fark, kaçan ya da iki kez okunan mesaj demektir.
- Fossil Essence de aynı şekilde API'deki toplamla karşılaştırılır, eksik varsa Düzelt'e girer. Bazaar'dan alınan ve satılan essence sohbet mesajından düşülür. Perk'e ya da başka yere harcananın mesajı olmadığı için API modun saydığından azsa fark sayılmaz (o session'da harcadıysan eksik de görünmeyebilir). Mod güncellendikten sonraki ilk `/kazanc baslat` ile başlar.
- Sack doluyken envantere düşenler ne sack'e ne mesaja girer, karşılaştırmayı bozmaz. Mesajsız sack değişimleri (ör. Bazaar'a sack'ten satış, mesaj gelmiyorsa) fark olarak görünür.

SkyHanni API anahtarı kullanmıyor (sack sayısını sadece mesajlardan okuyor), bu kontrol bu moda özgü. İstek oyun sunucusuna değil api.hypixel.net'e gider ve sadece bu komutlarda yapılır.

## Teşekkür

Mesaj biçimleri (Supercraft, corpse türü, Resourceful) ve sack menüsü / boşta durma kuralları [SkyHanni](https://github.com/hannibal002/SkyHanni)'den (LGPL-2.1) alındı.

`/kazanc update`'in jar değiştirme yöntemi (yeni jar'ı bekletip oyun kapanınca ayrı bir işlemle eskisini silmek) SkyHanni ve NEU'nun kullandığı [libautoupdate](https://github.com/nea89o/libautoupdate)'teki fikirle aynı; kod buraya ayrıca yazıldı, kopyalanmadı.

## Derleme

GitHub Actions her push'ta derler; `main` dalındaki her derleme Releases'a eklenir. Main derlemeleri sıraya girer (aynı anda çalışmaz) ve her zaman `main`'in en son halini derler; iki PR saniyeler arayla merge edilse de en yeni release ikisini de içerir, aynı commit iki kez release olmaz. Yerelde: `./gradlew build` (Java 25).

## Bilinen sınırlar

- Envanterden sandığa/Bazaar'a giden bir mining itemi, 1 dakika içinde aynı itemden kazılanların o kadarını saymayabilir.
- Sack'ten forge'a ya da Bazaar'a giden itemler, aynı ailenin daha üst tier'inden (ör. Glacite giderken Compact'tan düşen Enchanted Glacite) 1 dakika içinde gelenleri o kadar düşürebilir; kazılan aynı ya da alt tier itemler etkilenmez.
- Sack ve corpse mesajlarının biçimi oyunda denenerek doğrulanmadı; Hypixel biçimi farklıysa kutuda uyarı çıkar. Sack mesajı biçimi SkyHanni'nin okuduğu biçimle aynı (`+1,234 Item (Sack)` satırları, "Added"/"Removed" hover'ları).
