package ru.stnovator.finassist.view.addendum;

import io.jmix.core.Id;
import io.jmix.flowui.model.DataContext;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.HashMap;

/** Later nested edits override earlier changes to the same entity. */
public record CorrectionDraftChanges(Collection<?> modified, Collection<?> removed) {
    public static CorrectionDraftChanges from(DataContext current) {
        var chain = new ArrayDeque<DataContext>();
        for (var context = current; context != null; context = context.getParent()) chain.push(context);
        var modified = new HashMap<Id<?>, Object>();
        var removed = new HashMap<Id<?>, Object>();
        for (var context : chain) {
            for (var row : context.getModified()) {
                removed.remove(Id.of(row));
                modified.put(Id.of(row), row);
            }
            for (var row : context.getRemoved()) {
                modified.remove(Id.of(row));
                removed.put(Id.of(row), row);
            }
        }
        return new CorrectionDraftChanges(modified.values(), removed.values());
    }
}
