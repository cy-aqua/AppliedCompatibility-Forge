package appeng.fluids.util;

import appeng.api.storage.data.IAEFluidStack;

import java.util.Iterator;
import java.util.NoSuchElementException;

public class MeaningfulFluidIterator implements Iterator<IAEFluidStack> {

    private final Iterator<IAEFluidStack> parent;
    private IAEFluidStack next;
    private boolean hasLookahead;

    public MeaningfulFluidIterator(final Iterator<IAEFluidStack> parent) {
        this.parent = parent;
    }

    @Override
    public boolean hasNext() {
        if (this.hasLookahead) {
            return true;
        }
        while (this.parent.hasNext()) {
            final IAEFluidStack candidate = this.parent.next();
            if (candidate != null && candidate.isMeaningful()) {
                this.next = candidate;
                this.hasLookahead = true;
                return true;
            }
            try {
                this.parent.remove();
            } catch (UnsupportedOperationException ignored) {
                // Backing iterator does not support removal.
            }
        }
        this.next = null;
        return false;
    }

    @Override
    public IAEFluidStack next() {
        if (!hasNext()) {
            throw new NoSuchElementException();
        }
        final IAEFluidStack result = this.next;
        this.next = null;
        this.hasLookahead = false;
        return result;
    }

    @Override
    public void remove() {
        this.parent.remove();
    }
}
