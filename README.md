# Giveaway Selector

A Runelite plugin for selecting prizes for giveaways from the player's bank.

The plugin does not click, withdraw, trade, type, modify menus, or send gameplay
actions. It only reads the bank item container and shows a visual selector, including
a highlight around the highlighted/winning item.

## ⚠ For free giveaways only ⚠ Just say neigh to gambling!

This plugin is for you to give away **your own items, for free**. It must never be
used for gambling, bets, wagers, staking, dicing, raffles or entries that cost
anything, or "re-roll giveaways" where people tip or pay (in game or with real
money) to have a prize re-drawn.

- Jagex's [Game Rules](https://oldschool.runescape.wiki/w/Code_of_Conduct) on
  **Games of Chance**: *"You must not advertise, organise, promote, or take part
  in any games of chance."*
- Jagex's [Games of Chance & RWT](https://secure.runescape.com/m=news/games-of-chance--rwt?oldschool=1)
  post (13 October 2022) says re-roll giveaways break the **Real World Trading**
  rules, and that giveaways are only acceptable when *"run with good intent,
  simple mechanics and must be freely open to everyone."*

Breaking these rules can get accounts permanently banned. The plugin shows this
notice on first-use and won't run a selection until it has been accepted. You
are responsible for how you use it.

## Features

- Start a roll from the currently open bank.
- Additional choices to "Redraw" (only when a winner genuinely can't claim, never
  for tips or payment) or "Clear" the menu.
- Optional tradeable-only and minimum GE value filters.
- Positioning options for the overlay.
- Bank item square highlight while selecting and after landing on a winner.
- Ability to accept winners and store them to the `winners.csv` for archival purposes.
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

By default the plugin plays in-game sound effects through the game client, so no
game audio is bundled with it:

| Moment | Sound effect ID |
|---|---|
| Scrolling tick | 2581 |
| Really bad prize | 1031 (three times) |
| Bad prize | 2268 |
| Prize | 2115 |
| Rare prize | 6765 |

To use your own sounds, put WAV files in `.runelite/giveaway-selector/sounds/`
(the folder's `README.txt` lists the file names) and enable "Use custom sounds".

To convert an MP3 to WAV:
```
ffmpeg -i my-sound.mp3 -ac 1 -ar 44100 -c:a pcm_s16le prize.wav
```
