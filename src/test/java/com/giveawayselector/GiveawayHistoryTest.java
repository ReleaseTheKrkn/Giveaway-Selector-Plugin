package com.giveawayselector;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class GiveawayHistoryTest
{
	@Test
	public void sanitizeNameKeepsValidNames()
	{
		assertEquals("Zezima", GiveawayHistory.sanitizeName("Zezima"));
		assertEquals("Iron Man_1-2", GiveawayHistory.sanitizeName("  Iron   Man_1-2 "));
	}

	@Test
	public void sanitizeNameStripsUnsafeCharacters()
	{
		assertEquals("Bobevil", GiveawayHistory.sanitizeName("Bob\nevil"));
		assertEquals("abc", GiveawayHistory.sanitizeName("<a>b|c"));
	}

	@Test
	public void sanitizeNameLimitsLength()
	{
		assertEquals("abcdefghijklmnopqrstuvwxy", GiveawayHistory.sanitizeName("abcdefghijklmnopqrstuvwxyz0123"));
	}

	@Test
	public void sanitizeNameAcceptsTwitchUsernames()
	{
		assertEquals("cool_streamer_2026", GiveawayHistory.sanitizeName("cool_streamer_2026"));
		assertEquals("a_twenty_five_char_name12", GiveawayHistory.sanitizeName("a_twenty_five_char_name12"));
		assertEquals("streamer", GiveawayHistory.sanitizeName("@streamer"));
	}

	@Test
	public void sanitizeNameDropsLeadingSymbols()
	{
		assertEquals("A1", GiveawayHistory.sanitizeName("-A1"));
		assertEquals("Bob", GiveawayHistory.sanitizeName("_ Bob"));
	}

	@Test
	public void csvTextQuotesAndNeutralisesFormulas()
	{
		assertEquals("\"Abyssal whip\"", GiveawayHistory.csvText("Abyssal whip"));
		assertEquals("\"Rune, \"\"cool\"\"\"", GiveawayHistory.csvText("Rune, \"cool\""));
		assertEquals("\"'=SUM(A1)\"", GiveawayHistory.csvText("=SUM(A1)"));
		assertEquals("\"'+1\"", GiveawayHistory.csvText("+1"));
		assertEquals("\"a b\"", GiveawayHistory.csvText("a\nb"));
	}

	@Test
	public void logLineHasEightColumnsWithPlainNumbers()
	{
		final GiveawayWin win = new GiveawayWin(0L, 4151, "Abyssal whip", 1, 1_500_000L, 72_000L, "Zezima", 3);
		final String line = GiveawayHistory.formatLogLine(win);
		assertTrue(line.endsWith(",\"Abyssal whip\",1,1500000,72000,\"Zezima\",3\r\n"));
		assertEquals(8, line.trim().split(",").length);
	}

	@Test
	public void logLineLeavesUnknownRollsEmpty()
	{
		final GiveawayWin win = new GiveawayWin(0L, 4151, "Abyssal whip", 1, 1_500_000L, 72_000L, null, 0);
		assertTrue(GiveawayHistory.formatLogLine(win).endsWith(",\"\",\r\n"));
	}

	@Test
	public void upgradeLogHeaderAddsRollsColumnOnlyToOldLogs()
	{
		final String oldLog = "\uFEFFDate,Time,Item,Quantity,GE value,HA value,Winner\r\n"
			+ "2026-01-01,12:00:00,\"Abyssal whip\",1,1500000,72000,\"Zezima\"\r\n";
		assertEquals("\uFEFFDate,Time,Item,Quantity,GE value,HA value,Winner,Rolls used\r\n"
			+ "2026-01-01,12:00:00,\"Abyssal whip\",1,1500000,72000,\"Zezima\"\r\n",
			GiveawayHistory.upgradeLogHeader(oldLog));

		final String newLog = "\uFEFFDate,Time,Item,Quantity,GE value,HA value,Winner,Rolls used\r\n";
		assertNull(GiveawayHistory.upgradeLogHeader(newLog));
		assertNull(GiveawayHistory.upgradeLogHeader("something else\r\n"));
	}

	@Test
	public void cleanItemNameBlocksHtmlAndControlCharacters()
	{
		assertEquals("htmlimg src=x", GiveawayHistory.cleanItemName("<html><img src=x>"));
		assertEquals("Abyssal whip", GiveawayHistory.cleanItemName("Abyssal\u0007 whip"));
		assertNull(GiveawayHistory.cleanItemName("<>"));
	}

	@Test
	public void sanitizeNameReturnsNullWhenEmpty()
	{
		assertNull(GiveawayHistory.sanitizeName(null));
		assertNull(GiveawayHistory.sanitizeName("   "));
		assertNull(GiveawayHistory.sanitizeName("!!!"));
	}
}
