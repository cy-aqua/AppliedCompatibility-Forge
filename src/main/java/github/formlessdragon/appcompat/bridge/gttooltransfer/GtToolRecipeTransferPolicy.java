package github.formlessdragon.appcompat.bridge.gttooltransfer;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Pure, side-agnostic candidate expansion policy for GregTech multi-material tool slots (item:143).
 * <p>
 * Preserves exact-match behavior for all non-tool items, deduplicates while keeping original
 * tie-break order, and strictly enforces AE2 Supergiant's 256-candidate cap on
 * {@code RecipeTransferPacket.Input}.
 */
public final class GtToolRecipeTransferPolicy {

    /** Matches {@code RecipeTransferPacket.Input}'s hard cap of 256 candidates per slot. */
    public static final int MAX_CANDIDATES = 256;

    public static final String GT_TOOL_INTERFACE_NAME = "gregtech.api.items.toolitem.IGTTool";

    private static volatile boolean gtToolInterfaceResolved;
    @Nullable
    private static volatile Class<?> gtToolInterface;
    @Nullable
    private static volatile Predicate<Object> gtToolPredicateOverride;

    private GtToolRecipeTransferPolicy() {
    }

    public static void setGtToolPredicateForTesting(@Nullable final Predicate<Object> predicate) {
        gtToolPredicateOverride = predicate;
    }

    /**
     * Checks whether {@code item} implements {@code gregtech.api.items.toolitem.IGTTool} without
     * hard-linking {@code IGTTool} or its {@code @Optional.Interface} APIs (BuildCraft, CoFH,
     * Forestry, ProjectRed, Railcraft).
     */
    public static boolean isGtToolItem(@Nullable final Object item) {
        if (item == null) {
            return false;
        }
        final Predicate<Object> override = gtToolPredicateOverride;
        if (override != null) {
            return override.test(item);
        }
        final Class<?> iface = resolveGtToolInterface();
        return iface != null && iface.isInstance(item);
    }

    @Nullable
    private static Class<?> resolveGtToolInterface() {
        if (gtToolInterfaceResolved) {
            return gtToolInterface;
        }
        Class<?> resolved = null;
        try {
            resolved = Class.forName(GT_TOOL_INTERFACE_NAME, false, GtToolRecipeTransferPolicy.class.getClassLoader());
        } catch (final Throwable ignored) {
            resolved = null;
        }
        gtToolInterface = resolved;
        gtToolInterfaceResolved = true;
        return resolved;
    }

    public static <K, T> boolean hasToolCandidate(@Nullable final List<K> candidates,
                                                  final Function<K, T> itemOf,
                                                  final Predicate<T> isToolItem) {
        if (candidates == null || candidates.isEmpty()) {
            return false;
        }
        for (int i = 0, size = candidates.size(); i < size; i++) {
            final K candidate = candidates.get(i);
            if (candidate == null) {
                continue;
            }
            final T item = itemOf.apply(candidate);
            if (item != null && isToolItem.test(item)) {
                return true;
            }
        }
        return false;
    }

    public static <K, T> List<T> collectToolItems(@Nullable final List<K> candidates,
                                                  final Function<K, T> itemOf,
                                                  final Predicate<T> isToolItem) {
        final List<T> toolItems = new ArrayList<>(2);
        if (candidates == null || candidates.isEmpty()) {
            return toolItems;
        }
        for (int i = 0, size = candidates.size(); i < size; i++) {
            final K candidate = candidates.get(i);
            if (candidate == null) {
                continue;
            }
            final T item = itemOf.apply(candidate);
            if (item != null && isToolItem.test(item) && !containsIdentity(toolItems, item)) {
                toolItems.add(item);
            }
        }
        return toolItems;
    }

    public static <T> boolean containsIdentity(final List<T> items, @Nullable final T target) {
        if (target == null) {
            return false;
        }
        for (int i = 0, size = items.size(); i < size; i++) {
            if (items.get(i) == target) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    public static <K, T> ExpansionSession<K, T> begin(@Nullable final List<K> originalCandidates,
                                                      final Function<K, T> itemOf,
                                                      final Predicate<T> isToolItem) {
        if (originalCandidates == null || originalCandidates.isEmpty()) {
            return null;
        }
        final List<T> toolItems = collectToolItems(originalCandidates, itemOf, isToolItem);
        if (toolItems.isEmpty()) {
            return null;
        }
        return new ExpansionSession<>(originalCandidates, toolItems, itemOf);
    }

    public static <K, T> List<K> expandCandidates(final List<K> originalCandidates,
                                                  @Nullable final List<K> extraCandidates,
                                                  final Function<K, T> itemOf,
                                                  final Predicate<T> isToolItem) {
        final ExpansionSession<K, T> session = begin(originalCandidates, itemOf, isToolItem);
        if (session == null) {
            return originalCandidates;
        }
        if (extraCandidates != null) {
            for (int i = 0, size = extraCandidates.size(); i < size && !session.isFull(); i++) {
                session.offer(extraCandidates.get(i));
            }
        }
        return session.finish();
    }

    public static final class ExpansionSession<K, T> {

        private final List<K> originalCandidates;
        private final List<T> toolItems;
        private final Function<K, T> itemOf;
        private final List<K> expanded;
        private final Set<K> seen;
        private boolean addedAny;

        ExpansionSession(final List<K> originalCandidates,
                         final List<T> toolItems,
                         final Function<K, T> itemOf) {
            this.originalCandidates = originalCandidates;
            this.toolItems = toolItems;
            this.itemOf = itemOf;
            final int initialCapacity = Math.min(MAX_CANDIDATES, originalCandidates.size() + 8);
            this.expanded = new ArrayList<>(initialCapacity);
            this.seen = new HashSet<>(initialCapacity * 2);
            for (int i = 0, size = originalCandidates.size(); i < size && this.expanded.size() < MAX_CANDIDATES; i++) {
                final K candidate = originalCandidates.get(i);
                if (candidate != null && this.seen.add(candidate)) {
                    this.expanded.add(candidate);
                }
            }
        }

        public List<T> toolItems() {
            return this.toolItems;
        }

        public boolean isFull() {
            return this.expanded.size() >= MAX_CANDIDATES;
        }

        public boolean matchesToolItem(@Nullable final T item) {
            return containsIdentity(this.toolItems, item);
        }

        public boolean offer(@Nullable final K candidate) {
            if (candidate == null || isFull()) {
                return false;
            }
            final T item = this.itemOf.apply(candidate);
            if (!matchesToolItem(item)) {
                return false;
            }
            if (!this.seen.add(candidate)) {
                return false;
            }
            this.expanded.add(candidate);
            this.addedAny = true;
            return true;
        }

        public boolean hasAdded() {
            return this.addedAny;
        }

        public List<K> finish() {
            return this.addedAny ? this.expanded : this.originalCandidates;
        }
    }
}
