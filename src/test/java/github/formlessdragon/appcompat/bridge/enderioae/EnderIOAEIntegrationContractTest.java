package github.formlessdragon.appcompat.bridge.enderioae;

import appeng.api.networking.GridFlags;
import appeng.api.networking.GridNotification;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridBlock;
import appeng.api.networking.IGridHost;
import appeng.api.util.AEColor;
import appeng.api.util.DimensionalCoord;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import github.formlessdragon.appcompat.AppCompatConfig;
import github.formlessdragon.appcompat.AppCompatEnderIoAeMixinLoader;
import github.formlessdragon.appcompat.AppCompatLoadingPlugin;
import github.formlessdragon.appcompat.AppCompatMixinDecisions;
import github.formlessdragon.appcompat.MixinConfigPlugin;
import github.formlessdragon.appcompat.bridge.enderioae.EnderIOGridBlockAccess;
import github.formlessdragon.appcompat.bridge.enderioae.EnderIOLegacyGridNode;
import github.formlessdragon.appcompat.bridge.enderioae.EnderIOReadOnlyCollection;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EnderIOAEIntegrationContractTest {

    private static final String MIXIN_ANNOTATION = "Lorg/spongepowered/asm/mixin/Mixin;";
    private static final String INJECT_ANNOTATION = "Lorg/spongepowered/asm/mixin/injection/Inject;";
    private static final String OVERWRITE_ANNOTATION = "Lorg/spongepowered/asm/mixin/Overwrite;";
    private static final String API_ANNOTATION = "Lnet/minecraftforge/fml/common/API;";
    private static final String ADAPTER = "github/formlessdragon/appcompat/bridge/enderioae/EnderIOInWorldGridNodeHostAdapter";

    @Test
    void legacyAeApiPackageMarkerIsDeclared() throws Exception {
        final ClassNode packageInfo = readClassResource("appeng/api/package-info");
        final AnnotationNode api = findAnnotation(
            packageInfo.visibleAnnotations, packageInfo.invisibleAnnotations, API_ANNOTATION);
        assertNotNull(api, "appeng.api must carry Forge @API so EnderCore SimpleMixin dependencies resolve");
        final Map<String, Object> values = annotationValues(api);
        assertEquals("1.0", values.get("apiVersion"));
        assertEquals("appliedenergistics2", values.get("owner"));
        assertEquals("appliedenergistics2|API", values.get("provides"));
    }

    @AfterEach
    void resetLateGateAndConfig() {
        EnderIOAEMixinGate.setModLoadedSupplierForTesting(null);
        AppCompatConfig.enableEnderIOAppliedEnergistics = true;
        AppCompatMixinDecisions.refreshFromEnvironment();
    }

    @Test
    void earlyAndLateMixinConfigsAreSeparated() throws Exception {
        assertEquals(List.of("appcompat.mixin.json"), new AppCompatLoadingPlugin().getMixinConfigs());
        final JsonObject earlyRoot = readJsonResource("appcompat.mixin.json");
        assertEquals("github.formlessdragon.appcompat.mixins", earlyRoot.get("package").getAsString());
        assertEquals("github.formlessdragon.appcompat.MixinConfigPlugin", earlyRoot.get("plugin").getAsString());
        final JsonArray earlyMixins = earlyRoot.getAsJsonArray("mixins");
        assertEquals(5, earlyMixins.size());
        for (int i = 0; i < earlyMixins.size(); i++) {
            assertFalse(earlyMixins.get(i).getAsString().startsWith("enderioae."),
                "EnderIO mixins must not be in the early config");
        }

        assertEquals(List.of("appcompat.enderioae.mixin.json"),
            new AppCompatEnderIoAeMixinLoader().getMixinConfigs());
        final JsonObject lateRoot = readJsonResource("appcompat.enderioae.mixin.json");
        assertEquals("github.formlessdragon.appcompat.mixins", lateRoot.get("package").getAsString());
        assertEquals("github.formlessdragon.appcompat.MixinConfigPlugin", lateRoot.get("plugin").getAsString());
        final JsonArray mixins = lateRoot.getAsJsonArray("mixins");
        final List<String> names = new ArrayList<>();
        for (int i = 0; i < mixins.size(); i++) {
            names.add(mixins.get(i).getAsString());
        }
        assertEquals(4, names.size());
        assertTrue(names.contains("enderioae.MixinAbstractConduit"));
        assertTrue(names.contains("enderioae.MixinMEConduit"));
        assertTrue(names.contains("enderioae.MixinMEConduitGrid"));
        assertTrue(names.contains("enderioae.MixinTileConduitBundle"));
        assertFalse(names.contains("enderioae.MixinItemConduitSwapper"));
        assertFalse(names.contains("enderioae.MixinConduitSwapperWirelessHelper"));
        assertFalse(names.contains("enderioae.MixinThings"));
        assertFalse(names.contains("enderioae.MixinEnderIO"));
        assertEquals(0, lateRoot.getAsJsonArray("client").size());
        assertEquals(0, lateRoot.getAsJsonArray("server").size());
    }

    @Test
    void lateMixinGateUsesForgeModTableAndConfigSwitch() {
        final AppCompatEnderIoAeMixinLoader loader = new AppCompatEnderIoAeMixinLoader();
        final String config = AppCompatEnderIoAeMixinLoader.MIXIN_CONFIG;
        final String mixin = "github.formlessdragon.appcompat.mixins.enderioae.MixinMEConduit";
        final String target = "crazypants.enderio.conduit.me.conduit.MEConduit";

        assertTrue(AppCompatConfig.enableEnderIOAppliedEnergistics,
            "The EnderIO ME conduit compatibility switch must default to enabled");
        assertTrue(EnderIOCompatibilityPolicy.shouldApplyEnderIOAEMixin(true, true));
        assertFalse(EnderIOCompatibilityPolicy.shouldApplyEnderIOAEMixin(true, false));
        assertFalse(EnderIOCompatibilityPolicy.shouldApplyEnderIOAEMixin(false, true));

        // Early/absent mod table: late loader must not queue the config and decisions must decline.
        EnderIOAEMixinGate.setModLoadedSupplierForTesting(() -> false);
        AppCompatConfig.enableEnderIOAppliedEnergistics = true;
        AppCompatMixinDecisions.refreshFromEnvironment();
        assertFalse(EnderIOAEMixinGate.isEnderIOConduitModLoaded());
        assertFalse(loader.shouldMixinConfigQueue(config));
        assertFalse(AppCompatMixinDecisions.shouldApply("enderioae.MixinMEConduit"));
        assertFalse(new MixinConfigPlugin().shouldApplyMixin(target, mixin));
        assertTrue(AppCompatMixinDecisions.shouldApply("mc.MixinGameRegistry"));

        // Late pass with the EIO mod present and config enabled: queue config and apply mixins.
        EnderIOAEMixinGate.setModLoadedSupplierForTesting(() -> true);
        AppCompatConfig.enableEnderIOAppliedEnergistics = true;
        AppCompatMixinDecisions.refreshFromEnvironment();
        assertTrue(EnderIOAEMixinGate.isEnderIOConduitModLoaded());
        assertTrue(loader.shouldMixinConfigQueue(config));
        assertFalse(loader.shouldMixinConfigQueue("appcompat.mixin.json"));
        assertTrue(AppCompatMixinDecisions.shouldApply("enderioae.MixinMEConduit"));
        assertTrue(AppCompatMixinDecisions.shouldApply("enderioae.MixinAbstractConduit"));
        assertTrue(new MixinConfigPlugin().shouldApplyMixin(target, mixin));

        // Mod present but compatibility switch disabled: neither queue nor apply.
        AppCompatConfig.enableEnderIOAppliedEnergistics = false;
        AppCompatMixinDecisions.refreshFromEnvironment();
        assertFalse(loader.shouldMixinConfigQueue(config));
        assertFalse(AppCompatMixinDecisions.shouldApply("enderioae.MixinMEConduit"));
        assertFalse(new MixinConfigPlugin().shouldApplyMixin(target, mixin));
    }

    @Test
    void compiledMixinsCarryRequiredTargetsAndInjections() throws Exception {
        final ClassNode abstractConduit = readClassResource(
            "github/formlessdragon/appcompat/mixins/enderioae/MixinAbstractConduit");
        assertTargets(abstractConduit, "crazypants/enderio/conduits/conduit/AbstractConduit");
        assertTrue(abstractConduit.interfaces.contains(
            "github/formlessdragon/appcompat/bridge/enderioae/EnderIOConduitDirtyAccess"));
        assertNotNull(findField(abstractConduit, "connectionsDirty", "Z"));
        assertNotNull(findMethod(abstractConduit, "appcompat$markConnectionsDirty", "()V"));

        final ClassNode conduit = readClassResource(
            "github/formlessdragon/appcompat/mixins/enderioae/MixinMEConduit");
        assertTargets(conduit, "crazypants/enderio/conduit/me/conduit/MEConduit");
        final MethodNode connect = findMethod(conduit, "canConnectToExternal",
            "(Lnet/minecraft/util/EnumFacing;Z)Z");
        assertNotNull(connect, "MixinMEConduit must overwrite canConnectToExternal(EnumFacing, boolean)");
        assertNotNull(findAnnotation(connect.visibleAnnotations, connect.invisibleAnnotations, OVERWRITE_ANNOTATION));
        assertTrue(countCalls(connect, "ae2/api/networking/GridHelper", "getNodeHost") == 1,
            "canConnectToExternal must query GridHelper.getNodeHost");
        assertTrue(countCalls(connect, "github/formlessdragon/appcompat/bridge/enderioae/EnderIOCompatibilityPolicy",
            "canConnectToModernHost") == 1,
            "canConnectToExternal must use the pure modern host predicate");

        final List<String> injectionTargets = new ArrayList<>();
        MethodNode onAddedToBundle = null;
        MethodNode writeToNbtHandler = null;
        for (final MethodNode method : conduit.methods) {
            final AnnotationNode inject = findAnnotation(method.visibleAnnotations, method.invisibleAnnotations,
                INJECT_ANNOTATION);
            if (inject == null) {
                continue;
            }
            final Map<String, Object> values = annotationValues(inject);
            final Object target = values.get("method");
            if (target instanceof String targetName) {
                injectionTargets.add(targetName);
                if ("onAddedToBundle".equals(targetName)) {
                    onAddedToBundle = method;
                }
                if ("writeToNBT".equals(targetName)) {
                    writeToNbtHandler = method;
                }
            } else if (target instanceof List<?> list) {
                for (final Object entry : list) {
                    final String targetName = String.valueOf(entry);
                    injectionTargets.add(targetName);
                    if ("onAddedToBundle".equals(targetName)) {
                        onAddedToBundle = method;
                    }
                    if ("writeToNBT".equals(targetName)) {
                        writeToNbtHandler = method;
                    }
                }
            }
        }
        assertTrue(injectionTargets.contains("connectionsChanged"));
        assertTrue(injectionTargets.contains("onAddedToBundle"));
        assertTrue(injectionTargets.contains("readFromNBT"));
        assertTrue(injectionTargets.contains("setGridNode"));
        assertTrue(injectionTargets.contains("writeToNBT"));
        assertNotNull(onAddedToBundle);
        assertTrue(countCalls(onAddedToBundle, "crazypants/enderio/conduit/me/conduit/MEConduit",
            "externalConnectionAdded") == 1);
        assertTrue(countCalls(onAddedToBundle,
            "github/formlessdragon/appcompat/bridge/enderioae/EnderIOConduitDirtyAccess",
            "appcompat$markConnectionsDirty") == 1);
        assertTrue(countCalls(onAddedToBundle, "crazypants/enderio/conduit/me/conduit/MEConduit",
            "connectionsChanged") == 1);
        final String conduitBytes = readClassText(
            "github/formlessdragon/appcompat/mixins/enderioae/MixinMEConduit");
        assertTrue(conduitBytes.contains("appcompat_enderio_me_node"),
            "MixinMEConduit must persist the managed AE node under the compatibility NBT key");
        assertNotNull(writeToNbtHandler);
        boolean readsPendingNodeNbt = false;
        boolean writesNbtTag = false;
        for (final AbstractInsnNode instruction : writeToNbtHandler.instructions.toArray()) {
            if (instruction instanceof FieldInsnNode field && "appcompat$pendingNodeNbt".equals(field.name)) {
                readsPendingNodeNbt = true;
            }
            if (instruction instanceof MethodInsnNode call && "setTag".equals(call.name)
                && "net/minecraft/nbt/NBTTagCompound".equals(call.owner)) {
                writesNbtTag = true;
            }
        }
        assertTrue(readsPendingNodeNbt,
            "MixinMEConduit.writeToNBT must fall back to appcompat$pendingNodeNbt before first tick");
        assertTrue(writesNbtTag,
            "MixinMEConduit.writeToNBT must write the pending NBT back to the conduit root tag");

        final ClassNode grid = readClassResource(
            "github/formlessdragon/appcompat/mixins/enderioae/MixinMEConduitGrid");
        assertTargets(grid, "crazypants/enderio/conduit/me/conduit/MEConduitGrid");
        assertTrue(grid.interfaces.contains("github/formlessdragon/appcompat/bridge/enderioae/EnderIOGridBlockAccess"));
        assertNotNull(findMethod(grid, "appcompat$legacyFlags",
            "()Ljava/util/EnumSet;"));
        assertNotNull(findMethod(grid, "appcompat$world", "()Lnet/minecraft/world/World;"));
        assertNotNull(findMethod(grid, "appcompat$pos", "()Lnet/minecraft/util/math/BlockPos;"));

        final ClassNode tile = readClassResource(
            "github/formlessdragon/appcompat/mixins/enderioae/MixinTileConduitBundle");
        assertTargets(tile, "crazypants/enderio/conduits/conduit/TileConduitBundle");
        assertEquals("crazypants/enderio/base/TileEntityEio", tile.superName);
        final MethodNode register = findMethod(tile, "appcompat$registerAeCapability",
            "(Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V");
        assertNotNull(register);
        assertTrue(countCalls(register, null, "addICap") == 1);
        boolean referencesCapability = false;
        for (final AbstractInsnNode instruction : register.instructions.toArray()) {
            if (instruction instanceof FieldInsnNode field
                && "ae2/api/AECapabilities".equals(field.owner)
                && "IN_WORLD_GRID_NODE_HOST".equals(field.name)) {
                referencesCapability = true;
            }
        }
        assertTrue(referencesCapability, "TileConduitBundle capability must use AECapabilities.IN_WORLD_GRID_NODE_HOST");
    }

    @Test
    void adapterQueriesConnectionStateBeforeAdvertisingCableType() throws Exception {
        final ClassNode adapter = readClassResource(ADAPTER);
        assertTrue(adapter.interfaces.contains("ae2/api/networking/IInWorldGridNodeHost"));
        final MethodNode getGridNode = findMethod(adapter, "getGridNode",
            "(Lnet/minecraft/util/EnumFacing;)Lae2/api/networking/IGridNode;");
        assertNotNull(getGridNode);
        assertTrue(countCalls(getGridNode,
            "github/formlessdragon/appcompat/bridge/enderioae/EnderIOCompatibilityPolicy",
            "shouldExposeNodeForSide") == 1);
        final MethodNode cableType = findMethod(adapter, "getCableConnectionType",
            "(Lnet/minecraft/util/EnumFacing;)Lae2/api/util/AECableType;");
        assertNotNull(cableType);
        assertTrue(countCalls(cableType, null, "isConnectedTo") >= 1,
            "Adapter must check IConduit.isConnectedTo(dir) for the queried side");
        assertTrue(countCalls(cableType,
            "github/formlessdragon/appcompat/bridge/enderioae/EnderIOCompatibilityPolicy",
            "cableConnectionType") == 1);
    }

    @Test
    void noEioClassesAreReferencedByCommonBridgeOrApiGrid() throws Exception {
        final String[] eioFreeClasses = {
            "appeng/core/api/ApiGrid",
            "appeng/api/package-info",
            "github/formlessdragon/appcompat/bridge/enderioae/EnderIOCompatibilityPolicy",
            "github/formlessdragon/appcompat/bridge/enderioae/EnderIOAEMixinGate",
            "github/formlessdragon/appcompat/AppCompatEnderIoAeMixinLoader",
            "github/formlessdragon/appcompat/bridge/enderioae/EnderIOGridBlockAccess",
            "github/formlessdragon/appcompat/bridge/enderioae/EnderIOConduitDirtyAccess",
            "github/formlessdragon/appcompat/bridge/enderioae/EnderIOReadOnlyCollection",
            "github/formlessdragon/appcompat/bridge/enderioae/EnderIONodeListener",
            "github/formlessdragon/appcompat/bridge/enderioae/EnderIOLegacyGridNode",
            "github/formlessdragon/appcompat/bridge/enderioae/EnderIOLegacyGrid",
            "github/formlessdragon/appcompat/bridge/enderioae/EnderIOLegacyGridConnection",
            "github/formlessdragon/appcompat/bridge/enderioae/EnderIOLegacyExternalGridNode"
        };
        for (final String internalName : eioFreeClasses) {
            final String bytes = readClassText(internalName);
            assertFalse(bytes.contains("crazypants/"),
                internalName + " must not reference EnderIO classes when EnderIO is absent");
        }
    }

    @Test
    void apiGridReportsUnknownLegacyBlocksWithoutPropagatingLinkageError() {
        final LinkageErrorGridBlock absentMachineBlock = new LinkageErrorGridBlock();
        final IllegalStateException failure = assertThrows(IllegalStateException.class,
            () -> new appeng.core.api.ApiGrid().createGridNode(absentMachineBlock));
        assertTrue(failure.getMessage().contains("Legacy AE grid node creation is not registered for"));
        assertTrue(failure.getMessage().contains(LinkageErrorGridBlock.class.getName()));
    }

    @Test
    void legacyNodeDoesNotThrowOnMissingWorldOrStaleUpdateAfterDestroy() {
        final FakeAccess access = new FakeAccess();
        final FakeGridBlock gridBlock = new FakeGridBlock();
        final EnderIOLegacyGridNode node = new EnderIOLegacyGridNode(gridBlock, access);
        assertSame(gridBlock, node.getGridBlock());
        assertNotNull(node.getGrid());
        assertEquals(0, node.getConnections().size());
        assertTrue(node.getConnectedSides().isEmpty());
        assertFalse(node.hasFlag(GridFlags.DENSE_CAPACITY));
        assertTrue(node.getGrid().getNodes().isEmpty());

        node.setPlayerID(42);
        assertEquals(42, node.getPlayerID());
        final NBTTagCompound tag = new NBTTagCompound();
        node.saveToNBT("node", tag);
        assertTrue(tag.hasKey("node"));
        node.loadFromNBT("node", tag);

        node.updateState();
        node.refreshConnections();

        node.destroy();
        node.destroy();
        node.updateState();
        node.refreshConnections();
        assertEquals(0, node.getConnections().size());
        assertTrue(node.getGrid().getNodes().isEmpty());
    }

    @Test
    void pendingNodeNbtSurvivesRepeatedSaveBeforeFirstTick() {
        final EnderIOLegacyGridNode node = new EnderIOLegacyGridNode(new FakeGridBlock(), new FakeAccess());
        final String key = "appcompat_enderio_me_node";
        assertNull(node.newNode(), "Managed node must not be created before the first tick/world is available");

        final NBTTagCompound firstRoot = new NBTTagCompound();
        final NBTTagCompound firstNodeTag = new NBTTagCompound();
        firstNodeTag.setString("marker", "first");
        firstRoot.setTag(key, firstNodeTag);
        node.loadFromNBT(key, firstRoot);
        final NBTTagCompound firstOut = new NBTTagCompound();
        node.saveToNBT(key, firstOut);
        assertTrue(firstOut.hasKey(key, 10));
        assertEquals("first", firstOut.getCompoundTag(key).getString("marker"));

        // Consecutive read before the first tick creation, then save: the latest pending data must survive.
        final NBTTagCompound secondRoot = new NBTTagCompound();
        final NBTTagCompound secondNodeTag = new NBTTagCompound();
        secondNodeTag.setString("marker", "second");
        secondNodeTag.setInteger("p", 7);
        secondRoot.setTag(key, secondNodeTag);
        node.loadFromNBT(key, secondRoot);
        final NBTTagCompound secondOut = new NBTTagCompound();
        node.saveToNBT(key, secondOut);
        assertTrue(secondOut.hasKey(key, 10));
        assertEquals("second", secondOut.getCompoundTag(key).getString("marker"));
        assertEquals(7, secondOut.getCompoundTag(key).getInteger("p"));
        assertNull(node.newNode());
    }

    private static void assertTargets(final ClassNode node, final String internalTarget) {
        final AnnotationNode mixin = findAnnotation(node.visibleAnnotations, node.invisibleAnnotations, MIXIN_ANNOTATION);
        assertNotNull(mixin, node.name + " must carry @Mixin");
        final Object value = annotationValues(mixin).get("value");
        if (value instanceof Type type) {
            assertEquals(internalTarget, type.getInternalName());
            return;
        }
        if (value instanceof List<?> list) {
            boolean found = false;
            for (final Object entry : list) {
                if (entry instanceof Type type && internalTarget.equals(type.getInternalName())) {
                    found = true;
                }
            }
            assertTrue(found, node.name + " must target " + internalTarget);
            return;
        }
        throw new AssertionError(node.name + " has unsupported @Mixin target value " + value);
    }

    private static int countCalls(final MethodNode method, final String owner, final String name) {
        int count = 0;
        for (final AbstractInsnNode instruction : method.instructions.toArray()) {
            if (!(instruction instanceof MethodInsnNode call)) {
                continue;
            }
            if (name.equals(call.name) && (owner == null || owner.equals(call.owner))) {
                count++;
            }
        }
        return count;
    }

    private static MethodNode findMethod(final ClassNode node, final String name, final String desc) {
        for (final MethodNode method : node.methods) {
            if (name.equals(method.name) && desc.equals(method.desc)) {
                return method;
            }
        }
        return null;
    }

    private static FieldNode findField(final ClassNode node, final String name, final String desc) {
        for (final FieldNode field : node.fields) {
            if (name.equals(field.name) && desc.equals(field.desc)) {
                return field;
            }
        }
        return null;
    }

    private static AnnotationNode findAnnotation(final List<AnnotationNode> invisible,
                                                 final List<AnnotationNode> visible,
                                                 final String desc) {
        AnnotationNode match = findIn(invisible, desc);
        if (match == null) {
            match = findIn(visible, desc);
        }
        return match;
    }

    private static AnnotationNode findIn(final List<AnnotationNode> annotations, final String desc) {
        if (annotations == null) {
            return null;
        }
        for (final AnnotationNode annotation : annotations) {
            if (desc.equals(annotation.desc)) {
                return annotation;
            }
        }
        return null;
    }

    private static Map<String, Object> annotationValues(final AnnotationNode annotation) {
        final Map<String, Object> values = new LinkedHashMap<>();
        if (annotation == null || annotation.values == null) {
            return values;
        }
        for (int i = 0; i + 1 < annotation.values.size(); i += 2) {
            values.put(String.valueOf(annotation.values.get(i)), annotation.values.get(i + 1));
        }
        return values;
    }

    private static ClassNode readClassResource(final String internalName) throws IOException {
        final ClassNode node = new ClassNode();
        new ClassReader(readClassBytes(internalName)).accept(node, 0);
        return node;
    }

    private static byte[] readClassBytes(final String internalName) throws IOException {
        try (InputStream in = EnderIOAEIntegrationContractTest.class.getClassLoader()
            .getResourceAsStream(internalName + ".class")) {
            assertNotNull(in, "Missing class resource " + internalName);
            return in.readAllBytes();
        }
    }

    private static String readClassText(final String internalName) throws IOException {
        return new String(readClassBytes(internalName), StandardCharsets.ISO_8859_1);
    }

    private static JsonObject readJsonResource(final String name) throws IOException {
        try (InputStream in = EnderIOAEIntegrationContractTest.class.getClassLoader().getResourceAsStream(name)) {
            assertNotNull(in, "Missing resource " + name);
            return new JsonParser().parse(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static class FakeGridBlock implements IGridBlock {

        @Override
        public double getIdlePowerUsage() {
            return 0.0D;
        }

        @Override
        public EnumSet<GridFlags> getFlags() {
            return EnumSet.noneOf(GridFlags.class);
        }

        @Override
        public boolean isWorldAccessible() {
            return true;
        }

        @Override
        public DimensionalCoord getLocation() {
            return null;
        }

        @Override
        public AEColor getGridColor() {
            return AEColor.TRANSPARENT;
        }

        @Override
        public void onGridNotification(final GridNotification notification) {
        }

        @Override
        public void setNetworkStatus(final IGrid grid, final int channelsInUse) {
        }

        @Override
        public EnumSet<EnumFacing> getConnectableSides() {
            return EnumSet.noneOf(EnumFacing.class);
        }

        @Override
        public IGridHost getMachine() {
            return null;
        }

        @Override
        public void gridChanged() {
        }

        @Override
        public ItemStack getMachineRepresentation() {
            return null;
        }
    }

    private static final class LinkageErrorGridBlock extends FakeGridBlock {

        @Override
        public IGridHost getMachine() {
            throw new NoClassDefFoundError("crazypants/enderio/base/EnderIO");
        }
    }

    private static final class FakeAccess implements EnderIOGridBlockAccess {

        @Override
        public ItemStack appcompat$visualItemStack() {
            return null;
        }

        @Override
        public EnumSet<GridFlags> appcompat$legacyFlags() {
            return EnumSet.noneOf(GridFlags.class);
        }

        @Override
        public EnumSet<EnumFacing> appcompat$connectableSides() {
            return EnumSet.noneOf(EnumFacing.class);
        }

        @Override
        public World appcompat$world() {
            return null;
        }

        @Override
        public BlockPos appcompat$pos() {
            return BlockPos.ORIGIN;
        }

        @Override
        public void appcompat$gridChanged() {
        }
    }
}
