package ru.stnovator.finassist.security;

import io.jmix.core.Messages;
import io.jmix.core.event.EntitySavingEvent;
import org.springframework.context.event.EventListener;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import ru.stnovator.finassist.entity.OperationCurrencySettings;
import ru.stnovator.finassist.entity.User;

import java.util.Currency;

@Component
public class OperationCurrencyWriteGuard {
    private final Messages messages;

    public OperationCurrencyWriteGuard(Messages messages) {
        this.messages = messages;
    }

    @EventListener
    public void onSave(EntitySavingEvent<OperationCurrencySettings> event) {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof User)
                || authentication.getAuthorities().stream()
                .noneMatch(role -> role.getAuthority().equals("ROLE_" + FullAccessRole.CODE))) {
            throw new AccessDeniedException(messages.getMessage("ru.stnovator.finassist/currency.adminOnly"));
        }
        String code = event.getEntity().getCurrencyCode();
        if (code == null || Currency.getAvailableCurrencies().stream().noneMatch(c -> c.getCurrencyCode().equals(code))) {
            throw new IllegalArgumentException(messages.getMessage("ru.stnovator.finassist/currency.invalid"));
        }
    }
}
