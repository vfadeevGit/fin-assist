package ru.stnovator.finassist.entity;

import io.jmix.appsettings.defaults.AppSettingsDefault;
import io.jmix.appsettings.entity.AppSettingsEntity;
import io.jmix.core.metamodel.annotation.InstanceName;
import io.jmix.core.metamodel.annotation.JmixEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotNull;

@JmixEntity
@Entity
@Table(name = "OPERATION_CURRENCY_SETTINGS")
public class OperationCurrencySettings extends AppSettingsEntity {
    @InstanceName
    @NotNull
    @AppSettingsDefault("RUB")
    @Column(name = "CURRENCY_CODE", nullable = false, length = 3)
    private String currencyCode = "RUB";

    public String getCurrencyCode() {
        return currencyCode;
    }

    public void setCurrencyCode(String currencyCode) {
        this.currencyCode = currencyCode;
    }
}
