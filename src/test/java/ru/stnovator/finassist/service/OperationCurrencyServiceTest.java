package ru.stnovator.finassist.service;

import io.jmix.appsettings.AppSettings;
import io.jmix.core.DataManager;
import io.jmix.core.security.SystemAuthenticator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.access.AccessDeniedException;
import ru.stnovator.finassist.entity.OperationCurrencySettings;
import ru.stnovator.finassist.entity.User;
import ru.stnovator.finassist.test_support.DashboardFixtures;
import ru.stnovator.finassist.test_support.RelatedFixtures;
import ru.stnovator.finassist.entity.Contract;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import ru.stnovator.finassist.test_support.AuthenticatedAsAdmin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ExtendWith(AuthenticatedAsAdmin.class)
class OperationCurrencyServiceTest {
    @Autowired
    private OperationCurrencyService currency;
    @Autowired private AppSettings settings;
    @Autowired private DataManager data;
    @Autowired private SystemAuthenticator authentication;

    @AfterEach
    void removeSettings() {
        authentication.runWithUser("admin", () ->
                data.load(OperationCurrencySettings.class).id(1).optional().ifPresent(data::remove));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void financeUserCannotSaveCurrency(boolean existingSetting) {
        if (existingSetting) saveCode("EUR");
        var user = data.create(User.class);
        user.setUsername("currency-reader");
        DashboardFixtures.authenticate(user, "ROLE_finance-manager-role");
        assertThatThrownBy(() -> saveCode("USD")).isInstanceOf(AccessDeniedException.class);
        assertThat(currency.currentCode()).isEqualTo(existingSetting ? "EUR" : "RUB");
    }

    private void saveCode(String code) {
        var entity = settings.load(OperationCurrencySettings.class);
        entity.setCurrencyCode(code);
        settings.save(entity);
    }

    @Test
    void changingPersistedCodeDoesNotChangeContractAmount() {
        try (var fixture = new RelatedFixtures(data, authentication)) {
            var originalAmount = new java.math.BigDecimal("12345.67");
            fixture.contract.setTotalAmount(originalAmount);
            data.saveWithoutReload(fixture.contract);
            saveCode("EUR");
            assertThat(data.load(OperationCurrencySettings.class).id(1).one().getCurrencyCode()).isEqualTo("EUR");
            assertThat(currency.currentCode()).isEqualTo("EUR");
            assertThat(data.load(Contract.class).id(fixture.contract.getId()).one().getTotalAmount())
                    .isEqualByComparingTo(originalAmount);
        }
    }

    @Test
    void defaultsToRubWhenNoCurrencyIsConfigured() {
        assertThat(currency.currentCode()).isEqualTo("RUB");
    }
}
