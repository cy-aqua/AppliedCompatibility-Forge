package github.formlessdragon.appcompat.client;

import github.formlessdragon.appcompat.bridge.gtceu.PatternMasterHighlightClientBridge;
import github.formlessdragon.appcompat.bridge.gtceu.PatternMasterHighlightState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.lwjgl.opengl.GL11;

/**
 * Client-side handler for {@link appeng.core.sync.packets.PacketHighlightPatternMaster}.
 * <p>
 * Prints the master hatch coordinates and dimension in bottom-left chat and renders a 9-second
 * through-wall ({@code disableDepth}) red wireframe AABB around the master block when in the same
 * dimension, automatically clearing on expiry, dimension switch, world unload, or disconnect.
 */
@SideOnly(Side.CLIENT)
public final class PatternMasterHighlightHandler {

    private static final PatternMasterHighlightHandler INSTANCE = new PatternMasterHighlightHandler();
    private static final double BOX_EXPAND = 0.004d;
    private static boolean registered;

    private final PatternMasterHighlightState state = new PatternMasterHighlightState();

    private PatternMasterHighlightHandler() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        MinecraftForge.EVENT_BUS.register(INSTANCE);
        PatternMasterHighlightClientBridge.setListener(INSTANCE::onPacketReceived);
    }

    private void onPacketReceived(int dimensionId, int x, int y, int z, int durationMs) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) {
            return;
        }
        mc.addScheduledTask(() -> handleOnClientThread(dimensionId, x, y, z, durationMs));
    }

    private void handleOnClientThread(int dimensionId, int x, int y, int z, int durationMs) {
        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayerSP player = mc.player;
        if (player == null || mc.world == null || mc.world.provider == null) {
            return;
        }
        int playerDim = mc.world.provider.getDimension();
        if (playerDim == dimensionId) {
            state.activate(dimensionId, x, y, z, durationMs, System.currentTimeMillis());
            TextComponentTranslation msg = new TextComponentTranslation(
                "appcompat.pattern_hatch.highlight.located",
                Integer.toString(x),
                Integer.toString(y),
                Integer.toString(z),
                Integer.toString(dimensionId)
            );
            msg.getStyle().setColor(TextFormatting.GREEN);
            player.sendMessage(msg);
        } else {
            state.clear();
            TextComponentTranslation msg = new TextComponentTranslation(
                "appcompat.pattern_hatch.highlight.other_dim",
                Integer.toString(x),
                Integer.toString(y),
                Integer.toString(z),
                Integer.toString(dimensionId)
            );
            msg.getStyle().setColor(TextFormatting.YELLOW);
            player.sendMessage(msg);
        }
    }

    @SubscribeEvent
    public void onRenderWorldLast(RenderWorldLastEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.player == null || mc.world == null || mc.world.provider == null) {
            return;
        }
        int currentDim = mc.world.provider.getDimension();
        if (!state.isActiveForDimension(currentDim, System.currentTimeMillis())) {
            return;
        }

        EntityPlayerSP player = mc.player;
        float partialTicks = event.getPartialTicks();
        double camX = player.lastTickPosX + (player.posX - player.lastTickPosX) * partialTicks;
        double camY = player.lastTickPosY + (player.posY - player.lastTickPosY) * partialTicks;
        double camZ = player.lastTickPosZ + (player.posZ - player.lastTickPosZ) * partialTicks;

        int bx = state.x();
        int by = state.y();
        int bz = state.z();
        AxisAlignedBB box = new AxisAlignedBB(
            bx - BOX_EXPAND, by - BOX_EXPAND, bz - BOX_EXPAND,
            bx + 1.0d + BOX_EXPAND, by + 1.0d + BOX_EXPAND, bz + 1.0d + BOX_EXPAND
        ).offset(-camX, -camY, -camZ);

        GlStateManager.pushMatrix();
        try {
            GlStateManager.disableTexture2D();
            GlStateManager.disableLighting();
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(
                GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
            GlStateManager.disableDepth();
            GlStateManager.depthMask(false);
            GL11.glLineWidth(2.5f);

            RenderGlobal.drawSelectionBoundingBox(box, 1.0f, 0.15f, 0.15f, 0.95f);
        } finally {
            GL11.glLineWidth(1.0f);
            GlStateManager.depthMask(true);
            GlStateManager.enableDepth();
            GlStateManager.disableBlend();
            GlStateManager.enableLighting();
            GlStateManager.enableTexture2D();
            GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
            GlStateManager.popMatrix();
        }
    }

    @SubscribeEvent
    public void onWorldUnload(WorldEvent.Unload event) {
        if (event.getWorld() != null && event.getWorld().isRemote) {
            state.clear();
        }
    }

    @SubscribeEvent
    public void onClientDisconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        state.clear();
    }

    @SubscribeEvent
    public void onEntityJoinWorld(EntityJoinWorldEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null && event.getEntity() == mc.player && event.getWorld() != null && event.getWorld().provider != null) {
            if (state.isActive() && state.dimensionId() != event.getWorld().provider.getDimension()) {
                state.clear();
            }
        }
    }
}
