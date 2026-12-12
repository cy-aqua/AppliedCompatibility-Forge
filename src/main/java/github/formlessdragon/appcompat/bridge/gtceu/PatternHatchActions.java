package github.formlessdragon.appcompat.bridge.gtceu;

import appeng.api.networking.security.IActionSource;
import appeng.me.GridAccessException;
import appeng.me.helpers.AENetworkProxy;
import appeng.me.helpers.PlayerSource;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/**
 * Shared server-side actions for {@code PartMachineMECraftingPatternInputHatch}, reused by both
 * sneak-right-click refund ({@code MixinPatternInputHatchRefund}) and UI refund triggers.
 * <p>
 * All slot refunds invoke {@code PatternSlot.refund(proxy, source, false)} ({@code dropOnFail = false})
 * so buffered materials are never evaporated or dropped into the world when the ME network is offline
 * or storage is full.
 */
public final class PatternHatchActions {

    public static final String LANG_NO_MATERIAL = "appcompat.pattern_hatch.refund.no_material";
    public static final String LANG_ALL_REFUNDED = "appcompat.pattern_hatch.refund.all_refunded";
    public static final String LANG_PARTIAL_REMAINING = "appcompat.pattern_hatch.refund.partial_remaining";
    public static final String LANG_OFFLINE = "appcompat.pattern_hatch.refund.offline";

    public enum RefundStatus {
        /** No buffered items or fluids were present in any pattern slot. */
        NO_MATERIAL,
        /** All buffered items and fluids were returned to the ME network. */
        ALL_REFUNDED,
        /** Network was online, but some or all materials could not fit and remain safely in place. */
        PARTIAL_REMAINING,
        /** ME network was offline or no valid proxy was available; all materials remain safely in place. */
        OFFLINE_OR_NO_PROXY
    }

    public record RefundResult(
        RefundStatus status,
        long itemsBefore,
        long itemsAfter,
        long fluidsBeforeMb,
        long fluidsAfterMb,
        int itemTypesBefore,
        int itemTypesAfter,
        int fluidTypesBefore,
        int fluidTypesAfter
    ) {
        public static RefundResult noMaterial() {
            return new RefundResult(RefundStatus.NO_MATERIAL, 0L, 0L, 0L, 0L, 0, 0, 0, 0);
        }

        public static RefundResult offlineOrNoProxy(BufferedMaterialSnapshot before) {
            return new RefundResult(
                RefundStatus.OFFLINE_OR_NO_PROXY,
                before.totalItemCount(),
                before.totalItemCount(),
                before.totalFluidMb(),
                before.totalFluidMb(),
                before.itemTypeCount(),
                before.itemTypeCount(),
                before.fluidTypeCount(),
                before.fluidTypeCount()
            );
        }

        public long itemsRefunded() {
            return Math.max(0L, itemsBefore - itemsAfter);
        }

        public long fluidsRefundedMb() {
            return Math.max(0L, fluidsBeforeMb - fluidsAfterMb);
        }

        public boolean hasRemaining() {
            return itemsAfter > 0L || fluidsAfterMb > 0L;
        }
    }

    private PatternHatchActions() {
    }

    /**
     * Refunds all buffered materials across every pattern slot of {@code hatch} back to the ME
     * network using {@code dropOnFail = false}, summarizes the outcome, and sends a server-side
     * chat message to {@code player}.
     */
    public static RefundResult refundAllToMe(Object hatch, EntityPlayer player) {
        Object target = resolveTargetHatch(hatch);
        Object[] slots = PatternSlotInspector.slotsOf(target);
        BufferedMaterialSnapshot before = BufferedMaterialSnapshot.fromSlots(slots);
        if (before.isEmpty()) {
            RefundResult result = RefundResult.noMaterial();
            sendFeedback(player, result);
            return result;
        }

        Object proxy = resolveProxy(target);
        if (proxy == null || !isProxyOnline(proxy)) {
            RefundResult result = RefundResult.offlineOrNoProxy(before);
            sendFeedback(player, result);
            return result;
        }

        IActionSource source = new PlayerSource(player, null);
        boolean gridOffline = false;
        if (slots != null) {
            for (Object slot : slots) {
                if (slot == null || !PatternSlotInspector.slotHoldsMaterial(slot)) {
                    continue;
                }
                if (!invokeSlotRefund(slot, proxy, source)) {
                    gridOffline = true;
                }
            }
        }

        BufferedMaterialSnapshot after = BufferedMaterialSnapshot.fromSlots(slots);
        if (after.computeDigest() != before.computeDigest()) {
            markDirtyQuietly(target);
        }

        RefundStatus status;
        if (after.isEmpty()) {
            status = RefundStatus.ALL_REFUNDED;
        } else if ((gridOffline || !isProxyOnline(proxy))
            && after.totalItemCount() == before.totalItemCount()
            && after.totalFluidMb() == before.totalFluidMb()) {
            status = RefundStatus.OFFLINE_OR_NO_PROXY;
        } else {
            status = RefundStatus.PARTIAL_REMAINING;
        }

        RefundResult result = new RefundResult(
            status,
            before.totalItemCount(),
            after.totalItemCount(),
            before.totalFluidMb(),
            after.totalFluidMb(),
            before.itemTypeCount(),
            after.itemTypeCount(),
            before.fluidTypeCount(),
            after.fluidTypeCount()
        );
        sendFeedback(player, result);
        return result;
    }

    /** Builds the localized chat message describing a {@link RefundResult}. */
    public static ITextComponent buildChatMessage(RefundResult result) {
        TextComponentTranslation component = switch (result.status()) {
            case NO_MATERIAL -> {
                TextComponentTranslation msg = new TextComponentTranslation(LANG_NO_MATERIAL);
                msg.getStyle().setColor(TextFormatting.GRAY);
                yield msg;
            }
            case ALL_REFUNDED -> {
                TextComponentTranslation msg = new TextComponentTranslation(
                    LANG_ALL_REFUNDED,
                    String.valueOf(result.itemsRefunded()),
                    FluidAmountFormatter.formatBuckets(result.fluidsRefundedMb())
                );
                msg.getStyle().setColor(TextFormatting.GREEN);
                yield msg;
            }
            case PARTIAL_REMAINING -> {
                TextComponentTranslation msg = new TextComponentTranslation(
                    LANG_PARTIAL_REMAINING,
                    String.valueOf(result.itemsRefunded()),
                    FluidAmountFormatter.formatBuckets(result.fluidsRefundedMb()),
                    String.valueOf(result.itemsAfter()),
                    FluidAmountFormatter.formatBuckets(result.fluidsAfterMb())
                );
                msg.getStyle().setColor(TextFormatting.YELLOW);
                yield msg;
            }
            case OFFLINE_OR_NO_PROXY -> {
                TextComponentTranslation msg = new TextComponentTranslation(LANG_OFFLINE);
                msg.getStyle().setColor(TextFormatting.RED);
                yield msg;
            }
        };
        return component;
    }

    private static void sendFeedback(EntityPlayer player, RefundResult result) {
        if (player == null) {
            return;
        }
        if (player.getEntityWorld() != null && player.getEntityWorld().isRemote) {
            return;
        }
        player.sendMessage(buildChatMessage(result));
    }

    private static Object resolveTargetHatch(Object candidate) {
        if (candidate == null) {
            return null;
        }
        if (PatternSlotInspector.slotsOf(candidate) != null) {
            return candidate;
        }
        try {
            Object master = candidate.getClass().getMethod("getMaster").invoke(candidate);
            if (master != null) {
                return master;
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // Not a mirror or unbound.
        }
        return candidate;
    }

    private static Object resolveProxy(Object hatch) {
        if (hatch == null) {
            return null;
        }
        try {
            return hatch.getClass().getMethod("getProxy").invoke(hatch);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return null;
        }
    }

    private static boolean isProxyOnline(Object proxy) {
        if (proxy == null) {
            return false;
        }
        if (proxy instanceof AENetworkProxy aeProxy) {
            try {
                if (!aeProxy.isActive()) {
                    return false;
                }
                return aeProxy.getStorage() != null && aeProxy.getEnergy() != null;
            } catch (Exception failure) {
                // Covers sneaky-thrown GridAccessException and runtime failures when offline.
                return false;
            }
        }
        Boolean active = invokeBooleanOrNull(proxy, "isActive");
        if (Boolean.FALSE.equals(active)) {
            return false;
        }
        try {
            Method getStorage = proxy.getClass().getMethod("getStorage");
            Object storage = getStorage.invoke(proxy);
            if (storage == null) {
                return false;
            }
        } catch (NoSuchMethodException ignored) {
            // Simple test proxy without getStorage(); rely on isActive() and slot refund outcome.
        } catch (InvocationTargetException failure) {
            if (failure.getCause() instanceof GridAccessException) {
                return false;
            }
            return false;
        } catch (ReflectiveOperationException | RuntimeException failure) {
            return false;
        }
        return true;
    }

    /**
     * Invokes {@code PatternSlot.refund(proxy, source, false)}.
     *
     * @return {@code false} if a {@link GridAccessException} indicated the grid went offline,
     * {@code true} otherwise.
     */
    private static boolean invokeSlotRefund(Object slot, Object proxy, IActionSource source) {
        try {
            Method exact = slot.getClass().getMethod("refund", AENetworkProxy.class, IActionSource.class, boolean.class);
            exact.invoke(slot, proxy, source, false);
            return true;
        } catch (NoSuchMethodException ignored) {
            // Fall through to compatible 3-argument refund lookup for lightweight test stubs.
        } catch (InvocationTargetException failure) {
            return !(failure.getCause() instanceof GridAccessException);
        } catch (Exception failure) {
            return !(failure instanceof GridAccessException);
        }

        Method fallback = findCompatibleRefundMethod(slot.getClass(), proxy, source);
        if (fallback == null) {
            return true;
        }
        try {
            fallback.invoke(slot, proxy, source, false);
            return true;
        } catch (InvocationTargetException failure) {
            return !(failure.getCause() instanceof GridAccessException);
        } catch (Exception failure) {
            return !(failure instanceof GridAccessException);
        }
    }

    private static Method findCompatibleRefundMethod(Class<?> slotType, Object proxy, IActionSource source) {
        Method[] methods = slotType.getMethods();
        for (int i = 0; i < methods.length; i++) {
            Method method = methods[i];
            if (!"refund".equals(method.getName())) {
                continue;
            }
            Class<?>[] params = method.getParameterTypes();
            if (params.length == 3
                && params[2] == boolean.class
                && params[0].isInstance(proxy)
                && params[1].isInstance(source)) {
                return method;
            }
        }
        return null;
    }

    private static void markDirtyQuietly(Object target) {
        if (target == null) {
            return;
        }
        try {
            target.getClass().getMethod("markDirty").invoke(target);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // Test doubles may not expose markDirty().
        }
    }

    private static Boolean invokeBooleanOrNull(Object target, String name) {
        try {
            Object value = target.getClass().getMethod(name).invoke(target);
            return value instanceof Boolean flag ? flag : null;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return null;
        }
    }
}
