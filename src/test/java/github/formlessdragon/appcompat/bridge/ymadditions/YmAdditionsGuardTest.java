package github.formlessdragon.appcompat.bridge.ymadditions;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import github.formlessdragon.appcompat.AppCompatLoadingPlugin;
import github.formlessdragon.appcompat.AppCompatMixinDecisions;
import github.formlessdragon.appcompat.AppCompatYmAdditionsMixinLoader;
import github.formlessdragon.appcompat.asm.YmAdditionsBootstrapCompat;
import github.formlessdragon.appcompat.asm.YmAdditionsClassVersionTransformer;
import github.formlessdragon.appcompat.mixin.ymadditions.YmAdditionsMixinPlugin;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import sun.misc.Unsafe;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Offline regression tests for the optional {@code ymadditions} guard mixins and gating plugin.
 */
class YmAdditionsGuardTest {

    @AfterEach
    void resetOverrides() {
        YmAdditionsMixinPlugin.setModLoadedSupplierForTesting(null);
        YmAdditionsGuardHelper.setResolverOverrideForTesting(null);
    }

    @Test
    void pluginAndLateLoaderRespectYmAdditionsPresenceAndAbsence() {
        final YmAdditionsMixinPlugin plugin = new YmAdditionsMixinPlugin();
        final AppCompatYmAdditionsMixinLoader loader = new AppCompatYmAdditionsMixinLoader();

        assertEquals(1, loader.getMixinConfigs().size());
        assertEquals("appcompat.ymadditions.mixin.json", loader.getMixinConfigs().get(0));

        // Absent: nothing queued, nothing applied.
        YmAdditionsMixinPlugin.setModLoadedSupplierForTesting(() -> false);
        assertFalse(YmAdditionsMixinPlugin.isYmAdditionsLoaded());
        assertFalse(loader.shouldMixinConfigQueue("appcompat.ymadditions.mixin.json"));
        assertFalse(plugin.shouldApplyMixin(
            "com.xinyihl.ymadditions.common.title.TileNetworkHub",
            "github.formlessdragon.appcompat.mixin.ymadditions.MixinTileNetworkHub"
        ));
        assertFalse(plugin.shouldApplyMixin(
            "com.xinyihl.ymadditions.client.gui.GuiNetworkHubCore",
            "github.formlessdragon.appcompat.mixin.ymadditions.MixinGuiNetworkHubCore"
        ));

        // Present: config queued and mixins enabled.
        YmAdditionsMixinPlugin.setModLoadedSupplierForTesting(() -> true);
        assertTrue(YmAdditionsMixinPlugin.isYmAdditionsLoaded());
        assertTrue(loader.shouldMixinConfigQueue("appcompat.ymadditions.mixin.json"));
        assertFalse(loader.shouldMixinConfigQueue("appcompat.other.mixin.json"));
        assertTrue(plugin.shouldApplyMixin(
            "com.xinyihl.ymadditions.common.title.TileNetworkHub",
            "github.formlessdragon.appcompat.mixin.ymadditions.MixinTileNetworkHub"
        ));
        assertTrue(plugin.shouldApplyMixin(
            "com.xinyihl.ymadditions.client.gui.GuiNetworkHubCore",
            "github.formlessdragon.appcompat.mixin.ymadditions.MixinGuiNetworkHubCore"
        ));

        // Outside Forge runtime, default Loader lookup safely returns false instead of throwing.
        YmAdditionsMixinPlugin.setModLoadedSupplierForTesting(null);
        assertFalse(YmAdditionsMixinPlugin.isYmAdditionsLoaded());
        assertFalse(AppCompatMixinDecisions.shouldApply("ymadditions.MixinTileNetworkHub"));
    }

    @Test
    void mixinConfigJsonIsOptionalAndSeparatesClientMixin() throws Exception {
        try (InputStream is = YmAdditionsGuardTest.class.getClassLoader()
            .getResourceAsStream("appcompat.ymadditions.mixin.json")) {
            assertTrue(is != null, "appcompat.ymadditions.mixin.json must be on classpath");
            final JsonObject root = new JsonParser()
                .parse(new InputStreamReader(is, StandardCharsets.UTF_8))
                .getAsJsonObject();
            assertFalse(root.get("required").getAsBoolean(), "Optional YMA mixin config must set required=false");
            assertEquals("github.formlessdragon.appcompat.mixin.ymadditions", root.get("package").getAsString());
            assertEquals(
                "github.formlessdragon.appcompat.mixin.ymadditions.YmAdditionsMixinPlugin",
                root.get("plugin").getAsString()
            );
            final JsonArray mixins = root.getAsJsonArray("mixins");
            assertEquals(1, mixins.size());
            assertEquals("MixinTileNetworkHub", mixins.get(0).getAsString());
            final JsonArray client = root.getAsJsonArray("client");
            assertEquals(1, client.size());
            assertEquals("MixinGuiNetworkHubCore", client.get(0).getAsString());
        }
    }

    @Test
    void getLoadedTileEntityGuardsNullWorldUnloadedChunkAndReturnsLoadedTile() throws Exception {
        final BlockPos pos = new BlockPos(10, 64, -20);
        assertNull(YmAdditionsGuardHelper.getLoadedTileEntity(null, pos));

        final FakeWorld unloaded = FakeWorld.create(false, 0, false, null);
        assertNull(YmAdditionsGuardHelper.getLoadedTileEntity(unloaded, pos));
        assertEquals(0, unloaded.getTileEntityCalls, "Must not call getTileEntity on unloaded chunk");

        final TileEntity expected = new TileEntity() {};
        final FakeWorld loaded = FakeWorld.create(false, 0, true, expected);
        assertSame(expected, YmAdditionsGuardHelper.getLoadedTileEntity(loaded, pos));
        assertEquals(1, loaded.getTileEntityCalls);
        assertNull(YmAdditionsGuardHelper.getLoadedTileEntity(loaded, null));
    }

    @Test
    void headDimensionCheckRejectsCrossDimensionSameCoordinates() throws Exception {
        final UUID netId = UUID.randomUUID();
        final FakeWorld overworld = FakeWorld.create(false, 0, true, null);
        final FakeWorld nether = FakeWorld.create(false, -1, true, null);

        YmAdditionsGuardHelper.setResolverOverrideForTesting((w, id) -> netId.equals(id) ? 0 : null);

        assertTrue(YmAdditionsGuardHelper.matchesNetworkHeadDimension(overworld, netId));
        assertFalse(YmAdditionsGuardHelper.matchesNetworkHeadDimension(nether, netId));
        assertFalse(YmAdditionsGuardHelper.matchesNetworkHeadDimension(overworld, UUID.randomUUID()));
        assertFalse(YmAdditionsGuardHelper.matchesNetworkHeadDimension(overworld, null));
        assertFalse(YmAdditionsGuardHelper.matchesNetworkHeadDimension(null, netId));

        assertTrue(YmAdditionsGuardHelper.matchesHeadDimension(0, 0));
        assertFalse(YmAdditionsGuardHelper.matchesHeadDimension(-1, 0));
        assertFalse(YmAdditionsGuardHelper.matchesHeadDimension(0, null));
    }

    @Test
    void chunkUnloadGuardSkipsClientAndUnboundServerHubs() throws Exception {
        final UUID netId = UUID.randomUUID();
        final FakeWorld clientWorld = FakeWorld.create(true, 0, true, null);
        final FakeWorld serverWorld = FakeWorld.create(false, 0, true, null);

        assertTrue(YmAdditionsGuardHelper.shouldSkipChunkUnload(null, netId));
        assertTrue(YmAdditionsGuardHelper.shouldSkipChunkUnload(clientWorld, netId));
        assertTrue(YmAdditionsGuardHelper.shouldSkipChunkUnload(serverWorld, null));
        assertFalse(YmAdditionsGuardHelper.shouldSkipChunkUnload(serverWorld, netId));
    }

    @Test
    void headSyncGuardOnlyTriggersOnInitialOrStateChange() {
        assertTrue(YmAdditionsGuardHelper.shouldSyncConnectedState(null, false));
        assertTrue(YmAdditionsGuardHelper.shouldSyncConnectedState(null, true));
        assertFalse(YmAdditionsGuardHelper.shouldSyncConnectedState(Boolean.FALSE, false));
        assertFalse(YmAdditionsGuardHelper.shouldSyncConnectedState(Boolean.TRUE, true));
        assertTrue(YmAdditionsGuardHelper.shouldSyncConnectedState(Boolean.FALSE, true));
        assertTrue(YmAdditionsGuardHelper.shouldSyncConnectedState(Boolean.TRUE, false));
    }

    @Test
    void powerUnitReplacesTrailingRfWithAe() {
        assertEquals("能量消耗: 1.09KAE/t", YmAdditionsGuardHelper.replacePowerUnitRfWithAe("能量消耗: 1.09KRF/t"));
        assertEquals("Power: 1000AE/t", YmAdditionsGuardHelper.replacePowerUnitRfWithAe("Power: 1000RF/t"));
        assertEquals("Power: 1000AE/t", YmAdditionsGuardHelper.replacePowerUnitRfWithAe("Power: 1000AE/t"));
        assertNull(YmAdditionsGuardHelper.replacePowerUnitRfWithAe(null));
    }

    @Test
    void bytecodeTargetsMatchUnmodifiedYmAdditionsProductionJarWhenPresent() throws Exception {
        final Path ymaJar = Paths.get(
            "D:/project/Applied-Rediscovered-Work/gtlite-minimal-test/stage5/full/mods/ymadditions-0.0.0+61f6c5b.jar"
        );
        if (!Files.isRegularFile(ymaJar)) {
            return;
        }
        try (JarFile jf = new JarFile(ymaJar.toFile())) {
            final Map<String, String> tileFields = new HashMap<>();
            final Map<String, Integer> tileInvokes = new HashMap<>();
            inspectClass(jf, "com/xinyihl/ymadditions/common/title/TileNetworkHub.class", tileFields, tileInvokes);

            assertEquals("Z", tileFields.get("isHead"));
            assertEquals("Ljava/util/UUID;", tileFields.get("networkUuid"));
            assertEquals("Z", tileFields.get("isConnected"));
            assertEquals("Lae2/api/networking/IGridConnection;", tileFields.get("connection"));

            assertEquals(1, tileInvokes.getOrDefault(
                "breakConnection()V->net/minecraft/world/World.func_175625_s(Lnet/minecraft/util/math/BlockPos;)Lnet/minecraft/tileentity/TileEntity;",
                0
            ));
            assertEquals(1, tileInvokes.getOrDefault(
                "onTick()V->com/xinyihl/ymadditions/common/title/TileNetworkHub.setHead(Z)V",
                0
            ));
            assertEquals(1, tileInvokes.getOrDefault(
                "onTick()V->com/xinyihl/ymadditions/common/title/TileNetworkHub.sync()V",
                0
            ));
            assertEquals(1, tileInvokes.getOrDefault(
                "onChunkUnload()V->com/xinyihl/ymadditions/common/title/base/TileMeBase.onChunkUnload()V",
                0
            ));
            assertEquals(1, tileInvokes.getOrDefault(
                "sync()V->net/minecraft/world/World.func_180501_a(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/state/IBlockState;I)Z",
                0
            ));

            final Map<String, String> guiFields = new HashMap<>();
            final Map<String, Integer> guiInvokes = new HashMap<>();
            inspectClass(jf, "com/xinyihl/ymadditions/client/gui/GuiNetworkHubCore.class", guiFields, guiInvokes);
            assertEquals(6, guiInvokes.getOrDefault(
                "func_146979_b(II)V->com/xinyihl/ymadditions/client/control/StringRenderUtil.drawString(Lnet/minecraft/client/gui/FontRenderer;Ljava/lang/String;IIIF)I",
                0
            ));
        }
    }

    @Test
    void coremodRegistersClassVersionTransformerAndUnignoresCleanroomYmAdditionsJar() throws Exception {
        final AppCompatLoadingPlugin plugin = new AppCompatLoadingPlugin();
        final String[] transformers = plugin.getASMTransformerClass();
        assertTrue(transformers != null && transformers.length == 1);
        assertEquals(
            "github.formlessdragon.appcompat.asm.YmAdditionsClassVersionTransformer",
            transformers[0]
        );

        assertTrue(YmAdditionsBootstrapCompat.isCleanroomYmAdditionsJar(
            Paths.get("D:/project/Applied-Rediscovered-Work/gtlite-minimal-test/stage5/full/mods/ymadditions-0.0.0+61f6c5b.jar").toFile()
        ) || !Files.isRegularFile(
            Paths.get("D:/project/Applied-Rediscovered-Work/gtlite-minimal-test/stage5/full/mods/ymadditions-0.0.0+61f6c5b.jar")
        ));

        final Path modsDir = Paths.get("D:/project/Applied-Rediscovered-Work/gtlite-minimal-test/stage5/full/mods");
        final Path ymaJar = modsDir.resolve("ymadditions-0.0.0+61f6c5b.jar");
        if (Files.isRegularFile(ymaJar)) {
            final java.util.List<String> ignored = new java.util.ArrayList<>();
            ignored.add("ymadditions-0.0.0+61f6c5b.jar");
            ignored.add("AppliedCompatibility.jar");
            ignored.add("nonexistent-mod.jar");

            final java.util.List<String> restored = YmAdditionsBootstrapCompat.unignoreMatchingModFiles(
                ignored, modsDir.toFile()
            );
            assertEquals(1, restored.size());
            assertEquals("ymadditions-0.0.0+61f6c5b.jar", restored.get(0));
            assertFalse(ignored.contains("ymadditions-0.0.0+61f6c5b.jar"));
            assertTrue(ignored.contains("AppliedCompatibility.jar"));
            assertTrue(ignored.contains("nonexistent-mod.jar"));

            try (JarFile jf = new JarFile(ymaJar.toFile())) {
                final JarEntry entry = jf.getJarEntry("com/xinyihl/ymadditions/YMAdditions.class");
                assertTrue(entry != null);
                final byte[] raw;
                try (InputStream in = jf.getInputStream(entry)) {
                    raw = in.readAllBytes();
                }
                final int rawMajor = ((raw[6] & 0xFF) << 8) | (raw[7] & 0xFF);
                assertEquals(69, rawMajor, "Unmodified upstream YMA jar should remain Java 25 (major=69)");

                final byte[] forJdk21 = YmAdditionsClassVersionTransformer.downgradeClassVersionIfNeeded(
                    "com.xinyihl.ymadditions.YMAdditions", raw, 65
                );
                assertEquals(65, ((forJdk21[6] & 0xFF) << 8) | (forJdk21[7] & 0xFF));
                assertEquals(69, ((raw[6] & 0xFF) << 8) | (raw[7] & 0xFF), "Original array must not be mutated");

                final byte[] forJdk25 = YmAdditionsClassVersionTransformer.downgradeClassVersionIfNeeded(
                    "com.xinyihl.ymadditions.YMAdditions", raw, 69
                );
                assertSame(raw, forJdk25, "JDK 25+ must be a zero-copy no-op");

                final byte[] otherMod = YmAdditionsClassVersionTransformer.downgradeClassVersionIfNeeded(
                    "com.example.other.SomeClass", raw, 65
                );
                assertSame(raw, otherMod, "Non-YMA classes must never be touched");
            }
        }
    }

    private static void inspectClass(final JarFile jf, final String entryName,
                                     final Map<String, String> fields,
                                     final Map<String, Integer> invokes) throws Exception {
        final JarEntry entry = jf.getJarEntry(entryName);
        assertTrue(entry != null, "Missing class in ymadditions jar: " + entryName);
        try (InputStream is = jf.getInputStream(entry)) {
            final ClassReader reader = new ClassReader(is.readAllBytes());
            reader.accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public FieldVisitor visitField(final int access, final String name, final String descriptor,
                                               final String signature, final Object value) {
                    fields.put(name, descriptor);
                    return null;
                }

                @Override
                public MethodVisitor visitMethod(final int access, final String mName, final String mDesc,
                                                 final String signature, final String[] exceptions) {
                    final String methodKey = mName + mDesc;
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override
                        public void visitMethodInsn(final int opcode, final String owner, final String name,
                                                    final String descriptor, final boolean isInterface) {
                            final String key = methodKey + "->" + owner + "." + name + descriptor;
                            invokes.put(key, invokes.getOrDefault(key, 0) + 1);
                        }
                    };
                }
            }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T allocate(final Class<T> clazz) throws Exception {
        final Field f = Unsafe.class.getDeclaredField("theUnsafe");
        f.setAccessible(true);
        final Unsafe unsafe = (Unsafe) f.get(null);
        return (T) unsafe.allocateInstance(clazz);
    }

    private static final class FakeWorldProvider extends WorldProvider {
        int dimId;

        @Override
        public int getDimension() {
            return dimId;
        }

        @Override
        public net.minecraft.world.DimensionType getDimensionType() {
            return null;
        }
    }

    private static final class FakeWorld extends World {
        boolean blockLoaded;
        TileEntity tileToReturn;
        int getTileEntityCalls;

        private FakeWorld() {
            super(null, null, null, null, false);
        }

        static FakeWorld create(final boolean isRemote, final int dimId,
                                final boolean blockLoaded, final TileEntity tileToReturn) throws Exception {
            final FakeWorld world = allocate(FakeWorld.class);
            world.blockLoaded = blockLoaded;
            world.tileToReturn = tileToReturn;
            final FakeWorldProvider provider = allocate(FakeWorldProvider.class);
            provider.dimId = dimId;

            final Field isRemoteField = World.class.getField("isRemote");
            isRemoteField.setAccessible(true);
            isRemoteField.setBoolean(world, isRemote);

            final Field providerField = World.class.getField("provider");
            providerField.setAccessible(true);
            providerField.set(world, provider);
            return world;
        }

        @Override
        public boolean isBlockLoaded(final BlockPos pos) {
            return blockLoaded;
        }

        @Override
        public TileEntity getTileEntity(final BlockPos pos) {
            getTileEntityCalls++;
            return tileToReturn;
        }

        @Override
        protected net.minecraft.world.chunk.IChunkProvider createChunkProvider() {
            return null;
        }

        @Override
        protected boolean isChunkLoaded(final int x, final int z, final boolean allowEmpty) {
            return blockLoaded;
        }
    }
}
