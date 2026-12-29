package ru.stnovator.finassist.view.contract;

import ru.stnovator.finassist.view.support.DetailViewPresentation;
import io.jmix.flowui.view.DialogMode;

import com.vaadin.flow.component.ClickEvent;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.data.renderer.ComponentRenderer;
import io.jmix.core.AccessManager;
import io.jmix.core.DataManager;
import io.jmix.core.EntityStates;
import io.jmix.core.Metadata;
import io.jmix.core.UnconstrainedDataManager;
import io.jmix.core.accesscontext.CrudEntityContext;
import io.jmix.core.accesscontext.InMemoryCrudEntityContext;
import org.springframework.context.ApplicationContext;
import io.jmix.flowui.action.SecuredBaseAction;
import io.jmix.flowui.view.DialogWindow;
import io.jmix.flowui.view.StandardOutcome;
import io.jmix.flowui.DialogWindows;
import io.jmix.flowui.accesscontext.UiShowViewContext;
import io.jmix.flowui.model.CollectionContainer;
import io.jmix.flowui.view.Install;
import io.jmix.flowui.component.grid.DataGrid;
import io.jmix.flowui.component.textfield.JmixBigDecimalField;
import io.jmix.flowui.exception.ValidationException;
import io.jmix.flowui.view.MessageBundle;
import io.jmix.flowui.view.EditedEntityContainer;
import io.jmix.flowui.view.StandardDetailView;
import io.jmix.flowui.view.Subscribe;
import io.jmix.flowui.view.ViewController;
import io.jmix.flowui.view.ViewDescriptor;
import io.jmix.flowui.view.ViewComponent;
import org.springframework.beans.factory.annotation.Autowired;
import ru.stnovator.finassist.entity.Addendum;
import ru.stnovator.finassist.entity.Contract;
import ru.stnovator.finassist.entity.PaymentScheduleCorrection;
import ru.stnovator.finassist.entity.Project;
import ru.stnovator.finassist.entity.ShipmentSchedule;
import ru.stnovator.finassist.entity.ShipmentScheduleCorrection;
import ru.stnovator.finassist.service.RelatedDataAccess;
import ru.stnovator.finassist.view.addendum.AddendumDetailView;
import ru.stnovator.finassist.view.main.MainView;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import java.util.Comparator;
import java.util.UUID;

@DialogMode(width = "64rem", height = "min(52rem, calc(100dvh - 6rem))", maxWidth = "calc(100vw - 2rem)", keepInViewport = true, resizable = true)
@Route(value = "contracts/:id", layout = MainView.class)
@ViewController("Contract.detail")
@ViewDescriptor("contract-detail-view.xml")
@EditedEntityContainer("contractDc")
public class ContractDetailView extends StandardDetailView<Contract> {
    @Autowired
    private DetailViewPresentation detailViewPresentation;

    @Subscribe
    public void onPresentationReady(final ReadyEvent event) {
        detailViewPresentation.initialize(this);
        saveContractHint.setVisible(states.isNew(getEditedEntity()));
        addendaDataGrid.getAction("create").refreshState();
        refreshCounts();
    }

    @ViewComponent
    private JmixBigDecimalField paymentDaysField;
    @ViewComponent
    private MessageBundle messageBundle;

    @Subscribe
    public void onInit(final InitEvent event) {
        ((SecuredBaseAction<?>) addendaDataGrid.getAction("create")).addEnabledRule(
                () -> getEditedEntityOrNull() != null && !states.isNew(getEditedEntity()));
        addCorrectionColumn(1, "shipmentCorrections", ShipmentScheduleCorrection.class);
        addCorrectionColumn(2, "paymentCorrections", PaymentScheduleCorrection.class);
        showShipmentProjects = access.canRead(Project.class, "name")
                && access.canRead(ShipmentScheduleCorrection.class, "addendum", "project");
        showPaymentProjects = access.canRead(Project.class, "name")
                && access.canRead(PaymentScheduleCorrection.class, "addendum", "project");
        if (showShipmentProjects || showPaymentProjects) {
            addendaDataGrid.addColumn(new ComponentRenderer<>(this::renderAffectedProjects))
                    .setKey("affectedProjects").setHeader(messageBundle.getMessage("affectedProjects")).setFlexGrow(2);
        }
        projectsDataGrid.addSelectionListener(e -> refreshPlanAction());
        paymentDaysField.addValidator(value -> {
            if (value != null && value.stripTrailingZeros().scale() > 0) {
                throw new ValidationException(messageBundle.getMessage("wholePaymentDays"));
            }
        });
    }

    @ViewComponent
    private DataGrid<Addendum> addendaDataGrid;

    @ViewComponent private DataGrid<Project> projectsDataGrid;
    @ViewComponent private CollectionContainer<Addendum> addendaDc;
    @ViewComponent private Button shipmentPlanBtn;
    @ViewComponent private Span saveContractHint;
    @Autowired private DialogWindows dialogs;
    @Autowired private EntityStates states;
    @Autowired private RelatedDataAccess access;
    @Autowired private AccessManager accessManager;
    @Autowired private ApplicationContext applicationContext;
    @Autowired private Metadata metadata;
    @Autowired private DataManager data;
    @Autowired private UnconstrainedDataManager unconstrained;
    private final Map<UUID, Integer> shipments = new HashMap<>();
    private final Map<UUID, Integer> payments = new HashMap<>();
    private final Map<UUID, Set<UUID>> projectIds = new HashMap<>();
    private final Map<UUID, Project> visibleProjects = new HashMap<>();
    private boolean showShipmentProjects;
    private boolean showPaymentProjects;
    private int requestedTab;
    private Addendum priorSelection;
    private boolean shortcutOpen;

    private void addCorrectionColumn(int tab, String key, Class<?> type) {
        if (!access.canRead(type, "addendum")) return;
        var counts = tab == 1 ? shipments : payments;
        addendaDataGrid.addColumn(new ComponentRenderer<>(row -> {
            String count = Integer.toString(counts.getOrDefault(row.getId(), 0));
            var edit = addendaDataGrid.getAction("edit");
            if (!edit.isVisible()) return new Span(count);
            return new Button(count, e -> {
                var previous = addendaDataGrid.getSingleSelectedItem();
                addendaDataGrid.select(row);
                edit.refreshState();
                if (!edit.isEnabled()) {
                    restoreSelection(previous);
                    return;
                }
                shortcutOpen = true;
                priorSelection = previous;
                requestedTab = tab;
                try {
                    edit.actionPerform(addendaDataGrid);
                } finally {
                    requestedTab = 0;
                }
            });
        })).setKey(key).setHeader(messageBundle.getMessage(key));
    }

    @Install(to = "addendaDataGrid.edit", subject = "afterCloseHandler")
    private void afterEditorClose(DialogWindow.AfterCloseEvent<AddendumDetailView> event) {
        if (shortcutOpen && !event.closedWith(StandardOutcome.SAVE)) restoreSelection(priorSelection);
        shortcutOpen = false;
        priorSelection = null;
    }

    private void restoreSelection(Addendum row) {
        if (row == null) addendaDataGrid.deselectAll();
        else addendaDataGrid.select(row);
    }

    @Install(to = "addendaDataGrid.edit", subject = "viewConfigurer")
    private void configureEditor(AddendumDetailView view) {
        view.openCorrectionTab(requestedTab);
    }

    @Install(to = "addendaDataGrid.create", subject = "viewConfigurer")
    private void configureNewEditor(AddendumDetailView view) {
        view.lockContract();
    }

    @Install(to = "addendaDataGrid.edit", subject = "afterSaveHandler")
    private void afterEdit(Addendum row) { reflectDraft(row); }

    @Install(to = "addendaDataGrid.create", subject = "afterSaveHandler")
    private void afterCreate(Addendum row) { reflectDraft(row); }

    private void reflectDraft(Addendum row) {
        var ids = new HashSet<UUID>();
        boolean visible = states.isNew(row) || data.load(Addendum.class).id(row.getId()).optional().isPresent();
        shipments.remove(row.getId());
        payments.remove(row.getId());
        if (visible && access.canRead(ShipmentScheduleCorrection.class, "addendum")) {
            var rows = readableDraftRows(ShipmentScheduleCorrection.class, row.getShipmentScheduleCorrections(),
                    ShipmentScheduleCorrection::getId);
            shipments.put(row.getId(), rows.size());
            if (showShipmentProjects) rows.stream().map(ShipmentScheduleCorrection::getProject)
                    .filter(java.util.Objects::nonNull).map(Project::getId).forEach(ids::add);
        }
        if (visible && access.canRead(PaymentScheduleCorrection.class, "addendum")) {
            var rows = readableDraftRows(PaymentScheduleCorrection.class, row.getPaymentScheduleCorrections(),
                    PaymentScheduleCorrection::getId);
            payments.put(row.getId(), rows.size());
            if (showPaymentProjects) rows.stream().map(PaymentScheduleCorrection::getProject)
                    .filter(java.util.Objects::nonNull).map(Project::getId).forEach(ids::add);
        }
        projectIds.put(row.getId(), ids);
        loadVisibleProjects(ids);
        addendaDataGrid.getDataProvider().refreshItem(row);
        addendaDataGrid.select(row);
    }

    private <T> java.util.List<T> readableDraftRows(Class<T> type, java.util.List<T> rows,
                                                    java.util.function.Function<T, UUID> id) {
        if (rows == null || rows.isEmpty()) return java.util.List.of();
        var persisted = rows.stream().filter(row -> !states.isNew(row)).map(id).toList();
        var readable = new HashSet<UUID>();
        if (!persisted.isEmpty()) data.load(type).query("e.id in :ids").parameter("ids", persisted)
                .list().forEach(row -> readable.add(id.apply(row)));
        var rules = new InMemoryCrudEntityContext(metadata.getClass(type), applicationContext);
        accessManager.applyRegisteredConstraints(rules);
        return rows.stream().filter(row -> states.isNew(row)
                ? rules.isCreatePermitted(row) && rules.isReadPermitted(row) : readable.contains(id.apply(row))).toList();
    }

    private void refreshCounts() {
        shipments.clear();
        payments.clear();
        projectIds.clear();
        visibleProjects.clear();
        if (addendaDc.getItems().isEmpty()) return;
        var candidates = addendaDc.getItems().stream().map(Addendum::getId).toList();
        var ids = data.load(Addendum.class).query("e.id in :ids").parameter("ids", candidates)
                .list().stream().map(Addendum::getId).toList();
        if (ids.isEmpty()) return;
        if (access.canRead(ShipmentScheduleCorrection.class, "addendum")) {
            data.load(ShipmentScheduleCorrection.class).query("e.addendum.id in :ids").parameter("ids", ids)
                    .fetchPlan(p -> { p.add("addendum"); if (showShipmentProjects) p.add("project"); }).list()
                    .forEach(c -> {
                        UUID id = c.getAddendum().getId();
                        shipments.merge(id, 1, Integer::sum);
                        if (showShipmentProjects && c.getProject() != null)
                            projectIds.computeIfAbsent(id, k -> new HashSet<>()).add(c.getProject().getId());
                    });
        }
        if (access.canRead(PaymentScheduleCorrection.class, "addendum")) {
            data.load(PaymentScheduleCorrection.class).query("e.addendum.id in :ids").parameter("ids", ids)
                    .fetchPlan(p -> { p.add("addendum"); if (showPaymentProjects) p.add("project"); }).list()
                    .forEach(c -> {
                        UUID id = c.getAddendum().getId();
                        payments.merge(id, 1, Integer::sum);
                        if (showPaymentProjects && c.getProject() != null)
                            projectIds.computeIfAbsent(id, k -> new HashSet<>()).add(c.getProject().getId());
                    });
        }
        var all = new HashSet<UUID>();
        projectIds.values().forEach(all::addAll);
        loadVisibleProjects(all);
    }

    private void loadVisibleProjects(Set<UUID> ids) {
        if (ids.isEmpty()) return;
        // Load projects as roots so project row policies also apply to names and links.
        visibleProjects.keySet().removeAll(ids);
        data.load(Project.class).query("e.id in :ids").parameter("ids", ids)
                .fetchPlan(p -> p.add("name")).list().forEach(p -> visibleProjects.put(p.getId(), p));
    }

    private Div renderAffectedProjects(Addendum row) {
        var cell = new Div();
        cell.addClassName("affected-projects");
        var view = new UiShowViewContext("Project.detail");
        accessManager.applyRegisteredConstraints(view);
        projectIds.getOrDefault(row.getId(), Set.of()).stream().map(visibleProjects::get)
                .filter(java.util.Objects::nonNull).sorted(Comparator.comparing(Project::getName)
                        .thenComparing(Project::getId)).forEach(project -> {
                    if (view.isPermitted()) {
                        Button link = new Button(project.getName(), click -> data.load(Project.class)
                                .id(project.getId()).optional().ifPresent(current ->
                                        dialogs.detail(this, Project.class).editEntity(current).open()));
                        link.addThemeVariants(ButtonVariant.LUMO_TERTIARY_INLINE);
                        cell.add(link);
                    } else {
                        cell.add(new Span(project.getName()));
                    }
                });
        if (cell.getComponentCount() == 0) cell.setText(messageBundle.getMessage("noAffectedProjects"));
        return cell;
    }

    private ShipmentSchedule refreshPlanAction() {
        var project = projectsDataGrid.getSingleSelectedItem();
        shipmentPlanBtn.setEnabled(false);
        shipmentPlanBtn.setText(messageBundle.getMessage("createShipmentPlan"));
        var view = new UiShowViewContext("ShipmentSchedule.detail");
        accessManager.applyRegisteredConstraints(view);
        if (project == null || states.isNew(project) || !view.isPermitted()
                || !access.canRead(ShipmentSchedule.class, "project")) return null;
        var existing = data.load(ShipmentSchedule.class).query("e.project = :project")
                .parameter("project", project).optional();
        if (existing.isPresent()) {
            shipmentPlanBtn.setText(messageBundle.getMessage("openShipmentPlan"));
            shipmentPlanBtn.setEnabled(true);
            return existing.get();
        }
        var crud = new CrudEntityContext(metadata.getClass(ShipmentSchedule.class));
        accessManager.applyRegisteredConstraints(crud);
        // Never offer to create a replacement for a plan hidden by a row policy.
        var proposed = data.create(ShipmentSchedule.class);
        proposed.setProject(project);
        var rowAccess = new InMemoryCrudEntityContext(metadata.getClass(ShipmentSchedule.class), applicationContext);
        accessManager.applyRegisteredConstraints(rowAccess);
        shipmentPlanBtn.setEnabled(crud.isCreatePermitted() && rowAccess.isCreatePermitted(proposed)
                && unconstrained.loadValue("select count(s) from ShipmentSchedule s where s.project = :project", Long.class)
                .parameter("project", project).one() == 0);
        return null;
    }

    @Subscribe("shipmentPlanBtn")
    public void onShipmentPlanClick(ClickEvent<Button> event) {
        var existing = refreshPlanAction();
        if (!shipmentPlanBtn.isEnabled()) return;
        var project = projectsDataGrid.getSingleSelectedItem();
        var builder = dialogs.detail(this, ShipmentSchedule.class);
        if (existing == null) {
            builder = builder.newEntity().withInitializer(plan -> plan.setProject(project));
        } else {
            builder = builder.editEntity(existing);
        }
        builder.withAfterOpenListener(e -> {
            var field = (io.jmix.flowui.component.valuepicker.EntityPicker<?>)
                    io.jmix.flowui.component.UiComponentUtils.getComponent(e.getView(), "projectField");
            field.setReadOnly(true);
        }).withAfterCloseListener(e -> refreshPlanAction()).open();
    }
}
