package github.formlessdragon.appcompat.bridge.scalingguis;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import github.formlessdragon.appcompat.AppCompatLoadingPlugin;
import github.formlessdragon.appcompat.AppCompatScalingGuisMixinLoader;
import github.formlessdragon.appcompat.client.ScalingGuisTooltipFrameCleanup;
import github.formlessdragon.appcompat.mixin.scalingguis.ScalingGuisMixinPlugin;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Offline unit, simulation, gating, and bytecode contract regression tests for the client-only
 * ScalingGUIs tooltip matrix-stack pairing guard (item:141).
 */
class ScalingGuisTooltipRegressionTest {

    private static final String LOADER_INTERNAL =
        "github/formlessdragon/appcompat/AppCompatScalingGuisMixinLoader";
    private static final String GATE_INTERNAL =
        "github/formlessdragon/appcompat/bridge/scalingguis/ScalingGuisMixinGate";
    private static final String GUARD_INTERNAL =
        "github/formlessdragon/appcompat/bridge/scalingguis/ScalingGuisTooltipMatrixGuard";
    private static final String PLUGIN_INTERNAL =
        "github/formlessdragon/appcompat/mixin/scalingguis/ScalingGuisMixinPlugin";
    private static final String MIXIN_INTERNAL =
        "github/formlessdragon/appcompat/mixin/scalingguis/MixinScalingGuisClientEventHandler";
    private static final String CLEANUP_INTERNAL =
        "github/formlessdragon/appcompat/client/ScalingGuisTooltipFrameCleanup";
    private static final String TARGET_CLASS = "spazley.scalingguis.handlers.ClientEventHandler";

    @AfterEach
    void cleanupState() {
        ScalingGuisTooltipMatrixGuard.reset();
        ScalingGuisMixinGate.setModLoadedSupplierForTesting(null);
        ScalingGuisMixinGate.setClientSideSupplierForTesting(null);
    }

    @Test
    void pairedPreAndPostTooltipRendersConsumeExactlyOnePushPerPop() {
        assertEquals(0, ScalingGuisTooltipMatrixGuard.pendingPushDepth());

        // Single paired render.
        assertEquals(1, ScalingGuisTooltipMatrixGuard.recordPush());
        assertEquals(1, ScalingGuisTooltipMatrixGuard.pendingPushDepth());
        assertTrue(ScalingGuisTooltipMatrixGuard.consumePush(),
            "Paired PostText after Pre must be allowed to pop");
        assertEquals(0, ScalingGuisTooltipMatrixGuard.pendingPushDepth());

        // An extra PostText immediately after a paired render must not pop again.
        assertFalse(ScalingGuisTooltipMatrixGuard.consumePush(),
            "Extra PostText without a matching Pre push must skip popMatrix");
        assertEquals(0, ScalingGuisTooltipMatrixGuard.pendingPushDepth());

        // Nested paired tooltip renders unwind in LIFO depth order.
        assertEquals(1, ScalingGuisTooltipMatrixGuard.recordPush());
        assertEquals(2, ScalingGuisTooltipMatrixGuard.recordPush());
        assertTrue(ScalingGuisTooltipMatrixGuard.consumePush());
        assertEquals(1, ScalingGuisTooltipMatrixGuard.pendingPushDepth());
        assertTrue(ScalingGuisTooltipMatrixGuard.consumePush());
        assertEquals(0, ScalingGuisTooltipMatrixGuard.pendingPushDepth());
        assertFalse(ScalingGuisTooltipMatrixGuard.consumePush());
    }

    @Test
    void cancelledPreAndOrphanedPostTextNeverUnderflowSimulatedGlMatrixStack() {
        final SimulatedMatrixStack glStack = new SimulatedMatrixStack();
        assertEquals(1, glStack.depth(), "OpenGL modelview stack starts with the identity matrix at depth 1");

        // Obscure Tooltips cancels RenderTooltipEvent.Pre before ScalingGUIs's LOWEST handler runs,
        // pushes its own matrix, posts RenderTooltipEvent.PostText, then pops its own matrix.
        for (int frame = 0; frame < 5; frame++) {
            ScalingGuisTooltipFrameCleanup.onRenderTickStart(new TickEvent.RenderTickEvent(TickEvent.Phase.START, 0.0F));

            // 1. Obscure Tooltips cancels Pre -> ScalingGUIs onPreRenderTooltip never runs.
            // 2. Obscure Tooltips pushes its own matrix.
            glStack.pushMatrix();
            assertEquals(2, glStack.depth());

            // 3. Obscure Tooltips posts PostText -> ScalingGUIs onPostRenderTooltip runs guarded.
            if (ScalingGuisTooltipMatrixGuard.consumePush()) {
                glStack.popMatrix();
            }
            assertEquals(2, glStack.depth(),
                "Guarded ScalingGUIs onPostRenderTooltip must NOT pop Obscure Tooltips's matrix");

            // 4. Obscure Tooltips pops its own matrix -> clean return to depth 1, zero underflow.
            glStack.popMatrix();
            assertEquals(1, glStack.depth());

            ScalingGuisTooltipFrameCleanup.onRenderTickEnd(new TickEvent.RenderTickEvent(TickEvent.Phase.END, 0.0F));
        }
        assertEquals(0, glStack.underflowCount(), "Guarded path must never trigger GL ERROR 1284 Stack underflow");

        // Interleaved normal tooltip (un-cancelled Pre) -> Obscure Tooltips tooltip -> normal tooltip.
        // Normal tooltip #1
        glStack.pushMatrix();
        ScalingGuisTooltipMatrixGuard.recordPush();
        assertEquals(2, glStack.depth());
        if (ScalingGuisTooltipMatrixGuard.consumePush()) {
            glStack.popMatrix();
        }
        assertEquals(1, glStack.depth());

        // Obscure Tooltips tooltip (cancelled Pre, orphaned PostText)
        glStack.pushMatrix();
        if (ScalingGuisTooltipMatrixGuard.consumePush()) {
            glStack.popMatrix();
        }
        assertEquals(2, glStack.depth());
        glStack.popMatrix();
        assertEquals(1, glStack.depth());

        // Normal tooltip #2
        glStack.pushMatrix();
        ScalingGuisTooltipMatrixGuard.recordPush();
        assertEquals(2, glStack.depth());
        if (ScalingGuisTooltipMatrixGuard.consumePush()) {
            glStack.popMatrix();
        }
        assertEquals(1, glStack.depth());
        assertEquals(0, glStack.underflowCount());
        assertEquals(0, ScalingGuisTooltipMatrixGuard.pendingPushDepth());
    }

    @Test
    void frameBoundariesAndExceptionRecoveryResetStalePushState() {
        // Exception before push completes: recordPush is never called, depth remains 0.
        assertEquals(0, ScalingGuisTooltipMatrixGuard.pendingPushDepth());
        assertFalse(ScalingGuisTooltipMatrixGuard.consumePush());

        // Exception between Pre (pushed) and PostText (never reached): depth is temporarily 1.
        ScalingGuisTooltipMatrixGuard.recordPush();
        assertEquals(1, ScalingGuisTooltipMatrixGuard.pendingPushDepth());

        // RenderTickEvent END resets the leaked state cleanly before the next frame.
        ScalingGuisTooltipFrameCleanup.onRenderTickEnd(new TickEvent.RenderTickEvent(TickEvent.Phase.END, 0.5F));
        assertEquals(0, ScalingGuisTooltipMatrixGuard.pendingPushDepth());
        assertFalse(ScalingGuisTooltipMatrixGuard.consumePush(),
            "Orphaned PostText in the next frame must not consume a stale push from an aborted frame");

        // RenderTickEvent START also clears stale state even if the previous frame aborted before END.
        ScalingGuisTooltipMatrixGuard.recordPush();
        ScalingGuisTooltipFrameCleanup.onRenderTickStart(new TickEvent.RenderTickEvent(TickEvent.Phase.START, 0.0F));
        assertEquals(0, ScalingGuisTooltipMatrixGuard.pendingPushDepth());

        // Phase mismatch does not prematurely wipe an active in-frame push.
        ScalingGuisTooltipMatrixGuard.recordPush();
        ScalingGuisTooltipFrameCleanup.onRenderTickStart(new TickEvent.RenderTickEvent(TickEvent.Phase.END, 0.0F));
        assertEquals(1, ScalingGuisTooltipMatrixGuard.pendingPushDepth());
        ScalingGuisTooltipFrameCleanup.onRenderTickEnd(new TickEvent.RenderTickEvent(TickEvent.Phase.START, 0.0F));
        assertEquals(1, ScalingGuisTooltipMatrixGuard.pendingPushDepth());

        // Disconnect clears pending state.
        ScalingGuisTooltipFrameCleanup.onDisconnect(null);
        assertEquals(0, ScalingGuisTooltipMatrixGuard.pendingPushDepth());

        // Direct reset returns the count of cleared leaked pushes.
        ScalingGuisTooltipMatrixGuard.recordPush();
        ScalingGuisTooltipMatrixGuard.recordPush();
        assertEquals(2, ScalingGuisTooltipMatrixGuard.reset());
        assertEquals(0, ScalingGuisTooltipMatrixGuard.reset());
    }

    @Test
    void lateLoaderAndPluginGateStrictlyOnClientSideAndScalingGuisPresence() throws Exception {
        final AppCompatScalingGuisMixinLoader loader = new AppCompatScalingGuisMixinLoader();
        final ScalingGuisMixinPlugin plugin = new ScalingGuisMixinPlugin();
        final String config = AppCompatScalingGuisMixinLoader.MIXIN_CONFIG;
        final String mixin = "github.formlessdragon.appcompat.mixin.scalingguis.MixinScalingGuisClientEventHandler";

        assertEquals(List.of("appcompat.scalingguis.mixin.json"), loader.getMixinConfigs());

        // Verify ILateMixinLoader without @MixinLoader so MixinBooter 10.7 queues it once.
        final ClassNode loaderNode = readClassResource(LOADER_INTERNAL);
        assertTrue(loaderNode.interfaces.contains("zone/rong/mixinbooter/ILateMixinLoader"));
        assertEquals(null, findAnnotation(loaderNode.visibleAnnotations, loaderNode.invisibleAnnotations,
            "Lzone/rong/mixinbooter/MixinLoader;"),
            "ILateMixinLoader must not also carry @MixinLoader on MixinBooter 10.7");

        // Client without scalingguis (e.g. stage3b without scalingguis): never queue or apply.
        ScalingGuisMixinGate.setClientSideSupplierForTesting(() -> true);
        ScalingGuisMixinGate.setModLoadedSupplierForTesting(() -> false);
        assertTrue(ScalingGuisMixinGate.isClientSide());
        assertFalse(ScalingGuisMixinGate.isScalingGuisLoaded());
        assertFalse(ScalingGuisMixinGate.shouldQueue());
        assertFalse(loader.shouldMixinConfigQueue(config));
        assertFalse(plugin.shouldApplyMixin(TARGET_CLASS, mixin));

        // Dedicated server even if scalingguis were present: never queue or apply.
        ScalingGuisMixinGate.setClientSideSupplierForTesting(() -> false);
        ScalingGuisMixinGate.setModLoadedSupplierForTesting(() -> true);
        assertFalse(ScalingGuisMixinGate.shouldQueue());
        assertFalse(loader.shouldMixinConfigQueue(config));
        assertFalse(plugin.shouldApplyMixin(TARGET_CLASS, mixin));

        // Dedicated server without scalingguis: never queue or apply.
        ScalingGuisMixinGate.setClientSideSupplierForTesting(() -> false);
        ScalingGuisMixinGate.setModLoadedSupplierForTesting(() -> false);
        assertFalse(ScalingGuisMixinGate.shouldQueue());
        assertFalse(loader.shouldMixinConfigQueue(config));
        assertFalse(plugin.shouldApplyMixin(TARGET_CLASS, mixin));

        // Client with scalingguis present: queue exact config and apply.
        ScalingGuisMixinGate.setClientSideSupplierForTesting(() -> true);
        ScalingGuisMixinGate.setModLoadedSupplierForTesting(() -> true);
        assertTrue(ScalingGuisMixinGate.shouldQueue());
        assertTrue(loader.shouldMixinConfigQueue(config));
        assertFalse(loader.shouldMixinConfigQueue("appcompat.mixin.json"));
        assertTrue(plugin.shouldApplyMixin(TARGET_CLASS, mixin));

        // Throwing probes degrade safely to false.
        ScalingGuisMixinGate.setClientSideSupplierForTesting(() -> {
            throw new IllegalStateException("no Forge side");
        });
        ScalingGuisMixinGate.setModLoadedSupplierForTesting(() -> {
            throw new IllegalStateException("no mod table");
        });
        assertFalse(ScalingGuisMixinGate.shouldQueue());
        assertFalse(loader.shouldMixinConfigQueue(config));
        assertFalse(plugin.shouldApplyMixin(TARGET_CLASS, mixin));

        // Outside a Forge launch, default probes return false without throwing.
        ScalingGuisMixinGate.setClientSideSupplierForTesting(null);
        ScalingGuisMixinGate.setModLoadedSupplierForTesting(null);
        assertFalse(ScalingGuisMixinGate.shouldQueue());
        assertFalse(loader.shouldMixinConfigQueue(config));
        assertFalse(plugin.shouldApplyMixin(TARGET_CLASS, mixin));
    }

    @Test
    void gatingGuardCleanupAndMixinClassesNeverHardLinkScalingGuisOrGlStateManager() throws Exception {
        final String[] safeClasses = {
            LOADER_INTERNAL,
            GATE_INTERNAL,
            GUARD_INTERNAL,
            PLUGIN_INTERNAL,
            CLEANUP_INTERNAL,
            MIXIN_INTERNAL
        };
        for (final String internalName : safeClasses) {
            final String text = new String(readClassBytes(internalName), StandardCharsets.ISO_8859_1);
            assertFalse(text.contains("spazley/scalingguis"),
                internalName + " must not contain a hard class reference to ScalingGUIs");
            assertFalse(text.contains("dev/obscuria/tooltips"),
                internalName + " must not contain a hard class reference to Obscure Tooltips");
            assertFalse(text.contains("net/minecraft/client/renderer/GlStateManager"),
                internalName + " must not hard-link GlStateManager");
        }
        final String mixinText = new String(readClassBytes(MIXIN_INTERNAL), StandardCharsets.ISO_8859_1);
        assertTrue(mixinText.contains(TARGET_CLASS),
            "Mixin must target ScalingGUIs ClientEventHandler only through its string target name");
    }

    @Test
    void mixinConfigAndCompiledBytecodeMatchContract() throws Exception {
        assertEquals(List.of("appcompat.mixin.json"), new AppCompatLoadingPlugin().getMixinConfigs());
        final JsonObject early = readJsonResource("appcompat.mixin.json");
        assertFalse(early.toString().contains("scalingguis"),
            "Early appcompat.mixin.json must stay free of ScalingGUIs mixins");

        final JsonObject root = readJsonResource("appcompat.scalingguis.mixin.json");
        assertFalse(root.get("required").getAsBoolean(), "Optional ScalingGUIs config must set required=false");
        assertEquals("0.8", root.get("minVersion").getAsString());
        assertEquals("github.formlessdragon.appcompat.mixin.scalingguis", root.get("package").getAsString());
        assertEquals("github.formlessdragon.appcompat.mixin.scalingguis.ScalingGuisMixinPlugin",
            root.get("plugin").getAsString());
        assertFalse(root.has("refmap"),
            "Unobfuscated mod target must not require a Minecraft refmap");
        assertEquals(0, root.getAsJsonArray("mixins").size());
        assertEquals(0, root.getAsJsonArray("server").size());
        final JsonArray client = root.getAsJsonArray("client");
        assertEquals(1, client.size());
        assertEquals("MixinScalingGuisClientEventHandler", client.get(0).getAsString());

        final ClassNode node = readClassResource(MIXIN_INTERNAL);
        assertNotNull(findAnnotation(node.visibleAnnotations, node.invisibleAnnotations,
            "Lorg/spongepowered/asm/mixin/Pseudo;"), "Optional mod mixin must carry @Pseudo");
        final AnnotationNode mixinAnn = findAnnotation(node.visibleAnnotations, node.invisibleAnnotations,
            "Lorg/spongepowered/asm/mixin/Mixin;");
        assertNotNull(mixinAnn);
        final Map<String, Object> mixinValues = annotationValues(mixinAnn);
        assertEquals(Boolean.FALSE, mixinValues.get("remap"));
        assertEquals(List.of(TARGET_CLASS), mixinValues.get("targets"));

        final MethodNode preHook = findMethod(node, "appcompat$recordTooltipMatrixPush",
            "(Lnet/minecraftforge/client/event/RenderTooltipEvent$Pre;Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V");
        assertNotNull(preHook);
        assertInject(preHook, "onPreRenderTooltip(Lnet/minecraftforge/client/event/RenderTooltipEvent$Pre;)V",
            "RETURN", false);
        assertEquals(1, countCalls(preHook, GUARD_INTERNAL, "recordPush", "()I"));

        final MethodNode postHook = findMethod(node, "appcompat$guardTooltipMatrixPop",
            "(Lnet/minecraftforge/client/event/RenderTooltipEvent$PostText;Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V");
        assertNotNull(postHook);
        assertInject(postHook, "onPostRenderTooltip(Lnet/minecraftforge/client/event/RenderTooltipEvent$PostText;)V",
            "HEAD", true);
        assertEquals(1, countCalls(postHook, GUARD_INTERNAL, "consumePush", "()Z"));
        assertEquals(1, countCalls(postHook, "org/spongepowered/asm/mixin/injection/callback/CallbackInfo",
            "cancel", "()V"));

        final MethodNode tickHook = findMethod(node, "appcompat$resetTooltipMatrixOnClientTick",
            "(Lnet/minecraftforge/fml/common/gameevent/TickEvent$ClientTickEvent;Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V");
        assertNotNull(tickHook);
        assertInject(tickHook, "onClientTick(Lnet/minecraftforge/fml/common/gameevent/TickEvent$ClientTickEvent;)V",
            "HEAD", false);
        assertEquals(1, countCalls(tickHook, GUARD_INTERNAL, "reset", "()I"));
    }

    @Test
    void realScalingGuisAndObscureTooltipsJarsMatchObservedContract() throws Exception {
        final Path mods = Paths.get("..", "gtlite-minimal-test", "stage5", "full", "mods");
        final Path scalingGuisJar = mods.resolve("scalingguis-1.12.2-1.0.3.1.jar");
        final Path obscureTooltipsJar = mods.resolve("obscure_tooltips-forge-1.12.2-3.10.2.jar");
        assertTrue(Files.isRegularFile(scalingGuisJar), "Missing ScalingGUIs jar: " + scalingGuisJar.toAbsolutePath());
        assertTrue(Files.isRegularFile(obscureTooltipsJar),
            "Missing Obscure Tooltips jar: " + obscureTooltipsJar.toAbsolutePath());

        final ClassNode modMain = readJarClass(scalingGuisJar, "spazley/scalingguis/ScalingGUIs.class");
        final FieldNode modIdField = findField(modMain, "MODID", "Ljava/lang/String;");
        assertNotNull(modIdField);
        assertEquals(ScalingGuisMixinGate.MOD_ID, modIdField.value);

        final ClassNode handler = readJarClass(scalingGuisJar, "spazley/scalingguis/handlers/ClientEventHandler.class");
        final MethodNode pre = findMethod(handler, "onPreRenderTooltip",
            "(Lnet/minecraftforge/client/event/RenderTooltipEvent$Pre;)V");
        assertNotNull(pre);
        assertEquals(1, countCalls(pre, "net/minecraft/client/renderer/GlStateManager", "func_179094_E", "()V"),
            "ScalingGUIs onPreRenderTooltip must call GlStateManager.pushMatrix() once");

        final MethodNode post = findMethod(handler, "onPostRenderTooltip",
            "(Lnet/minecraftforge/client/event/RenderTooltipEvent$PostText;)V");
        assertNotNull(post);
        assertEquals(1, countCalls(post, "net/minecraft/client/renderer/GlStateManager", "func_179121_F", "()V"),
            "ScalingGUIs onPostRenderTooltip must call GlStateManager.popMatrix() once");

        final MethodNode tick = findMethod(handler, "onClientTick",
            "(Lnet/minecraftforge/fml/common/gameevent/TickEvent$ClientTickEvent;)V");
        assertNotNull(tick);

        // Verify Obscure Tooltips cancels Pre and posts PostText before its own Pose.popMatrix().
        final ClassNode otHandler = readJarClass(obscureTooltipsJar,
            "dev/obscuria/tooltips/client/TooltipEventHandler.class");
        final MethodNode otPre = findMethod(otHandler, "onRenderTooltipPre",
            "(Lnet/minecraftforge/client/event/RenderTooltipEvent$Pre;)V");
        assertNotNull(otPre);
        assertTrue(countCalls(otPre, "net/minecraftforge/client/event/RenderTooltipEvent$Pre", "setCanceled", "(Z)V") >= 1,
            "Obscure Tooltips onRenderTooltipPre must cancel RenderTooltipEvent.Pre");

        final ClassNode otRenderer = readJarClass(obscureTooltipsJar,
            "dev/obscuria/tooltips/client/TooltipRenderer.class");
        boolean foundPostTextBeforePop = false;
        for (final MethodNode method : otRenderer.methods) {
            int postTextIndex = -1;
            int popAfterPostTextIndex = -1;
            int idx = 0;
            for (final AbstractInsnNode insn : method.instructions.toArray()) {
                if (insn instanceof MethodInsnNode call) {
                    if ("net/minecraftforge/client/event/RenderTooltipEvent$PostText".equals(call.owner)
                        && "<init>".equals(call.name)) {
                        postTextIndex = idx;
                    }
                    if (postTextIndex >= 0
                        && "dev/obscuria/tooltips/client/render/Pose".equals(call.owner)
                        && "popMatrix".equals(call.name)
                        && "()V".equals(call.desc)) {
                        popAfterPostTextIndex = idx;
                    }
                }
                idx++;
            }
            if (postTextIndex >= 0 && popAfterPostTextIndex > postTextIndex) {
                foundPostTextBeforePop = true;
            }
        }
        assertTrue(foundPostTextBeforePop,
            "Obscure Tooltips TooltipRenderer must post RenderTooltipEvent.PostText before its own Pose.popMatrix()");
    }

    private static final class SimulatedMatrixStack {
        private int depth = 1;
        private int underflows = 0;

        void pushMatrix() {
            depth++;
        }

        void popMatrix() {
            if (depth <= 1) {
                underflows++;
                return;
            }
            depth--;
        }

        int depth() {
            return depth;
        }

        int underflowCount() {
            return underflows;
        }
    }

    private static void assertInject(final MethodNode method, final String expectedTarget,
                                     final String expectedAt, final boolean expectedCancellable) {
        final AnnotationNode inject = findAnnotation(method.visibleAnnotations, method.invisibleAnnotations,
            "Lorg/spongepowered/asm/mixin/injection/Inject;");
        assertNotNull(inject, "Missing @Inject on " + method.name);
        final Map<String, Object> values = annotationValues(inject);
        assertEquals(List.of(expectedTarget), values.get("method"));
        assertEquals(1, ((Integer) values.get("require")).intValue());
        assertEquals(Boolean.FALSE, values.get("remap"));
        if (expectedCancellable) {
            assertEquals(Boolean.TRUE, values.get("cancellable"));
        }
        final List<AnnotationNode> atList = annotationList(values.get("at"));
        assertEquals(1, atList.size());
        assertEquals(expectedAt, annotationValues(atList.get(0)).get("value"));
        assertTrue((method.access & Opcodes.ACC_STATIC) == 0,
            "Instance target method requires an instance handler: " + method.name);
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
        final ClassNode node = new ClassNode();
        new ClassReader(readClassBytes(internalName)).accept(node, 0);
        return node;
    }

    private static byte[] readClassBytes(final String internalName) throws IOException {
        try (InputStream in = ScalingGuisTooltipRegressionTest.class.getClassLoader()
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
                final ClassNode node = new ClassNode();
                new ClassReader(in.readAllBytes()).accept(node, 0);
                return node;
            }
        }
    }

    private static JsonObject readJsonResource(final String name) throws IOException {
        try (InputStream in = ScalingGuisTooltipRegressionTest.class.getClassLoader().getResourceAsStream(name)) {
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

    private static List<AnnotationNode> annotationList(final Object value) {
        final List<AnnotationNode> result = new ArrayList<>();
        if (value instanceof AnnotationNode single) {
            result.add(single);
        } else if (value instanceof List<?> list) {
            for (final Object item : list) {
                if (item instanceof AnnotationNode annotation) {
                    result.add(annotation);
                }
            }
        }
        return result;
    }
}
