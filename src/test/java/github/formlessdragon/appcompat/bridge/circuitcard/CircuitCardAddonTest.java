package github.formlessdragon.appcompat.bridge.circuitcard;

import ae2.api.client.PatternRecipeTransferEvent;
import ae2.api.client.PatternRecipeTransferSlot;
import ae2.api.config.Actionable;
import ae2.api.config.PatternProviderInsertionMode;
import ae2.api.crafting.IPatternDetails;
import ae2.api.implementations.blockentities.ICraftingMachine;
import ae2.api.implementations.blockentities.PatternContainerGroup;
import ae2.api.stacks.AEKey;
import ae2.api.stacks.AEKeyType;
import ae2.api.stacks.GenericStack;
import ae2.api.stacks.KeyCounter;
import ae2.client.gui.Icon;
import ae2.client.gui.widgets.ToggleButton;
import ae2.container.me.patternencode.ContainerPatternEncodingTerm;
import ae2.helpers.patternprovider.PatternProviderTarget;
import ae2.parts.encoding.EncodingMode;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import github.formlessdragon.appcompat.AppCompatCircuitCardMixinLoader;
import github.formlessdragon.appcompat.AppCompatMixinDecisions;
import github.formlessdragon.appcompat.bridge.circuitcard.client.CircuitCardHeiTransferClientBridge;
import github.formlessdragon.appcompat.mixin.circuitcard.CircuitCardMixinPlugin;
import gregtech.api.capability.impl.GhostCircuitItemStackHandler;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;
import sun.misc.Unsafe;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Offline regression suite for optional {@code appcompat.circuit-card.mixin.json} (item:80).
 */
class CircuitCardAddonTest {

    @TempDir
    Path tempDir;

    @AfterEach
    void tearDown() {
        CircuitCardMixinPlugin.setModLoadedSupplierForTesting(null);
        CircuitEncodingPreferenceStore.resetForTesting(null);
        CircuitCardRuntimeGuard.setTestOverrides(null, null);
        CircuitCardRuntimeGuard.setCircuitPatternAdapterOverridesForTesting(null, null, null);
        CircuitCardRuntimeGuard.bindAe2GtAddonPatternHandlesForTesting(null);
        CircuitCardRuntimeGuard.clearAllPendingSendBindingsForTesting();
        CircuitCardExecutionContext.clearAllForTesting();
    }

    @Test
    void gatingLoaderAndPluginRespectAe2GtAddonPresenceAndAbsence() throws Exception {
        final CircuitCardMixinPlugin plugin = new CircuitCardMixinPlugin();
        final AppCompatCircuitCardMixinLoader loader = new AppCompatCircuitCardMixinLoader();

        assertEquals(1, loader.getMixinConfigs().size());
        assertEquals("appcompat.circuit-card.mixin.json", loader.getMixinConfigs().get(0));

        // Absent: zero impact.
        CircuitCardMixinPlugin.setModLoadedSupplierForTesting(() -> false);
        assertFalse(CircuitCardMixinPlugin.isAe2GtAddonLoaded());
        assertFalse(loader.shouldMixinConfigQueue("appcompat.circuit-card.mixin.json"));
        assertFalse(plugin.shouldApplyMixin(
            "com.formlessDragon.ae2gtaddon.integration.gregtech.GregTechCircuitPatternDetails$CircuitConfiguredBatchTarget",
            "github.formlessdragon.appcompat.mixin.circuitcard.MixinCircuitConfiguredBatchTarget"
        ));

        // Present: queued and applied.
        CircuitCardMixinPlugin.setModLoadedSupplierForTesting(() -> true);
        assertTrue(CircuitCardMixinPlugin.isAe2GtAddonLoaded());
        assertTrue(loader.shouldMixinConfigQueue("appcompat.circuit-card.mixin.json"));
        assertFalse(loader.shouldMixinConfigQueue("appcompat.other.mixin.json"));
        assertTrue(plugin.shouldApplyMixin(
            "com.formlessDragon.ae2gtaddon.integration.gregtech.GregTechCircuitPatternDetails$CircuitConfiguredBatchTarget",
            "github.formlessdragon.appcompat.mixin.circuitcard.MixinCircuitConfiguredBatchTarget"
        ));

        // Outside Forge runtime, safely false.
        CircuitCardMixinPlugin.setModLoadedSupplierForTesting(null);
        assertFalse(CircuitCardMixinPlugin.isAe2GtAddonLoaded());
        assertFalse(AppCompatMixinDecisions.shouldApply("circuitcard.MixinCircuitConfiguredBatchTarget"));

        // Verify JSON structure.
        try (InputStream is = CircuitCardAddonTest.class.getClassLoader()
            .getResourceAsStream("appcompat.circuit-card.mixin.json")) {
            assertTrue(is != null, "appcompat.circuit-card.mixin.json must exist on classpath");
            final JsonObject root = new JsonParser()
                .parse(new InputStreamReader(is, StandardCharsets.UTF_8))
                .getAsJsonObject();
            assertFalse(root.get("required").getAsBoolean(), "Optional module must have required=false");
            assertEquals("github.formlessdragon.appcompat.mixin.circuitcard", root.get("package").getAsString());
            assertEquals(
                "github.formlessdragon.appcompat.mixin.circuitcard.CircuitCardMixinPlugin",
                root.get("plugin").getAsString()
            );
            final JsonArray mixins = root.getAsJsonArray("mixins");
            assertEquals(12, mixins.size());
            final JsonArray client = root.getAsJsonArray("client");
            assertEquals(3, client.size());
        }
    }

    @Test
    void toggleDefaultsToGreenPersistsAcrossRestartAndRestylesButton() throws Exception {
        final Path prefFile = tempDir.resolve("appcompat-client.properties");
        CircuitEncodingPreferenceStore.resetForTesting(prefFile);

        // Fresh default: green (writeProgrammedCircuit = true, ignoreCircuit = false).
        assertTrue(CircuitEncodingPreferenceStore.isWriteProgrammedCircuit());
        assertFalse(CircuitEncodingPreferenceStore.isIgnoreCircuit());

        final AtomicBoolean containerIgnoreCircuit = new AtomicBoolean(false);
        final ToggleButton button = createHeadlessToggleButton(
            Icon.S_SUBSTITUTION_DISABLED,
            Icon.S_SUBSTITUTION_ENABLED,
            containerIgnoreCircuit::set
        );

        CircuitCardUiHelper.restyleAndBindCircuitToggleButton(button);

        final Method getIcon = ToggleButton.class.getDeclaredMethod("getIcon");
        getIcon.setAccessible(true);

        // Default state = false (ignoreCircuit=false) -> GREEN (S_MERGE_ENABLED) & "WriteCircuitEnabled"
        assertEquals(Icon.S_MERGE_ENABLED, getIcon.invoke(button));
        assertTooltipKey(button.getTooltipMessage(), CircuitCardUiHelper.KEY_WRITE_ENABLED);

        // Click button -> flips to ignoreCircuit=true -> RED (S_MERGE_DISABLED) & persisted to disk
        button.mouseReleased(4, 4);
        assertTrue(containerIgnoreCircuit.get());
        assertFalse(CircuitEncodingPreferenceStore.isWriteProgrammedCircuit());
        assertTrue(CircuitEncodingPreferenceStore.isIgnoreCircuit());
        assertTrue(Files.isRegularFile(prefFile));

        button.setState(containerIgnoreCircuit.get());
        assertEquals(Icon.S_MERGE_DISABLED, getIcon.invoke(button));
        assertTooltipKey(button.getTooltipMessage(), CircuitCardUiHelper.KEY_WRITE_DISABLED);

        // Simulate full game restart: reset in-memory cache while pointing at the same file.
        CircuitEncodingPreferenceStore.resetForTesting(prefFile);
        assertFalse(CircuitEncodingPreferenceStore.isWriteProgrammedCircuit());
        assertTrue(CircuitEncodingPreferenceStore.isIgnoreCircuit());

        // Reopen terminal button -> initializes RED from persisted preference.
        final ToggleButton reopened = createHeadlessToggleButton(
            Icon.S_SUBSTITUTION_DISABLED,
            Icon.S_SUBSTITUTION_ENABLED,
            containerIgnoreCircuit::set
        );
        CircuitCardUiHelper.restyleAndBindCircuitToggleButton(reopened);
        assertEquals(Icon.S_MERGE_DISABLED, getIcon.invoke(reopened));

        // Click again -> flips back to GREEN and persists.
        reopened.mouseReleased(4, 4);
        assertFalse(containerIgnoreCircuit.get());
        CircuitEncodingPreferenceStore.resetForTesting(prefFile);
        assertTrue(CircuitEncodingPreferenceStore.isWriteProgrammedCircuit());
        assertFalse(CircuitEncodingPreferenceStore.isIgnoreCircuit());
    }

    @Test
    void probeDoesNotMutateAndExternalPushEnforcesStrictOrderingAndRollback() {
        final List<String> events = new ArrayList<>();
        final RecordingGhostTarget ghost = new RecordingGhostTarget(7, events);
        final FakeKey itemA = new FakeKey("item_a");
        final FakeKey itemB = new FakeKey("item_b");

        final CircuitCardExecutionContext.Frame frame = CircuitCardExecutionContext.push(true, false);
        try {
            final Object wrapper = new Object();
            final RecordingExternalDelegate delegate = new RecordingExternalDelegate(events);

            // 1. SIMULATE probe must never mutate ghost circuit.
            delegate.nextInsertReturn = 64;
            final long sim = CircuitCardRuntimeGuard.insertExternalWithRollback(
                wrapper, delegate, ghost, 12, itemA, 64, Actionable.SIMULATE, PatternProviderInsertionMode.DEFAULT
            );
            assertEquals(64, sim);
            assertEquals(7, ghost.config);
            assertEquals(List.of("insert:SIMULATE:item_a"), events);

            // 2. Failed first MODULATE (inserted == 0) must set circuit first, try insert, then roll back to 7.
            events.clear();
            delegate.nextInsertReturn = 0;
            final long failed = CircuitCardRuntimeGuard.insertExternalWithRollback(
                wrapper, delegate, ghost, 12, itemA, 64, Actionable.MODULATE, PatternProviderInsertionMode.DEFAULT
            );
            assertEquals(0, failed);
            assertEquals(7, ghost.config, "Old ghost circuit must be restored when first MODULATE insert returns 0");
            assertEquals(List.of("setCircuit:12", "insert:MODULATE:item_a", "setCircuit:7"), events);

            // 3. Successful first MODULATE sets circuit strictly BEFORE insert and keeps it even if 2nd item overflows.
            events.clear();
            delegate.nextInsertReturn = 32;
            final long okFirst = CircuitCardRuntimeGuard.insertExternalWithRollback(
                wrapper, delegate, ghost, 12, itemA, 64, Actionable.MODULATE, PatternProviderInsertionMode.DEFAULT
            );
            assertEquals(32, okFirst);
            assertEquals(12, ghost.config);
            assertEquals(List.of("setCircuit:12", "insert:MODULATE:item_a"), events);

            events.clear();
            delegate.nextInsertReturn = 0; // 2nd item overflows to pendingSendList
            final long secondItem = CircuitCardRuntimeGuard.insertExternalWithRollback(
                wrapper, delegate, ghost, 12, itemB, 16, Actionable.MODULATE, PatternProviderInsertionMode.DEFAULT
            );
            assertEquals(0, secondItem);
            assertEquals(12, ghost.config, "Must not roll back after first ingredient already entered machine");
            assertEquals(List.of("insert:MODULATE:item_b"), events);
        } finally {
            CircuitCardExecutionContext.pop(frame);
        }
    }

    @Test
    void craftingMachinePushEnforcesStrictOrderingAndRollsBackOnFalseOrException() {
        final List<String> events = new ArrayList<>();
        final RecordingGhostTarget ghost = new RecordingGhostTarget(GhostCircuitItemStackHandler.NO_CONFIG, events);
        final RecordingMachineDelegate machine = new RecordingMachineDelegate(events);

        // Failed pushPattern (returns false) rolls back to NO_CONFIG (-1).
        machine.nextResult = false;
        final OptionalInt prev1 = CircuitCardRuntimeGuard.backupAndApplyGhostCircuit(ghost, 3);
        final boolean r1 = CircuitCardRuntimeGuard.invokePushPatternWithRollback(
            machine, ghost, prev1, null, new KeyCounter[0], 1, EnumFacing.NORTH
        );
        assertFalse(r1);
        assertEquals(GhostCircuitItemStackHandler.NO_CONFIG, ghost.config);
        assertEquals(List.of("setCircuit:3", "pushPattern", "setCircuit:-1"), events);

        // Exception during pushPattern also rolls back.
        events.clear();
        ghost.config = 0; // circuit 0 (distinct from NO_CONFIG -1!)
        machine.throwOnPush = true;
        final OptionalInt prev2 = CircuitCardRuntimeGuard.backupAndApplyGhostCircuit(ghost, 9);
        assertThrows(IllegalStateException.class, () -> CircuitCardRuntimeGuard.invokePushPatternWithRollback(
            machine, ghost, prev2, null, new KeyCounter[0], 1, EnumFacing.NORTH
        ));
        assertEquals(0, ghost.config, "Must roll back to circuit 0 (distinct from -1)");
        assertEquals(List.of("setCircuit:9", "pushPattern:throw", "setCircuit:0"), events);

        // Successful pushPattern keeps circuit 9 and sets it strictly before pushPattern.
        events.clear();
        machine.throwOnPush = false;
        machine.nextResult = true;
        final OptionalInt prev3 = CircuitCardRuntimeGuard.backupAndApplyGhostCircuit(ghost, 9);
        final boolean r3 = CircuitCardRuntimeGuard.invokePushPatternWithRollback(
            machine, ghost, prev3, null, new KeyCounter[0], 1, EnumFacing.NORTH
        );
        assertTrue(r3);
        assertEquals(9, ghost.config);
        assertEquals(List.of("setCircuit:9", "pushPattern"), events);
    }

    @Test
    void noCircuitPatternResetsToNoConfigMinusOneNotZeroAndSupportsRollback() {
        assertEquals(-1, CircuitCardRuntimeGuard.NO_CIRCUIT_SENTINEL);
        assertNotEquals(0, CircuitCardRuntimeGuard.NO_CIRCUIT_SENTINEL);

        final List<String> events = new ArrayList<>();
        // Machine starts at circuit 0 (circuit #0 is a real circuit, NOT empty!).
        final RecordingGhostTarget ghost = new RecordingGhostTarget(0, events);
        final RecordingExternalDelegate delegate = new RecordingExternalDelegate(events);
        final PatternProviderTarget resetTarget = CircuitCardRuntimeGuard.wrapResetExternalTarget(delegate, ghost);
        final FakeKey item = new FakeKey("iron_ingot");

        final CircuitCardExecutionContext.Frame frame = CircuitCardExecutionContext.push(true, true);
        try {
            // Probe does not reset circuit 0.
            delegate.nextInsertReturn = 16;
            assertEquals(16, resetTarget.insert(item, 16, Actionable.SIMULATE));
            assertEquals(0, ghost.config);

            // Failed MODULATE resets to -1, tries insert, rolls back to 0.
            events.clear();
            delegate.nextInsertReturn = 0;
            assertEquals(0, resetTarget.insert(item, 16, Actionable.MODULATE));
            assertEquals(0, ghost.config);
            assertEquals(List.of("setCircuit:-1", "insert:MODULATE:iron_ingot", "setCircuit:0"), events);

            // Successful MODULATE resets to -1 (NO_CONFIG, NOT 0!) strictly before insert.
            events.clear();
            delegate.nextInsertReturn = 16;
            assertEquals(16, resetTarget.insert(item, 16, Actionable.MODULATE));
            assertEquals(-1, ghost.config);
            assertEquals(List.of("setCircuit:-1", "insert:MODULATE:iron_ingot"), events);
        } finally {
            CircuitCardExecutionContext.pop(frame);
        }

        // Also test ICraftingMachine reset wrapper.
        final List<String> mEvents = new ArrayList<>();
        final RecordingGhostTarget mGhost = new RecordingGhostTarget(4, mEvents);
        final RecordingMachineDelegate mDelegate = new RecordingMachineDelegate(mEvents);
        final ICraftingMachine resetMachine = CircuitCardRuntimeGuard.wrapResetCraftingMachine(mDelegate, mGhost);

        mDelegate.nextResult = false;
        assertFalse(resetMachine.pushPattern(null, new KeyCounter[0], 1, EnumFacing.UP));
        assertEquals(4, mGhost.config);
        assertEquals(List.of("setCircuit:-1", "pushPattern", "setCircuit:4"), mEvents);

        mEvents.clear();
        mDelegate.nextResult = true;
        assertTrue(resetMachine.pushPattern(null, new KeyCounter[0], 1, EnumFacing.UP));
        assertEquals(-1, mGhost.config);
        assertEquals(List.of("setCircuit:-1", "pushPattern"), mEvents);
    }

    @Test
    void patternInputsFilterRemovesIntegratedCircuitsForBlockingMode() {
        final FakeKey circuit0 = new FakeKey("gt_circuit_0");
        final FakeKey circuit5 = new FakeKey("gt_circuit_5");
        final FakeKey ingot = new FakeKey("iron_ingot");
        final FakeKey water = new FakeKey("water");
        CircuitCardRuntimeGuard.setTestOverrides(null, key -> key instanceof FakeKey fk && fk.id.startsWith("gt_circuit_"));

        final Set<AEKey> patternInputs = new HashSet<>();
        patternInputs.add(circuit0);
        patternInputs.add(circuit5);
        patternInputs.add(ingot);
        patternInputs.add(water);

        CircuitCardRuntimeGuard.removeIntegratedCircuits(patternInputs);

        assertEquals(2, patternInputs.size());
        assertTrue(patternInputs.contains(ingot));
        assertTrue(patternInputs.contains(water));
        assertFalse(patternInputs.contains(circuit0));
        assertFalse(patternInputs.contains(circuit5));
    }

    @Test
    void oneToManyAndManyToManyP2pScenariosIsolateCircuitsAcrossOutputsAndProviders() {
        final FakeKey item = new FakeKey("copper_dust");

        // 1-to-Many P2P: 3 remote outputs with initial circuits 2, 3, 4.
        // Output 1 is full (fails SIMULATE probe); Output 2 fails real MODULATE (returns 0); Output 3 accepts.
        final List<String> ev1 = new ArrayList<>();
        final List<String> ev2 = new ArrayList<>();
        final List<String> ev3 = new ArrayList<>();
        final RecordingGhostTarget outGhost1 = new RecordingGhostTarget(2, ev1);
        final RecordingGhostTarget outGhost2 = new RecordingGhostTarget(3, ev2);
        final RecordingGhostTarget outGhost3 = new RecordingGhostTarget(4, ev3);

        final RecordingExternalDelegate outDel1 = new RecordingExternalDelegate(ev1);
        final RecordingExternalDelegate outDel2 = new RecordingExternalDelegate(ev2);
        final RecordingExternalDelegate outDel3 = new RecordingExternalDelegate(ev3);
        outDel1.nextInsertReturn = 0; // full on SIMULATE
        outDel2.nextInsertReturn = 16; // passes SIMULATE, then fails MODULATE
        outDel3.nextInsertReturn = 16; // passes SIMULATE and MODULATE

        // Provider A (has circuit card, pushing no-circuit pattern -> reset to -1) nested push -> P2P push.
        final CircuitCardExecutionContext.Frame outerA = CircuitCardExecutionContext.push(true, true);
        try {
            final CircuitCardExecutionContext.Frame p2pA = CircuitCardExecutionContext.push(false, true);
            try {
                assertTrue(CircuitCardExecutionContext.isResetToNoCircuitActive());
                final PatternProviderTarget t1 = CircuitCardRuntimeGuard.wrapResetExternalTarget(outDel1, outGhost1);
                final PatternProviderTarget t2 = CircuitCardRuntimeGuard.wrapResetExternalTarget(outDel2, outGhost2);
                final PatternProviderTarget t3 = CircuitCardRuntimeGuard.wrapResetExternalTarget(outDel3, outGhost3);

                // Probe output 1 -> full, circuit untouched.
                assertEquals(0, t1.insert(item, 16, Actionable.SIMULATE));
                assertEquals(2, outGhost1.config);

                // Probe output 2 -> OK, circuit untouched; then MODULATE fails -> rolled back to 3!
                assertEquals(16, t2.insert(item, 16, Actionable.SIMULATE));
                assertEquals(3, outGhost2.config);
                outDel2.nextInsertReturn = 0;
                assertEquals(0, t2.insert(item, 16, Actionable.MODULATE));
                assertEquals(3, outGhost2.config);

                // Output 3 accepts -> ONLY output 3 resets to -1!
                assertEquals(16, t3.insert(item, 16, Actionable.SIMULATE));
                assertEquals(4, outGhost3.config);
                assertEquals(16, t3.insert(item, 16, Actionable.MODULATE));
                assertEquals(-1, outGhost3.config);
            } finally {
                CircuitCardExecutionContext.pop(p2pA);
            }
            assertTrue(CircuitCardExecutionContext.isResetToNoCircuitActive());
        } finally {
            CircuitCardExecutionContext.pop(outerA);
        }

        // Many-to-Many P2P: Provider B (NO circuit card) runs next -> context is completely clean.
        assertFalse(CircuitCardExecutionContext.isResetToNoCircuitActive());
        final CircuitCardExecutionContext.Frame outerB = CircuitCardExecutionContext.push(true, false);
        try {
            final CircuitCardExecutionContext.Frame p2pB = CircuitCardExecutionContext.push(false, false);
            try {
                assertFalse(CircuitCardExecutionContext.isResetToNoCircuitActive());
            } finally {
                CircuitCardExecutionContext.pop(p2pB);
            }
        } finally {
            CircuitCardExecutionContext.pop(outerB);
        }
        assertFalse(CircuitCardExecutionContext.isResetToNoCircuitActive());
    }

    @Test
    void bytecodeTargetsMatchAe2GtAddonProductionJarWhenPresent() throws Exception {
        final Path addonJar = Paths.get(
            "../gtlite-minimal-test/stage5/full/mods/ae2gtaddon-1.1.0-java21.jar"
        );
        if (!Files.isRegularFile(addonJar)) {
            return;
        }
        try (JarFile jf = new JarFile(addonJar.toFile())) {
            // 1. CircuitConfiguredBatchTarget
            final Map<String, String> batchFields = new HashMap<>();
            final Map<String, Integer> batchInvokes = new HashMap<>();
            inspectClass(jf,
                "com/formlessDragon/ae2gtaddon/integration/gregtech/GregTechCircuitPatternDetails$CircuitConfiguredBatchTarget.class",
                batchFields, batchInvokes);
            assertEquals(1, batchInvokes.getOrDefault(
                "getMaxPatternPushMultiplier(Lae2/api/crafting/IPatternDetails;[Lae2/api/stacks/KeyCounter;ILnet/minecraft/util/EnumFacing;)I->gregtech/api/capability/IGhostSlotConfigurable.setGhostCircuitConfig(I)V",
                0
            ));

            // 2. CircuitConfiguredCraftingMachine
            final Map<String, String> machineFields = new HashMap<>();
            final Map<String, Integer> machineInvokes = new HashMap<>();
            inspectClass(jf,
                "com/formlessDragon/ae2gtaddon/integration/gregtech/GregTechCircuitPatternDetails$CircuitConfiguredCraftingMachine.class",
                machineFields, machineInvokes);
            assertEquals("Lgregtech/api/capability/IGhostSlotConfigurable;", machineFields.get("ghostTarget"));
            assertEquals(1, machineInvokes.getOrDefault(
                "pushPattern(Lae2/api/crafting/IPatternDetails;[Lae2/api/stacks/KeyCounter;ILnet/minecraft/util/EnumFacing;)Z->gregtech/api/capability/IGhostSlotConfigurable.setGhostCircuitConfig(I)V",
                0
            ));
            assertEquals(1, machineInvokes.getOrDefault(
                "pushPattern(Lae2/api/crafting/IPatternDetails;[Lae2/api/stacks/KeyCounter;ILnet/minecraft/util/EnumFacing;)Z->ae2/api/implementations/blockentities/ICraftingMachine.pushPattern(Lae2/api/crafting/IPatternDetails;[Lae2/api/stacks/KeyCounter;ILnet/minecraft/util/EnumFacing;)Z",
                0
            ));

            // 3. CircuitConfiguredExternalTarget
            final Map<String, String> extFields = new HashMap<>();
            final Map<String, Integer> extInvokes = new HashMap<>();
            inspectClass(jf,
                "com/formlessDragon/ae2gtaddon/integration/gregtech/GregTechCircuitPatternDetails$CircuitConfiguredExternalTarget.class",
                extFields, extInvokes);
            assertEquals("Lae2/helpers/patternprovider/PatternProviderTarget;", extFields.get("delegate"));
            assertEquals("Lgregtech/api/capability/IGhostSlotConfigurable;", extFields.get("ghostTarget"));
            assertEquals("I", extFields.get("circuitConfiguration"));
            assertEquals(1, extInvokes.getOrDefault(
                "insert(Lae2/api/stacks/AEKey;JLae2/api/config/Actionable;Lae2/api/config/PatternProviderInsertionMode;)J->gregtech/api/capability/IGhostSlotConfigurable.setGhostCircuitConfig(I)V",
                0
            ));

            // 4. ExtendedProcessingEncodingPanel & MixinProcessingEncodingPanel field names
            final Map<String, String> extPanelFields = new HashMap<>();
            final Map<String, Integer> extPanelInvokes = new HashMap<>();
            inspectClass(jf,
                "com/formlessDragon/ae2gtaddon/client/gui/ExtendedProcessingEncodingPanel.class",
                extPanelFields, extPanelInvokes);
            assertEquals("Lae2/client/gui/widgets/ToggleButton;", extPanelFields.get("ignoreCircuitButton"));

            final Map<String, String> normalMixinFields = new HashMap<>();
            final Map<String, Integer> normalMixinInvokes = new HashMap<>();
            inspectClass(jf,
                "com/formlessDragon/ae2gtaddon/mixin/ae2/MixinProcessingEncodingPanel.class",
                normalMixinFields, normalMixinInvokes);
            assertEquals("Lae2/client/gui/widgets/ToggleButton;", normalMixinFields.get("ae2gtaddon$ignoreCircuitButton"));
            assertEquals(
                "Lcom/formlessDragon/ae2gtaddon/integration/hei/ProcessingPatternCircuitImportMode;",
                normalMixinFields.get("ae2gtaddon$importMode")
            );

            final Map<String, String> termFields = new HashMap<>();
            final Map<String, Integer> termInvokes = new HashMap<>();
            inspectClass(
                jf,
                "com/formlessDragon/ae2gtaddon/parts/ExtendedEncodingTermPart.class",
                termFields,
                termInvokes
            );
            assertEquals(1, termInvokes.getOrDefault(
                "openEncodingTermGui(Lnet/minecraft/entity/player/EntityPlayer;Z)V->ae2/api/util/DimensionalBlockPos.getPos()Lnet/minecraft/util/math/BlockPos;",
                0
            ));

            final Map<String, String> bridgeFields = new HashMap<>();
            final Map<String, Integer> bridgeInvokes = new HashMap<>();
            inspectClass(
                jf,
                "ae2/container/me/patternencode/ExtendedProviderSelectionBridge.class",
                bridgeFields,
                bridgeInvokes
            );
            assertEquals(1, bridgeInvokes.getOrDefault(
                "getDirectoryRevision()J->ae2/container/me/patternencode/ProviderSelectionSession.getDirectoryRevision()J",
                0
            ));

            final Map<String, String> containerFields = new HashMap<>();
            final Map<String, Integer> containerInvokes = new HashMap<>();
            inspectClass(
                jf,
                "com/formlessDragon/ae2gtaddon/container/ContainerExtendedEncodingTerm.class",
                containerFields,
                containerInvokes
            );
            assertEquals(1, containerInvokes.getOrDefault(
                "consumeBlankPatternForEncoding()Z->ae2/container/implementations/PatternModifierPanel.consumeBlankPattern()Z",
                0
            ));
            assertTrue(containerFields.containsKey("extendedMode"));
            assertTrue(containerFields.containsKey("clientExtendedMode"));

            final Map<String, String> detailsFields = new HashMap<>();
            final Map<String, Integer> detailsInvokes = new HashMap<>();
            inspectClass(
                jf,
                "com/formlessDragon/ae2gtaddon/integration/gregtech/GregTechCircuitPatternDetails.class",
                detailsFields,
                detailsInvokes
            );
            assertTrue(hasMethodPrefix(detailsInvokes, "filterInputHolder([Lae2/api/stacks/KeyCounter;)[Lae2/api/stacks/KeyCounter;"));
            assertTrue(hasMethodPrefix(detailsInvokes, "filterInputCounter(Lae2/api/stacks/KeyCounter;)Lae2/api/stacks/KeyCounter;"));
            assertTrue(hasMethodPrefix(detailsInvokes, "getInputPushMultiplier([Lae2/api/stacks/KeyCounter;[Lae2/api/crafting/IPatternDetails$IInput;)J"));

            final Map<String, String> heiFields = new HashMap<>();
            final Map<String, Integer> heiInvokes = new HashMap<>();
            inspectClass(
                jf,
                "com/formlessDragon/ae2gtaddon/client/handler/HeiPatternInputFilterHandler.class",
                heiFields,
                heiInvokes
            );
            assertTrue(hasMethodPrefix(heiInvokes, "onPatternRecipeTransfer(Lae2/api/client/PatternRecipeTransferEvent;)V"));
        }
    }

    @Test
    void abiBridgeAndUnifiedCircuitControlHandleFastutilFilteringAndConfiguredPush() throws Exception {
        final FakeKey circuitKey = new FakeKey("gt:circuit_5");
        final FakeKey dustKey = new FakeKey("gt:copper_dust");
        CircuitCardRuntimeGuard.setTestOverrides(null, key -> key.equals(circuitKey));

        // 1. KeyCounter filtering via forEach avoids unrelocated fastutil Object2LongMap$Entry cast.
        final KeyCounter counter = new KeyCounter();
        counter.add(circuitKey, 1L);
        counter.add(dustKey, 16L);
        final KeyCounter[] filteredHolder = CircuitCardAbiBridge.filterInputHolder(new KeyCounter[] { counter });
        assertEquals(1, filteredHolder.length);
        assertEquals(0L, filteredHolder[0].get(circuitKey));
        assertEquals(16L, filteredHolder[0].get(dustKey));

        // 2. ProviderSelectionSession.directoryRevision reflection works against real Supergiant class.
        final Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        final Unsafe unsafe = (Unsafe) unsafeField.get(null);
        final ae2.container.me.patternencode.ProviderSelectionSession session =
            (ae2.container.me.patternencode.ProviderSelectionSession) unsafe.allocateInstance(
                ae2.container.me.patternencode.ProviderSelectionSession.class
            );
        final Field revField = ae2.container.me.patternencode.ProviderSelectionSession.class
            .getDeclaredField("directoryRevision");
        revField.setAccessible(true);
        revField.setLong(session, 42L);
        assertEquals(42L, CircuitCardAbiBridge.getDirectoryRevision(session));

        // 3. Unified CircuitCardExecutionContext tracks both circuit 0..32 and NO_CONFIG (-1).
        final CircuitCardExecutionContext.Frame f5 = CircuitCardExecutionContext.push(true, true, 5);
        assertTrue(CircuitCardExecutionContext.isCircuitControlActive());
        assertEquals(5, CircuitCardExecutionContext.getDesiredCircuitConfig());
        assertFalse(CircuitCardExecutionContext.isResetToNoCircuitActive());

        final List<String> events = new ArrayList<>();
        final RecordingGhostTarget ghost = new RecordingGhostTarget(2, events);
        final RecordingExternalDelegate extDelegate = new RecordingExternalDelegate(events);
        final PatternProviderTarget configured = CircuitCardRuntimeGuard.wrapConfiguredExternalTarget(
            extDelegate, ghost, CircuitCardExecutionContext.getDesiredCircuitConfig()
        );
        // SIMULATE must never mutate ghost circuit.
        extDelegate.nextInsertReturn = 8L;
        assertEquals(8L, configured.insert(dustKey, 8L, Actionable.SIMULATE));
        assertEquals(2, ghost.config);
        // MODULATE returning 0 must roll back circuit 5 -> 2.
        extDelegate.nextInsertReturn = 0L;
        assertEquals(0L, configured.insert(dustKey, 8L, Actionable.MODULATE));
        assertEquals(2, ghost.config);
        // MODULATE accepting items sets circuit 5 BEFORE inserting.
        events.clear();
        extDelegate.nextInsertReturn = 8L;
        assertEquals(8L, configured.insert(dustKey, 8L, Actionable.MODULATE));
        assertEquals(5, ghost.config);
        assertEquals(List.of("setCircuit:5", "insert:MODULATE:gt:copper_dust"), events);

        CircuitCardExecutionContext.pop(f5);
        assertFalse(CircuitCardExecutionContext.isCircuitControlActive());
    }

    @Test
    void unwrapPseudoPreservesCircuitFilterAndAvoids3To2ArrayIndexOutOfBounds() throws Exception {
        final FakeKey itemA = new FakeKey("gt:iron_ingot");
        final FakeKey itemB = new FakeKey("gt:redstone");
        final FakeKey circuit5 = new FakeKey("gt:circuit_5");
        CircuitCardRuntimeGuard.setTestOverrides(null, key -> key.equals(circuit5));

        final ae2.api.crafting.IPatternDetails raw3 = new Fake3InputPattern(itemA, itemB, circuit5);
        final ae2.api.crafting.IPatternDetails pseudoRaw3 = ae2.helpers.patternprovider.PseudoPatternDetails.wrap(raw3);

        // Simulate GregTechCircuitPatternDetails (3 original inputs -> 2 filtered inputs, indices [0, 1]).
        final FakeFilteredCircuitPattern filtered2 = new FakeFilteredCircuitPattern(raw3, circuit5);
        final FakeFilteredCircuitPattern filteredPseudo2 = new FakeFilteredCircuitPattern(pseudoRaw3, circuit5);

        CircuitCardRuntimeGuard.setCircuitPatternAdapterOverridesForTesting(
            p -> p instanceof FakeFilteredCircuitPattern,
            p -> p instanceof FakeFilteredCircuitPattern fp ? fp.delegate : p,
            p -> p instanceof FakeFilteredCircuitPattern ? p : new FakeFilteredCircuitPattern(p, circuit5)
        );
        try {
            // 1. Non-pseudo circuit-filtered pattern MUST stay wrapped (not stripped to raw 3-input pattern).
            assertTrue(
                CircuitCardRuntimeGuard.unwrapPseudoPreservingCircuitFilter(filtered2) == filtered2,
                "PseudoPatternDetails.unwrap must preserve GregTechCircuitPatternDetails so inputHolder[2] matches filteredInputs[2]"
            );

            // 2. Pseudo-wrapped circuit-filtered pattern strips ONLY PseudoPatternDetails and keeps the 2-input filter.
            final ae2.api.crafting.IPatternDetails unwrappedPseudo =
                CircuitCardRuntimeGuard.unwrapPseudoPreservingCircuitFilter(filteredPseudo2);
            assertTrue(CircuitCardRuntimeGuard.isFilteredCircuitPattern(unwrappedPseudo));
            assertFalse(ae2.helpers.patternprovider.PseudoPatternDetails.isPseudo(
                CircuitCardRuntimeGuard.unwrapCircuitPattern(unwrappedPseudo)
            ));
            assertEquals(2, unwrappedPseudo.getInputs().length);

            // 3. PatternProviderLogic.patterns.contains(filtered2) still matches the raw 3-input pattern stored in patterns.
            assertTrue(CircuitCardRuntimeGuard.containsPattern(List.of(raw3), filtered2));
            assertTrue(CircuitCardRuntimeGuard.containsPattern(List.of(raw3), unwrappedPseudo));

            // 4. Pushing a length-2 inputHolder (2x craft) through the preserved 3->2 filtered pattern succeeds
            //    without ArrayIndexOutOfBoundsException and pushes ONLY non-circuit inputs.
            final KeyCounter cA = new KeyCounter();
            cA.add(itemA, 4L);
            final KeyCounter cB = new KeyCounter();
            cB.add(itemB, 2L);
            final KeyCounter[] filteredHolder = new KeyCounter[] { cA, cB };

            assertEquals(2L, CircuitCardAbiBridge.getInputPushMultiplier(filteredHolder, filtered2.getInputs()));
            // Defensive bounds check: shorter inputHolder must not throw AIOOBE.
            assertEquals(0L, CircuitCardAbiBridge.getInputPushMultiplier(filteredHolder, raw3.getInputs()));

            final Map<AEKey, Long> pushed = new HashMap<>();
            filtered2.pushInputsToExternalInventory(filteredHolder, (k, amt) ->
                pushed.put(k, pushed.getOrDefault(k, 0L) + amt)
            );
            assertEquals(2, pushed.size());
            assertEquals(4L, pushed.get(itemA));
            assertEquals(2L, pushed.get(itemB));
            assertFalse(pushed.containsKey(circuit5));
        } finally {
            CircuitCardRuntimeGuard.setCircuitPatternAdapterOverridesForTesting(null, null, null);
        }
    }

    @Test
    void pendingSendRetryEnforcesCircuitBeforeInsertRollbackOnZeroPartialTransferAndCleanup() {
        final List<String> events = new ArrayList<>();
        final RecordingGhostTarget ghost = new RecordingGhostTarget(7, events);
        final RecordingExternalDelegate delegate = new RecordingExternalDelegate(events);
        final FakeKey itemA = new FakeKey("gt:steel_ingot");

        final FakePendingSend pendingInitial = new FakePendingSend("gt:steel_ingot", 64L, EnumFacing.NORTH);

        // Enqueue under active circuit-control frame (circuit 12), then exit pushPattern.
        final CircuitCardExecutionContext.Frame pushFrame = CircuitCardExecutionContext.push(true, true, 12, false);
        try {
            CircuitCardRuntimeGuard.bindPendingSendIfContextActive(pendingInitial, EnumFacing.NORTH);
        } finally {
            CircuitCardExecutionContext.pop(pushFrame);
        }
        assertFalse(CircuitCardExecutionContext.isCircuitControlActive());

        final CircuitCardRuntimeGuard.PendingSendCircuitBinding binding =
            CircuitCardRuntimeGuard.getPendingSendBinding(pendingInitial);
        assertTrue(binding != null);
        assertEquals(12, binding.desiredCircuitConfig());
        assertFalse(binding.fromP2p());
        assertEquals(EnumFacing.NORTH, binding.direction());

        // 1. Deferred sendStacksOut retry where inserted == 0: sets 12 -> tries insert -> rolls back to 7.
        delegate.nextInsertReturn = 0L;
        final long retryZero = CircuitCardRuntimeGuard.insertBoundPendingSendWithCircuitGuard(
            binding, ghost, delegate, itemA, 64L, Actionable.MODULATE, PatternProviderInsertionMode.DEFAULT
        );
        assertEquals(0L, retryZero);
        assertEquals(7, ghost.config, "Old ghost circuit must be restored when sendStacksOut insert returns 0");
        assertEquals(List.of("setCircuit:12", "insert:MODULATE:gt:steel_ingot", "setCircuit:7"), events);
        assertTrue(CircuitCardRuntimeGuard.getPendingSendBinding(pendingInitial) != null,
            "Binding must stay active while PendingSend remains queued");
        assertFalse(CircuitCardExecutionContext.isCircuitControlActive());

        // 2. Deferred sendStacksOut retry throwing an exception: rolls back to 7 and pops frame cleanly.
        events.clear();
        delegate.throwOnInsert = true;
        assertThrows(IllegalStateException.class, () ->
            CircuitCardRuntimeGuard.insertBoundPendingSendWithCircuitGuard(
                binding, ghost, delegate, itemA, 64L, Actionable.MODULATE, PatternProviderInsertionMode.DEFAULT
            )
        );
        assertEquals(7, ghost.config);
        assertEquals(List.of("setCircuit:12", "insert:MODULATE:throw", "setCircuit:7"), events);
        assertFalse(CircuitCardExecutionContext.isCircuitControlActive());
        assertTrue(CircuitCardRuntimeGuard.getPendingSendBinding(pendingInitial) != null);

        // 3. Partial send (32 of 64 inserted): sets 12 strictly before insert, keeps 12, transfers binding.
        events.clear();
        delegate.throwOnInsert = false;
        delegate.nextInsertReturn = 32L;
        final long retryPartial = CircuitCardRuntimeGuard.insertBoundPendingSendWithCircuitGuard(
            binding, ghost, delegate, itemA, 64L, Actionable.MODULATE, PatternProviderInsertionMode.DEFAULT
        );
        assertEquals(32L, retryPartial);
        assertEquals(12, ghost.config);
        assertEquals(List.of("setCircuit:12", "insert:MODULATE:gt:steel_ingot"), events);

        final FakePendingSend pendingRemainder = new FakePendingSend("gt:steel_ingot", 32L, EnumFacing.NORTH);
        CircuitCardRuntimeGuard.transferPendingSendBinding(pendingInitial, pendingRemainder);
        assertTrue(CircuitCardRuntimeGuard.getPendingSendBinding(pendingInitial) == null);
        final CircuitCardRuntimeGuard.PendingSendCircuitBinding transferred =
            CircuitCardRuntimeGuard.getPendingSendBinding(pendingRemainder);
        assertTrue(transferred != null);
        assertEquals(12, transferred.desiredCircuitConfig());
        assertEquals(1, CircuitCardRuntimeGuard.getPendingSendBindingCountForTesting());

        // 4. Another actor changes circuit to 4 before next tick; final retry sets 12 BEFORE insert and cleans up.
        ghost.config = 4;
        events.clear();
        delegate.nextInsertReturn = 32L;
        final long retryFinal = CircuitCardRuntimeGuard.insertBoundPendingSendWithCircuitGuard(
            transferred, ghost, delegate, itemA, 32L, Actionable.MODULATE, PatternProviderInsertionMode.DEFAULT
        );
        assertEquals(32L, retryFinal);
        assertEquals(12, ghost.config);
        assertEquals(List.of("setCircuit:12", "insert:MODULATE:gt:steel_ingot"), events);

        CircuitCardRuntimeGuard.removePendingSendBinding(pendingRemainder);
        assertEquals(0, CircuitCardRuntimeGuard.getPendingSendBindingCountForTesting());
    }

    @Test
    void pendingSendNoCircuitResetMinusOneRetryRollsBackFromCircuitZeroAndCleansUp() {
        final List<String> events = new ArrayList<>();
        // Machine starts at circuit 0 (distinct from NO_CONFIG -1!).
        final RecordingGhostTarget ghost = new RecordingGhostTarget(0, events);
        final RecordingExternalDelegate delegate = new RecordingExternalDelegate(events);
        final FakeKey item = new FakeKey("gt:iron_ingot");
        final FakePendingSend pendingNoCircuit = new FakePendingSend("gt:iron_ingot", 16L, EnumFacing.SOUTH);

        final CircuitCardExecutionContext.Frame pushFrame = CircuitCardExecutionContext.push(
            true, true, CircuitCardRuntimeGuard.NO_CIRCUIT_SENTINEL, false
        );
        try {
            CircuitCardRuntimeGuard.bindPendingSendIfContextActive(pendingNoCircuit, EnumFacing.SOUTH);
        } finally {
            CircuitCardExecutionContext.pop(pushFrame);
        }

        final CircuitCardRuntimeGuard.PendingSendCircuitBinding binding =
            CircuitCardRuntimeGuard.getPendingSendBinding(pendingNoCircuit);
        assertTrue(binding != null);
        assertEquals(CircuitCardRuntimeGuard.NO_CIRCUIT_SENTINEL, binding.desiredCircuitConfig());

        // Retry with inserted == 0: resets to -1, attempts insert, rolls back to 0.
        delegate.nextInsertReturn = 0L;
        assertEquals(0L, CircuitCardRuntimeGuard.insertBoundPendingSendWithCircuitGuard(
            binding, ghost, delegate, item, 16L, Actionable.MODULATE, PatternProviderInsertionMode.DEFAULT
        ));
        assertEquals(0, ghost.config, "Must roll back to circuit 0 (distinct from NO_CONFIG -1)");
        assertEquals(List.of("setCircuit:-1", "insert:MODULATE:gt:iron_ingot", "setCircuit:0"), events);

        // Subsequent retry succeeds: resets to -1 strictly BEFORE insert and keeps -1.
        events.clear();
        delegate.nextInsertReturn = 16L;
        assertEquals(16L, CircuitCardRuntimeGuard.insertBoundPendingSendWithCircuitGuard(
            binding, ghost, delegate, item, 16L, Actionable.MODULATE, PatternProviderInsertionMode.DEFAULT
        ));
        assertEquals(GhostCircuitItemStackHandler.NO_CONFIG, ghost.config);
        assertEquals(List.of("setCircuit:-1", "insert:MODULATE:gt:iron_ingot"), events);

        CircuitCardRuntimeGuard.removePendingSendBinding(pendingNoCircuit);
        assertEquals(0, CircuitCardRuntimeGuard.getPendingSendBindingCountForTesting());
    }

    @Test
    void pendingSendIdentityIsolationP2pRelayContextAndClearCleanup() {
        // 1. Value-equal Java record instances must not collide on removal.
        final FakePendingSend equalA = new FakePendingSend("gt:copper_dust", 64L, EnumFacing.EAST);
        final FakePendingSend equalB = new FakePendingSend("gt:copper_dust", 64L, EnumFacing.EAST);
        assertEquals(equalA, equalB);
        assertTrue(equalA != equalB);

        CircuitCardRuntimeGuard.bindPendingSend(equalA, 5, false, EnumFacing.EAST);
        CircuitCardRuntimeGuard.bindPendingSend(equalB, 5, false, EnumFacing.EAST);
        assertEquals(2, CircuitCardRuntimeGuard.getPendingSendBindingCountForTesting());

        CircuitCardRuntimeGuard.removePendingSendBinding(equalA);
        assertTrue(CircuitCardRuntimeGuard.getPendingSendBinding(equalA) == null);
        assertTrue(CircuitCardRuntimeGuard.getPendingSendBinding(equalB) != null,
            "Removing equal record instance A must not wipe binding for distinct instance B");
        assertEquals(1, CircuitCardRuntimeGuard.getPendingSendBindingCountForTesting());

        CircuitCardRuntimeGuard.clearPendingSendBindings(List.of(equalB));
        assertEquals(0, CircuitCardRuntimeGuard.getPendingSendBindingCountForTesting());

        // 2. P2P PendingSend retry (local cable bus has ghost == null): nested context enables
        //    remote P2P target wrapping with strict circuit-before-insert and rollback.
        final FakePendingSend p2pPending = new FakePendingSend("gt:gold_dust", 8L, EnumFacing.WEST);
        final CircuitCardExecutionContext.Frame p2pFrame = CircuitCardExecutionContext.push(false, true, 15, true);
        try {
            CircuitCardRuntimeGuard.bindPendingSendIfContextActive(p2pPending, EnumFacing.WEST);
        } finally {
            CircuitCardExecutionContext.pop(p2pFrame);
        }
        final CircuitCardRuntimeGuard.PendingSendCircuitBinding p2pBinding =
            CircuitCardRuntimeGuard.getPendingSendBinding(p2pPending);
        assertTrue(p2pBinding != null);
        assertTrue(p2pBinding.fromP2p());
        assertEquals(15, p2pBinding.desiredCircuitConfig());

        final List<String> remoteEvents = new ArrayList<>();
        final RecordingGhostTarget remoteGhost = new RecordingGhostTarget(3, remoteEvents);
        final RecordingExternalDelegate remoteDelegate = new RecordingExternalDelegate(remoteEvents);
        final FakeKey goldDust = new FakeKey("gt:gold_dust");

        // Simulates PatternProviderP2PTunnelPart.InputStorageApi.insert resolving remote target via
        // MixinCircuitCardPatternProviderP2PTunnelPart (which inspects CircuitCardExecutionContext).
        final PatternProviderTarget p2pInputStorageAdapter = new PatternProviderTarget() {
            @Override
            public long insert(final AEKey what, final long amount, final Actionable type) {
                return insert(what, amount, type, PatternProviderInsertionMode.DEFAULT);
            }

            @Override
            public long insert(final AEKey what, final long amount, final Actionable type,
                               final PatternProviderInsertionMode insertionMode) {
                assertTrue(CircuitCardExecutionContext.isCircuitControlActive());
                assertTrue(CircuitCardExecutionContext.isFromP2pActive());
                assertEquals(15, CircuitCardExecutionContext.getDesiredCircuitConfig());
                final PatternProviderTarget wrappedRemote = CircuitCardRuntimeGuard.wrapConfiguredExternalTarget(
                    remoteDelegate, remoteGhost, CircuitCardExecutionContext.getDesiredCircuitConfig()
                );
                return wrappedRemote.insert(what, amount, type);
            }

            @Override
            public boolean containsPatternInput(final Set<AEKey> patternInputs) {
                return false;
            }

            @Override
            public boolean containsAnyStack() {
                return false;
            }

            @Override
            public boolean hasEmptySlots() {
                return true;
            }
        };

        // P2P retry with remote full (inserted == 0) -> rolls back remote circuit 15 -> 3.
        remoteDelegate.nextInsertReturn = 0L;
        assertEquals(0L, CircuitCardRuntimeGuard.insertBoundPendingSendWithCircuitGuard(
            p2pBinding, null, p2pInputStorageAdapter, goldDust, 8L, Actionable.MODULATE,
            PatternProviderInsertionMode.DEFAULT
        ));
        assertEquals(3, remoteGhost.config);
        assertEquals(List.of("setCircuit:15", "insert:MODULATE:gt:gold_dust", "setCircuit:3"), remoteEvents);
        assertFalse(CircuitCardExecutionContext.isCircuitControlActive());

        // P2P retry succeeds -> sets remote circuit 15 strictly before insert.
        remoteEvents.clear();
        remoteDelegate.nextInsertReturn = 8L;
        assertEquals(8L, CircuitCardRuntimeGuard.insertBoundPendingSendWithCircuitGuard(
            p2pBinding, null, p2pInputStorageAdapter, goldDust, 8L, Actionable.MODULATE,
            PatternProviderInsertionMode.DEFAULT
        ));
        assertEquals(15, remoteGhost.config);
        assertEquals(List.of("setCircuit:15", "insert:MODULATE:gt:gold_dust"), remoteEvents);
        assertFalse(CircuitCardExecutionContext.isCircuitControlActive());

        CircuitCardRuntimeGuard.removePendingSendBinding(p2pPending);
        assertEquals(0, CircuitCardRuntimeGuard.getPendingSendBindingCountForTesting());
    }

    @Test
    void supergiantPatternProviderLogicBytecodeMatchesPendingSendMixinTargets() throws Exception {
        final Map<String, String> fields = new HashMap<>();
        final Map<String, Integer> invokes = new HashMap<>();
        final Set<String> methods = new HashSet<>();
        try (InputStream is = ae2.helpers.patternprovider.PatternProviderLogic.class.getClassLoader()
            .getResourceAsStream("ae2/helpers/patternprovider/PatternProviderLogic.class")) {
            assertTrue(is != null, "PatternProviderLogic.class must be present on test classpath");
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
                    methods.add(methodKey);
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

        assertTrue(fields.containsKey("pendingSendList"));
        assertTrue(methods.contains("addToSendList(Lae2/api/stacks/AEKey;JLnet/minecraft/util/EnumFacing;)V"));
        assertTrue(methods.contains("sendStacksOut()Z"));
        assertTrue(methods.contains("clearContent()V"));
        assertTrue(methods.contains("readFromNBT(Lnet/minecraft/nbt/NBTTagCompound;)V"));

        // Dev classpath uses it/unimi/dsi/fastutil; production shadowed jar uses ae2/shadow/fastutil.
        final String fastutilListOwner = fields.get("pendingSendList").contains("ae2/shadow/fastutil")
            ? "ae2/shadow/fastutil/objects/ObjectList"
            : "it/unimi/dsi/fastutil/objects/ObjectList";

        assertEquals(1, invokes.getOrDefault(
            "addToSendList(Lae2/api/stacks/AEKey;JLnet/minecraft/util/EnumFacing;)V->"
                + fastutilListOwner + ".add(Ljava/lang/Object;)Z",
            0
        ));
        assertEquals(1, invokes.getOrDefault(
            "sendStacksOut()Z->" + fastutilListOwner + ".get(I)Ljava/lang/Object;",
            0
        ));
        assertEquals(1, invokes.getOrDefault(
            "sendStacksOut()Z->ae2/helpers/patternprovider/PatternProviderTarget.insert(Lae2/api/stacks/AEKey;JLae2/api/config/Actionable;Lae2/api/config/PatternProviderInsertionMode;)J",
            0
        ));
        assertEquals(1, invokes.getOrDefault(
            "sendStacksOut()Z->" + fastutilListOwner + ".remove(I)Ljava/lang/Object;",
            0
        ));
        assertEquals(1, invokes.getOrDefault(
            "sendStacksOut()Z->" + fastutilListOwner + ".set(ILjava/lang/Object;)Ljava/lang/Object;",
            0
        ));
    }

    @Test
    void dedicatedServerMissingITooltipFlagBindsAndFiltersViaMethodHandles() throws Exception {
        final String targetName = "com.formlessDragon.ae2gtaddon.integration.gregtech.GregTechCircuitPatternDetails";
        final byte[] syntheticBytes = generateSyntheticCircuitPatternDetailsWithClientTooltip(targetName);
        final ClassLoader serverLoader = new MissingITooltipFlagClassLoader(
            CircuitCardAddonTest.class.getClassLoader(), targetName, syntheticBytes
        );
        final Class<?> serverCls = Class.forName(targetName, false, serverLoader);

        // Reproduce the exact DedicatedServer failure mode of Class.getMethod / Class.getDeclaredMethod:
        // HotSpot's native Class.getDeclaredMethods0 eagerly resolves getTooltip(World, ITooltipFlag).
        final NoClassDefFoundError getMethodErr = assertThrows(
            NoClassDefFoundError.class,
            () -> serverCls.getMethod("findCircuitConfiguration", IPatternDetails.class)
        );
        assertTrue(
            getMethodErr.getMessage() != null && getMethodErr.getMessage().contains("ITooltipFlag"),
            "Expected NoClassDefFoundError for ITooltipFlag, got: " + getMethodErr
        );
        assertThrows(
            NoClassDefFoundError.class,
            () -> serverCls.getDeclaredMethod("filterIntegratedCircuits", IPatternDetails.class)
        );

        // MethodHandles.publicLookup().findStatic resolves each static method without scanning getTooltip.
        CircuitCardRuntimeGuard.bindAe2GtAddonPatternHandlesForTesting(serverCls);
        assertTrue(
            CircuitCardRuntimeGuard.areAllAe2GtAddonPatternHandlesBoundForTesting(),
            "All 6 GregTechCircuitPatternDetails static handles must bind without ITooltipFlag"
        );

        final FakeKey itemA = new FakeKey("gt:iron_ingot");
        final FakeKey itemB = new FakeKey("gt:redstone");
        final FakeKey circuit5 = new FakeKey("gt:circuit_5");
        CircuitCardRuntimeGuard.setTestOverrides(null, key -> key.equals(circuit5));

        final IPatternDetails raw3 = new Fake3InputPattern(itemA, itemB, circuit5);
        final IPatternDetails filtered = CircuitCardRuntimeGuard.filterIntegratedCircuits(raw3);
        assertNotEquals(raw3, filtered, "filterIntegratedCircuits must wrap circuit pattern on dedicated server");
        assertEquals(targetName, filtered.getClass().getName());
        assertEquals(0, filtered.getInputs().length);
        assertTrue(CircuitCardRuntimeGuard.isFilteredCircuitPattern(filtered));
        assertTrue(CircuitCardRuntimeGuard.unwrapCircuitPattern(filtered) == raw3);
        assertEquals(OptionalInt.of(5), CircuitCardRuntimeGuard.findPatternCircuitConfiguration(filtered));

        CircuitCardRuntimeGuard.syncAe2GtAddonActiveCircuit(17);
        final Field activeField = serverCls.getDeclaredField("lastActiveCircuit");
        assertEquals(17, activeField.getInt(null));
        CircuitCardRuntimeGuard.syncAe2GtAddonActiveCircuit(CircuitCardRuntimeGuard.NO_CIRCUIT_SENTINEL);
        assertEquals(-1, activeField.getInt(null));
    }

    @Test
    void dedicatedServerMissingITooltipFlagBindsRealAe2GtAddonClassWhenPresent() throws Exception {
        final Path addonJar = Paths.get(
            "../gtlite-minimal-test/stage5/full/mods/ae2gtaddon-1.1.0-java21.jar"
        );
        if (!Files.isRegularFile(addonJar)) {
            return;
        }
        final String targetName = "com.formlessDragon.ae2gtaddon.integration.gregtech.GregTechCircuitPatternDetails";
        final String entryName = targetName.replace('.', '/') + ".class";
        final byte[] classBytes;
        try (JarFile jf = new JarFile(addonJar.toFile())) {
            final JarEntry entry = jf.getJarEntry(entryName);
            assertTrue(entry != null, "Missing GregTechCircuitPatternDetails.class in ae2gtaddon jar");
            try (InputStream is = jf.getInputStream(entry)) {
                classBytes = is.readAllBytes();
            }
        }

        final ClassLoader serverLoader = new MissingITooltipFlagClassLoader(
            CircuitCardAddonTest.class.getClassLoader(), targetName, classBytes
        );
        final Class<?> realCls = Class.forName(targetName, false, serverLoader);

        final NoClassDefFoundError getMethodErr = assertThrows(
            NoClassDefFoundError.class,
            () -> realCls.getMethod("findCircuitConfiguration", IPatternDetails.class)
        );
        assertTrue(
            getMethodErr.getMessage() != null && getMethodErr.getMessage().contains("ITooltipFlag"),
            "Expected NoClassDefFoundError for ITooltipFlag on real GregTechCircuitPatternDetails, got: " + getMethodErr
        );

        CircuitCardRuntimeGuard.bindAe2GtAddonPatternHandlesForTesting(realCls);
        assertTrue(
            CircuitCardRuntimeGuard.areAllAe2GtAddonPatternHandlesBoundForTesting(),
            "All 6 real GregTechCircuitPatternDetails static handles must bind without ITooltipFlag"
        );

        // Exercise ThreadLocal static handles on the real class without loading ITooltipFlag.
        CircuitCardRuntimeGuard.syncAe2GtAddonActiveCircuit(9);
        CircuitCardRuntimeGuard.syncAe2GtAddonActiveCircuit(CircuitCardRuntimeGuard.NO_CIRCUIT_SENTINEL);
    }

    @Test
    void heiPatternInputFilterHandlerMixinInjectsAtEveryReturnAndFiltersNonAssemblyLineRecipes() throws Exception {
        // 1. Verify MixinCircuitCardHeiPatternInputFilterHandler uses @At("RETURN"), NOT @At("TAIL").
        final ClassNode mixinNode = readOwnClassNode(
            "github/formlessdragon/appcompat/mixin/circuitcard/MixinCircuitCardHeiPatternInputFilterHandler.class"
        );
        boolean foundInject = false;
        for (int i = 0; i < mixinNode.methods.size(); i++) {
            final MethodNode mn = mixinNode.methods.get(i);
            if (!"appcompat$applyStandardTerminalCircuitToggle".equals(mn.name)) {
                continue;
            }
            assertTrue(mn.visibleAnnotations != null, "Expected @Inject annotation on mixin handler");
            for (int j = 0; j < mn.visibleAnnotations.size(); j++) {
                final AnnotationNode ann = mn.visibleAnnotations.get(j);
                if (!"Lorg/spongepowered/asm/mixin/injection/Inject;".equals(ann.desc)) {
                    continue;
                }
                foundInject = true;
                final List<?> atList = (List<?>) getAnnotationValue(ann, "at");
                assertTrue(atList != null && !atList.isEmpty(), "Expected @At entries on @Inject");
                for (int k = 0; k < atList.size(); k++) {
                    final AnnotationNode atAnn = (AnnotationNode) atList.get(k);
                    final Object atValue = getAnnotationValue(atAnn, "value");
                    assertEquals(
                        "RETURN",
                        atValue,
                        "MixinCircuitCardHeiPatternInputFilterHandler must use @At(\"RETURN\") to cover early returns"
                    );
                }
            }
        }
        assertTrue(foundInject, "Missing @Inject on appcompat$applyStandardTerminalCircuitToggle");

        // 2. Verify real HeiPatternInputFilterHandler bytecode has >= 3 RETURN opcodes (including early return)
        //    and simulate Mixin @At("RETURN") weaving directly on real ae2gtaddon bytecode.
        final Path addonJar = Paths.get(
            "../gtlite-minimal-test/stage5/full/mods/ae2gtaddon-1.1.0-java21.jar"
        );
        final FakeKey circuit5 = new FakeKey("gt_circuit_5");
        final FakeKey ironIngot = new FakeKey("iron_ingot");
        final FakeKey altDust = new FakeKey("iron_dust");
        CircuitCardRuntimeGuard.setTestOverrides(null, key -> circuit5.equals(key));
        final Path prefFile = tempDir.resolve("appcompat-client-hei.properties");
        CircuitEncodingPreferenceStore.resetForTesting(prefFile);

        final Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        final Unsafe unsafe = (Unsafe) unsafeField.get(null);
        final ContainerPatternEncodingTerm standardContainer =
            (ContainerPatternEncodingTerm) unsafe.allocateInstance(ContainerPatternEncodingTerm.class);

        if (Files.isRegularFile(addonJar)) {
            final Map<String, byte[]> jarClasses = new HashMap<>();
            final String handlerName = "com.formlessDragon.ae2gtaddon.client.handler.HeiPatternInputFilterHandler";
            final String utilName = "com.formlessDragon.ae2gtaddon.util.Util";
            final String modeIfaceName = "com.formlessDragon.ae2gtaddon.integration.hei.ProcessingPatternCircuitImportMode";
            try (JarFile jf = new JarFile(addonJar.toFile())) {
                jarClasses.put(utilName, readJarClassBytes(jf, utilName));
                jarClasses.put(modeIfaceName, readJarClassBytes(jf, modeIfaceName));
                final byte[] rawHandler = readJarClassBytes(jf, handlerName);
                final ClassNode handlerNode = new ClassNode(Opcodes.ASM9);
                new ClassReader(rawHandler).accept(handlerNode, 0);

                MethodNode targetMethod = null;
                for (int i = 0; i < handlerNode.methods.size(); i++) {
                    final MethodNode m = handlerNode.methods.get(i);
                    if ("onPatternRecipeTransfer".equals(m.name)
                        && "(Lae2/api/client/PatternRecipeTransferEvent;)V".equals(m.desc)) {
                        targetMethod = m;
                        break;
                    }
                }
                assertTrue(targetMethod != null, "Missing onPatternRecipeTransfer in real HeiPatternInputFilterHandler");

                int returnCount = 0;
                final List<AbstractInsnNode> returns = new ArrayList<>();
                for (AbstractInsnNode insn = targetMethod.instructions.getFirst();
                     insn != null;
                     insn = insn.getNext()) {
                    if (insn.getOpcode() == Opcodes.RETURN) {
                        returnCount++;
                        returns.add(insn);
                    }
                }
                assertTrue(
                    returnCount >= 3,
                    "Expected >= 3 RETURN opcodes (non-processing, non-assembly-line early return, final), got "
                        + returnCount
                );

                // Weave @At("RETURN") hook before every RETURN instruction, mirroring Mixin @At("RETURN").
                for (int i = 0; i < returns.size(); i++) {
                    final InsnList hook = new InsnList();
                    hook.add(new VarInsnNode(Opcodes.ALOAD, 1));
                    hook.add(new MethodInsnNode(
                        Opcodes.INVOKESTATIC,
                        "github/formlessdragon/appcompat/bridge/circuitcard/client/CircuitCardHeiTransferClientBridge",
                        "filterStandardTerminalHeiTransferIfNeeded",
                        "(Lae2/api/client/PatternRecipeTransferEvent;)V",
                        false
                    ));
                    targetMethod.instructions.insertBefore(returns.get(i), hook);
                }

                final ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
                handlerNode.accept(cw);
                jarClasses.put(handlerName, cw.toByteArray());
            }

            final InMemoryClassLoader loader = new InMemoryClassLoader(
                CircuitCardAddonTest.class.getClassLoader(), jarClasses
            );
            final Class<?> wovenHandlerClass = Class.forName(handlerName, true, loader);
            final Object handlerInstance = wovenHandlerClass.getDeclaredConstructor().newInstance();
            final Method onTransfer = wovenHandlerClass.getMethod(
                "onPatternRecipeTransfer", PatternRecipeTransferEvent.class
            );

            // (a) Green (ignoreCircuit == false): non-Assembly-Line GT recipe keeps programmed circuit.
            CircuitEncodingPreferenceStore.setIgnoreCircuit(false);
            final PatternRecipeTransferSlot keepCircuitSlot =
                new PatternRecipeTransferSlot(0, new GenericStack(circuit5, 1L));
            final PatternRecipeTransferSlot keepMaterialSlot =
                new PatternRecipeTransferSlot(1, new GenericStack(ironIngot, 4L), List.of(ironIngot, circuit5, altDust));
            final PatternRecipeTransferEvent greenEvent = new PatternRecipeTransferEvent(
                standardContainer, EncodingMode.PROCESSING, "gregtech:assembler", "Assembler",
                null, List.of(keepCircuitSlot, keepMaterialSlot), List.of()
            );
            onTransfer.invoke(handlerInstance, greenEvent);
            assertFalse(keepCircuitSlot.isEmpty(), "Green toggle must preserve programmed circuit slot");
            assertEquals(circuit5, keepCircuitSlot.getStack().what());
            assertTrue(keepMaterialSlot.getCandidates().contains(circuit5));

            // (b) Red (ignoreCircuit == true): hits offset-63 early return for non-Assembly-Line GT recipe,
            //     and @At("RETURN") hook MUST still strip circuit slot and circuit candidates.
            CircuitEncodingPreferenceStore.setIgnoreCircuit(true);
            final PatternRecipeTransferSlot dropCircuitSlot =
                new PatternRecipeTransferSlot(0, new GenericStack(circuit5, 1L));
            final PatternRecipeTransferSlot dropMaterialSlot =
                new PatternRecipeTransferSlot(1, new GenericStack(ironIngot, 4L), List.of(ironIngot, circuit5, altDust));
            final PatternRecipeTransferEvent redEvent = new PatternRecipeTransferEvent(
                standardContainer, EncodingMode.PROCESSING, "gregtech:assembler", "Assembler",
                null, List.of(dropCircuitSlot, dropMaterialSlot), List.of()
            );
            onTransfer.invoke(handlerInstance, redEvent);
            assertTrue(dropCircuitSlot.isEmpty(), "Red toggle must clear programmed circuit slot on early return");
            assertFalse(dropMaterialSlot.isEmpty(), "Non-circuit material slot must remain intact");
            assertEquals(ironIngot, dropMaterialSlot.getStack().what());
            assertFalse(dropMaterialSlot.getCandidates().contains(circuit5), "Circuit candidate must be removed");
            assertTrue(dropMaterialSlot.getCandidates().contains(altDust), "Non-circuit candidate must remain");

            // (c) Crafting mode with Red toggle: unaffected (non-processing early return).
            final PatternRecipeTransferSlot craftingCircuitSlot =
                new PatternRecipeTransferSlot(0, new GenericStack(circuit5, 1L));
            final PatternRecipeTransferEvent craftingEvent = new PatternRecipeTransferEvent(
                standardContainer, EncodingMode.CRAFTING, "minecraft.crafting", "Crafting",
                null, List.of(craftingCircuitSlot), List.of()
            );
            onTransfer.invoke(handlerInstance, craftingEvent);
            assertFalse(craftingCircuitSlot.isEmpty(), "Crafting mode transfer must not strip circuits");

            // (d) Split-brain hardening: container implements ProcessingPatternCircuitImportMode with
            //     ae2gtaddon$ignoreCircuit() == false (e.g. MixinContainerPatternEncodingTerm applied while
            //     MixinProcessingEncodingPanel was not applied), while preference store is Red (ignoreCircuit == true).
            final String splitBrainName = "github.formlessdragon.appcompat.bridge.circuitcard.SplitBrainTestContainer";
            final byte[] splitBrainBytes = generateSplitBrainContainerClass(splitBrainName);
            final Map<String, byte[]> splitClasses = new HashMap<>(jarClasses);
            splitClasses.put(splitBrainName, splitBrainBytes);
            final InMemoryClassLoader splitLoader = new InMemoryClassLoader(
                CircuitCardAddonTest.class.getClassLoader(), splitClasses
            );
            final Class<?> splitContainerClass = Class.forName(splitBrainName, true, splitLoader);
            final Class<?> splitIface = Class.forName(modeIfaceName, true, splitLoader);
            final ContainerPatternEncodingTerm splitContainer =
                (ContainerPatternEncodingTerm) unsafe.allocateInstance(splitContainerClass);
            assertTrue(splitIface.isInstance(splitContainer), "Split-brain container must implement circuit import mode");
            assertEquals(Boolean.FALSE, splitIface.getMethod("ae2gtaddon$ignoreCircuit").invoke(splitContainer));

            final Class<?> splitWovenHandlerClass = Class.forName(handlerName, true, splitLoader);
            final Object splitHandlerInstance = splitWovenHandlerClass.getDeclaredConstructor().newInstance();
            final Method splitOnTransfer = splitWovenHandlerClass.getMethod(
                "onPatternRecipeTransfer", PatternRecipeTransferEvent.class
            );

            CircuitEncodingPreferenceStore.setIgnoreCircuit(true);
            final PatternRecipeTransferSlot splitCircuitSlot =
                new PatternRecipeTransferSlot(0, new GenericStack(circuit5, 1L));
            final PatternRecipeTransferSlot splitMaterialSlot =
                new PatternRecipeTransferSlot(1, new GenericStack(ironIngot, 2L), List.of(ironIngot, circuit5));
            final PatternRecipeTransferEvent splitRedEvent = new PatternRecipeTransferEvent(
                splitContainer, EncodingMode.PROCESSING, "gregtech:chemical_reactor", "Chemical Reactor",
                null, List.of(splitCircuitSlot, splitMaterialSlot), List.of()
            );
            splitOnTransfer.invoke(splitHandlerInstance, splitRedEvent);
            assertTrue(
                splitCircuitSlot.isEmpty(),
                "Split-brain container (ignoreCircuit=false) must still honor Red preference store"
            );
            assertFalse(splitMaterialSlot.getCandidates().contains(circuit5));

            CircuitEncodingPreferenceStore.setIgnoreCircuit(false);
            final PatternRecipeTransferSlot splitGreenCircuitSlot =
                new PatternRecipeTransferSlot(0, new GenericStack(circuit5, 1L));
            final PatternRecipeTransferEvent splitGreenEvent = new PatternRecipeTransferEvent(
                splitContainer, EncodingMode.PROCESSING, "gregtech:chemical_reactor", "Chemical Reactor",
                null, List.of(splitGreenCircuitSlot), List.of()
            );
            splitOnTransfer.invoke(splitHandlerInstance, splitGreenEvent);
            assertFalse(splitGreenCircuitSlot.isEmpty(), "Split-brain container must preserve circuit when Green");
        } else {
            // Direct fallback check even if external stage5 jar is absent.
            CircuitEncodingPreferenceStore.setIgnoreCircuit(true);
            final PatternRecipeTransferSlot circuitSlot =
                new PatternRecipeTransferSlot(0, new GenericStack(circuit5, 1L));
            final PatternRecipeTransferEvent event = new PatternRecipeTransferEvent(
                standardContainer, EncodingMode.PROCESSING, "gregtech:assembler", "Assembler",
                null, List.of(circuitSlot), List.of()
            );
            CircuitCardHeiTransferClientBridge.filterStandardTerminalHeiTransferIfNeeded(event);
            assertTrue(circuitSlot.isEmpty());
        }
    }

    @Test
    void circuitCardAbiBridgeHasZeroClientDescriptorsAndMixinTargetsClientHelper() throws Exception {
        final String[] forbiddenClientRefs = new String[] {
            "ae2/api/client/PatternRecipeTransferEvent",
            "ae2/api/client/PatternRecipeTransferSlot",
            "ae2/api/client/",
            "ae2/client/",
            "net/minecraft/client/",
            "org/lwjgl/"
        };
        final String[] commonBridgeResources = new String[] {
            "github/formlessdragon/appcompat/bridge/circuitcard/CircuitCardAbiBridge.class",
            "github/formlessdragon/appcompat/bridge/circuitcard/CircuitCardAbiBridge$ExtendedHostAccess.class"
        };
        for (int r = 0; r < commonBridgeResources.length; r++) {
            final String resource = commonBridgeResources[r];
            final byte[] rawBytes = readOwnClassBytes(resource);
            final String rawLatin1 = new String(rawBytes, StandardCharsets.ISO_8859_1);
            for (int f = 0; f < forbiddenClientRefs.length; f++) {
                final String forbidden = forbiddenClientRefs[f];
                assertFalse(
                    rawLatin1.contains(forbidden),
                    resource + " must not reference client type/descriptor: " + forbidden
                );
            }
            final ClassNode cn = new ClassNode(Opcodes.ASM9);
            new ClassReader(rawBytes).accept(cn, 0);
            for (int m = 0; m < cn.methods.size(); m++) {
                final MethodNode mn = cn.methods.get(m);
                for (int f = 0; f < forbiddenClientRefs.length; f++) {
                    final String forbidden = forbiddenClientRefs[f];
                    assertFalse(
                        mn.desc != null && mn.desc.contains(forbidden),
                        resource + "#" + mn.name + " descriptor must not reference " + forbidden
                    );
                    assertFalse(
                        mn.signature != null && mn.signature.contains(forbidden),
                        resource + "#" + mn.name + " signature must not reference " + forbidden
                    );
                }
                for (AbstractInsnNode insn = mn.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof MethodInsnNode min) {
                        for (int f = 0; f < forbiddenClientRefs.length; f++) {
                            final String forbidden = forbiddenClientRefs[f];
                            assertFalse(
                                min.owner.contains(forbidden) || min.desc.contains(forbidden),
                                resource + "#" + mn.name + " invokes client reference: " + min.owner + "." + min.name + min.desc
                            );
                        }
                    }
                }
            }
        }

        // Verify client-only MixinCircuitCardHeiPatternInputFilterHandler calls CircuitCardHeiTransferClientBridge.
        final ClassNode mixinNode = readOwnClassNode(
            "github/formlessdragon/appcompat/mixin/circuitcard/MixinCircuitCardHeiPatternInputFilterHandler.class"
        );
        boolean invokesClientHelper = false;
        boolean invokesCommonBridge = false;
        for (int i = 0; i < mixinNode.methods.size(); i++) {
            final MethodNode mn = mixinNode.methods.get(i);
            if (!"appcompat$applyStandardTerminalCircuitToggle".equals(mn.name)) {
                continue;
            }
            for (AbstractInsnNode insn = mn.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof MethodInsnNode min) {
                    if ("github/formlessdragon/appcompat/bridge/circuitcard/client/CircuitCardHeiTransferClientBridge".equals(min.owner)
                        && "filterStandardTerminalHeiTransferIfNeeded".equals(min.name)
                        && "(Lae2/api/client/PatternRecipeTransferEvent;)V".equals(min.desc)) {
                        invokesClientHelper = true;
                    }
                    if ("github/formlessdragon/appcompat/bridge/circuitcard/CircuitCardAbiBridge".equals(min.owner)) {
                        invokesCommonBridge = true;
                    }
                }
            }
        }
        assertTrue(
            invokesClientHelper,
            "MixinCircuitCardHeiPatternInputFilterHandler must call CircuitCardHeiTransferClientBridge.filterStandardTerminalHeiTransferIfNeeded"
        );
        assertFalse(
            invokesCommonBridge,
            "MixinCircuitCardHeiPatternInputFilterHandler must not call common CircuitCardAbiBridge"
        );

        // Verify CircuitCardHeiTransferClientBridge is explicitly @SideOnly(Side.CLIENT).
        final ClassNode clientBridgeNode = readOwnClassNode(
            "github/formlessdragon/appcompat/bridge/circuitcard/client/CircuitCardHeiTransferClientBridge.class"
        );
        boolean hasSideOnlyClient = false;
        if (clientBridgeNode.visibleAnnotations != null) {
            for (int i = 0; i < clientBridgeNode.visibleAnnotations.size(); i++) {
                final AnnotationNode ann = clientBridgeNode.visibleAnnotations.get(i);
                if ("Lnet/minecraftforge/fml/relauncher/SideOnly;".equals(ann.desc)) {
                    final Object val = getAnnotationValue(ann, "value");
                    if (val instanceof String[] enumVal && enumVal.length == 2 && "CLIENT".equals(enumVal[1])) {
                        hasSideOnlyClient = true;
                    }
                }
            }
        }
        assertTrue(hasSideOnlyClient, "CircuitCardHeiTransferClientBridge must be annotated @SideOnly(Side.CLIENT)");
    }

    private static byte[] readOwnClassBytes(final String resourcePath) throws Exception {
        try (InputStream is = CircuitCardAddonTest.class.getClassLoader().getResourceAsStream(resourcePath)) {
            assertTrue(is != null, "Missing class resource: " + resourcePath);
            return is.readAllBytes();
        }
    }

    private static ClassNode readOwnClassNode(final String resourcePath) throws Exception {
        final ClassNode cn = new ClassNode(Opcodes.ASM9);
        new ClassReader(readOwnClassBytes(resourcePath)).accept(cn, 0);
        return cn;
    }

    private static Object getAnnotationValue(final AnnotationNode ann, final String key) {
        if (ann == null || ann.values == null) {
            return null;
        }
        for (int i = 0; i + 1 < ann.values.size(); i += 2) {
            if (key.equals(ann.values.get(i))) {
                return ann.values.get(i + 1);
            }
        }
        return null;
    }

    private static byte[] readJarClassBytes(final JarFile jf, final String binaryName) throws Exception {
        final String entryName = binaryName.replace('.', '/') + ".class";
        final JarEntry entry = jf.getJarEntry(entryName);
        assertTrue(entry != null, "Missing jar entry: " + entryName);
        try (InputStream is = jf.getInputStream(entry)) {
            return is.readAllBytes();
        }
    }

    private static byte[] generateSplitBrainContainerClass(final String binaryName) {
        final String internal = binaryName.replace('.', '/');
        final ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        cw.visit(
            Opcodes.V21,
            Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL | Opcodes.ACC_SUPER,
            internal,
            null,
            "ae2/container/me/patternencode/ContainerPatternEncodingTerm",
            new String[] { "com/formlessDragon/ae2gtaddon/integration/hei/ProcessingPatternCircuitImportMode" }
        );
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "ae2gtaddon$ignoreCircuit", "()Z", null, null);
        mv.visitCode();
        mv.visitInsn(Opcodes.ICONST_0);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();

        mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "ae2gtaddon$setIgnoreCircuit", "(Z)V", null, null);
        mv.visitCode();
        mv.visitInsn(Opcodes.RETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();

        cw.visitEnd();
        return cw.toByteArray();
    }

    private static final class InMemoryClassLoader extends ClassLoader {
        private final Map<String, byte[]> classes;

        private InMemoryClassLoader(final ClassLoader parent, final Map<String, byte[]> classes) {
            super(parent);
            this.classes = classes;
        }

        @Override
        protected Class<?> loadClass(final String name, final boolean resolve) throws ClassNotFoundException {
            final byte[] bytes = this.classes.get(name);
            if (bytes != null) {
                Class<?> c = findLoadedClass(name);
                if (c == null) {
                    c = defineClass(name, bytes, 0, bytes.length);
                }
                if (resolve) {
                    resolveClass(c);
                }
                return c;
            }
            return super.loadClass(name, resolve);
        }
    }

    private static final class MissingITooltipFlagClassLoader extends ClassLoader {
        private final String targetName;
        private final byte[] targetBytes;

        private MissingITooltipFlagClassLoader(final ClassLoader parent,
                                               final String targetName,
                                               final byte[] targetBytes) {
            super(parent);
            this.targetName = targetName;
            this.targetBytes = targetBytes;
        }

        @Override
        protected Class<?> loadClass(final String name, final boolean resolve) throws ClassNotFoundException {
            if ("net.minecraft.client.util.ITooltipFlag".equals(name)) {
                throw new ClassNotFoundException("Simulated DedicatedServer missing client class: " + name);
            }
            if (this.targetName.equals(name)) {
                Class<?> c = findLoadedClass(name);
                if (c == null) {
                    c = defineClass(name, this.targetBytes, 0, this.targetBytes.length);
                }
                if (resolve) {
                    resolveClass(c);
                }
                return c;
            }
            return super.loadClass(name, resolve);
        }
    }

    private static byte[] generateSyntheticCircuitPatternDetailsWithClientTooltip(final String binaryName) {
        final String internal = binaryName.replace('.', '/');
        final String iPattern = "ae2/api/crafting/IPatternDetails";
        final String iPatternDesc = "L" + iPattern + ";";
        final ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        cw.visit(
            Opcodes.V21,
            Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL | Opcodes.ACC_SUPER,
            internal,
            null,
            "java/lang/Object",
            new String[] { iPattern }
        );
        cw.visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL, "delegate", iPatternDesc, null, null).visitEnd();
        cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "lastActiveCircuit", "I", null, Integer.valueOf(-99))
            .visitEnd();

        // public <init>(IPatternDetails delegate)
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "(" + iPatternDesc + ")V", null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitVarInsn(Opcodes.ALOAD, 1);
        mv.visitFieldInsn(Opcodes.PUTFIELD, internal, "delegate", iPatternDesc);
        mv.visitInsn(Opcodes.RETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();

        // public PatternDetailsTooltip getTooltip(World, net.minecraft.client.util.ITooltipFlag)
        mv = cw.visitMethod(
            Opcodes.ACC_PUBLIC,
            "getTooltip",
            "(Lnet/minecraft/world/World;Lnet/minecraft/client/util/ITooltipFlag;)Lae2/api/crafting/PatternDetailsTooltip;",
            null,
            null
        );
        mv.visitCode();
        mv.visitInsn(Opcodes.ACONST_NULL);
        mv.visitInsn(Opcodes.ARETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();

        // public AEItemKey getDefinition()
        mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "getDefinition", "()Lae2/api/stacks/AEItemKey;", null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitFieldInsn(Opcodes.GETFIELD, internal, "delegate", iPatternDesc);
        mv.visitMethodInsn(Opcodes.INVOKEINTERFACE, iPattern, "getDefinition", "()Lae2/api/stacks/AEItemKey;", true);
        mv.visitInsn(Opcodes.ARETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();

        // public IPatternDetails$IInput[] getInputs() -> empty array (circuit filtered)
        mv = cw.visitMethod(
            Opcodes.ACC_PUBLIC, "getInputs", "()[Lae2/api/crafting/IPatternDetails$IInput;", null, null
        );
        mv.visitCode();
        mv.visitInsn(Opcodes.ICONST_0);
        mv.visitTypeInsn(Opcodes.ANEWARRAY, "ae2/api/crafting/IPatternDetails$IInput");
        mv.visitInsn(Opcodes.ARETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();

        // public List getOutputs()
        mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "getOutputs", "()Ljava/util/List;", null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitFieldInsn(Opcodes.GETFIELD, internal, "delegate", iPatternDesc);
        mv.visitMethodInsn(Opcodes.INVOKEINTERFACE, iPattern, "getOutputs", "()Ljava/util/List;", true);
        mv.visitInsn(Opcodes.ARETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();

        // public static OptionalInt findCircuitConfiguration(IPatternDetails) -> OptionalInt.of(5)
        mv = cw.visitMethod(
            Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
            "findCircuitConfiguration",
            "(" + iPatternDesc + ")Ljava/util/OptionalInt;",
            null,
            null
        );
        mv.visitCode();
        mv.visitInsn(Opcodes.ICONST_5);
        mv.visitMethodInsn(Opcodes.INVOKESTATIC, "java/util/OptionalInt", "of", "(I)Ljava/util/OptionalInt;", false);
        mv.visitInsn(Opcodes.ARETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();

        // public static IPatternDetails filterIntegratedCircuits(IPatternDetails)
        mv = cw.visitMethod(
            Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
            "filterIntegratedCircuits",
            "(" + iPatternDesc + ")" + iPatternDesc,
            null,
            null
        );
        mv.visitCode();
        final Label wrapLabel = new Label();
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitTypeInsn(Opcodes.INSTANCEOF, internal);
        mv.visitJumpInsn(Opcodes.IFEQ, wrapLabel);
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitInsn(Opcodes.ARETURN);
        mv.visitLabel(wrapLabel);
        mv.visitTypeInsn(Opcodes.NEW, internal);
        mv.visitInsn(Opcodes.DUP);
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, internal, "<init>", "(" + iPatternDesc + ")V", false);
        mv.visitInsn(Opcodes.ARETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();

        // public static boolean isFiltered(IPatternDetails)
        mv = cw.visitMethod(
            Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
            "isFiltered",
            "(" + iPatternDesc + ")Z",
            null,
            null
        );
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitTypeInsn(Opcodes.INSTANCEOF, internal);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();

        // public static IPatternDetails unwrap(IPatternDetails)
        mv = cw.visitMethod(
            Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
            "unwrap",
            "(" + iPatternDesc + ")" + iPatternDesc,
            null,
            null
        );
        mv.visitCode();
        final Label passthroughLabel = new Label();
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitTypeInsn(Opcodes.INSTANCEOF, internal);
        mv.visitJumpInsn(Opcodes.IFEQ, passthroughLabel);
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitTypeInsn(Opcodes.CHECKCAST, internal);
        mv.visitFieldInsn(Opcodes.GETFIELD, internal, "delegate", iPatternDesc);
        mv.visitInsn(Opcodes.ARETURN);
        mv.visitLabel(passthroughLabel);
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitInsn(Opcodes.ARETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();

        // public static void setActiveCircuitConfiguration(int)
        mv = cw.visitMethod(
            Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
            "setActiveCircuitConfiguration",
            "(I)V",
            null,
            null
        );
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ILOAD, 0);
        mv.visitFieldInsn(Opcodes.PUTSTATIC, internal, "lastActiveCircuit", "I");
        mv.visitInsn(Opcodes.RETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();

        // public static void clearActiveCircuitConfiguration()
        mv = cw.visitMethod(
            Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
            "clearActiveCircuitConfiguration",
            "()V",
            null,
            null
        );
        mv.visitCode();
        mv.visitInsn(Opcodes.ICONST_M1);
        mv.visitFieldInsn(Opcodes.PUTSTATIC, internal, "lastActiveCircuit", "I");
        mv.visitInsn(Opcodes.RETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();

        cw.visitEnd();
        return cw.toByteArray();
    }

    private record FakePendingSend(String itemId, long amount, EnumFacing direction) {
    }

    private static final class FakeInput implements IPatternDetails.IInput {
        private final ae2.api.stacks.GenericStack[] possible;
        private final long multiplier;

        private FakeInput(final AEKey key, final long amount) {
            this.possible = new ae2.api.stacks.GenericStack[] { new ae2.api.stacks.GenericStack(key, 1L) };
            this.multiplier = amount;
        }

        @Override
        public ae2.api.stacks.GenericStack[] possibleInputs() {
            return this.possible;
        }

        @Override
        public long getMultiplier() {
            return this.multiplier;
        }

        @Override
        public boolean isValid(final AEKey input, final World level) {
            return this.possible[0].what().equals(input);
        }

        @Override
        public AEKey getRemainingKey(final AEKey template) {
            return null;
        }
    }

    private static final class Fake3InputPattern implements IPatternDetails {
        private final IInput[] inputs;

        private Fake3InputPattern(final AEKey a, final AEKey b, final AEKey circuit) {
            this.inputs = new IInput[] {
                new FakeInput(a, 2L),
                new FakeInput(b, 1L),
                new FakeInput(circuit, 1L)
            };
        }

        @Override
        public ae2.api.stacks.AEItemKey getDefinition() {
            return null;
        }

        @Override
        public IInput[] getInputs() {
            return this.inputs;
        }

        @Override
        public List<ae2.api.stacks.GenericStack> getOutputs() {
            return List.of();
        }

        @Override
        public void pushInputsToExternalInventory(final KeyCounter[] inputHolder, final PatternInputSink sink) {
            // Mirrors AEProcessingPattern.getInputPushMultiplier indexing inputHolder[0..inputs.length-1].
            if (inputHolder.length < this.inputs.length) {
                throw new ArrayIndexOutOfBoundsException("Index " + inputHolder.length + " out of bounds for length " + inputHolder.length);
            }
            for (int i = 0; i < this.inputs.length; i++) {
                inputHolder[i].forEach((k, amt) -> sink.pushInput(k, amt));
            }
        }
    }

    private static final class FakeFilteredCircuitPattern implements IPatternDetails {
        final IPatternDetails delegate;
        private final AEKey circuitKey;
        private final IInput[] filteredInputs;

        private FakeFilteredCircuitPattern(final IPatternDetails delegate, final AEKey circuitKey) {
            this.delegate = delegate;
            this.circuitKey = circuitKey;
            final IInput[] orig = delegate.getInputs();
            final List<IInput> kept = new ArrayList<>();
            for (int i = 0; i < orig.length; i++) {
                if (!orig[i].possibleInputs()[0].what().equals(circuitKey)) {
                    kept.add(orig[i]);
                }
            }
            this.filteredInputs = kept.toArray(new IInput[0]);
        }

        @Override
        public ae2.api.stacks.AEItemKey getDefinition() {
            return this.delegate.getDefinition();
        }

        @Override
        public IInput[] getInputs() {
            return this.filteredInputs;
        }

        @Override
        public List<ae2.api.stacks.GenericStack> getOutputs() {
            return this.delegate.getOutputs();
        }

        @Override
        public void pushInputsToExternalInventory(final KeyCounter[] inputHolder, final PatternInputSink sink) {
            final long mult = CircuitCardAbiBridge.getInputPushMultiplier(inputHolder, this.filteredInputs);
            final KeyCounter[] expanded = new KeyCounter[this.delegate.getInputs().length];
            expanded[0] = CircuitCardAbiBridge.filterInputCounter(inputHolder[0]);
            expanded[1] = CircuitCardAbiBridge.filterInputCounter(inputHolder[1]);
            expanded[2] = new KeyCounter();
            expanded[2].add(this.circuitKey, mult);
            this.delegate.pushInputsToExternalInventory(expanded, (k, amt) -> {
                if (!CircuitCardRuntimeGuard.isIntegratedCircuitKey(k)) {
                    sink.pushInput(k, amt);
                }
            });
        }
    }

    private static boolean hasMethodPrefix(final Map<String, Integer> invokes, final String methodSig) {
        final String prefix = methodSig + "->";
        for (final String key : invokes.keySet()) {
            if (key.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private static ToggleButton createHeadlessToggleButton(final Icon on, final Icon off,
                                                           final ToggleButton.Listener listener) throws Exception {
        final Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        final Unsafe unsafe = (Unsafe) unsafeField.get(null);
        final ToggleButton button = (ToggleButton) unsafe.allocateInstance(ToggleButton.class);

        final Field iconOnField = ToggleButton.class.getDeclaredField("iconOn");
        iconOnField.setAccessible(true);
        iconOnField.set(button, on);

        final Field iconOffField = ToggleButton.class.getDeclaredField("iconOff");
        iconOffField.setAccessible(true);
        iconOffField.set(button, off);

        final Field listenerField = ToggleButton.class.getDeclaredField("listener");
        listenerField.setAccessible(true);
        listenerField.set(button, listener);

        button.x = 0;
        button.y = 0;
        button.width = 16;
        button.height = 16;
        button.visible = true;
        button.enabled = true;
        return button;
    }

    private static void assertTooltipKey(final List<ITextComponent> lines, final String expectedKey) {
        assertFalse(lines.isEmpty());
        assertTrue(lines.get(0) instanceof TextComponentTranslation);
        assertEquals(expectedKey, ((TextComponentTranslation) lines.get(0)).getKey());
    }

    private static void inspectClass(final JarFile jf, final String entryName,
                                     final Map<String, String> fields,
                                     final Map<String, Integer> invokes) throws Exception {
        final JarEntry entry = jf.getJarEntry(entryName);
        assertTrue(entry != null, "Missing class in ae2gtaddon jar: " + entryName);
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

    private static final class RecordingGhostTarget implements CircuitCardRuntimeGuard.ReadableGhostCircuitTarget {
        int config;
        final List<String> events;

        private RecordingGhostTarget(final int initialConfig, final List<String> events) {
            this.config = initialConfig;
            this.events = events;
        }

        @Override
        public boolean hasGhostCircuitInventory() {
            return true;
        }

        @Override
        public void setGhostCircuitConfig(final int config) {
            this.config = config;
            this.events.add("setCircuit:" + config);
        }

        @Override
        public int appcompat$getGhostCircuitConfig() {
            return this.config;
        }
    }

    private static final class RecordingExternalDelegate implements PatternProviderTarget {
        final List<String> events;
        long nextInsertReturn;
        boolean throwOnInsert;

        private RecordingExternalDelegate(final List<String> events) {
            this.events = events;
        }

        @Override
        public long insert(final AEKey what, final long amount, final Actionable mode) {
            return insert(what, amount, mode, PatternProviderInsertionMode.DEFAULT);
        }

        @Override
        public long insert(final AEKey what, final long amount, final Actionable mode,
                           final PatternProviderInsertionMode insertionMode) {
            if (this.throwOnInsert) {
                this.events.add("insert:" + mode.name() + ":throw");
                throw new IllegalStateException("simulated external insert failure");
            }
            final String keyId = what instanceof FakeKey fk ? fk.id : String.valueOf(what);
            this.events.add("insert:" + mode.name() + ":" + keyId);
            return this.nextInsertReturn;
        }

        @Override
        public boolean containsPatternInput(final Set<AEKey> patternInputs) {
            return false;
        }

        @Override
        public boolean containsAnyStack() {
            return false;
        }

        @Override
        public boolean hasEmptySlots() {
            return true;
        }
    }

    private static final class RecordingMachineDelegate implements ICraftingMachine {
        final List<String> events;
        boolean nextResult;
        boolean throwOnPush;

        private RecordingMachineDelegate(final List<String> events) {
            this.events = events;
        }

        @Override
        public PatternContainerGroup getCraftingMachineInfo() {
            return null;
        }

        @Override
        public boolean pushPattern(final IPatternDetails patternDetails, final KeyCounter[] inputs,
                                   final int multiplier, final EnumFacing ejectionDirection) {
            if (this.throwOnPush) {
                this.events.add("pushPattern:throw");
                throw new IllegalStateException("simulated push failure");
            }
            this.events.add("pushPattern");
            return this.nextResult;
        }

        @Override
        public boolean acceptsPlans() {
            return true;
        }
    }

    private static final class FakeKey extends AEKey {
        final String id;

        private FakeKey(final String id) {
            this.id = id;
        }

        @Override
        public AEKeyType getType() {
            return AEKeyType.items();
        }

        @Override
        public AEKey dropSecondary() {
            return this;
        }

        @Override
        public NBTTagCompound toTag() {
            return new NBTTagCompound();
        }

        @Override
        public Object getPrimaryKey() {
            return this.id;
        }

        @Override
        public ResourceLocation getId() {
            return new ResourceLocation("test", this.id);
        }

        @Override
        public void writeToPacket(final PacketBuffer data) {
        }

        @Override
        public Object getReadOnlyStack() {
            return this.id;
        }

        @Override
        public NBTBase get(final String componentId) {
            return null;
        }

        @Override
        protected ITextComponent computeDisplayName() {
            return new TextComponentString(this.id);
        }

        @Override
        public void addDrops(final long amount, final List<ItemStack> drops, final World level, final BlockPos pos) {
        }

        @Override
        public boolean equals(final Object o) {
            return o instanceof FakeKey fk && this.id.equals(fk.id);
        }

        @Override
        public int hashCode() {
            return this.id.hashCode();
        }
    }
}
