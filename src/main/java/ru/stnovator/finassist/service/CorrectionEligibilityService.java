package ru.stnovator.finassist.service;

import io.jmix.core.DataManager;
import io.jmix.core.UnconstrainedDataManager;
import org.springframework.stereotype.Service;
import ru.stnovator.finassist.entity.Addendum;
import ru.stnovator.finassist.entity.PaymentScheduleCorrection;
import ru.stnovator.finassist.entity.Project;
import ru.stnovator.finassist.entity.ShipmentScheduleCorrection;

import java.util.Collection;
import java.util.HashMap;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

@Service
public class CorrectionEligibilityService {
    private final DataManager data;
    private final UnconstrainedDataManager occupancy;

    public CorrectionEligibilityService(DataManager data, UnconstrainedDataManager occupancy) {
        this.data = data;
        this.occupancy = occupancy;
    }

    public Set<UUID> occupied(PaymentScheduleCorrection edited, Collection<?> modified, Collection<?> removed) {
        return occupiedPayments(edited.getAddendum(), edited.getId(), modified, removed);
    }

    public Set<UUID> occupiedPayments(Addendum addendum, UUID editedId, Collection<?> modified, Collection<?> removed) {
        return occupied(addendum, editedId, PaymentScheduleCorrection.class,
                PaymentScheduleCorrection::getId, PaymentScheduleCorrection::getAddendum,
                PaymentScheduleCorrection::getProject, modified, removed);
    }

    public Set<UUID> occupied(ShipmentScheduleCorrection edited, Collection<?> modified, Collection<?> removed) {
        return occupiedShipments(edited.getAddendum(), edited.getId(), modified, removed);
    }

    public Set<UUID> occupiedShipments(Addendum addendum, UUID editedId, Collection<?> modified, Collection<?> removed) {
        return occupied(addendum, editedId, ShipmentScheduleCorrection.class,
                ShipmentScheduleCorrection::getId, ShipmentScheduleCorrection::getAddendum,
                ShipmentScheduleCorrection::getProject, modified, removed);
    }

    private <T> Set<UUID> occupied(Addendum addendum, UUID editedId, Class<T> type,
                                   Function<T, UUID> id, Function<T, Addendum> owner, Function<T, Project> project,
                                   Collection<?> modified, Collection<?> removed) {
        var slots = new HashMap<UUID, UUID>();
        var candidates = data.load(Project.class).query("e.contract = :contract")
                .parameter("contract", addendum.getContract()).list().stream().map(Project::getId).toList();
        if (candidates.isEmpty()) return Set.of();
        // Only return occupancy for visible projects, never a hidden row or its identifier.
        for (var pair : occupancy.loadValues("select e.id, e.project.id from " + type.getSimpleName()
                        + " e where e.addendum = :owner and e.project.id in :projects")
                .properties("rowId", "projectId").parameter("owner", addendum).parameter("projects", candidates).list()) {
            slots.put(pair.getValue("rowId"), pair.getValue("projectId"));
        }
        for (Object change : modified) {
            if (type.isInstance(change)) {
                T row = type.cast(change);
                slots.remove(id.apply(row));
                if (addendum.equals(owner.apply(row)) && project.apply(row) != null) {
                    var projectId = project.apply(row).getId();
                    if (candidates.contains(projectId)) slots.put(id.apply(row), projectId);
                }
            }
        }
        removed.stream().filter(type::isInstance).map(type::cast).map(id).forEach(slots::remove);
        slots.remove(editedId);
        return Set.copyOf(slots.values());
    }
}
