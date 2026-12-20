package ru.stnovator.finassist.view.support;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.HasLabel;
import com.vaadin.flow.component.HasText;
import com.vaadin.flow.component.grid.Grid;
import io.jmix.flowui.component.UiComponentUtils;
import io.jmix.flowui.component.grid.DataGrid;
import io.jmix.flowui.component.grid.headerfilter.DataGridHeaderFilter;
import io.jmix.flowui.event.view.ViewOpenedEvent;
import org.springframework.context.event.EventListener;
import ru.stnovator.finassist.service.OperationCurrencyService;

import java.util.ArrayList;
import java.util.Set;
import java.util.function.Consumer;

@org.springframework.stereotype.Component
public class OperationCurrencyLabels {
    private static final Set<String> FIELDS = Set.of("amountField", "totalAmountField", "amountBeforeField",
            "amountAdjustmentField", "amountAfterField");
    private static final Set<String> COLUMNS = Set.of("amount", "totalAmount");
    private final OperationCurrencyService currency;

    public OperationCurrencyLabels(OperationCurrencyService currency) {
        this.currency = currency;
    }

    @EventListener
    public void onViewOpened(ViewOpenedEvent event) {
        var view = event.getSource();
        if (!view.getClass().getPackageName().startsWith("ru.stnovator.finassist.view.")) return;
        var labels = new ArrayList<Consumer<String>>();
        for (var component : UiComponentUtils.getComponents(view)) {
            if (component instanceof HasLabel field && component.getId().filter(FIELDS::contains).isPresent()) {
                labels.add(code -> field.setLabel(heading(component, field.getLabel(), code)));
            } else if (component instanceof DataGrid<?> grid) {
                for (String key : COLUMNS) {
                    var column = grid.getColumnByKey(key);
                    if (column != null) labels.add(code -> updateColumn(column, code));
                }
            }
        }
        if (!labels.isEmpty()) {
            String code = currency.currentCode();
            labels.forEach(label -> label.accept(code));
        }
    }

    private void updateColumn(Grid.Column<?> column, String code) {
        if (column.getHeaderComponent() instanceof DataGridHeaderFilter filter && filter.getHeader() instanceof HasText text) {
            text.setText(heading(column, text.getText(), code));
        } else {
            column.setHeader(heading(column, column.getHeaderText(), code));
        }
    }

    private record BaseLabel(String text) {}

    private String heading(Component owner, String original, String code) {
        BaseLabel base = ComponentUtil.getData(owner, BaseLabel.class);
        if (base == null) {
            base = new BaseLabel(original);
            ComponentUtil.setData(owner, BaseLabel.class, base);
        }
        return base.text() + ", " + code;
    }
}
