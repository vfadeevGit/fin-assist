package ru.stnovator.finassist.view.addendum;

import com.vaadin.flow.component.button.Button;
import io.jmix.core.DataManager;
import io.jmix.core.security.SystemAuthenticator;
import io.jmix.flowui.ViewNavigators;
import io.jmix.flowui.DialogWindows;
import io.jmix.flowui.component.grid.DataGrid;
import io.jmix.flowui.component.grid.headerfilter.DataGridHeaderFilter;
import io.jmix.flowui.component.propertyfilter.PropertyFilter;
import io.jmix.flowui.component.tabsheet.JmixTabSheet;
import io.jmix.flowui.model.CollectionContainer;
import io.jmix.flowui.model.DataContext;
import io.jmix.flowui.testassist.*;
import io.jmix.flowui.view.ViewControllerUtils;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import ru.stnovator.finassist.FinAssistApplication;
import ru.stnovator.finassist.entity.*;
import ru.stnovator.finassist.test_support.RelatedFixtures;
import ru.stnovator.finassist.view.contract.ContractDetailView;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@UiTest
@SpringBootTest(classes = {FinAssistApplication.class, FlowuiTestAssistConfiguration.class})
class AddendumWorkflowUiTest {
    @Autowired DataManager data;
    @Autowired SystemAuthenticator auth;
    @Autowired ViewNavigators navigators;
    @Autowired DialogWindows dialogs;
    @Autowired io.jmix.core.AccessManager accessManager;
    @Autowired io.jmix.core.Messages messages;
    RelatedFixtures fixtures;
    Addendum addendum;

    @BeforeEach void setup() {
        fixtures = new RelatedFixtures(data, auth);
        addendum = data.create(Addendum.class);
        addendum.setContract(fixtures.contract);
        addendum.setEffectiveDate(LocalDate.of(2026, 3, 1));
        addendum.setNumber("3");
        addendum = fixtures.save(addendum);
    }

    @AfterEach void cleanup() { fixtures.close(); }

    @Test void contractAddendaGridIsNotCappedAtEightRows() {
        navigators.detailView(UiTestUtils.getCurrentView(), Contract.class).editEntity(fixtures.contract).navigate();
        DataGrid<Addendum> grid = UiTestUtils.getComponent(UiTestUtils.getCurrentView(), "addendaDataGrid");
        assertThat(grid.getHeight()).isEqualTo("100%");
    }

    @Test void contractHeaderOffersMatchesByPartialNumber() {
        navigators.view(UiTestUtils.getCurrentView(), AddendumListView.class).navigate();
        DataGrid<Addendum> grid = UiTestUtils.getComponent(UiTestUtils.getCurrentView(), "addendaDataGrid");
        var header = (DataGridHeaderFilter) grid.getColumnByKey("contract").getHeaderComponent();
        header.getPropertyFilter().setOperation(PropertyFilter.Operation.IN_LIST);
        header.getPropertyFilter().setOperation(PropertyFilter.Operation.EQUAL);
        var field = header.getPropertyFilter().getValueComponent();
        assertThat(field).isInstanceOf(com.vaadin.flow.component.combobox.ComboBox.class);
        @SuppressWarnings("unchecked")
        var combo = (com.vaadin.flow.component.combobox.ComboBox<Contract>) field;
        var query = new com.vaadin.flow.data.provider.Query<Contract, String>(
                0, 20, java.util.List.of(), null, fixtures.contract.getInternalID().substring(3));
        @SuppressWarnings("unchecked")
        var provider = (com.vaadin.flow.data.provider.DataProvider<Contract, String>) combo.getDataProvider();
        assertThat(provider.fetch(query)).contains(fixtures.contract);
        var literalUnderscore = new com.vaadin.flow.data.provider.Query<Contract, String>(
                0, 20, java.util.List.of(), null, "rel_ted-");
        assertThat(provider.fetch(literalUnderscore)).doesNotContain(fixtures.contract);
    }

    @Test void financeManagerCanOpenAllCorrectionAndShipmentPlanDialogs() {
        var context = org.springframework.security.core.context.SecurityContextHolder.getContext();
        var original = context.getAuthentication();
        try {
            User manager = data.create(User.class);
            manager.setUsername("addendum-manager");
            ru.stnovator.finassist.test_support.DashboardFixtures.authenticate(manager, "ROLE_finance-manager-role", "ROLE_ui-minimal");
            for (String id : java.util.List.of("PaymentScheduleCorrection.detail", "PaymentScheduleCorrectionItem.detail",
                    "ShipmentScheduleCorrection.detail", "ShipmentScheduleCorrectionItem.detail", "ShipmentScheduleItem.detail")) {
                var view = new io.jmix.flowui.accesscontext.UiShowViewContext(id);
                accessManager.applyRegisteredConstraints(view);
                assertThat(view.isPermitted()).as(id).isTrue();
            }
        } finally {
            context.setAuthentication(original);
        }
    }

    @Test void newPaymentCorrectionExcludesOccupiedProject() {
        var existing = data.create(PaymentScheduleCorrection.class);
        existing.setProject(fixtures.project);
        existing.setAddendum(addendum);
        fixtures.save(existing);
        var dialog = dialogs.detail(UiTestUtils.getCurrentView(), PaymentScheduleCorrection.class)
                .newEntity().withInitializer(draft -> draft.setAddendum(addendum)).open();
        CollectionContainer<Project> projects = ViewControllerUtils.getViewData(dialog.getView())
                .getContainer("projectsDc");
        assertThat(projects.getItems()).doesNotContain(fixtures.project);
    }

    @Test void affectedProjectsFollowOnlyThisAddendumsCorrections() {
        var other = data.create(Addendum.class);
        other.setContract(fixtures.contract);
        other.setNumber("4");
        other.setEffectiveDate(addendum.getEffectiveDate().plusDays(1));
        other = fixtures.save(other);
        var otherPayment = data.create(PaymentScheduleCorrection.class);
        otherPayment.setAddendum(other);
        otherPayment.setProject(fixtures.project);
        fixtures.save(otherPayment);
        assertThat(affectedProjectsCell().getElement().getTextRecursively()).contains("Нет проектов");
        var shipment = data.create(ShipmentScheduleCorrection.class);
        shipment.setAddendum(addendum);
        shipment.setProject(fixtures.project);
        fixtures.save(shipment);
        assertThat(affectedProjectsCell().getElement().getTextRecursively()).isEqualTo(fixtures.project.getName());

        var duplicate = data.create(PaymentScheduleCorrection.class);
        duplicate.setAddendum(addendum);
        duplicate.setProject(fixtures.project);
        fixtures.save(duplicate);
        var second = data.create(Project.class);
        second.setName("Альфа");
        second.setLineOfBusiness(fixtures.project.getLineOfBusiness());
        second.setContract(fixtures.contract);
        second = fixtures.save(second);
        var payment = data.create(PaymentScheduleCorrection.class);
        payment.setAddendum(addendum);
        payment.setProject(second);
        fixtures.save(payment);
        var cell = affectedProjectsCell();
        assertThat(cell.getChildren().map(component -> component.getElement().getTextRecursively()))
                .containsExactlyInAnyOrder(fixtures.project.getName(), second.getName());
    }

    @io.jmix.security.role.annotation.RowLevelRole(name = "Hidden shipment correction", code = "addendum-hidden-shipment")
    public interface HiddenShipment {
        @io.jmix.security.role.annotation.JpqlRowLevelPolicy(entityClass = ShipmentScheduleCorrection.class, where = "1 = 0")
        void hidden();
    }

    @Test void savingOtherTermsDoesNotRevealAHiddenShipmentProject() {
        var shipment = data.create(ShipmentScheduleCorrection.class);
        shipment.setAddendum(addendum);
        shipment.setProject(fixtures.project);
        fixtures.save(shipment);
        var context = org.springframework.security.core.context.SecurityContextHolder.getContext();
        var original = context.getAuthentication();
        try {
            User manager = data.create(User.class);
            manager.setUsername("restricted-manager");
            ru.stnovator.finassist.test_support.DashboardFixtures.authenticate(manager, "ROLE_system-full-access",
                    "ROW_LEVEL_ROLE_addendum-hidden-shipment");
            assertThat(affectedProjectsCell().getElement().getTextRecursively()).contains("Нет проектов");
            ContractDetailView contract = UiTestUtils.getCurrentView();
            UiTestUtils.<JmixTabSheet>getComponent(contract, "contractTabs").setSelectedIndex(1);
            DataGrid<Addendum> grid = UiTestUtils.getComponent(contract, "addendaDataGrid");
            grid.select(grid.getItems().getItems().iterator().next());
            UiTestUtils.<Button>getComponent(contract, "editAddendumBtn").click();
            AddendumDetailView editor = UiTestUtils.getLastOpenedViewDialog();
            editor.getEditedEntity().setNumber("3-ред");
            editor.closeWithSave();
            assertThat(renderAffectedProjects(grid).getElement().getTextRecursively()).contains("Нет проектов");
        } finally {
            context.setAuthentication(original);
        }
    }

    private com.vaadin.flow.component.Component affectedProjectsCell() {
        navigators.detailView(UiTestUtils.getCurrentView(), Contract.class).editEntity(fixtures.contract).navigate();
        DataGrid<Addendum> grid = UiTestUtils.getComponent(UiTestUtils.getCurrentView(), "addendaDataGrid");
        return renderAffectedProjects(grid);
    }

    @SuppressWarnings("unchecked")
    private com.vaadin.flow.component.Component renderAffectedProjects(DataGrid<Addendum> grid) {
        var column = grid.getColumnByKey("affectedProjects");
        assertThat(column).isNotNull();
        var renderer = (com.vaadin.flow.data.renderer.ComponentRenderer<com.vaadin.flow.component.Component, Addendum>)
                column.getRenderer();
        return renderer.createComponent(addendum);
    }

    @Test void independentlySavedPaymentCorrectionLeavesConflictingDraftOpen() {
        var editor = dialogs.detail(UiTestUtils.getCurrentView(), Addendum.class)
                .withViewClass(AddendumDetailView.class).editEntity(addendum).open().getView();
        DataContext context = ViewControllerUtils.getViewData(editor).getDataContext();
        var draft = context.create(PaymentScheduleCorrection.class);
        draft.setAddendum(editor.getEditedEntity());
        draft.setProject(fixtures.project);
        CollectionContainer<PaymentScheduleCorrection> rows = ViewControllerUtils.getViewData(editor)
                .getContainer("paymentScheduleCorrectionsDc");
        rows.getMutableItems().add(draft);

        var winner = data.create(PaymentScheduleCorrection.class);
        winner.setProject(fixtures.project);
        winner.setAddendum(addendum);
        fixtures.save(winner);
        assertThatThrownBy(editor::closeWithSave).hasStackTraceContaining("idx_payment_schedule_correction_addendum_project");
        assertThat(messages.getMessage("databaseUniqueConstraintViolation.IDX_PAYMENT_SCHEDULE_CORRECTION_ADDENDUM_PROJECT"))
                .contains("уже есть корректировка оплат");
        assertThat((Object) UiTestUtils.getLastOpenedViewDialog()).isSameAs(editor);
        assertThat(rows.getItems()).contains(draft);
        rows.getMutableItems().remove(draft);
        context.remove(draft);
        editor.getEditedEntity().setNumber("3-испр");
        editor.closeWithSave();
        assertThat(data.load(Addendum.class).id(addendum.getId()).one().getNumber()).isEqualTo("3-испр");
        assertThat(data.load(PaymentScheduleCorrection.class).query("e.addendum = :owner")
                .parameter("owner", addendum).list()).extracting(PaymentScheduleCorrection::getId)
                .containsExactly(winner.getId());
    }

    @Test void reopeningAnAddendumKeepsUnsavedCorrectionSlotsFromItsContract() {
        navigators.detailView(UiTestUtils.getCurrentView(), Contract.class).editEntity(fixtures.contract).navigate();
        ContractDetailView contract = UiTestUtils.getCurrentView();
        UiTestUtils.<JmixTabSheet>getComponent(contract, "contractTabs").setSelectedIndex(1);
        DataGrid<Addendum> grid = UiTestUtils.getComponent(contract, "addendaDataGrid");
        grid.select(addendum);
        Button open = UiTestUtils.getComponent(contract, "editAddendumBtn");
        open.click();
        AddendumDetailView editor = UiTestUtils.getLastOpenedViewDialog();
        DataContext context = ViewControllerUtils.getViewData(editor).getDataContext();
        var correction = context.create(PaymentScheduleCorrection.class);
        correction.setProject(fixtures.project);
        correction.setAddendum(editor.getEditedEntity());
        CollectionContainer<PaymentScheduleCorrection> rows = ViewControllerUtils.getViewData(editor)
                .getContainer("paymentScheduleCorrectionsDc");
        rows.getMutableItems().add(correction);
        editor.closeWithSave();
        open.click();
        AddendumDetailView reopened = UiTestUtils.getLastOpenedViewDialog();
        UiTestUtils.<JmixTabSheet>getComponent(reopened, "correctionsTabs").setSelectedIndex(2);
        assertThat(UiTestUtils.<Button>getComponent(reopened, "createPaymentCorrectionBtn").isEnabled()).isFalse();
    }

    @Test void contractEditOpensAddendumWithoutLeavingTheContract() {
        navigators.detailView(UiTestUtils.getCurrentView(), Contract.class).editEntity(fixtures.contract).navigate();
        ContractDetailView contract = UiTestUtils.getCurrentView();
        UiTestUtils.<JmixTabSheet>getComponent(contract, "contractTabs").setSelectedIndex(1);
        DataGrid<Addendum> grid = UiTestUtils.getComponent(contract, "addendaDataGrid");
        contract.getEditedEntity().setInternalID("unsaved-contract-number");
        grid.select(addendum);
        UiTestUtils.<Button>getComponent(contract, "editAddendumBtn").click();
        AddendumDetailView editor = UiTestUtils.getLastOpenedViewDialog();
        assertThat(editor.getEditedEntity()).isEqualTo(addendum);
        editor.closeWithDiscard();
        assertThat((Object) UiTestUtils.getCurrentView()).isSameAs(contract);
        assertThat(contract.getEditedEntity().getInternalID()).isEqualTo("unsaved-contract-number");
        assertThat(data.load(Contract.class).id(fixtures.contract.getId()).one().getInternalID())
                .isNotEqualTo("unsaved-contract-number");
        assertThat(grid.getSingleSelectedItem()).isEqualTo(addendum);
    }

    @Test void registerProvidesContractGroupHeadingsAlongsideDocumentFilters() {
        var second = data.create(Addendum.class);
        second.setContract(fixtures.contract);
        second.setEffectiveDate(addendum.getEffectiveDate().plusDays(1));
        second.setNumber("1");
        fixtures.save(second);
        try (var other = new RelatedFixtures(data, auth)) {
            var middle = data.create(Addendum.class);
            middle.setContract(other.contract);
            middle.setEffectiveDate(addendum.getEffectiveDate());
            middle.setNumber("2");
            other.save(middle);
            verifyGroupedSort(other.contract);
        }
    }

    private void verifyGroupedSort(Contract other) {
        navigators.view(UiTestUtils.getCurrentView(), AddendumListView.class).navigate();
        AddendumListView register = UiTestUtils.getCurrentView();
        DataGrid<Addendum> grid = UiTestUtils.getComponent(register, "addendaDataGrid");
        assertThat(grid.getColumnByKey("contract").getHeaderComponent()).isInstanceOf(DataGridHeaderFilter.class);
        assertThat(grid.getColumnByKey("number").getHeaderComponent()).isNotNull();
        CollectionContainer<Addendum> documents = ViewControllerUtils.getViewData(register).getContainer("addendaDc");
        documents.getSorter().sort(io.jmix.core.Sort.by("number"));
        var contracts = documents.getItems().stream().map(Addendum::getContract)
                .filter(c -> c.equals(fixtures.contract) || c.equals(other)).toList();
        assertThat(contracts).hasSize(3);
        assertThat(contracts.indexOf(fixtures.contract) + 1).isEqualTo(contracts.lastIndexOf(fixtures.contract));
    }

    @Test void registerKeepsDateFilterWhenAnEditedDocumentNoLongerMatches() {
        navigators.view(UiTestUtils.getCurrentView(), AddendumListView.class).navigate();
        AddendumListView register = UiTestUtils.getCurrentView();
        DataGrid<Addendum> grid = UiTestUtils.getComponent(register, "addendaDataGrid");
        var date = (DataGridHeaderFilter) grid.getColumnByKey("effectiveDate").getHeaderComponent();
        @SuppressWarnings("unchecked")
        PropertyFilter<LocalDate> filter = (PropertyFilter<LocalDate>) date.getPropertyFilter();
        filter.setOperation(PropertyFilter.Operation.EQUAL);
        filter.setValue(addendum.getEffectiveDate());
        date.apply();
        grid.select(addendum);
        UiTestUtils.<Button>getComponent(register, "editBtn").click();
        AddendumDetailView editor = UiTestUtils.getLastOpenedViewDialog();
        editor.getEditedEntity().setEffectiveDate(addendum.getEffectiveDate().plusDays(1));
        editor.closeWithSave();
        assertThat((Object) UiTestUtils.getCurrentView()).isSameAs(register);
        assertThat(filter.getValue()).isEqualTo(LocalDate.of(2026, 3, 1));
        assertThat(grid.getItems().getItems()).doesNotContain(addendum);
    }

    @Test void opensSelectedProjectsExistingShipmentPlan() {
        navigators.detailView(UiTestUtils.getCurrentView(), Contract.class).editEntity(fixtures.contract).navigate();
        ContractDetailView contract = UiTestUtils.getCurrentView();
        UiTestUtils.<DataGrid<Project>>getComponent(contract, "projectsDataGrid").select(fixtures.project);
        Button action = UiTestUtils.getComponent(contract, "shipmentPlanBtn");
        assertThat(action.isEnabled()).isTrue();
        action.click();
        ru.stnovator.finassist.view.shipmentschedule.ShipmentScheduleDetailView plan =
                UiTestUtils.getLastOpenedViewDialog();
        assertThat(plan.getEditedEntity().getId()).isEqualTo(fixtures.shipment.getId());
    }
}
