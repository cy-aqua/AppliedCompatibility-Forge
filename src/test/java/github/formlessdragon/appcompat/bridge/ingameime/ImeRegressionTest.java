package github.formlessdragon.appcompat.bridge.ingameime;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import github.formlessdragon.appcompat.AppCompatIngameImeMixinLoader;
import github.formlessdragon.appcompat.AppCompatLoadingPlugin;
import github.formlessdragon.appcompat.mixin.ingameime.IngameImeMixinPlugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.net.URL;
import java.net.URLClassLoader;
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
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Offline pure-logic and bytecode contract regression tests for the optional IngameIME 1.0.2
 * SDL3 Win32 HWND bridge.
 */
class ImeRegressionTest {

    private static final String MIXIN_INTERNAL =
        "github/formlessdragon/appcompat/mixin/ingameime/MixinIngameImeInternal";
    private static final String BRIDGE_INTERNAL =
        "github/formlessdragon/appcompat/bridge/ingameime/IngameImeHwndBridge";
    private static final String GATE_INTERNAL =
        "github/formlessdragon/appcompat/bridge/ingameime/IngameImeMixinGate";
    private static final String PLUGIN_INTERNAL =
        "github/formlessdragon/appcompat/mixin/ingameime/IngameImeMixinPlugin";
    private static final String LOADER_INTERNAL =
        "github/formlessdragon/appcompat/AppCompatIngameImeMixinLoader";
    private static final String INGAMEIME_INTERNAL_TARGET = "com.dhj.ingameime.Internal";

    @AfterEach
    void resetGateOverrides() {
        ImeThreadBridge.clearCallbacks();
        IngameImeMixinGate.setModLoadedSupplierForTesting(null);
        IngameImeMixinGate.setClientSideSupplierForTesting(null);
    }

    @Test
    void hwndBridgePreservesOriginalAndFallsBackThroughProvidersInOrder() {
        final List<String> events = new ArrayList<>();
        final long original = 0x1234ABCDL;
        final long fromSdl = 0x5678EF01L;
        final IngameImeHwndBridge.WindowPointerProvider[] providers = {
            () -> {
                events.add("zero");
                return 0L;
            },
            () -> {
                events.add("bad-window");
                return 0x11110000L;
            },
            () -> {
                events.add("good-window");
                return 0x22220000L;
            },
            () -> {
                events.add("unused");
                return 0x33330000L;
            }
        };
        final IngameImeHwndBridge.Win32HwndLookup lookup = sdlWindow -> {
            events.add("lookup:" + Long.toHexString(sdlWindow));
            return sdlWindow == 0x22220000L ? fromSdl : 0L;
        };

        assertEquals(original,
            IngameImeHwndBridge.resolveWin32Hwnd(original, providers, lookup),
            "A non-zero original HWND must be preserved without consulting SDL");
        assertTrue(events.isEmpty(), "No SDL provider may run when the original HWND is non-zero");

        assertEquals(fromSdl, IngameImeHwndBridge.resolveWin32Hwnd(0L, providers, lookup));
        assertEquals(
            List.of("zero", "bad-window", "lookup:11110000", "good-window", "lookup:22220000"),
            events,
            "Providers must be tried in order until a non-zero HWND is resolved"
        );

        assertEquals(0L, IngameImeHwndBridge.resolveSdlWin32Hwnd(providers, sdlWindow -> 0L),
            "A failed lookup must continue to later providers and then return 0");
        assertEquals(0L, IngameImeHwndBridge.resolveSdlWin32Hwnd(new IngameImeHwndBridge.WindowPointerProvider[] { null },
            sdlWindow -> 0L));
    }

    @Test
    void hwndBridgeSkipsThrowingProvidersAndLookupsWithoutEscaping() {
        final IngameImeHwndBridge.WindowPointerProvider[] providers = {
            () -> {
                throw new IllegalStateException("missing Display");
            },
            () -> 0xAA00L,
            () -> 0xBB00L
        };
        final IngameImeHwndBridge.Win32HwndLookup lookup = sdlWindow -> {
            if (sdlWindow == 0xAA00L) {
                throw new UnsatisfiedLinkError("missing SDL3 native");
            }
            return 0xCC00L;
        };
        assertEquals(0xCC00L, IngameImeHwndBridge.resolveSdlWin32Hwnd(providers, lookup));
        assertEquals(0L, IngameImeHwndBridge.resolveSdlWin32Hwnd(providers,
            sdlWindow -> {
                throw new NoClassDefFoundError("org/lwjgl/sdl/SDLVideo");
            }));
    }

    @Test
    void sdlPropertyLookupUsesWindowPropertiesAndWin32HwndPointerProperty() {
        final List<String> calls = new ArrayList<>();
        final IngameImeHwndBridge.SdlWindowProperties access = new IngameImeHwndBridge.SdlWindowProperties() {
            @Override
            public int getWindowProperties(final long sdlWindow) {
                calls.add("props:" + Long.toHexString(sdlWindow));
                return 0x77;
            }

            @Override
            public long getPointerProperty(final int properties, final String name, final long defaultValue) {
                calls.add("pointer:" + properties + ":" + name + ":" + defaultValue);
                return 0x0000000000ABCDEFL;
            }
        };
        assertEquals(0x0000000000ABCDEFL, IngameImeHwndBridge.lookupWin32Hwnd(0x22220000L, access));
        assertEquals(List.of("props:22220000", "pointer:119:SDL.window.win32.hwnd:0"), calls);

        final IngameImeHwndBridge.SdlWindowProperties zeroProperties = new IngameImeHwndBridge.SdlWindowProperties() {
            @Override
            public int getWindowProperties(final long sdlWindow) {
                return 0;
            }

            @Override
            public long getPointerProperty(final int properties, final String name, final long defaultValue) {
                throw new AssertionError("Property lookup must not run when SDL_GetWindowProperties returns 0");
            }
        };
        assertEquals(0L, IngameImeHwndBridge.lookupWin32Hwnd(0x22220000L, zeroProperties));
        assertEquals(0L, IngameImeHwndBridge.lookupWin32Hwnd(0L, access));

        final IngameImeHwndBridge.SdlWindowProperties missingProperty = new IngameImeHwndBridge.SdlWindowProperties() {
            @Override
            public int getWindowProperties(final long sdlWindow) {
                return 5;
            }

            @Override
            public long getPointerProperty(final int properties, final String name, final long defaultValue) {
                return 0L;
            }
        };
        assertEquals(0L, IngameImeHwndBridge.lookupWin32Hwnd(0x22220000L, missingProperty));

        final IngameImeHwndBridge.SdlWindowProperties throwing = new IngameImeHwndBridge.SdlWindowProperties() {
            @Override
            public int getWindowProperties(final long sdlWindow) {
                throw new UnsatisfiedLinkError("missing SDL3");
            }

            @Override
            public long getPointerProperty(final int properties, final String name, final long defaultValue) {
                throw new AssertionError("Must not reach pointer property after failure");
            }
        };
        assertEquals(0L, IngameImeHwndBridge.lookupWin32Hwnd(0x22220000L, throwing));
    }

    @Test
    void defaultBridgeDegradesSafelyWithoutSdlWindowOrNatives() {
        assertEquals(0L, IngameImeHwndBridge.resolveSdlWin32Hwnd(),
            "Without a live SDL3 window the bridge must return 0 without throwing");
        assertEquals(0x99L, IngameImeHwndBridge.resolveWin32Hwnd(0x99L),
            "The public fallback must also preserve a non-zero original handle");
        assertEquals(3, IngameImeHwndBridge.defaultWindowPointerProviders().length,
            "Bridge must try Display.getWindow(), Display.sdlWindow, and SDL_GL_GetCurrentWindow()");
    }

    @Test
    void bridgeAndGatingClassesNeverLinkIngameImeSdlOrLwjglClasses() throws Exception {
        final String[] safeClasses = {
            LOADER_INTERNAL,
            GATE_INTERNAL,
            PLUGIN_INTERNAL,
            MIXIN_INTERNAL,
            BRIDGE_INTERNAL,
            BRIDGE_INTERNAL.replace("IngameImeHwndBridge", "ImeThreadBridge"),
            BRIDGE_INTERNAL.replace("IngameImeHwndBridge", "ImeTextBridge"),
            MIXIN_INTERNAL.replace("MixinIngameImeInternal", "MixinAbstractControl"),
            MIXIN_INTERNAL.replace("MixinIngameImeInternal", "MixinRustImeLibrary")
        };
        for (final String internalName : safeClasses) {
            final String text = new String(readClassBytes(internalName), StandardCharsets.ISO_8859_1);
            assertFalse(text.contains("com/dhj/ingameime"),
                internalName + " must not contain a class reference to IngameIME");
            assertFalse(text.contains("org/lwjgl/sdl"),
                internalName + " must not contain a class reference to SDL");
            assertFalse(text.contains("org/lwjglx"),
                internalName + " must not contain a class reference to lwjgl3ify");
        }
        final String mixinText = new String(readClassBytes(MIXIN_INTERNAL), StandardCharsets.ISO_8859_1);
        assertTrue(mixinText.contains(INGAMEIME_INTERNAL_TARGET),
            "The mixin must target IngameIME only through its string target name");
    }

    @Test
    void lateLoaderAndPluginGateOnClientSideAndIngameImePresence() {
        final AppCompatIngameImeMixinLoader loader = new AppCompatIngameImeMixinLoader();
        final IngameImeMixinPlugin plugin = new IngameImeMixinPlugin();
        final String config = AppCompatIngameImeMixinLoader.MIXIN_CONFIG;
        final String mixin = "github.formlessdragon.appcompat.mixin.ingameime.MixinIngameImeInternal";
        final String target = INGAMEIME_INTERNAL_TARGET;

        assertEquals(List.of("appcompat.ingameime.mixin.json"), loader.getMixinConfigs());

        // IngameIME absent on client: never queue or apply.
        IngameImeMixinGate.setClientSideSupplierForTesting(() -> true);
        IngameImeMixinGate.setModLoadedSupplierForTesting(() -> false);
        assertTrue(IngameImeMixinGate.isClientSide());
        assertFalse(IngameImeMixinGate.isIngameImeLoaded());
        assertFalse(IngameImeMixinGate.shouldQueue());
        assertFalse(loader.shouldMixinConfigQueue(config));
        assertFalse(plugin.shouldApplyMixin(target, mixin));

        // Dedicated server with IngameIME present: never queue or apply.
        IngameImeMixinGate.setClientSideSupplierForTesting(() -> false);
        IngameImeMixinGate.setModLoadedSupplierForTesting(() -> true);
        assertFalse(IngameImeMixinGate.shouldQueue());
        assertFalse(loader.shouldMixinConfigQueue(config));
        assertFalse(plugin.shouldApplyMixin(target, mixin));

        // Client with IngameIME present: queue the exact config and apply.
        IngameImeMixinGate.setClientSideSupplierForTesting(() -> true);
        IngameImeMixinGate.setModLoadedSupplierForTesting(() -> true);
        assertTrue(IngameImeMixinGate.shouldQueue());
        assertTrue(loader.shouldMixinConfigQueue(config));
        assertFalse(loader.shouldMixinConfigQueue("appcompat.client.mixin.json"));
        assertTrue(plugin.shouldApplyMixin(target, mixin));

        // Throwing probes degrade to false instead of crashing mixin discovery.
        IngameImeMixinGate.setClientSideSupplierForTesting(() -> {
            throw new IllegalStateException("no Forge side");
        });
        IngameImeMixinGate.setModLoadedSupplierForTesting(() -> {
            throw new IllegalStateException("no mod table");
        });
        assertFalse(IngameImeMixinGate.shouldQueue());
        assertFalse(loader.shouldMixinConfigQueue(config));
        assertFalse(plugin.shouldApplyMixin(target, mixin));

        // Outside a Forge game launch the default probes must return false without throwing.
        IngameImeMixinGate.setClientSideSupplierForTesting(null);
        IngameImeMixinGate.setModLoadedSupplierForTesting(null);
        assertFalse(IngameImeMixinGate.shouldQueue());
        assertFalse(loader.shouldMixinConfigQueue(config));
    }

    @Test
    void mixinConfigIsOptionalClientOnlyAndNotRegisteredInEarlyConfig() throws Exception {
        assertEquals(List.of("appcompat.mixin.json"), new AppCompatLoadingPlugin().getMixinConfigs());
        final JsonObject early = readJsonResource("appcompat.mixin.json");
        assertFalse(early.toString().contains("ingameime"),
            "The early appcompat.mixin.json must stay free of IngameIME mixins");

        final JsonObject root = readJsonResource("appcompat.ingameime.mixin.json");
        assertFalse(root.get("required").getAsBoolean(), "Optional IngameIME config must set required=false");
        assertEquals("0.8", root.get("minVersion").getAsString());
        assertEquals("github.formlessdragon.appcompat.mixin.ingameime", root.get("package").getAsString());
        assertEquals(
            "github.formlessdragon.appcompat.mixin.ingameime.IngameImeMixinPlugin",
            root.get("plugin").getAsString()
        );
        assertFalse(root.has("refmap"),
            "The bridge targets an unobfuscated mod class and must not require a Minecraft refmap");
        assertEquals(0, root.getAsJsonArray("mixins").size());
        assertEquals(0, root.getAsJsonArray("server").size());
        final JsonArray client = root.getAsJsonArray("client");
        assertEquals(3, client.size());
        assertEquals("MixinIngameImeInternal", client.get(0).getAsString());
        assertEquals("MixinRustImeLibrary", client.get(1).getAsString());
        assertEquals("MixinAbstractControl", client.get(2).getAsString());
    }

    @Test
    void compiledMixinTargetsGetWindowHandleAtReturnAndPreservesNonZeroResult() throws Exception {
        final ClassNode node = readClassResource(MIXIN_INTERNAL);
        assertEquals(MIXIN_INTERNAL, node.name);

        final AnnotationNode mixin = findAnnotation(node.visibleAnnotations, node.invisibleAnnotations,
            "Lorg/spongepowered/asm/mixin/Mixin;");
        assertNotNull(mixin, "Mixin must carry @Mixin");
        final Map<String, Object> mixinValues = annotationValues(mixin);
        assertEquals(Boolean.FALSE, mixinValues.get("remap"), "Non-Minecraft mod target must not be remapped");
        final Object targets = mixinValues.get("targets");
        assertTrue(targets instanceof List<?>, "@Mixin targets must be a list of class name strings");
        assertEquals(List.of(INGAMEIME_INTERNAL_TARGET), targets);

        MethodNode handler = null;
        int injectCount = 0;
        for (final MethodNode method : node.methods) {
            final AnnotationNode inject = findAnnotation(method.visibleAnnotations, method.invisibleAnnotations,
                "Lorg/spongepowered/asm/mixin/injection/Inject;");
            if (inject == null || !method.name.equals("appcompat$resolveSdlWin32Hwnd")) {
                continue;
            }
            injectCount++;
            handler = method;
            final Map<String, Object> values = annotationValues(inject);
            final Object methodValue = values.get("method");
            if (methodValue instanceof String methodName) {
                assertEquals("getWindowHandle", methodName);
            } else {
                assertEquals(List.of("getWindowHandle"), methodValue);
            }
            assertEquals(1, ((Integer) values.get("require")).intValue(), "Bridge injection must fail loudly if absent");
            assertEquals(Boolean.TRUE, values.get("cancellable"));
            assertEquals(Boolean.FALSE, values.get("remap"));
            final List<AnnotationNode> atList = annotationList(values.get("at"));
            assertEquals(1, atList.size());
            final Map<String, Object> atValues = annotationValues(atList.get(0));
            assertEquals("RETURN", atValues.get("value"));
        }
        assertEquals(1, injectCount, "Exactly one getWindowHandle injection may be added");
        assertNotNull(handler);
        assertEquals(
            "(Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;)V",
            handler.desc
        );
        assertTrue((handler.access & Opcodes.ACC_STATIC) != 0, "Static target method requires a static handler");

        int getReturnValueIndex = -1;
        int jumpAfterReturnCheckIndex = -1;
        int bridgeCallIndex = -1;
        int boxIndex = -1;
        int setReturnValueIndex = -1;
        boolean comparedWithZero = false;
        int realIndex = 0;
        for (final AbstractInsnNode instruction : handler.instructions.toArray()) {
            if (instruction.getOpcode() < 0) {
                continue;
            }
            if (instruction instanceof MethodInsnNode call) {
                if ("org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable".equals(call.owner)
                    && "getReturnValueJ".equals(call.name)
                    && "()J".equals(call.desc)) {
                    getReturnValueIndex = realIndex;
                }
                if (BRIDGE_INTERNAL.equals(call.owner)
                    && "resolveSdlWin32Hwnd".equals(call.name)
                    && "()J".equals(call.desc)) {
                    bridgeCallIndex = realIndex;
                }
                if ("java/lang/Long".equals(call.owner)
                    && "valueOf".equals(call.name)
                    && "(J)Ljava/lang/Long;".equals(call.desc)) {
                    boxIndex = realIndex;
                }
                if ("org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable".equals(call.owner)
                    && "setReturnValue".equals(call.name)
                    && "(Ljava/lang/Object;)V".equals(call.desc)) {
                    setReturnValueIndex = realIndex;
                }
            }
            if (instruction.getOpcode() == Opcodes.LCONST_0) {
                comparedWithZero = true;
            }
            if (instruction instanceof JumpInsnNode && getReturnValueIndex >= 0 && bridgeCallIndex < 0
                && jumpAfterReturnCheckIndex < 0) {
                jumpAfterReturnCheckIndex = realIndex;
            }
            realIndex++;
        }
        assertTrue(getReturnValueIndex >= 0, "Handler must read the original long return value");
        assertTrue(comparedWithZero, "Handler must compare the original return value with 0");
        assertTrue(jumpAfterReturnCheckIndex > getReturnValueIndex,
            "Handler must early-return when the original HWND is non-zero");
        assertTrue(bridgeCallIndex > jumpAfterReturnCheckIndex,
            "SDL bridge must only be called after the original HWND was found to be zero");
        assertTrue(boxIndex > bridgeCallIndex, "Bridge result must be boxed for setReturnValue");
        assertTrue(setReturnValueIndex > boxIndex, "Handler must overwrite the return value with the SDL HWND");

        boolean referencesDirectSdl = false;
        for (final AbstractInsnNode instruction : handler.instructions.toArray()) {
            if (instruction instanceof TypeInsnNode type
                && (type.desc.contains("lwjgl") || type.desc.contains("com/dhj/ingameime"))) {
                referencesDirectSdl = true;
            }
            if (instruction instanceof MethodInsnNode call
                && (call.owner.contains("lwjgl") || call.owner.contains("com/dhj/ingameime"))) {
                referencesDirectSdl = true;
            }
        }
        assertFalse(referencesDirectSdl, "Mixin handler must call only the isolated bridge class");
    }

    @Test
    void sdl343Lwjgl3ifyAndIngameImeJarsMatchBridgeContract() throws Exception {
        final Path sdlJar = Paths.get("..", "gtlite-minimal-test", "libraries", "lwjgl-sdl-3.4.3.jar");
        final Path lwjgl3ifyJar = Paths.get("..", "gamefixerupper-7abe7d9.dirty.jar");
        final Path ingameImeJar = Paths.get("..", "gtlite-minimal-test", "stage5", "full", "mods",
            "ingameime-1.0.2.jar");
        assertTrue(Files.isRegularFile(sdlJar), "Missing lwjgl-sdl 3.4.3 test contract jar: " + sdlJar.toAbsolutePath());
        assertTrue(Files.isRegularFile(lwjgl3ifyJar), "Missing lwjgl3ify jar: " + lwjgl3ifyJar.toAbsolutePath());
        assertTrue(Files.isRegularFile(ingameImeJar), "Missing IngameIME 1.0.2 jar: " + ingameImeJar.toAbsolutePath());

        final ClassNode sdlVideo = readJarClass(sdlJar, "org/lwjgl/sdl/SDLVideo.class");
        final FieldNode hwndProperty = findField(sdlVideo, "SDL_PROP_WINDOW_WIN32_HWND_POINTER", "Ljava/lang/String;");
        assertNotNull(hwndProperty, "SDLVideo must expose SDL_PROP_WINDOW_WIN32_HWND_POINTER");
        assertEquals("SDL.window.win32.hwnd", hwndProperty.value);
        assertEquals("SDL.window.win32.hwnd", IngameImeHwndBridge.SDL_WINDOW_WIN32_HWND_PROPERTY);
        final MethodNode getWindowProperties = findMethod(sdlVideo, "SDL_GetWindowProperties", "(J)I");
        assertNotNull(getWindowProperties, "SDLVideo.SDL_GetWindowProperties(long) must return int");
        assertEquals(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, getWindowProperties.access);
        final MethodNode getCurrentWindow = findMethod(sdlVideo, "SDL_GL_GetCurrentWindow", "()J");
        assertNotNull(getCurrentWindow, "SDLVideo.SDL_GL_GetCurrentWindow() must return long");
        assertEquals(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, getCurrentWindow.access);
        assertEquals("org.lwjgl.sdl.SDLVideo", IngameImeHwndBridge.SDL_VIDEO_CLASS);

        final ClassNode sdlProperties = readJarClass(sdlJar, "org/lwjgl/sdl/SDLProperties.class");
        final MethodNode getPointerProperty = findMethod(sdlProperties, "SDL_GetPointerProperty",
            "(ILjava/lang/CharSequence;J)J");
        assertNotNull(getPointerProperty,
            "SDLProperties.SDL_GetPointerProperty(int, CharSequence, long) must return long");
        assertEquals(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, getPointerProperty.access);
        assertEquals("org.lwjgl.sdl.SDLProperties", IngameImeHwndBridge.SDL_PROPERTIES_CLASS);

        final ClassNode display = readJarClass(lwjgl3ifyJar, "org/lwjglx/opengl/Display.class");
        final MethodNode displayGetWindow = findMethod(display, "getWindow", "()J");
        assertNotNull(displayGetWindow, "lwjgl3ify Display.getWindow() must return the SDL_Window* long");
        assertEquals(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, displayGetWindow.access);
        final FieldNode sdlWindowField = findField(display, "sdlWindow", "J");
        assertNotNull(sdlWindowField, "lwjgl3ify Display.sdlWindow field must hold the SDL_Window* long");
        assertTrue((sdlWindowField.access & Opcodes.ACC_PUBLIC) != 0);
        assertTrue((sdlWindowField.access & Opcodes.ACC_STATIC) != 0);
        assertEquals("org.lwjglx.opengl.Display", IngameImeHwndBridge.LWJGL3IFY_DISPLAY_CLASS);

        final ClassNode internal = readJarClass(ingameImeJar, "com/dhj/ingameime/Internal.class");
        final MethodNode getWindowHandle = findMethod(internal, "getWindowHandle", "()J");
        assertNotNull(getWindowHandle, "IngameIME Internal.getWindowHandle()J must exist as the mixin target");
        assertEquals(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, getWindowHandle.access,
            "getWindowHandle must be private static ()J as declared by IngameIME 1.0.2");
        assertTrue(countCalls(getWindowHandle, "com/dhj/ingameime/Internal", "getWindowHandle_LWJGL3", "()J") == 1,
            "Original getWindowHandle must still consult the LWJGL3/GLFW path");
        assertTrue(countCalls(getWindowHandle, "com/dhj/ingameime/Internal", "getWindowHandle_LWJGL2", "()J") == 1,
            "Original getWindowHandle must still consult the LWJGL2 path");
        final MethodNode createInputCtx = findMethod(internal, "createInputCtx", "()V");
        assertNotNull(createInputCtx, "IngameIME Internal.createInputCtx()V must exist");
        assertEquals(1, countCalls(createInputCtx, "com/dhj/ingameime/Internal", "getWindowHandle", "()J"),
            "createInputCtx must be the single caller of getWindowHandle");
    }

    @Test
    void realJarsMatchThreadAndCallbackContracts() throws Exception {
        final Path mods = Paths.get("../gtlite-minimal-test/stage5/full/mods");
        final Path ime = mods.resolve("ingameime-1.0.2.jar");
        final Path game = mods.resolve("gamefixerupper-7abe7d9.dirty.jar");
        final ClassNode exec = readJarClass(game, "me/eigenraven/lwjgl3ify/client/MainThreadExec.class");
        assertNotNull(findMethod(exec, "isMainThread", "()Z"));
        final MethodNode run = findMethod(exec, "runOnMainThread",
            "(Ljava/util/concurrent/Callable;)Ljava/lang/Object;");
        assertNotNull(run);
        assertEquals(1, countCalls(run, exec.name, "isMainThread", "()Z"));
        final ClassNode marker = readClassResource(MIXIN_INTERNAL.replace("MixinIngameImeInternal", "MixinRustImeLibrary"));
        final AnnotationNode mixin = findAnnotation(marker.visibleAnnotations, marker.invisibleAnnotations,
            "Lorg/spongepowered/asm/mixin/Mixin;");
        assertEquals(List.of("com.dhj.ingameime.rust.RustImeLibrary"), annotationValues(mixin).get("targets"));
        verifyDispatchSites(readJarClass(ime, "com/dhj/ingameime/rust/RustImeLibrary.class"), 20);
        final ClassNode internal = readJarClass(ime, "com/dhj/ingameime/Internal.class");
        verifyDispatchSites(internal, 8);
        final ClassNode proxy = readJarClass(ime, "com/dhj/ingameime/ClientProxy.class");
        final MethodNode tick = findMethod(proxy, "onClientTick",
            "(Lnet/minecraftforge/fml/common/gameevent/TickEvent$ClientTickEvent;)V");
        assertEquals(1, countCalls(tick, internal.name, "pollLinuxEvents", "()V"));
        verifyCallbackHook(internal, "drainCallbacks", "pollLinuxEvents", "HEAD");
        verifyCallbackHook(internal, "clearCallbacks", "destroyInputCtx", "RETURN");
    }

    @Test
    void wrapsAllThreeSyntheticKeyCallsInTheRealImeJar() throws Exception {
        final Path ime = Paths.get("../gtlite-minimal-test/stage5/full/mods/ingameime-1.0.2.jar");
        final ClassNode control = readJarClass(ime, "com/dhj/ingameime/control/AbstractControl.class");
        new IngameImeMixinPlugin().postApply(control.name.replace('/', '.'), control, "", null);
        int count = 0;
        for (final MethodNode method : control.methods) {
            for (final AbstractInsnNode insn : method.instructions.toArray()) {
                if (insn instanceof InvokeDynamicInsnNode indy
                    && indy.bsm.getOwner().equals(ImeTextBridge.class.getName().replace('.', '/'))) {
                    assertEquals("writeCurrentScreenText", method.name);
                    assertEquals("callKeyTyped", indy.name);
                    assertEquals("(Lcom/dhj/ingameime/mixins/vanilla/AccessorGuiScreen;CI)V", indy.desc);
                    count++;
                }
            }
        }
        assertEquals(3, count);
    }

    public interface TestScreen {
        void callKeyTyped(char character, int key) throws IOException;
    }

    private static MethodHandle screenCall(final Class<?> caller) throws ReflectiveOperationException {
        return ImeTextBridge.bootstrap(MethodHandles.publicLookup().in(caller), "callKeyTyped",
            MethodType.methodType(void.class, TestScreen.class, char.class, int.class)).dynamicInvoker();
    }

    @Test
    void realTextBufferIsScopedToOneCharacterEvenWhenScreenThrows() throws Throwable {
        final URL game = Paths.get("../gtlite-minimal-test/stage5/full/mods/gamefixerupper-7abe7d9.dirty.jar")
            .toUri().toURL();
        try (URLClassLoader loader = new URLClassLoader(new URL[] {game}, ClassLoader.getPlatformClassLoader())) {
            final Class<?> handler = loader.loadClass("me.eigenraven.lwjgl3ify.client.TextFieldHandler");
            final StringBuilder buffer = (StringBuilder) handler.getField("textBuffer").get(null);
            buffer.append("pending");
            final MethodHandle call = screenCall(handler);
            final StringBuilder written = new StringBuilder();
            final TestScreen screen = (character, key) -> {
                assertEquals(0, key);
                assertEquals(String.valueOf(character), buffer.toString());
                written.append(buffer);
                buffer.setLength(0);
                if (character == 'x') {
                    throw new IOException("screen");
                }
            };
            call.invokeExact(screen, '中', 0);
            assertEquals("pending", buffer.toString());
            call.invokeExact(screen, '文', 0);
            assertEquals("中文", written.toString());
            assertEquals("pending", buffer.toString());
            assertThrows(IOException.class, () -> { call.invokeExact(screen, 'x', 0); });
            assertEquals("pending", buffer.toString());
        }
    }

    @Test
    void absentTextHandlerInvokesScreenNormally() throws Throwable {
        final StringBuilder received = new StringBuilder();
        final TestScreen screen = (character, key) -> received.append(character).append(key);
        screenCall(Long.class).invokeExact(screen, '字', 0);
        assertEquals("字0", received.toString());
    }

    private static void verifyCallbackHook(final ClassNode internal, final String hook, final String target,
                                           final String at) throws IOException {
        assertNotNull(findMethod(internal, target, "()V"));
        final MethodNode method = findMethod(readClassResource(MIXIN_INTERNAL), "appcompat$" + hook,
            "(Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V");
        final Map<String, Object> values = annotationValues(findAnnotation(method.visibleAnnotations,
            method.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/injection/Inject;"));
        assertEquals(List.of(target), values.get("method"));
        assertEquals(at, annotationValues(annotationList(values.get("at")).get(0)).get("value"));
        assertEquals(1, countCalls(method, ImeThreadBridge.class.getName().replace('.', '/'), hook, "()V"));
    }

    private static void verifyDispatchSites(final ClassNode node, final int expected) {
        new IngameImeMixinPlugin().postApply(node.name.replace('/', '.'), node, "", null);
        int count = 0;
        for (final MethodNode method : node.methods) {
            for (final AbstractInsnNode instruction : method.instructions.toArray()) {
                if (instruction instanceof InvokeDynamicInsnNode indy
                    && indy.bsm.getOwner().equals(ImeThreadBridge.class.getName().replace('.', '/'))) {
                    assertEquals("bootstrap", indy.bsm.getName());
                    assertNotNull(findMethod(node, indy.name, indy.desc));
                    assertTrue(indy.name.startsWith("rust_ime_library_") || indy.name.matches("handle.*Callback"));
                    count++;
                }
            }
        }
        assertEquals(expected, count);
    }

    @Test
    void absentSdlOrExecutorLeavesTheOriginalCallAvailable() throws Throwable {
        assertNull(ImeThreadBridge.discover(ClassLoader.getPlatformClassLoader()));
        final URL sdl = Paths.get("../gtlite-minimal-test/libraries/lwjgl-sdl-3.4.3.jar").toUri().toURL();
        try (URLClassLoader loader = new URLClassLoader(new URL[] {sdl}, ClassLoader.getPlatformClassLoader())) {
            Class.forName(IngameImeHwndBridge.SDL_VIDEO_CLASS, false, loader);
            assertNull(ImeThreadBridge.discover(loader));
        }
        // A bootstrap-loaded caller cannot see either optional jar, even on a full mod test classpath.
        final MethodHandle original = ImeThreadBridge.bootstrap(MethodHandles.publicLookup().in(Long.class), "reverseBytes",
            MethodType.methodType(long.class, long.class)).dynamicInvoker();
        assertEquals(Long.reverseBytes(42L), (long) original.invokeExact(42L));
    }

    private static long identity(final long value) {
        return value;
    }

    public static final class TestExecutor {
        static volatile Thread owner;

        public static boolean isMainThread() {
            return Thread.currentThread() == owner;
        }

        public static Object runOnMainThread(final Callable<Object> action) throws Exception {
            assertFalse(isMainThread(), "Re-entry must not submit and wait on the same executor");
            final FutureTask<Object> task = new FutureTask<>(action);
            owner = new Thread(task, "test-window");
            owner.setDaemon(true);
            owner.start();
            return task.get(5, TimeUnit.SECONDS);
        }
    }

    @Test
    void windowCallsAreSynchronousReentrantAndCallbacksDoNotBlock() throws Throwable {
        final ImeThreadBridge.Window window = new ImeThreadBridge.Window(TestExecutor.class);
        final MethodHandles.Lookup lookup = MethodHandles.lookup();
        final List<String> received = new ArrayList<>();
        final MethodHandle callback = ImeThreadBridge.link(lookup.findStatic(ImeRegressionTest.class, "receive",
            MethodType.methodType(void.class, List.class, String[].class, int.class)).bindTo(received), null);
        final MethodHandle nested = ImeThreadBridge.link(lookup.findStatic(ImeRegressionTest.class, "identity",
            MethodType.methodType(long.class, long.class)), window);
        final MethodHandle call = ImeThreadBridge.link(lookup.findStatic(ImeRegressionTest.class, "create",
            MethodType.methodType(long.class, MethodHandle.class, MethodHandle.class, long.class, int.class, boolean.class))
            .bindTo(nested).bindTo(callback), window);
        assertEquals(42L, (long) call.invokeExact(40L, 2, true));
        assertTrue(received.isEmpty());
        ImeThreadBridge.drainCallbacks();
        assertEquals(List.of("candidate"), received);
        callback.invokeExact(new String[] {"old context"}, 0);
        ImeThreadBridge.clearCallbacks();
        ImeThreadBridge.drainCallbacks();
        assertEquals(List.of("candidate"), received);
    }

    private static long create(final MethodHandle nested, final MethodHandle callback, final long value,
                               final int offset, final boolean enabled) throws Throwable {
        assertTrue(TestExecutor.isMainThread());
        assertTrue(enabled);
        final String[] candidates = {"candidate"};
        callback.invokeExact(candidates, 0);
        candidates[0] = "reused";
        return (long) nested.invokeExact(value + offset);
    }

    @Test
    void invalidCandidateDoesNotInterruptDrain() throws Throwable {
        final List<String> received = new ArrayList<>();
        final MethodHandle callback = candidateCallback(received);
        callback.invokeExact(new String[0], 0);
        callback.invokeExact(new String[]{"next"}, 0);
        ImeThreadBridge.drainCallbacks();
        assertEquals(List.of("next"), received);
    }

    @Test
    void disconnectDropsOldCandidatesAndAcceptsNewOnes() throws Throwable {
        final List<String> received = new ArrayList<>();
        final MethodHandle callback = candidateCallback(received);
        callback.invokeExact(new String[]{"old"}, 0);
        github.formlessdragon.appcompat.client.ImeCallbackCleanup.onDisconnect(null);
        callback.invokeExact(new String[]{"new"}, 0);
        ImeThreadBridge.drainCallbacks();
        assertEquals(List.of("new"), received);
    }

    private static MethodHandle candidateCallback(List<String> received) throws ReflectiveOperationException {
        return ImeThreadBridge.link(MethodHandles.lookup().findStatic(ImeRegressionTest.class, "receive",
            MethodType.methodType(void.class, List.class, String[].class, int.class)).bindTo(received), null);
    }

    private static void receive(final List<String> received, final String[] candidates, final int index) {
        assertFalse(TestExecutor.isMainThread());
        received.add(candidates[index]);
    }

    private static int countCalls(final MethodNode method, final String owner, final String name,
                                  final String desc) {
        int count = 0;
        for (final AbstractInsnNode instruction : method.instructions.toArray()) {
            if (instruction instanceof MethodInsnNode call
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
        try (InputStream in = ImeRegressionTest.class.getClassLoader()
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
        try (InputStream in = ImeRegressionTest.class.getClassLoader().getResourceAsStream(name)) {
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
        if (value instanceof AnnotationNode annotation) {
            result.add(annotation);
        } else if (value instanceof List<?> list) {
            for (final Object entry : list) {
                if (entry instanceof AnnotationNode annotation) {
                    result.add(annotation);
                }
            }
        }
        return result;
    }
}
