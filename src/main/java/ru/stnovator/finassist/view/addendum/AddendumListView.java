package ru.stnovator.finassist.view.addendum;

import com.vaadin.flow.router.Route;
import com.vaadin.flow.component.combobox.ComboBox;
import io.jmix.core.DataManager;
import io.jmix.core.FetchPlan;
import io.jmix.core.metamodel.datatype.DatatypeFormatter;
import io.jmix.flowui.component.grid.headerfilter.DataGridHeaderFilter;
import io.jmix.flowui.component.propertyfilter.PropertyFilter;
import io.jmix.flowui.view.DialogMode;
import io.jmix.flowui.view.Subscribe;
import io.jmix.flowui.view.ViewComponent;
import io.jmix.flowui.component.grid.DataGrid;
import com.vaadin.flow.component.button.Button;
import io.jmix.flowui.model.CollectionLoader;
import ru.stnovator.finassist.view.support.ColumnFilterSupport;
import io.jmix.flowui.view.LookupComponent;
import io.jmix.flowui.view.StandardListView;
import io.jmix.flowui.view.ViewController;
import io.jmix.flowui.view.ViewDescriptor;
import ru.stnovator.finassist.entity.Addendum;
import ru.stnovator.finassist.entity.Contract;
import ru.stnovator.finassist.service.RelatedDataAccess;
import org.springframework.beans.factory.annotation.Autowired;
import ru.stnovator.finassist.view.main.MainView;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.data.renderer.ComponentRenderer;
import io.jmix.core.Sort;
import io.jmix.flowui.model.CollectionContainer;
import io.jmix.flowui.view.Install;

import java.util.ArrayList;

@Route(value = "addenda", layout = MainView.class)
@ViewController("Addendum.list")
@ViewDescriptor("addendum-list-view.xml")
@LookupComponent("addendaDataGrid")
@DialogMode(width = "64em")
public class AddendumListView extends StandardListView<Addendum> {
    @ViewComponent private DataGrid<Addendum> addendaDataGrid;
    @ViewComponent private CollectionLoader<Addendum> addendaDl;
    @ViewComponent private Button clearColumnFiltersBtn;
    @ViewComponent private CollectionContainer<Addendum> addendaDc;
    @Autowired private RelatedDataAccess access;
    @Autowired private DataManager dataManager;
    @Autowired private DatatypeFormatter formatter;

    @Subscribe
    public void onInit(InitEvent event) {
        var heading = addendaDataGrid.getColumnByKey("contract");
        heading.setVisible(access.canRead(Addendum.class, "contract") && access.canRead(Contract.class, "internalID"));
        if (heading.isVisible()) {
            configureContractSearch((DataGridHeaderFilter) heading.getHeaderComponent());
        }
        heading.setRenderer(new ComponentRenderer<>(row -> {
            if (!heading.isVisible() || row.getContract() == null) return new Span();
            int index = addendaDc.getItemIndex(row.getId());
            boolean first = index == 0 || (index > 0 && !row.getContract().equals(
                    addendaDc.getItems().get(index - 1).getContract()));
            return new Span(first ? row.getContract().getInternalID() : "");
        }));
        // Use the same database ordering for short filtered lists and paginated lists.
        addendaDc.setSorter(sort -> {
            var orders = new ArrayList<Sort.Order>();
            orders.add(Sort.Order.asc("contract.internalID"));
            orders.add(Sort.Order.asc("contract.id"));
            if (sort == null || sort.getOrders().isEmpty()) orders.add(Sort.Order.desc("effectiveDate"));
            else orders.addAll(sort.getOrders());
            orders.add(Sort.Order.asc("id"));
            addendaDl.setSort(Sort.by(orders));
            addendaDl.load();
        });
    }

    @SuppressWarnings("unchecked")
    private void configureContractSearch(DataGridHeaderFilter header) {
        PropertyFilter<Contract> filter = (PropertyFilter<Contract>) header.getPropertyFilter();
        installContractCombo(filter);
        filter.addOperationChangeListener(event -> {
            var operation = event.getNewOperation();
            if ((operation == PropertyFilter.Operation.EQUAL || operation == PropertyFilter.Operation.NOT_EQUAL)
                    && !(filter.getValueComponent() instanceof ComboBox<?>)) {
                installContractCombo(filter);
            }
        });
    }

    private void installContractCombo(PropertyFilter<Contract> filter) {
        ComboBox<Contract> contracts = new ComboBox<>();
        contracts.setWidthFull();
        boolean showDate = access.canRead(Contract.class, "startDate");
        contracts.setItemLabelGenerator(contract -> showDate && contract.getStartDate() != null
                ? contract.getInternalID() + " · " + formatter.formatLocalDate(contract.getStartDate())
                : contract.getInternalID());
        contracts.setItems(query -> dataManager.load(Contract.class)
                .query("select c from Contract c where locate(lower(:number), lower(c.internalID)) > 0 order by c.internalID, c.id")
                .parameter("number", query.getFilter().orElse("")).fetchPlan(FetchPlan.LOCAL)
                .firstResult(query.getOffset()).maxResults(query.getLimit()).list().stream());
        filter.setValueComponent(contracts);
    }

    @Install(to = "addendaDataGrid.edit", subject = "afterSaveHandler")
    private void afterEdit(Addendum row) { reloadPage(row); }

    @Install(to = "addendaDataGrid.create", subject = "afterSaveHandler")
    private void afterCreate(Addendum row) { reloadPage(row); }

    private void reloadPage(Addendum row) {
        addendaDl.load();
        if (addendaDc.getItems().isEmpty() && addendaDl.getFirstResult() > 0) {
            addendaDl.setFirstResult(Math.max(0, addendaDl.getFirstResult() - addendaDl.getMaxResults()));
            addendaDl.load();
        }
        addendaDataGrid.deselectAll();
        Addendum match = addendaDc.getItemOrNull(row.getId());
        if (match != null) addendaDataGrid.select(match);
    }

    @Subscribe
    public void onReady(ReadyEvent event) {
        ColumnFilterSupport.bind(addendaDataGrid, addendaDl, clearColumnFiltersBtn);
    }
}
