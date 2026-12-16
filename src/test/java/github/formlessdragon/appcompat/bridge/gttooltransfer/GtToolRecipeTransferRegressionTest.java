package github.formlessdragon.appcompat.bridge.gttooltransfer;

import ae2.api.stacks.AEItemKey;
import ae2.api.stacks.AEKey;
import ae2.api.stacks.KeyCounter;
import ae2.container.me.common.GridInventoryEntry;
import ae2.container.me.common.IClientRepo;
import ae2.core.network.serverbound.RecipeTransferPacket;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import github.formlessdragon.appcompat.AppCompatGtToolTransferMixinLoader;
import github.formlessdragon.appcompat.mixin.gttooltransfer.GtToolTransferMixinPlugin;
import net.minecraft.init.Bootstrap;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.Ingredient;
import net.minecraft.nbt.NBTTagCompound;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Offline regression suite for GregTech multi-material tool HEI/AE2S recipe transfer expansion
 * (item:143).
 */
class GtToolRecipeTransferRegressionTest {

    private static final String LOADER_INTERNAL =
        "github/formlessdragon/appcompat/AppCompatGtToolTransferMixinLoader";
    private static final String GATE_INTERNAL =
        "github/formlessdragon/appcompat/bridge/gttooltransfer/GtToolRecipeTransferMixinGate";
    private static final String POLICY_INTERNAL =
        "github/formlessdragon/appcompat/bridge/gttooltransfer/GtToolRecipeTransferPolicy";
    private static final String SERVER_HELPER_INTERNAL =
        "github/formlessdragon/appcompat/bridge/gttooltransfer/GtToolRecipeTransferServerHelper";
    private static final String PLUGIN_INTERNAL =
        "github/formlessdragon/appcompat/mixin/gttooltransfer/GtToolTransferMixinPlugin";
    private static final String CLIENT_MIXIN_INTERNAL =
        "github/formlessdragon/appcompat/mixin/gttooltransfer/MixinStandardRecipeTransferHandler";
    private static final String SERVER_MIXIN_INTERNAL =
        "github/formlessdragon/appcompat/mixin/gttooltransfer/MixinRecipeTransferPacket";

    private static StubGtToolItem screwdriverItem;
    private static StubGtToolItem hammerItem;
    private static Item nonToolCircuitItem;

    @BeforeAll
    static void registerStubItems() {
        Bootstrap.register();
        screwdriverItem = new StubGtToolItem("screwdriver");
        hammerItem = new StubGtToolItem("hammer");
        nonToolCircuitItem = new Item();
    }

    @BeforeEach
    void installToolPredicate() {
        GtToolRecipeTransferPolicy.setGtToolPredicateForTesting(item -> item instanceof StubGtToolItem);
    }

    @AfterEach
    void resetGateOverrides() {
        GtToolRecipeTransferPolicy.setGtToolPredicateForTesting(null);
        GtToolRecipeTransferMixinGate.setModLoadedPredicateForTesting(null);
        GtToolRecipeTransferMixinGate.setClientSideSupplierForTesting(null);
    }

    @Test
    void ironToolPlaceholderExpandsToSteelAndDamagedSameToolOnly() {
        final AEItemKey ironScrewdriver = toolKey(screwdriverItem, "iron", 0);
        final AEItemKey steelScrewdriver = toolKey(screwdriverItem, "steel", 0);
        final AEItemKey damagedIronScrewdriver = toolKey(screwdriverItem, "iron", 12);
        final AEItemKey damagedSteelScrewdriver = toolKey(screwdriverItem, "steel", 45);
        final AEItemKey steelHammer = toolKey(hammerItem, "steel", 0);
        final AEItemKey circuit1 = nbtKey(nonToolCircuitItem, "Configuration", 1);

        assertNotEquals(ironScrewdriver, steelScrewdriver,
            "AEItemKey must distinguish Iron vs Steel GT tools by NBT");
        assertNotEquals(ironScrewdriver, damagedIronScrewdriver,
            "AEItemKey must distinguish undamaged vs damaged GT tools by NBT");

        final List<AEItemKey> original = List.of(ironScrewdriver);
        final List<AEItemKey> extras = List.of(
            steelScrewdriver,
            damagedIronScrewdriver,
            damagedSteelScrewdriver,
            steelHammer,
            circuit1,
            steelScrewdriver // duplicate
        );

        final List<AEItemKey> expanded = GtToolRecipeTransferPolicy.expandCandidates(
            original, extras, AEItemKey::getItem, GtToolRecipeTransferServerHelper::isGtToolItem);

        assertEquals(4, expanded.size(), "Must include original Iron + Steel + damaged Iron + damaged Steel only");
        assertEquals(ironScrewdriver, expanded.get(0), "Original candidate tie-break order must be preserved");
        assertTrue(expanded.contains(steelScrewdriver));
        assertTrue(expanded.contains(damagedIronScrewdriver));
        assertTrue(expanded.contains(damagedSteelScrewdriver));
        assertFalse(expanded.contains(steelHammer), "Different GT tool type must never cross-match");
        assertFalse(expanded.contains(circuit1), "Non-tool item must never be added");

        // Must be accepted by AE2S RecipeTransferPacket.Input validation.
        final RecipeTransferPacket.Input packetInput = new RecipeTransferPacket.Input(1, 1, expanded);
        assertEquals(4, packetInput.candidates().size());
    }

    @Test
    void nonToolNbtItemsRemainStrictlyExactMatch() {
        final AEItemKey circuit1 = nbtKey(nonToolCircuitItem, "Configuration", 1);
        final AEItemKey circuit2 = nbtKey(nonToolCircuitItem, "Configuration", 2);
        final AEItemKey circuit3 = nbtKey(nonToolCircuitItem, "Configuration", 3);

        final List<AEItemKey> original = List.of(circuit1);
        final List<AEItemKey> expanded = GtToolRecipeTransferPolicy.expandCandidates(
            original,
            List.of(circuit2, circuit3),
            AEItemKey::getItem,
            GtToolRecipeTransferServerHelper::isGtToolItem);

        assertSame(original, expanded,
            "Non-tool NBT slots must bypass expansion and preserve exact AEItemKey matching");
        assertEquals(List.of(circuit1), expanded);
    }

    @Test
    void mixedSlotPreservesNonToolCandidatesWhileExpandingOnlyGtTools() {
        final AEItemKey ironScrewdriver = toolKey(screwdriverItem, "iron", 0);
        final AEItemKey steelScrewdriver = toolKey(screwdriverItem, "steel", 0);
        final AEItemKey nonGtScrewdriverVariantA = nbtKey(nonToolCircuitItem, "Mode", 1);
        final AEItemKey nonGtScrewdriverVariantB = nbtKey(nonToolCircuitItem, "Mode", 2);

        final List<AEItemKey> original = List.of(ironScrewdriver, nonGtScrewdriverVariantA);
        final List<AEItemKey> expanded = GtToolRecipeTransferPolicy.expandCandidates(
            original,
            List.of(steelScrewdriver, nonGtScrewdriverVariantB),
            AEItemKey::getItem,
            GtToolRecipeTransferServerHelper::isGtToolItem);

        assertEquals(List.of(ironScrewdriver, nonGtScrewdriverVariantA, steelScrewdriver), expanded,
            "Mixed oreDict slot must keep exact non-GT candidate and expand only IGTTool variants");
    }

    @Test
    void expansionEnforces256CandidateCapForPacketInput() {
        final AEItemKey ironScrewdriver = toolKey(screwdriverItem, "iron", 0);
        final List<AEItemKey> extras = new ArrayList<>(320);
        for (int durability = 1; durability <= 320; durability++) {
            extras.add(toolKey(screwdriverItem, "steel", durability));
        }

        final List<AEItemKey> expanded = GtToolRecipeTransferPolicy.expandCandidates(
            List.of(ironScrewdriver),
            extras,
            AEItemKey::getItem,
            GtToolRecipeTransferServerHelper::isGtToolItem);

        assertEquals(GtToolRecipeTransferPolicy.MAX_CANDIDATES, expanded.size(),
            "Candidate list must never exceed RecipeTransferPacket.Input's 256 cap");
        assertEquals(ironScrewdriver, expanded.get(0));

        // Verify RecipeTransferPacket.Input accepts the capped list without IllegalArgumentException.
        final RecipeTransferPacket.Input packetInput = new RecipeTransferPacket.Input(2, 1, expanded);
        assertEquals(256, packetInput.candidates().size());
    }

    @Test
    void serverKeyCounterFuzzyIgnoreAllFindsSteelAndDamagedToolsInWirelessStorage() {
        final AEItemKey ironScrewdriver = toolKey(screwdriverItem, "iron", 0);
        final AEItemKey steelScrewdriver = toolKey(screwdriverItem, "steel", 0);
        final AEItemKey damagedTitaniumScrewdriver = toolKey(screwdriverItem, "titanium", 77);
        final AEItemKey depletedBronzeScrewdriver = toolKey(screwdriverItem, "bronze", 5);
        final AEItemKey steelHammer = toolKey(hammerItem, "steel", 0);
        final AEItemKey circuit1 = nbtKey(nonToolCircuitItem, "Configuration", 1);

        final KeyCounter wirelessStorage = new KeyCounter();
        wirelessStorage.add(steelScrewdriver, 1L);
        wirelessStorage.add(damagedTitaniumScrewdriver, 2L);
        wirelessStorage.add(depletedBronzeScrewdriver, 0L); // zero stored must be ignored
        wirelessStorage.add(steelHammer, 1L);
        wirelessStorage.add(circuit1, 64L);

        final List<AEItemKey> original = List.of(ironScrewdriver);
        final GtToolRecipeTransferPolicy.ExpansionSession<AEItemKey, Item> session =
            GtToolRecipeTransferPolicy.begin(
                original, AEItemKey::getItem, GtToolRecipeTransferServerHelper::isGtToolItem);
        assertNotNull(session);

        GtToolRecipeTransferServerHelper.expandFromKeyCounter(session, original, wirelessStorage);

        assertTrue(session.hasAdded());
        final List<AEItemKey> expanded = session.finish();
        assertEquals(3, expanded.size());
        assertEquals(ironScrewdriver, expanded.get(0));
        assertTrue(expanded.contains(steelScrewdriver));
        assertTrue(expanded.contains(damagedTitaniumScrewdriver));
        assertFalse(expanded.contains(depletedBronzeScrewdriver), "Zero-amount ME entries must not be added");
        assertFalse(expanded.contains(steelHammer), "Different GT tool in ME storage must not match");
        assertFalse(expanded.contains(circuit1), "Non-tool in ME storage must not match");
    }

    @Test
    void clientRepoExpansionFindsMatchingGtToolVariantsAndIgnoresOtherItems() {
        final AEItemKey ironScrewdriver = toolKey(screwdriverItem, "iron", 0);
        final AEItemKey steelScrewdriver = toolKey(screwdriverItem, "steel", 0);
        final AEItemKey craftableTungstenScrewdriver = toolKey(screwdriverItem, "tungsten_steel", 0);
        final AEItemKey emptyNotCraftableScrewdriver = toolKey(screwdriverItem, "bronze", 0);
        final AEItemKey steelHammer = toolKey(hammerItem, "steel", 0);

        final Set<GridInventoryEntry> repoEntries = new LinkedHashSet<>();
        repoEntries.add(new GridInventoryEntry(1L, steelScrewdriver, 1L, 0L, false));
        repoEntries.add(new GridInventoryEntry(2L, craftableTungstenScrewdriver, 0L, 0L, true));
        repoEntries.add(new GridInventoryEntry(3L, emptyNotCraftableScrewdriver, 0L, 0L, false));
        repoEntries.add(new GridInventoryEntry(4L, steelHammer, 3L, 0L, false));

        final IClientRepo repo = new StubClientRepo(repoEntries);
        final GtToolRecipeTransferPolicy.ExpansionSession<AEItemKey, Item> session =
            GtToolRecipeTransferPolicy.begin(
                List.of(ironScrewdriver), AEItemKey::getItem, GtToolRecipeTransferClientHelper::isGtToolItem);
        assertNotNull(session);

        GtToolRecipeTransferClientHelper.expandFromClientRepo(session, repo);

        final List<AEItemKey> expanded = session.finish();
        assertEquals(3, expanded.size());
        assertEquals(ironScrewdriver, expanded.get(0));
        assertTrue(expanded.contains(steelScrewdriver));
        assertTrue(expanded.contains(craftableTungstenScrewdriver));
        assertFalse(expanded.contains(emptyNotCraftableScrewdriver));
        assertFalse(expanded.contains(steelHammer));
    }

    @Test
    void mixinGateEnforcesDedicatedServerAndModPresenceIsolation() {
        final AppCompatGtToolTransferMixinLoader loader = new AppCompatGtToolTransferMixinLoader();
        final GtToolTransferMixinPlugin plugin = new GtToolTransferMixinPlugin();
        assertEquals(List.of(AppCompatGtToolTransferMixinLoader.MIXIN_CONFIG), loader.getMixinConfigs());

        // Physical client with ae2 + jei + gregtech: both client and server mixins apply.
        GtToolRecipeTransferMixinGate.setClientSideSupplierForTesting(() -> true);
        GtToolRecipeTransferMixinGate.setModLoadedPredicateForTesting(
            id -> "ae2".equals(id) || "jei".equals(id) || "gregtech".equals(id));
        assertTrue(loader.shouldMixinConfigQueue(AppCompatGtToolTransferMixinLoader.MIXIN_CONFIG));
        assertFalse(loader.shouldMixinConfigQueue("other.mixin.json"));
        assertTrue(plugin.shouldApplyMixin(
            GtToolRecipeTransferMixinGate.CLIENT_TARGET_CLASS,
            GtToolRecipeTransferMixinGate.CLIENT_MIXIN_CLASS));
        assertTrue(plugin.shouldApplyMixin(
            GtToolRecipeTransferMixinGate.SERVER_TARGET_CLASS,
            GtToolRecipeTransferMixinGate.SERVER_MIXIN_CLASS));

        // Dedicated server with ae2 + gregtech (no jei): config queues, ONLY server mixin applies.
        GtToolRecipeTransferMixinGate.setClientSideSupplierForTesting(() -> false);
        GtToolRecipeTransferMixinGate.setModLoadedPredicateForTesting(
            id -> "ae2".equals(id) || "gregtech".equals(id));
        assertTrue(loader.shouldMixinConfigQueue(AppCompatGtToolTransferMixinLoader.MIXIN_CONFIG));
        assertFalse(plugin.shouldApplyMixin(
            GtToolRecipeTransferMixinGate.CLIENT_TARGET_CLASS,
            GtToolRecipeTransferMixinGate.CLIENT_MIXIN_CLASS),
            "Client HEI mixin must never apply on a dedicated server");
        assertTrue(plugin.shouldApplyMixin(
            GtToolRecipeTransferMixinGate.SERVER_TARGET_CLASS,
            GtToolRecipeTransferMixinGate.SERVER_MIXIN_CLASS));

        // Client with ae2 + gregtech but NO jei: only server mixin applies.
        GtToolRecipeTransferMixinGate.setClientSideSupplierForTesting(() -> true);
        GtToolRecipeTransferMixinGate.setModLoadedPredicateForTesting(
            id -> "ae2".equals(id) || "gregtech".equals(id));
        assertFalse(plugin.shouldApplyMixin(
            GtToolRecipeTransferMixinGate.CLIENT_TARGET_CLASS,
            GtToolRecipeTransferMixinGate.CLIENT_MIXIN_CLASS));
        assertTrue(plugin.shouldApplyMixin(
            GtToolRecipeTransferMixinGate.SERVER_TARGET_CLASS,
            GtToolRecipeTransferMixinGate.SERVER_MIXIN_CLASS));

        // Missing GregTech: nothing queues or applies on either side.
        GtToolRecipeTransferMixinGate.setClientSideSupplierForTesting(() -> true);
        GtToolRecipeTransferMixinGate.setModLoadedPredicateForTesting(
            id -> "ae2".equals(id) || "jei".equals(id));
        assertFalse(loader.shouldMixinConfigQueue(AppCompatGtToolTransferMixinLoader.MIXIN_CONFIG));
        assertFalse(plugin.shouldApplyMixin(
            GtToolRecipeTransferMixinGate.CLIENT_TARGET_CLASS,
            GtToolRecipeTransferMixinGate.CLIENT_MIXIN_CLASS));
        assertFalse(plugin.shouldApplyMixin(
            GtToolRecipeTransferMixinGate.SERVER_TARGET_CLASS,
            GtToolRecipeTransferMixinGate.SERVER_MIXIN_CLASS));

        // Missing AE2: nothing queues or applies.
        GtToolRecipeTransferMixinGate.setModLoadedPredicateForTesting(
            id -> "jei".equals(id) || "gregtech".equals(id));
        assertFalse(loader.shouldMixinConfigQueue(AppCompatGtToolTransferMixinLoader.MIXIN_CONFIG));
        assertFalse(plugin.shouldApplyMixin(
            GtToolRecipeTransferMixinGate.SERVER_TARGET_CLASS,
            GtToolRecipeTransferMixinGate.SERVER_MIXIN_CLASS));

        // Unknown mixin class is rejected.
        GtToolRecipeTransferMixinGate.setModLoadedPredicateForTesting(id -> true);
        assertFalse(plugin.shouldApplyMixin("some.Target", "some.UnknownMixin"));
    }

    @Test
    void reflectiveGtToolLookupDegradesSafelyWhenOptionalInterfacesAreAbsent() {
        GtToolRecipeTransferPolicy.setGtToolPredicateForTesting(null);
        assertFalse(GtToolRecipeTransferPolicy.isGtToolItem(null));
        assertFalse(GtToolRecipeTransferPolicy.isGtToolItem(nonToolCircuitItem));
    }

    @Test
    void mixinConfigAndLoaderHaveZeroHardLinksAndMatchDeployedSupergiantBytecode() throws IOException {
        // 1. Verify mixin JSON structure.
        final JsonObject config;
        try (InputStream stream = getClass().getClassLoader().getResourceAsStream(
            AppCompatGtToolTransferMixinLoader.MIXIN_CONFIG)) {
            assertNotNull(stream, "Missing " + AppCompatGtToolTransferMixinLoader.MIXIN_CONFIG);
            config = new JsonParser().parse(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
        assertFalse(config.get("required").getAsBoolean());
        assertEquals("github.formlessdragon.appcompat.mixin.gttooltransfer", config.get("package").getAsString());
        assertEquals("github.formlessdragon.appcompat.mixin.gttooltransfer.GtToolTransferMixinPlugin",
            config.get("plugin").getAsString());

        final JsonArray commonMixins = config.getAsJsonArray("mixins");
        final JsonArray clientMixins = config.getAsJsonArray("client");
        assertEquals(1, commonMixins.size());
        assertEquals("MixinRecipeTransferPacket", commonMixins.get(0).getAsString());
        assertEquals(1, clientMixins.size());
        assertEquals("MixinStandardRecipeTransferHandler", clientMixins.get(0).getAsString());

        // 2. Zero hard-linking to ae2/jei/gregtech/client in loader, gate, policy, and plugin.
        final String[] forbiddenBootstrapPrefixes = {
            "ae2/", "mezz/jei/", "gregtech/", "net/minecraft/client/"
        };
        assertNoForbiddenTypeReferences(readClassNode(LOADER_INTERNAL), forbiddenBootstrapPrefixes);
        assertNoForbiddenTypeReferences(readClassNode(GATE_INTERNAL), forbiddenBootstrapPrefixes);
        assertNoForbiddenTypeReferences(readClassNode(POLICY_INTERNAL), forbiddenBootstrapPrefixes);
        assertNoForbiddenTypeReferences(readClassNode(PLUGIN_INTERNAL), forbiddenBootstrapPrefixes);

        // 3. Server mixin and server helper must never reference JEI/HEI, GregTech, or client classes.
        final String[] forbiddenServerPrefixes = {
            "mezz/jei/", "net/minecraft/client/", "ae2/client/", "gregtech/"
        };
        assertNoForbiddenTypeReferences(readClassNode(SERVER_MIXIN_INTERNAL), forbiddenServerPrefixes);
        assertNoForbiddenTypeReferences(readClassNode(SERVER_HELPER_INTERNAL), forbiddenServerPrefixes);

        // 4. Verify mixin annotations and match against deployed Supergiant-Forge jar if present.
        final ClassNode clientMixinNode = readClassNode(CLIENT_MIXIN_INTERNAL);
        assertNotNull(findAnnotation(clientMixinNode.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/Mixin;"));
        final ClassNode serverMixinNode = readClassNode(SERVER_MIXIN_INTERNAL);
        assertNotNull(findAnnotation(serverMixinNode.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/Mixin;"));

        final Path supergiantJar = Paths.get(
            "../gtlite-minimal-test/stage5/full/mods/AppliedEnergistics2-Supergiant-1.1.7-forge.1.0.0+2ba264551-all.jar");
        if (Files.isRegularFile(supergiantJar)) {
            try (JarFile jar = new JarFile(supergiantJar.toFile())) {
                final ClassNode handlerNode = readClassFromJar(jar,
                    "ae2/integration/modules/hei/StandardRecipeTransferHandler.class");
                final MethodNode transferMethod = findMethod(handlerNode, "transferRecipe",
                    "(Lnet/minecraft/inventory/Container;Lmezz/jei/api/gui/IRecipeLayout;Lnet/minecraft/entity/player/EntityPlayer;ZZ)Lmezz/jei/api/recipe/transfer/IRecipeTransferError;");
                assertNotNull(transferMethod, "Target transferRecipe method must exist in deployed AE2S jar");
                assertTrue(hasNewConstructorCall(transferMethod,
                        "ae2/core/network/serverbound/RecipeTransferPacket$Input", "(IILjava/util/List;)V"),
                    "Target NEW RecipeTransferPacket$Input(int, int, List) site must exist in StandardRecipeTransferHandler");

                final ClassNode packetNode = readClassFromJar(jar,
                    "ae2/core/network/serverbound/RecipeTransferPacket.class");
                final MethodNode handleServer = findMethod(packetNode, "handleServer",
                    "(Lnet/minecraft/entity/player/EntityPlayerMP;)V");
                assertNotNull(handleServer, "Target handleServer method must exist in deployed AE2S jar");
                assertTrue(hasMethodInvoke(handleServer,
                        "ae2/core/network/serverbound/RecipeTransferPacket",
                        "selectCandidates",
                        "(Ljava/util/List;Lnet/minecraft/inventory/Container;Lae2/api/integrations/recipetransfer/RecipeTransferSource;Ljava/util/function/Predicate;)[Lae2/api/stacks/AEItemKey;"),
                    "Target selectCandidates invoke site must exist in RecipeTransferPacket.handleServer");
            }
        }
    }

    private static AEItemKey toolKey(final Item item, final String material, final int durability) {
        final ItemStack stack = new ItemStack(item, 1, 0);
        final NBTTagCompound root = new NBTTagCompound();
        final NBTTagCompound toolTag = new NBTTagCompound();
        toolTag.setString("Material", material);
        toolTag.setInteger("MaxDurability", 256);
        if (durability > 0) {
            toolTag.setInteger("Durability", durability);
        }
        root.setTag("GT.Tool", toolTag);
        stack.setTagCompound(root);
        final AEItemKey key = AEItemKey.of(stack);
        assertNotNull(key);
        return key;
    }

    private static AEItemKey nbtKey(final Item item, final String tagKey, final int value) {
        final ItemStack stack = new ItemStack(item, 1, 0);
        final NBTTagCompound root = new NBTTagCompound();
        root.setInteger(tagKey, value);
        stack.setTagCompound(root);
        final AEItemKey key = AEItemKey.of(stack);
        assertNotNull(key);
        return key;
    }

    private static ClassNode readClassNode(final String internalName) throws IOException {
        try (InputStream stream = GtToolRecipeTransferRegressionTest.class.getClassLoader()
            .getResourceAsStream(internalName + ".class")) {
            assertNotNull(stream, "Missing compiled class " + internalName);
            final ClassNode node = new ClassNode(Opcodes.ASM9);
            new ClassReader(stream).accept(node, 0);
            return node;
        }
    }

    private static ClassNode readClassFromJar(final JarFile jar, final String entryName) throws IOException {
        final JarEntry entry = jar.getJarEntry(entryName);
        assertNotNull(entry, "Missing class entry " + entryName);
        try (InputStream stream = jar.getInputStream(entry)) {
            final ClassNode node = new ClassNode(Opcodes.ASM9);
            new ClassReader(stream).accept(node, 0);
            return node;
        }
    }

    private static void assertNoForbiddenTypeReferences(final ClassNode node, final String[] forbiddenPrefixes) {
        assertDescriptorClean(node.name, node.superName, forbiddenPrefixes);
        if (node.interfaces != null) {
            for (final String iface : node.interfaces) {
                assertDescriptorClean(node.name, iface, forbiddenPrefixes);
            }
        }
        if (node.fields != null) {
            for (final FieldNode field : node.fields) {
                assertDescriptorClean(node.name + "#" + field.name, field.desc, forbiddenPrefixes);
            }
        }
        if (node.methods != null) {
            for (final MethodNode method : node.methods) {
                assertDescriptorClean(node.name + "#" + method.name, method.desc, forbiddenPrefixes);
                for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof MethodInsnNode) {
                        final MethodInsnNode call = (MethodInsnNode) insn;
                        assertDescriptorClean(node.name + "#" + method.name, call.owner, forbiddenPrefixes);
                        assertDescriptorClean(node.name + "#" + method.name, call.desc, forbiddenPrefixes);
                    } else if (insn instanceof TypeInsnNode) {
                        final TypeInsnNode typeInsn = (TypeInsnNode) insn;
                        assertDescriptorClean(node.name + "#" + method.name, typeInsn.desc, forbiddenPrefixes);
                    }
                }
            }
        }
    }

    private static void assertDescriptorClean(final String location,
                                              final String text,
                                              final String[] forbiddenPrefixes) {
        if (text == null) {
            return;
        }
        for (final String prefix : forbiddenPrefixes) {
            assertFalse(text.contains(prefix),
                "Forbidden hard reference '" + prefix + "' in " + location + " (" + text + ")");
        }
    }

    private static AnnotationNode findAnnotation(final List<AnnotationNode> annotations, final String desc) {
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

    private static MethodNode findMethod(final ClassNode node, final String name, final String desc) {
        if (node.methods == null) {
            return null;
        }
        for (final MethodNode method : node.methods) {
            if (name.equals(method.name) && desc.equals(method.desc)) {
                return method;
            }
        }
        return null;
    }

    private static boolean hasNewConstructorCall(final MethodNode method,
                                                 final String owner,
                                                 final String initDesc) {
        boolean sawNew = false;
        for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn.getOpcode() == Opcodes.NEW && insn instanceof TypeInsnNode
                && owner.equals(((TypeInsnNode) insn).desc)) {
                sawNew = true;
            }
            if (sawNew && insn.getOpcode() == Opcodes.INVOKESPECIAL && insn instanceof MethodInsnNode) {
                final MethodInsnNode call = (MethodInsnNode) insn;
                if (owner.equals(call.owner) && "<init>".equals(call.name) && initDesc.equals(call.desc)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean hasMethodInvoke(final MethodNode method,
                                           final String owner,
                                           final String name,
                                           final String desc) {
        for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn instanceof MethodInsnNode) {
                final MethodInsnNode call = (MethodInsnNode) insn;
                if (owner.equals(call.owner) && name.equals(call.name) && desc.equals(call.desc)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static final class StubClientRepo implements IClientRepo {

        private final Set<GridInventoryEntry> entries;

        StubClientRepo(final Set<GridInventoryEntry> entries) {
            this.entries = entries;
        }

        @Override
        public void handleUpdate(final boolean fullUpdate, final List<GridInventoryEntry> entries) {
        }

        @Override
        public Set<GridInventoryEntry> getAllEntries() {
            return this.entries;
        }

        @Override
        public Collection<GridInventoryEntry> getByIngredient(final Ingredient ingredient) {
            final List<GridInventoryEntry> matches = new ArrayList<>();
            for (final GridInventoryEntry entry : this.entries) {
                if (entry != null && entry.what() instanceof AEItemKey
                    && ((AEItemKey) entry.what()).matches(ingredient)) {
                    matches.add(entry);
                }
            }
            return matches;
        }

        @Override
        public GridInventoryEntry getByKey(final AEKey what) {
            for (final GridInventoryEntry entry : this.entries) {
                if (entry != null && what.equals(entry.what())) {
                    return entry;
                }
            }
            return null;
        }
    }

    private static final class StubGtToolItem extends Item {

        private final String toolId;

        StubGtToolItem(final String toolId) {
            this.toolId = toolId;
            setMaxStackSize(1);
        }

        String toolId() {
            return this.toolId;
        }
    }
}
