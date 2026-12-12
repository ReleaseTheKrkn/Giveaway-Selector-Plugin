# Giveaway Selector

A RuneLite Plugin Hub style plugin for visually selecting giveaway prizes from
the player's open bank.

The plugin does not click, withdraw, trade, type, modify menus, or send gameplay
actions. It only reads the bank item container and renders a visual selector plus
a highlight around the currently selected bank item.

## Features

- Start a selection from the currently open bank.
- Re-select from the last captured prize options.
- Optional tradeable-only and minimum GE value filters.
- Center-screen item selector overlay.
- Bank item square highlight while selecting and after landing on a winner.
- Scrolling tick sound plus a prize sound chosen by the winner's GE stack value
  (thresholds and volume are configurable in the plugin's "Sounds" settings).
- Accept a winner (optionally with the winner's name) to save it to the giveaway
  history. Re-rolled results are never saved. The panel shows the latest winners
  and the total value given away.
- Custom sounds: put your own WAV files in `.runelite/giveaway-selector/sounds/`
  and turn on "Use custom sounds".

## Fairness

The winner is drawn first, with every eligible item having exactly the same
chance, using Java's `SecureRandom`. The spinning animation is planned
afterwards to land on that winner, so its speed and length (the "Spin length"
setting) never affect who wins. See `GiveawaySpinPlan.java` and its tests.

## Saved files

Everything is stored locally in `.runelite/giveaway-selector/`. Nothing is sent
over the network.

- `winners.json`: the history the plugin reads back.
- `winners.csv`: the permanent log. One row per accepted winner (date, time, item,
  quantity, GE value, HA value, winner). Opens in Excel or Google Sheets. Clearing
  the list in RuneLite never changes it; only "Delete all winner records" does.
- `sounds/`: custom sound files (see `sounds/README.txt` in that folder).

## Sounds

The built-in sounds are the WAV files in `src/main/resources/com/giveawayselector/`.
The originals live in `sounds/`. To convert an MP3 (for a built-in or custom sound):

```
ffmpeg -i sounds/prize.mp3 -ac 1 -ar 44100 -c:a pcm_s16le src/main/resources/com/giveawayselector/prize.wav
```
