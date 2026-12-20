package ru.stnovator.finassist.service;

import io.jmix.core.DataManager;
import io.jmix.core.security.SystemAuthenticator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import ru.stnovator.finassist.entity.*;
import ru.stnovator.finassist.test_support.RelatedFixtures;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

@SpringBootTest
class CorrectionEligibilityTest {
    @Autowired DataManager data;
    @Autowired SystemAuthenticator auth;
    @Autowired CorrectionEligibilityService eligibility;

    @Test void paymentSlotsIncludeOnlyLiveSiblingsOfTheSameTypeAndAddendum() {
        auth.runWithUser("admin", () -> {
            try (var fixtures = new RelatedFixtures(data, auth)) {
                var owner = addendum(fixtures, "1");
                var another = addendum(fixtures, "2");
                var existing = payment(owner, fixtures.project);
                var draft = payment(owner, fixtures.project);
                var shipment = data.create(ShipmentScheduleCorrection.class);
                shipment.setAddendum(owner);
                shipment.setProject(fixtures.project);
                var projectId = fixtures.project.getId();

                assertThat(eligibility.occupied(draft, List.of(existing), List.of())).containsExactly(projectId);
                assertThat(eligibility.occupied(shipment, List.of(existing), List.of())).isEmpty();
                var saved = fixtures.save(existing);
                assertThat(eligibility.occupied(draft, List.of(), List.of())).containsExactly(projectId);
                assertThat(eligibility.occupied(saved, List.of(), List.of())).isEmpty();
                assertThat(eligibility.occupied(draft, List.of(), List.of(saved))).isEmpty();
                assertThat(eligibility.occupied(payment(another, fixtures.project), List.of(), List.of())).isEmpty();
                assertThatThrownBy(() -> data.save(draft)).hasStackTraceContaining("idx_payment_schedule_correction_addendum_project");
                data.remove(saved);
                assertThat(eligibility.occupied(draft, List.of(), List.of())).isEmpty();
                assertThat(fixtures.save(draft).getId()).isEqualTo(draft.getId());
            }
        });
    }

    private Addendum addendum(RelatedFixtures fixtures, String number) {
        var row = data.create(Addendum.class);
        row.setNumber(number);
        row.setContract(fixtures.contract);
        row.setEffectiveDate(LocalDate.of(2026, 3, Integer.parseInt(number)));
        return fixtures.save(row);
    }

    private PaymentScheduleCorrection payment(Addendum owner, Project project) {
        var row = data.create(PaymentScheduleCorrection.class);
        row.setAddendum(owner);
        row.setProject(project);
        return row;
    }
}
