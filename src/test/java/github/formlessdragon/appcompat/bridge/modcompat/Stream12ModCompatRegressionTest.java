package github.formlessdragon.appcompat.bridge.modcompat;

import ae2.api.features.P2PTunnelAttunement;
import appeng.api.config.Actionable;
import appeng.api.config.FuzzyMode;
import appeng.api.config.TunnelType;
import appeng.api.features.IP2PTunnelRegistry;
import appeng.api.networking.security.IActionSource;
import appeng.api.storage.ICellInventory;
import appeng.api.storage.IMEInventory;
import appeng.api.storage.ISaveProvider;
import appeng.api.storage.IStorageChannel;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IItemList;
import appeng.capabilities.Capabilities;
import appeng.core.features.registries.RegistryContainer;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import github.formlessdragon.appcompat.AppCompatLoadingPlugin;
import github.formlessdragon.appcompat.AppCompatModCompatMixinLoader;
import github.formlessdragon.appcompat.bridge.circuitcard.CircuitCardAbiBridge;
import github.formlessdragon.appcompat.mixin.ae2additions.Ae2AdditionsMixinPlugin;
import github.formlessdragon.appcompat.mixin.functionalstorage.FunctionalStorageMixinPlugin;
import github.formlessdragon.appcompat.mixin.gtliteae.GtLiteAeMixinPlugin;
import github.formlessdragon.appcompat.mixin.gtterminal.GtTerminalMixinPlugin;
import net.minecraft.init.Bootstrap;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.common.capabilities.Capability;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import sun.misc.Unsafe;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Isolated offline regression suite for all seven Stream 1 &amp; Stream 2 compatibility fixes
 * (item:145).
 */
class Stream12ModCompatRegressionTest {

    private static final Path STAGE5_MODS = Paths.get("..", "gtlite-minimal-test", "stage5", "full", "mods");

    @BeforeAll
    static void bootstrapMinecraft() {
        Bootstrap.register();
    }

    @AfterEach
    void resetGates() {
        ModCompatMixinGate.setModLoadedPredicateForTesting(null);
        ModCompatMixinGate.setClientSideSupplierForTesting(null);
    }

    // -------------------------------------------------------------------------
    // (1) FunctionalStorageLegacy AE2Compat / AE2CapabilityHelper guard
    // -------------------------------------------------------------------------

    @Test
    void functionalStorageGuardRejectsNullCapabilitiesAndDisablesLegacyAe2CompatUnderAe2s() throws Exception {
        assertNull(Capabilities.STORAGE_MONITORABLE_ACCESSOR,
            "AppliedCompatibility must keep STORAGE_MONITORABLE_ACCESSOR null under AE2S");
        assertTrue(FunctionalStorageCompatGuard.shouldDisableLegacyAe2Compat(),
            "AE2Compat.isLoaded() must be gated to false when STORAGE_MONITORABLE_ACCESSOR is null");
        assertTrue(FunctionalStorageCompatGuard.shouldRejectStorageAccessorCapability(null),
            "Null capability query must never match null STORAGE_MONITORABLE_ACCESSOR");

        final Capability<?> dummyCap = allocateDummyCapability();
        assertTrue(FunctionalStorageCompatGuard.shouldRejectStorageAccessorCapability(dummyCap),
            "Any capability must be rejected when STORAGE_MONITORABLE_ACCESSOR is null");
        assertFalse(FunctionalStorageCompatGuard.shouldDisableLegacyAe2Compat(dummyCap));
        assertTrue(FunctionalStorageCompatGuard.shouldRejectStorageAccessorCapability(null, dummyCap),
            "Null queried capability must be rejected even if STORAGE_MONITORABLE_ACCESSOR were non-null");
        assertFalse(FunctionalStorageCompatGuard.shouldRejectStorageAccessorCapability(dummyCap, dummyCap));
    }

    @Test
    void functionalStorageMixinConfigGatingAndBytecodeContractsMatchRealJar() throws Exception {
        final AppCompatModCompatMixinLoader loader = new AppCompatModCompatMixinLoader();
        final FunctionalStorageMixinPlugin plugin = new FunctionalStorageMixinPlugin();
        final String config = ModCompatMixinGate.FUNCTIONAL_STORAGE_MIXIN_CONFIG;

        ModCompatMixinGate.setClientSideSupplierForTesting(() -> false);
        ModCompatMixinGate.setModLoadedPredicateForTesting(mod -> false);
        assertFalse(loader.shouldMixinConfigQueue(config));
        assertFalse(plugin.shouldApplyMixin(
            "com.xinyihl.functionalstoragelegacy.common.integration.ae2.AE2Compat",
            "github.formlessdragon.appcompat.mixin.functionalstorage.MixinFunctionalStorageAe2Compat"
        ));

        ModCompatMixinGate.setModLoadedPredicateForTesting("functionalstoragelegacy"::equals);
        assertTrue(loader.shouldMixinConfigQueue(config), "Must queue on dedicated server when mod is present");
        assertTrue(plugin.shouldApplyMixin(
            "com.xinyihl.functionalstoragelegacy.common.integration.ae2.AE2Compat",
            "github.formlessdragon.appcompat.mixin.functionalstorage.MixinFunctionalStorageAe2Compat"
        ));
        assertTrue(plugin.shouldApplyMixin(
            "com.xinyihl.functionalstoragelegacy.common.integration.ae2.AE2CapabilityHelper",
            "github.formlessdragon.appcompat.mixin.functionalstorage.MixinFunctionalStorageAe2CapabilityHelper"
        ));

        final JsonObject json = readJsonResource(config);
        assertFalse(json.get("required").getAsBoolean());
        assertEquals("github.formlessdragon.appcompat.mixin.functionalstorage", json.get("package").getAsString());
        assertEquals(2, json.getAsJsonArray("mixins").size());
        assertEquals(0, json.getAsJsonArray("client").size());

        // Zero hard links to FunctionalStorageLegacy.
        for (final String internal : new String[] {
            "github/formlessdragon/appcompat/AppCompatModCompatMixinLoader",
            "github/formlessdragon/appcompat/bridge/modcompat/ModCompatMixinGate",
            "github/formlessdragon/appcompat/bridge/modcompat/FunctionalStorageCompatGuard",
            "github/formlessdragon/appcompat/mixin/functionalstorage/FunctionalStorageMixinPlugin",
            "github/formlessdragon/appcompat/mixin/functionalstorage/MixinFunctionalStorageAe2Compat",
            "github/formlessdragon/appcompat/mixin/functionalstorage/MixinFunctionalStorageAe2CapabilityHelper"
        }) {
            final String raw = new String(readClassBytes(internal), StandardCharsets.ISO_8859_1);
            assertFalse(raw.contains("com/xinyihl/functionalstoragelegacy"),
                internal + " must have zero hard class links to FunctionalStorageLegacy");
        }

        // Real jar verification.
        final Path jar = STAGE5_MODS.resolve("FunctionalStorageLegacy-1.1.3.jar");
        assertTrue(Files.isRegularFile(jar), "Missing stage5 FunctionalStorageLegacy jar: " + jar);
        final ClassNode ae2Compat = readJarClass(jar,
            "com/xinyihl/functionalstoragelegacy/common/integration/ae2/AE2Compat.class");
        final MethodNode isLoaded = findMethod(ae2Compat, "isLoaded", "()Z");
        assertNotNull(isLoaded);
        assertTrue((isLoaded.access & Opcodes.ACC_STATIC) != 0);

        final ClassNode capHelper = readJarClass(jar,
            "com/xinyihl/functionalstoragelegacy/common/integration/ae2/AE2CapabilityHelper.class");
        final MethodNode isStorageAccessor = findMethod(capHelper, "isStorageAccessor",
            "(Lnet/minecraftforge/common/capabilities/Capability;)Z");
        assertNotNull(isStorageAccessor);
        assertTrue((isStorageAccessor.access & Opcodes.ACC_STATIC) != 0);

        verifyInjectAnnotation(
            readClassResource("github/formlessdragon/appcompat/mixin/functionalstorage/MixinFunctionalStorageAe2Compat"),
            "com.xinyihl.functionalstoragelegacy.common.integration.ae2.AE2Compat",
            "appcompat$disableLegacyAe2CompatUnderAe2s",
            "isLoaded()Z",
            "HEAD",
            true
        );
        verifyInjectAnnotation(
            readClassResource("github/formlessdragon/appcompat/mixin/functionalstorage/MixinFunctionalStorageAe2CapabilityHelper"),
            "com.xinyihl.functionalstoragelegacy.common.integration.ae2.AE2CapabilityHelper",
            "appcompat$rejectNullStorageAccessorCapability",
            "isStorageAccessor(Lnet/minecraftforge/common/capabilities/Capability;)Z",
            "HEAD",
            true
        );
    }

    // -------------------------------------------------------------------------
    // (2) ae2gtaddon ExtendedProviderSelectionBridge$1 consume/restore upload source
    // -------------------------------------------------------------------------

    public interface FakeExtendedProviderHost {
        ItemStack getEncodedPattern();

        void setEncodedPattern(ItemStack stack);
    }

    private static final class PackagePrivateExtendedHostImpl implements FakeExtendedProviderHost {
        private ItemStack slot;

        private PackagePrivateExtendedHostImpl(final ItemStack initial) {
            this.slot = initial;
        }

        @Override
        public ItemStack getEncodedPattern() {
            return this.slot.copy();
        }

        @Override
        public void setEncodedPattern(final ItemStack stack) {
            this.slot = stack == null ? ItemStack.EMPTY : stack;
        }
    }

    @SuppressWarnings("unused")
    private static final class FakeExtendedBridgeAdapter {
        final FakeExtendedProviderHost val$host;
        private ItemStack saved;

        private FakeExtendedBridgeAdapter(final FakeExtendedProviderHost host) {
            this.val$host = host;
        }

        boolean consumeUploadSource(final ItemStack pattern) {
            final ItemStack consumed = CircuitCardAbiBridge.consumeExtendedProviderUploadSource(this, pattern);
            if (consumed == null || consumed.isEmpty()) {
                this.saved = null;
                return false;
            }
            this.saved = consumed;
            return true;
        }

        void restoreUploadSource() {
            final ItemStack toRestore = this.saved;
            this.saved = null;
            CircuitCardAbiBridge.restoreExtendedProviderUploadSource(this, toRestore);
        }

        void boundUploadComplete() {
            this.saved = null;
        }
    }

    @Test
    void extendedProviderUploadSourceConsumesClearsSlotAndSupportsRollbackWithoutDupe() {
        final Item patternItem = new Item();
        final ItemStack patternA = new ItemStack(patternItem, 1, 0);
        final NBTTagCompound tagA = new NBTTagCompound();
        tagA.setString("recipe", "plate_iron");
        patternA.setTagCompound(tagA);

        final ItemStack patternB = new ItemStack(patternItem, 1, 0);
        final NBTTagCompound tagB = new NBTTagCompound();
        tagB.setString("recipe", "gear_steel");
        patternB.setTagCompound(tagB);

        final PackagePrivateExtendedHostImpl innerHost = new PackagePrivateExtendedHostImpl(patternA.copy());
        final FakeExtendedBridgeAdapter adapter = new FakeExtendedBridgeAdapter(innerHost);

        // Mismatched pattern must fail without clearing the slot.
        assertFalse(adapter.consumeUploadSource(patternB));
        assertTrue(ItemStack.areItemStacksEqual(patternA, innerHost.getEncodedPattern()),
            "Mismatched consume must leave encoded pattern slot untouched");

        // Matching pattern consumes & clears slot to EMPTY (no dupe).
        assertTrue(adapter.consumeUploadSource(patternA.copy()));
        assertTrue(innerHost.getEncodedPattern().isEmpty(),
            "Successful consumeUploadSource must clear the source encoded pattern slot");

        // Second consume on now-empty slot must return false (prevents double-upload/dupe).
        assertFalse(adapter.consumeUploadSource(patternA.copy()));

        // Re-populate, consume, and roll back on bind failure.
        innerHost.setEncodedPattern(patternA.copy());
        assertTrue(adapter.consumeUploadSource(patternA.copy()));
        assertTrue(innerHost.getEncodedPattern().isEmpty());
        adapter.restoreUploadSource();
        assertTrue(ItemStack.areItemStacksEqual(patternA, innerHost.getEncodedPattern()),
            "restoreUploadSource must restore the consumed pattern on failure");

        // Idempotent second restore after clearing must not overwrite a newly placed pattern.
        innerHost.setEncodedPattern(patternB.copy());
        adapter.restoreUploadSource();
        assertTrue(ItemStack.areItemStacksEqual(patternB, innerHost.getEncodedPattern()));

        // boundUploadComplete clears rollback snapshot so subsequent restore is a no-op.
        assertTrue(adapter.consumeUploadSource(patternB.copy()));
        assertTrue(innerHost.getEncodedPattern().isEmpty());
        adapter.boundUploadComplete();
        adapter.restoreUploadSource();
        assertTrue(innerHost.getEncodedPattern().isEmpty(),
            "After boundUploadComplete, restoreUploadSource must not re-create the uploaded pattern");
    }

    @Test
    void extendedProviderSelectionBridgeHostMixinMatchesAe2GtAddonAndSupergiantContracts() throws Exception {
        final JsonObject circuitCardJson = readJsonResource("appcompat.circuit-card.mixin.json");
        final JsonArray mixins = circuitCardJson.getAsJsonArray("mixins");
        boolean registered = false;
        for (int i = 0; i < mixins.size(); i++) {
            if ("MixinCircuitCardExtendedProviderSelectionBridgeHost".equals(mixins.get(i).getAsString())) {
                registered = true;
                break;
            }
        }
        assertTrue(registered,
            "MixinCircuitCardExtendedProviderSelectionBridgeHost must be registered in appcompat.circuit-card.mixin.json");

        final ClassNode mixinNode = readClassResource(
            "github/formlessdragon/appcompat/mixin/circuitcard/MixinCircuitCardExtendedProviderSelectionBridgeHost"
        );
        final AnnotationNode mixinAnn = findAnnotation(
            mixinNode.visibleAnnotations, mixinNode.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/Mixin;"
        );
        assertNotNull(mixinAnn);
        final Map<String, Object> mixinValues = annotationValues(mixinAnn);
        assertEquals(Boolean.FALSE, mixinValues.get("remap"));
        assertEquals(List.of("ae2.container.me.patternencode.ExtendedProviderSelectionBridge$1"),
            mixinValues.get("targets"));
        assertTrue(mixinNode.interfaces.contains("ae2/container/me/patternencode/ProviderSelectionSession$Host"));
        assertNotNull(findMethod(mixinNode, "consumeUploadSource", "(Lnet/minecraft/item/ItemStack;)Z"));
        assertNotNull(findMethod(mixinNode, "restoreUploadSource", "()V"));
        assertNotNull(findMethod(mixinNode, "boundUploadComplete", "()V"));

        // Verify real ae2gtaddon jar target structure.
        final Path addonJar = STAGE5_MODS.resolve("ae2gtaddon-1.1.0-java21.jar");
        assertTrue(Files.isRegularFile(addonJar), "Missing stage5 ae2gtaddon jar: " + addonJar);
        final ClassNode bridge1 = readJarClass(addonJar,
            "ae2/container/me/patternencode/ExtendedProviderSelectionBridge$1.class");
        assertTrue(bridge1.interfaces.contains("ae2/container/me/patternencode/ProviderSelectionSession$Host"));
        final FieldNode valHost = findField(bridge1, "val$host",
            "Lae2/container/me/patternencode/ExtendedProviderSelectionBridge$Host;");
        assertNotNull(valHost, "ExtendedProviderSelectionBridge$1 must hold val$host");
        assertNull(findMethod(bridge1, "consumeUploadSource", "(Lnet/minecraft/item/ItemStack;)Z"),
            "Unpatched ae2gtaddon lacks consumeUploadSource");
        assertNull(findMethod(bridge1, "restoreUploadSource", "()V"),
            "Unpatched ae2gtaddon lacks restoreUploadSource");

        final ClassNode bridgeHostIface = readJarClass(addonJar,
            "ae2/container/me/patternencode/ExtendedProviderSelectionBridge$Host.class");
        assertNotNull(findMethod(bridgeHostIface, "getEncodedPattern", "()Lnet/minecraft/item/ItemStack;"));
        assertNotNull(findMethod(bridgeHostIface, "setEncodedPattern", "(Lnet/minecraft/item/ItemStack;)V"));
    }

    // -------------------------------------------------------------------------
    // (3) GroovyScript /gs hand IP2PTunnelRegistry.getTunnelTypeByItem
    // -------------------------------------------------------------------------

    @Test
    void p2pTunnelRegistryExposesGetTunnelTypeByItemAndMapsAe2sAttunements() throws Exception {
        final RegistryContainer container = new RegistryContainer();
        final IP2PTunnelRegistry registry = container.p2pTunnel();
        assertNotNull(registry);

        assertNull(registry.getTunnelTypeByItem(null));
        assertNull(registry.getTunnelTypeByItem(ItemStack.EMPTY));
        assertNull(registry.getTunnelTypeByItem(new ItemStack(new Item())));

        assertEquals(TunnelType.ME, IP2PTunnelRegistry.resolveTunnelType(P2PTunnelAttunement.ME_TUNNEL));
        assertEquals(TunnelType.FE_POWER, IP2PTunnelRegistry.resolveTunnelType(P2PTunnelAttunement.ENERGY_TUNNEL));
        assertEquals(TunnelType.REDSTONE, IP2PTunnelRegistry.resolveTunnelType(P2PTunnelAttunement.REDSTONE_TUNNEL));
        assertEquals(TunnelType.FLUID, IP2PTunnelRegistry.resolveTunnelType(P2PTunnelAttunement.FLUID_TUNNEL));
        assertEquals(TunnelType.ITEM, IP2PTunnelRegistry.resolveTunnelType(P2PTunnelAttunement.ITEM_TUNNEL));
        assertEquals(TunnelType.LIGHT, IP2PTunnelRegistry.resolveTunnelType(P2PTunnelAttunement.LIGHT_TUNNEL));
        assertEquals(TunnelType.GTEU_POWER,
            IP2PTunnelRegistry.resolveTunnelType(new ResourceLocation("ae2gtaddon", "eu_p2p_tunnel")));
        assertNull(IP2PTunnelRegistry.resolveTunnelType(new ResourceLocation("minecraft", "stone")));
        assertNull(IP2PTunnelRegistry.resolveTunnelType(null));

        // Verify GroovyScript's InfoParserTunnel calls the exact method signature.
        final Path gsJar = STAGE5_MODS.resolve("groovyscript-1.4.3.jar");
        assertTrue(Files.isRegularFile(gsJar), "Missing stage5 groovyscript jar: " + gsJar);
        final ClassNode infoParser = readJarClass(gsJar,
            "com/cleanroommc/groovyscript/compat/mods/appliedenergistics2/InfoParserTunnel.class");
        final MethodNode parse = findMethod(infoParser, "parse",
            "(Lcom/cleanroommc/groovyscript/api/infocommand/InfoParserPackage;)V");
        assertNotNull(parse);
        assertEquals(1, countCalls(parse, "appeng/api/features/IP2PTunnelRegistry", "getTunnelTypeByItem",
            "(Lnet/minecraft/item/ItemStack;)Lappeng/api/config/TunnelType;"));
    }

    // -------------------------------------------------------------------------
    // (4) ISaveProvider & IMEInventory signature drift (QuantumAccessHatch)
    // -------------------------------------------------------------------------

    @Test
    void saveProviderAndMeInventoryDefaultsPreventQuantumAccessHatchAbstractMethodError() throws Exception {
        // Classic 1-arg implementor (like PartMachineQuantumAccessHatch).
        final AtomicInteger classicCalls = new AtomicInteger();
        final AtomicReference<ICellInventory<?>> lastCell = new AtomicReference<>();
        final ISaveProvider classicProvider = new ISaveProvider() {
            @Override
            public void saveChanges(final ICellInventory<?> cellInventory) {
                classicCalls.incrementAndGet();
                lastCell.set(cellInventory);
            }
        };
        classicProvider.saveChanges();
        assertEquals(1, classicCalls.get(), "Zero-arg saveChanges() must forward to classic saveChanges(null)");
        assertNull(lastCell.get());
        classicProvider.saveChanges(null);
        assertEquals(2, classicCalls.get());

        // Modern 0-arg implementor.
        final AtomicInteger modernCalls = new AtomicInteger();
        final ISaveProvider modernProvider = new ISaveProvider() {
            @Override
            public void saveChanges() {
                modernCalls.incrementAndGet();
            }
        };
        modernProvider.saveChanges();
        assertEquals(1, modernCalls.get());
        modernProvider.saveChanges(null); // Must not throw AbstractMethodError or recurse.

        // Neither overridden: safe no-op without recursion.
        final ISaveProvider noopProvider = new ISaveProvider() { };
        noopProvider.saveChanges();
        noopProvider.saveChanges(null);

        // Classic IMEInventory overriding only getAvailableItems(out) & getChannel() (like QuantumStorage*Handler).
        final DummyAEStack stored = new DummyAEStack("quantum_item", 512L);
        final DummyChannel channel = new DummyChannel();
        final IMEInventory<DummyAEStack> classicInv = new IMEInventory<DummyAEStack>() {
            @Override
            public DummyAEStack injectItems(final DummyAEStack input, final Actionable mode, final IActionSource src) {
                return null;
            }

            @Override
            public DummyAEStack extractItems(final DummyAEStack req, final Actionable mode, final IActionSource src) {
                return null;
            }

            @Override
            public IItemList<DummyAEStack> getAvailableItems(final IItemList<DummyAEStack> out) {
                out.addStorage(stored);
                return out;
            }

            @Override
            public IStorageChannel<DummyAEStack> getChannel() {
                return channel;
            }
        };
        final IItemList<DummyAEStack> storageList = classicInv.getStorageList();
        assertNotNull(storageList);
        assertEquals(1, storageList.size());
        assertSame(stored, storageList.iterator().next());

        // Modern IMEInventory overriding only getStorageList().
        final DummyItemList backing = new DummyItemList();
        backing.addStorage(stored);
        final IMEInventory<DummyAEStack> modernInv = new IMEInventory<DummyAEStack>() {
            @Override
            public DummyAEStack injectItems(final DummyAEStack input, final Actionable mode, final IActionSource src) {
                return null;
            }

            @Override
            public DummyAEStack extractItems(final DummyAEStack req, final Actionable mode, final IActionSource src) {
                return null;
            }

            @Override
            public IItemList<DummyAEStack> getStorageList() {
                return backing;
            }
        };
        final DummyItemList copyOut = new DummyItemList();
        modernInv.getAvailableItems(copyOut);
        assertEquals(1, copyOut.size());
        assertSame(stored, copyOut.iterator().next());

        // Real GTLiteCore QuantumAccessHatch bytecode contract.
        final Path gtliteJar = STAGE5_MODS.resolve("gtlitecore-1.0.0.jar");
        assertTrue(Files.isRegularFile(gtliteJar), "Missing stage5 gtlitecore jar: " + gtliteJar);
        final ClassNode hatch = readJarClass(gtliteJar,
            "gregtechlite/gtlitecore/common/metatileentity/part/PartMachineQuantumAccessHatch.class");
        assertNotNull(findMethod(hatch, "saveChanges", "(Lappeng/api/storage/ICellInventory;)V"));
        assertNull(findMethod(hatch, "saveChanges", "()V"));

        final ClassNode itemHandler = readJarClass(gtliteJar,
            "gregtechlite/gtlitecore/common/metatileentity/part/PartMachineQuantumAccessHatch$QuantumStorageItemHandler.class");
        assertNotNull(findMethod(itemHandler, "getAvailableItems",
            "(Lappeng/api/storage/data/IItemList;)Lappeng/api/storage/data/IItemList;"));
        assertNull(findMethod(itemHandler, "getStorageList", "()Lappeng/api/storage/data/IItemList;"));

        final ClassNode fluidHandler = readJarClass(gtliteJar,
            "gregtechlite/gtlitecore/common/metatileentity/part/PartMachineQuantumAccessHatch$QuantumStorageFluidHandler.class");
        assertNotNull(findMethod(fluidHandler, "getAvailableItems",
            "(Lappeng/api/storage/data/IItemList;)Lappeng/api/storage/data/IItemList;"));
        assertNull(findMethod(fluidHandler, "getStorageList", "()Lappeng/api/storage/data/IItemList;"));
    }

    // -------------------------------------------------------------------------
    // (5) GregTech Terminal SearchEngine.dispose() Thread.stop() -> Thread.interrupt()
    // -------------------------------------------------------------------------

    @Test
    void gtTerminalSearchEngineMixinGatingAndBytecodeContractMatchRealGregTechJar() throws Exception {
        final AppCompatModCompatMixinLoader loader = new AppCompatModCompatMixinLoader();
        final GtTerminalMixinPlugin plugin = new GtTerminalMixinPlugin();
        final String config = ModCompatMixinGate.GT_TERMINAL_MIXIN_CONFIG;

        ModCompatMixinGate.setModLoadedPredicateForTesting(mod -> false);
        assertFalse(loader.shouldMixinConfigQueue(config));
        assertFalse(plugin.shouldApplyMixin(
            "gregtech.common.gui.widget.terminal.util.SearchEngine",
            "github.formlessdragon.appcompat.mixin.gtterminal.MixinSearchEngine"
        ));

        ModCompatMixinGate.setModLoadedPredicateForTesting("gregtech"::equals);
        assertTrue(loader.shouldMixinConfigQueue(config));
        assertTrue(plugin.shouldApplyMixin(
            "gregtech.common.gui.widget.terminal.util.SearchEngine",
            "github.formlessdragon.appcompat.mixin.gtterminal.MixinSearchEngine"
        ));

        final JsonObject json = readJsonResource(config);
        assertFalse(json.get("required").getAsBoolean());
        assertEquals("github.formlessdragon.appcompat.mixin.gtterminal", json.get("package").getAsString());
        assertEquals(1, json.getAsJsonArray("mixins").size());
        assertEquals("MixinSearchEngine", json.getAsJsonArray("mixins").get(0).getAsString());

        // Zero hard links to GregTech.
        final String mixinRaw = new String(
            readClassBytes("github/formlessdragon/appcompat/mixin/gtterminal/MixinSearchEngine"),
            StandardCharsets.ISO_8859_1
        );
        assertFalse(mixinRaw.contains("gregtech/common/"),
            "MixinSearchEngine must reference GregTech only via string target name");

        // Verify @Redirect targets Thread.stop() inside dispose()V and calls Thread.interrupt().
        final ClassNode mixinNode = readClassResource(
            "github/formlessdragon/appcompat/mixin/gtterminal/MixinSearchEngine"
        );
        final AnnotationNode mixinAnn = findAnnotation(
            mixinNode.visibleAnnotations, mixinNode.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/Mixin;"
        );
        assertEquals(List.of("gregtech.common.gui.widget.terminal.util.SearchEngine"),
            annotationValues(mixinAnn).get("targets"));

        final MethodNode redirectMethod = findMethod(mixinNode, "appcompat$redirectThreadStopToInterrupt",
            "(Ljava/lang/Thread;)V");
        assertNotNull(redirectMethod);
        final AnnotationNode redirectAnn = findAnnotation(
            redirectMethod.visibleAnnotations, redirectMethod.invisibleAnnotations,
            "Lorg/spongepowered/asm/mixin/injection/Redirect;"
        );
        assertNotNull(redirectAnn);
        final Map<String, Object> redirectVals = annotationValues(redirectAnn);
        assertEquals(List.of("dispose()V"), toStringList(redirectVals.get("method")));
        assertEquals(1, ((Integer) redirectVals.get("require")).intValue());
        assertEquals(Boolean.FALSE, redirectVals.get("remap"));
        final Map<String, Object> atVals = annotationValues((AnnotationNode) redirectVals.get("at"));
        assertEquals("INVOKE", atVals.get("value"));
        assertEquals("Ljava/lang/Thread;stop()V", atVals.get("target"));
        assertEquals(1, countCalls(redirectMethod, "java/lang/Thread", "interrupt", "()V"));
        assertEquals(0, countCalls(redirectMethod, "java/lang/Thread", "stop", "()V"));

        // Verify real GregTech jar target method & Thread.stop() callsite.
        final Path gtJar = STAGE5_MODS.resolve("gregtech-1.12.2-master-#2901.jar");
        assertTrue(Files.isRegularFile(gtJar), "Missing stage5 gregtech jar: " + gtJar);
        final ClassNode searchEngine = readJarClass(gtJar,
            "gregtech/common/gui/widget/terminal/util/SearchEngine.class");
        final MethodNode dispose = findMethod(searchEngine, "dispose", "()V");
        assertNotNull(dispose);
        assertEquals(1, countCalls(dispose, "java/lang/Thread", "stop", "()V"));
    }

    // -------------------------------------------------------------------------
    // (6) ae2additions WindowsShellNotifier SDL3 HWND fallback (client-only)
    // -------------------------------------------------------------------------

    @Test
    void ae2AdditionsWindowsShellNotifierMixinIsClientOnlyModGatedAndMatchesRealJar() throws Exception {
        final AppCompatModCompatMixinLoader loader = new AppCompatModCompatMixinLoader();
        final Ae2AdditionsMixinPlugin plugin = new Ae2AdditionsMixinPlugin();
        final String config = ModCompatMixinGate.AE2_ADDITIONS_MIXIN_CONFIG;
        final String target = "com.formlesslab.ae2additions.client.notification.WindowsShellNotifier";
        final String mixin = "github.formlessdragon.appcompat.mixin.ae2additions.MixinWindowsShellNotifier";

        // Dedicated server with ae2additions present: NEVER queue or apply.
        ModCompatMixinGate.setClientSideSupplierForTesting(() -> false);
        ModCompatMixinGate.setModLoadedPredicateForTesting("ae2additions"::equals);
        assertFalse(loader.shouldMixinConfigQueue(config));
        assertFalse(plugin.shouldApplyMixin(target, mixin));

        // Client without ae2additions: NEVER queue or apply.
        ModCompatMixinGate.setClientSideSupplierForTesting(() -> true);
        ModCompatMixinGate.setModLoadedPredicateForTesting(mod -> false);
        assertFalse(loader.shouldMixinConfigQueue(config));
        assertFalse(plugin.shouldApplyMixin(target, mixin));

        // Client with ae2additions: queue and apply.
        ModCompatMixinGate.setClientSideSupplierForTesting(() -> true);
        ModCompatMixinGate.setModLoadedPredicateForTesting("ae2additions"::equals);
        assertTrue(loader.shouldMixinConfigQueue(config));
        assertTrue(plugin.shouldApplyMixin(target, mixin));

        final JsonObject json = readJsonResource(config);
        assertFalse(json.get("required").getAsBoolean());
        assertEquals(0, json.getAsJsonArray("mixins").size());
        assertEquals(0, json.getAsJsonArray("server").size());
        assertEquals(1, json.getAsJsonArray("client").size());
        assertEquals("MixinWindowsShellNotifier", json.getAsJsonArray("client").get(0).getAsString());

        // Zero hard links to ae2additions, LWJGL, SDL, or JNA.
        for (final String internal : new String[] {
            "github/formlessdragon/appcompat/mixin/ae2additions/Ae2AdditionsMixinPlugin",
            "github/formlessdragon/appcompat/mixin/ae2additions/MixinWindowsShellNotifier"
        }) {
            final String raw = new String(readClassBytes(internal), StandardCharsets.ISO_8859_1);
            assertFalse(raw.contains("com/formlesslab/ae2additions"), internal + " must not link ae2additions");
            assertFalse(raw.contains("org/lwjgl"), internal + " must not link lwjgl/sdl");
            assertFalse(raw.contains("com/sun/jna"), internal + " must not link jna");
        }

        final ClassNode mixinNode = readClassResource(
            "github/formlessdragon/appcompat/mixin/ae2additions/MixinWindowsShellNotifier"
        );
        verifyInjectAnnotation(mixinNode, target, "appcompat$resolveSdlWin32Hwnd",
            "resolveNativeWindowHandle()J", "RETURN", true);
        final MethodNode handler = findMethod(mixinNode, "appcompat$resolveSdlWin32Hwnd",
            "(Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;)V");
        assertNotNull(handler);
        assertTrue((handler.access & Opcodes.ACC_STATIC) != 0);
        assertEquals(1, countCalls(handler,
            "github/formlessdragon/appcompat/bridge/ingameime/IngameImeHwndBridge",
            "resolveSdlWin32Hwnd", "()J"));

        // Verify real ae2additions jar target method.
        final Path ae2AddJar = STAGE5_MODS.resolve("ae2additions-1.0.2-forge.1.0.1+9f8dfcb.jar");
        assertTrue(Files.isRegularFile(ae2AddJar), "Missing stage5 ae2additions jar: " + ae2AddJar);
        final ClassNode notifier = readJarClass(ae2AddJar,
            "com/formlesslab/ae2additions/client/notification/WindowsShellNotifier.class");
        final MethodNode resolve = findMethod(notifier, "resolveNativeWindowHandle", "()J");
        assertNotNull(resolve);
        assertEquals(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, resolve.access);
    }

    // -------------------------------------------------------------------------
    // (7) GTLiteCore AEItemSource (MultiblockAutoBuilder) AE2S wireless bridge
    // -------------------------------------------------------------------------

    @Test
    void gtLiteAeItemSourceBridgeExtractsInsertsAcrossTerminalsAndContainsLinkageErrors() {
        final Item itemA = new Item();
        final Item itemB = new Item();
        final ItemStack candidateA = new ItemStack(itemA, 4, 0);
        final ItemStack candidateB = new ItemStack(itemB, 8, 0);

        // Null/empty public entry points never throw.
        assertNull(GtLiteAeItemSourceBridge.extract(null, List.of(candidateA)));
        assertNull(GtLiteAeItemSourceBridge.extract(null, List.of()));
        assertTrue(GtLiteAeItemSourceBridge.insert(null, ItemStack.EMPTY));
        assertTrue(GtLiteAeItemSourceBridge.insert(null, null));
        assertFalse(GtLiteAeItemSourceBridge.insert(null, new ItemStack(itemA, 3, 0)));

        // Terminal 1 throws NoClassDefFoundError; terminal 2 lacks A but supplies B.
        final GtLiteAeItemSourceBridge.TerminalStorage brokenTerm = new GtLiteAeItemSourceBridge.TerminalStorage() {
            @Override
            public long extractOne(final ItemStack candidate) {
                throw new NoClassDefFoundError("appeng/helpers/WirelessTerminalGuiObject");
            }

            @Override
            public long insertUpTo(final ItemStack stack, final long maxAmount) {
                throw new NoClassDefFoundError("appeng/helpers/WirelessTerminalGuiObject");
            }
        };
        final AtomicInteger extractedFromTerm2 = new AtomicInteger();
        final GtLiteAeItemSourceBridge.TerminalStorage workingTerm = new GtLiteAeItemSourceBridge.TerminalStorage() {
            @Override
            public long extractOne(final ItemStack candidate) {
                if (candidate.getItem() == itemB) {
                    extractedFromTerm2.incrementAndGet();
                    return 1L;
                }
                return 0L;
            }

            @Override
            public long insertUpTo(final ItemStack stack, final long maxAmount) {
                return Math.min(maxAmount, 3L);
            }
        };
        final GtLiteAeItemSourceBridge.TerminalStorage overflowTerm = new GtLiteAeItemSourceBridge.TerminalStorage() {
            @Override
            public long extractOne(final ItemStack candidate) {
                return 0L;
            }

            @Override
            public long insertUpTo(final ItemStack stack, final long maxAmount) {
                return Math.min(maxAmount, 5L);
            }
        };

        // Extraction falls back past broken terminal and missing candidateA to candidateB, returning count=1 copy.
        final List<ItemStack> candidates = new ArrayList<>();
        candidates.add(null);
        candidates.add(ItemStack.EMPTY);
        candidates.add(candidateA);
        candidates.add(candidateB);
        final ItemStack extracted = GtLiteAeItemSourceBridge.extractFromTerminals(
            List.of(brokenTerm, workingTerm), candidates
        );
        assertNotNull(extracted);
        assertSame(itemB, extracted.getItem());
        assertEquals(1, extracted.getCount(), "Extracted ItemStack must always have count=1");
        assertEquals(8, candidateB.getCount(), "Candidate stack must not be mutated");
        assertEquals(1, extractedFromTerm2.get());

        // Insertion spills across multiple terminals and shrinks stack accurately.
        final ItemStack toInsertFull = new ItemStack(itemA, 8, 0);
        assertTrue(GtLiteAeItemSourceBridge.insertIntoTerminals(
            List.of(brokenTerm, workingTerm, overflowTerm), toInsertFull
        ));
        assertTrue(toInsertFull.isEmpty());

        // Partial insertion leaves exact remainder and returns false.
        final ItemStack toInsertPartial = new ItemStack(itemA, 10, 0);
        assertFalse(GtLiteAeItemSourceBridge.insertIntoTerminals(
            List.of(brokenTerm, workingTerm, overflowTerm), toInsertPartial
        ));
        assertEquals(2, toInsertPartial.getCount(), "10 - (3 + 5) = 2 must remain for player inventory");
    }

    @Test
    void gtLiteAeMixinGatingZeroLinksAndBytecodeContractMatchRealJar() throws Exception {
        final AppCompatModCompatMixinLoader loader = new AppCompatModCompatMixinLoader();
        final GtLiteAeMixinPlugin plugin = new GtLiteAeMixinPlugin();
        final String config = ModCompatMixinGate.GTLITE_AE_MIXIN_CONFIG;
        final String target = "gregtechlite.gtlitecore.integration.appeng.handler.AEItemSource";
        final String mixin = "github.formlessdragon.appcompat.mixin.gtliteae.MixinGtLiteAeItemSource";

        // Requires BOTH gtlitecore AND ae2.
        ModCompatMixinGate.setModLoadedPredicateForTesting("gtlitecore"::equals);
        assertFalse(loader.shouldMixinConfigQueue(config));
        assertFalse(plugin.shouldApplyMixin(target, mixin));

        ModCompatMixinGate.setModLoadedPredicateForTesting("ae2"::equals);
        assertFalse(loader.shouldMixinConfigQueue(config));
        assertFalse(plugin.shouldApplyMixin(target, mixin));

        final Set<String> both = Set.of("gtlitecore", "ae2");
        ModCompatMixinGate.setModLoadedPredicateForTesting(both::contains);
        assertTrue(loader.shouldMixinConfigQueue(config));
        assertTrue(plugin.shouldApplyMixin(target, mixin));

        // Zero hard links to GTLiteCore.
        for (final String internal : new String[] {
            "github/formlessdragon/appcompat/bridge/modcompat/GtLiteAeItemSourceBridge",
            "github/formlessdragon/appcompat/mixin/gtliteae/GtLiteAeMixinPlugin",
            "github/formlessdragon/appcompat/mixin/gtliteae/MixinGtLiteAeItemSource"
        }) {
            final String raw = new String(readClassBytes(internal), StandardCharsets.ISO_8859_1);
            assertFalse(raw.contains("gregtechlite/"), internal + " must have zero hard class links to GTLiteCore");
        }

        // Verify mixin annotations.
        final ClassNode mixinNode = readClassResource(
            "github/formlessdragon/appcompat/mixin/gtliteae/MixinGtLiteAeItemSource"
        );
        verifyInjectAnnotation(mixinNode, target, "appcompat$extractFromAe2s",
            "extract(Lnet/minecraft/entity/player/EntityPlayer;Ljava/util/List;)Lnet/minecraft/item/ItemStack;",
            "HEAD", true);
        verifyInjectAnnotation(mixinNode, target, "appcompat$insertIntoAe2s",
            "insert(Lnet/minecraft/entity/player/EntityPlayer;Lnet/minecraft/item/ItemStack;)Z",
            "HEAD", true);

        // Verify real GTLiteCore jar target methods.
        final Path gtliteJar = STAGE5_MODS.resolve("gtlitecore-1.0.0.jar");
        assertTrue(Files.isRegularFile(gtliteJar), "Missing stage5 gtlitecore jar: " + gtliteJar);
        final ClassNode aeItemSource = readJarClass(gtliteJar,
            "gregtechlite/gtlitecore/integration/appeng/handler/AEItemSource.class");
        final MethodNode extract = findMethod(aeItemSource, "extract",
            "(Lnet/minecraft/entity/player/EntityPlayer;Ljava/util/List;)Lnet/minecraft/item/ItemStack;");
        assertNotNull(extract);
        assertTrue((extract.access & Opcodes.ACC_STATIC) != 0);
        final MethodNode insert = findMethod(aeItemSource, "insert",
            "(Lnet/minecraft/entity/player/EntityPlayer;Lnet/minecraft/item/ItemStack;)Z");
        assertNotNull(insert);
        assertTrue((insert.access & Opcodes.ACC_STATIC) != 0);
    }

    @Test
    void earlyMixinConfigDoesNotContainNewLateConfigsAndLoaderReturnsExactlyFourConfigs() throws Exception {
        assertEquals(List.of("appcompat.mixin.json"), new AppCompatLoadingPlugin().getMixinConfigs());
        final JsonObject early = readJsonResource("appcompat.mixin.json");
        final String earlyText = early.toString();
        assertFalse(earlyText.contains("functionalstorage"));
        assertFalse(earlyText.contains("gtterminal"));
        assertFalse(earlyText.contains("ae2additions"));
        assertFalse(earlyText.contains("gtliteae"));

        final AppCompatModCompatMixinLoader loader = new AppCompatModCompatMixinLoader();
        assertEquals(List.of(
            "appcompat.functionalstorage.mixin.json",
            "appcompat.gtterminal.mixin.json",
            "appcompat.ae2additions.mixin.json",
            "appcompat.gtliteae.mixin.json"
        ), loader.getMixinConfigs());
        assertFalse(loader.shouldMixinConfigQueue("appcompat.unknown.mixin.json"));

        // Outside Forge runtime, default probes degrade safely to false without throwing.
        assertFalse(loader.shouldMixinConfigQueue("appcompat.functionalstorage.mixin.json"));
        assertFalse(loader.shouldMixinConfigQueue("appcompat.gtterminal.mixin.json"));
        assertFalse(loader.shouldMixinConfigQueue("appcompat.ae2additions.mixin.json"));
        assertFalse(loader.shouldMixinConfigQueue("appcompat.gtliteae.mixin.json"));
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static Capability<?> allocateDummyCapability() throws Exception {
        final Field f = Unsafe.class.getDeclaredField("theUnsafe");
        f.setAccessible(true);
        final Unsafe unsafe = (Unsafe) f.get(null);
        return (Capability<?>) unsafe.allocateInstance(Capability.class);
    }

    private static void verifyInjectAnnotation(final ClassNode mixinNode,
                                               final String expectedTarget,
                                               final String handlerName,
                                               final String expectedMethod,
                                               final String expectedAt,
                                               final boolean expectedCancellable) {
        final AnnotationNode mixinAnn = findAnnotation(
            mixinNode.visibleAnnotations, mixinNode.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/Mixin;"
        );
        assertNotNull(mixinAnn);
        final Map<String, Object> mixinVals = annotationValues(mixinAnn);
        assertEquals(Boolean.FALSE, mixinVals.get("remap"));
        assertEquals(List.of(expectedTarget), mixinVals.get("targets"));

        MethodNode found = null;
        for (final MethodNode method : mixinNode.methods) {
            if (handlerName.equals(method.name)) {
                found = method;
                break;
            }
        }
        assertNotNull(found, "Missing handler method " + handlerName + " in " + mixinNode.name);
        final AnnotationNode inject = findAnnotation(
            found.visibleAnnotations, found.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/injection/Inject;"
        );
        assertNotNull(inject, "Missing @Inject on " + handlerName);
        final Map<String, Object> vals = annotationValues(inject);
        assertEquals(List.of(expectedMethod), toStringList(vals.get("method")));
        assertEquals(1, ((Integer) vals.get("require")).intValue());
        assertEquals(Boolean.valueOf(expectedCancellable), vals.get("cancellable"));
        assertEquals(Boolean.FALSE, vals.get("remap"));
        final List<AnnotationNode> atList = annotationList(vals.get("at"));
        assertEquals(1, atList.size());
        assertEquals(expectedAt, annotationValues(atList.get(0)).get("value"));
    }

    private static List<String> toStringList(final Object value) {
        if (value instanceof String s) {
            return List.of(s);
        }
        final List<String> out = new ArrayList<>();
        if (value instanceof List<?> list) {
            for (int i = 0; i < list.size(); i++) {
                out.add(String.valueOf(list.get(i)));
            }
        }
        return out;
    }

    private static List<AnnotationNode> annotationList(final Object value) {
        final List<AnnotationNode> out = new ArrayList<>();
        if (value instanceof AnnotationNode node) {
            out.add(node);
        } else if (value instanceof List<?> list) {
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i) instanceof AnnotationNode node) {
                    out.add(node);
                }
            }
        }
        return out;
    }

    private static int countCalls(final MethodNode method, final String owner, final String name, final String desc) {
        int count = 0;
        for (final AbstractInsnNode insn : method.instructions.toArray()) {
            if (insn instanceof MethodInsnNode call
                && owner.equals(call.owner)
                && name.equals(call.name)
                && desc.equals(call.desc)) {
                count++;
            }
        }
        return count;
    }

    private static ClassNode readClassResource(final String internalName) throws IOException {
        final ClassNode node = new ClassNode(Opcodes.ASM9);
        new ClassReader(readClassBytes(internalName)).accept(node, 0);
        return node;
    }

    private static byte[] readClassBytes(final String internalName) throws IOException {
        try (InputStream in = Stream12ModCompatRegressionTest.class.getClassLoader()
            .getResourceAsStream(internalName + ".class")) {
            assertNotNull(in, "Missing class resource " + internalName);
            return in.readAllBytes();
        }
    }

    private static ClassNode readJarClass(final Path jarPath, final String entryName) throws IOException {
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            final JarEntry entry = jar.getJarEntry(entryName);
            assertNotNull(entry, "Missing " + entryName + " in " + jarPath);
            try (InputStream in = jar.getInputStream(entry)) {
                final ClassNode node = new ClassNode(Opcodes.ASM9);
                new ClassReader(in.readAllBytes()).accept(node, 0);
                return node;
            }
        }
    }

    private static JsonObject readJsonResource(final String name) throws IOException {
        try (InputStream in = Stream12ModCompatRegressionTest.class.getClassLoader().getResourceAsStream(name)) {
            assertNotNull(in, "Missing resource " + name);
            return new JsonParser().parse(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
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

    private static AnnotationNode findAnnotation(final List<AnnotationNode> visible,
                                                 final List<AnnotationNode> invisible,
                                                 final String desc) {
        final AnnotationNode visibleMatch = findIn(visible, desc);
        return visibleMatch != null ? visibleMatch : findIn(invisible, desc);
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

    // Minimal dummy IAEStack / IItemList / IStorageChannel for pure IMEInventory default tests.
    private static final class DummyAEStack implements IAEStack<DummyAEStack> {
        private final String id;
        private long size;

        private DummyAEStack(final String id, final long size) {
            this.id = id;
            this.size = size;
        }

        @Override
        public void add(final DummyAEStack option) {
            if (option != null) {
                this.size += option.size;
            }
        }

        @Override
        public long getStackSize() {
            return this.size;
        }

        @Override
        public DummyAEStack setStackSize(final long stackSize) {
            this.size = stackSize;
            return this;
        }

        @Override
        public long getCountRequestable() {
            return 0;
        }

        @Override
        public DummyAEStack setCountRequestable(final long countRequestable) {
            return this;
        }

        @Override
        public boolean isCraftable() {
            return false;
        }

        @Override
        public DummyAEStack setCraftable(final boolean isCraftable) {
            return this;
        }

        @Override
        public DummyAEStack reset() {
            this.size = 0;
            return this;
        }

        @Override
        public boolean isMeaningful() {
            return this.size > 0;
        }

        @Override
        public void incStackSize(final long i) {
            this.size += i;
        }

        @Override
        public void decStackSize(final long i) {
            this.size -= i;
        }

        @Override
        public void incCountRequestable(final long i) {
        }

        @Override
        public void decCountRequestable(final long i) {
        }

        @Override
        public void writeToNBT(final NBTTagCompound i) {
        }

        @Override
        public boolean fuzzyComparison(final DummyAEStack st, final FuzzyMode mode) {
            return this.id.equals(st.id);
        }

        @Override
        public void writeToPacket(final io.netty.buffer.ByteBuf i) {
        }

        @Override
        public DummyAEStack copy() {
            return new DummyAEStack(this.id, this.size);
        }

        @Override
        public DummyAEStack empty() {
            return new DummyAEStack(this.id, 0);
        }

        @Override
        public boolean isItem() {
            return false;
        }

        @Override
        public boolean isFluid() {
            return false;
        }

        @Override
        public IStorageChannel<DummyAEStack> getChannel() {
            return null;
        }

        @Override
        public ItemStack asItemStackRepresentation() {
            return ItemStack.EMPTY;
        }
    }

    private static final class DummyItemList implements IItemList<DummyAEStack> {
        private final List<DummyAEStack> items = new ArrayList<>();

        @Override
        public void add(final DummyAEStack option) {
            if (option != null) {
                this.items.add(option);
            }
        }

        @Override
        public DummyAEStack findPrecise(final DummyAEStack i) {
            for (int idx = 0; idx < this.items.size(); idx++) {
                if (this.items.get(idx).id.equals(i.id)) {
                    return this.items.get(idx);
                }
            }
            return null;
        }

        @Override
        public Collection<DummyAEStack> findFuzzy(final DummyAEStack input, final FuzzyMode fuzzy) {
            return List.copyOf(this.items);
        }

        @Override
        public boolean isEmpty() {
            return this.items.isEmpty();
        }

        @Override
        public void addStorage(final DummyAEStack option) {
            add(option);
        }

        @Override
        public void addCrafting(final DummyAEStack option) {
            add(option);
        }

        @Override
        public void addRequestable(final DummyAEStack option) {
            add(option);
        }

        @Override
        public DummyAEStack getFirstItem() {
            return this.items.isEmpty() ? null : this.items.get(0);
        }

        @Override
        public int size() {
            return this.items.size();
        }

        @Override
        public Iterator<DummyAEStack> iterator() {
            return this.items.iterator();
        }

        @Override
        public void resetStatus() {
            this.items.clear();
        }
    }

    private static final class DummyChannel implements IStorageChannel<DummyAEStack> {
        @Override
        public int transferFactor() {
            return 1;
        }

        @Override
        public int getUnitsPerByte() {
            return 8;
        }

        @Override
        public IItemList<DummyAEStack> createList() {
            return new DummyItemList();
        }

        @Override
        public DummyAEStack createStack(final Object input) {
            return null;
        }

        @Override
        public DummyAEStack readFromPacket(final io.netty.buffer.ByteBuf input) {
            return null;
        }

        @Override
        public DummyAEStack createFromNBT(final NBTTagCompound nbt) {
            return null;
        }
    }
}
