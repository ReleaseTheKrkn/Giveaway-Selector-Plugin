package com.giveawayselector;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Map;
import javax.inject.Singleton;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.FloatControl;
import lombok.extern.slf4j.Slf4j;

/**
 * Plays the bundled WAV sounds using preloaded {@link Clip}s. Clips play asynchronously,
 * so no threads are created per sound and callers are never blocked.
 */
@Slf4j
@Singleton
class GiveawaySelectorSoundPlayer
{
	enum Sound
	{
		// Ticks come every 70-95 ms. Restarting a single clip that often drops ticks (about 1 in 4 on
		// Linux), so ticks rotate through several copies, each finished before it is used again.
		SCROLLING("scrolling.wav", 4),
		REALLY_BAD_PRIZE("really_bad_prize.wav", 1),
		BAD_PRIZE("bad_prize.wav", 1),
		PRIZE("prize.wav", 1),
		RARE_PRIZE("rare_prize.wav", 1);

		private final String resource;
		private final int copies;

		Sound(String resource, int copies)
		{
			this.resource = resource;
			this.copies = copies;
		}
	}

	static final Path CUSTOM_SOUND_DIRECTORY = GiveawayHistory.DIRECTORY.resolve("sounds");
	/** Clips are held fully in memory, so refuse very large custom files. */
	private static final long MAX_CUSTOM_SOUND_BYTES = 10L * 1024 * 1024;

	private final Map<Sound, Clip[]> clips = new EnumMap<>(Sound.class);
	/** Which copy of each sound plays next. */
	private final int[] nextCopy = new int[Sound.values().length];
	/** Bumped by every load and unload, so a slow load can tell it has been superseded. */
	private int generation;

	/**
	 * Loads all sounds, replacing any already loaded. With {@code useCustom}, WAV files in
	 * {@link #CUSTOM_SOUND_DIRECTORY} replace the built-in sounds they are named after.
	 * Opening audio lines can be slow, so call this off the client and Swing threads.
	 */
	void load(boolean useCustom)
	{
		final int loadGeneration;
		synchronized (this)
		{
			loadGeneration = ++generation;
		}

		final Map<Sound, Clip[]> loaded = new EnumMap<>(Sound.class);
		for (Sound sound : Sound.values())
		{
			Clip[] copies = useCustom ? openCopies(sound, readCustomSound(sound), true) : null;
			if (copies == null)
			{
				copies = openCopies(sound, readBundledSound(sound), false);
			}
			if (copies != null)
			{
				loaded.put(sound, copies);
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
			clips.putAll(loaded);
		}
	}

	synchronized void unload()
	{
		generation++;
		closeAll();
	}

	private void closeAll()
	{
		clips.values().forEach(GiveawaySelectorSoundPlayer::close);
		clips.clear();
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
		final Clip[] copies = clips.get(sound);
		if (copies == null || volumePercent <= 0)
		{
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

	synchronized void stop(Sound sound)
	{
		final Clip[] copies = clips.get(sound);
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
		for (Sound sound : clips.keySet())
		{
			stop(sound);
		}
	}

	private static byte[] readBundledSound(Sound sound)
	{
		try (InputStream in = GiveawaySelectorSoundPlayer.class.getResourceAsStream(sound.resource))
		{
			if (in == null)
			{
				log.warn("Giveaway selector sound resource not found: {}", sound.resource);
				return null;
			}
			return in.readAllBytes();
		}
		catch (IOException ex)
		{
			log.warn("Unable to read giveaway selector sound {}", sound.resource, ex);
			return null;
		}
	}

	private static byte[] readCustomSound(Sound sound)
	{
		final Path file = CUSTOM_SOUND_DIRECTORY.resolve(sound.resource);
		// NOFOLLOW_LINKS: only read real files inside the plugin's folder
		if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS))
		{
			return null;
		}

		try
		{
			if (Files.size(file) > MAX_CUSTOM_SOUND_BYTES)
			{
				log.warn("Custom giveaway sound {} is larger than 10 MB; using the built-in sound", file);
				return null;
			}

			try (InputStream in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS))
			{
				return in.readAllBytes();
			}
		}
		catch (IOException ex)
		{
			log.warn("Unable to read custom giveaway sound {}; using the built-in sound", file, ex);
			return null;
		}
	}

	/** Opens {@link Sound#copies} clips of the sound, or returns null if it can't be played. */
	private static Clip[] openCopies(Sound sound, byte[] data, boolean custom)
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
			log.warn("Unable to load {}giveaway sound {}", custom ? "custom " : "", sound.resource, ex);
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
					+ " in the Giveaway Selector settings.\nUse these exact names (any missing file uses the built-in sound):\n\n");
				for (Sound sound : Sound.values())
				{
					text.append("  ").append(sound.resource).append('\n');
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
