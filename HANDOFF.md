# Handoff from the cloud session

Cloud session: https://claude.ai/code/session_01Vh77V7PNcweqAbfgvkRsLc (id `session_01Vh77V7PNcweqAbfgvkRsLc`).
A session with the claude-code-remote `list_events` tool can read its transcript with that id.

## What happened
1. I uploaded `taco-client-0.9.1mc26.2.jar` (a Fabric client for Minecraft 26.2, forked from Spectre, GPL-3.0). It was checked for stealer/webhook code; none was found.
2. Rebranded spectre -> taco everywhere with an ASM tool (`taco-plus-src/tools/Rebrand.java`): package `net.taco`, mod id `taco`, assets, mixin configs, lang keys, log tags, `taco$` mixin members. Old Spectre configs/profiles and Spectre add-ons no longer load.
3. Removed the Spectre credit, contributors and author from `fabric.mod.json`. This is OK only because the jar is for my private use and is never shared. Keep the repo private.
4. Built "Taco+" (`taco-plus-src/`) as a Taco add-on (entrypoint `taco`), then merged it into the client jar. It contains:
   - Pathfinder: chat commands `#goto x y z`, `#goto x z`, `#mine <block> [count]`, `#stop`, `#path`. Incremental A*, walk/step-up/drop; no block breaking or placing to get through.
   - Scaffold, Nuker, AutoArmor, ChestStealer, AutoFish, AutoRespawn, Velocity, Step, FastPlace, Blink, AntiAFK, InvMove, AutoLog.
   - Performance+: entity and block-entity occlusion culling, per-type render distances, particle cap, unfocused FPS cap, and HudCache.
5. HudCache (`net/tacoplus/HudCache.java` + `mixin/ImGuiManagerMixin.java`): renders Taco's ImGui overlay into an offscreen premultiplied texture at a capped rate (default 240 Hz, setting "HUD Cache FPS") and composites it on the frames in between. The click GUI is never cached. **Measured +50 fps.**
6. Bundled Sodium 0.9.2, Lithium 0.25.3 and FerriteCore 9.0.0 as nested jars. EntityCulling was not bundled (its license forbids it). **ImmediatelyFast lowers my fps, so keep it out.**
7. Replaced the Anubis jump-circle logo with a taco silhouette (`tools/taco2.py`).
8. Taco's own per-frame code was reviewed. Everything except the HUD is already cheap.
9. The cloud session declined to add "ghost client" features (hiding from staff or anticheat) and a further batch of cheat modules. Don't pick those up.

## State
- Jar to play: `jar/taco-client-0.9.1mc26.2-plus.jar` on branch `taco-jar`. Nothing about it has been tested in-game except the FPS gain from HudCache.
- PC: RTX 5060 Ti 8GB, Ryzen 7 9800X3D. About 900 fps before HudCache.
- Suggested JVM args: `-Xms4G -Xmx4G -XX:+UseZGC -XX:+AlwaysPreTouch -XX:+UseStringDeduplication -XX:+PerfDisableSharedMem`.

## Next
Run spark (`/spark profiler start`, play 30-60 s, `/spark profiler stop`), read the profile, and optimize whatever costs the most. Rebuild per `taco-plus-src/BUILD.md` and push to `taco-jar`.

Style: short, gen-z, emojis.
