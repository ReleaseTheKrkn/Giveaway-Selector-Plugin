package com.giveawayselector;

import java.io.BufferedInputStream;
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
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.FloatControl;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.gameval.SoundEffectID;
import net.runelite.client.callback.ClientThread;

/**
 * Plays the giveaway sounds. By default these are in-game sound effects played by the game client,
 * so no game audio is bundled with the plugin. With custom sounds turned on, WAV files from
 * {@link #CUSTOM_SOUND_DIRECTORY} replace the game sounds they are named after.
 */
@Slf4j
@Singleton
class GiveawaySelectorSoundPlayer
{
	enum Sound
	{
		// Ticks come every 70-95 ms. Restarting a single clip that often drops ticks (about 1 in 4 on
		// Linux), so custom ticks rotate through several copies, each finished before it is used again.
		SCROLLING("scrolling.wav", SoundEffectID.PICK, 1, 0, 4),
		// The quiz "wrong answer" sound (0.3 s long) three times, each finishing before the next,
		// with a short pause in between
		REALLY_BAD_PRIZE("really_bad_prize.wav", SoundEffectID._100_QUESTION_WRONG, 3, 450, 1),
		BAD_PRIZE("bad_prize.wav", SoundEffectID.INTERFACE_WRONG, 1, 0, 1),
		PRIZE("prize.wav", SoundEffectID.COINS, 1, 0, 1),
		RARE_PRIZE("rare_prize.wav", SoundEffectID.SOTN_MUSPAH_UNIQUE_LOOT_02, 1, 0, 1);

		private final String customFileName;
		private final int gameSoundId;
		/** How many times the game sound plays; custom sounds always play once. */
		private final int gameSoundRepeats;
		/** Time from the start of one repeat to the start of the next. */
		private final long repeatIntervalMs;
		private final int copies;

		Sound(String customFileName, int gameSoundId, int gameSoundRepeats, long repeatIntervalMs, int copies)
		{
			this.customFileName = customFileName;
			this.gameSoundId = gameSoundId;
			this.gameSoundRepeats = gameSoundRepeats;
			this.repeatIntervalMs = repeatIntervalMs;
			this.copies = copies;
		}
	}

	static final Path CUSTOM_SOUND_DIRECTORY = GiveawayHistory.DIRECTORY.resolve("sounds");
	/** Clips are held fully in memory, so refuse very large custom files. */
	private static final long MAX_CUSTOM_SOUND_BYTES = 10L * 1024 * 1024;
	/** The game's loudest sound effect volume. */
	private static final int MAX_GAME_VOLUME = 127;

	private final Client client;
	private final ClientThread clientThread;
	private final ScheduledExecutorService executor;
	/** Pending repeats of game sounds, cancelled when sounds are stopped. */
	private final List<ScheduledFuture<?>> pendingRepeats = new ArrayList<>();

	/** Loaded custom sounds; any sound missing here is played by the game. */
	private final Map<Sound, Clip[]> customClips = new EnumMap<>(Sound.class);
	/** Which copy of each custom sound plays next. */
	private final int[] nextCopy = new int[Sound.values().length];
	/** Bumped by every load and unload, so a slow load can tell it has been superseded. */
	private int generation;

	@Inject
	GiveawaySelectorSoundPlayer(Client client, ClientThread clientThread, ScheduledExecutorService executor)
	{
		this.client = client;
		this.clientThread = clientThread;
		this.executor = executor;
	}

	/**
	 * Loads the custom sounds if {@code useCustom} is set, replacing any already loaded, or unloads
	 * them otherwise. Reading files and opening audio lines can be slow, so call this off the client
	 * and Swing threads.
	 */
	void load(boolean useCustom)
	{
		final int loadGeneration;
		synchronized (this)
		{
			loadGeneration = ++generation;
		}

		final Map<Sound, Clip[]> loaded = new EnumMap<>(Sound.class);
		if (useCustom)
		{
			for (Sound sound : Sound.values())
			{
				final Clip[] copies = openCopies(sound, readCustomSound(sound));
				if (copies != null)
				{
					loaded.put(sound, copies);
				}
			}
		}

		synchronized (this)
		{
			if (loadGeneration != generation)
			{
				// unloaded or reloaded while this load was running
				loaded.values().forEach(GiveawaySelectorSoundPlayer::close);
				return;
			}
			closeAll();
			customClips.putAll(loaded);
		}
	}

	synchronized void unload()
	{
		generation++;
		cancelRepeats();
		closeAll();
	}

	private void cancelRepeats()
	{
		pendingRepeats.forEach(future -> future.cancel(false));
		pendingRepeats.clear();
	}

	private void closeAll()
	{
		customClips.values().forEach(GiveawaySelectorSoundPlayer::close);
		customClips.clear();
	}

	private static void close(Clip[] copies)
	{
		for (Clip clip : copies)
		{
			clip.stop();
			clip.close();
		}
	}

	synchronized void play(Sound sound, int volumePercent)
	{
		if (volumePercent <= 0)
		{
			return;
		}

		final Clip[] copies = customClips.get(sound);
		if (copies == null)
		{
			final int gameVolume = Math.min(100, volumePercent) * MAX_GAME_VOLUME / 100;
			final Runnable playOnce = () -> clientThread.invoke(() -> client.playSoundEffect(sound.gameSoundId, gameVolume));
			playOnce.run();
			pendingRepeats.removeIf(Future::isDone);
			for (int i = 1; i < sound.gameSoundRepeats; i++)
			{
				pendingRepeats.add(executor.schedule(playOnce, i * sound.repeatIntervalMs, TimeUnit.MILLISECONDS));
			}
			return;
		}

		final Clip clip = copies[nextCopy[sound.ordinal()]++ % copies.length];
		if (clip.isActive())
		{
			// Only happens with a long custom tick sound, or when a prize sound is replayed
			clip.stop();
		}
		clip.setFramePosition(0);
		applyVolume(clip, volumePercent);
		clip.start();
	}

	/** Stops a custom sound. Game sound effects are short and finish on their own. */
	synchronized void stop(Sound sound)
	{
		final Clip[] copies = customClips.get(sound);
		if (copies != null)
		{
			for (Clip clip : copies)
			{
				clip.stop();
			}
		}
	}

	synchronized void stopAll()
	{
		cancelRepeats();
		for (Sound sound : customClips.keySet())
		{
			stop(sound);
		}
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

	/** Opens {@link Sound#copies} clips of the sound, or returns null if it can't be played. */
	private static Clip[] openCopies(Sound sound, byte[] data)
	{
		if (data == null)
		{
			return null;
		}

		final Clip[] copies = new Clip[sound.copies];
		int opened = 0;
		try
		{
			for (; opened < copies.length; opened++)
			{
				copies[opened] = openClip(new ByteArrayInputStream(data));
			}
			return copies;
		}
		catch (Exception ex)
		{
			log.warn("Unable to load custom giveaway sound {}; using the game sound", sound.customFileName, ex);
			for (int i = 0; i < opened; i++)
			{
				copies[i].close();
			}
			return null;
		}
	}

	private static Clip openClip(InputStream in) throws Exception
	{
		try (AudioInputStream source = AudioSystem.getAudioInputStream(new BufferedInputStream(in));
			AudioInputStream pcm = toPlayableFormat(source))
		{
			final Clip clip = AudioSystem.getClip();
			clip.open(pcm);
			return clip;
		}
	}

	/** Converts WAVs such as 24-bit or floating point ones to 16-bit PCM, which every audio device accepts. */
	private static AudioInputStream toPlayableFormat(AudioInputStream source)
	{
		final AudioFormat format = source.getFormat();
		if (format.getEncoding() == AudioFormat.Encoding.PCM_SIGNED && format.getSampleSizeInBits() == 16)
		{
			return source;
		}

		final AudioFormat target = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, format.getSampleRate(), 16,
			format.getChannels(), format.getChannels() * 2, format.getSampleRate(), false);
		return AudioSystem.getAudioInputStream(target, source);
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
				text.append("\nOnly WAV files work. Files over 10 MB are ignored.\n"
					+ "To reload after changing files, turn \"Use custom sounds\" off and on again.\n");
				Files.write(readme, text.toString().getBytes(StandardCharsets.UTF_8));
			}
		}
		catch (IOException ex)
		{
			log.warn("Unable to create custom giveaway sound folder", ex);
		}
	}

	private static void applyVolume(Clip clip, int volumePercent)
	{
		if (!clip.isControlSupported(FloatControl.Type.MASTER_GAIN))
		{
			return;
		}

		final FloatControl gain = (FloatControl) clip.getControl(FloatControl.Type.MASTER_GAIN);
		final float db = (float) (20.0 * Math.log10(Math.min(100, volumePercent) / 100.0));
		gain.setValue(Math.max(gain.getMinimum(), Math.min(gain.getMaximum(), db)));
	}
}
