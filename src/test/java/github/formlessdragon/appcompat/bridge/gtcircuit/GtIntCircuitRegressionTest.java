package github.formlessdragon.appcompat.bridge.gtcircuit;

import com.cleanroommc.modularui.utils.MouseData;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import github.formlessdragon.appcompat.AppCompatGtCircuitMixinLoader;
import github.formlessdragon.appcompat.mixin.gtcircuit.GtCircuitMixinPlugin;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Bootstrap;
import net.minecraft.inventory.Container;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.play.server.SPacketSetSlot;
import net.minecraft.profiler.Profiler;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.storage.SaveHandlerMP;
import net.minecraft.world.storage.WorldInfo;
import net.minecraftforge.fml.relauncher.Side;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.MultiANewArrayInsnNode;
import org.objectweb.asm.tree.TryCatchBlockNode;
import org.objectweb.asm.tree.TypeInsnNode;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Isolated offline regression + bytecode guard suite for the GregTech #2901
 * {@code IntCircuitBehaviour} held-circuit dedicated-server sync fix (item:148).
 */
class GtIntCircuitRegressionTest {

    private static final String TARGET_CLASS = "gregtech.common.items.behaviors.IntCircuitBehaviour";
    private static final String TARGET_METHOD_NAME = "lambda$buildUI$0";
    private static final String TARGET_METHOD_DESC =
        "(ILcom/cleanroommc/modularui/factory/HandGuiData;Lcom/cleanroommc/modularui/drawable/ItemDrawable;Lcom/cleanroommc/modularui/screen/ModularPanel;Lcom/cleanroommc/modularui/utils/MouseData;)V";
    private static final String MIXIN_CLASS_NAME =
        "github.formlessdragon.appcompat.mixin.gtcircuit.MixinIntCircuitBehaviour";
    private static final Path STAGE5_GT_JAR =
        Paths.get("..", "gtlite-minimal-test", "stage5", "full", "mods", "gregtech-1.12.2-master-#2901.jar");

    private static Item stubCircuitItem;
    private static Item stubOtherItem;

    @BeforeAll
    static void bootstrapMinecraft() {
        Bootstrap.register();
        stubCircuitItem = new Item().setMaxStackSize(64);
        stubOtherItem = new Item().setMaxStackSize(64);
    }

    @AfterEach
    void resetGate() {
        GtIntCircuitMixinGate.setModLoadedPredicateForTesting(null);
    }

    // -------------------------------------------------------------------------
    // 1. Server-side held-circuit selection & inventory synchronization
    // -------------------------------------------------------------------------

    @Test
    void serverMainHandSelectionUpdatesHeldCircuitPreservesCountAndFlushesOpenContainer() {
        final StubWorld serverWorld = new StubWorld(false);
        final StubPlayer player = new StubPlayer(serverWorld);
        final RecordingContainer openContainer = new RecordingContainer();
        final RecordingContainer invContainer = new RecordingContainer();
        player.openContainer = openContainer;
        player.inventoryContainer = invContainer;
        player.setHeldItem(EnumHand.MAIN_HAND, circuitStack(0, 5));
        player.setHeldItem(EnumHand.OFF_HAND, new ItemStack(stubOtherItem, 2));

        final AtomicReference<ItemStack> previewRef = new AtomicReference<>();
        final AtomicInteger closeCalls = new AtomicInteger();
        final List<SPacketSetSlot> directPackets = new ArrayList<>();

        final boolean updated = GtIntCircuitRuntimeBridge.applyCircuitSelection(
            17,
            player,
            EnumHand.MAIN_HAND,
            false, // server side
            true,  // shift-click packet from client
            GtIntCircuitRegressionTest::isStubCircuit,
            cfg -> circuitStack(cfg, 1),
            previewRef::set,
            closeCalls::incrementAndGet,
            directPackets::add
        );

        assertTrue(updated, "Server must accept valid held circuit selection");
        final ItemStack held = player.getHeldItem(EnumHand.MAIN_HAND);
        assertTrue(isStubCircuit(held));
        assertEquals(17, getCircuitConfig(held), "Server held circuit NBT must update to 17");
        assertEquals(5, held.getCount(), "Stack count must be preserved");
        assertEquals(stubOtherItem, player.getHeldItem(EnumHand.OFF_HAND).getItem(), "Off-hand item must remain untouched");
        assertNull(previewRef.get(), "Server must never invoke client previewUpdater");
        assertEquals(0, closeCalls.get(), "Server must never invoke client panelCloser even when shift=true");
        assertEquals(1, openContainer.detectAndSendChangesCalls, "Server must flush openContainer.detectAndSendChanges()");
        assertEquals(0, invContainer.detectAndSendChangesCalls, "Server must not prematurely advance separate inventoryContainer");
        assertTrue(directPackets.isEmpty(), "Main-hand update syncs via openContainer without needing direct -2 packet");
    }

    @Test
    void serverOffHandSelectionSendsDirectSlotPacketWhileModularContainerIsOpen() {
        final StubWorld serverWorld = new StubWorld(false);
        final StubPlayer player = new StubPlayer(serverWorld);
        final RecordingContainer openContainer = new RecordingContainer();
        final RecordingContainer invContainer = new RecordingContainer();
        player.openContainer = openContainer;
        player.inventoryContainer = invContainer;
        player.setHeldItem(EnumHand.MAIN_HAND, new ItemStack(stubOtherItem, 1));
        player.setHeldItem(EnumHand.OFF_HAND, circuitStack(3, 4));

        final List<SPacketSetSlot> directPackets = new ArrayList<>();

        final boolean updated = GtIntCircuitRuntimeBridge.applyCircuitSelection(
            24,
            player,
            EnumHand.OFF_HAND,
            false,
            false,
            GtIntCircuitRegressionTest::isStubCircuit,
            cfg -> circuitStack(cfg, 1),
            null,
            null,
            directPackets::add
        );

        assertTrue(updated);
        final ItemStack offhand = player.getHeldItem(EnumHand.OFF_HAND);
        assertEquals(24, getCircuitConfig(offhand));
        assertEquals(4, offhand.getCount());
        assertEquals(1, openContainer.detectAndSendChangesCalls);
        assertEquals(0, invContainer.detectAndSendChangesCalls,
            "inventoryContainer must stay unadvanced while openContainer is open so closeContainer still reconciles");
        assertEquals(1, directPackets.size(), "Off-hand update while ModularContainer is open must emit SPacketSetSlot(-2, 40, stack)");
        final SPacketSetSlot pkt = directPackets.get(0);
        assertEquals(GtIntCircuitRuntimeBridge.WINDOW_ID_PLAYER_INVENTORY_DIRECT, pkt.getWindowId());
        assertEquals(40, pkt.getSlot());
        assertEquals(24, getCircuitConfig(pkt.getStack()));
        assertEquals(4, pkt.getStack().getCount());
    }

    @Test
    void serverOffHandSelectionFallsBackToInventoryContainerWhenAlreadyClosed() {
        final StubWorld serverWorld = new StubWorld(false);
        final StubPlayer player = new StubPlayer(serverWorld);
        final RecordingContainer invContainer = new RecordingContainer();
        player.openContainer = invContainer;
        player.inventoryContainer = invContainer;
        player.setHeldItem(EnumHand.OFF_HAND, circuitStack(1, 1));

        final List<SPacketSetSlot> directPackets = new ArrayList<>();

        final boolean updated = GtIntCircuitRuntimeBridge.applyCircuitSelection(
            32,
            player,
            EnumHand.OFF_HAND,
            false,
            true,
            GtIntCircuitRegressionTest::isStubCircuit,
            cfg -> circuitStack(cfg, 1),
            null,
            null,
            directPackets::add
        );

        assertTrue(updated);
        assertEquals(32, getCircuitConfig(player.getHeldItem(EnumHand.OFF_HAND)));
        assertEquals(1, invContainer.detectAndSendChangesCalls);
        assertTrue(directPackets.isEmpty(), "Direct -2 packet is unnecessary when openContainer == inventoryContainer");
    }

    // -------------------------------------------------------------------------
    // 2. Client-side UI preview / shift-close & held-stack validation
    // -------------------------------------------------------------------------

    @Test
    void clientSelectionUpdatesPreviewAndClosesOnlyWhenShiftDown() {
        final StubWorld clientWorld = new StubWorld(true);
        final StubPlayer player = new StubPlayer(clientWorld);
        final RecordingContainer openContainer = new RecordingContainer();
        player.openContainer = openContainer;
        player.setHeldItem(EnumHand.MAIN_HAND, circuitStack(0, 3));

        final AtomicReference<ItemStack> previewRef = new AtomicReference<>();
        final AtomicInteger closeCalls = new AtomicInteger();

        // Normal click (shift = false): updates preview and held stack, keeps panel open.
        assertTrue(GtIntCircuitRuntimeBridge.applyCircuitSelection(
            8,
            player,
            EnumHand.MAIN_HAND,
            true,
            false,
            GtIntCircuitRegressionTest::isStubCircuit,
            cfg -> circuitStack(cfg, 1),
            previewRef::set,
            closeCalls::incrementAndGet,
            null
        ));
        assertEquals(8, getCircuitConfig(player.getHeldItem(EnumHand.MAIN_HAND)));
        assertEquals(3, player.getHeldItem(EnumHand.MAIN_HAND).getCount());
        assertNotNull(previewRef.get());
        assertEquals(8, getCircuitConfig(previewRef.get()));
        assertEquals(0, closeCalls.get(), "Non-shift click must keep panel open");
        assertEquals(0, openContainer.detectAndSendChangesCalls, "Client must not invoke server detectAndSendChanges");

        // Shift-click (shift = true): updates preview and held stack, and closes panel.
        assertTrue(GtIntCircuitRuntimeBridge.applyCircuitSelection(
            12,
            player,
            EnumHand.MAIN_HAND,
            true,
            true,
            GtIntCircuitRegressionTest::isStubCircuit,
            cfg -> circuitStack(cfg, 1),
            previewRef::set,
            closeCalls::incrementAndGet,
            null
        ));
        assertEquals(12, getCircuitConfig(player.getHeldItem(EnumHand.MAIN_HAND)));
        assertEquals(12, getCircuitConfig(previewRef.get()));
        assertEquals(1, closeCalls.get(), "Shift click on client must close panel");
    }

    @Test
    void rejectsOutOfRangeIndexEmptyHandAndNonCircuitHeldItem() {
        final StubWorld serverWorld = new StubWorld(false);
        final StubPlayer player = new StubPlayer(serverWorld);
        final RecordingContainer openContainer = new RecordingContainer();
        player.openContainer = openContainer;

        // Out-of-range indices
        player.setHeldItem(EnumHand.MAIN_HAND, circuitStack(5, 1));
        assertFalse(GtIntCircuitRuntimeBridge.applyCircuitSelection(
            -1, player, EnumHand.MAIN_HAND, false, false,
            GtIntCircuitRegressionTest::isStubCircuit, cfg -> circuitStack(cfg, 1), null, null, null
        ));
        assertFalse(GtIntCircuitRuntimeBridge.applyCircuitSelection(
            33, player, EnumHand.MAIN_HAND, false, false,
            GtIntCircuitRegressionTest::isStubCircuit, cfg -> circuitStack(cfg, 1), null, null, null
        ));
        assertEquals(5, getCircuitConfig(player.getHeldItem(EnumHand.MAIN_HAND)));

        // Non-circuit item in hand must never be overwritten into a circuit
        player.setHeldItem(EnumHand.MAIN_HAND, new ItemStack(stubOtherItem, 7));
        assertFalse(GtIntCircuitRuntimeBridge.applyCircuitSelection(
            2, player, EnumHand.MAIN_HAND, false, false,
            GtIntCircuitRegressionTest::isStubCircuit, cfg -> circuitStack(cfg, 1), null, null, null
        ));
        assertEquals(stubOtherItem, player.getHeldItem(EnumHand.MAIN_HAND).getItem());
        assertEquals(7, player.getHeldItem(EnumHand.MAIN_HAND).getCount());

        // Empty hand
        player.setHeldItem(EnumHand.MAIN_HAND, ItemStack.EMPTY);
        assertFalse(GtIntCircuitRuntimeBridge.applyCircuitSelection(
            2, player, EnumHand.MAIN_HAND, false, false,
            GtIntCircuitRegressionTest::isStubCircuit, cfg -> circuitStack(cfg, 1), null, null, null
        ));
        assertTrue(player.getHeldItem(EnumHand.MAIN_HAND).isEmpty());
        assertEquals(0, openContainer.detectAndSendChangesCalls);
    }

    @Test
    void mouseDataProvidesSideAndShiftWithoutClientClasses() throws Exception {
        final MouseData serverShift = new MouseData(Side.SERVER, 0, true, false, false);
        assertFalse(serverShift.isClient(), "Server MouseData must report isClient() == false");
        assertTrue(serverShift.shift, "Server MouseData must preserve shift flag");

        final MouseData serverNormal = new MouseData(Side.SERVER, 0, false, false, false);
        assertFalse(serverNormal.isClient());
        assertFalse(serverNormal.shift);

        final MouseData clientShift = new MouseData(Side.CLIENT, 0, true, false, false);
        assertTrue(clientShift.isClient(), "Client MouseData must report isClient() == true");
        assertTrue(clientShift.shift);

        // Verify MouseData.readPacket and MouseData.isClient carry no @SideOnly(CLIENT) or client-only references
        final ClassNode mouseDataNode = readProductionClass("com/cleanroommc/modularui/utils/MouseData");
        boolean sawReadPacket = false;
        boolean sawIsClient = false;
        for (int i = 0; i < mouseDataNode.methods.size(); i++) {
            final MethodNode mn = mouseDataNode.methods.get(i);
            if ("readPacket".equals(mn.name) || "isClient".equals(mn.name)) {
                if ("readPacket".equals(mn.name)) {
                    sawReadPacket = true;
                }
                if ("isClient".equals(mn.name)) {
                    sawIsClient = true;
                }
                final List<String> violations = new ArrayList<>();
                scanMethodForClientOnlyRefs("MouseData." + mn.name + mn.desc, mn, violations);
                assertTrue(violations.isEmpty(), "Unexpected client-only refs in MouseData." + mn.name + ": " + violations);
            }
        }
        assertTrue(sawReadPacket, "Expected MouseData.readPacket method");
        assertTrue(sawIsClient, "Expected MouseData.isClient method");
    }

    // -------------------------------------------------------------------------
    // 3. Mod gating & mixin config contract
    // -------------------------------------------------------------------------

    @Test
    void mixinLoaderAndPluginAreStrictlyModGatedOnGregTech() throws Exception {
        final AppCompatGtCircuitMixinLoader loader = new AppCompatGtCircuitMixinLoader();
        final GtCircuitMixinPlugin plugin = new GtCircuitMixinPlugin();
        final String config = GtIntCircuitMixinGate.GT_CIRCUIT_MIXIN_CONFIG;

        assertEquals(List.of(config), loader.getMixinConfigs());

        GtIntCircuitMixinGate.setModLoadedPredicateForTesting(modId -> false);
        assertFalse(loader.shouldMixinConfigQueue(config), "Must not queue when gregtech is absent");
        assertFalse(plugin.shouldApplyMixin(TARGET_CLASS, MIXIN_CLASS_NAME));

        GtIntCircuitMixinGate.setModLoadedPredicateForTesting(modId -> "modularui".equals(modId));
        assertFalse(loader.shouldMixinConfigQueue(config), "Must not queue on modularui alone without gregtech");
        assertFalse(plugin.shouldApplyMixin(TARGET_CLASS, MIXIN_CLASS_NAME));

        GtIntCircuitMixinGate.setModLoadedPredicateForTesting(modId -> "gregtech".equals(modId));
        assertTrue(loader.shouldMixinConfigQueue(config), "Must queue when gregtech is loaded");
        assertFalse(loader.shouldMixinConfigQueue("appcompat.other.mixin.json"));
        assertTrue(plugin.shouldApplyMixin(TARGET_CLASS, MIXIN_CLASS_NAME));
        assertFalse(plugin.shouldApplyMixin(TARGET_CLASS, "github.formlessdragon.appcompat.mixin.other.MixinFake"));

        // Verify mixin JSON structure
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(config)) {
            assertNotNull(in, "Missing mixin config resource " + config);
            final JsonObject obj = new JsonParser()
                .parse(new InputStreamReader(in, StandardCharsets.UTF_8))
                .getAsJsonObject();
            assertFalse(obj.get("required").getAsBoolean(), "Optional mod mixin config must set required=false");
            assertEquals("github.formlessdragon.appcompat.mixin.gtcircuit", obj.get("package").getAsString());
            assertEquals(
                "github.formlessdragon.appcompat.mixin.gtcircuit.GtCircuitMixinPlugin",
                obj.get("plugin").getAsString()
            );
            final JsonArray mixins = obj.getAsJsonArray("mixins");
            assertEquals(1, mixins.size());
            assertEquals("MixinIntCircuitBehaviour", mixins.get(0).getAsString());
            final JsonArray clientMixins = obj.getAsJsonArray("client");
            assertEquals(2, clientMixins.size(), "Client-only ghost circuit selector mixins must live in client");
            assertEquals("MixinGhostCircuitSlotWidget", clientMixins.get(0).getAsString());
            assertEquals("MixinModularUIGui", clientMixins.get(1).getAsString());
            assertEquals(0, obj.getAsJsonArray("server").size(), "No server-only mixins expected");
        }
    }

    // -------------------------------------------------------------------------
    // 4. Bytecode guards: zero client-only / GuiScreen / Interactable.hasShiftDown
    //    references + zero optional-mod links in gate/loader/plugin + real GT jar match
    // -------------------------------------------------------------------------

    @Test
    void mixinAndBridgeContainZeroClientOnlyGuiScreenOrInteractableReferences() throws Exception {
        final String[] dualSideClasses = new String[] {
            "github/formlessdragon/appcompat/AppCompatGtCircuitMixinLoader",
            "github/formlessdragon/appcompat/bridge/gtcircuit/GtIntCircuitMixinGate",
            "github/formlessdragon/appcompat/bridge/gtcircuit/GtIntCircuitRuntimeBridge",
            "github/formlessdragon/appcompat/mixin/gtcircuit/GtCircuitMixinPlugin",
            "github/formlessdragon/appcompat/mixin/gtcircuit/MixinIntCircuitBehaviour"
        };

        final List<String> violations = new ArrayList<>();
        for (int i = 0; i < dualSideClasses.length; i++) {
            final ClassNode cn = readProductionClass(dualSideClasses[i]);
            checkNoClientOnlyReferences(cn, violations);
        }
        assertTrue(
            violations.isEmpty(),
            "Found forbidden client-only / GuiScreen / Interactable references:\n  - "
                + String.join("\n  - ", violations)
        );
    }

    @Test
    void loaderGateAndPluginContainZeroHardLinksToOptionalMods() throws Exception {
        final String[] bootstrapClasses = new String[] {
            "github/formlessdragon/appcompat/AppCompatGtCircuitMixinLoader",
            "github/formlessdragon/appcompat/bridge/gtcircuit/GtIntCircuitMixinGate",
            "github/formlessdragon/appcompat/mixin/gtcircuit/GtCircuitMixinPlugin"
        };

        final List<String> violations = new ArrayList<>();
        for (int i = 0; i < bootstrapClasses.length; i++) {
            final ClassNode cn = readProductionClass(bootstrapClasses[i]);
            checkNoOptionalModReferences(cn, violations);
        }
        assertTrue(
            violations.isEmpty(),
            "Found forbidden hard links to optional mods in loader/gate/plugin:\n  - "
                + String.join("\n  - ", violations)
        );
    }

    @Test
    void mixinInjectorMatchesRealGregTech2901IntCircuitBehaviourBytecode() throws Exception {
        // Verify MixinIntCircuitBehaviour annotation target & exact lambda descriptor
        final ClassNode mixinNode = readProductionClass(
            "github/formlessdragon/appcompat/mixin/gtcircuit/MixinIntCircuitBehaviour"
        );
        boolean foundInject = false;
        for (int i = 0; i < mixinNode.methods.size(); i++) {
            final MethodNode mn = mixinNode.methods.get(i);
            if ("appcompat$fixHeldCircuitSelectionSync".equals(mn.name)) {
                assertTrue((mn.access & Opcodes.ACC_STATIC) != 0, "Injector on static lambda must be static");
                assertNotNull(mn.visibleAnnotations, "Injector must carry @Inject");
                for (int a = 0; a < mn.visibleAnnotations.size(); a++) {
                    final AnnotationNode ann = mn.visibleAnnotations.get(a);
                    if ("Lorg/spongepowered/asm/mixin/injection/Inject;".equals(ann.desc)) {
                        foundInject = true;
                        final Object methodAttr = getAnnotationValue(ann, "method");
                        assertNotNull(methodAttr);
                        assertTrue(methodAttr.toString().contains(TARGET_METHOD_NAME + TARGET_METHOD_DESC),
                            "Injector method signature must match real lambda descriptor, got: " + methodAttr);
                    }
                }
            }
        }
        assertTrue(foundInject, "MixinIntCircuitBehaviour must define @Inject on lambda$buildUI$0");

        // Verify the real GregTech #2901 jar has that exact private static lambda and still exhibits the bug we patch
        assertTrue(Files.isRegularFile(STAGE5_GT_JAR), "Expected GregTech #2901 jar at " + STAGE5_GT_JAR);
        try (JarFile jf = new JarFile(STAGE5_GT_JAR.toFile())) {
            final JarEntry entry = jf.getJarEntry("gregtech/common/items/behaviors/IntCircuitBehaviour.class");
            assertNotNull(entry, "Missing IntCircuitBehaviour.class in GregTech jar");
            final ClassNode gtNode = new ClassNode(Opcodes.ASM9);
            try (InputStream in = jf.getInputStream(entry)) {
                new ClassReader(in).accept(gtNode, 0);
            }
            MethodNode targetLambda = null;
            for (int i = 0; i < gtNode.methods.size(); i++) {
                final MethodNode m = gtNode.methods.get(i);
                if (TARGET_METHOD_NAME.equals(m.name) && TARGET_METHOD_DESC.equals(m.desc)) {
                    targetLambda = m;
                    break;
                }
            }
            assertNotNull(targetLambda, "GregTech #2901 must contain " + TARGET_METHOD_NAME + TARGET_METHOD_DESC);
            assertTrue((targetLambda.access & Opcodes.ACC_STATIC) != 0, "Target lambda must be static");

            boolean seesHasShiftDown = false;
            boolean seesSetHeldItem = false;
            for (AbstractInsnNode insn = targetLambda.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof MethodInsnNode min) {
                    if ("com/cleanroommc/modularui/api/widget/Interactable".equals(min.owner)
                        && "hasShiftDown".equals(min.name)) {
                        seesHasShiftDown = true;
                    }
                    if ("net/minecraft/entity/player/EntityPlayer".equals(min.owner)
                        && ("func_184611_a".equals(min.name) || "setHeldItem".equals(min.name))) {
                        seesSetHeldItem = true;
                    }
                }
            }
            assertTrue(seesHasShiftDown, "Expected upstream GregTech #2901 lambda to call Interactable.hasShiftDown()");
            assertTrue(seesSetHeldItem, "Expected upstream GregTech #2901 lambda to call EntityPlayer.setHeldItem()");
        }
    }

    // -------------------------------------------------------------------------
    // Helpers & Stubs
    // -------------------------------------------------------------------------

    private static ItemStack circuitStack(final int config, final int count) {
        final ItemStack stack = new ItemStack(stubCircuitItem, count);
        final NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("Configuration", config);
        stack.setTagCompound(tag);
        return stack;
    }

    private static boolean isStubCircuit(@Nullable final ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getItem() == stubCircuitItem;
    }

    private static int getCircuitConfig(final ItemStack stack) {
        final NBTTagCompound tag = stack.getTagCompound();
        return tag != null ? tag.getInteger("Configuration") : -1;
    }

    private static ClassNode readProductionClass(final String internalName) throws IOException {
        try (InputStream in = GtIntCircuitRegressionTest.class.getClassLoader()
            .getResourceAsStream(internalName + ".class")) {
            assertNotNull(in, "Could not load class resource " + internalName + ".class");
            final ClassNode cn = new ClassNode(Opcodes.ASM9);
            new ClassReader(in).accept(cn, 0);
            return cn;
        }
    }

    @Nullable
    private static Object getAnnotationValue(final AnnotationNode ann, final String key) {
        if (ann.values == null) {
            return null;
        }
        for (int i = 0; i + 1 < ann.values.size(); i += 2) {
            if (key.equals(ann.values.get(i))) {
                return ann.values.get(i + 1);
            }
        }
        return null;
    }

    private static void checkNoClientOnlyReferences(final ClassNode cn, final List<String> violations) {
        checkSideOnlyClientAnnotations(cn.name, cn.visibleAnnotations, violations);
        checkSideOnlyClientAnnotations(cn.name, cn.invisibleAnnotations, violations);
        checkTypeForbidden(cn.name, cn.superName, true, violations);
        if (cn.interfaces != null) {
            for (int i = 0; i < cn.interfaces.size(); i++) {
                checkTypeForbidden(cn.name, cn.interfaces.get(i), true, violations);
            }
        }
        if (cn.fields != null) {
            for (int i = 0; i < cn.fields.size(); i++) {
                final FieldNode fn = cn.fields.get(i);
                checkSideOnlyClientAnnotations(cn.name + "." + fn.name, fn.visibleAnnotations, violations);
                checkSideOnlyClientAnnotations(cn.name + "." + fn.name, fn.invisibleAnnotations, violations);
                checkDescriptorForbidden(cn.name + "." + fn.name, fn.desc, true, violations);
            }
        }
        if (cn.methods != null) {
            for (int i = 0; i < cn.methods.size(); i++) {
                final MethodNode mn = cn.methods.get(i);
                final String where = cn.name + "." + mn.name + mn.desc;
                scanMethodForClientOnlyRefs(where, mn, violations);
            }
        }
    }

    private static void scanMethodForClientOnlyRefs(
        final String where,
        final MethodNode mn,
        final List<String> violations
    ) {
        checkSideOnlyClientAnnotations(where, mn.visibleAnnotations, violations);
        checkSideOnlyClientAnnotations(where, mn.invisibleAnnotations, violations);
        checkDescriptorForbidden(where, mn.desc, true, violations);
        if (mn.tryCatchBlocks != null) {
            for (int t = 0; t < mn.tryCatchBlocks.size(); t++) {
                final TryCatchBlockNode tcb = mn.tryCatchBlocks.get(t);
                if (tcb.type != null) {
                    checkTypeForbidden(where, tcb.type, true, violations);
                }
            }
        }
        for (AbstractInsnNode insn = mn.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn instanceof MethodInsnNode min) {
                checkTypeForbidden(where, min.owner, true, violations);
                checkDescriptorForbidden(where, min.desc, true, violations);
                if ("com/cleanroommc/modularui/api/widget/Interactable".equals(min.owner)
                    || "hasShiftDown".equals(min.name)
                    || "isShiftKeyDown".equals(min.name)
                    || "func_146272_n".equals(min.name)) {
                    violations.add(where + " invokes forbidden client keyboard/UI check: "
                        + min.owner + "." + min.name + min.desc);
                }
                if ("com/cleanroommc/modularui/utils/MouseData".equals(min.owner) && "create".equals(min.name)) {
                    violations.add(where + " invokes @SideOnly(CLIENT) MouseData.create");
                }
                if ("com/cleanroommc/modularui/drawable/ItemDrawable".equals(min.owner) && "draw".equals(min.name)) {
                    violations.add(where + " invokes @SideOnly(CLIENT) ItemDrawable.draw");
                }
            } else if (insn instanceof FieldInsnNode fin) {
                checkTypeForbidden(where, fin.owner, true, violations);
                checkDescriptorForbidden(where, fin.desc, true, violations);
            } else if (insn instanceof TypeInsnNode tin) {
                checkTypeForbidden(where, tin.desc, true, violations);
            } else if (insn instanceof MultiANewArrayInsnNode man) {
                checkDescriptorForbidden(where, man.desc, true, violations);
            } else if (insn instanceof LdcInsnNode ldc && ldc.cst instanceof Type t) {
                checkDescriptorForbidden(where, t.getDescriptor(), true, violations);
            } else if (insn instanceof InvokeDynamicInsnNode indy) {
                checkDescriptorForbidden(where, indy.desc, true, violations);
                if (indy.bsmArgs != null) {
                    for (int b = 0; b < indy.bsmArgs.length; b++) {
                        final Object arg = indy.bsmArgs[b];
                        if (arg instanceof Handle h) {
                            checkTypeForbidden(where, h.getOwner(), true, violations);
                            checkDescriptorForbidden(where, h.getDesc(), true, violations);
                        } else if (arg instanceof Type t) {
                            checkDescriptorForbidden(where, t.getDescriptor(), true, violations);
                        }
                    }
                }
            }
        }
    }

    private static void checkNoOptionalModReferences(final ClassNode cn, final List<String> violations) {
        checkTypeForbidden(cn.name, cn.superName, false, violations);
        if (cn.interfaces != null) {
            for (int i = 0; i < cn.interfaces.size(); i++) {
                checkTypeForbidden(cn.name, cn.interfaces.get(i), false, violations);
            }
        }
        if (cn.fields != null) {
            for (int i = 0; i < cn.fields.size(); i++) {
                checkDescriptorForbidden(cn.name + "." + cn.fields.get(i).name, cn.fields.get(i).desc, false, violations);
            }
        }
        if (cn.methods != null) {
            for (int i = 0; i < cn.methods.size(); i++) {
                final MethodNode mn = cn.methods.get(i);
                final String where = cn.name + "." + mn.name + mn.desc;
                checkDescriptorForbidden(where, mn.desc, false, violations);
                for (AbstractInsnNode insn = mn.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof MethodInsnNode min) {
                        checkTypeForbidden(where, min.owner, false, violations);
                        checkDescriptorForbidden(where, min.desc, false, violations);
                    } else if (insn instanceof FieldInsnNode fin) {
                        checkTypeForbidden(where, fin.owner, false, violations);
                        checkDescriptorForbidden(where, fin.desc, false, violations);
                    } else if (insn instanceof TypeInsnNode tin) {
                        checkTypeForbidden(where, tin.desc, false, violations);
                    } else if (insn instanceof LdcInsnNode ldc && ldc.cst instanceof Type t) {
                        checkDescriptorForbidden(where, t.getDescriptor(), false, violations);
                    }
                }
            }
        }
    }

    private static void checkSideOnlyClientAnnotations(
        final String where,
        @Nullable final List<AnnotationNode> annotations,
        final List<String> violations
    ) {
        if (annotations == null) {
            return;
        }
        for (int i = 0; i < annotations.size(); i++) {
            final AnnotationNode ann = annotations.get(i);
            if ("Lnet/minecraftforge/fml/relauncher/SideOnly;".equals(ann.desc)) {
                violations.add(where + " is annotated with @SideOnly");
            }
        }
    }

    private static void checkTypeForbidden(
        final String where,
        @Nullable final String internalName,
        final boolean clientOnlyCheck,
        final List<String> violations
    ) {
        if (internalName == null) {
            return;
        }
        final String clean = internalName.startsWith("[") ? Type.getType(internalName).getElementType().getInternalName() : internalName;
        if (clean.startsWith("net/minecraft/client/")
            || clean.startsWith("org/lwjgl/")
            || clean.startsWith("org/lwjglx/")
            || "com/cleanroommc/modularui/api/widget/Interactable".equals(clean)) {
            violations.add(where + " references client-only type " + clean);
        }
        if (!clientOnlyCheck
            && (clean.startsWith("gregtech/")
                || clean.startsWith("com/cleanroommc/modularui/")
                || clean.startsWith("gregtechlite/")
                || clean.startsWith("ae2/"))) {
            violations.add(where + " has hard link to optional mod type " + clean);
        }
    }

    private static void checkDescriptorForbidden(
        final String where,
        @Nullable final String desc,
        final boolean clientOnlyCheck,
        final List<String> violations
    ) {
        if (desc == null) {
            return;
        }
        if (desc.startsWith("(")) {
            final Type[] args = Type.getArgumentTypes(desc);
            for (int i = 0; i < args.length; i++) {
                checkAsmType(where, args[i], clientOnlyCheck, violations);
            }
            checkAsmType(where, Type.getReturnType(desc), clientOnlyCheck, violations);
        } else {
            checkAsmType(where, Type.getType(desc), clientOnlyCheck, violations);
        }
    }

    private static void checkAsmType(
        final String where,
        final Type type,
        final boolean clientOnlyCheck,
        final List<String> violations
    ) {
        final Type elem = type.getSort() == Type.ARRAY ? type.getElementType() : type;
        if (elem.getSort() == Type.OBJECT) {
            checkTypeForbidden(where, elem.getInternalName(), clientOnlyCheck, violations);
        }
    }

    private static final class RecordingContainer extends Container {
        int detectAndSendChangesCalls;

        @Override
        public boolean canInteractWith(@Nonnull final EntityPlayer playerIn) {
            return true;
        }

        @Override
        public void detectAndSendChanges() {
            this.detectAndSendChangesCalls++;
            super.detectAndSendChanges();
        }
    }

    private static final class StubWorld extends World {
        StubWorld(final boolean remote) {
            super(new SaveHandlerMP(), new WorldInfo(new NBTTagCompound()), new WorldProviderSurface(), new Profiler(), remote);
            this.provider.setWorld(this);
        }

        @Nonnull
        @Override
        public BlockPos getSpawnPoint() {
            return BlockPos.ORIGIN;
        }

        @Nonnull
        @Override
        protected IChunkProvider createChunkProvider() {
            throw new UnsupportedOperationException("not used");
        }

        @Override
        protected boolean isChunkLoaded(final int x, final int z, final boolean allowEmpty) {
            return true;
        }
    }

    private static final class StubPlayer extends EntityPlayer {
        StubPlayer(final World world) {
            super(world, new GameProfile(UUID.randomUUID(), "CircuitTester"));
        }

        @Override
        public boolean isSpectator() {
            return false;
        }

        @Override
        public boolean isCreative() {
            return false;
        }
    }
}
