package com.mitocet.miningprofit;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * The site's "Moda gönder" button (Mito, 2026-12-04: new values into the mod at once; the forge plan too) and API key sync: a tiny HTTP
 * listener on 127.0.0.1 only (not reachable from other computers). It answers only pages of the site
 * (and local test pages, but not for the API key), takes one small text body and hands it to the game.
 * Nothing else.
 */
public final class MineshaftServer {
	/** Same number in the site's js/app.js (MOD_PORT). */
	public static final int PORT = 47231;
	private static final int MAX_HEAD = 8192;
	private static final int MAX_BODY = 65536;

	private static final String SITE = "https://mitocet.github.io";

	private final Map<String, Function<String, String>> routes;
	private ServerSocket socket;

	/** routes: path -> gets the POST body and returns the answer (starting "ok" or an error), from the listener thread. */
	public MineshaftServer(Map<String, Function<String, String>> routes) {
		this.routes = Map.copyOf(routes);
	}

	public void start() {
		try {
			socket = new ServerSocket(PORT, 8, InetAddress.getLoopbackAddress());
		} catch (IOException e) {
			MiningProfitClient.LOG.warn("Mineshaft listener could not start on 127.0.0.1:{}: {}", PORT, e.toString());
			return;
		}
		Thread t = new Thread(this::loop, "miningprofit-site");
		t.setDaemon(true);
		t.start();
	}

	private void loop() {
		while (!socket.isClosed()) {
			try (Socket s = socket.accept()) {
				s.setSoTimeout(3000);
				handle(s);
			} catch (IOException e) {
				// one bad connection: go on
			} catch (RuntimeException e) {
				MiningProfitClient.LOG.warn("Mineshaft listener: {}", e.toString());
			}
		}
	}

	/** Pages allowed to send: the site and local test copies. */
	static boolean allowedOrigin(String origin) {
		if (origin == null) return false;
		return origin.equals(SITE)
			|| origin.matches("http://(localhost|127\\.0\\.0\\.1)(:\\d+)?");
	}

	/** The API key (/key…) and the history, which the page can delete from, are only for the site itself, not other local pages. */
	static boolean allowed(String origin, String path) {
		return path.startsWith("/key") || path.startsWith("/history") ? SITE.equals(origin) : allowedOrigin(origin);
	}

	private void handle(Socket s) throws IOException {
		InputStream in = s.getInputStream();
		String head = readHead(in);
		if (head == null) return;
		String[] lines = head.split("\r\n");
		String[] req = lines[0].split(" ");
		if (req.length < 2) return;
		String method = req[0], path = req[1];
		Map<String, String> h = new HashMap<>();
		for (int i = 1; i < lines.length; i++) {
			int c = lines[i].indexOf(':');
			if (c > 0) h.put(lines[i].substring(0, c).trim().toLowerCase(Locale.ROOT), lines[i].substring(c + 1).trim());
		}
		String origin = h.get("origin");
		OutputStream out = s.getOutputStream();
		if (!allowed(origin, path)) {
			reply(out, 403, null, "forbidden");
			return;
		}
		if (method.equals("OPTIONS")) {
			reply(out, 204, origin, "");
			return;
		}
		if (method.equals("GET") && path.equals("/ping")) {
			reply(out, 200, origin, "ok");
			return;
		}
		Function<String, String> route = method.equals("POST") ? routes.get(path) : null;
		if (route == null) {
			reply(out, 404, origin, "not found");
			return;
		}
		int len;
		try {
			len = Integer.parseInt(h.getOrDefault("content-length", "0"));
		} catch (NumberFormatException e) {
			len = -1;
		}
		if (len <= 0 || len > MAX_BODY) {
			reply(out, 400, origin, "bad length");
			return;
		}
		byte[] body = in.readNBytes(len);
		String answer = route.apply(new String(body, StandardCharsets.UTF_8));
		reply(out, answer.startsWith("ok") ? 200 : 400, origin, answer);
	}

	private static String readHead(InputStream in) throws IOException {
		ByteArrayOutputStream b = new ByteArrayOutputStream();
		int last4 = 0;
		while (b.size() < MAX_HEAD) {
			int c = in.read();
			if (c < 0) return null;
			b.write(c);
			last4 = (last4 << 8) | c;
			if (last4 == 0x0D0A0D0A) return b.toString(StandardCharsets.ISO_8859_1);
		}
		return null;
	}

	private static void reply(OutputStream out, int code, String origin, String text) throws IOException {
		byte[] body = text.getBytes(StandardCharsets.UTF_8);
		StringBuilder r = new StringBuilder("HTTP/1.1 ").append(code).append(code == 200 ? " OK" : code == 204 ? " No Content" : " Error").append("\r\n");
		if (origin != null) {
			r.append("Access-Control-Allow-Origin: ").append(origin).append("\r\n")
				.append("Vary: Origin\r\n")
				.append("Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n")
				.append("Access-Control-Allow-Headers: Content-Type\r\n")
				// Chrome's Private Network Access asks this before a public page may call 127.0.0.1.
				.append("Access-Control-Allow-Private-Network: true\r\n");
		}
		r.append("Content-Type: text/plain; charset=utf-8\r\n")
			.append("Cache-Control: no-store\r\n")
			.append("Content-Length: ").append(body.length).append("\r\n")
			.append("Connection: close\r\n\r\n");
		out.write(r.toString().getBytes(StandardCharsets.ISO_8859_1));
		out.write(body);
		out.flush();
	}
}
