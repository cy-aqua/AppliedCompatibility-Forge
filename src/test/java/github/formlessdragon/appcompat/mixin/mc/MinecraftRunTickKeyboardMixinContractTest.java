package github.formlessdragon.appcompat.mixin.mc;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import github.formlessdragon.appcompat.AppCompatEnderIoAeMixinLoader;
import github.formlessdragon.appcompat.AppCompatLoadingPlugin;
import github.formlessdragon.appcompat.MixinConfigPlugin;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Offline contract test for the early keyboard mixin that removes Minecraft's duplicate
 * {@code KeyBinding.onTick} call in {@code runTickKeyboard}.
 */
class MinecraftRunTickKeyboardMixinContractTest {

    private static final String MIXIN_INTERNAL =
        "github/formlessdragon/appcompat/mixins/mc/MixinMinecraftRunTickKeyboard";
    private static final String MIXIN_ANNOTATION = "Lorg/spongepowered/asm/mixin/Mixin;";
    private static final String UNIQUE_ANNOTATION = "Lorg/spongepowered/asm/mixin/Unique;";
    private static final String REDIRECT_ANNOTATION = "Lorg/spongepowered/asm/mixin/injection/Redirect;";
    private static final String INJECT_ANNOTATION = "Lorg/spongepowered/asm/mixin/injection/Inject;";
    private static final String AT_ANNOTATION = "Lorg/spongepowered/asm/mixin/injection/At;";
    private static final String ENTRY_SCREEN_FIELD = "appcompat$entryHasScreen";
    private static final String ON_TICK_NAMED = "Lnet/minecraft/client/settings/KeyBinding;onTick(I)V";
    private static final String ON_TICK_SRG = "Lnet/minecraft/client/settings/KeyBinding;func_74507_a(I)V";
    private static final String RUN_TICK_KEYBOARD_KEY = "runTickKeyboard()V";
    private static final String RUN_TICK_KEYBOARD_SRG = "Lnet/minecraft/client/Minecraft;func_184118_az()V";

    @Test
    void earlyConfigRegistersClientKeyboardMixinWithRefmap() throws Exception {
        assertEquals(List.of("appcompat.mixin.json"), new AppCompatLoadingPlugin().getMixinConfigs());

        final JsonObject root = readJsonResource("appcompat.mixin.json");
        assertEquals("github.formlessdragon.appcompat.mixins", root.get("package").getAsString());
        assertEquals("appcompat.refmap.json", root.get("refmap").getAsString());

        final JsonArray mixins = root.getAsJsonArray("mixins");
        assertEquals(5, mixins.size());
        final List<String> mixinNames = new ArrayList<>();
        for (int i = 0; i < mixins.size(); i++) {
            mixinNames.add(mixins.get(i).getAsString());
        }
        assertTrue(mixinNames.contains("mc.MixinCraftingHelper"));
        assertTrue(mixinNames.contains("mc.MixinGameRegistry"));
        assertTrue(mixinNames.contains("mc.MixinEncodedPatternItem"));
        assertTrue(mixinNames.contains("mc.MixinEntityVelocityGuard"));
        assertTrue(mixinNames.contains("mc.MixinCommandTimeGuard"));
        for (final String mixinName : mixinNames) {
            assertFalse(mixinName.startsWith("enderioae."),
                "EnderIO mixins must live in the late config, not the early appcompat.mixin.json");
        }
        final JsonArray client = root.getAsJsonArray("client");
        final List<String> clientNames = new ArrayList<>();
        for (int i = 0; i < client.size(); i++) {
            clientNames.add(client.get(i).getAsString());
        }
        assertTrue(clientNames.contains("mc.MixinMinecraftRunTickKeyboard"));

        assertTrue(
            new MixinConfigPlugin().shouldApplyMixin(
                "net.minecraft.client.Minecraft",
                "github.formlessdragon.appcompat.mixins.mc.MixinMinecraftRunTickKeyboard"
            ),
            "The early config plugin must not skip the keyboard mixin"
        );

        assertEquals(List.of("appcompat.enderioae.mixin.json"),
            new AppCompatEnderIoAeMixinLoader().getMixinConfigs());
        final JsonObject lateRoot = readJsonResource("appcompat.enderioae.mixin.json");
        assertEquals("github.formlessdragon.appcompat.mixins", lateRoot.get("package").getAsString());
        assertEquals("github.formlessdragon.appcompat.MixinConfigPlugin", lateRoot.get("plugin").getAsString());
        final JsonArray lateMixins = lateRoot.getAsJsonArray("mixins");
        assertEquals(4, lateMixins.size());
        final List<String> lateMixinNames = new ArrayList<>();
        for (int i = 0; i < lateMixins.size(); i++) {
            lateMixinNames.add(lateMixins.get(i).getAsString());
        }
        assertTrue(lateMixinNames.contains("enderioae.MixinAbstractConduit"));
        assertTrue(lateMixinNames.contains("enderioae.MixinMEConduit"));
        assertTrue(lateMixinNames.contains("enderioae.MixinMEConduitGrid"));
        assertTrue(lateMixinNames.contains("enderioae.MixinTileConduitBundle"));
        assertEquals(0, lateRoot.getAsJsonArray("client").size());
        assertEquals(0, lateRoot.getAsJsonArray("server").size());
    }

    @Test
    void compiledMixinRedirectsOnTickInsideRunTickKeyboardConditionally() throws Exception {
        final ClassNode node = readClassResource(MIXIN_INTERNAL);
        assertEquals(MIXIN_INTERNAL, node.name);

        final AnnotationNode mixinAnnotation = findAnnotation(node.invisibleAnnotations, node.visibleAnnotations, MIXIN_ANNOTATION);
        assertNotNull(mixinAnnotation, "@Mixin must target Minecraft");
        final Object mixinValue = annotationValues(mixinAnnotation).get("value");
        assertTrue(mixinValue instanceof List<?>, "@Mixin value must hold the target class");
        boolean targetsMinecraft = false;
        for (final Object entry : (List<?>) mixinValue) {
            if (entry instanceof Type type && "net/minecraft/client/Minecraft".equals(type.getInternalName())) {
                targetsMinecraft = true;
            }
        }
        assertTrue(targetsMinecraft, "@Mixin must target net.minecraft.client.Minecraft");

        MethodNode handler = null;
        int redirectCount = 0;
        for (final MethodNode method : node.methods) {
            final AnnotationNode redirect = findAnnotation(method.visibleAnnotations, method.invisibleAnnotations, REDIRECT_ANNOTATION);
            if (redirect == null) {
                continue;
            }
            redirectCount++;
            handler = method;
            final Map<String, Object> redirectValues = annotationValues(redirect);
            assertEquals(List.of(RUN_TICK_KEYBOARD_KEY), redirectValues.get("method"));
            assertEquals(1, ((Integer) redirectValues.get("require")).intValue());
            assertFalse(Boolean.FALSE.equals(redirectValues.get("remap")), "Redirect must keep remapping enabled");

            final List<AnnotationNode> atList = annotationList(redirectValues.get("at"));
            assertEquals(1, atList.size());
            final Map<String, Object> atValues = annotationValues(atList.get(0));
            assertEquals("INVOKE", atValues.get("value"));
            assertEquals(ON_TICK_NAMED, atValues.get("target"));
        }
        assertEquals(1, redirectCount, "Exactly one redirect may be added");
        assertNotNull(handler, "The redirect handler must exist");
        assertEquals("(I)V", handler.desc, "Static onTick(I) redirect handler takes only the key argument");

        final FieldNode entryField = findField(node, ENTRY_SCREEN_FIELD, "Z");
        assertNotNull(entryField, "Mixin must store the per-event entry screen sample in a unique field");
        assertNotNull(
            findAnnotation(entryField.invisibleAnnotations, entryField.visibleAnnotations, UNIQUE_ANNOTATION),
            "Entry screen field must be mixin-unique"
        );

        MethodNode capture = null;
        int injectCount = 0;
        for (final MethodNode method : node.methods) {
            final AnnotationNode inject = findAnnotation(method.visibleAnnotations, method.invisibleAnnotations, INJECT_ANNOTATION);
            if (inject == null) {
                continue;
            }
            injectCount++;
            capture = method;
            final Map<String, Object> injectValues = annotationValues(inject);
            assertEquals(List.of(RUN_TICK_KEYBOARD_KEY), injectValues.get("method"));
            assertEquals(1, ((Integer) injectValues.get("require")).intValue());
            final List<AnnotationNode> injectAtList = annotationList(injectValues.get("at"));
            assertEquals(1, injectAtList.size());
            final Map<String, Object> atValues = annotationValues(injectAtList.get(0));
            assertEquals("INVOKE", atValues.get("value"));
            assertEquals("Lorg/lwjgl/input/Keyboard;getEventKey()I", atValues.get("target"));
            assertEquals(0, ((Integer) atValues.get("ordinal")).intValue(), "Capture must target the first getEventKey call at loop entry");
            assertEquals("BEFORE", enumConstantName(atValues.get("shift")), "Capture must run before the key is computed");
            assertTrue(Boolean.FALSE.equals(atValues.get("remap")), "lwjgl Keyboard target must not be remapped");
        }
        assertEquals(1, injectCount, "Exactly one entry-screen capture injection may be added");
        assertNotNull(capture, "The entry-screen capture method must exist");
        assertEquals(
            "(Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V",
            capture.desc,
            "Mixin callback signature carries only CallbackInfo"
        );
        boolean captureGetsMinecraft = false;
        boolean captureReadsCurrentScreen = false;
        boolean captureStoresEntryField = false;
        for (final AbstractInsnNode instruction : capture.instructions.toArray()) {
            if (instruction instanceof MethodInsnNode call
                && "net/minecraft/client/Minecraft".equals(call.owner)
                && "getMinecraft".equals(call.name)
                && "()Lnet/minecraft/client/Minecraft;".equals(call.desc)) {
                captureGetsMinecraft = true;
            }
            if (instruction instanceof FieldInsnNode field) {
                if (field.getOpcode() == Opcodes.GETFIELD
                    && "net/minecraft/client/Minecraft".equals(field.owner)
                    && "currentScreen".equals(field.name)
                    && "Lnet/minecraft/client/gui/GuiScreen;".equals(field.desc)) {
                    captureReadsCurrentScreen = true;
                }
                if (field.getOpcode() == Opcodes.PUTFIELD
                    && MIXIN_INTERNAL.equals(field.owner)
                    && ENTRY_SCREEN_FIELD.equals(field.name)
                    && "Z".equals(field.desc)) {
                    captureStoresEntryField = true;
                }
            }
        }
        assertTrue(captureGetsMinecraft, "Capture must read the current Minecraft instance");
        assertTrue(captureReadsCurrentScreen, "Capture must sample Minecraft.currentScreen at event entry");
        assertTrue(captureStoresEntryField, "Capture must store currentScreen != null in the entry field");

        boolean readsEntryScreen = false;
        boolean handlerReadsCurrentScreen = false;
        boolean readsRawEventKey = false;
        boolean callsPolicy = false;
        boolean callsOnTick = false;
        boolean branchesAfterPolicy = false;
        boolean sawPolicy = false;
        for (final AbstractInsnNode instruction : handler.instructions.toArray()) {
            if (instruction instanceof FieldInsnNode field && field.getOpcode() == Opcodes.GETFIELD) {
                if (MIXIN_INTERNAL.equals(field.owner)
                    && ENTRY_SCREEN_FIELD.equals(field.name)
                    && "Z".equals(field.desc)) {
                    readsEntryScreen = true;
                }
                if ("net/minecraft/client/Minecraft".equals(field.owner)
                    && "currentScreen".equals(field.name)) {
                    handlerReadsCurrentScreen = true;
                }
            }
            if (instruction instanceof MethodInsnNode call) {
                if ("org/lwjgl/input/Keyboard".equals(call.owner)
                    && "getEventKey".equals(call.name)
                    && "()I".equals(call.desc)) {
                    readsRawEventKey = true;
                }
                if ("github/formlessdragon/appcompat/bridge/gtceu/KeyGuardPolicy".equals(call.owner)
                    && "shouldForwardRunTickOnTick".equals(call.name)
                    && "(ZI)Z".equals(call.desc)) {
                    callsPolicy = true;
                    sawPolicy = true;
                }
                if ("net/minecraft/client/settings/KeyBinding".equals(call.owner)
                    && "onTick".equals(call.name)
                    && "(I)V".equals(call.desc)) {
                    callsOnTick = true;
                }
            }
            if (sawPolicy && instruction instanceof JumpInsnNode) {
                branchesAfterPolicy = true;
            }
        }
        assertTrue(readsEntryScreen, "Redirect handler must use the event-entry screen sample");
        assertFalse(
            handlerReadsCurrentScreen,
            "Redirect handler must not read currentScreen at offset 271 after GUI callbacks or the Esc menu changed it"
        );
        assertTrue(readsRawEventKey, "Redirect must inspect raw Keyboard.getEventKey() for the char+256 case");
        assertTrue(callsPolicy, "Redirect must delegate the skip/forward decision to KeyGuardPolicy");
        assertTrue(callsOnTick, "Redirect must still forward KeyBinding.onTick when KeyGuardPolicy allows it");
        assertTrue(branchesAfterPolicy, "KeyBinding.onTick must be conditional on the KeyGuardPolicy result");
    }

    @Test
    void refmapMapsNamedTargetsToProductionSrgNames() throws Exception {
        final Path refmapPath = Path.of("build", "mixin", "appcompat.refmap.json");
        assertTrue(Files.isRegularFile(refmapPath), "The mixin AP must write build/mixin/appcompat.refmap.json: " + refmapPath);
        final JsonObject refmap;
        try (InputStream in = Files.newInputStream(refmapPath);
             InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            refmap = new JsonParser().parse(reader).getAsJsonObject();
        }

        final JsonObject mappings = refmap.getAsJsonObject("mappings").getAsJsonObject(MIXIN_INTERNAL);
        assertNotNull(mappings, "Refmap must contain the keyboard mixin");
        assertEquals(ON_TICK_SRG, mappings.get(ON_TICK_NAMED).getAsString());
        assertEquals(RUN_TICK_KEYBOARD_SRG, mappings.get(RUN_TICK_KEYBOARD_KEY).getAsString());
        assertEquals("Lnet/minecraft/client/Minecraft;func_184118_az()V", RUN_TICK_KEYBOARD_SRG);

        final JsonObject searge = refmap.getAsJsonObject("data").getAsJsonObject("searge").getAsJsonObject(MIXIN_INTERNAL);
        assertNotNull(searge, "Refmap must expose the searge environment mapping");
        assertEquals(ON_TICK_SRG, searge.get(ON_TICK_NAMED).getAsString());
        assertEquals(RUN_TICK_KEYBOARD_SRG, searge.get(RUN_TICK_KEYBOARD_KEY).getAsString());
    }

    @Test
    void minecraftKeyboardLoopContainsSingleOnTickCallAndRunTickContainsNone() throws Exception {
        final ClassNode minecraft = readClassResource("net/minecraft/client/Minecraft");
        final MethodNode keyboardLoop = findMethod(minecraft, "runTickKeyboard", "()V");
        assertNotNull(keyboardLoop, "Minecraft.runTickKeyboard()V must exist on the compile classpath");
        assertEquals(1, countOnTickCalls(keyboardLoop), "runTickKeyboard must contain exactly one KeyBinding.onTick call");

        boolean callsGetEventKey = false;
        boolean callsGetEventCharacter = false;
        boolean addsCharOffset = false;
        AbstractInsnNode previous = null;
        for (final AbstractInsnNode instruction : keyboardLoop.instructions.toArray()) {
            if (instruction instanceof MethodInsnNode call && "org/lwjgl/input/Keyboard".equals(call.owner)) {
                if ("getEventKey".equals(call.name) && "()I".equals(call.desc)) {
                    callsGetEventKey = true;
                }
                if ("getEventCharacter".equals(call.name) && "()C".equals(call.desc)) {
                    callsGetEventCharacter = true;
                }
            }
            if (instruction.getOpcode() == Opcodes.SIPUSH
                && instruction instanceof IntInsnNode push
                && push.operand == 256) {
                final AbstractInsnNode next = nextRealInstruction(keyboardLoop, instruction);
                addsCharOffset = next != null && next.getOpcode() == Opcodes.IADD;
            }
            if (instruction instanceof MethodInsnNode call
                && "net/minecraft/client/settings/KeyBinding".equals(call.owner)
                && "onTick".equals(call.name)
                && "(I)V".equals(call.desc)) {
                assertTrue(
                    previous instanceof VarInsnNode load
                        && load.getOpcode() == Opcodes.ILOAD
                        && load.var == 1,
                    "onTick must receive the local event key (character + 256 for zero raw key events)"
                );
            }
            if (instruction.getOpcode() >= 0) {
                previous = instruction;
            }
        }
        assertTrue(callsGetEventKey, "runTickKeyboard derives the key from Keyboard.getEventKey()");
        assertTrue(callsGetEventCharacter, "runTickKeyboard falls back to Keyboard.getEventCharacter() when raw key is zero");
        assertTrue(addsCharOffset, "runTickKeyboard adds 256 to the event character for zero raw key events");

        final MethodNode runTick = findMethod(minecraft, "runTick", "()V");
        assertNotNull(runTick, "Minecraft.runTick()V must exist on the compile classpath");
        assertEquals(
            0,
            countOnTickCalls(runTick),
            "runTick has no KeyBinding.onTick call, which is why the old lwjgl3ify redirect bound to runTick never applied"
        );
    }

    @Test
    void keyboardEventEntrySamplePrecedesGuiCallbackEscMenuAndOnTick() throws Exception {
        final ClassNode minecraft = readClassResource("net/minecraft/client/Minecraft");
        final MethodNode keyboardLoop = findMethod(minecraft, "runTickKeyboard", "()V");
        assertNotNull(keyboardLoop);

        int firstGetEventKeyIndex = -1;
        int getEventKeyStateIndex = -1;
        int handleKeyboardInputIndex = -1;
        int displayInGameMenuIndex = -1;
        int onTickIndex = -1;
        int realIndex = 0;
        for (final AbstractInsnNode instruction : keyboardLoop.instructions.toArray()) {
            if (instruction.getOpcode() < 0) {
                continue;
            }
            if (instruction instanceof MethodInsnNode call) {
                if ("org/lwjgl/input/Keyboard".equals(call.owner)
                    && "getEventKey".equals(call.name)
                    && "()I".equals(call.desc)
                    && firstGetEventKeyIndex < 0) {
                    firstGetEventKeyIndex = realIndex;
                }
                if ("org/lwjgl/input/Keyboard".equals(call.owner)
                    && "getEventKeyState".equals(call.name)
                    && "()Z".equals(call.desc)
                    && getEventKeyStateIndex < 0) {
                    getEventKeyStateIndex = realIndex;
                }
                if ("net/minecraft/client/gui/GuiScreen".equals(call.owner)
                    && "handleKeyboardInput".equals(call.name)
                    && "()V".equals(call.desc)) {
                    handleKeyboardInputIndex = realIndex;
                }
                if ("net/minecraft/client/Minecraft".equals(call.owner)
                    && "displayInGameMenu".equals(call.name)
                    && "()V".equals(call.desc)) {
                    displayInGameMenuIndex = realIndex;
                }
                if ("net/minecraft/client/settings/KeyBinding".equals(call.owner)
                    && "onTick".equals(call.name)
                    && "(I)V".equals(call.desc)) {
                    onTickIndex = realIndex;
                }
            }
            realIndex++;
        }
        assertTrue(firstGetEventKeyIndex >= 0, "Keyboard.getEventKey must be called in runTickKeyboard");
        assertTrue(handleKeyboardInputIndex > firstGetEventKeyIndex, "Entry sample (first getEventKey ordinal 0) must precede GuiScreen.handleKeyboardInput");
        assertTrue(getEventKeyStateIndex > handleKeyboardInputIndex, "Keyboard.getEventKeyState branch runs after the GUI callback at offset 144");
        assertTrue(displayInGameMenuIndex > getEventKeyStateIndex, "Esc menu opens at offset 190 after the GUI callback");
        assertTrue(onTickIndex > displayInGameMenuIndex, "KeyBinding.onTick at offset 271 runs after the Esc menu branch");
        assertTrue(onTickIndex > handleKeyboardInputIndex, "KeyBinding.onTick at offset 271 runs after the GUI callback");
    }

    @Test
    void lwjgl3ifyKeybindHandlerSkipsScreenAndNonPositiveKeyCodes() throws Exception {
        final ClassNode handlerClass = readClassResource(
            "me/eigenraven/lwjgl3ify/client/ClientProxy$McKeybindHandler"
        );
        final MethodNode onKeyEvent = findMethod(
            handlerClass,
            "onKeyEvent",
            "(Lme/eigenraven/lwjgl3ify/api/InputEvents$KeyEvent;)V"
        );
        assertNotNull(onKeyEvent, "McKeybindHandler.onKeyEvent must exist on the classpath");

        int screenReadIndex = -1;
        int keyCodeReadIndex = -1;
        int keyCodeSkipJumpIndex = -1;
        int onTickIndex = -1;
        int realIndex = 0;
        AbstractInsnNode previous = null;
        for (final AbstractInsnNode instruction : onKeyEvent.instructions.toArray()) {
            if (instruction.getOpcode() < 0) {
                continue;
            }
            if (instruction instanceof FieldInsnNode field && field.getOpcode() == Opcodes.GETFIELD) {
                if ("net/minecraft/client/Minecraft".equals(field.owner)
                    && ("currentScreen".equals(field.name) || "field_71462_r".equals(field.name))) {
                    screenReadIndex = realIndex;
                }
                if ("me/eigenraven/lwjgl3ify/api/InputEvents$KeyEvent".equals(field.owner)
                    && "lwjgl2KeyCode".equals(field.name)
                    && keyCodeReadIndex < 0) {
                    keyCodeReadIndex = realIndex;
                }
            }
            if (instruction instanceof JumpInsnNode jump
                && previous instanceof FieldInsnNode field
                && "me/eigenraven/lwjgl3ify/api/InputEvents$KeyEvent".equals(field.owner)
                && "lwjgl2KeyCode".equals(field.name)
                && keyCodeSkipJumpIndex < 0) {
                assertEquals(Opcodes.IFLE, jump.getOpcode(), "GFU skips key events whose lwjgl2KeyCode is <= 0");
                keyCodeSkipJumpIndex = realIndex;
            }
            if (instruction instanceof MethodInsnNode call
                && "net/minecraft/client/settings/KeyBinding".equals(call.owner)
                && "func_74507_a".equals(call.name)
                && "(I)V".equals(call.desc)) {
                onTickIndex = realIndex;
            }
            previous = instruction;
            realIndex++;
        }
        assertTrue(screenReadIndex >= 0, "GFU must inspect Minecraft.currentScreen");
        assertTrue(keyCodeReadIndex > screenReadIndex, "GFU checks currentScreen before the key code");
        assertTrue(keyCodeSkipJumpIndex > keyCodeReadIndex, "GFU skips non-positive key codes");
        assertTrue(onTickIndex > keyCodeSkipJumpIndex, "GFU calls onTick only after the screen and key code guards");
    }

    @Test
    void existingKeybindHandlerMixinIsRetainedInClientConfig() throws Exception {
        final JsonObject clientConfig = readJsonResource("appcompat.client.mixin.json");
        final JsonArray clientArray = clientConfig.getAsJsonArray("client");
        final List<String> clientMixins = new ArrayList<>();
        for (int i = 0; i < clientArray.size(); i++) {
            clientMixins.add(clientArray.get(i).getAsString());
        }
        assertTrue(clientMixins.contains("MixinMcKeybindHandler"), "The 7af2689 repeat guard mixin must stay registered");
        assertTrue(clientMixins.contains("MixinGTLiteMuiTextures"), "The existing client texture mixin must stay registered");

        final ClassNode handlerMixin = readClassResource(
            "github/formlessdragon/appcompat/mixin/client/MixinMcKeybindHandler"
        );
        boolean foundRepeatGuard = false;
        for (final MethodNode method : handlerMixin.methods) {
            final AnnotationNode redirect = findAnnotation(method.visibleAnnotations, method.invisibleAnnotations, REDIRECT_ANNOTATION);
            if (redirect == null) {
                continue;
            }
            final Map<String, Object> values = annotationValues(redirect);
            final List<AnnotationNode> atList = annotationList(values.get("at"));
            if (atList.size() != 1) {
                continue;
            }
            if (ON_TICK_SRG.equals(annotationValues(atList.get(0)).get("target"))) {
                foundRepeatGuard = true;
            }
        }
        assertTrue(foundRepeatGuard, "MixinMcKeybindHandler must keep redirecting KeyBinding.func_74507_a(I)V");
    }

    private static AbstractInsnNode nextRealInstruction(final MethodNode method, final AbstractInsnNode from) {
        AbstractInsnNode current = from.getNext();
        while (current != null && current.getOpcode() < 0) {
            current = current.getNext();
        }
        return current;
    }

    private static int countOnTickCalls(final MethodNode method) {
        int count = 0;
        for (final AbstractInsnNode instruction : method.instructions.toArray()) {
            if (instruction.getOpcode() != Opcodes.INVOKESTATIC) {
                continue;
            }
            if (!(instruction instanceof MethodInsnNode call)) {
                continue;
            }
            if ("net/minecraft/client/settings/KeyBinding".equals(call.owner)
                && "onTick".equals(call.name)
                && "(I)V".equals(call.desc)) {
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

    private static String enumConstantName(final Object value) {
        if (value instanceof String[] pair && pair.length == 2) {
            return pair[1];
        }
        return value == null ? null : String.valueOf(value);
    }

    private static AnnotationNode findAnnotation(
        final List<AnnotationNode> invisible,
        final List<AnnotationNode> visible,
        final String desc
    ) {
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

    @SuppressWarnings("unchecked")
    private static List<AnnotationNode> annotationList(final Object value) {
        if (value instanceof AnnotationNode annotation) {
            return List.of(annotation);
        }
        if (value instanceof List<?> list) {
            return (List<AnnotationNode>) list;
        }
        return List.of();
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
        try (InputStream in = MinecraftRunTickKeyboardMixinContractTest.class.getClassLoader()
            .getResourceAsStream(internalName + ".class")) {
            assertNotNull(in, "Missing class resource " + internalName);
            final ClassNode node = new ClassNode();
            new ClassReader(in).accept(node, 0);
            return node;
        }
    }

    private static JsonObject readJsonResource(final String name) throws IOException {
        try (InputStream in = MinecraftRunTickKeyboardMixinContractTest.class.getClassLoader().getResourceAsStream(name)) {
            assertNotNull(in, "Missing resource " + name);
            return new JsonParser().parse(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
