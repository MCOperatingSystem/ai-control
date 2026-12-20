# AI Control

The link between Minecraft and the **Local AI** app on your PC. The mod itself decides nothing: every tick it
sends Local AI what happens in the game and your keys and mouse, and it presses the keys and moves the mouse Local
AI sends back. For Minecraft 1.21.11 to 26.4.

download at: https://github.com/MCOperatingSystem/ai-control/releases (on MC OS, the launcher installs it for you)

## Use it

1. Install and open Local AI and go to its **Minecraft AI** side (or press **K** in the game, or type `/aicontrol`,
   or use the settings button in Mod Menu: they open it).
2. There, pick a mode and set up the AI in the node editor:
   - **Take over me**: the AI presses your keys and moves your mouse.
   - **Own bot player**: the AI plays as its own player next to you (singleplayer or a world you opened to LAN).
   - **Watch & learn**: you play; the AI learns from what you do and the points that follow.
3. Press Start in Local AI, or **J** in the game, to start and stop.

There is nothing to set up in the game: the mod finds Local AI by itself.

## What it sends and gets

`POST http://127.0.0.1:11450/v2/link` (or the port in `~/.local/share/mcos-local-ai/bridge.json`), once per tick
while Local AI answers (every 3 seconds while it doesn't):

- sent every time: the game version, whether you're in a world (and host it, for a bot), whether a menu is open,
  your keys (`forward`, `back`, `left`, `right`, `jump`, `sneak`, `sprint`, `attack`, `use`), how far you turned
  the mouse, your hotbar slot, J presses, what happened (`hit_entity`, `kill_entity`, `take_damage`, `die`,
  `break_block`, `place_block`, `pick_up_item`, `eat`, `heal`, `gain_xp`, `explore_chunk`, `survive_minute`,
  `stand_still`, with a detail like the mob's name) and, while the AI runs, new chat lines;
- sent only when Local AI asks (`want`): `player`, `looking_at`, `entities`, `blocks`, `inventory`, `screen` (a small
  PNG), `sounds` and `features` (44 numbers for an AI that learns from scratch, see `Observer.FEATURE_NAMES`);
- got back: `control` (`off`, `take_over`, `bot`, `watch`), the keys to hold, mouse turns, clicks, a hotbar slot,
  a line to show on screen and a line to write in chat (as you, or as the bot; never a command).

Points, which senses the AI gets, which keys it may press, the modes and the brains are all in Local AI.

## Build

`./gradlew build` (Java 25) builds a jar per Minecraft version in `versions/*/build/libs/`.

Licence: GNU GPL v3 or later, see LICENSE.
