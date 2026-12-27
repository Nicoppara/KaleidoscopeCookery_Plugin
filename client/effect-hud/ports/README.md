# Client version builds

Run the Gradle task `:client:effect-hud:clientMatrix` with JDK 25 and Python 3.11+ with requests. Set `-Ppython=py` on Windows if needed. With a prebuilt 26.2 Fabric jar and the existing Loom dependency cache you can run `py -X utf8 client/effect-hud/ports/matrix.py` directly.

The scripts keep Mojang clients, mappings and probe worlds under build/ports. Only client classes and mod assets are shipped. The loader-specific archives and complete archive go to build/distributions in the effect-hud project. The Fabric 26.2 artifact comes from the main Loom source set. All other builds reuse its Java gameplay code through sources.py and adapt.py. Update the version list in inputs.py when the server support range changes. Keep the Forge 1.21.2 exclusion until an official build exists.

Each game version is compiled against its own client. The source adapter reads the play payload index from the protocol registration order. New clients use the standard Bukkit plugin message channels. No batch renderer capabilities are advertised. Fabric 1.21.x bytecode and mixin selectors use intermediary names. Forge uses the official-name runtime of current builds and lowcodefml with manifest mixins. NeoForge uses a Java entry point and TOML mixins. Neither requires Fabric API.

Probe.java loads the mixin targets with Fabric Knot without opening a game window. The shared official-name code is tested in a temporary Fabric harness. This does not exercise FML discovery, loader patches, login, HUD layout or server interaction. Links.java checks game member references in the portable builds. The Fabric 26.2 build uses injected API methods and is probed with Fabric API instead. Run release.py to validate metadata and assemble archives after successful probes.
