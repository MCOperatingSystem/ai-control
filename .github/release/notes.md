For **Minecraft 1.21.11, 26.1, 26.1.1, 26.1.2, 26.2, 26.3 and 26.4** (Fabric). Each jar is named after the Minecraft version it's for: `ai-control-VERSION+MINECRAFT-fabric.jar`. On MC OS, the launcher installs the right one by itself.

Lets the **Local AI** app on your PC play Minecraft. No setup: if Local AI is installed and has a model picked, the mod finds it.

- **J** starts or stops the AI, **K** opens the node editor (also `/aicontrol` or the settings button in Mod Menu)
- Three modes: the AI **takes over your player**, plays as its **own bot player** next to you (worlds you host), or **watches you and learns** from the points you'd have earned
- Node editor: wire what the AI sees (player stats, crosshair, mobs, blocks, inventory, screen, sounds) into it, wire it to the keys and mouse moves it may use, and wire in reward nodes that give or take points (hit, kill, get hurt, die, break, place, items, eat, heal, XP, new chunk, survive, stand still)
- Every session is logged in `.minecraft/ai-control/sessions/` for self-training

**Requires:** Fabric Loader 0.20.1+, Fabric API, Java 21 (1.21.11) or 25 (26.x), and the MC OS Local AI app.
