package com.mitocet.miningprofit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class KeyCheckTest {
	@Test
	void readsAnswers() {
		assertEquals(KeyCheck.Result.OK, KeyCheck.result(200, "{\"success\":true,\"uuid\":\"x\",\"session\":{\"online\":false}}"));
		assertEquals(KeyCheck.Result.INVALID, KeyCheck.result(403, "{\"success\":false,\"cause\":\"Invalid API key\"}"));
		assertEquals(KeyCheck.Result.INVALID, KeyCheck.result(403, "<html>forbidden</html>"));
		// Throttled, Hypixel down or a broken answer: say nothing about the key.
		assertEquals(KeyCheck.Result.UNKNOWN, KeyCheck.result(429, "{\"success\":false,\"cause\":\"Key throttle\"}"));
		assertEquals(KeyCheck.Result.UNKNOWN, KeyCheck.result(503, "<html>down</html>"));
		assertEquals(KeyCheck.Result.UNKNOWN, KeyCheck.result(200, "{\"success\":false}"));
	}

	@Test
	void warnsInTheLast12Hours() {
		long h = 3600_000L;
		long saved = 1_000_000_000L;
		assertEquals(-1, KeyCheck.hoursLeftToWarn(0, saved)); // save time unknown
		assertEquals(-1, KeyCheck.hoursLeftToWarn(saved, saved + 24 * h));
		assertEquals(12, KeyCheck.hoursLeftToWarn(saved, saved + 60 * h));
		assertEquals(3, KeyCheck.hoursLeftToWarn(saved, saved + 69 * h + 1));
		assertEquals(-1, KeyCheck.hoursLeftToWarn(saved, saved + 73 * h)); // past: the key check itself says so
	}

	@Test
	void knowsSkyBlockSidebar() {
		org.junit.jupiter.api.Assertions.assertTrue(KeyCheck.isSkyBlockTitle("§e§lSKYBLOCK"));
		org.junit.jupiter.api.Assertions.assertTrue(KeyCheck.isSkyBlockTitle("SKYBLOCK CO-OP"));
		org.junit.jupiter.api.Assertions.assertTrue(KeyCheck.isSkyBlockTitle("SKIBLOCK"));
		org.junit.jupiter.api.Assertions.assertFalse(KeyCheck.isSkyBlockTitle("§e§lHYPIXEL"));
		org.junit.jupiter.api.Assertions.assertFalse(KeyCheck.isSkyBlockTitle("BED WARS"));
		org.junit.jupiter.api.Assertions.assertFalse(KeyCheck.isSkyBlockTitle(null));
	}

	@Test
	void menuSaysWhetherTheKeyWorks() {
		long d = KeyCheck.DEV_KEY_MS, set = 10 * d;
		assertEquals(KeyCheck.State.NONE, KeyCheck.state(" ", 0, null, 0, null, set));
		assertEquals(KeyCheck.State.UNTESTED, KeyCheck.state("new", set, "old", set, "older", set + 1));
		assertEquals(KeyCheck.State.WORKS, KeyCheck.state(" new ", set, "new", set + 1, null, set + 2));
		assertEquals(KeyCheck.State.REFUSED, KeyCheck.state("new", set, "new", set + 1, "new", set + 2));
		assertEquals(KeyCheck.State.OLD, KeyCheck.state("new", set, null, 0, null, set + d));
		// Accepted before the 3 days were up says nothing about now; accepted after them = a key without an end.
		assertEquals(KeyCheck.State.OLD, KeyCheck.state("new", set, "new", set + d - 1, null, set + d + 5));
		assertEquals(KeyCheck.State.WORKS, KeyCheck.state("new", set, "new", set + d + 1, null, set + d + 5));
		assertEquals(KeyCheck.State.WORKS, KeyCheck.state("new", 0, "new", 5, null, set)); // save time unknown
	}

	@Test
	void asksHypixelAndRepeatsOnlyWhileUnsure() throws Exception {
		java.util.List<String> seen = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
		var server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", (x) -> {
			String key = x.getRequestHeaders().getFirst("API-Key");
			seen.add(x.getRequestURI().toString());
			boolean busy = key.equals("busy") && seen.size() < 3;
			int status = busy ? 429 : key.equals("bad") ? 403 : 200;
			byte[] b = (status == 200 ? "{\"success\":true}" : "{\"success\":false,\"cause\":\"" + (busy ? "Key throttle" : "Invalid API key") + "\"}").getBytes();
			x.sendResponseHeaders(status, b.length);
			x.getResponseBody().write(b);
			x.close();
		});
		server.start();
		String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/v2/status?uuid=";
		try (var http = java.net.http.HttpClient.newHttpClient()) {
			assertEquals(KeyCheck.Result.OK, KeyCheck.askUntilSure(() -> KeyCheck.ask(http, url, "u", "busy"), 3, 1));
			assertEquals(java.util.Collections.nCopies(3, "/v2/status?uuid=u"), seen); // never the key
			assertEquals(KeyCheck.Result.INVALID, KeyCheck.askUntilSure(() -> KeyCheck.ask(http, url, "u", "bad"), 3, 1));
			assertEquals(4, seen.size());
			server.stop(0);
			assertEquals(KeyCheck.Result.UNKNOWN, KeyCheck.askUntilSure(() -> KeyCheck.ask(http, url, "u", "good"), 2, 1));
		} finally {
			server.stop(0);
		}
	}
}
