# Taco+ source

Add-on code that is merged into `jar/taco-client-0.9.1mc26.2-plus.jar` (Minecraft 26.2, Fabric, Java 25).

- `src/main/java/net/tacoplus` - addon entrypoint (`TacoPlusAddon`, registered via the `taco` entrypoint), modules, pathfinder, mixins, `HudCache` (renders Taco's ImGui overlay into a cached texture at a capped rate).
- `src/main/resources/tacoplus.mixins.json` - mixin config, listed in the combined jar's `fabric.mod.json`.
- `tools/Rebrand.java` - ASM tool used to rename spectre -> taco in the original jar.
- `tools/taco2.py` - draws `assets/taco/textures/misc/jump_circle_logo*.png`.

There is no Gradle project. It was compiled by hand with JDK 25:

    javac -proc:none --release 25 -cp "<mc 26.2 client.jar + its libraries>:fabric-loader-0.19.3.jar:sponge-mixin-0.17.3+mixin.0.8.7.jar:<extracted taco jar>:<imgui-java-binding + imgui-java-lwjgl3 from the taco jar's META-INF/jars>" -d build $(find src/main/java -name '*.java')

Then the compiled `net/tacoplus` classes and `tacoplus.mixins.json` are copied into the extracted taco jar, and the jar is re-zipped.
The combined jar also nests Sodium 0.9.2, Lithium 0.25.3 and FerriteCore 9.0.0 under `META-INF/jars` (listed in `fabric.mod.json` "jars").
