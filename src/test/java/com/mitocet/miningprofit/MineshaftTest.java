package com.mitocet.miningprofit;

import org.junit.jupiter.api.Test;

import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class MineshaftTest {
	@Test
	void wikiListHas29() {
		assertEquals(29, Mineshaft.NAMES.size());
	}

	@Test
	void codeFromSidebar() {
		assertEquals("TUNG_1", Mineshaft.codeFromSidebar(List.of("§712/05/26 §8m12AB", " §7⏣ §bGlacite Mineshafts TUNG_1", "Cold: -3❄")));
		assertEquals("RUBY_C", Mineshaft.codeFromSidebar(List.of("RUBY_C")));
		assertNull(Mineshaft.codeFromSidebar(List.of("⏣ Dwarven Base Camp", "Purse: 1,000", "ABCD_1")));
		// A variant the wiki doesn't list but SkyHanni does: still found, named by its type.
		assertEquals("TOPA_2", Mineshaft.codeFromSidebar(List.of("x TOPA_2")));
		assertEquals("Topaz 2", Mineshaft.name("TOPA_2"));
		assertEquals("Ruby Crystal", Mineshaft.name("RUBY_C"));
	}

	@Test
	void countsLapisInTab() {
		Mineshaft.Count c = Mineshaft.count(List.of("§b§lFrozen Corpses:", " Lapis: §cNOT LOOTED", " Umber: §cNOT LOOTED", " Lapis: §aLOOTED", "Area: Mineshaft"));
		assertEquals(new Mineshaft.Count(2, 3), c);
		assertEquals(new Mineshaft.Count(0, 0), Mineshaft.count(List.of("Area: Mineshaft")));
	}

	@Test
	void setByType() {
		Map<String, Integer> m = Mineshaft.parse(Mineshaft.HEADER + "\nRUBY=2\nTUNG=0\nLITT=-1");
		assertEquals(2, Mineshaft.min(m, "RUBY_1"));
		assertEquals(2, Mineshaft.min(m, "RUBY_C"));
		assertEquals(0, Mineshaft.min(m, "TUNG_1"));
		assertEquals(Mineshaft.NEVER, Mineshaft.min(m, "LITT_L"));
		assertEquals(Mineshaft.NEVER, Mineshaft.min(m, "ONYX_2"));
		assertEquals(12, Mineshaft.TYPES.size());
	}

	@Test
	void minAndWorth() {
		Map<String, Integer> m = Mineshaft.parse(Mineshaft.HEADER + "\nTUNG_1=2\nTOPA_1=0\nLITT_L=-1\nbroken\nRUBY_1=x\n");
		assertEquals(3, m.size());
		assertEquals(2, Mineshaft.min(m, "TUNG_1"));
		assertEquals(0, Mineshaft.min(m, "TOPA_2")); // falls back to TOPA_1
		assertEquals(Mineshaft.DEFAULT_MIN, Mineshaft.min(m, "RUBY_1"));
		assertEquals(Mineshaft.DEFAULT_MIN, Mineshaft.min(null, "RUBY_1"));
		assertTrue(Mineshaft.worth(2, 2));
		assertFalse(Mineshaft.worth(1, 2));
		assertTrue(Mineshaft.worth(0, 0));
		assertFalse(Mineshaft.worth(4, Mineshaft.NEVER));
		assertThrows(IllegalArgumentException.class, () -> Mineshaft.parse("hello"));
		assertTrue(Mineshaft.message("TUNG_1", new Mineshaft.Count(2, 3), 1).contains("Kazmaya değer"));
		assertTrue(Mineshaft.message("TUNG_1", new Mineshaft.Count(0, 2), 1).contains("Kazmaya değmez"));
		assertTrue(Mineshaft.message("TUNG_1", new Mineshaft.Count(0, 0), 1).contains("okunamadı"));
	}

	@Test
	void serverTakesOnlyTheSite() throws Exception {
		assertTrue(MineshaftServer.allowedOrigin("https://mitocet.github.io"));
		assertTrue(MineshaftServer.allowedOrigin("http://localhost:8000"));
		assertFalse(MineshaftServer.allowedOrigin("https://evil.example"));
		assertFalse(MineshaftServer.allowedOrigin(null));

		AtomicReference<String> got = new AtomicReference<>();
		KeyShare share = new KeyShare();
		new MineshaftServer(Map.of(
			"/mineshaft", (t) -> { got.set(t); return "ok 1"; },
			"/key/ask", (t) -> share.ask(t, 1000) > 0 ? "ok" : "mesgul",
			"/key/take", (t) -> share.take(t, 1000))).start();
		Thread.sleep(200);
		String body = Mineshaft.HEADER + "\nTUNG_1=2";
		String ok = send("https://mitocet.github.io", body);
		assertTrue(ok.startsWith("HTTP/1.1 200"), ok);
		assertTrue(ok.contains("Access-Control-Allow-Origin: https://mitocet.github.io"), ok);
		assertEquals(body, got.get());
		assertTrue(send("https://evil.example", "x").startsWith("HTTP/1.1 403"));
		assertTrue(sendRaw("OPTIONS /mineshaft HTTP/1.1\r\nOrigin: https://mitocet.github.io\r\n\r\n").contains("Access-Control-Allow-Private-Network: true"));

		// The API key: only the site itself, not even local pages, and only after the player's yes.
		String code = "0123456789abcdef0123456789abcdef";
		assertTrue(post("/key/ask", "http://localhost:8000", code).startsWith("HTTP/1.1 403"));
		assertTrue(post("/key/ask", "https://evil.example", code).startsWith("HTTP/1.1 403"));
		assertTrue(post("/key/ask", "https://mitocet.github.io", code).startsWith("HTTP/1.1 200"));
		assertTrue(post("/key/take", "https://mitocet.github.io", code).endsWith("ok bekle"));
		assertTrue(share.answer(1, new KeyShare.Key("test-key-1234", 5), 1000));
		assertTrue(post("/key/take", "http://localhost:8000", code).startsWith("HTTP/1.1 403"));
		String key = post("/key/take", "https://mitocet.github.io", code);
		assertTrue(key.endsWith("ok anahtar\ntest-key-1234\n5"), key);
		assertTrue(key.contains("Cache-Control: no-store"), key);
	}

	// HttpURLConnection can't set Origin (restricted header), so a plain socket like a browser.
	private static String send(String origin, String body) throws Exception {
		return post("/mineshaft", origin, body);
	}

	private static String post(String path, String origin, String body) throws Exception {
		byte[] b = body.getBytes(StandardCharsets.UTF_8);
		return sendRaw("POST " + path + " HTTP/1.1\r\nOrigin: " + origin + "\r\nContent-Type: text/plain\r\nContent-Length: " + b.length + "\r\n\r\n" + body);
	}

	private static String sendRaw(String req) throws Exception {
		try (Socket s = new Socket("127.0.0.1", MineshaftServer.PORT)) {
			s.getOutputStream().write(req.getBytes(StandardCharsets.UTF_8));
			s.getOutputStream().flush();
			return new String(s.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
		}
	}
}
