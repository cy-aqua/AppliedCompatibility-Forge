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

## S3-A prune round (this commit)

Pruned to the minimal bridge set the pack needs:

- removed bridges: buildinggadgets, enderioae, jecharacters, mmce, mmceaddons,
  moremekasuitmodules, packagedauto, pneumaticcraft
- removed mixin packages: aquaacrobatics, buildinggadgets, congregamystica, crt,
  enderioae, mmce, mmceaddons, moremekasuitmodules, packagedauto, packagingprovider,
  pneumaticcraft, recipehandler
- kept: bridge/{ae,gtceu}, mixins/{gtceu,mc}, appcompat_at.cfg, appcompat.mixin.json

`gradle/scripts/dependencies.gradle` now binds only local files:

    Supergiant-Forge/build/libs/AppliedEnergistics2-Supergiant-1.1.3+70d589ef5-all.jar
    gtlite-minimal-test/mods/{gregtech-...,HadEnoughItems-...,theoneprobe-...,
                               CodeChickenLib-...,modularui-...,!mixinbooter-10.7}.jar

Remaining port work (blocked this round):

1. `build.gradle` still declares `unimined` in the `plugins {}` block. Offline that fails on the
   plugin *marker* (`xyz.wagyourtail.unimined.gradle.plugin:1.4.36-kappa`) even though the module
   itself is cached. Fix: drop it from `plugins {}`, and after the file's `import` lines add
       buildscript { dependencies { classpath 'xyz.wagyourtail.unimined:unimined:1.4.36-kappa' } }
       apply plugin: 'xyz.wagyourtail.unimined'
   (the import block must stay first, which is what broke my in-place attempt).
2. Then replace `cleanroom { ... }` with `forge { }`, delete `crl.dev.mixin` and the GTCEu
   `srg2mcp` mapping-prep plumbing, and point the AT/mixin wiring at MixinBooter.
3. Compile iteratively: the pruned tree still contains 314 java files; expect API deltas where the
   Cleanroom AE2 API differs from the shadow jar's `appeng.api.*`.
## S3-A offline plugin loading, what actually blocks it

Applying unimined from cached jars works up to `apply plugin`; the plugin then loads its own
dependency chain and each missing class aborts evaluation. Confirmed chain so far, each one a
separate jar that is either absent from both caches or present without resolvable metadata:

    io/github/oshai/kotlinlogging/KotlinLogging
    com/github/javakeyring/PasswordAccessException
    net/raphimc/minecraftauth/MinecraftAuth
    net/lenni0451/commons/httpclient/exceptions/HttpRequestException

The first three were satisfied from the caches by adding them to the buildscript classpath; the
`net.lenni0451` family keeps growing, and neither `C:\Users\25102\.gradle` nor
`D:\project\Applied-Rediscovered-Work\.gradle` holds the full set.

Two ways out, in order of preference:

1. **Switch this project to the NeoGradle `moddev` plugin** the way Supergiant-Forge does
   (`gradle/scripts/*.gradle` + `enable { forgeVersion = '1.12.2-14.23.5.2860' }`). That plugin's
   dependency tree is fully cached and builds offline today, which removes unimined from the
   equation entirely.
2. One online resolution (`gradlew --refresh-dependencies` without `--offline`) so Gradle caches
   unimined's POM and its whole transitive set; afterwards the build is offline-capable again.

Either way the remaining work after that is unchanged: forge DSL (already written), dropping
`crl.dev.mixin` / `prepareGtceuDevMappings` (done), then iterating real compile errors against
`appeng.api.*` from the relocated Supergiant shadow jar.