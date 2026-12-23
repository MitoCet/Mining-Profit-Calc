package com.mitocet.miningprofit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** The config file holds the whole history: saving replaces it safely, a broken one is kept. */
class ConfigTest {
	@TempDir
	Path tmp;

	@Test
	void savesOverTheOldFile() throws Exception {
		Path file = tmp.resolve("config/mining-profit-calc.json");
		Config c = new Config();
		c.totalCoins = 5;
		c.save(file);
		c.totalCoins = 7;
		c.save(file);
		assertEquals(7, Config.load(file).totalCoins);
		assertFalse(Files.exists(file.resolveSibling("mining-profit-calc.json.tmp")));
	}

	@Test
	void keepsAnUnreadableFile() throws Exception {
		Path file = tmp.resolve("mining-profit-calc.json");
		Files.writeString(file, "{\"totalCoins\": 12");
		assertEquals(0, Config.load(file).totalCoins);
		assertEquals("{\"totalCoins\": 12", Files.readString(tmp.resolve("mining-profit-calc.json.broken")));
	}
}
