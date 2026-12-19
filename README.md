# AI Control

A Fabric mod that lets the **Local AI** app on your PC play Minecraft and learn from points you choose.
For Minecraft 1.21.11 to 26.4.

download at: https://github.com/MCOperatingSystem/ai-control/releases (on MC OS, the launcher installs it for you)

## Use it

1. Install and open Local AI, and pick a model made for playing Minecraft.
2. In game, press **K** (or type `/aicontrol`, or use the settings button in Mod Menu) to open the node editor and pick a mode:
   - **Take over me**: the AI presses your keys and moves your mouse.
   - **Own bot player**: the AI plays as its own player next to you (singleplayer or a world you opened to LAN).
   - **Watch & learn**: you play; the AI watches what you do and learns from the points it would have earned.
     Getting hit still loses points, so it learns to avoid that rather than copying you.
3. Press **J** (or Start in the editor) to start and stop.

There is nothing to set up: the mod finds Local AI by itself.

## The node editor

It works like Audio Nodes. Drag from a node's right dot to another node to wire them, right click a node to remove it
(or its left dot to unplug it), drag the background to move around and scroll to zoom. Only wired nodes count.

- **AI sees** (green, into the AI's *See* port): player stats, crosshair, nearby mobs, blocks around, inventory,
  screen (a small picture, for models that can see images), sounds and chat.
- **AI does** (orange, from the AI's *Do* port): walk, jump, sneak, sprint, turn the mouse, snap to an angle, left
  click (hit, hold to mine), right click (place, use, eat), hotbar slots and chat (talk).
- **Points** (purple, into the AI's *Score* port): hit a mob, kill a mob, get hurt, die, break a block, place a block,
  get items, eat, heal, gain XP, enter a new chunk, stay alive a minute, stand still. Click - and + (or scroll) to set
  how many points each gives or takes; hold Shift for steps of 10.

Settings are saved in `config/ai-control.json`. Every session is written to `.minecraft/ai-control/sessions/` (one JSON
line per step and per reward), so the training data stays even if Local AI missed something.

## How it talks to Local AI

Over `http://127.0.0.1:11450` (or the port in `~/.local/share/mcos-local-ai/bridge.json`):
`GET /v1/status`, `POST /v1/session`, `/v1/act` (play modes), `/v1/observe` (watch mode), `/v1/reward`, `/v1/end`.
Local AI trains a new, empty model for Minecraft from the points. Actions are simple choices without arguments, offered
only for the outputs wired to the AI: `move_forward`, `move_back`, `strafe_left`, `strafe_right` (half a second each),
`jump`, `sneak_on`/`sneak_off`, `sprint_on`/`sprint_off`, `look_left`/`look_right`/`look_up`/`look_down` (15°),
`face_north`/`east`/`south`/`west`/`down`, `attack`, `mine` (hold 1 s), `use`, `use_hold` (1.6 s), `hotbar_1` to
`hotbar_9` and `stop`. In watch mode your own moves are sent as the same choices.

Local AI has one leader (a ready-made model, Qwen) and many small bots (fight, farm, fish, mine, fight with
elytra + mace, minecarts...): the leader reads the chat (the **Chat** input sends it as `chat`) and the bots'
reports and picks which bot plays; `/v1/act` answers with `skill` (the bot now playing, shown on screen when it
changes) and `say`. With the **Chat: talk** output wired (and not in watch mode), the session says `"chat": true`
and `say` is written in chat: as you when the AI took you over, as the bot in bot mode. Commands (`/...`) are
never sent.

Every observation also has `features`: a fixed list of 44 numbers (roughly -1 to 1) for models that start empty
and learn only from points (`features_version` 1). In order: `health`, `food`, `armor`, `air`, `on_ground`, `in_water`, `in_lava`, `on_fire`, `yaw_sin`, `yaw_cos`, `pitch`, `vel_x`, `vel_y`, `vel_z`, `daytime`, `selected_slot`, `holding_item`, `holding_block`, `target_none`, `target_block`, `target_entity`, `target_distance`, `target_hostile`, `hostile_present`, `hostile_dx`, `hostile_dy`, `hostile_dz`, `hostile_distance`, `passive_present`, `passive_dx`, `passive_dy`, `passive_dz`, `passive_distance`, `solid_below`, `solid_feet`, `solid_head`, `solid_front_feet`, `solid_front_head`, `solid_front_below`, `solid_left`, `solid_right`, `solid_behind`, `liquid_front_below`, `light_level`. Mob positions are turned so x is to the right and
z is ahead of where the player looks.

## Build

`./gradlew build` (Java 25) builds a jar per Minecraft version in `versions/*/build/libs/`.

Licence: GNU GPL v3 or later, see LICENSE.
