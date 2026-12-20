package ru.stnovator.finassist.report;

import io.jmix.reports.yarg.structure.BandData;

import io.jmix.core.DataManager;
import io.jmix.core.Messages;
import io.jmix.core.MetadataTools;
import io.jmix.reports.annotation.AvailableForRoles;
import io.jmix.reports.annotation.AvailableInViews;
import io.jmix.reports.annotation.BandDef;
import io.jmix.reports.annotation.DataSetDef;
import io.jmix.reports.annotation.DataSetDelegate;
import io.jmix.reports.annotation.EntityParameterDef;
import io.jmix.reports.annotation.InputParameterDef;
import io.jmix.reports.annotation.ReportDef;
import io.jmix.reports.annotation.TemplateDef;
import io.jmix.reports.entity.DataSetType;
import io.jmix.reports.entity.ParameterType;
import io.jmix.reports.entity.ReportOutputType;
import io.jmix.reports.yarg.loaders.ReportDataLoader;
import io.jmix.reportsflowui.role.ReportsRunRole;
import ru.stnovator.finassist.security.FinanceManagerRole;
import ru.stnovator.finassist.security.FullAccessRole;
import ru.stnovator.finassist.entity.Addendum;
import ru.stnovator.finassist.service.ContractTerms;
import ru.stnovator.finassist.service.ContractTermsService;
import ru.stnovator.finassist.ai.schedule.ScheduleImportTypes.Kind;
import ru.stnovator.finassist.service.EffectiveScheduleService;
import ru.stnovator.finassist.service.EffectiveScheduleService.Key;
import ru.stnovator.finassist.service.EffectiveScheduleService.Snapshot;
import ru.stnovator.finassist.entity.Contract;
import ru.stnovator.finassist.entity.Customer;
import ru.stnovator.finassist.entity.PaymentScheduleCorrectionItem;
import ru.stnovator.finassist.entity.PaymentScheduleItem;
import ru.stnovator.finassist.entity.Project;
import ru.stnovator.finassist.entity.ShipmentScheduleCorrectionItem;
import ru.stnovator.finassist.entity.ShipmentScheduleItem;
import ru.stnovator.finassist.view.contract.ContractListView;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.Set;
import java.util.Objects;
import java.util.stream.Collectors;

@ReportDef(
        code = "list-of-contracts",
        name = "msg://ru.stnovator.finassist.report.listOfContracts/title",
        description = "The list of contracts, groupped by customers, projects and full details about planned shipment and payment",
        uuid = "0ce06fdf-ee93-4bce-9b25-03cae4ae2ab2",
        beanName = "ListOfContractsService",
        restAccessible = true
)
@AvailableForRoles(roleClasses = {ReportsRunRole.class, FullAccessRole.class, FinanceManagerRole.class})
@AvailableInViews(viewClasses = ContractListView.class)
@TemplateDef(
        isDefault = true,
        code = "DEFAULT",
        filePath = "ru/stnovator/finassist/report/list-of-contracts.xlsx",
        outputType = ReportOutputType.XLSX,
        outputNamePattern = "list-of-contracts.xlsx"
)
@InputParameterDef(
        alias = "reportDate",
        name = "msg://ru.stnovator.finassist.report.listOfContracts/reportDate",
        type = ParameterType.DATE,
        defaultDateIsCurrent = true,
        required = true
)
@InputParameterDef(
        alias = "customer",
        name = "msg://ru.stnovator.finassist.entity/Customer",
        type = ParameterType.ENTITY,
        entity = @EntityParameterDef(entityClass = Customer.class)
)
@InputParameterDef(
        alias = "contract",
        name = "msg://ru.stnovator.finassist.entity/Contract",
        type = ParameterType.ENTITY,
        entity = @EntityParameterDef(entityClass = Contract.class)
)
@InputParameterDef(
        alias = "project",
        name = "msg://ru.stnovator.finassist.entity/Project",
        type = ParameterType.ENTITY,
        entity = @EntityParameterDef(entityClass = Project.class)
)
@InputParameterDef(
        alias = "contractListMode",
        name = "msg://ru.stnovator.finassist.report.listOfContracts/contractListMode",
        type = ParameterType.ENUMERATION,
        enumerationClass = ContractListMode.class,
        defaultValue = "BASE",
        required = true
)
@BandDef(
        name = "Root",
        root = true
)
@BandDef(
        name = "Header",
        parent = "Root",
        dataSets = @DataSetDef(
                name = "header",
                type = DataSetType.DELEGATE
        )
)
@BandDef(
        name = "Customer",
        parent = "Header",
        dataSets = @DataSetDef(
                name = "customers",
                type = DataSetType.DELEGATE
        )
)
@BandDef(
        name = "Contract",
        parent = "Customer",
        dataSets = @DataSetDef(
                name = "contracts",
                type = DataSetType.DELEGATE
        )
)
@BandDef(
        name = "Project",
        parent = "Contract",
        dataSets = @DataSetDef(
                name = "projects",
                type = DataSetType.DELEGATE
        )
)
@BandDef(
        name = "ProjectCashflowHeader",
        parent = "Project",
        dataSets = @DataSetDef(name = "cashflowHeadings", type = DataSetType.DELEGATE)
)
@BandDef(
        name = "ProjectCashflowRecord",
        parent = "Project",
        dataSets = @DataSetDef(
                name = "projectCashflowRecords",
                type = DataSetType.DELEGATE
        )
)
@BandDef(
        name = "ProjectCashflowTotal",
        parent = "Project",
        dataSets = @DataSetDef(
                name = "projectCashflowTotals",
                type = DataSetType.DELEGATE
        )
)
@BandDef(
        name = "ProjectSpacer",
        parent = "Project"
)
@BandDef(
        name = "ContractSpacer",
        parent = "Contract"
)
@BandDef(
        name = "CustomerSpacer",
        parent = "Customer"
)
public class ListOfContracts {
    private final ThreadLocal<Map<CashflowKey, CashflowComputation>> cashflowComputations =
            ThreadLocal.withInitial(HashMap::new);

    private final DataManager dataManager;
    private final MetadataTools metadataTools;
    private final Messages messages;
    private final ContractTermsService contractTermsService;
    private final ru.stnovator.finassist.service.OperationCurrencyService currency;
    private final EffectiveScheduleService effectiveScheduleService;

    public ListOfContracts(DataManager dataManager, MetadataTools metadataTools, Messages messages,
                           ContractTermsService contractTermsService, EffectiveScheduleService effectiveScheduleService,
                           ru.stnovator.finassist.service.OperationCurrencyService currency) {
        this.currency = currency;
        this.dataManager = dataManager;
        this.metadataTools = metadataTools;
        this.messages = messages;
        this.contractTermsService = contractTermsService;
        this.effectiveScheduleService = effectiveScheduleService;
    }

    @DataSetDelegate(name = "header")
    public ReportDataLoader headerDataLoader() {
        return (reportQuery, parentBand, params) -> {
            String code = currency.currentCode();
            return List.of(Map.of("reportDate", params.get("reportDate"), "currencyCode", code,
                    "title", messages.getMessage("ru.stnovator.finassist.report.listOfContracts/title") + ", " + code));
        };
    }

    @DataSetDelegate(name = "cashflowHeadings")
    public ReportDataLoader cashflowHeadings() {
        return (reportQuery, parentBand, params) -> {
            String suffix = ", " + reportCurrency(parentBand);
            return List.of(Map.of(
                    "shipmentHeading", messages.getMessage(ShipmentScheduleItem.class, "ShipmentScheduleItem.amount") + suffix,
                    "paymentHeading", messages.getMessage(PaymentScheduleItem.class, "PaymentScheduleItem.amount") + suffix));
        };
    }

    @DataSetDelegate(name = "customers")
    public ReportDataLoader customersDataLoader() {
        return (reportQuery, parentBand, params) -> {
            Customer selectedCustomer = getEntityParameter(params, "customer", Customer.class);
            Contract selectedContract = getEntityParameter(params, "contract", Contract.class);
            Project selectedProject = getEntityParameter(params, "project", Project.class);

            if (selectedProject != null) {
                Project project = loadProjectForFiltering(selectedProject.getId());
                if (project == null || !matchesSelectedContract(project, selectedContract)
                        || !matchesSelectedCustomer(project.getContract().getCustomer(), selectedCustomer)) {
                    return List.of();
                }
                return List.of(createCustomerRow(project.getContract().getCustomer()));
            }

            if (selectedContract != null) {
                Contract contract = loadContractForFiltering(selectedContract.getId());
                if (contract == null || !matchesSelectedCustomer(contract.getCustomer(), selectedCustomer)) {
                    return List.of();
                }
                return List.of(createCustomerRow(contract.getCustomer()));
            }

            if (selectedCustomer != null) {
                return List.of(createCustomerRow(selectedCustomer));
            }

            List<Customer> customers = dataManager.load(Customer.class)
                    .query("""
                            select distinct c.customer from Contract c
                            where c.customer is not null
                            order by c.customer.name
                            """)
                    .list();
            return customers.stream().map(this::createCustomerRow).toList();
        };
    }

    @DataSetDelegate(name = "contracts")
    public ReportDataLoader contractsDataLoader() {
        return (reportQuery, parentBand, params) -> {
            Contract selectedContract = getEntityParameter(params, "contract", Contract.class);
            Project selectedProject = getEntityParameter(params, "project", Project.class);
            UUID customerId = (UUID) parentBand.getData().get("customerId");

            if (selectedProject != null) {
                Project project = loadProjectForFiltering(selectedProject.getId());
                if (project == null || !project.getContract().getCustomer().getId().equals(customerId)) {
                    return List.of();
                }
                return createContractRows(List.of(project.getContract()), params, reportCurrency(parentBand));
            }

            if (selectedContract != null) {
                Contract contract = loadContractForFiltering(selectedContract.getId());
                if (contract == null || !contract.getCustomer().getId().equals(customerId)) {
                    return List.of();
                }
                return createContractRows(List.of(contract), params, reportCurrency(parentBand));
            }

            List<Contract> contracts = dataManager.load(Contract.class)
                    .query("""
                            select c from Contract c
                            where c.customer.id = :customerId
                            order by c.startDate desc, c.internalID
                            """)
                    .parameter("customerId", customerId)
                    .list();

            return createContractRows(contracts, params, reportCurrency(parentBand));
        };
    }

    @DataSetDelegate(name = "projects")
    public ReportDataLoader projectsDataLoader() {
        return (reportQuery, parentBand, params) -> {
            Project selectedProject = getEntityParameter(params, "project", Project.class);
            UUID contractId = (UUID) parentBand.getData().get("contractId");
            UUID selectedAddendumId = (UUID) parentBand.getData().get("selectedAddendumId");
            ContractListMode mode = getRequiredContractListMode(params);

            if (selectedProject != null) {
                Project project = loadProjectForFiltering(selectedProject.getId());
                if (project == null || !project.getContract().getId().equals(contractId)) {
                    return List.of();
                }
                return createProjectRows(List.of(project), selectedAddendumId, mode, params);
            }

            List<Project> projects = dataManager.load(Project.class)
                    .query("""
                            select p from Project p
                            left join fetch p.lineOfBusiness
                            where p.contract.id = :contractId
                            order by p.name
                            """)
                    .parameter("contractId", contractId)
                    .list();

            return createProjectRows(projects, selectedAddendumId, mode, params);
        };
    }

    private String reportCurrency(BandData parent) {
        for (BandData band = parent; band != null; band = band.getParentBand()) {
            if (band.getData().get("currencyCode") instanceof String code) return code;
        }
        return currency.currentCode();
    }

    @DataSetDelegate(name = "projectCashflowRecords")
    public ReportDataLoader projectCashflowRecordsDataLoader() {
        return (reportQuery, parentBand, params) -> {
            UUID projectId = (UUID) parentBand.getData().get("projectId");
            UUID shipmentAddendumId = (UUID) parentBand.getData().get("shipmentAddendumId");
            UUID paymentAddendumId = (UUID) parentBand.getData().get("paymentAddendumId");
            CashflowKey key = new CashflowKey(projectId, shipmentAddendumId, paymentAddendumId);
            CashflowComputation computation = computeCashflow(projectId, shipmentAddendumId, paymentAddendumId);
            cashflowComputations.get().put(key, computation);
            return computation.rows();
        };
    }

    @DataSetDelegate(name = "projectCashflowTotals")
    public ReportDataLoader projectCashflowTotalsDataLoader() {
        return (reportQuery, parentBand, params) -> {
            UUID projectId = (UUID) parentBand.getData().get("projectId");
            UUID shipmentAddendumId = (UUID) parentBand.getData().get("shipmentAddendumId");
            UUID paymentAddendumId = (UUID) parentBand.getData().get("paymentAddendumId");
            CashflowKey key = new CashflowKey(projectId, shipmentAddendumId, paymentAddendumId);
            CashflowComputation computation = cashflowComputations.get()
                    .computeIfAbsent(key, ignored -> computeCashflow(projectId, shipmentAddendumId, paymentAddendumId));

            Map<String, Object> map = new HashMap<>();
            map.put("shipmentTotal", computation.shipmentTotal());
            map.put("paymentTotal", computation.paymentTotal());

            cashflowComputations.get().remove(key);
            return List.of(map);
        };
    }

    private List<Map<String, Object>> createProjectRows(List<Project> projects, UUID selectedAddendumId,
                                                        ContractListMode mode, Map<String, Object> params) {
        if (mode == ContractListMode.BASE || projects.isEmpty()) {
            return projects.stream().map(project -> createProjectRow(project, selectedAddendumId, baseSourceDecision())).toList();
        }
        LocalDate reportDate = Objects.requireNonNull(getReportDate(params), "Required reportDate parameter is missing");
        Set<UUID> projectIds = projects.stream().map(Project::getId).collect(Collectors.toSet());
        Map<Key, Snapshot> snapshots = effectiveScheduleService.loadAll(projectIds, reportDate);
        Set<UUID> addendumIds = snapshots.values().stream().map(Snapshot::sourceAddendumId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<UUID, Addendum> addenda = addendumIds.isEmpty() ? Map.of() : dataManager.load(Addendum.class)
                .query("select a from Addendum a where a.id in :ids").parameter("ids", addendumIds)
                .list().stream().collect(Collectors.toMap(Addendum::getId, addendum -> addendum));
        return projects.stream().map(project -> {
            UUID shipment = snapshots.get(new Key(project.getId(), Kind.SHIPMENT)).sourceAddendumId();
            UUID payment = snapshots.get(new Key(project.getId(), Kind.PAYMENT)).sourceAddendumId();
            ProjectSourceDecision decision = shipment == null && payment == null ? baseSourceDecision()
                    : new ProjectSourceDecision(shipment, payment,
                    String.format(messages.getMessage("ru.stnovator.finassist.report.listOfContracts/cashflowSourceKinds"),
                            sourceLabel(shipment, addenda), sourceLabel(payment, addenda)));
            return createProjectRow(project, selectedAddendumId, decision);
        }).toList();
    }

    private String sourceLabel(UUID addendumId, Map<UUID, Addendum> addenda) {
        if (addendumId == null) return messages.getMessage("ru.stnovator.finassist.report.listOfContracts/cashflowKindBase");
        Addendum addendum = Objects.requireNonNull(addenda.get(addendumId), "Selected schedule source is unavailable");
        return String.format(messages.getMessage("ru.stnovator.finassist.report.listOfContracts/cashflowKindAddendum"),
                addendum.getNumber(), DateTimeFormatter.ofPattern("dd.MM.yyyy").format(addendum.getEffectiveDate()));
    }

    private Map<String, Object> createProjectRow(Project project, UUID selectedAddendumId, ProjectSourceDecision decision) {

        Map<String, Object> map = new HashMap<>();
        map.put("projectId", project.getId());
        map.put("selectedAddendumId", selectedAddendumId);
        map.put("shipmentAddendumId", decision.shipmentAddendumId());
        map.put("paymentAddendumId", decision.paymentAddendumId());
        map.put("projectName", project.getName());
        map.put("lineOfBusiness", project.getLineOfBusiness() == null ? "" : metadataTools.format(project.getLineOfBusiness()));
        map.put("cashflowSourceLabel", messages.getMessage("ru.stnovator.finassist.report.listOfContracts/cashflowSourceLabel"));
        map.put("cashflowSource", decision.sourceMessage());
        return map;
    }

    private Map<String, Object> createCustomerRow(Customer customer) {
        Map<String, Object> map = new HashMap<>();
        map.put("customerId", customer.getId());
        map.put("customerName", customer.getName());
        return map;
    }

    private List<Map<String, Object>> createContractRows(List<Contract> contracts, Map<String, Object> params, String code) {
        Map<UUID, ContractTerms> terms = getRequiredContractListMode(params) == ContractListMode.ACTUAL_WITH_ADDENDUMS
                ? contractTermsService.calculateAll(contracts.stream().map(Contract::getId).toList(), getReportDate(params))
                : Map.of();
        return contracts.stream().map(contract -> createContractRow(contract, params, code,
                terms.getOrDefault(contract.getId(), new ContractTerms(contract.getTotalAmount(), contract.getEndDate()))))
                .toList();
    }

    private Map<String, Object> createContractRow(Contract contract, Map<String, Object> params, String code, ContractTerms terms) {
        Addendum selectedAddendum = resolveSelectedAddendum(contract, params);

        Map<String, Object> map = new HashMap<>();
        map.put("contractId", contract.getId());
        map.put("currencyCode", code);
        map.put("contractHeading", messages.getMessage(Contract.class, "Contract.totalAmount") + ", " + code);
        map.put("contractInternalID", contract.getInternalID());
        map.put("contractStartDate", contract.getStartDate());
        map.put("contractEndDate", terms.endDate());
        map.put("paymentType", contract.getPaymentType() == null ? "" : messages.getMessage(contract.getPaymentType()));
        map.put("totalAmount", terms.totalAmount());
        map.put("selectedAddendumId", selectedAddendum == null ? null : selectedAddendum.getId());
        map.put("addendumInfoLabel", selectedAddendum == null
                ? ""
                : messages.getMessage("ru.stnovator.finassist.report.listOfContracts/addendumLabel"));
        map.put("addendumNumber", selectedAddendum == null ? "" : selectedAddendum.getNumber());
        map.put("addendumDateLabel", selectedAddendum == null
                ? ""
                : messages.getMessage("ru.stnovator.finassist.report.listOfContracts/addendumDateLabel"));
        map.put("addendumEffectiveDate", selectedAddendum == null ? null : selectedAddendum.getEffectiveDate());
        return map;
    }

    private Contract loadContractForFiltering(UUID contractId) {
        return dataManager.load(Contract.class)
                .query("""
                        select c from Contract c
                        join fetch c.customer
                        where c.id = :contractId
                        """)
                .parameter("contractId", contractId)
                .optional()
                .orElse(null);
    }

    private Project loadProjectForFiltering(UUID projectId) {
        return dataManager.load(Project.class)
                .query("""
                        select p from Project p
                        join fetch p.contract
                        join fetch p.contract.customer
                        left join fetch p.lineOfBusiness
                        where p.id = :projectId
                        """)
                .parameter("projectId", projectId)
                .optional()
                .orElse(null);
    }

    private boolean matchesSelectedCustomer(Customer actualCustomer, Customer selectedCustomer) {
        return selectedCustomer == null || actualCustomer.getId().equals(selectedCustomer.getId());
    }

    private boolean matchesSelectedContract(Project project, Contract selectedContract) {
        return selectedContract == null || project.getContract().getId().equals(selectedContract.getId());
    }

    private <T> T getEntityParameter(Map<String, Object> params, String alias, Class<T> entityClass) {
        Object value = params.get(alias);
        if (entityClass.isInstance(value)) {
            return entityClass.cast(value);
        }
        return null;
    }

    private ContractListMode getRequiredContractListMode(Map<String, Object> params) {
        ContractListMode mode = getContractListMode(params);
        if (mode == null) {
            throw new IllegalStateException("Required contractListMode parameter is missing");
        }
        return mode;
    }

    private ContractListMode getContractListMode(Map<String, Object> params) {
        Object value = params.get("contractListMode");
        if (value instanceof ContractListMode mode) {
            return mode;
        }
        if (value instanceof String text) {
            ContractListMode mode = ContractListMode.fromId(text);
            if (mode != null) {
                return mode;
            }
            try {
                return ContractListMode.valueOf(text);
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }
        return null;
    }

    private CashflowComputation computeCashflow(UUID projectId, UUID shipmentAddendumId, UUID paymentAddendumId) {
        TreeMap<LocalDate, CashflowDay> days = new TreeMap<>();
        BigDecimal shipmentTotal = BigDecimal.ZERO;
        BigDecimal paymentTotal = BigDecimal.ZERO;

        if (shipmentAddendumId == null) {
            List<ShipmentScheduleItem> shipmentItems = dataManager.load(ShipmentScheduleItem.class)
                    .query("""
                            select s from ShipmentScheduleItem s
                            where s.schedule.project.id = :projectId
                            order by s.itemDate
                            """)
                    .parameter("projectId", projectId)
                    .list();

            for (ShipmentScheduleItem item : shipmentItems) {
                CashflowDay day = days.computeIfAbsent(item.getItemDate(), ignored -> new CashflowDay());
                day.shipmentSum = day.shipmentSum.add(item.getAmount());
                shipmentTotal = shipmentTotal.add(item.getAmount());
            }
        } else {
            List<ShipmentScheduleCorrectionItem> shipmentItems = dataManager.load(ShipmentScheduleCorrectionItem.class)
                    .query("""
                            select s from ShipmentScheduleCorrectionItem s
                            where s.correction.project.id = :projectId
                              and s.correction.addendum.id = :addendumId
                            order by s.itemDate
                            """)
                    .parameter("projectId", projectId)
                    .parameter("addendumId", shipmentAddendumId)
                    .list();

            for (ShipmentScheduleCorrectionItem item : shipmentItems) {
                CashflowDay day = days.computeIfAbsent(item.getItemDate(), ignored -> new CashflowDay());
                day.shipmentSum = day.shipmentSum.add(item.getAmount());
                shipmentTotal = shipmentTotal.add(item.getAmount());
            }
        }

        if (paymentAddendumId == null) {
            List<PaymentScheduleItem> paymentItems = dataManager.load(PaymentScheduleItem.class)
                    .query("""
                            select p from PaymentScheduleItem p
                            where p.schedule.project.id = :projectId
                            order by p.itemDate
                            """)
                    .parameter("projectId", projectId)
                    .list();

            for (PaymentScheduleItem item : paymentItems) {
                CashflowDay day = days.computeIfAbsent(item.getItemDate(), ignored -> new CashflowDay());
                day.paymentSum = day.paymentSum.add(item.getAmount());
                paymentTotal = paymentTotal.add(item.getAmount());
            }
        } else {
            List<PaymentScheduleCorrectionItem> paymentItems = dataManager.load(PaymentScheduleCorrectionItem.class)
                    .query("""
                            select p from PaymentScheduleCorrectionItem p
                            where p.correction.project.id = :projectId
                              and p.correction.addendum.id = :addendumId
                            order by p.itemDate
                            """)
                    .parameter("projectId", projectId)
                    .parameter("addendumId", paymentAddendumId)
                    .list();

            for (PaymentScheduleCorrectionItem item : paymentItems) {
                CashflowDay day = days.computeIfAbsent(item.getItemDate(), ignored -> new CashflowDay());
                day.paymentSum = day.paymentSum.add(item.getAmount());
                paymentTotal = paymentTotal.add(item.getAmount());
            }
        }

        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map.Entry<LocalDate, CashflowDay> entry : days.entrySet()) {
            Map<String, Object> row = new HashMap<>();
            row.put("cashflowDate", entry.getKey());
            row.put("shipmentSum", entry.getValue().shipmentSum);
            row.put("paymentSum", entry.getValue().paymentSum);
            rows.add(row);
        }

        return new CashflowComputation(rows, shipmentTotal, paymentTotal);
    }

    private Addendum resolveSelectedAddendum(Contract contract, Map<String, Object> params) {
        if (getRequiredContractListMode(params) != ContractListMode.ACTUAL_WITH_ADDENDUMS) {
            return null;
        }

        LocalDate reportDate = getReportDate(params);
        if (reportDate == null) {
            return null;
        }

        return dataManager.load(Addendum.class)
                .query("""
                        select a from Addendum a
                        where a.contract.id = :contractId
                          and a.effectiveDate <= :reportDate
                        order by a.effectiveDate desc, a.createdDate desc, a.number desc
                        """)
                .parameter("contractId", contract.getId())
                .parameter("reportDate", reportDate)
                .maxResults(1)
                .optional()
                .orElse(null);
    }

    private ProjectSourceDecision baseSourceDecision() {
        return new ProjectSourceDecision(
                null,
                null,
                messages.getMessage("ru.stnovator.finassist.report.listOfContracts/cashflowSourceBase")
        );
    }

    private LocalDate getReportDate(Map<String, Object> params) {
        Object value = params.get("reportDate");
        if (value instanceof LocalDate localDate) {
            return localDate;
        }
        if (value instanceof Date date) {
            return date.toInstant()
                    .atZone(ZoneId.systemDefault())
                    .toLocalDate();
        }
        return null;
    }

    private static class CashflowDay {
        private BigDecimal shipmentSum = BigDecimal.ZERO;
        private BigDecimal paymentSum = BigDecimal.ZERO;
    }

    private record CashflowKey(UUID projectId, UUID shipmentAddendumId, UUID paymentAddendumId) {
    }

    private record ProjectSourceDecision(UUID shipmentAddendumId, UUID paymentAddendumId, String sourceMessage) {
    }

    private record CashflowComputation(
            List<Map<String, Object>> rows,
            BigDecimal shipmentTotal,
            BigDecimal paymentTotal
    ) {
    }
}
