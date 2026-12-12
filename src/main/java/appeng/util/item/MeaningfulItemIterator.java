package appeng.util.item;

import appeng.api.storage.data.IAEItemStack;

import java.util.Iterator;
import java.util.NoSuchElementException;

public class MeaningfulItemIterator implements Iterator<IAEItemStack> {

    private final Iterator<IAEItemStack> parent;
    private IAEItemStack next;
    private boolean hasLookahead;

    public MeaningfulItemIterator(final Iterator<IAEItemStack> parent) {
        this.parent = parent;
    }

    @Override
    public boolean hasNext() {
        if (this.hasLookahead) {
            return true;
        }
        while (this.parent.hasNext()) {
            final IAEItemStack candidate = this.parent.next();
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
    public IAEItemStack next() {
        if (!hasNext()) {
            throw new NoSuchElementException();
        }
        final IAEItemStack result = this.next;
        this.next = null;
        this.hasLookahead = false;
        return result;
    }

    @Override
    public void remove() {
        this.parent.remove();
    }
}
