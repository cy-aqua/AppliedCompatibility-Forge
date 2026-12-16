package github.formlessdragon.appcompat.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import github.formlessdragon.appcompat.MixinConfigPlugin;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.audio.Sound;
import net.minecraft.client.audio.SoundEventAccessor;
import net.minecraft.client.audio.SoundHandler;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Offline unit and mixin contract tests for client-side null {@link SoundEvent} and {@link ISound}
 * safeguards.
 */
class ClientSoundGuardTest {

    private static final String MIXIN_PLAYER_CONTROLLER =
        "github/formlessdragon/appcompat/mixins/mc/MixinPlayerControllerMP";
    private static final String MIXIN_WORLD_CLIENT =
        "github/formlessdragon/appcompat/mixins/mc/MixinWorldClient";
    private static final String MIXIN_SOUND_HANDLER =
        "github/formlessdragon/appcompat/mixins/mc/MixinSoundHandler";
    private static final String REDIRECT_ANNOTATION = "Lorg/spongepowered/asm/mixin/injection/Redirect;";
    private static final String INJECT_ANNOTATION = "Lorg/spongepowered/asm/mixin/injection/Inject;";

    @BeforeEach
    void resetWarnings() {
        ClientSoundGuard.resetWarningsForTesting();
    }

    @Test
    void rejectsNullSoundEventAndDeduplicatesWarnings() {
        assertFalse(ClientSoundGuard.isValidSoundEvent(null));
        assertFalse(ClientSoundGuard.shouldPlaySoundEvent("WorldClient.playSound", null));
        assertEquals(1, ClientSoundGuard.warningCountForTesting());

        // Repeated null events from the same source must not spam warnings.
        assertFalse(ClientSoundGuard.shouldPlaySoundEvent("WorldClient.playSound", null));
        assertEquals(1, ClientSoundGuard.warningCountForTesting());

        final SoundEvent nullNameEvent = new SoundEvent(null);
        assertFalse(ClientSoundGuard.isValidSoundEvent(nullNameEvent));
        assertFalse(ClientSoundGuard.shouldPlaySoundEvent("WorldClient.playSound", nullNameEvent));
        assertEquals(2, ClientSoundGuard.warningCountForTesting());

        final SoundEvent valid = new SoundEvent(new ResourceLocation("chisel", "block.metal.hit"));
        assertTrue(ClientSoundGuard.isValidSoundEvent(valid));
        assertTrue(ClientSoundGuard.shouldPlaySoundEvent("WorldClient.playSound", valid));
    }

    @Test
    void createBlockHitSoundSafelyHandlesNullsAndConstructsValidRecords() {
        final BlockPos pos = new BlockPos(10, 64, -5);
        assertNull(ClientSoundGuard.createBlockHitSound(null, SoundCategory.NEUTRAL, 0.25F, 0.5F, pos));
        assertNull(ClientSoundGuard.createBlockHitSound(new SoundEvent(null), SoundCategory.NEUTRAL, 0.25F, 0.5F, pos));

        final SoundEvent valid = new SoundEvent(new ResourceLocation("chisel", "block.metal.hit"));
        assertNull(ClientSoundGuard.createBlockHitSound(valid, null, 0.25F, 0.5F, pos));
        assertNull(ClientSoundGuard.createBlockHitSound(valid, SoundCategory.NEUTRAL, 0.25F, 0.5F, null));

        final PositionedSoundRecord record =
            ClientSoundGuard.createBlockHitSound(valid, SoundCategory.NEUTRAL, 0.25F, 0.5F, pos);
        assertNotNull(record);
        assertEquals(new ResourceLocation("chisel", "block.metal.hit"), record.getSoundLocation());
        assertEquals(SoundCategory.NEUTRAL, record.getCategory());
        assertEquals(10.5F, record.getXPosF(), 0.001F);
        assertEquals(64.5F, record.getYPosF(), 0.001F);
        assertEquals(-4.5F, record.getZPosF(), 0.001F);
    }

    @Test
    void rejectsNullSoundAndNullLocationISound() {
        assertFalse(ClientSoundGuard.isValidSound(null));
        assertFalse(ClientSoundGuard.shouldPlaySound("SoundHandler.playSound", null));

        final ISound nullLocationSound = new ISound() {
            @Override
            public ResourceLocation getSoundLocation() {
                return null;
            }

            @Override
            public SoundEventAccessor createAccessor(final SoundHandler handler) {
                return null;
            }

            @Override
            public Sound getSound() {
                return null;
            }

            @Override
            public SoundCategory getCategory() {
                return SoundCategory.NEUTRAL;
            }

            @Override
            public boolean canRepeat() {
                return false;
            }

            @Override
            public int getRepeatDelay() {
                return 0;
            }

            @Override
            public float getVolume() {
                return 1.0F;
            }

            @Override
            public float getPitch() {
                return 1.0F;
            }

            @Override
            public float getXPosF() {
                return 0.0F;
            }

            @Override
            public float getYPosF() {
                return 0.0F;
            }

            @Override
            public float getZPosF() {
                return 0.0F;
            }

            @Override
            public AttenuationType getAttenuationType() {
                return AttenuationType.LINEAR;
            }
        };

        assertFalse(ClientSoundGuard.isValidSound(nullLocationSound));
        assertFalse(ClientSoundGuard.shouldPlaySound("SoundHandler.playSound", nullLocationSound));

        final PositionedSoundRecord valid = new PositionedSoundRecord(
            new SoundEvent(new ResourceLocation("chisel", "block.metal.hit")),
            SoundCategory.NEUTRAL,
            0.25F,
            0.5F,
            new BlockPos(0, 0, 0)
        );
        assertTrue(ClientSoundGuard.isValidSound(valid));
        assertTrue(ClientSoundGuard.shouldPlaySound("SoundHandler.playSound", valid));
    }

    @Test
    void soundGuardMixinsAreStrictlyClientOnlyInEarlyConfig() throws Exception {
        final JsonObject root = readJsonResource("appcompat.mixin.json");
        final List<String> commonMixins = toStringList(root.getAsJsonArray("mixins"));
        final List<String> clientMixins = toStringList(root.getAsJsonArray("client"));
        final List<String> serverMixins = toStringList(root.getAsJsonArray("server"));

        for (final String mixin : new String[] {
            "mc.MixinPlayerControllerMP",
            "mc.MixinWorldClient",
            "mc.MixinSoundHandler"
        }) {
            assertTrue(clientMixins.contains(mixin), "Must register in client array: " + mixin);
            assertFalse(commonMixins.contains(mixin), "Must never register in common mixins array: " + mixin);
            assertFalse(serverMixins.contains(mixin), "Must never register in server mixins array: " + mixin);
        }

        final MixinConfigPlugin plugin = new MixinConfigPlugin();
        assertTrue(plugin.shouldApplyMixin(
            "net.minecraft.client.multiplayer.PlayerControllerMP",
            "github.formlessdragon.appcompat.mixins.mc.MixinPlayerControllerMP"
        ));
        assertTrue(plugin.shouldApplyMixin(
            "net.minecraft.client.multiplayer.WorldClient",
            "github.formlessdragon.appcompat.mixins.mc.MixinWorldClient"
        ));
        assertTrue(plugin.shouldApplyMixin(
            "net.minecraft.client.audio.SoundHandler",
            "github.formlessdragon.appcompat.mixins.mc.MixinSoundHandler"
        ));
    }

    @Test
    void mixinBytecodeAndProductionSrgRefmapMatchVanillaTargets() throws Exception {
        // Verify vanilla PlayerControllerMP.onPlayerDamageBlock constructs PositionedSoundRecord once.
        final ClassNode controller = readClassResource("net/minecraft/client/multiplayer/PlayerControllerMP");
        final MethodNode damageBlock = findMethod(
            controller,
            "onPlayerDamageBlock",
            "(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/util/EnumFacing;)Z"
        );
        assertNotNull(damageBlock);
        int newSoundCount = 0;
        for (final AbstractInsnNode insn : damageBlock.instructions.toArray()) {
            if (insn instanceof TypeInsnNode typeInsn
                && "net/minecraft/client/audio/PositionedSoundRecord".equals(typeInsn.desc)) {
                newSoundCount++;
            }
        }
        assertEquals(1, newSoundCount, "onPlayerDamageBlock must allocate PositionedSoundRecord exactly once");

        // Verify compiled MixinPlayerControllerMP redirect annotation.
        final ClassNode pcMixin = readClassResource(MIXIN_PLAYER_CONTROLLER);
        int redirectCount = 0;
        for (final MethodNode method : pcMixin.methods) {
            final AnnotationNode redirect = findAnnotation(method.visibleAnnotations, method.invisibleAnnotations, REDIRECT_ANNOTATION);
            if (redirect != null) {
                redirectCount++;
                final Map<String, Object> values = annotationValues(redirect);
                assertEquals(1, ((Integer) values.get("require")).intValue());
                boolean callsGuard = false;
                for (final AbstractInsnNode insn : method.instructions.toArray()) {
                    if (insn instanceof MethodInsnNode call
                        && "github/formlessdragon/appcompat/client/ClientSoundGuard".equals(call.owner)
                        && "createBlockHitSound".equals(call.name)) {
                        callsGuard = true;
                    }
                }
                assertTrue(callsGuard, "MixinPlayerControllerMP must delegate to ClientSoundGuard.createBlockHitSound");
            }
        }
        assertEquals(1, redirectCount);

        // Verify MixinWorldClient and MixinSoundHandler inject annotations.
        assertEquals(1, countCancellableInjects(readClassResource(MIXIN_WORLD_CLIENT)));
        assertEquals(2, countCancellableInjects(readClassResource(MIXIN_SOUND_HANDLER)));

        // Verify Mixin AP generated production SRG refmap entries.
        final Path refmapPath = Path.of("build", "mixin", "appcompat.refmap.json");
        assertTrue(Files.isRegularFile(refmapPath), "Missing build/mixin/appcompat.refmap.json");
        final JsonObject refmap;
        try (InputStream in = Files.newInputStream(refmapPath);
             InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            refmap = new JsonParser().parse(reader).getAsJsonObject();
        }
        final JsonObject mappings = refmap.getAsJsonObject("mappings");

        final JsonObject pcMap = mappings.getAsJsonObject(MIXIN_PLAYER_CONTROLLER);
        assertNotNull(pcMap, "Refmap must include MixinPlayerControllerMP");
        assertEquals(
            "Lnet/minecraft/client/multiplayer/PlayerControllerMP;func_180512_c(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/util/EnumFacing;)Z",
            pcMap.get("onPlayerDamageBlock(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/util/EnumFacing;)Z").getAsString()
        );

        final JsonObject wcMap = mappings.getAsJsonObject(MIXIN_WORLD_CLIENT);
        assertNotNull(wcMap, "Refmap must include MixinWorldClient");
        assertEquals(
            "Lnet/minecraft/client/multiplayer/WorldClient;func_184134_a(DDDLnet/minecraft/util/SoundEvent;Lnet/minecraft/util/SoundCategory;FFZ)V",
            wcMap.get("playSound(DDDLnet/minecraft/util/SoundEvent;Lnet/minecraft/util/SoundCategory;FFZ)V").getAsString()
        );

        final JsonObject shMap = mappings.getAsJsonObject(MIXIN_SOUND_HANDLER);
        assertNotNull(shMap, "Refmap must include MixinSoundHandler");
        assertEquals(
            "Lnet/minecraft/client/audio/SoundHandler;func_147682_a(Lnet/minecraft/client/audio/ISound;)V",
            shMap.get("playSound(Lnet/minecraft/client/audio/ISound;)V").getAsString()
        );
        assertEquals(
            "Lnet/minecraft/client/audio/SoundHandler;func_147681_a(Lnet/minecraft/client/audio/ISound;I)V",
            shMap.get("playDelayedSound(Lnet/minecraft/client/audio/ISound;I)V").getAsString()
        );
    }

    private static int countCancellableInjects(final ClassNode node) {
        int count = 0;
        for (final MethodNode method : node.methods) {
            final AnnotationNode inject = findAnnotation(method.visibleAnnotations, method.invisibleAnnotations, INJECT_ANNOTATION);
            if (inject != null) {
                final Map<String, Object> values = annotationValues(inject);
                assertEquals(Boolean.TRUE, values.get("cancellable"));
                assertEquals(1, ((Integer) values.get("require")).intValue());
                count++;
            }
        }
        return count;
    }

    private static List<String> toStringList(final JsonArray array) {
        final List<String> result = new ArrayList<>();
        for (int i = 0; i < array.size(); i++) {
            result.add(array.get(i).getAsString());
        }
        return result;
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
        final List<AnnotationNode> visible,
        final List<AnnotationNode> invisible,
        final String desc
    ) {
        if (visible != null) {
            for (final AnnotationNode ann : visible) {
                if (desc.equals(ann.desc)) {
                    return ann;
                }
            }
        }
        if (invisible != null) {
            for (final AnnotationNode ann : invisible) {
                if (desc.equals(ann.desc)) {
                    return ann;
                }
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

    private static ClassNode readClassResource(final String internalName) throws IOException {
        try (InputStream in = ClientSoundGuardTest.class.getClassLoader().getResourceAsStream(internalName + ".class")) {
            assertNotNull(in, "Missing class resource " + internalName);
            final ClassNode node = new ClassNode();
            new ClassReader(in).accept(node, 0);
            return node;
        }
    }

    private static JsonObject readJsonResource(final String name) throws IOException {
        try (InputStream in = ClientSoundGuardTest.class.getClassLoader().getResourceAsStream(name)) {
            assertNotNull(in, "Missing resource " + name);
            return new JsonParser().parse(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
