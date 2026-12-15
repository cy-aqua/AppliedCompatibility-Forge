package github.formlessdragon.appcompat.mixin.mc;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import github.formlessdragon.appcompat.AppCompatLoadingPlugin;
import github.formlessdragon.appcompat.MixinConfigPlugin;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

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
    private static final String REDIRECT_ANNOTATION = "Lorg/spongepowered/asm/mixin/injection/Redirect;";
    private static final String AT_ANNOTATION = "Lorg/spongepowered/asm/mixin/injection/At;";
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
        assertEquals(3, mixins.size());
        final JsonArray client = root.getAsJsonArray("client");
        assertEquals(1, client.size());
        assertEquals("mc.MixinMinecraftRunTickKeyboard", client.get(0).getAsString());

        assertTrue(
            new MixinConfigPlugin().shouldApplyMixin(
                "net.minecraft.client.Minecraft",
                "github.formlessdragon.appcompat.mixins.mc.MixinMinecraftRunTickKeyboard"
            ),
            "The early config plugin must not skip the keyboard mixin"
        );
    }

    @Test
    void compiledMixinRedirectsOnTickInsideRunTickKeyboardWithEmptyBody() throws Exception {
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
        int realInstructions = 0;
        for (final AbstractInsnNode instruction : handler.instructions.toArray()) {
            if (instruction.getOpcode() < 0) {
                continue;
            }
            assertEquals(Opcodes.RETURN, instruction.getOpcode(), "Redirect handler must be empty");
            realInstructions++;
        }
        assertEquals(1, realInstructions, "Redirect handler must contain only a single return");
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

        final MethodNode runTick = findMethod(minecraft, "runTick", "()V");
        assertNotNull(runTick, "Minecraft.runTick()V must exist on the compile classpath");
        assertEquals(
            0,
            countOnTickCalls(runTick),
            "runTick has no KeyBinding.onTick call, which is why the old lwjgl3ify redirect bound to runTick never applied"
        );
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
