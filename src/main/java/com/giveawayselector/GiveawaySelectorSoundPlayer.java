package com.giveawayselector;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.gameval.SoundEffectID;
import net.runelite.client.audio.AudioPlayer;
import net.runelite.client.callback.ClientThread;

/**
 * Plays the giveaway sounds. By default these are in-game sound effects played by the game client,
 * so no game audio is bundled with the plugin. With custom sounds turned on, WAV files from
 * {@link #CUSTOM_SOUND_DIRECTORY} replace the game sounds they are named after and are played with
 * RuneLite's {@link AudioPlayer}.
 */
@Slf4j
@Singleton
class GiveawaySelectorSoundPlayer
{
	enum Sound
	{
		SCROLLING("scrolling.wav", SoundEffectID.PICK, 1, 0),
		// The quiz "wrong answer" sound (0.3 s long) three times, each finishing before the next,
		// with a short pause in between
		REALLY_BAD_PRIZE("really_bad_prize.wav", SoundEffectID._100_QUESTION_WRONG, 3, 450),
		BAD_PRIZE("bad_prize.wav", SoundEffectID.INTERFACE_WRONG, 1, 0),
		PRIZE("prize.wav", SoundEffectID.COINS, 1, 0),
		RARE_PRIZE("rare_prize.wav", SoundEffectID.SOTN_MUSPAH_UNIQUE_LOOT_02, 1, 0);

		private final String customFileName;
		private final int gameSoundId;
		/** How many times the game sound plays; custom sounds always play once. */
		private final int gameSoundRepeats;
		/** Time from the start of one repeat to the start of the next. */
		private final long repeatIntervalMs;

		Sound(String customFileName, int gameSoundId, int gameSoundRepeats, long repeatIntervalMs)
		{
			this.customFileName = customFileName;
			this.gameSoundId = gameSoundId;
			this.gameSoundRepeats = gameSoundRepeats;
			this.repeatIntervalMs = repeatIntervalMs;
		}
	}

	static final Path CUSTOM_SOUND_DIRECTORY = GiveawayHistory.DIRECTORY.resolve("sounds");
	/** Custom sounds are held in memory, so refuse very large files. */
	private static final long MAX_CUSTOM_SOUND_BYTES = 10L * 1024 * 1024;
	/** The game's loudest sound effect volume. */
	private static final int MAX_GAME_VOLUME = 127;

	private final Client client;
	private final ClientThread clientThread;
	private final AudioPlayer audioPlayer;
	private final ScheduledExecutorService executor;

	/** Loaded custom sound files; any sound missing here is played by the game. */
	private final Map<Sound, byte[]> customSounds = new EnumMap<>(Sound.class);
	/** Pending repeats of game sounds, cancelled when sounds are stopped. */
	private final List<ScheduledFuture<?>> pendingRepeats = new ArrayList<>();
	/** Bumped by every load and unload, so a slow load can tell it has been superseded. */
	private int generation;

	@Inject
	GiveawaySelectorSoundPlayer(Client client, ClientThread clientThread, AudioPlayer audioPlayer,
		ScheduledExecutorService executor)
	{
		this.client = client;
		this.clientThread = clientThread;
		this.audioPlayer = audioPlayer;
		this.executor = executor;
	}

	/**
	 * Loads the custom sound files if {@code useCustom} is set, replacing any already loaded, or
	 * forgets them otherwise. Reads files, so call this off the client and Swing threads.
	 */
	void load(boolean useCustom)
	{
		final int loadGeneration;
		synchronized (this)
		{
			loadGeneration = ++generation;
		}

		final Map<Sound, byte[]> loaded = new EnumMap<>(Sound.class);
		if (useCustom)
		{
			for (Sound sound : Sound.values())
			{
				final byte[] data = readCustomSound(sound);
				if (data != null)
				{
					loaded.put(sound, data);
				}
			}
		}

		synchronized (this)
		{
			if (loadGeneration == generation)
			{
				customSounds.clear();
				customSounds.putAll(loaded);
			}
		}
	}

	synchronized void unload()
	{
		generation++;
		cancelRepeats();
		customSounds.clear();
	}

	synchronized void play(Sound sound, int volumePercent)
	{
		if (volumePercent <= 0)
		{
			return;
		}

		final byte[] custom = customSounds.get(sound);
		if (custom != null)
		{
			// Opening an audio line can block briefly, so keep it off the client and Swing threads
			final float gainDb = (float) (20.0 * Math.log10(Math.min(100, volumePercent) / 100.0));
			executor.execute(() -> playCustom(sound, custom, gainDb, volumePercent));
			return;
		}

		playGameSound(sound, volumePercent);
	}

	private void playGameSound(Sound sound, int volumePercent)
	{
		final int gameVolume = Math.min(100, volumePercent) * MAX_GAME_VOLUME / 100;
		final Runnable playOnce = () -> clientThread.invoke(() -> client.playSoundEffect(sound.gameSoundId, gameVolume));
		playOnce.run();

		synchronized (this)
		{
			pendingRepeats.removeIf(Future::isDone);
			for (int i = 1; i < sound.gameSoundRepeats; i++)
			{
				pendingRepeats.add(executor.schedule(playOnce, i * sound.repeatIntervalMs, TimeUnit.MILLISECONDS));
			}
		}
	}

	private void playCustom(Sound sound, byte[] data, float gainDb, int volumePercent)
	{
		try
		{
			audioPlayer.play(new ByteArrayInputStream(data), gainDb);
		}
		catch (Exception ex)
		{
			// Unplayable file: use the game sound from now on, and for this play
			log.warn("Unable to play custom giveaway sound {}; using the game sound", sound.customFileName, ex);
			synchronized (this)
			{
				customSounds.remove(sound, data);
			}
			playGameSound(sound, volumePercent);
		}
	}

	/**
	 * Cancels game sound repeats that haven't played yet. Sounds that have already started play to
	 * the end; the game sounds are short, and RuneLite's audio player can't stop a sound early.
	 */
	synchronized void stopAll()
	{
		cancelRepeats();
	}

	private void cancelRepeats()
	{
		pendingRepeats.forEach(future -> future.cancel(false));
		pendingRepeats.clear();
	}

	private static byte[] readCustomSound(Sound sound)
	{
		final Path file = CUSTOM_SOUND_DIRECTORY.resolve(sound.customFileName);
		// NOFOLLOW_LINKS: only read real files inside the plugin's folder
		if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS))
		{
			return null;
		}

		try
		{
			if (Files.size(file) > MAX_CUSTOM_SOUND_BYTES)
			{
				log.warn("Custom giveaway sound {} is larger than 10 MB; using the game sound", file);
				return null;
			}

			try (InputStream in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS))
			{
				return in.readAllBytes();
			}
		}
		catch (IOException ex)
		{
			log.warn("Unable to read custom giveaway sound {}; using the game sound", file, ex);
			return null;
		}
	}

	/** Creates the custom sounds folder with a short note explaining which file names are used. */
	static void createCustomSoundDirectory()
	{
		try
		{
			Files.createDirectories(CUSTOM_SOUND_DIRECTORY);
			final Path readme = CUSTOM_SOUND_DIRECTORY.resolve("README.txt");
			if (!Files.exists(readme))
			{
				final StringBuilder text = new StringBuilder("Put your own WAV files here and turn on \"Use custom sounds\""
					+ " in the Giveaway Selector settings.\nUse these exact names (any missing file uses the in-game sound):\n\n");
				for (Sound sound : Sound.values())
				{
					text.append("  ").append(sound.customFileName).append('\n');
				}
				text.append("\nOnly WAV files work (16-bit PCM is the safest). Files over 10 MB are ignored.\n"
					+ "To reload after changing files, turn \"Use custom sounds\" off and on again.\n");
				Files.write(readme, text.toString().getBytes(StandardCharsets.UTF_8));
			}
		}
		catch (IOException ex)
		{
			log.warn("Unable to create custom giveaway sound folder", ex);
		}
	}
}
