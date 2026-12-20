package ru.stnovator.finassist.view;

import com.vaadin.flow.component.HasText;
import com.vaadin.flow.component.HasLabel;
import io.jmix.appsettings.AppSettings;
import io.jmix.core.DataManager;
import io.jmix.flowui.ViewNavigators;
import io.jmix.flowui.component.grid.DataGrid;
import io.jmix.flowui.component.grid.headerfilter.DataGridHeaderFilter;
import io.jmix.flowui.testassist.FlowuiTestAssistConfiguration;
import io.jmix.flowui.testassist.UiTest;
import io.jmix.flowui.testassist.UiTestUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import ru.stnovator.finassist.FinAssistApplication;
import ru.stnovator.finassist.entity.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

@UiTest
@SpringBootTest(classes = {FinAssistApplication.class, FlowuiTestAssistConfiguration.class})
class OperationCurrencyUiTest {
    @Autowired private AppSettings settings;
    @Autowired private DataManager data;
    @Autowired private ViewNavigators navigators;

    @AfterEach
    void cleanUp() {
        data.load(OperationCurrencySettings.class).id(1).optional().ifPresent(data::remove);
    }

    @Test
    void administratorCanOpenApplicationSettings() {
        navigators.view(UiTestUtils.getCurrentView(), "appSettings.view").navigate();
        assertThat(UiTestUtils.getCurrentView().getId()).contains("appSettings.view");
    }

    private void configureEuro() {
        var value = settings.load(OperationCurrencySettings.class);
        value.setCurrencyCode("EUR");
        settings.save(value);
    }

    @Test
    void contractAmountHeadingKeepsItsFilterAndShowsTheConfiguredCode() {
        configureEuro();
        var context = org.springframework.security.core.context.SecurityContextHolder.getContext();
        var original = context.getAuthentication();
        try {
            User reader = data.create(User.class);
            reader.setUsername("currency-view-reader");
            ru.stnovator.finassist.test_support.DashboardFixtures.authenticate(reader, "ROLE_finance-manager-role", "ROLE_ui-minimal");
            navigators.view(UiTestUtils.getCurrentView(), "Contract.list").navigate();
            DataGrid<?> grid = UiTestUtils.getComponent(UiTestUtils.getCurrentView(), "contractsDataGrid");
            var filter = (DataGridHeaderFilter) grid.getColumnByKey("totalAmount").getHeaderComponent();
            assertThat(((HasText) filter.getHeader()).getText()).endsWith(", EUR");
        } finally {
            context.setAuthentication(original);
        }
    }

    @ParameterizedTest
    @CsvSource({"PaymentScheduleItem,paymentScheduleItemsDataGrid", "ShipmentScheduleItem,shipmentScheduleItemsDataGrid",
            "PaymentScheduleCorrectionItem,paymentScheduleCorrectionItemsDataGrid",
            "ShipmentScheduleCorrectionItem,shipmentScheduleCorrectionItemsDataGrid"})
    void itemListLabelsNumericColumn(String entity, String gridId) {
        configureEuro();
        navigators.view(UiTestUtils.getCurrentView(), entity + ".list").navigate();
        DataGrid<?> grid = UiTestUtils.getComponent(UiTestUtils.getCurrentView(), gridId);
        assertThat(grid.getColumnByKey("amount").getHeaderText()).endsWith(", EUR");
    }

    @ParameterizedTest
    @CsvSource({"Contract,totalAmountField", "Addendum,amountBeforeField", "PaymentScheduleItem,amountField",
            "ShipmentScheduleItem,amountField", "PaymentScheduleCorrectionItem,amountField",
            "ShipmentScheduleCorrectionItem,amountField", "Project,paymentScheduleItemsDataGrid",
            "PaymentSchedule,paymentScheduleItemsDataGrid", "ShipmentSchedule,shipmentScheduleItemsDataGrid",
            "PaymentScheduleCorrection,paymentScheduleCorrectionItemsDataGrid",
            "ShipmentScheduleCorrection,shipmentScheduleCorrectionItemsDataGrid"})
    void detailLabelsMoneyEvenBeforeRowsAreAdded(String entity, String componentId) throws ClassNotFoundException {
        configureEuro();
        Class<?> type = Class.forName(Contract.class.getPackageName() + "." + entity);
        navigators.detailView(UiTestUtils.getCurrentView(), type).newEntity().navigate();
        var component = UiTestUtils.getComponent(UiTestUtils.getCurrentView(), componentId);
        String label = component instanceof DataGrid<?> grid ? grid.getColumnByKey("amount").getHeaderText()
                : ((HasLabel) component).getLabel();
        assertThat(label).endsWith(", EUR");
    }
}
