package com.giveawayselector;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.RuneLite;

/**
 * Accepted giveaway winners, saved to {@code .runelite/giveaway-selector/}.
 * <ul>
 * <li>{@code winners.csv} is the permanent log: every accepted winner is appended as a row and the
 * file is never rewritten. Only {@link #deleteAllRecords()} removes it. It opens as a table in
 * Excel or Google Sheets.</li>
 * <li>{@code winners.json} holds the list shown in the panel, which {@link #clearList()} empties,
 * plus all-time totals that survive clearing the list.</li>
 * </ul>
 * The in-memory state is only touched on the Swing thread; file IO runs on the executor.
 */
@Slf4j
class GiveawayHistory
{
	static final Path DIRECTORY = RuneLite.RUNELITE_DIR.toPath().resolve("giveaway-selector");
	private static final Path JSON_FILE = DIRECTORY.resolve("winners.json");
	static final Path LOG_FILE = DIRECTORY.resolve("winners.csv");
	private static final int FILE_VERSION = 1;
	/** Twitch usernames go up to 25 characters; OSRS names up to 12. */
	private static final int MAX_NAME_LENGTH = 25;
	private static final int MAX_ITEM_NAME_LENGTH = 100;
	/** Far beyond any real history; refuse to load anything bigger into memory. */
	private static final long MAX_JSON_BYTES = 20L * 1024 * 1024;
	private static final DateTimeFormatter LOG_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");
	private static final DateTimeFormatter LOG_TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
	/** The byte order mark makes Excel read the file as UTF-8; Google Sheets ignores it. */
	private static final String LOG_HEADER = "\uFEFFDate,Time,Item,Quantity,GE value,HA value,Winner,Rolls used\r\n";
	/** Header written before the "Rolls used" column existed; such files get the new header once. */
	private static final String OLD_LOG_HEADER = "\uFEFFDate,Time,Item,Quantity,GE value,HA value,Winner\r\n";
	private static final DateTimeFormatter BACKUP_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
	/** Keeps file access from different plugin sessions in order. */
	private static final Object FILE_LOCK = new Object();

	private final Gson gson;
	private final ScheduledExecutorService executor;

	private final List<GiveawayWin> wins = new ArrayList<>();
	private int allTimeCount;
	private long allTimeGeValue;
	private boolean loaded;

	@Inject
	GiveawayHistory(Gson gson, ScheduledExecutorService executor)
	{
		this.gson = gson;
		this.executor = executor;
	}

	/**
	 * Reads the saved history in the background, then runs {@code onLoaded} on the Swing thread.
	 */
	void load(Runnable onLoaded)
	{
		executor.execute(() ->
		{
			final HistoryFile fromDisk = read();
			SwingUtilities.invokeLater(() ->
			{
				// Anything accepted while loading is already in memory; put the saved state before it
				final boolean acceptedWhileLoading = !wins.isEmpty();
				wins.addAll(0, fromDisk.wins);
				allTimeCount += fromDisk.allTimeCount;
				allTimeGeValue += fromDisk.allTimeGeValue;
				loaded = true;
				if (acceptedWhileLoading)
				{
					save();
				}
				onLoaded.run();
			});
		});
	}

	boolean isLoaded()
	{
		return loaded;
	}

	/** The winners shown in the panel, oldest first. */
	List<GiveawayWin> getWins()
	{
		return Collections.unmodifiableList(wins);
	}

	long getListGeValue()
	{
		long total = 0;
		for (GiveawayWin win : wins)
		{
			total += win.getGeValue();
		}
		return total;
	}

	int getAllTimeCount()
	{
		return allTimeCount;
	}

	long getAllTimeGeValue()
	{
		return allTimeGeValue;
	}

	void add(GiveawayWin win)
	{
		wins.add(win);
		allTimeCount++;
		allTimeGeValue += win.getGeValue();
		executor.execute(() -> appendToLog(win));
		// If the saved history hasn't loaded yet, load() saves once it has
		if (loaded)
		{
			save();
		}
	}

	/** Empties the panel list. The permanent log and all-time totals are kept. */
	void clearList()
	{
		if (!loaded)
		{
			return;
		}
		wins.clear();
		save();
	}

	/** Deletes every record: the panel list, the all-time totals and the permanent log file. */
	void deleteAllRecords()
	{
		if (!loaded)
		{
			return;
		}
		wins.clear();
		allTimeCount = 0;
		allTimeGeValue = 0;
		final HistoryFile empty = snapshot();
		executor.execute(() ->
		{
			synchronized (FILE_LOCK)
			{
				try
				{
					Files.deleteIfExists(LOG_FILE);
					log.debug("Deleted giveaway winners log");
				}
				catch (IOException ex)
				{
					log.warn("Unable to delete giveaway winners log", ex);
				}
			}
			writeJson(empty);
		});
	}

	/**
	 * Cleans a typed winner name, which may be an OSRS name or a Twitch username: keeps letters, digits,
	 * space, - and _ (covering both), trims to the 25 character Twitch limit, and returns null if
	 * nothing is left.
	 */
	static String sanitizeName(String raw)
	{
		if (raw == null)
		{
			return null;
		}

		// OSRS and Twitch names start with a letter or digit; dropping leading - and _ also keeps the
		// name from being read as a formula by spreadsheets
		String name = raw.replaceAll("[^A-Za-z0-9 _-]", "").replaceAll(" +", " ").trim().replaceFirst("^[ _-]+", "");
		if (name.length() > MAX_NAME_LENGTH)
		{
			name = name.substring(0, MAX_NAME_LENGTH).trim();
		}
		return name.isEmpty() ? null : name;
	}

	/** One CSV row: date, time, item, quantity, GE value, HA value, winner. */
	/**
	 * Cleans an item name before it is shown or saved: removes control characters and angle brackets
	 * (Swing renders text starting with {@code <html>} as HTML, which can load remote images) and
	 * caps the length.
	 */
	static String cleanItemName(String raw)
	{
		if (raw == null)
		{
			return null;
		}

		String name = raw.replaceAll("[\\p{Cntrl}<>]", "").trim();
		if (name.length() > MAX_ITEM_NAME_LENGTH)
		{
			name = name.substring(0, MAX_ITEM_NAME_LENGTH).trim();
		}
		return name.isEmpty() ? null : name;
	}

	static String formatLogLine(GiveawayWin win)
	{
		final ZonedDateTime time = Instant.ofEpochMilli(win.getTimestamp()).atZone(ZoneId.systemDefault());
		return String.join(",",
			LOG_DATE.format(time),
			LOG_TIME.format(time),
			csvText(win.getItemName()),
			Integer.toString(win.getQuantity()),
			Long.toString(win.getGeValue()),
			Long.toString(win.getHaValue()),
			csvText(win.getWinner() != null ? win.getWinner() : ""),
			win.getRollsUsed() > 0 ? Integer.toString(win.getRollsUsed()) : "")
			+ "\r\n";
	}

	/**
	 * Returns the log with its old header swapped for the current one, or null if it doesn't start
	 * with the old header. Older rows keep their values and just leave the new last column empty.
	 */
	static String upgradeLogHeader(String content)
	{
		return content.startsWith(OLD_LOG_HEADER) ? LOG_HEADER + content.substring(OLD_LOG_HEADER.length()) : null;
	}

	/**
	 * Quotes a text value for CSV. Values starting with a formula character get a leading apostrophe
	 * so spreadsheets show them as text instead of running them as formulas (CSV injection).
	 */
	static String csvText(String value)
	{
		String text = value.replace("\r", " ").replace("\n", " ");
		if (!text.isEmpty() && "=+-@\t".indexOf(text.charAt(0)) >= 0)
		{
			text = "'" + text;
		}
		return '"' + text.replace("\"", "\"\"") + '"';
	}

	private HistoryFile snapshot()
	{
		final HistoryFile file = new HistoryFile();
		file.version = FILE_VERSION;
		file.wins = new ArrayList<>(wins);
		file.allTimeCount = allTimeCount;
		file.allTimeGeValue = allTimeGeValue;
		return file;
	}

	private void save()
	{
		final HistoryFile file = snapshot();
		executor.execute(() -> writeJson(file));
	}

	private void appendToLog(GiveawayWin win)
	{
		synchronized (FILE_LOCK)
		{
			try
			{
				Files.createDirectories(DIRECTORY);
				upgradeLogFileHeader();
				final String text = (Files.exists(LOG_FILE, LinkOption.NOFOLLOW_LINKS) ? "" : LOG_HEADER) + formatLogLine(win);
				// NOFOLLOW_LINKS: never append to some other file that winners.csv was linked to
				Files.write(LOG_FILE, text.getBytes(StandardCharsets.UTF_8),
					StandardOpenOption.CREATE, StandardOpenOption.APPEND, LinkOption.NOFOLLOW_LINKS);
			}
			catch (IOException ex)
			{
				log.warn("Unable to add winner to the giveaway winners log", ex);
			}
		}
	}

	/** One-time upgrade of a log written before the "Rolls used" column, keeping a backup first. */
	private static void upgradeLogFileHeader() throws IOException
	{
		if (!Files.isRegularFile(LOG_FILE, LinkOption.NOFOLLOW_LINKS))
		{
			return;
		}

		final byte[] oldHeader = OLD_LOG_HEADER.getBytes(StandardCharsets.UTF_8);
		final byte[] start = new byte[oldHeader.length];
		int read = 0;
		try (InputStream in = Files.newInputStream(LOG_FILE, LinkOption.NOFOLLOW_LINKS))
		{
			int n;
			while (read < start.length && (n = in.read(start, read, start.length - read)) > 0)
			{
				read += n;
			}
		}
		if (read < start.length || !Arrays.equals(start, oldHeader))
		{
			return;
		}

		final String upgraded = upgradeLogHeader(new String(Files.readAllBytes(LOG_FILE), StandardCharsets.UTF_8));
		if (upgraded == null)
		{
			return;
		}

		final Path backup = DIRECTORY.resolve("winners-backup-" + BACKUP_STAMP.format(ZonedDateTime.now()) + ".csv");
		Files.copy(LOG_FILE, backup, LinkOption.NOFOLLOW_LINKS);
		writeAtomically(LOG_FILE, upgraded);
		log.debug("Added the Rolls used column to the giveaway winners log; backup at {}", backup);
	}

	private HistoryFile read()
	{
		synchronized (FILE_LOCK)
		{
			final HistoryFile empty = new HistoryFile();
			if (!Files.exists(JSON_FILE))
			{
				return empty;
			}

			final HistoryFile file;
			try (Reader reader = Files.newBufferedReader(JSON_FILE, StandardCharsets.UTF_8))
			{
				if (Files.size(JSON_FILE) > MAX_JSON_BYTES)
				{
					throw new IOException("history file is larger than 20 MB");
				}
				file = gson.fromJson(reader, HistoryFile.class);
			}
			catch (IOException | JsonParseException ex)
			{
				// Keep the unreadable file instead of overwriting it, so nothing is silently lost
				final Path backup = DIRECTORY.resolve("winners-unreadable-" + System.currentTimeMillis() + ".json");
				log.warn("Unable to read giveaway history; moving it to {}", backup, ex);
				try
				{
					Files.move(JSON_FILE, backup);
				}
				catch (IOException moveEx)
				{
					log.warn("Unable to move unreadable giveaway history", moveEx);
				}
				return empty;
			}

			if (file == null)
			{
				return empty;
			}

			final List<GiveawayWin> valid = new ArrayList<>();
			if (file.wins != null)
			{
				for (GiveawayWin win : file.wins)
				{
					// The file may have been edited by hand, so clean everything that gets displayed
					final String itemName = win == null ? null : cleanItemName(win.getItemName());
					if (itemName != null)
					{
						win.setItemName(itemName);
						win.setWinner(sanitizeName(win.getWinner()));
						win.setQuantity(Math.max(0, win.getQuantity()));
						valid.add(win);
					}
				}
			}
			file.wins = valid;
			return file;
		}
	}

	private void writeJson(HistoryFile file)
	{
		synchronized (FILE_LOCK)
		{
			try
			{
				Files.createDirectories(DIRECTORY);
				writeAtomically(JSON_FILE, gson.toJson(file));
			}
			catch (IOException ex)
			{
				log.warn("Unable to save giveaway history", ex);
			}
		}
	}

	/** Writes to a temporary file first so a crash mid-write can't leave a half-written file. */
	private static void writeAtomically(Path target, String content) throws IOException
	{
		final Path temp = target.resolveSibling(target.getFileName() + ".tmp");
		Files.write(temp, content.getBytes(StandardCharsets.UTF_8));
		try
		{
			Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		}
		catch (AtomicMoveNotSupportedException ex)
		{
			Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	private static class HistoryFile
	{
		private int version = FILE_VERSION;
		private List<GiveawayWin> wins = new ArrayList<>();
		private int allTimeCount;
		private long allTimeGeValue;

		HistoryFile()
		{
		}
	}
}
