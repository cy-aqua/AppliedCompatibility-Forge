package github.formlessdragon.appcompat.bridge.gtceu;

import github.formlessdragon.appcompat.AppliedCompatibility;
import java.lang.reflect.Array;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

/** Read-only observations. Never call shouldUpdate, inventory cleanup, extraction or recipe matching. */
public final class PatternDiagnostics {
    private PatternDiagnostics() { }
    private static final ThreadLocal<Context> CURRENT = new ThreadLocal<>();
    private static final Map<String, Stamp> LAST = new ConcurrentHashMap<>();
    private record Stamp(String state, long time) { }
    private static final class Context {
        final Object logic;
        final Set<String> reasons = new LinkedHashSet<>();
        Context(Object logic) { this.logic = logic; }
    }
    public static boolean enabled() { return Boolean.getBoolean("appcompat.patternDiagnostics"); }
    public static Object field(Object object, String name) {
        if (object == null) return null;
        for (Class<?> c = object.getClass(); c != null; c = c.getSuperclass()) {
            try { var f = c.getDeclaredField(name); f.setAccessible(true); return f.get(object); }
            catch (ReflectiveOperationException | RuntimeException ignored) { }
        }
        return null;
    }
    private static String location(Object machine) {
        if (machine == null) return "null";
        Object holder = field(machine, "holder");
        if (holder instanceof java.lang.ref.Reference<?> ref) holder = ref.get();
        Object pos = holder instanceof net.minecraft.tileentity.TileEntity tile ? tile.getPos() : field(holder, "pos");
        return machine.getClass().getName() + "@" + (pos == null ? "unknown" : pos);
    }
    private static boolean adapter(Class<?> c) {
        if (c == null) return false;
        for (Class<?> i : c.getInterfaces()) if (i.getName().equals("gregtechlite.gtlitecore.api.capability.SingletonDualInputAdapter") || adapter(i)) return true;
        return adapter(c.getSuperclass());
    }
    private static String stock(Object slot) {
        var b = new StringBuilder();
        Object items = field(slot, "itemInventory"), fluids = field(slot, "fluidInventory");
        if (items instanceof List<?> list) for (Object value : list) if (value instanceof ItemStack s && !s.isEmpty())
            b.append(s.getItem().getRegistryName()).append(':').append(s.getMetadata()).append('x').append(s.getCount()).append(" nbt=").append(shortText(s.getTagCompound())).append(';');
        if (fluids instanceof List<?> list) for (Object value : list) if (value instanceof FluidStack s && s.amount > 0)
            b.append(s.getFluid().getName()).append('x').append(s.amount).append(" nbt=").append(shortText(s.tag)).append(';');
        return b.toString();
    }
    private static String shortText(Object value) { String s = String.valueOf(value); return s.length() > 256 ? s.substring(0, 256) + "[truncated]" : s; }
    private static boolean hasStock(Object slot) {
        if (field(slot, "itemInventory") instanceof List<?> list) for (Object value : list) if (value instanceof ItemStack item && !item.isEmpty()) return true;
        if (field(slot, "fluidInventory") instanceof List<?> list) for (Object value : list) if (value instanceof FluidStack fluid && fluid.amount > 0) return true;
        return false;
    }
    private static boolean due(String event, Object identity) {
        Stamp old = LAST.get(event + ':' + System.identityHashCode(identity));
        return old == null || System.nanoTime() - old.time >= 30_000_000_000L;
    }
    private static boolean orders(Object controller) {
        if (!(field(controller, "multiblockParts") instanceof List<?> parts)) return false;
        for (Object part : parts) {
            Object slots = field(part, "internalInventory");
            if (slots != null && slots.getClass().isArray()) for (int i = 0; i < Array.getLength(slots); i++)
                if (hasStock(Array.get(slots, i))) return true;
            Object master = field(part, "master");
            if (master != null) { slots = field(master, "internalInventory");
                if (slots != null) for (int i = 0; i < Array.getLength(slots); i++) if (hasStock(Array.get(slots, i))) return true;
            }
        }
        return false;
    }
    public static String snapshot(Object logic) {
        Object controller = field(logic, "metaTileEntity");
        var b = new StringBuilder("machine=").append(location(controller)).append(" logic=").append(logic == null ? "null" : logic.getClass().getName())
            .append(" dualAdapter=").append(logic != null && adapter(logic.getClass())).append(" formed=").append(field(controller, "structureFormed"))
            .append(" distinct=").append(field(controller, "isDistinct")).append(" map=").append(field(field(logic, "recipeMap"), "unlocalizedName"));
        for (String name : new String[]{"workingEnabled", "invalidInputsForRecipes", "isOutputsFull", "progressTime", "maxProgressTime", "allowOverclocking"}) b.append(' ').append(name).append('=').append(field(logic, name));
        if (field(controller, "multiblockParts") instanceof List<?> parts) { b.append(" parts=").append(parts.size());
            for (Object part : parts) { b.append(" [").append(location(part)).append(" updateFlag=").append(field(part, "justHadNewItems"));
                Object slots = field(part, "internalInventory");
                Object master = field(part, "master");
                if (slots == null && master != null) { b.append(" mirrorMaster=").append(location(master)); slots = field(master, "internalInventory"); }
                if (slots != null && slots.getClass().isArray()) for (int i = 0; i < Array.getLength(slots); i++) { String s = stock(Array.get(slots, i)); if (!s.isEmpty()) b.append(" slot").append(i).append('=').append(s); }
                b.append(']'); if (b.length() > 6000) { b.append(" [truncated]"); break; }
            }
        }
        return b.toString();
    }
    private static void emit(String event, Object identity, String state) {
        if (!enabled()) return;
        String key = event + ':' + System.identityHashCode(identity);
        long now = System.nanoTime(); Stamp old = LAST.get(key);
        if (old != null && now - old.time < 30_000_000_000L) return;
        if (old != null && old.state.equals(state)) { LAST.put(key, new Stamp(state, now)); return; }
        if (LAST.size() > 1024) LAST.clear();
        LAST.put(key, new Stamp(state, now));
        AppliedCompatibility.LOGGER.info("[PatternDiag] {} {}", event, state);
    }
    public static void beginSearch(Object logic) {
        if (!enabled()) return;
        try { CURRENT.remove(); if (!orders(field(logic, "metaTileEntity"))) return;
            CURRENT.set(new Context(logic)); if (due("search-enter", logic)) emit("search-enter", logic, snapshot(logic));
        } catch (RuntimeException | LinkageError ex) { CURRENT.remove(); }
    }
    public static void endSearch(Object logic) {
        if (!enabled()) return;
        try { Context c = CURRENT.get(); if (c != null && due("search-exit", logic)) emit("search-exit", logic, "observedFalseStages=" + c.reasons + ' ' + snapshot(logic)); }
        catch (RuntimeException | LinkageError ignored) { } finally { CURRENT.remove(); }
    }
    public static void beginPrepare(Object logic) {
        if (!enabled()) return;
        try { if (CURRENT.get() == null && orders(field(logic, "metaTileEntity"))) CURRENT.set(new Context(logic)); }
        catch (RuntimeException | LinkageError ignored) { }
    }
    public static void result(String stage, boolean accepted) {
        if (!enabled()) return;
        try { Context c = CURRENT.get(); if (c == null) return;
            if (!accepted) c.reasons.add(stage);
            if (due(stage, c.logic)) emit(stage, c.logic, "accepted=" + accepted + " observedFalseStages=" + c.reasons + ' ' + snapshot(c.logic));
        } catch (RuntimeException | LinkageError ignored) { }
    }
    public static void mapResult(Object map, Object recipe, long voltage, int items, int fluids) {
        if (!enabled()) return;
        try { Context c = CURRENT.get(); if (c == null) return;
            if (due("map-result", c.logic)) emit("map-result", c.logic, "map=" + field(map, "unlocalizedName") + " found=" + (recipe != null) + " voltage=" + voltage + " itemEntries=" + items + " fluidEntries=" + fluids + " eut=" + field(recipe, "EUt") + " duration=" + field(recipe, "duration"));
        } catch (RuntimeException | LinkageError ignored) { }
    }
    public static void partEvent(Object part, String event, String value) {
        if (!enabled()) return;
        try { if (CURRENT.get() != null && due(event, part)) emit(event, part, "part=" + location(part) + ' ' + value + " updateFlag=" + field(part, "justHadNewItems")); }
        catch (RuntimeException | LinkageError ignored) { }
    }
    public static void push(Object medium, String outcome) {
        if (!enabled()) return;
        try { if (!due("push", medium)) return; Object controller = field(medium, "controllerTile");
            Object logic = field(controller, "recipeMapWorkable");
            emit("push", medium, "outcome=" + outcome + " medium=" + location(medium) + ' ' + snapshot(logic));
        } catch (RuntimeException | LinkageError ignored) { }
    }
}
