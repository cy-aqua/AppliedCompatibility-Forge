package github.formlessdragon.appcompat.bridge.serverguard;

import appeng.items.materials.MaterialType;
import appeng.util.Platform;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import github.formlessdragon.appcompat.AppCompatLoadingPlugin;
import github.formlessdragon.appcompat.AppCompatServerGuardMixinLoader;
import github.formlessdragon.appcompat.MixinConfigPlugin;
import github.formlessdragon.appcompat.asm.ServerSideSafetyTransformer;
import github.formlessdragon.appcompat.mixin.serverguard.ServerGuardMixinPlugin;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.advancements.FrameType;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Bootstrap;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.world.World;
import net.minecraft.world.storage.WorldInfo;
import net.minecraftforge.fml.common.thread.SidedThreadGroups;
import net.minecraftforge.fml.relauncher.Side;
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
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Isolated offline regression and real-jar bytecode guard suite for all Track 2 dedicated-server
 * safety fixes (item:152).
 */
class ServerSideSafetyRegressionTest {

    private static final Path STAGE5_MODS = Paths.get("..", "gtlite-minimal-test", "stage5", "full", "mods");
    private static final String RUNTIME = ServerSideSafetyPatcher.RUNTIME_INTERNAL;

    @BeforeAll
    static void bootstrapMinecraft() {
        Bootstrap.register();
    }

    @AfterEach
    void resetGateOverrides() {
        ServerSideSafetyGate.resetTestingOverrides();
    }

    // -------------------------------------------------------------------------
    // (1) First-party AppliedCompatibility: MaterialType & Platform
    // -------------------------------------------------------------------------

    @Test
    void materialTypeAvoidsEagerModelResourceLocationAndLazilyCachesOnClient() throws Exception {
        final ClassNode cn = readProductionClass("appeng/items/materials/MaterialType");

        // <init> and <clinit> must never reference ModelResourceLocation.
        for (int i = 0; i < cn.methods.size(); i++) {
            final MethodNode mn = cn.methods.get(i);
            if ("<init>".equals(mn.name) || "<clinit>".equals(mn.name)) {
                assertFalse(
                    methodReferencesOwner(mn, "net/minecraft/client/renderer/block/model/ModelResourceLocation"),
                    "MaterialType." + mn.name + " must never construct or reference ModelResourceLocation"
                );
            }
        }

        // Field `model` and method `getModel()` must both be annotated @SideOnly(Side.CLIENT).
        final FieldNode modelField = findField(cn, "model");
        assertNotNull(modelField, "MaterialType must declare lazy model field");
        assertTrue(hasSideOnlyClientAnnotation(modelField.visibleAnnotations, modelField.invisibleAnnotations),
            "MaterialType.model field must be @SideOnly(Side.CLIENT)");

        final MethodNode getModel = findMethod(cn, "getModel",
            "()Lnet/minecraft/client/renderer/block/model/ModelResourceLocation;");
        assertNotNull(getModel, "MaterialType.getModel() must remain available for client callers");
        assertTrue(hasSideOnlyClientAnnotation(getModel.visibleAnnotations, getModel.invisibleAnnotations),
            "MaterialType.getModel() must be @SideOnly(Side.CLIENT)");

        // Enum initialization and lazy client getter behavior.
        assertTrue(MaterialType.values().length > 50);
        final ModelResourceLocation first = MaterialType.SILICON.getModel();
        final ModelResourceLocation second = MaterialType.SILICON.getModel();
        assertNotNull(first);
        assertSame(first, second, "getModel() should cache the lazily constructed ModelResourceLocation");
        assertEquals("appliedenergistics2", first.getNamespace());
        assertEquals("material_silicon", first.getPath());
        assertEquals("inventory", first.getVariant());
    }

    @Test
    void legacyPlatformReportsAccurateEffectiveSideOnServerAndClientThreads() throws Exception {
        final Boolean serverIsServer = runOnThreadGroup(SidedThreadGroups.SERVER, Platform::isServer);
        final Boolean serverIsClient = runOnThreadGroup(SidedThreadGroups.SERVER, Platform::isClient);
        assertTrue(serverIsServer, "Platform.isServer() must be true on SERVER thread group");
        assertFalse(serverIsClient, "Platform.isClient() must be false on SERVER thread group");

        final Boolean clientIsClient = runOnThreadGroup(SidedThreadGroups.CLIENT, Platform::isClient);
        final Boolean clientIsServer = runOnThreadGroup(SidedThreadGroups.CLIENT, Platform::isServer);
        assertTrue(clientIsClient, "Platform.isClient() must be true on CLIENT thread group");
        assertFalse(clientIsServer, "Platform.isServer() must be false on CLIENT thread group");
    }

    // -------------------------------------------------------------------------
    // (2) GregTech #2901: MultiblockBuilderBehavior, PatternStringError, MetaTileEntity
    // -------------------------------------------------------------------------

    @Test
    void gregTechMultiblockBuilderAndMetaTileEntityTransformAndRuntimeAreServerSafe() throws Exception {
        final Path gtJar = STAGE5_MODS.resolve("gregtech-1.12.2-master-#2901.jar");
        assertTrue(Files.isRegularFile(gtJar), "Missing stage5 GregTech jar: " + gtJar);

        final ServerSideSafetyTransformer transformer = new ServerSideSafetyTransformer();

        // 2a. MultiblockBuilderBehavior#onItemUseFirst
        final byte[] builderOrig = readJarEntryBytes(gtJar,
            "gregtech/common/items/behaviors/MultiblockBuilderBehavior.class");
        final ClassNode builderBefore = parseClass(builderOrig);
        final MethodNode useBefore = findMethodByName(builderBefore, "onItemUseFirst");
        assertNotNull(useBefore);
        assertEquals(1, countCalls(useBefore, "gregtech/api/pattern/PatternError", "getErrorInfo",
            "()Ljava/lang/String;"));

        final byte[] builderPatched = transformer.transform(
            ServerSideSafetyPatcher.GT_MULTIBLOCK_BUILDER,
            ServerSideSafetyPatcher.GT_MULTIBLOCK_BUILDER,
            builderOrig
        );
        final ClassNode builderAfter = parseClass(builderPatched);
        final MethodNode useAfter = findMethodByName(builderAfter, "onItemUseFirst");
        assertNotNull(useAfter);
        assertEquals(0, countCalls(useAfter, "gregtech/api/pattern/PatternError", "getErrorInfo",
            "()Ljava/lang/String;"));
        assertEquals(1, countCalls(useAfter, RUNTIME, "formatGregTechPatternError",
            "(Ljava/lang/Object;)Ljava/lang/String;"));

        // 2b. PatternStringError#getErrorInfo
        final byte[] strErrOrig = readJarEntryBytes(gtJar, "gregtech/api/pattern/PatternStringError.class");
        final byte[] strErrPatched = transformer.transform(
            ServerSideSafetyPatcher.GT_PATTERN_STRING_ERROR,
            ServerSideSafetyPatcher.GT_PATTERN_STRING_ERROR,
            strErrOrig
        );
        final MethodNode strErrAfter = findMethod(parseClass(strErrPatched), "getErrorInfo", "()Ljava/lang/String;");
        assertNotNull(strErrAfter);
        assertEquals(0, countCalls(strErrAfter, "net/minecraft/client/resources/I18n", "func_135052_a",
            "(Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/String;"));
        assertEquals(1, countCalls(strErrAfter, RUNTIME, "translate",
            "(Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/String;"));

        // 2c. MetaTileEntity#getPickItem
        final byte[] mteOrig = readJarEntryBytes(gtJar, "gregtech/api/metatileentity/MetaTileEntity.class");
        final byte[] mtePatched = transformer.transform(
            ServerSideSafetyPatcher.GT_META_TILE_ENTITY,
            ServerSideSafetyPatcher.GT_META_TILE_ENTITY,
            mteOrig
        );
        final MethodNode pickAfter = findMethodByName(parseClass(mtePatched), "getPickItem");
        assertNotNull(pickAfter);
        assertEquals(0, countCalls(pickAfter, "gregtech/client/utils/TooltipHelper", "isCtrlDown", "()Z"));
        assertEquals(1, countCalls(pickAfter, RUNTIME, "isGregTechCtrlDownSafe", "()Z"));

        // Runtime verification on dedicated server side.
        ServerSideSafetyGate.setPhysicalClientOverrideForTesting(() -> false);
        ServerSideSafetyGate.setEffectiveClientOverrideForTesting(() -> false);

        assertEquals("", ServerSideSafetyRuntime.formatGregTechPatternError(null));
        assertEquals("custom.error.key",
            ServerSideSafetyRuntime.formatGregTechPatternError(new FakePatternStringError("custom.error.key")));

        final FakePatternError fakeError = new FakePatternError(
            List.of(List.of(new ItemStack(Items.IRON_INGOT))),
            new BlockPos(10, 64, -5)
        );
        final String formatted = ServerSideSafetyRuntime.formatGregTechPatternError(fakeError);
        assertNotNull(formatted);
        assertFalse(formatted.isEmpty());

        assertFalse(ServerSideSafetyRuntime.isGregTechCtrlDownSafe(),
            "Ctrl check must be false on dedicated server");
        ServerSideSafetyGate.setPhysicalClientOverrideForTesting(() -> true);
        ServerSideSafetyGate.setEffectiveClientOverrideForTesting(() -> false);
        assertFalse(ServerSideSafetyRuntime.isGregTechCtrlDownSafe(),
            "Ctrl check must be false on integrated server thread");
    }

    // -------------------------------------------------------------------------
    // (3) supermartijn642corelib EntityMixin#move -> Entity#setVelocity
    // -------------------------------------------------------------------------

    @Test
    void superMartijnEntityVelocityGuardRewritesRealMixinBytecodeAndUpdatesMotionFields() throws Exception {
        final MixinConfigPlugin earlyPlugin = new MixinConfigPlugin();
        final String mixinName = "github.formlessdragon.appcompat.mixins.mc.MixinEntityVelocityGuard";

        ServerSideSafetyGate.setResourcePresentOverrideForTesting(res -> false);
        assertFalse(earlyPlugin.shouldApplyMixin("net.minecraft.entity.Entity", mixinName));

        ServerSideSafetyGate.setResourcePresentOverrideForTesting(
            ServerSideSafetyGate.SUPERMARTIJN_ENTITY_MIXIN_RESOURCE::equals
        );
        assertTrue(earlyPlugin.shouldApplyMixin("net.minecraft.entity.Entity", mixinName));

        // Verify real _supermartijn642corelib jar bytecode.
        final Path smJar = STAGE5_MODS.resolve("_supermartijn642corelib-1.1.18a-forge-mc1.12.jar");
        assertTrue(Files.isRegularFile(smJar), "Missing stage5 supermartijn642corelib jar: " + smJar);
        final ClassNode entityMixinNode = parseClass(readJarEntryBytes(smJar,
            "com/supermartijn642/core/mixin/EntityMixin.class"));
        final MethodNode moveMethod = findMethodByName(entityMixinNode, "move");
        assertNotNull(moveMethod);
        assertEquals(1, countCalls(moveMethod, "net/minecraft/entity/Entity", "func_70016_h", "(DDD)V"));

        earlyPlugin.postApply("net.minecraft.entity.Entity", entityMixinNode, mixinName, null);
        assertEquals(0, countCalls(moveMethod, "net/minecraft/entity/Entity", "func_70016_h", "(DDD)V"));
        assertEquals(1, countCalls(moveMethod, RUNTIME, "setEntityVelocity",
            "(Lnet/minecraft/entity/Entity;DDD)V"));

        // Runtime motion update.
        final Entity entity = allocateInstance(DummyEntity.class);
        ServerSideSafetyRuntime.setEntityVelocity(entity, 1.25D, -0.5D, 3.75D);
        assertEquals(1.25D, entity.motionX, 1.0e-9);
        assertEquals(-0.5D, entity.motionY, 1.0e-9);
        assertEquals(3.75D, entity.motionZ, 1.0e-9);
        assertDoesNotThrow(() -> ServerSideSafetyRuntime.setEntityVelocity(null, 0, 0, 0));
    }

    // -------------------------------------------------------------------------
    // (4) EnderUtilities 0.7.15: 3 getItemStackDisplayName I18n calls
    // -------------------------------------------------------------------------

    @Test
    void enderUtilitiesThreeDisplayNameI18nCallSitesAreReplacedWithServerSafeTranslate() throws Exception {
        final Path euJar = STAGE5_MODS.resolve("enderutilities-1.12.2-0.7.15.jar");
        assertTrue(Files.isRegularFile(euJar), "Missing stage5 EnderUtilities jar: " + euJar);
        final ServerSideSafetyTransformer transformer = new ServerSideSafetyTransformer();

        final String[][] targets = {
            { ServerSideSafetyPatcher.EU_BUILDERS_WAND_MODE, "fi/dy/masa/enderutilities/item/ItemBuildersWand$Mode.class", "getDisplayName" },
            { ServerSideSafetyPatcher.EU_PET_CONTRACT, "fi/dy/masa/enderutilities/item/ItemPetContract.class", "getTargetName" },
            { ServerSideSafetyPatcher.EU_LIVING_MANIPULATOR, "fi/dy/masa/enderutilities/item/ItemLivingManipulator.class", "getNameForEntityFromTag" }
        };

        for (int i = 0; i < targets.length; i++) {
            final String className = targets[i][0];
            final String entryPath = targets[i][1];
            final String methodName = targets[i][2];
            final byte[] orig = readJarEntryBytes(euJar, entryPath);
            final MethodNode before = findMethodByName(parseClass(orig), methodName);
            assertNotNull(before, "Missing " + className + "#" + methodName);
            assertEquals(1, countCalls(before, "net/minecraft/client/resources/I18n", "func_135052_a",
                "(Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/String;"));

            final byte[] patched = transformer.transform(className, className, orig);
            final MethodNode after = findMethodByName(parseClass(patched), methodName);
            assertNotNull(after);
            assertEquals(0, countCalls(after, "net/minecraft/client/resources/I18n", "func_135052_a",
                "(Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/String;"));
            assertEquals(1, countCalls(after, RUNTIME, "translate",
                "(Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/String;"));
        }

        // Runtime server-side translate check.
        ServerSideSafetyGate.setPhysicalClientOverrideForTesting(() -> false);
        assertEquals("enderutilities.test.key", ServerSideSafetyRuntime.translate("enderutilities.test.key"));
        assertEquals("", ServerSideSafetyRuntime.translate(null));
    }

    // -------------------------------------------------------------------------
    // (5) BetterQuesting Unofficial 4.3.2: 3 admin command fixes
    // -------------------------------------------------------------------------

    @Test
    void betterQuestingAdminCommandsTransformVerifyAndExecuteSafelyOnDedicatedServer() throws Exception {
        final Path bqJar = STAGE5_MODS.resolve("BetterQuestingUnofficial-4.3.2.jar");
        assertTrue(Files.isRegularFile(bqJar), "Missing stage5 BetterQuesting jar: " + bqJar);
        final ServerSideSafetyTransformer transformer = new ServerSideSafetyTransformer();

        // 5a. QuestTranslation#translate (used by QuestCommandDefaults#save)
        final byte[] qtOrig = readJarEntryBytes(bqJar, "betterquesting/api2/utils/QuestTranslation.class");
        final byte[] qtPatched = transformer.transform(
            ServerSideSafetyPatcher.BQ_QUEST_TRANSLATION,
            ServerSideSafetyPatcher.BQ_QUEST_TRANSLATION,
            qtOrig
        );
        final MethodNode qtTranslate = findMethod(parseClass(qtPatched), "translate",
            "(Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/String;");
        assertNotNull(qtTranslate);
        assertEquals(0, countCalls(qtTranslate, "net/minecraft/client/resources/I18n", "func_188566_a",
            "(Ljava/lang/String;)Z"));
        assertEquals(0, countCalls(qtTranslate, "net/minecraft/client/resources/I18n", "func_135052_a",
            "(Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/String;"));
        assertEquals(1, countCalls(qtTranslate, RUNTIME, "hasTranslationKey", "(Ljava/lang/String;)Z"));
        assertEquals(1, countCalls(qtTranslate, RUNTIME, "translate",
            "(Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/String;"));

        // Load patched QuestTranslation in an isolated ClassLoader and execute on dedicated-server mode.
        ServerSideSafetyGate.setPhysicalClientOverrideForTesting(() -> false);
        final Class<?> qtClass = defineIsolatedClass(ServerSideSafetyPatcher.BQ_QUEST_TRANSLATION, qtPatched);
        final Method qtMethod = qtClass.getMethod("translate", String.class, Object[].class);
        assertEquals("bq.missing.key", qtMethod.invoke(null, "bq.missing.key", new Object[0]));

        // 5b. AdvancementDump#dumpAdvancements (DisplayInfo#getIcon/getX/getY)
        final byte[] advOrig = readJarEntryBytes(bqJar, "betterquesting/commands/bqs/AdvancementDump.class");
        final MethodNode advBefore = findMethodByName(parseClass(advOrig), "dumpAdvancements");
        assertNotNull(advBefore);
        assertEquals(1, countCalls(advBefore, "net/minecraft/advancements/DisplayInfo", "func_192298_b",
            "()Lnet/minecraft/item/ItemStack;"));
        assertEquals(2, countCalls(advBefore, "net/minecraft/advancements/DisplayInfo", "func_192299_e", "()F"));
        assertEquals(2, countCalls(advBefore, "net/minecraft/advancements/DisplayInfo", "func_192296_f", "()F"));

        final byte[] advPatched = transformer.transform(
            ServerSideSafetyPatcher.BQ_ADVANCEMENT_DUMP,
            ServerSideSafetyPatcher.BQ_ADVANCEMENT_DUMP,
            advOrig
        );
        final MethodNode advAfter = findMethodByName(parseClass(advPatched), "dumpAdvancements");
        assertNotNull(advAfter);
        assertEquals(0, countCalls(advAfter, "net/minecraft/advancements/DisplayInfo", "func_192298_b",
            "()Lnet/minecraft/item/ItemStack;"));
        assertEquals(0, countCalls(advAfter, "net/minecraft/advancements/DisplayInfo", "func_192299_e", "()F"));
        assertEquals(0, countCalls(advAfter, "net/minecraft/advancements/DisplayInfo", "func_192296_f", "()F"));
        assertEquals(1, countCalls(advAfter, RUNTIME, "getDisplayInfoIcon",
            "(Lnet/minecraft/advancements/DisplayInfo;)Lnet/minecraft/item/ItemStack;"));
        assertEquals(2, countCalls(advAfter, RUNTIME, "getDisplayInfoX",
            "(Lnet/minecraft/advancements/DisplayInfo;)F"));
        assertEquals(2, countCalls(advAfter, RUNTIME, "getDisplayInfoY",
            "(Lnet/minecraft/advancements/DisplayInfo;)F"));

        // Runtime DisplayInfo dual-side field reading.
        final ItemStack iconStack = new ItemStack(new Item());
        final DisplayInfo info = new DisplayInfo(
            iconStack,
            new TextComponentString("Title"),
            new TextComponentString("Desc"),
            null,
            FrameType.TASK,
            true,
            false,
            false
        );
        info.setPosition(3.5F, -2.25F);
        assertSame(iconStack, ServerSideSafetyRuntime.getDisplayInfoIcon(info));
        assertEquals(3.5F, ServerSideSafetyRuntime.getDisplayInfoX(info), 1.0e-6F);
        assertEquals(-2.25F, ServerSideSafetyRuntime.getDisplayInfoY(info), 1.0e-6F);
        assertTrue(ServerSideSafetyRuntime.getDisplayInfoIcon(null).isEmpty());
        assertEquals(0.0F, ServerSideSafetyRuntime.getDisplayInfoX(null), 1.0e-6F);
        assertEquals(0.0F, ServerSideSafetyRuntime.getDisplayInfoY(null), 1.0e-6F);

        // 5c. BQ_CommandDebug#execute (dedicated-server safe replacement, untouched on client)
        final byte[] dbgOrig = readJarEntryBytes(bqJar, "betterquesting/commands/BQ_CommandDebug.class");
        ServerSideSafetyGate.setPhysicalClientOverrideForTesting(() -> true);
        assertSame(dbgOrig, transformer.transform(
            ServerSideSafetyPatcher.BQ_COMMAND_DEBUG,
            ServerSideSafetyPatcher.BQ_COMMAND_DEBUG,
            dbgOrig
        ), "BQ_CommandDebug must stay untouched on physical client");

        ServerSideSafetyGate.setPhysicalClientOverrideForTesting(() -> false);
        final byte[] dbgPatched = transformer.transform(
            ServerSideSafetyPatcher.BQ_COMMAND_DEBUG,
            ServerSideSafetyPatcher.BQ_COMMAND_DEBUG,
            dbgOrig
        );
        final MethodNode dbgAfter = findMethodByName(parseClass(dbgPatched), "func_184881_a");
        assertNotNull(dbgAfter);
        assertEquals(1, countCalls(dbgAfter, RUNTIME, "guardDedicatedServerDebugCommand",
            "(Lnet/minecraft/command/ICommandSender;)Z"));
        assertEquals(0, countCalls(dbgAfter, "betterquesting/api2/supporter/SupporterAPI",
            "readCompressedFile", "(Ljava/io/File;)Lbetterquesting/client/themes/ResourceTheme;"));
        assertFalse(methodReferencesOwner(dbgAfter, "betterquesting/client/themes/ThemeRegistry"));

        // Load patched BQ_CommandDebug into isolated ClassLoader WITHOUT BetterQuesting on classpath!
        final Class<?> dbgClass = defineIsolatedClass(ServerSideSafetyPatcher.BQ_COMMAND_DEBUG, dbgPatched);
        final Object dbgInstance = dbgClass.getDeclaredConstructor().newInstance();
        final List<String> messages = new ArrayList<>();
        final ICommandSender sender = new RecordingCommandSender(messages);
        final Method execMethod = dbgClass.getMethod("func_184881_a",
            net.minecraft.server.MinecraftServer.class, ICommandSender.class, String[].class);
        execMethod.invoke(dbgInstance, null, sender, new String[0]);
        assertEquals(1, messages.size(), "Dedicated server /bq_debug must return cleanly with a notice");
        assertTrue(messages.get(0).contains("dedicated server"));

        ServerSideSafetyGate.setPhysicalClientOverrideForTesting(() -> true);
        assertFalse(ServerSideSafetyRuntime.guardDedicatedServerDebugCommand(sender));
    }

    // -------------------------------------------------------------------------
    // (6) ModularUI 3.1.6: TileEntityGuiFactory#verifyTile & SClipboard#copyToClipboard
    // -------------------------------------------------------------------------

    @Test
    void modularUiTileVerifyAndClipboardFixesEliminateClientCallsAndFixLanRouting() throws Exception {
        final Path muiJar = STAGE5_MODS.resolve("modularui-3.1.6.jar");
        assertTrue(Files.isRegularFile(muiJar), "Missing stage5 ModularUI jar: " + muiJar);
        final ServerSideSafetyTransformer transformer = new ServerSideSafetyTransformer();

        // 6a. TileEntityGuiFactory#verifyTile
        final byte[] factoryOrig = readJarEntryBytes(muiJar,
            "com/cleanroommc/modularui/factory/TileEntityGuiFactory.class");
        final byte[] factoryPatched = transformer.transform(
            ServerSideSafetyPatcher.MUI_TILE_ENTITY_GUI_FACTORY,
            ServerSideSafetyPatcher.MUI_TILE_ENTITY_GUI_FACTORY,
            factoryOrig
        );
        final MethodNode verifyAfter = findMethod(parseClass(factoryPatched), "verifyTile",
            "(Lnet/minecraft/entity/player/EntityPlayer;Lnet/minecraft/tileentity/TileEntity;)V");
        assertNotNull(verifyAfter);
        assertEquals(0, countCalls(verifyAfter, "com/cleanroommc/modularui/utils/Platform", "getClientPlayer",
            "()Lnet/minecraft/client/entity/EntityPlayerSP;"));
        assertEquals(1, countCalls(verifyAfter, RUNTIME, "verifyModularUiTile",
            "(Lnet/minecraft/entity/player/EntityPlayer;Lnet/minecraft/tileentity/TileEntity;)V"));

        // Runtime verifyModularUiTile behavior.
        final World worldA = allocateInstance(DummyWorld.class);
        final World worldB = allocateInstance(DummyWorld.class);
        final EntityPlayer player = allocateInstance(DummyPlayer.class);
        player.world = worldA;

        final TileEntity validTile = new DummyTileEntity();
        validTile.setWorld(worldA);
        assertDoesNotThrow(() -> ServerSideSafetyRuntime.verifyModularUiTile(player, validTile));

        final TileEntity otherDimTile = new DummyTileEntity();
        otherDimTile.setWorld(worldB);
        assertThrows(IllegalArgumentException.class,
            () -> ServerSideSafetyRuntime.verifyModularUiTile(player, otherDimTile));

        final TileEntity invalidTile = new DummyTileEntity();
        invalidTile.setWorld(worldA);
        invalidTile.invalidate();
        assertThrows(IllegalArgumentException.class,
            () -> ServerSideSafetyRuntime.verifyModularUiTile(player, invalidTile));

        assertThrows(NullPointerException.class, () -> ServerSideSafetyRuntime.verifyModularUiTile(null, validTile));
        assertThrows(NullPointerException.class, () -> ServerSideSafetyRuntime.verifyModularUiTile(player, null));

        // 6b. SClipboard#copyToClipboard
        final byte[] clipOrig = readJarEntryBytes(muiJar,
            "com/cleanroommc/modularui/network/packets/SClipboard.class");
        final byte[] clipPatched = transformer.transform(
            ServerSideSafetyPatcher.MUI_S_CLIPBOARD,
            ServerSideSafetyPatcher.MUI_S_CLIPBOARD,
            clipOrig
        );
        final MethodNode copyAfter = findMethod(parseClass(clipPatched), "copyToClipboard",
            "(Lnet/minecraft/entity/player/EntityPlayer;Ljava/lang/String;)V");
        assertNotNull(copyAfter);
        assertEquals(0, countCalls(copyAfter, "net/minecraftforge/fml/relauncher/Side", "isServer", "()Z"));
        assertEquals(0, countCalls(copyAfter, "net/minecraft/client/gui/GuiScreen", "func_146275_d",
            "(Ljava/lang/String;)V"));
        assertEquals(1, countCalls(copyAfter, RUNTIME, "isServerSideClipboardTarget",
            "(Lnet/minecraft/entity/player/EntityPlayer;)Z"));
        assertEquals(1, countCalls(copyAfter, RUNTIME, "setClientClipboardSafe", "(Ljava/lang/String;)V"));

        // Load patched SClipboard to verify valid JVM bytecode/frames.
        final Class<?> sClipboardClass = defineIsolatedClass(ServerSideSafetyPatcher.MUI_S_CLIPBOARD, clipPatched);
        assertNotNull(sClipboardClass.getMethod("copyToClipboard", EntityPlayer.class, String.class));

        // Runtime LAN routing test: EntityPlayerMP must route to packet even when physical side is CLIENT!
        ServerSideSafetyGate.setPhysicalClientOverrideForTesting(() -> true);
        final EntityPlayerMP mpPlayer = allocateInstance(EntityPlayerMP.class);
        assertTrue(ServerSideSafetyRuntime.isServerSideClipboardTarget(mpPlayer),
            "EntityPlayerMP on SP/LAN host must use SClipboard packet rather than clobbering host clipboard");
        assertFalse(ServerSideSafetyRuntime.isServerSideClipboardTarget(player));
        assertFalse(ServerSideSafetyRuntime.isServerSideClipboardTarget(null));

        ServerSideSafetyGate.setPhysicalClientOverrideForTesting(() -> false);
        assertDoesNotThrow(() -> ServerSideSafetyRuntime.setClientClipboardSafe("safe-on-server"));
    }

    // -------------------------------------------------------------------------
    // (7) UniversalTweaks: UTTimeCommandMixin & UTJEDTimeCommandMixin
    // -------------------------------------------------------------------------

    @Test
    void universalTweaksTimeCommandGuardsRewriteBothMixinsAndUseWorldInfo() throws Exception {
        final MixinConfigPlugin earlyPlugin = new MixinConfigPlugin();
        final String earlyMixin = "github.formlessdragon.appcompat.mixins.mc.MixinCommandTimeGuard";

        ServerSideSafetyGate.setResourcePresentOverrideForTesting(res -> false);
        assertFalse(earlyPlugin.shouldApplyMixin("net.minecraft.command.CommandTime", earlyMixin));

        ServerSideSafetyGate.setResourcePresentOverrideForTesting(
            ServerSideSafetyGate.UT_TIME_COMMAND_MIXIN_RESOURCE::equals
        );
        assertTrue(earlyPlugin.shouldApplyMixin("net.minecraft.command.CommandTime", earlyMixin));

        // Late JED loader & plugin gating.
        final AppCompatServerGuardMixinLoader lateLoader = new AppCompatServerGuardMixinLoader();
        final ServerGuardMixinPlugin latePlugin = new ServerGuardMixinPlugin();
        final String lateConfig = ServerSideSafetyGate.SERVER_GUARD_MIXIN_CONFIG;
        final String lateMixin = "github.formlessdragon.appcompat.mixin.serverguard.MixinCommandJedTimeGuard";
        final String jedTarget = "fi.dy.masa.justenoughdimensions.command.CommandJED";

        assertEquals(List.of(lateConfig), lateLoader.getMixinConfigs());
        ServerSideSafetyGate.setModLoadedOverrideForTesting("universaltweaks"::equals);
        assertFalse(lateLoader.shouldMixinConfigQueue(lateConfig));
        assertFalse(latePlugin.shouldApplyMixin(jedTarget, lateMixin));

        final Set<String> bothMods = Set.of("universaltweaks", "justenoughdimensions");
        ServerSideSafetyGate.setModLoadedOverrideForTesting(bothMods::contains);
        assertTrue(lateLoader.shouldMixinConfigQueue(lateConfig));
        assertTrue(latePlugin.shouldApplyMixin(jedTarget, lateMixin));

        // Verify real UniversalTweaks jar bytecode for BOTH UTTimeCommandMixin and UTJEDTimeCommandMixin.
        final Path utJar = STAGE5_MODS.resolve("UniversalTweaks-1.12.2-1.21.0.jar");
        assertTrue(Files.isRegularFile(utJar), "Missing stage5 UniversalTweaks jar: " + utJar);

        final ClassNode utTimeNode = parseClass(readJarEntryBytes(utJar,
            "mod/acgaming/universaltweaks/tweaks/misc/commands/time/mixin/UTTimeCommandMixin.class"));
        final MethodNode utTimeMethod = findMethodByName(utTimeNode, "utCommandTime");
        assertNotNull(utTimeMethod);
        assertEquals(1, countCalls(utTimeMethod, "net/minecraft/world/WorldServer", "func_82738_a", "(J)V"));

        earlyPlugin.postApply("net.minecraft.command.CommandTime", utTimeNode, earlyMixin, null);
        assertEquals(0, countCalls(utTimeMethod, "net/minecraft/world/WorldServer", "func_82738_a", "(J)V"));
        assertEquals(1, countCalls(utTimeMethod, RUNTIME, "setWorldTotalTime",
            "(Lnet/minecraft/world/World;J)V"));

        final ClassNode utJedNode = parseClass(readJarEntryBytes(utJar,
            "mod/acgaming/universaltweaks/mods/justenoughdimensions/mixin/UTJEDTimeCommandMixin.class"));
        final MethodNode utJedMethod = findMethodByName(utJedNode, "utCommandJEDTime");
        assertNotNull(utJedMethod);
        assertEquals(1, countCalls(utJedMethod, "net/minecraft/world/World", "func_82738_a", "(J)V"));

        latePlugin.postApply(jedTarget, utJedNode, lateMixin, null);
        assertEquals(0, countCalls(utJedMethod, "net/minecraft/world/World", "func_82738_a", "(J)V"));
        assertEquals(1, countCalls(utJedMethod, RUNTIME, "setWorldTotalTime",
            "(Lnet/minecraft/world/World;J)V"));

        // Runtime WorldInfo update.
        final DummyWorld world = allocateInstance(DummyWorld.class);
        final WorldInfo worldInfo = new WorldInfo(new NBTTagCompound());
        world.setTestWorldInfo(worldInfo);
        ServerSideSafetyRuntime.setWorldTotalTime(world, 72000L);
        assertEquals(72000L, worldInfo.getWorldTotalTime());
        assertDoesNotThrow(() -> ServerSideSafetyRuntime.setWorldTotalTime(null, 100L));
    }

    // -------------------------------------------------------------------------
    // (8) GTLiteCore DelegatorInfoProvider & TheOneProbe showMobSpawnerInfo
    // -------------------------------------------------------------------------

    @Test
    void gtLiteDelegatorProviderAndTopMobSpawnerInfoAreServerSafe() throws Exception {
        final ServerSideSafetyTransformer transformer = new ServerSideSafetyTransformer();

        // 8a. GTLiteCore DelegatorInfoProvider
        final Path gtliteJar = STAGE5_MODS.resolve("gtlitecore-1.0.0.jar");
        assertTrue(Files.isRegularFile(gtliteJar), "Missing stage5 GTLiteCore jar: " + gtliteJar);
        final byte[] delegOrig = readJarEntryBytes(gtliteJar,
            "gregtechlite/gtlitecore/integration/top/provider/DelegatorInfoProvider.class");
        final byte[] delegPatched = transformer.transform(
            ServerSideSafetyPatcher.GTLITE_DELEGATOR_INFO_PROVIDER,
            ServerSideSafetyPatcher.GTLITE_DELEGATOR_INFO_PROVIDER,
            delegOrig
        );
        final MethodNode addProbe = findMethodByName(parseClass(delegPatched), "addProbeInfo");
        assertNotNull(addProbe);
        assertEquals(0, countCalls(addProbe, "net/minecraft/client/resources/I18n", "func_135052_a",
            "(Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/String;"));
        assertEquals(1, countCalls(addProbe, RUNTIME, "formatTopLocalizedKey",
            "(Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/String;"));

        assertEquals("{*gtlitecore.machine.delegator.delegating_face.north*}",
            ServerSideSafetyRuntime.formatTopLocalizedKey("gtlitecore.machine.delegator.delegating_face.north"));

        // 8b. TheOneProbe DefaultProbeInfoProvider#showMobSpawnerInfo
        final Path topJar = STAGE5_MODS.resolve("theoneprobe-1.12-1.4.28.jar");
        assertTrue(Files.isRegularFile(topJar), "Missing stage5 TheOneProbe jar: " + topJar);
        final byte[] topOrig = readJarEntryBytes(topJar,
            "mcjty/theoneprobe/apiimpl/providers/DefaultProbeInfoProvider.class");
        final MethodNode spawnerBefore = findMethodByName(parseClass(topOrig), "showMobSpawnerInfo");
        assertNotNull(spawnerBefore);
        assertEquals(1, countCalls(spawnerBefore, "net/minecraft/tileentity/MobSpawnerBaseLogic",
            "func_184994_d", "()Lnet/minecraft/entity/Entity;"));

        final byte[] topPatched = transformer.transform(
            ServerSideSafetyPatcher.TOP_DEFAULT_PROBE_INFO_PROVIDER,
            ServerSideSafetyPatcher.TOP_DEFAULT_PROBE_INFO_PROVIDER,
            topOrig
        );
        final MethodNode spawnerAfter = findMethodByName(parseClass(topPatched), "showMobSpawnerInfo");
        assertNotNull(spawnerAfter);
        assertEquals(0, countCalls(spawnerAfter, "net/minecraft/tileentity/MobSpawnerBaseLogic",
            "func_184994_d", "()Lnet/minecraft/entity/Entity;"));
        assertEquals(1, countCalls(spawnerAfter, RUNTIME, "resolveMobSpawnerEntityName",
            "(Lnet/minecraft/tileentity/MobSpawnerBaseLogic;)Ljava/lang/String;"));

        // Runtime NBT resolution tests.
        final NBTTagCompound zombieTag = new NBTTagCompound();
        final NBTTagCompound zombieData = new NBTTagCompound();
        zombieData.setString("id", "minecraft:zombie");
        zombieTag.setTag("SpawnData", zombieData);
        final String zombieTranslation = EntityList.getTranslationName(new ResourceLocation("minecraft:zombie"));
        final String expectedZombie = zombieTranslation != null
            ? "{*entity." + zombieTranslation + ".name*}"
            : "minecraft:zombie";
        assertEquals(expectedZombie, ServerSideSafetyRuntime.resolveMobSpawnerEntityNameFromNbt(zombieTag));

        final NBTTagCompound namedTag = new NBTTagCompound();
        final NBTTagCompound namedData = new NBTTagCompound();
        namedData.setString("id", "minecraft:zombie");
        namedData.setString("CustomName", "Boss Zombie");
        namedTag.setTag("SpawnData", namedData);
        assertEquals("Boss Zombie", ServerSideSafetyRuntime.resolveMobSpawnerEntityNameFromNbt(namedTag));

        final NBTTagCompound unknownTag = new NBTTagCompound();
        final NBTTagCompound unknownData = new NBTTagCompound();
        unknownData.setString("id", "examplemod:custom_mob");
        unknownTag.setTag("SpawnData", unknownData);
        assertEquals("examplemod:custom_mob", ServerSideSafetyRuntime.resolveMobSpawnerEntityNameFromNbt(unknownTag));

        assertEquals("Unknown", ServerSideSafetyRuntime.resolveMobSpawnerEntityNameFromNbt(new NBTTagCompound()));
        assertEquals("Unknown", ServerSideSafetyRuntime.resolveMobSpawnerEntityName(null));
    }

    // -------------------------------------------------------------------------
    // (9) ae2gtaddon MixinConfigPlugin dedicated-server guard for MixinEncodingModePanel
    // -------------------------------------------------------------------------

    @Test
    void ae2GtAddonMixinConfigPluginBlocksClientEncodingPanelOnDedicatedServer() throws Exception {
        final Path addonJar = STAGE5_MODS.resolve("ae2gtaddon-1.1.0-java21.jar");
        assertTrue(Files.isRegularFile(addonJar), "Missing stage5 ae2gtaddon jar: " + addonJar);

        final byte[] orig = readJarEntryBytes(addonJar, "com/formlessDragon/ae2gtaddon/MixinConfigPlugin.class");
        final ServerSideSafetyTransformer transformer = new ServerSideSafetyTransformer();
        final byte[] patched = transformer.transform(
            ServerSideSafetyPatcher.AE2GTADDON_MIXIN_CONFIG_PLUGIN,
            ServerSideSafetyPatcher.AE2GTADDON_MIXIN_CONFIG_PLUGIN,
            orig
        );

        final MethodNode shouldApply = findMethod(parseClass(patched), "shouldApplyMixin",
            "(Ljava/lang/String;Ljava/lang/String;)Z");
        assertNotNull(shouldApply);
        assertEquals(1, countCalls(shouldApply, RUNTIME, "shouldBlockAe2GtAddonMixin",
            "(Ljava/lang/String;Ljava/lang/String;)Z"));

        // Load patched MixinConfigPlugin in an isolated ClassLoader and execute real shouldApplyMixin!
        final Class<?> pluginClass = defineIsolatedClass(
            ServerSideSafetyPatcher.AE2GTADDON_MIXIN_CONFIG_PLUGIN, patched);
        final Object pluginInstance = pluginClass.getDeclaredConstructor().newInstance();
        final Method method = pluginClass.getMethod("shouldApplyMixin", String.class, String.class);

        final String panelTarget = "ae2.client.gui.me.patternencode.EncodingModePanel";
        final String panelMixin = "com.formlessDragon.ae2gtaddon.mixin.ae2.MixinEncodingModePanel";

        // On dedicated server: MixinEncodingModePanel MUST be blocked (returns false immediately before Loader).
        ServerSideSafetyGate.setPhysicalClientOverrideForTesting(() -> false);
        assertEquals(Boolean.FALSE, method.invoke(pluginInstance, panelTarget, panelMixin));
        assertTrue(ServerSideSafetyRuntime.shouldBlockAe2GtAddonMixin(panelTarget, panelMixin));
        assertTrue(ServerSideSafetyRuntime.shouldBlockAe2GtAddonMixin("ae2.client.gui.SomeGui", "com.example.AnyMixin"));
        assertFalse(ServerSideSafetyRuntime.shouldBlockAe2GtAddonMixin(
            "ae2.container.me.patternencode.ContainerPatternEncodingTerm",
            "com.formlessDragon.ae2gtaddon.mixin.ae2.MixinContainerPatternEncodingTerm"
        ));

        // On physical client: never blocked by server guard.
        ServerSideSafetyGate.setPhysicalClientOverrideForTesting(() -> true);
        assertFalse(ServerSideSafetyRuntime.shouldBlockAe2GtAddonMixin(panelTarget, panelMixin));
    }

    @Test
    void physicalClientCheckFallsBackToLaunchHandlerWhenFmlCommonHandlerNotInitialized() {
        // Primary FMLCommonHandler initialized.
        assertTrue(ServerSideSafetyGate.resolvePhysicalClientSide(() -> Side.CLIENT, () -> Side.SERVER));
        assertFalse(ServerSideSafetyGate.resolvePhysicalClientSide(() -> Side.SERVER, () -> Side.CLIENT));

        // Early bootstrap: FMLCommonHandler.instance().getSide() throws NPE -> falls back to FMLLaunchHandler.side().
        assertTrue(ServerSideSafetyGate.resolvePhysicalClientSide(
            () -> { throw new NullPointerException("sidedDelegate not bound yet"); },
            () -> Side.CLIENT
        ));
        assertFalse(ServerSideSafetyGate.resolvePhysicalClientSide(
            () -> { throw new NullPointerException("sidedDelegate not bound yet"); },
            () -> Side.SERVER
        ));

        // Null primary falls back cleanly.
        assertTrue(ServerSideSafetyGate.resolvePhysicalClientSide(() -> null, () -> Side.CLIENT));
        assertFalse(ServerSideSafetyGate.resolvePhysicalClientSide(() -> null, () -> null));

        // Both throw -> safe false.
        assertFalse(ServerSideSafetyGate.resolvePhysicalClientSide(
            () -> { throw new NullPointerException("no delegate"); },
            () -> { throw new NullPointerException("no launch handler"); }
        ));
    }

    // -------------------------------------------------------------------------
    // (10) Zero hard links, zero fastutil, transformer registration & O(1) no-op
    // -------------------------------------------------------------------------

    @Test
    void serverGuardClassesHaveZeroOptionalModClientOrFastutilLinksAndRegisterProperly() throws Exception {
        // Verify coremod registers ServerSideSafetyTransformer.
        final String[] transformers = new AppCompatLoadingPlugin().getASMTransformerClass();
        assertNotNull(transformers);
        boolean registered = false;
        for (int i = 0; i < transformers.length; i++) {
            if ("github.formlessdragon.appcompat.asm.ServerSideSafetyTransformer".equals(transformers[i])) {
                registered = true;
                break;
            }
        }
        assertTrue(registered, "AppCompatLoadingPlugin must register ServerSideSafetyTransformer");

        // Verify O(1) no-op on unrelated classes.
        final ServerSideSafetyTransformer transformer = new ServerSideSafetyTransformer();
        final byte[] dummy = new byte[] { 1, 2, 3, 4 };
        assertSame(dummy, transformer.transform("com.example.Unrelated", "com.example.Unrelated", dummy));

        // Verify mixin JSON configs declare expected mixins cleanly.
        final JsonObject earlyJson = readJsonResource("appcompat.mixin.json");
        final JsonArray earlyMixins = earlyJson.getAsJsonArray("mixins");
        assertTrue(jsonArrayContains(earlyMixins, "mc.MixinEntityVelocityGuard"));
        assertTrue(jsonArrayContains(earlyMixins, "mc.MixinCommandTimeGuard"));

        final JsonObject lateJson = readJsonResource(ServerSideSafetyGate.SERVER_GUARD_MIXIN_CONFIG);
        assertFalse(lateJson.get("required").getAsBoolean());
        assertEquals("github.formlessdragon.appcompat.mixin.serverguard", lateJson.get("package").getAsString());
        assertEquals("github.formlessdragon.appcompat.mixin.serverguard.ServerGuardMixinPlugin",
            lateJson.get("plugin").getAsString());
        assertEquals(1, lateJson.getAsJsonArray("mixins").size());
        assertEquals("MixinCommandJedTimeGuard", lateJson.getAsJsonArray("mixins").get(0).getAsString());
        assertEquals(0, lateJson.getAsJsonArray("client").size());

        // Zero hard links to optional mods, client classes, LWJGL, or fastutil.
        final String[] classesToCheck = {
            "github/formlessdragon/appcompat/AppCompatServerGuardMixinLoader",
            "github/formlessdragon/appcompat/asm/ServerSideSafetyTransformer",
            "github/formlessdragon/appcompat/bridge/serverguard/ServerSideSafetyGate",
            "github/formlessdragon/appcompat/bridge/serverguard/ServerSideSafetyRuntime",
            "github/formlessdragon/appcompat/bridge/serverguard/ServerSideSafetyPatcher",
            "github/formlessdragon/appcompat/mixin/serverguard/ServerGuardMixinPlugin",
            "github/formlessdragon/appcompat/mixin/serverguard/MixinCommandJedTimeGuard",
            "github/formlessdragon/appcompat/mixins/mc/MixinEntityVelocityGuard",
            "github/formlessdragon/appcompat/mixins/mc/MixinCommandTimeGuard"
        };
        final String[] forbiddenDescriptors = {
            "Lgregtech/",
            "Lcodechicken/",
            "Lcom/supermartijn642/",
            "Lfi/dy/masa/",
            "Lbetterquesting/",
            "Lcom/cleanroommc/modularui/",
            "Lmod/acgaming/",
            "Lgregtechlite/",
            "Lmcjty/theoneprobe/",
            "Lcom/formlessDragon/ae2gtaddon/",
            "Lnet/minecraft/client/",
            "Lorg/lwjgl/",
            "fastutil"
        };
        for (int i = 0; i < classesToCheck.length; i++) {
            final String cls = classesToCheck[i];
            final String raw = new String(readProductionClassBytes(cls), StandardCharsets.ISO_8859_1);
            for (int j = 0; j < forbiddenDescriptors.length; j++) {
                final String forbidden = forbiddenDescriptors[j];
                assertFalse(raw.contains(forbidden),
                    cls + " must have zero hard bytecode references to " + forbidden);
            }
        }
    }

    // -------------------------------------------------------------------------
    // Helpers & test doubles
    // -------------------------------------------------------------------------

    @SuppressWarnings("unused")
    public static final class FakePatternStringError {
        public final String translateKey;

        FakePatternStringError(final String translateKey) {
            this.translateKey = translateKey;
        }
    }

    @SuppressWarnings("unused")
    public static final class FakePatternError {
        private final List<List<ItemStack>> candidates;
        private final BlockPos pos;

        FakePatternError(final List<List<ItemStack>> candidates, final BlockPos pos) {
            this.candidates = candidates;
            this.pos = pos;
        }

        public List<List<ItemStack>> getCandidates() {
            return this.candidates;
        }

        public BlockPos getPos() {
            return this.pos;
        }
    }

    private static final class DummyEntity extends Entity {
        private DummyEntity() {
            super(null);
        }

        @Override
        protected void entityInit() {
        }

        @Override
        protected void readEntityFromNBT(final NBTTagCompound compound) {
        }

        @Override
        protected void writeEntityToNBT(final NBTTagCompound compound) {
        }
    }

    private static final class DummyWorld extends World {
        private WorldInfo testInfo;

        private DummyWorld() {
            super(null, null, null, null, false);
        }

        void setTestWorldInfo(final WorldInfo info) {
            this.testInfo = info;
        }

        @Override
        public WorldInfo getWorldInfo() {
            return this.testInfo;
        }

        @Override
        protected net.minecraft.world.chunk.IChunkProvider createChunkProvider() {
            return null;
        }

        @Override
        protected boolean isChunkLoaded(final int x, final int z, final boolean allowEmpty) {
            return false;
        }
    }

    private static final class DummyPlayer extends EntityPlayer {
        private DummyPlayer() {
            super(null, null);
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

    private static final class DummyTileEntity extends TileEntity {
    }

    private static final class RecordingCommandSender implements ICommandSender {
        private final List<String> messages;

        private RecordingCommandSender(final List<String> messages) {
            this.messages = messages;
        }

        @Override
        public String getName() {
            return "TestConsole";
        }

        @Override
        public void sendMessage(final ITextComponent component) {
            this.messages.add(component.getUnformattedText());
        }

        @Override
        public boolean canUseCommand(final int permLevel, final String commandName) {
            return true;
        }

        @Override
        public World getEntityWorld() {
            return null;
        }

        @Override
        public net.minecraft.server.MinecraftServer getServer() {
            return null;
        }
    }

    private static final class IsolatedBytecodeLoader extends ClassLoader {
        private IsolatedBytecodeLoader(final ClassLoader parent) {
            super(parent);
        }

        Class<?> define(final String name, final byte[] bytes) {
            return defineClass(name, bytes, 0, bytes.length);
        }
    }

    private static Class<?> defineIsolatedClass(final String binaryName, final byte[] bytes) {
        return new IsolatedBytecodeLoader(ServerSideSafetyRegressionTest.class.getClassLoader())
            .define(binaryName, bytes);
    }

    @SuppressWarnings("unchecked")
    private static <T> T allocateInstance(final Class<T> type) throws Exception {
        final Field f = Unsafe.class.getDeclaredField("theUnsafe");
        f.setAccessible(true);
        final Unsafe unsafe = (Unsafe) f.get(null);
        return (T) unsafe.allocateInstance(type);
    }

    private static <T> T runOnThreadGroup(final ThreadGroup group, final Callable<T> task) throws Exception {
        final FutureTask<T> future = new FutureTask<>(task);
        final Thread thread = new Thread(group, future, "serverguard-side-test");
        thread.start();
        return future.get(10, TimeUnit.SECONDS);
    }

    private static byte[] readProductionClassBytes(final String internalName) throws IOException {
        final String resource = internalName + ".class";
        try (InputStream in = ServerSideSafetyRegressionTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(in, "Missing production class resource: " + resource);
            return in.readAllBytes();
        }
    }

    private static ClassNode readProductionClass(final String internalName) throws IOException {
        return parseClass(readProductionClassBytes(internalName));
    }

    private static byte[] readJarEntryBytes(final Path jarPath, final String entryName) throws IOException {
        try (JarFile jf = new JarFile(jarPath.toFile())) {
            final JarEntry entry = jf.getJarEntry(entryName);
            assertNotNull(entry, "Missing " + entryName + " in " + jarPath);
            try (InputStream in = jf.getInputStream(entry)) {
                return in.readAllBytes();
            }
        }
    }

    private static ClassNode parseClass(final byte[] bytes) {
        final ClassReader reader = new ClassReader(bytes);
        final ClassNode cn = new ClassNode(Opcodes.ASM9);
        reader.accept(cn, 0);
        return cn;
    }

    @SuppressWarnings("deprecation")
    private static JsonObject readJsonResource(final String resourceName) throws IOException {
        try (InputStream in = ServerSideSafetyRegressionTest.class.getClassLoader().getResourceAsStream(resourceName)) {
            assertNotNull(in, "Missing JSON resource: " + resourceName);
            try (InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                return new JsonParser().parse(reader).getAsJsonObject();
            }
        }
    }

    private static boolean jsonArrayContains(final JsonArray array, final String value) {
        for (int i = 0; i < array.size(); i++) {
            if (value.equals(array.get(i).getAsString())) {
                return true;
            }
        }
        return false;
    }

    private static FieldNode findField(final ClassNode cn, final String name) {
        if (cn.fields == null) {
            return null;
        }
        for (int i = 0; i < cn.fields.size(); i++) {
            if (name.equals(cn.fields.get(i).name)) {
                return cn.fields.get(i);
            }
        }
        return null;
    }

    private static MethodNode findMethod(final ClassNode cn, final String name, final String desc) {
        if (cn.methods == null) {
            return null;
        }
        for (int i = 0; i < cn.methods.size(); i++) {
            final MethodNode mn = cn.methods.get(i);
            if (name.equals(mn.name) && desc.equals(mn.desc)) {
                return mn;
            }
        }
        return null;
    }

    private static MethodNode findMethodByName(final ClassNode cn, final String name) {
        if (cn.methods == null) {
            return null;
        }
        for (int i = 0; i < cn.methods.size(); i++) {
            final MethodNode mn = cn.methods.get(i);
            if (name.equals(mn.name)) {
                return mn;
            }
        }
        return null;
    }

    private static int countCalls(final MethodNode mn,
                                  final String owner,
                                  final String name,
                                  final String desc) {
        int count = 0;
        if (mn.instructions == null) {
            return 0;
        }
        for (AbstractInsnNode insn = mn.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn instanceof MethodInsnNode min
                && owner.equals(min.owner)
                && name.equals(min.name)
                && desc.equals(min.desc)) {
                count++;
            }
        }
        return count;
    }

    private static boolean methodReferencesOwner(final MethodNode mn, final String owner) {
        if (mn.instructions == null) {
            return false;
        }
        for (AbstractInsnNode insn = mn.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn instanceof MethodInsnNode min && owner.equals(min.owner)) {
                return true;
            }
            if (insn instanceof org.objectweb.asm.tree.TypeInsnNode tin && owner.equals(tin.desc)) {
                return true;
            }
            if (insn instanceof org.objectweb.asm.tree.FieldInsnNode fin
                && (owner.equals(fin.owner) || fin.desc.contains(owner))) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasSideOnlyClientAnnotation(final List<AnnotationNode> visible,
                                                       final List<AnnotationNode> invisible) {
        final List<AnnotationNode> all = new ArrayList<>();
        if (visible != null) {
            all.addAll(visible);
        }
        if (invisible != null) {
            all.addAll(invisible);
        }
        for (int i = 0; i < all.size(); i++) {
            final AnnotationNode ann = all.get(i);
            if ("Lnet/minecraftforge/fml/relauncher/SideOnly;".equals(ann.desc) && ann.values != null) {
                for (int v = 0; v + 1 < ann.values.size(); v += 2) {
                    if ("value".equals(ann.values.get(v))) {
                        final Object val = ann.values.get(v + 1);
                        if (val instanceof String[] enumVal
                            && enumVal.length == 2
                            && "CLIENT".equals(enumVal[1])) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }
}
