package ru.stnovator.finassist.service;

import io.jmix.appsettings.AppSettings;
import org.springframework.stereotype.Service;
import ru.stnovator.finassist.entity.OperationCurrencySettings;

@Service
public class OperationCurrencyService {
    private final AppSettings settings;

    public OperationCurrencyService(AppSettings settings) {
        this.settings = settings;
    }

    public String currentCode() {
        return settings.load(OperationCurrencySettings.class).getCurrencyCode();
    }
}
