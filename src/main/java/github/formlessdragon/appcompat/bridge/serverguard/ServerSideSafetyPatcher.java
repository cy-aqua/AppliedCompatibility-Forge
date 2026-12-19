package github.formlessdragon.appcompat.bridge.serverguard;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Pure ASM bytecode patcher for dedicated-server safety guards across third-party mods (item:152).
 * <p>
 * Shared by {@code ServerSideSafetyTransformer} (normal mod classes) and {@code IMixinConfigPlugin}
 * {@code postApply} hooks (for third-party mixins already merged into vanilla/mod targets such as
 * {@code supermartijn642corelib} {@code EntityMixin} and {@code UniversalTweaks}
 * {@code UTTimeCommandMixin} / {@code UTJEDTimeCommandMixin}).
 * <p>
 * Keeps zero hard class links to optional mods or client-only classes.
 */
public final class ServerSideSafetyPatcher {

    private static final Logger LOGGER = LogManager.getLogger("AppliedCompatibility");

    public static final String RUNTIME_INTERNAL =
        "github/formlessdragon/appcompat/bridge/serverguard/ServerSideSafetyRuntime";

    public static final String GT_MULTIBLOCK_BUILDER =
        "gregtech.common.items.behaviors.MultiblockBuilderBehavior";
    public static final String GT_PATTERN_STRING_ERROR =
        "gregtech.api.pattern.PatternStringError";
    public static final String GT_META_TILE_ENTITY =
        "gregtech.api.metatileentity.MetaTileEntity";
    public static final String EU_BUILDERS_WAND_MODE =
        "fi.dy.masa.enderutilities.item.ItemBuildersWand$Mode";
    public static final String EU_PET_CONTRACT =
        "fi.dy.masa.enderutilities.item.ItemPetContract";
    public static final String EU_LIVING_MANIPULATOR =
        "fi.dy.masa.enderutilities.item.ItemLivingManipulator";
    public static final String BQ_QUEST_TRANSLATION =
        "betterquesting.api2.utils.QuestTranslation";
    public static final String BQ_ADVANCEMENT_DUMP =
        "betterquesting.commands.bqs.AdvancementDump";
    public static final String BQ_COMMAND_DEBUG =
        "betterquesting.commands.BQ_CommandDebug";
    public static final String MUI_TILE_ENTITY_GUI_FACTORY =
        "com.cleanroommc.modularui.factory.TileEntityGuiFactory";
    public static final String MUI_S_CLIPBOARD =
        "com.cleanroommc.modularui.network.packets.SClipboard";
    public static final String GTLITE_DELEGATOR_INFO_PROVIDER =
        "gregtechlite.gtlitecore.integration.top.provider.DelegatorInfoProvider";
    public static final String TOP_DEFAULT_PROBE_INFO_PROVIDER =
        "mcjty.theoneprobe.apiimpl.providers.DefaultProbeInfoProvider";
    public static final String AE2GTADDON_MIXIN_CONFIG_PLUGIN =
        "com.formlessDragon.ae2gtaddon.MixinConfigPlugin";

    private static final Set<String> TRANSFORMED_CLASSES = createTransformedClassSet();

    private static final String CLIENT_I18N_INTERNAL = "net/minecraft/client/resources/I18n";
    private static final String CLIENT_I18N_FORMAT_DESC = "(Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/String;";
    private static final String CLIENT_I18N_HAS_KEY_DESC = "(Ljava/lang/String;)Z";

    private ServerSideSafetyPatcher() {
    }

    private static Set<String> createTransformedClassSet() {
        final Set<String> set = new HashSet<>();
        set.add(GT_MULTIBLOCK_BUILDER);
        set.add(GT_PATTERN_STRING_ERROR);
        set.add(GT_META_TILE_ENTITY);
        set.add(EU_BUILDERS_WAND_MODE);
        set.add(EU_PET_CONTRACT);
        set.add(EU_LIVING_MANIPULATOR);
        set.add(BQ_QUEST_TRANSLATION);
        set.add(BQ_ADVANCEMENT_DUMP);
        set.add(BQ_COMMAND_DEBUG);
        set.add(MUI_TILE_ENTITY_GUI_FACTORY);
        set.add(MUI_S_CLIPBOARD);
        set.add(GTLITE_DELEGATOR_INFO_PROVIDER);
        set.add(TOP_DEFAULT_PROBE_INFO_PROVIDER);
        set.add(AE2GTADDON_MIXIN_CONFIG_PLUGIN);
        return Collections.unmodifiableSet(set);
    }

    public static boolean isTargetClass(@Nullable final String className) {
        return className != null && TRANSFORMED_CLASSES.contains(className);
    }

    public static Set<String> getTargetClasses() {
        return TRANSFORMED_CLASSES;
    }

    @Nullable
    public static byte[] patchClassBytes(@Nullable final String className, @Nullable final byte[] bytecode) {
        if (bytecode == null || bytecode.length < 10 || !isTargetClass(className)) {
            return bytecode;
        }
        try {
            final ClassReader reader = new ClassReader(bytecode);
            final ClassNode cn = new ClassNode(Opcodes.ASM9);
            reader.accept(cn, 0);

            final int patches;
            final boolean computeMaxs;
            if (GT_MULTIBLOCK_BUILDER.equals(className)) {
                patches = patchGtMultiblockBuilderBehavior(cn);
                computeMaxs = false;
            } else if (GT_PATTERN_STRING_ERROR.equals(className)) {
                patches = patchI18nFormatCalls(cn, "getErrorInfo", "()Ljava/lang/String;", "translate");
                computeMaxs = false;
            } else if (GT_META_TILE_ENTITY.equals(className)) {
                patches = patchGtMetaTileEntity(cn);
                computeMaxs = false;
            } else if (EU_BUILDERS_WAND_MODE.equals(className)) {
                patches = patchI18nFormatCalls(cn, "getDisplayName", "()Ljava/lang/String;", "translate");
                computeMaxs = false;
            } else if (EU_PET_CONTRACT.equals(className)) {
                patches = patchI18nFormatCalls(cn, "getTargetName", "(Lnet/minecraft/item/ItemStack;)Ljava/lang/String;", "translate");
                computeMaxs = false;
            } else if (EU_LIVING_MANIPULATOR.equals(className)) {
                patches = patchI18nFormatCalls(cn, "getNameForEntityFromTag", "(Lnet/minecraft/nbt/NBTTagCompound;Z)Ljava/lang/String;", "translate");
                computeMaxs = false;
            } else if (BQ_QUEST_TRANSLATION.equals(className)) {
                patches = patchBetterQuestingTranslation(cn);
                computeMaxs = false;
            } else if (BQ_ADVANCEMENT_DUMP.equals(className)) {
                patches = patchBetterQuestingAdvancementDump(cn);
                computeMaxs = false;
            } else if (BQ_COMMAND_DEBUG.equals(className)) {
                patches = patchBetterQuestingCommandDebug(cn);
                computeMaxs = true;
            } else if (MUI_TILE_ENTITY_GUI_FACTORY.equals(className)) {
                patches = patchModularUiTileEntityGuiFactory(cn);
                computeMaxs = true;
            } else if (MUI_S_CLIPBOARD.equals(className)) {
                patches = patchModularUiSClipboard(cn);
                computeMaxs = true;
            } else if (GTLITE_DELEGATOR_INFO_PROVIDER.equals(className)) {
                patches = patchI18nFormatCalls(cn, "addProbeInfo", null, "formatTopLocalizedKey");
                computeMaxs = false;
            } else if (TOP_DEFAULT_PROBE_INFO_PROVIDER.equals(className)) {
                patches = patchTopMobSpawnerInfo(cn);
                computeMaxs = false;
            } else if (AE2GTADDON_MIXIN_CONFIG_PLUGIN.equals(className)) {
                patches = patchAe2GtAddonMixinConfigPlugin(cn);
                computeMaxs = true;
            } else {
                return bytecode;
            }

            if (patches <= 0) {
                return bytecode;
            }

            final ClassWriter writer = computeMaxs
                ? new ClassWriter(ClassWriter.COMPUTE_MAXS)
                : new ClassWriter(reader, 0);
            cn.accept(writer);
            LOGGER.debug("Applied {} dedicated-server safety patch(es) to {}", patches, className);
            return writer.toByteArray();
        } catch (final RuntimeException e) {
            LOGGER.warn("Skipping dedicated-server safety patch for {} due to ASM error", className, e);
            return bytecode;
        }
    }

    // -------------------------------------------------------------------------
    // Mixin postApply patches (supermartijn642corelib EntityMixin & UT Time commands)
    // -------------------------------------------------------------------------

    /**
     * Rewrites {@code Entity#setVelocity(DDD)V} / {@code func_70016_h(DDD)V} calls merged into
     * {@code net.minecraft.entity.Entity} (e.g. by {@code supermartijn642corelib}
     * {@code EntityMixin#move}) to {@link ServerSideSafetyRuntime#setEntityVelocity}.
     */
    public static int patchEntityVelocityClassNode(@Nullable final ClassNode cn) {
        if (cn == null || cn.methods == null) {
            return 0;
        }
        int patched = 0;
        for (int i = 0; i < cn.methods.size(); i++) {
            final MethodNode mn = cn.methods.get(i);
            if ("setVelocity".equals(mn.name) || "func_70016_h".equals(mn.name)) {
                continue;
            }
            if (mn.instructions == null) {
                continue;
            }
            for (AbstractInsnNode insn = mn.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof MethodInsnNode min
                    && min.getOpcode() == Opcodes.INVOKEVIRTUAL
                    && "net/minecraft/entity/Entity".equals(min.owner)
                    && ("func_70016_h".equals(min.name) || "setVelocity".equals(min.name))
                    && "(DDD)V".equals(min.desc)) {
                    min.setOpcode(Opcodes.INVOKESTATIC);
                    min.owner = RUNTIME_INTERNAL;
                    min.name = "setEntityVelocity";
                    min.desc = "(Lnet/minecraft/entity/Entity;DDD)V";
                    min.itf = false;
                    patched++;
                }
            }
        }
        return patched;
    }

    /**
     * Rewrites {@code World#setTotalWorldTime(J)V} / {@code func_82738_a(J)V} calls merged into
     * {@code CommandTime} / {@code CommandJED} (by UniversalTweaks {@code UTTimeCommandMixin} /
     * {@code UTJEDTimeCommandMixin}) to {@link ServerSideSafetyRuntime#setWorldTotalTime}.
     */
    public static int patchCommandTimeClassNode(@Nullable final ClassNode cn) {
        if (cn == null || cn.methods == null) {
            return 0;
        }
        int patched = 0;
        for (int i = 0; i < cn.methods.size(); i++) {
            final MethodNode mn = cn.methods.get(i);
            if (mn.instructions == null) {
                continue;
            }
            for (AbstractInsnNode insn = mn.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof MethodInsnNode min
                    && min.getOpcode() == Opcodes.INVOKEVIRTUAL
                    && ("net/minecraft/world/World".equals(min.owner)
                        || "net/minecraft/world/WorldServer".equals(min.owner))
                    && ("func_82738_a".equals(min.name) || "setTotalWorldTime".equals(min.name))
                    && "(J)V".equals(min.desc)) {
                    min.setOpcode(Opcodes.INVOKESTATIC);
                    min.owner = RUNTIME_INTERNAL;
                    min.name = "setWorldTotalTime";
                    min.desc = "(Lnet/minecraft/world/World;J)V";
                    min.itf = false;
                    patched++;
                }
            }
        }
        return patched;
    }

    // -------------------------------------------------------------------------
    // Per-class ASM patches
    // -------------------------------------------------------------------------

    private static int patchGtMultiblockBuilderBehavior(final ClassNode cn) {
        int patched = 0;
        for (int i = 0; i < cn.methods.size(); i++) {
            final MethodNode mn = cn.methods.get(i);
            if (!"onItemUseFirst".equals(mn.name) || mn.instructions == null) {
                continue;
            }
            for (AbstractInsnNode insn = mn.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof MethodInsnNode min
                    && min.getOpcode() == Opcodes.INVOKEVIRTUAL
                    && "gregtech/api/pattern/PatternError".equals(min.owner)
                    && "getErrorInfo".equals(min.name)
                    && "()Ljava/lang/String;".equals(min.desc)) {
                    min.setOpcode(Opcodes.INVOKESTATIC);
                    min.owner = RUNTIME_INTERNAL;
                    min.name = "formatGregTechPatternError";
                    min.desc = "(Ljava/lang/Object;)Ljava/lang/String;";
                    min.itf = false;
                    patched++;
                }
            }
        }
        return patched;
    }

    private static int patchGtMetaTileEntity(final ClassNode cn) {
        int patched = 0;
        for (int i = 0; i < cn.methods.size(); i++) {
            final MethodNode mn = cn.methods.get(i);
            if (!"getPickItem".equals(mn.name) || mn.instructions == null) {
                continue;
            }
            for (AbstractInsnNode insn = mn.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof MethodInsnNode min
                    && min.getOpcode() == Opcodes.INVOKESTATIC
                    && "gregtech/client/utils/TooltipHelper".equals(min.owner)
                    && "isCtrlDown".equals(min.name)
                    && "()Z".equals(min.desc)) {
                    min.owner = RUNTIME_INTERNAL;
                    min.name = "isGregTechCtrlDownSafe";
                    min.desc = "()Z";
                    min.itf = false;
                    patched++;
                }
            }
        }
        return patched;
    }

    private static int patchI18nFormatCalls(final ClassNode cn,
                                            final String methodName,
                                            @Nullable final String methodDesc,
                                            final String runtimeMethodName) {
        int patched = 0;
        for (int i = 0; i < cn.methods.size(); i++) {
            final MethodNode mn = cn.methods.get(i);
            if (!methodName.equals(mn.name)) {
                continue;
            }
            if (methodDesc != null && !methodDesc.equals(mn.desc)) {
                continue;
            }
            if (mn.instructions == null) {
                continue;
            }
            for (AbstractInsnNode insn = mn.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof MethodInsnNode min
                    && min.getOpcode() == Opcodes.INVOKESTATIC
                    && CLIENT_I18N_INTERNAL.equals(min.owner)
                    && ("func_135052_a".equals(min.name) || "format".equals(min.name))
                    && CLIENT_I18N_FORMAT_DESC.equals(min.desc)) {
                    min.owner = RUNTIME_INTERNAL;
                    min.name = runtimeMethodName;
                    min.desc = CLIENT_I18N_FORMAT_DESC;
                    min.itf = false;
                    patched++;
                }
            }
        }
        return patched;
    }

    private static int patchBetterQuestingTranslation(final ClassNode cn) {
        int patched = 0;
        for (int i = 0; i < cn.methods.size(); i++) {
            final MethodNode mn = cn.methods.get(i);
            if (!"translate".equals(mn.name) || !CLIENT_I18N_FORMAT_DESC.equals(mn.desc) || mn.instructions == null) {
                continue;
            }
            for (AbstractInsnNode insn = mn.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof MethodInsnNode min
                    && min.getOpcode() == Opcodes.INVOKESTATIC
                    && CLIENT_I18N_INTERNAL.equals(min.owner)) {
                    if (("func_188566_a".equals(min.name) || "hasKey".equals(min.name))
                        && CLIENT_I18N_HAS_KEY_DESC.equals(min.desc)) {
                        min.owner = RUNTIME_INTERNAL;
                        min.name = "hasTranslationKey";
                        min.desc = CLIENT_I18N_HAS_KEY_DESC;
                        min.itf = false;
                        patched++;
                    } else if (("func_135052_a".equals(min.name) || "format".equals(min.name))
                        && CLIENT_I18N_FORMAT_DESC.equals(min.desc)) {
                        min.owner = RUNTIME_INTERNAL;
                        min.name = "translate";
                        min.desc = CLIENT_I18N_FORMAT_DESC;
                        min.itf = false;
                        patched++;
                    }
                }
            }
        }
        return patched;
    }

    private static int patchBetterQuestingAdvancementDump(final ClassNode cn) {
        int patched = 0;
        for (int i = 0; i < cn.methods.size(); i++) {
            final MethodNode mn = cn.methods.get(i);
            if (!"dumpAdvancements".equals(mn.name) || mn.instructions == null) {
                continue;
            }
            for (AbstractInsnNode insn = mn.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof MethodInsnNode min
                    && min.getOpcode() == Opcodes.INVOKEVIRTUAL
                    && "net/minecraft/advancements/DisplayInfo".equals(min.owner)) {
                    if (("func_192298_b".equals(min.name) || "getIcon".equals(min.name))
                        && "()Lnet/minecraft/item/ItemStack;".equals(min.desc)) {
                        min.setOpcode(Opcodes.INVOKESTATIC);
                        min.owner = RUNTIME_INTERNAL;
                        min.name = "getDisplayInfoIcon";
                        min.desc = "(Lnet/minecraft/advancements/DisplayInfo;)Lnet/minecraft/item/ItemStack;";
                        min.itf = false;
                        patched++;
                    } else if (("func_192299_e".equals(min.name) || "getX".equals(min.name))
                        && "()F".equals(min.desc)) {
                        min.setOpcode(Opcodes.INVOKESTATIC);
                        min.owner = RUNTIME_INTERNAL;
                        min.name = "getDisplayInfoX";
                        min.desc = "(Lnet/minecraft/advancements/DisplayInfo;)F";
                        min.itf = false;
                        patched++;
                    } else if (("func_192296_f".equals(min.name) || "getY".equals(min.name))
                        && "()F".equals(min.desc)) {
                        min.setOpcode(Opcodes.INVOKESTATIC);
                        min.owner = RUNTIME_INTERNAL;
                        min.name = "getDisplayInfoY";
                        min.desc = "(Lnet/minecraft/advancements/DisplayInfo;)F";
                        min.itf = false;
                        patched++;
                    }
                }
            }
        }
        return patched;
    }

    private static int patchBetterQuestingCommandDebug(final ClassNode cn) {
        if (ServerSideSafetyGate.isPhysicalClient()) {
            return 0;
        }
        int patched = 0;
        for (int i = 0; i < cn.methods.size(); i++) {
            final MethodNode mn = cn.methods.get(i);
            if (!("func_184881_a".equals(mn.name) || "execute".equals(mn.name))
                || !"(Lnet/minecraft/server/MinecraftServer;Lnet/minecraft/command/ICommandSender;[Ljava/lang/String;)V".equals(mn.desc)
                || mn.instructions == null) {
                continue;
            }
            // Replace the entire dev-only client theme body on dedicated servers so the JVM
            // bytecode verifier never attempts to resolve client-only ResourceTheme / IGuiTheme.
            mn.instructions.clear();
            if (mn.tryCatchBlocks != null) {
                mn.tryCatchBlocks.clear();
            }
            if (mn.localVariables != null) {
                mn.localVariables.clear();
            }
            mn.instructions.add(new VarInsnNode(Opcodes.ALOAD, 2));
            mn.instructions.add(new MethodInsnNode(
                Opcodes.INVOKESTATIC,
                RUNTIME_INTERNAL,
                "guardDedicatedServerDebugCommand",
                "(Lnet/minecraft/command/ICommandSender;)Z",
                false
            ));
            mn.instructions.add(new InsnNode(Opcodes.POP));
            mn.instructions.add(new InsnNode(Opcodes.RETURN));
            mn.maxStack = 1;
            mn.maxLocals = 4;
            patched++;
        }
        return patched;
    }

    private static int patchModularUiTileEntityGuiFactory(final ClassNode cn) {
        int patched = 0;
        for (int i = 0; i < cn.methods.size(); i++) {
            final MethodNode mn = cn.methods.get(i);
            if (!"verifyTile".equals(mn.name)
                || !"(Lnet/minecraft/entity/player/EntityPlayer;Lnet/minecraft/tileentity/TileEntity;)V".equals(mn.desc)
                || mn.instructions == null) {
                continue;
            }
            mn.instructions.clear();
            if (mn.tryCatchBlocks != null) {
                mn.tryCatchBlocks.clear();
            }
            if (mn.localVariables != null) {
                mn.localVariables.clear();
            }
            mn.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
            mn.instructions.add(new VarInsnNode(Opcodes.ALOAD, 1));
            mn.instructions.add(new MethodInsnNode(
                Opcodes.INVOKESTATIC,
                RUNTIME_INTERNAL,
                "verifyModularUiTile",
                "(Lnet/minecraft/entity/player/EntityPlayer;Lnet/minecraft/tileentity/TileEntity;)V",
                false
            ));
            mn.instructions.add(new InsnNode(Opcodes.RETURN));
            mn.maxStack = 2;
            mn.maxLocals = 2;
            patched++;
        }
        return patched;
    }

    private static int patchModularUiSClipboard(final ClassNode cn) {
        int patched = 0;
        for (int i = 0; i < cn.methods.size(); i++) {
            final MethodNode mn = cn.methods.get(i);
            if (!"copyToClipboard".equals(mn.name)
                || !"(Lnet/minecraft/entity/player/EntityPlayer;Ljava/lang/String;)V".equals(mn.desc)
                || mn.instructions == null) {
                continue;
            }
            for (AbstractInsnNode insn = mn.instructions.getFirst(); insn != null; ) {
                final AbstractInsnNode next = insn.getNext();
                if (insn instanceof MethodInsnNode m1
                    && m1.getOpcode() == Opcodes.INVOKESTATIC
                    && "net/minecraftforge/fml/common/FMLCommonHandler".equals(m1.owner)
                    && "instance".equals(m1.name)) {
                    final AbstractInsnNode n2 = nextRealInsn(m1);
                    final AbstractInsnNode n3 = n2 != null ? nextRealInsn(n2) : null;
                    if (n2 instanceof MethodInsnNode m2
                        && n3 instanceof MethodInsnNode m3
                        && "getSide".equals(m2.name)
                        && "isServer".equals(m3.name)
                        && "net/minecraftforge/fml/relauncher/Side".equals(m3.owner)) {
                        final AbstractInsnNode afterChain = m3.getNext();
                        mn.instructions.insertBefore(m1, new VarInsnNode(Opcodes.ALOAD, 0));
                        mn.instructions.insertBefore(m1, new MethodInsnNode(
                            Opcodes.INVOKESTATIC,
                            RUNTIME_INTERNAL,
                            "isServerSideClipboardTarget",
                            "(Lnet/minecraft/entity/player/EntityPlayer;)Z",
                            false
                        ));
                        mn.instructions.remove(m1);
                        mn.instructions.remove(m2);
                        mn.instructions.remove(m3);
                        patched++;
                        insn = afterChain;
                        continue;
                    }
                }
                if (insn instanceof MethodInsnNode min
                    && min.getOpcode() == Opcodes.INVOKESTATIC
                    && "net/minecraft/client/gui/GuiScreen".equals(min.owner)
                    && ("func_146275_d".equals(min.name) || "setClipboardString".equals(min.name))
                    && "(Ljava/lang/String;)V".equals(min.desc)) {
                    min.owner = RUNTIME_INTERNAL;
                    min.name = "setClientClipboardSafe";
                    min.desc = "(Ljava/lang/String;)V";
                    min.itf = false;
                    patched++;
                }
                insn = next;
            }
        }
        return patched;
    }

    private static int patchTopMobSpawnerInfo(final ClassNode cn) {
        int patched = 0;
        for (int i = 0; i < cn.methods.size(); i++) {
            final MethodNode mn = cn.methods.get(i);
            if (!"showMobSpawnerInfo".equals(mn.name) || mn.instructions == null) {
                continue;
            }
            for (AbstractInsnNode insn = mn.instructions.getFirst(); insn != null; ) {
                final AbstractInsnNode next = insn.getNext();
                if (insn instanceof MethodInsnNode m1
                    && m1.getOpcode() == Opcodes.INVOKEVIRTUAL
                    && "net/minecraft/tileentity/MobSpawnerBaseLogic".equals(m1.owner)
                    && ("func_184994_d".equals(m1.name) || "getCachedEntity".equals(m1.name))
                    && "()Lnet/minecraft/entity/Entity;".equals(m1.desc)) {
                    final AbstractInsnNode n2 = nextRealInsn(m1);
                    if (n2 instanceof MethodInsnNode m2
                        && m2.getOpcode() == Opcodes.INVOKEVIRTUAL
                        && "net/minecraft/entity/Entity".equals(m2.owner)
                        && ("func_70005_c_".equals(m2.name) || "getName".equals(m2.name))
                        && "()Ljava/lang/String;".equals(m2.desc)) {
                        final AbstractInsnNode afterPair = m2.getNext();
                        mn.instructions.insertBefore(m1, new MethodInsnNode(
                            Opcodes.INVOKESTATIC,
                            RUNTIME_INTERNAL,
                            "resolveMobSpawnerEntityName",
                            "(Lnet/minecraft/tileentity/MobSpawnerBaseLogic;)Ljava/lang/String;",
                            false
                        ));
                        mn.instructions.remove(m1);
                        mn.instructions.remove(m2);
                        patched++;
                        insn = afterPair;
                        continue;
                    }
                }
                insn = next;
            }
        }
        return patched;
    }

    private static int patchAe2GtAddonMixinConfigPlugin(final ClassNode cn) {
        int patched = 0;
        final boolean emitFrame = (cn.version & 0xFFFF) >= Opcodes.V1_6;
        for (int i = 0; i < cn.methods.size(); i++) {
            final MethodNode mn = cn.methods.get(i);
            if (!"shouldApplyMixin".equals(mn.name)
                || !"(Ljava/lang/String;Ljava/lang/String;)Z".equals(mn.desc)
                || mn.instructions == null
                || mn.instructions.size() == 0) {
                continue;
            }
            final InsnList guard = new InsnList();
            final LabelNode continueLabel = new LabelNode();
            guard.add(new VarInsnNode(Opcodes.ALOAD, 1));
            guard.add(new VarInsnNode(Opcodes.ALOAD, 2));
            guard.add(new MethodInsnNode(
                Opcodes.INVOKESTATIC,
                RUNTIME_INTERNAL,
                "shouldBlockAe2GtAddonMixin",
                "(Ljava/lang/String;Ljava/lang/String;)Z",
                false
            ));
            guard.add(new JumpInsnNode(Opcodes.IFEQ, continueLabel));
            guard.add(new InsnNode(Opcodes.ICONST_0));
            guard.add(new InsnNode(Opcodes.IRETURN));
            guard.add(continueLabel);
            if (emitFrame) {
                guard.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
            }
            mn.instructions.insert(guard);
            patched++;
        }
        return patched;
    }

    @Nullable
    private static AbstractInsnNode nextRealInsn(final AbstractInsnNode insn) {
        AbstractInsnNode current = insn.getNext();
        while (current != null && current.getOpcode() < 0) {
            current = current.getNext();
        }
        return current;
    }
}
