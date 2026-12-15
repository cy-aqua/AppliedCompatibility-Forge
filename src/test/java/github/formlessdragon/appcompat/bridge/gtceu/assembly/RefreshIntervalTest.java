package github.formlessdragon.appcompat.bridge.gtceu.assembly;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RefreshIntervalTest {
    @Test void clampsInputAndRestoresDefaultOnEmpty() {
        assertEquals(40, RefreshField.parse(""));
        assertEquals(5, RefreshField.parse("0"));
        assertEquals(5, RefreshField.parse("5"));
        assertEquals(17, RefreshField.parse("017"));
        assertEquals(200, RefreshField.parse("200"));
        assertEquals(200, RefreshField.parse("999"));
    }

    @Test void defaultsAndBoundsSurvivePersistence() {
        var machine = new MetaTileEntityMEInputAssembly(new ResourceLocation("gregtech:test_interval"));
        assertEquals(40, machine.intervalTicks());
        var tag = new NBTTagCompound();
        machine.save(tag);
        for (int ticks : new int[]{-1, 5, 37, 200, 201}) {
            tag.setInteger("SyncIntervalTicks", ticks);
            machine.restore(tag);
            machine.save(tag);
            assertEquals(Math.max(5, Math.min(200, ticks)), tag.getInteger("SyncIntervalTicks"));
        }
        tag.removeTag("SyncIntervalTicks");
        machine.restore(tag);
        assertEquals(40, machine.intervalTicks());
    }
}
