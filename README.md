# Giveaway Selector

A Runelite plugin for selecting prizes for giveaways from the player's bank.

The plugin does not click, withdraw, trade, type, modify menus, or send gameplay
actions. It only reads the bank item container and shows a visual selector, including
a highlight around the highlighted/winning item.

## Features 

- Start a roll from the currently open bank.
- Additional choices to "Re-roll" or "Clear" the menu.
- Optional tradeable-only and minimum GE value filters.
- Positioning options for the overlay.
- Bank item square highlight while selecting and after landing on a winner.
- Ability to accept and archive winners to keep track of giveaway values for
  archival purposes.
- Customizable sounds for varying prize values
  (put your own WAV files in `.runelite/giveaway-selector/sounds/`
  and enable "Use custom sounds".)

## Roll Chances

The winner is drawn first, with every eligible item having exactly the same
chance, using Java's `SecureRandom`. The spinning animation is planned
afterwards to land on that winner so its speed and length (the "Spin length"
setting) will never affect who wins. See `GiveawaySpinPlan.java` and its tests.

## Files In Use

Everything is stored locally in `.runelite/giveaway-selector/`. Nothing is sent
over the network.

- `winners.json`: the history the plugin reads back.
- `winners.csv`: the permanent log. One row per accepted winner (date, time, item,
  quantity, GE value, HA value, winner). Opens in Excel or Google Sheets for easier management.
  Clearing the list in Runelite doesn't affect this; only the "Delete all winner records" button does.
- `sounds/`: custom sound files (see `sounds/README.txt` in that folder).

## Sounds

The built-in sounds are the WAV files in `src/main/resources/com/giveawayselector/`.
The originals live in `sounds/`.

To convert an MP3 (for a built-in or custom sound):
```
ffmpeg -i sounds/prize.mp3 -ac 1 -ar 44100 -c:a pcm_s16le src/main/resources/com/giveawayselector/prize.wav
```
