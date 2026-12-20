package ru.stnovator.finassist.service;

import io.jmix.appsettings.AppSettings;
import io.jmix.core.DataManager;
import io.jmix.core.security.SystemAuthenticator;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.annotation.DirtiesContext;
import ru.stnovator.finassist.entity.OperationCurrencySettings;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class OperationCurrencyRestartTest {
    @Autowired private ApplicationContext context;
    @Autowired private SystemAuthenticator authentication;
    @Autowired private AppSettings settings;
    @Autowired private OperationCurrencyService currency;
    @Autowired private DataManager data;
    private ApplicationContext original;

    @BeforeAll
    void saveSettingBeforeRestart() {
        original = context;
        authentication.runWithUser("admin", () -> {
            var value = settings.load(OperationCurrencySettings.class);
            value.setCurrencyCode("EUR");
            settings.save(value);
        });
    }

    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.BEFORE_METHOD)
    void newApplicationContextReadsPersistedCurrency() {
        assertThat(context).isNotSameAs(original);
        assertThat(authentication.withUser("admin", currency::currentCode)).isEqualTo("EUR");
    }

    @AfterAll
    void removeSetting() {
        authentication.runWithUser("admin", () ->
                data.load(OperationCurrencySettings.class).id(1).optional().ifPresent(data::remove));
    }
}
