package github.formlessdragon.appcompat.bridge.gtcircuit;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import github.formlessdragon.appcompat.bridge.gtcircuit.GtGhostCircuitSelectorLayout.ClickOutcome;
import io.netty.buffer.Unpooled;
import net.minecraft.network.PacketBuffer;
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
import org.objectweb.asm.tree.TableSwitchInsnNode;
import org.objectweb.asm.tree.TryCatchBlockNode;
import org.objectweb.asm.tree.TypeInsnNode;

import javax.annotation.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Isolated offline regression + bytecode guard suite for GregTech #2901 legacy MUI1
 * {@code GhostCircuitSlotWidget} Shift+Left-Click selector overlay fix (item:149).
 */
class GtGhostCircuitSelectorRegressionTest {

    private static final Path STAGE5_GT_JAR =
        Paths.get("..", "gtlite-minimal-test", "stage5", "full", "mods", "gregtech-1.12.2-master-#2901.jar");

    // -------------------------------------------------------------------------
    // 1. Packet codec round-trip matching GhostCircuitSlotWidget.handleClientAction
    // -------------------------------------------------------------------------

    @Test
    void packetCodecEncodesAndDecodesAllCircuitsZeroThrough32AndClear() {
        for (int circuit = 0; circuit <= 32; circuit++) {
            assertTrue(GtGhostCircuitPacketCodec.isValidCircuitValue(circuit));
            final int actionId = GtGhostCircuitPacketCodec.actionIdForValue(circuit);
            assertEquals(GtGhostCircuitPacketCodec.ACTION_SET_TO_N, actionId,
                "Circuit " + circuit + " must use existing SET_TO_N=3 packet");

            final PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
            final Consumer<PacketBuffer> writer = GtGhostCircuitPacketCodec.writerForValue(circuit);
            writer.accept(buf);
            assertTrue(buf.readableBytes() > 0, "SET_TO_N must write VarInt payload for circuit " + circuit);

            final int decoded = GtGhostCircuitPacketCodec.decodeServerAction(actionId, buf);
            assertEquals(circuit, decoded, "Server decode must reproduce exact circuit " + circuit);
            assertEquals(0, buf.readableBytes(), "All written payload bytes must be consumed");
            buf.release();
        }

        // Clear (-1) uses SET_TO_EMPTY=2 with empty payload
        assertTrue(GtGhostCircuitPacketCodec.isValidCircuitValue(GtGhostCircuitPacketCodec.NO_CONFIG));
        assertEquals(
            GtGhostCircuitPacketCodec.ACTION_SET_TO_EMPTY,
            GtGhostCircuitPacketCodec.actionIdForValue(GtGhostCircuitPacketCodec.NO_CONFIG)
        );
        final PacketBuffer clearBuf = new PacketBuffer(Unpooled.buffer());
        GtGhostCircuitPacketCodec.writerForValue(GtGhostCircuitPacketCodec.NO_CONFIG).accept(clearBuf);
        assertEquals(0, clearBuf.readableBytes(), "SET_TO_EMPTY must write zero payload bytes");
        assertEquals(
            GtGhostCircuitPacketCodec.NO_CONFIG,
            GtGhostCircuitPacketCodec.decodeServerAction(GtGhostCircuitPacketCodec.ACTION_SET_TO_EMPTY, clearBuf)
        );
        clearBuf.release();

        // Legacy SET_TO_ZERO=1 decodes to 0
        final PacketBuffer zeroBuf = new PacketBuffer(Unpooled.buffer());
        assertEquals(0, GtGhostCircuitPacketCodec.decodeServerAction(GtGhostCircuitPacketCodec.ACTION_SET_TO_ZERO, zeroBuf));
        zeroBuf.release();
    }

    @Test
    void packetCodecRejectsOutOfRangeValuesAndMalformedPayloads() {
        final int[] invalidValues = new int[] {Integer.MIN_VALUE, -100, -2, 33, 64, Integer.MAX_VALUE};
        for (int i = 0; i < invalidValues.length; i++) {
            final int bad = invalidValues[i];
            assertFalse(GtGhostCircuitPacketCodec.isValidCircuitValue(bad));
            assertThrows(IllegalArgumentException.class, () -> GtGhostCircuitPacketCodec.actionIdForValue(bad));
            assertThrows(IllegalArgumentException.class, () -> GtGhostCircuitPacketCodec.writerForValue(bad));
            assertThrows(IllegalArgumentException.class, () -> GtGhostCircuitPacketCodec.encodePayload(bad, null));

            final PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
            buf.writeVarInt(bad);
            assertEquals(
                Integer.MIN_VALUE,
                GtGhostCircuitPacketCodec.decodeServerAction(GtGhostCircuitPacketCodec.ACTION_SET_TO_N, buf)
            );
            buf.release();
        }

        final PacketBuffer emptyBuf = new PacketBuffer(Unpooled.buffer());
        assertEquals(
            Integer.MIN_VALUE,
            GtGhostCircuitPacketCodec.decodeServerAction(GtGhostCircuitPacketCodec.ACTION_SET_TO_N, emptyBuf)
        );
        assertEquals(
            Integer.MIN_VALUE,
            GtGhostCircuitPacketCodec.decodeServerAction(99, emptyBuf)
        );
        emptyBuf.release();
    }

    // -------------------------------------------------------------------------
    // 2. Selector overlay layout, hit-testing, click & keyboard interaction
    // -------------------------------------------------------------------------

    @Test
    void layoutMapsAll33CircuitsAndClearCellInsidePanelWithoutOverlap() {
        final int screenW = 427;
        final int screenH = 240;
        final int left = GtGhostCircuitSelectorLayout.panelLeft(screenW);
        final int top = GtGhostCircuitSelectorLayout.panelTop(screenH);

        final Set<String> occupiedCells = new HashSet<>();
        for (int circuit = 0; circuit <= 32; circuit++) {
            final int col = GtGhostCircuitSelectorLayout.circuitCol(circuit);
            final int row = GtGhostCircuitSelectorLayout.circuitRow(circuit);
            assertTrue(occupiedCells.add(col + "," + row), "Duplicate grid cell for circuit " + circuit);

            final int cx = GtGhostCircuitSelectorLayout.cellX(left, col);
            final int cy = GtGhostCircuitSelectorLayout.cellY(top, row);
            assertTrue(GtGhostCircuitSelectorLayout.isInsidePanel(screenW, screenH, cx, cy));
            assertTrue(GtGhostCircuitSelectorLayout.isInsidePanel(screenW, screenH, cx + 17, cy + 17));
            assertEquals(circuit, GtGhostCircuitSelectorLayout.circuitIndexAt(screenW, screenH, cx + 9, cy + 9));
            assertEquals(circuit, GtGhostCircuitSelectorLayout.circuitIndexAt(screenW, screenH, cx, cy));
            assertEquals(circuit, GtGhostCircuitSelectorLayout.circuitIndexAt(screenW, screenH, cx + 17, cy + 17));
            assertFalse(GtGhostCircuitSelectorLayout.isOverClearCell(screenW, screenH, cx + 9, cy + 9));
        }

        // Unoccupied cells (6,3) and (7,3) return -1 and are not Clear
        final int empty6X = GtGhostCircuitSelectorLayout.cellX(left, 6) + 9;
        final int empty7X = GtGhostCircuitSelectorLayout.cellX(left, 7) + 9;
        final int row3Y = GtGhostCircuitSelectorLayout.cellY(top, 3) + 9;
        assertEquals(-1, GtGhostCircuitSelectorLayout.circuitIndexAt(screenW, screenH, empty6X, row3Y));
        assertEquals(-1, GtGhostCircuitSelectorLayout.circuitIndexAt(screenW, screenH, empty7X, row3Y));
        assertFalse(GtGhostCircuitSelectorLayout.isOverClearCell(screenW, screenH, empty6X, row3Y));
        assertFalse(GtGhostCircuitSelectorLayout.isOverClearCell(screenW, screenH, empty7X, row3Y));

        // Clear cell (8,3) is distinct from all 33 circuits
        assertTrue(occupiedCells.add(GtGhostCircuitSelectorLayout.CLEAR_COL + "," + GtGhostCircuitSelectorLayout.CLEAR_ROW));
        final int clearX = GtGhostCircuitSelectorLayout.cellX(left, GtGhostCircuitSelectorLayout.CLEAR_COL) + 9;
        final int clearY = GtGhostCircuitSelectorLayout.cellY(top, GtGhostCircuitSelectorLayout.CLEAR_ROW) + 9;
        assertEquals(-1, GtGhostCircuitSelectorLayout.circuitIndexAt(screenW, screenH, clearX, clearY));
        assertTrue(GtGhostCircuitSelectorLayout.isOverClearCell(screenW, screenH, clearX, clearY));
    }

    @Test
    void clickHandlingSelectsZeroThrough32ClearsAndClosesAsExpected() {
        final int screenW = 427;
        final int screenH = 240;
        final int left = GtGhostCircuitSelectorLayout.panelLeft(screenW);
        final int top = GtGhostCircuitSelectorLayout.panelTop(screenH);
        final RecordingSlotTarget target = new RecordingSlotTarget();

        // Normal click on circuit 0 (previously unreachable via MUI1 slot!) keeps panel open
        final int c0X = GtGhostCircuitSelectorLayout.cellX(left, 0) + 9;
        final int c0Y = GtGhostCircuitSelectorLayout.cellY(top, 0) + 9;
        assertEquals(
            ClickOutcome.SELECTED_KEEP_OPEN,
            GtGhostCircuitSelectorLayout.handleMouseClick(target, screenW, screenH, c0X, c0Y, 0, false)
        );
        assertEquals(0, target.currentValue);
        assertEquals(List.of(0), target.appliedValues);

        // Shift+click on circuit 24 selects and closes
        final int c24X = GtGhostCircuitSelectorLayout.cellX(left, GtGhostCircuitSelectorLayout.circuitCol(24)) + 9;
        final int c24Y = GtGhostCircuitSelectorLayout.cellY(top, GtGhostCircuitSelectorLayout.circuitRow(24)) + 9;
        assertEquals(
            ClickOutcome.SELECTED_AND_CLOSED,
            GtGhostCircuitSelectorLayout.handleMouseClick(target, screenW, screenH, c24X, c24Y, 0, true)
        );
        assertEquals(24, target.currentValue);

        // Left-click Clear cell clears to -1
        final int clearX = GtGhostCircuitSelectorLayout.cellX(left, GtGhostCircuitSelectorLayout.CLEAR_COL) + 9;
        final int clearY = GtGhostCircuitSelectorLayout.cellY(top, GtGhostCircuitSelectorLayout.CLEAR_ROW) + 9;
        assertEquals(
            ClickOutcome.SELECTED_KEEP_OPEN,
            GtGhostCircuitSelectorLayout.handleMouseClick(target, screenW, screenH, clearX, clearY, 0, false)
        );
        assertEquals(GtGhostCircuitPacketCodec.NO_CONFIG, target.currentValue);

        // Select 32, then right-click preview slot with Shift to clear & close
        final int c32X = GtGhostCircuitSelectorLayout.cellX(left, GtGhostCircuitSelectorLayout.circuitCol(32)) + 9;
        final int c32Y = GtGhostCircuitSelectorLayout.cellY(top, GtGhostCircuitSelectorLayout.circuitRow(32)) + 9;
        assertEquals(
            ClickOutcome.SELECTED_KEEP_OPEN,
            GtGhostCircuitSelectorLayout.handleMouseClick(target, screenW, screenH, c32X, c32Y, 0, false)
        );
        assertEquals(32, target.currentValue);
        final int previewX = left + GtGhostCircuitSelectorLayout.PREVIEW_OFFSET_X + 9;
        final int previewY = top + GtGhostCircuitSelectorLayout.PREVIEW_OFFSET_Y + 9;
        assertEquals(
            ClickOutcome.SELECTED_AND_CLOSED,
            GtGhostCircuitSelectorLayout.handleMouseClick(target, screenW, screenH, previewX, previewY, 1, true)
        );
        assertEquals(GtGhostCircuitPacketCodec.NO_CONFIG, target.currentValue);

        // Click Close button closes without modifying target
        final int appliedBefore = target.appliedValues.size();
        final int closeX = left + GtGhostCircuitSelectorLayout.CLOSE_OFFSET_X + 6;
        final int closeY = top + GtGhostCircuitSelectorLayout.CLOSE_OFFSET_Y + 6;
        assertEquals(
            ClickOutcome.CLOSED,
            GtGhostCircuitSelectorLayout.handleMouseClick(target, screenW, screenH, closeX, closeY, 0, false)
        );
        assertEquals(appliedBefore, target.appliedValues.size());

        // Click outside panel closes without modifying target
        assertEquals(
            ClickOutcome.CLOSED,
            GtGhostCircuitSelectorLayout.handleMouseClick(target, screenW, screenH, left - 5, top - 5, 0, false)
        );
        assertEquals(appliedBefore, target.appliedValues.size());

        // Click panel background is ignored (stays open)
        assertEquals(
            ClickOutcome.IGNORED,
            GtGhostCircuitSelectorLayout.handleMouseClick(target, screenW, screenH, left + 10, top + 25, 0, false)
        );
        assertEquals(appliedBefore, target.appliedValues.size());

        // ESC and inventory key close; other keys do not
        assertTrue(GtGhostCircuitSelectorLayout.shouldCloseOnKey(GtGhostCircuitSelectorLayout.KEY_ESCAPE, 18));
        assertTrue(GtGhostCircuitSelectorLayout.shouldCloseOnKey(18, 18));
        assertFalse(GtGhostCircuitSelectorLayout.shouldCloseOnKey(30, 18));
    }

    // -------------------------------------------------------------------------
    // 3. Dedicated-server safety & mixin config bytecode guards
    // -------------------------------------------------------------------------

    @Test
    void clientMixinsAreStrictlyInClientSectionAndDualSideClassesHaveZeroClientRefs() throws Exception {
        final String config = GtIntCircuitMixinGate.GT_CIRCUIT_MIXIN_CONFIG;
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(config)) {
            assertNotNull(in, "Missing mixin config " + config);
            final JsonObject obj = new JsonParser()
                .parse(new InputStreamReader(in, StandardCharsets.UTF_8))
                .getAsJsonObject();
            assertFalse(obj.get("required").getAsBoolean(), "Optional gregtech mixin config must set required=false");
            final JsonArray mixins = obj.getAsJsonArray("mixins");
            final JsonArray client = obj.getAsJsonArray("client");
            final JsonArray server = obj.getAsJsonArray("server");

            assertTrue(jsonArrayContains(mixins, "MixinIntCircuitBehaviour"));
            assertFalse(jsonArrayContains(mixins, "MixinGhostCircuitSlotWidget"),
                "Client-only MixinGhostCircuitSlotWidget must never be listed in dual-side mixins");
            assertFalse(jsonArrayContains(mixins, "MixinModularUIGui"),
                "Client-only MixinModularUIGui must never be listed in dual-side mixins");

            assertTrue(jsonArrayContains(client, "MixinGhostCircuitSlotWidget"));
            assertTrue(jsonArrayContains(client, "MixinModularUIGui"));
            assertEquals(0, server.size());
        }

        // Verify all dual-side / shared gtcircuit classes carry zero client-only references
        final String[] dualSideClasses = new String[] {
            "github/formlessdragon/appcompat/AppCompatGtCircuitMixinLoader",
            "github/formlessdragon/appcompat/bridge/gtcircuit/GtIntCircuitMixinGate",
            "github/formlessdragon/appcompat/bridge/gtcircuit/GtIntCircuitRuntimeBridge",
            "github/formlessdragon/appcompat/bridge/gtcircuit/GtGhostCircuitPacketCodec",
            "github/formlessdragon/appcompat/bridge/gtcircuit/GtGhostCircuitSlotTarget",
            "github/formlessdragon/appcompat/bridge/gtcircuit/GtGhostCircuitOverlayHost",
            "github/formlessdragon/appcompat/bridge/gtcircuit/GtGhostCircuitSelectorLayout",
            "github/formlessdragon/appcompat/mixin/gtcircuit/GtCircuitMixinPlugin",
            "github/formlessdragon/appcompat/mixin/gtcircuit/MixinIntCircuitBehaviour"
        };

        final List<String> violations = new ArrayList<>();
        for (int i = 0; i < dualSideClasses.length; i++) {
            final ClassNode cn = readProductionClass(dualSideClasses[i]);
            checkNoClientReferences(cn, violations);
        }
        assertTrue(
            violations.isEmpty(),
            "Found forbidden client-only references in dual-side gtcircuit classes:\n  - "
                + String.join("\n  - ", violations)
        );

        // Verify client bridge carries @SideOnly(CLIENT)
        final ClassNode clientBridge = readProductionClass(
            "github/formlessdragon/appcompat/bridge/gtcircuit/client/GtGhostCircuitSelectorClientBridge"
        );
        boolean hasSideOnlyClient = false;
        if (clientBridge.visibleAnnotations != null) {
            for (int i = 0; i < clientBridge.visibleAnnotations.size(); i++) {
                final AnnotationNode ann = clientBridge.visibleAnnotations.get(i);
                if ("Lnet/minecraftforge/fml/relauncher/SideOnly;".equals(ann.desc)) {
                    hasSideOnlyClient = true;
                }
            }
        }
        assertTrue(hasSideOnlyClient, "GtGhostCircuitSelectorClientBridge must be annotated @SideOnly(Side.CLIENT)");
    }

    // -------------------------------------------------------------------------
    // 4. Real GregTech #2901 jar bytecode contract verification
    // -------------------------------------------------------------------------

    @Test
    void clientMixinsMatchRealGregTech2901GhostCircuitSlotWidgetAndModularUIGuiBytecode() throws Exception {
        assertTrue(Files.isRegularFile(STAGE5_GT_JAR), "Expected GregTech #2901 jar at " + STAGE5_GT_JAR);

        try (JarFile jf = new JarFile(STAGE5_GT_JAR.toFile())) {
            // 1. Verify GhostCircuitSlotWidget target fields & methods in GregTech #2901
            final ClassNode ghostSlotNode = readJarClass(jf, "gregtech/api/gui/widgets/GhostCircuitSlotWidget.class");
            boolean hasCircuitInventoryField = false;
            for (int i = 0; i < ghostSlotNode.fields.size(); i++) {
                final FieldNode fn = ghostSlotNode.fields.get(i);
                if ("circuitInventory".equals(fn.name)
                    && "Lgregtech/api/capability/impl/GhostCircuitItemStackHandler;".equals(fn.desc)) {
                    hasCircuitInventoryField = true;
                }
            }
            assertTrue(hasCircuitInventoryField, "Expected GhostCircuitSlotWidget.circuitInventory field");

            final MethodNode mouseClicked = findMethod(ghostSlotNode, "mouseClicked", "(III)Z");
            assertNotNull(mouseClicked, "Expected GhostCircuitSlotWidget.mouseClicked(III)Z");
            boolean callsTooltipShiftDown = false;
            for (AbstractInsnNode insn = mouseClicked.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof MethodInsnNode min
                    && "gregtech/client/utils/TooltipHelper".equals(min.owner)
                    && "isShiftDown".equals(min.name)) {
                    callsTooltipShiftDown = true;
                }
            }
            assertTrue(callsTooltipShiftDown, "Expected upstream GhostCircuitSlotWidget.mouseClicked to call TooltipHelper.isShiftDown()");

            final MethodNode handleClientAction = findMethod(
                ghostSlotNode,
                "handleClientAction",
                "(ILnet/minecraft/network/PacketBuffer;)V"
            );
            assertNotNull(handleClientAction, "Expected GhostCircuitSlotWidget.handleClientAction");
            boolean hasSwitch1To3 = false;
            for (AbstractInsnNode insn = handleClientAction.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof TableSwitchInsnNode tsw && tsw.min == 1 && tsw.max == 3) {
                    hasSwitch1To3 = true;
                }
            }
            assertTrue(hasSwitch1To3, "Expected GhostCircuitSlotWidget.handleClientAction tableswitch 1..3 (SET_TO_ZERO/EMPTY/N)");

            // 2. Verify ModularUIGui exact SRG + mod methods targeted by MixinModularUIGui
            final ClassNode modularUiGuiNode = readJarClass(jf, "gregtech/api/gui/impl/ModularUIGui.class");
            assertNotNull(findMethod(modularUiGuiNode, "setHoveredSlot", "(Lnet/minecraft/inventory/Slot;)V"));
            assertNotNull(findMethod(modularUiGuiNode, "func_146979_b", "(II)V"));
            assertNotNull(findMethod(modularUiGuiNode, "func_73863_a", "(IIF)V"));
            assertNotNull(findMethod(modularUiGuiNode, "func_73864_a", "(III)V"));
            assertNotNull(findMethod(modularUiGuiNode, "func_146286_b", "(III)V"));
            assertNotNull(findMethod(modularUiGuiNode, "func_146273_a", "(IIIJ)V"));
            assertNotNull(findMethod(modularUiGuiNode, "mouseWheelMove", "(III)V"));
            assertNotNull(findMethod(modularUiGuiNode, "func_73869_a", "(CI)V"));
            assertNotNull(findMethod(modularUiGuiNode, "func_146281_b", "()V"));
        }

        // 3. Verify MixinGhostCircuitSlotWidget and MixinModularUIGui @Inject annotations
        final ClassNode ghostMixin = readProductionClass(
            "github/formlessdragon/appcompat/mixin/gtcircuit/MixinGhostCircuitSlotWidget"
        );
        assertTrue(hasInjectOnMethod(ghostMixin, "mouseClicked(III)Z"),
            "MixinGhostCircuitSlotWidget must inject into mouseClicked(III)Z");

        final ClassNode guiMixin = readProductionClass(
            "github/formlessdragon/appcompat/mixin/gtcircuit/MixinModularUIGui"
        );
        assertTrue(hasInjectOnMethod(guiMixin, "func_146979_b(II)V"));
        assertTrue(hasInjectOnMethod(guiMixin, "func_73863_a(IIF)V"));
        assertTrue(hasInjectOnMethod(guiMixin, "func_73864_a(III)V"));
        assertTrue(hasInjectOnMethod(guiMixin, "func_146286_b(III)V"));
        assertTrue(hasInjectOnMethod(guiMixin, "func_146273_a(IIIJ)V"));
        assertTrue(hasInjectOnMethod(guiMixin, "mouseWheelMove(III)V"));
        assertTrue(hasInjectOnMethod(guiMixin, "func_73869_a(CI)V"));
        assertTrue(hasInjectOnMethod(guiMixin, "func_146281_b()V"));
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static final class RecordingSlotTarget implements GtGhostCircuitSlotTarget {
        int currentValue = GtGhostCircuitPacketCodec.NO_CONFIG;
        final List<Integer> appliedValues = new ArrayList<>();

        @Override
        public int appcompat$getGhostCircuitValue() {
            return this.currentValue;
        }

        @Override
        public boolean appcompat$applyGhostCircuitSelection(final int circuitValue) {
            if (!GtGhostCircuitPacketCodec.isValidCircuitValue(circuitValue)) {
                return false;
            }
            this.currentValue = circuitValue;
            this.appliedValues.add(circuitValue);
            return true;
        }
    }

    private static boolean jsonArrayContains(final JsonArray arr, final String expected) {
        for (int i = 0; i < arr.size(); i++) {
            if (expected.equals(arr.get(i).getAsString())) {
                return true;
            }
        }
        return false;
    }

    private static ClassNode readProductionClass(final String internalName) throws IOException {
        try (InputStream in = GtGhostCircuitSelectorRegressionTest.class.getClassLoader()
            .getResourceAsStream(internalName + ".class")) {
            assertNotNull(in, "Could not load class resource " + internalName + ".class");
            final ClassNode cn = new ClassNode(Opcodes.ASM9);
            new ClassReader(in).accept(cn, 0);
            return cn;
        }
    }

    private static ClassNode readJarClass(final JarFile jf, final String entryName) throws IOException {
        final JarEntry entry = jf.getJarEntry(entryName);
        assertNotNull(entry, "Missing jar entry " + entryName);
        final ClassNode cn = new ClassNode(Opcodes.ASM9);
        try (InputStream in = jf.getInputStream(entry)) {
            new ClassReader(in).accept(cn, 0);
        }
        return cn;
    }

    @Nullable
    private static MethodNode findMethod(final ClassNode cn, final String name, final String desc) {
        for (int i = 0; i < cn.methods.size(); i++) {
            final MethodNode mn = cn.methods.get(i);
            if (name.equals(mn.name) && desc.equals(mn.desc)) {
                return mn;
            }
        }
        return null;
    }

    private static boolean hasInjectOnMethod(final ClassNode mixinNode, final String expectedMethodSig) {
        for (int i = 0; i < mixinNode.methods.size(); i++) {
            final MethodNode mn = mixinNode.methods.get(i);
            if (mn.visibleAnnotations == null) {
                continue;
            }
            for (int a = 0; a < mn.visibleAnnotations.size(); a++) {
                final AnnotationNode ann = mn.visibleAnnotations.get(a);
                if ("Lorg/spongepowered/asm/mixin/injection/Inject;".equals(ann.desc) && ann.values != null) {
                    for (int v = 0; v + 1 < ann.values.size(); v += 2) {
                        if ("method".equals(ann.values.get(v))
                            && String.valueOf(ann.values.get(v + 1)).contains(expectedMethodSig)) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    private static void checkNoClientReferences(final ClassNode cn, final List<String> violations) {
        checkSideOnlyAnnotations(cn.name, cn.visibleAnnotations, violations);
        checkSideOnlyAnnotations(cn.name, cn.invisibleAnnotations, violations);
        checkTypeForbidden(cn.name, cn.superName, violations);
        if (cn.interfaces != null) {
            for (int i = 0; i < cn.interfaces.size(); i++) {
                checkTypeForbidden(cn.name, cn.interfaces.get(i), violations);
            }
        }
        if (cn.fields != null) {
            for (int i = 0; i < cn.fields.size(); i++) {
                final FieldNode fn = cn.fields.get(i);
                checkSideOnlyAnnotations(cn.name + "." + fn.name, fn.visibleAnnotations, violations);
                checkSideOnlyAnnotations(cn.name + "." + fn.name, fn.invisibleAnnotations, violations);
                checkDescriptorForbidden(cn.name + "." + fn.name, fn.desc, violations);
            }
        }
        if (cn.methods != null) {
            for (int i = 0; i < cn.methods.size(); i++) {
                final MethodNode mn = cn.methods.get(i);
                final String where = cn.name + "." + mn.name + mn.desc;
                checkSideOnlyAnnotations(where, mn.visibleAnnotations, violations);
                checkSideOnlyAnnotations(where, mn.invisibleAnnotations, violations);
                checkDescriptorForbidden(where, mn.desc, violations);
                if (mn.tryCatchBlocks != null) {
                    for (int t = 0; t < mn.tryCatchBlocks.size(); t++) {
                        final TryCatchBlockNode tcb = mn.tryCatchBlocks.get(t);
                        if (tcb.type != null) {
                            checkTypeForbidden(where, tcb.type, violations);
                        }
                    }
                }
                for (AbstractInsnNode insn = mn.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof MethodInsnNode min) {
                        checkTypeForbidden(where, min.owner, violations);
                        checkDescriptorForbidden(where, min.desc, violations);
                    } else if (insn instanceof FieldInsnNode fin) {
                        checkTypeForbidden(where, fin.owner, violations);
                        checkDescriptorForbidden(where, fin.desc, violations);
                    } else if (insn instanceof TypeInsnNode tin) {
                        checkTypeForbidden(where, tin.desc, violations);
                    } else if (insn instanceof MultiANewArrayInsnNode man) {
                        checkDescriptorForbidden(where, man.desc, violations);
                    } else if (insn instanceof LdcInsnNode ldc && ldc.cst instanceof Type t) {
                        checkDescriptorForbidden(where, t.getDescriptor(), violations);
                    } else if (insn instanceof InvokeDynamicInsnNode indy) {
                        checkDescriptorForbidden(where, indy.desc, violations);
                        if (indy.bsmArgs != null) {
                            for (int b = 0; b < indy.bsmArgs.length; b++) {
                                final Object arg = indy.bsmArgs[b];
                                if (arg instanceof Handle h) {
                                    checkTypeForbidden(where, h.getOwner(), violations);
                                    checkDescriptorForbidden(where, h.getDesc(), violations);
                                } else if (arg instanceof Type t) {
                                    checkDescriptorForbidden(where, t.getDescriptor(), violations);
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private static void checkSideOnlyAnnotations(
        final String where,
        @Nullable final List<AnnotationNode> annotations,
        final List<String> violations
    ) {
        if (annotations == null) {
            return;
        }
        for (int i = 0; i < annotations.size(); i++) {
            if ("Lnet/minecraftforge/fml/relauncher/SideOnly;".equals(annotations.get(i).desc)) {
                violations.add(where + " is annotated with @SideOnly");
            }
        }
    }

    private static void checkTypeForbidden(
        final String where,
        @Nullable final String internalName,
        final List<String> violations
    ) {
        if (internalName == null) {
            return;
        }
        final String clean = internalName.startsWith("[")
            ? Type.getType(internalName).getElementType().getInternalName()
            : internalName;
        if (clean.startsWith("net/minecraft/client/")
            || clean.startsWith("org/lwjgl/")
            || clean.startsWith("org/lwjglx/")
            || clean.startsWith("gregtech/client/")
            || clean.startsWith("github/formlessdragon/appcompat/bridge/gtcircuit/client/")
            || "com/cleanroommc/modularui/api/widget/Interactable".equals(clean)) {
            violations.add(where + " references client-only type " + clean);
        }
    }

    private static void checkDescriptorForbidden(
        final String where,
        @Nullable final String desc,
        final List<String> violations
    ) {
        if (desc == null) {
            return;
        }
        if (desc.startsWith("(")) {
            final Type[] args = Type.getArgumentTypes(desc);
            for (int i = 0; i < args.length; i++) {
                checkAsmType(where, args[i], violations);
            }
            checkAsmType(where, Type.getReturnType(desc), violations);
        } else {
            checkAsmType(where, Type.getType(desc), violations);
        }
    }

    private static void checkAsmType(final String where, final Type type, final List<String> violations) {
        final Type elem = type.getSort() == Type.ARRAY ? type.getElementType() : type;
        if (elem.getSort() == Type.OBJECT) {
            checkTypeForbidden(where, elem.getInternalName(), violations);
        }
    }
}
