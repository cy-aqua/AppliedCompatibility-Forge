# AppliedCompatibility → Forge 14.23.5.2860 port notes (S3-A baseline)

Upstream: https://github.com/FormlessDragon/AppliedCompatibility (branch `main`, fetched via codeload zip
because `git clone` over https is refused by the network here: "Recv failure: Connection was reset",
while `https://github.com` itself answers 200 through the same proxy).

## What this commit is

The pristine upstream tree, unmodified, plus this note. It is the baseline for the port branch
`cy-aqua/appcompat-forge-port`; no port work has been applied yet.

## Why the port is not a one-line loader swap

`build.gradle` targets the **Cleanroom** loader (`unimined.minecraft { cleanroom { loader "0.6.10-alpha" } }`)
and pulls ~30 compile-time mod APIs from CurseMaven / JitPack / maven.cleanroommc.com.
A Forge 14.23.5.2860 build needs all of the following, in this order:

1. **Loader swap.** `cleanroom { ... }` → `forge { ... }` (unimined DSL), drop
   `crl.dev.mixin`, the GTCEu `srg2mcp` mapping prep and the `GradleStart.*` system properties;
   Forge uses `net.minecraftforge.gradle.GradleStart.srg.srg-mcp` like Supergiant-Forge does.
2. **Mixin loader.** Cleanroom ships Mixin inside the loader; on Forge 1.12 that role belongs to
   **MixinBooter**. Consequence measured in Supergiant-Forge (S2.5-A): MixinBooter 10.7 bundles
   ASM 9.0, which rejects `compatibilityLevel: JAVA_21`; either upgrade to MixinBooter 12.7+ or put
   ASM ≥ 9.5 ahead of it on the launch classpath (verified working there).
3. **GameFixerUpper.** The S2.5 instance already runs GameFixerUpper; nothing to add in the mod,
   but the mod must not assume Cleanroom's optional-interface stripping.
4. **AE2 API.** Replace `modImplementation("com.github.FormlessDragon:Applied-Energistics-2-Supergiant:v1.1.0:dev")`
   with `compileOnly files("D:/project/Applied-Rediscovered-Work/Supergiant-Forge/build/libs/AppliedEnergistics2-Supergiant-1.1.3+70d589ef5-all.jar")`
   so the API surface matches the jar that will actually run (that jar already carries
   `appeng.api.*` plus the relocated `ae2.shadow.fastutil`).
5. **fastutil.** If any ported class references `it.unimi.dsi.fastutil`, compile against the same
   relocated package the runtime provides (`ae2.shadow.fastutil`) or add the same shadow
   `relocate 'it.unimi.dsi.fastutil', 'ae2.shadow.fastutil'` rule; mixing the two namespaces is the
   signature-mismatch trap called out in the task.
6. **Dependency availability.** ~30 `curse.maven:`/JitPack artifacts must resolve. With
   `maven.neoforged.net` timing out and only the Supergiant-Forge portion of
   `D:\project\Applied-Rediscovered-Work\.gradle` cached, an offline build cannot compile them;
   a first build needs working network to the CurseMaven/JitPack hosts.

## Next steps (in order)

1. `git checkout -b cy-aqua/appcompat-forge-port` (done by this commit) and swap the loader block.
2. Bind the AE2 API to the shadow jar (step 4) and try `gradlew compileJava --offline` to discover the
   real API deltas of the Forge/Cleanroom split (each delta is a small, local edit).
3. Add the fastutil relocation only if step 2 shows fastutil references.
4. Build the Forge jar, drop it next to Supergiant + GTCEu + `gtlitecore-1.0.0.jar` in
   `gtlite-minimal-test/diagnostic-no-LiteCore-java21/mods`, and check that
   `Missing appeng.api.networking.crafting.ICraftingProvider` no longer appears.
