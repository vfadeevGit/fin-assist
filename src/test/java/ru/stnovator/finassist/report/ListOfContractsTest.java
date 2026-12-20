package ru.stnovator.finassist.report;

import io.jmix.core.DataManager;
import io.jmix.reports.annotation.InputParameterDef;
import io.jmix.reports.yarg.structure.BandData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import ru.stnovator.finassist.entity.Addendum;
import ru.stnovator.finassist.entity.Contract;
import ru.stnovator.finassist.entity.ContractType;
import ru.stnovator.finassist.entity.Customer;
import ru.stnovator.finassist.entity.LineOfBusiness;
import ru.stnovator.finassist.entity.PaymentSchedule;
import ru.stnovator.finassist.entity.PaymentScheduleCorrection;
import ru.stnovator.finassist.entity.PaymentScheduleCorrectionItem;
import ru.stnovator.finassist.entity.PaymentScheduleItem;
import ru.stnovator.finassist.entity.Project;
import ru.stnovator.finassist.entity.ShipmentSchedule;
import ru.stnovator.finassist.entity.ShipmentScheduleCorrection;
import ru.stnovator.finassist.entity.ShipmentScheduleCorrectionItem;
import ru.stnovator.finassist.entity.ShipmentScheduleItem;
import ru.stnovator.finassist.test_support.AuthenticatedAsAdmin;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ExtendWith(AuthenticatedAsAdmin.class)
class ListOfContractsTest {
    private static final String REPORT_DATE_ALIAS = "reportDate";

    @Autowired
    DataManager dataManager;

    @Autowired
    ListOfContracts listOfContracts;

    @Autowired
    io.jmix.reports.runner.ReportRunner reportRunner;

    private final List<Object> cleanupEntities = new ArrayList<>();

    @AfterEach
    void tearDown() {
        Collections.reverse(cleanupEntities);
        for (Object entity : cleanupEntities) {
            try {
                dataManager.remove(entity);
            } catch (Exception ignored) {
                // Parent entities may already remove children by cascade.
            }
        }
        cleanupEntities.clear();
    }

    @Test
    void actualTermsAccumulateIndependentlyOfSchedulesAndBaseIsUnchanged() {
        ContractFixture f = createFixture("terms");
        f.contract.setTotalAmount(new BigDecimal("1000000"));
        dataManager.save(f.contract);
        var first = createAddendum(f.contract, "terms-1", LocalDate.of(2026, 2, 5));
        first.setAmountAdjustment(new BigDecimal("200000")); dataManager.save(first);
        createShipmentCorrectionItem(f.project, first, LocalDate.of(2026, 2, 6), 10);
        var second = createAddendum(f.contract, "terms-2", LocalDate.of(2026, 3, 1));
        second.setNewEndDate(LocalDate.of(2027, 3, 31)); dataManager.save(second);
        var third = createAddendum(f.contract, "terms-3", LocalDate.of(2026, 4, 1));
        third.setAmountAdjustment(new BigDecimal("-50000")); dataManager.save(third);
        var future = createAddendum(f.contract, "terms-4", LocalDate.of(2026, 12, 1));
        future.setAmountAdjustment(new BigDecimal("100000")); dataManager.save(future);
        BandData band = new BandData("Customer"); band.addData("customerId", f.customer.getId());
        var params = new java.util.HashMap<String, Object>();
        params.put("reportDate", LocalDate.of(2026, 11, 3));
        params.put("contractListMode", ContractListMode.ACTUAL_WITH_ADDENDUMS);
        var row = listOfContracts.contractsDataLoader().loadData(null, band, params).getFirst();
        assertThat((BigDecimal) row.get("totalAmount")).isEqualByComparingTo("1150000");
        assertThat(row.get("contractEndDate")).isEqualTo(LocalDate.of(2027, 3, 31));
        params.put("reportDate", LocalDate.of(2026, 3, 1));
        row = listOfContracts.contractsDataLoader().loadData(null, band, params).getFirst();
        assertThat((BigDecimal) row.get("totalAmount")).isEqualByComparingTo("1200000");
        assertThat(row.get("contractEndDate")).isEqualTo(LocalDate.of(2027, 3, 31));
        BandData contractBand = new BandData("Contract");
        contractBand.addData("contractId", f.contract.getId());
        contractBand.addData("selectedAddendumId", row.get("selectedAddendumId"));
        var project = listOfContracts.projectsDataLoader().loadData(null, contractBand, params).getFirst();
        assertThat(project.get("shipmentAddendumId")).isEqualTo(first.getId());
        assertThat(project.get("paymentAddendumId")).isNull();
        params.put("contractListMode", ContractListMode.BASE);
        row = listOfContracts.contractsDataLoader().loadData(null, band, params).getFirst();
        assertThat((BigDecimal) row.get("totalAmount")).isEqualByComparingTo("1000000");
        assertThat(row.get("contractEndDate")).isEqualTo(f.contract.getEndDate());
    }

    @Test
    void generatedXlsxContainsAdjustedAmountAndTermIncludingZero() throws Exception {
        var currency = dataManager.create(ru.stnovator.finassist.entity.OperationCurrencySettings.class);
        currency.setCurrencyCode("EUR");
        cleanupEntities.add(dataManager.save(currency));
        ContractFixture f = createFixture("xlsx-terms");
        f.contract.setTotalAmount(new BigDecimal("1000000")); dataManager.save(f.contract);
        var a = createAddendum(f.contract, "xlsx-1", LocalDate.of(2026, 2, 5));
        a.setAmountAdjustment(new BigDecimal("-1000000"));
        a.setNewEndDate(LocalDate.of(2027, 3, 31)); dataManager.save(a);
        createShipmentCorrectionItem(f.project, a, LocalDate.of(2026, 2, 6), 70);
        var paymentSource = createAddendum(f.contract, "xlsx-payment", LocalDate.of(2026, 3, 1));
        createPaymentCorrectionItem(f.project, paymentSource, LocalDate.of(2026, 3, 2), 120);
        for (var mode : ContractListMode.values()) {
            var document = reportRunner.byReportCode("list-of-contracts").withParams(Map.of(
                    "contract", f.contract, "reportDate", LocalDate.of(2026, 11, 3), "contractListMode", mode)).run();
            try (var workbook = new org.apache.poi.xssf.usermodel.XSSFWorkbook(
                    new java.io.ByteArrayInputStream(document.getContent()))) {
                var sheet = workbook.getSheetAt(0);
                assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).endsWith(", EUR");
                org.apache.poi.ss.usermodel.Cell amountCell = null;
                org.apache.poi.ss.usermodel.Cell dateCell = null;
                String sourceCaption = null;
                for (var row : sheet) {
                    for (var cell : row) {
                        if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.STRING
                                && cell.getStringCellValue().equals("Источник данных:")) {
                            sourceCaption = row.getCell(cell.getColumnIndex() + 1).getStringCellValue();
                        }
                        if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.STRING
                                && cell.getStringCellValue().equals(f.contract.getInternalID())) {
                            // Locate the columns by the existing template headers, not fixed row offsets.
                            for (var headerRow : sheet) for (var header : headerRow) {
                                if (header.getCellType() != org.apache.poi.ss.usermodel.CellType.STRING) continue;
                                if (header.getStringCellValue().equals("Сумма контракта, EUR")) amountCell = row.getCell(header.getColumnIndex());
                                if (header.getStringCellValue().equals("Срок окончания")) dateCell = row.getCell(header.getColumnIndex());
                            }
                        }
                    }
                }
                if (mode == ContractListMode.BASE) assertThat(sourceCaption).isEqualTo("База");
                else assertThat(sourceCaption).contains("Отгрузки: доп. соглашение №xlsx-1 от 05.02.2026",
                        "оплаты: доп. соглашение №xlsx-payment от 01.03.2026");
                assertThat(amountCell).isNotNull();
                assertThat(amountCell.getNumericCellValue()).isEqualTo(mode == ContractListMode.BASE ? 1000000d : 0d);
                assertThat(dateCell).isNotNull();
                assertThat(dateCell.getLocalDateTimeCellValue().toLocalDate()).isEqualTo(
                        mode == ContractListMode.BASE ? f.contract.getEndDate() : LocalDate.of(2027, 3, 31));
            }
        }
    }

    @Test
    void reportParametersUseContractListModeAndBaseDefault() {
        InputParameterDef reportDateParameter = findInputParameter(REPORT_DATE_ALIAS);
        assertThat(reportDateParameter.type().name()).isEqualTo("DATE");
        assertThat(reportDateParameter.defaultDateIsCurrent()).isTrue();
        assertThat(reportDateParameter.required()).isTrue();

        InputParameterDef contractListModeParameter = findInputParameter("contractListMode");
        assertThat(contractListModeParameter.type().name()).isEqualTo("ENUMERATION");
        assertThat(contractListModeParameter.enumerationClass()).isEqualTo(ContractListMode.class);
        assertThat(contractListModeParameter.required()).isTrue();
        assertThat(contractListModeParameter.defaultValue()).isEqualTo("BASE");
    }

    @Test
    void baseCashflowRowsAndTotalsDoNotContainDelta() {
        ContractFixture fixture = createFixture("base");

        createShipmentItem(fixture.shipmentSchedule, LocalDate.of(2026, 1, 10), 100);
        createShipmentItem(fixture.shipmentSchedule, LocalDate.of(2026, 1, 10), 50);
        createShipmentItem(fixture.shipmentSchedule, LocalDate.of(2026, 1, 11), 25);

        createPaymentItem(fixture.paymentSchedule, LocalDate.of(2026, 1, 10), 40);
        createPaymentItem(fixture.paymentSchedule, LocalDate.of(2026, 1, 12), 10);

        BandData projectBand = new BandData("Project");
        projectBand.addData("projectId", fixture.project.getId());
        projectBand.addData("shipmentAddendumId", null);
        projectBand.addData("paymentAddendumId", null);

        List<Map<String, Object>> rows = listOfContracts.projectCashflowRecordsDataLoader()
                .loadData(null, projectBand, Map.of());
        List<Map<String, Object>> totals = listOfContracts.projectCashflowTotalsDataLoader()
                .loadData(null, projectBand, Map.of());

        assertThat(rows).hasSize(3);
        assertThat(rows.get(0))
                .containsEntry("cashflowDate", LocalDate.of(2026, 1, 10))
                .doesNotContainKey("deltaSum");
        assertThat((BigDecimal) rows.get(0).get("shipmentSum")).isEqualByComparingTo("150");
        assertThat((BigDecimal) rows.get(0).get("paymentSum")).isEqualByComparingTo("40");
        assertThat(rows.get(1))
                .containsEntry("cashflowDate", LocalDate.of(2026, 1, 11))
                .doesNotContainKey("deltaSum");
        assertThat((BigDecimal) rows.get(1).get("shipmentSum")).isEqualByComparingTo("25");
        assertThat((BigDecimal) rows.get(1).get("paymentSum")).isEqualByComparingTo("0");
        assertThat(rows.get(2))
                .containsEntry("cashflowDate", LocalDate.of(2026, 1, 12))
                .doesNotContainKey("deltaSum");
        assertThat((BigDecimal) rows.get(2).get("shipmentSum")).isEqualByComparingTo("0");
        assertThat((BigDecimal) rows.get(2).get("paymentSum")).isEqualByComparingTo("10");

        Map<String, Object> totalsRow = totals.getFirst();
        assertThat(totalsRow).doesNotContainKey("finalDelta");
        assertThat((BigDecimal) totalsRow.get("shipmentTotal")).isEqualByComparingTo("175");
        assertThat((BigDecimal) totalsRow.get("paymentTotal")).isEqualByComparingTo("50");
    }

    @Test
    void baseModeProjectRowShowsBaseSourceAndNoAddendum() {
        ContractFixture fixture = createFixture("base-project");

        BandData contractBand = new BandData("Contract");
        contractBand.addData("contractId", fixture.contract.getId());
        contractBand.addData("selectedAddendumId", null);

        Map<String, Object> projectRow = listOfContracts.projectsDataLoader()
                .loadData(null, contractBand, Map.of(
                        "project", fixture.project,
                        "contractListMode", ContractListMode.BASE
                ))
                .getFirst();

        assertThat(projectRow.get("cashflowSource")).isEqualTo("База");
        assertThat(projectRow).containsEntry("shipmentAddendumId", null).containsEntry("paymentAddendumId", null);
    }

    @Test
    void actualModeUsesCorrectionsWhenFullPairExistsAndSelectsLatestEligibleAddendum() {
        ContractFixture fixture = createFixture("addendum");

        createShipmentItem(fixture.shipmentSchedule, LocalDate.of(2026, 2, 1), 500);
        createPaymentItem(fixture.paymentSchedule, LocalDate.of(2026, 2, 1), 200);

        Addendum olderAddendum = createAddendum(fixture.contract, "A-01", LocalDate.of(2026, 2, 5));
        Addendum latestEligibleAddendum = createAddendum(fixture.contract, "A-02", LocalDate.of(2026, 2, 10));
        createAddendum(fixture.contract, "A-03", LocalDate.of(2026, 2, 20));

        createShipmentCorrectionItem(fixture.project, olderAddendum, LocalDate.of(2026, 2, 6), 10);
        createPaymentCorrectionItem(fixture.project, olderAddendum, LocalDate.of(2026, 2, 6), 5);

        createShipmentCorrectionItem(fixture.project, latestEligibleAddendum, LocalDate.of(2026, 2, 12), 70);
        createShipmentCorrectionItem(fixture.project, latestEligibleAddendum, LocalDate.of(2026, 2, 12), 30);
        createPaymentCorrectionItem(fixture.project, latestEligibleAddendum, LocalDate.of(2026, 2, 12), 40);

        BandData customerBand = new BandData("Customer");
        customerBand.addData("customerId", fixture.customer.getId());

        Map<String, Object> params = Map.of(
                "reportDate", LocalDate.of(2026, 2, 15),
                "contractListMode", ContractListMode.ACTUAL_WITH_ADDENDUMS,
                "contract", fixture.contract
        );

        Map<String, Object> contractRow = listOfContracts.contractsDataLoader()
                .loadData(null, customerBand, params)
                .getFirst();

        assertThat(contractRow)
                .containsEntry("addendumNumber", "A-02")
                .containsEntry("addendumEffectiveDate", LocalDate.of(2026, 2, 10));

        BandData contractBand = new BandData("Contract");
        contractBand.addData("contractId", fixture.contract.getId());
        contractBand.addData("selectedAddendumId", contractRow.get("selectedAddendumId"));

        Map<String, Object> projectRow = listOfContracts.projectsDataLoader()
                .loadData(null, contractBand, Map.of(
                        "project", fixture.project,
                        "reportDate", LocalDate.of(2026, 2, 15),
                        "contractListMode", ContractListMode.ACTUAL_WITH_ADDENDUMS
                ))
                .getFirst();
        assertThat((String) projectRow.get("cashflowSource")).contains("Отгрузки: доп. соглашение №A-02", "оплаты: доп. соглашение №A-02");
        assertThat(projectRow).containsEntry("shipmentAddendumId", contractRow.get("selectedAddendumId"))
                .containsEntry("paymentAddendumId", contractRow.get("selectedAddendumId"));

        BandData projectBand = new BandData("Project");
        projectBand.addData("projectId", fixture.project.getId());
        projectRow.forEach(projectBand::addData);

        List<Map<String, Object>> rows = listOfContracts.projectCashflowRecordsDataLoader()
                .loadData(null, projectBand, params);
        List<Map<String, Object>> totals = listOfContracts.projectCashflowTotalsDataLoader()
                .loadData(null, projectBand, params);

        Map<String, Object> row = rows.getFirst();
        assertThat(row)
                .containsEntry("cashflowDate", LocalDate.of(2026, 2, 12))
                .doesNotContainKey("deltaSum");
        assertThat((BigDecimal) row.get("shipmentSum")).isEqualByComparingTo("100");
        assertThat((BigDecimal) row.get("paymentSum")).isEqualByComparingTo("40");

        Map<String, Object> addendumTotalsRow = totals.getFirst();
        assertThat(addendumTotalsRow).doesNotContainKey("finalDelta");
        assertThat((BigDecimal) addendumTotalsRow.get("shipmentTotal")).isEqualByComparingTo("100");
        assertThat((BigDecimal) addendumTotalsRow.get("paymentTotal")).isEqualByComparingTo("40");
    }

    @Test
    void shipmentOnlyCorrectionPreservesBasePayments() {
        assertIndependentSources(true, false, 100);
    }

    @Test
    void paymentOnlyCorrectionPreservesBaseShipments() {
        assertIndependentSources(false, true, 100);
    }

    @Test
    void zeroCorrectionReplacesBaseAndNeitherCorrectionUsesBase() {
        assertIndependentSources(true, false, 0);
        assertIndependentSources(false, false, 0);
    }

    private void assertIndependentSources(boolean shipment, boolean payment, int amount) {
        ContractFixture fixture = createFixture("mixed");
        LocalDate baseDate = LocalDate.of(2026, 2, 1);
        LocalDate correctionDate = LocalDate.of(2026, 2, 12);
        createShipmentItem(fixture.shipmentSchedule, baseDate, 500);
        createPaymentItem(fixture.paymentSchedule, baseDate, 200);
        Addendum addendum = createAddendum(fixture.contract, "A-04", LocalDate.of(2026, 2, 10));
        if (shipment) createShipmentCorrectionItem(fixture.project, addendum, correctionDate, amount);
        if (payment) createPaymentCorrectionItem(fixture.project, addendum, correctionDate, amount);
        Map<String, Object> project = projectRow(fixture, LocalDate.of(2026, 2, 10), ContractListMode.ACTUAL_WITH_ADDENDUMS);
        BandData band = projectBand(project);
        List<Map<String, Object>> rows = listOfContracts.projectCashflowRecordsDataLoader().loadData(null, band, Map.of());
        Map<String, Object> totals = listOfContracts.projectCashflowTotalsDataLoader().loadData(null, band, Map.of()).getFirst();
        assertThat((BigDecimal) totals.get("shipmentTotal")).isEqualByComparingTo(shipment ? String.valueOf(amount) : "500");
        assertThat((BigDecimal) totals.get("paymentTotal")).isEqualByComparingTo(payment ? String.valueOf(amount) : "200");
        assertThat(rows.getFirst().get("cashflowDate")).isEqualTo(baseDate);
        assertThat((BigDecimal) rows.getFirst().get("shipmentSum")).isEqualByComparingTo(shipment ? "0" : "500");
        assertThat((BigDecimal) rows.getFirst().get("paymentSum")).isEqualByComparingTo(payment ? "0" : "200");
        if (shipment || payment) {
            assertThat(rows).hasSize(2);
            assertThat(rows.get(1).get("cashflowDate")).isEqualTo(correctionDate);
            assertThat((BigDecimal) rows.get(1).get("shipmentSum")).isEqualByComparingTo(shipment ? String.valueOf(amount) : "0");
            assertThat((BigDecimal) rows.get(1).get("paymentSum")).isEqualByComparingTo(payment ? String.valueOf(amount) : "0");
        }
        assertThat((String) project.get("cashflowSource")).contains(shipment
                ? "Отгрузки: доп. соглашение №A-04" : payment ? "Отгрузки: база" : "База");
        if (payment) assertThat((String) project.get("cashflowSource")).contains("оплаты: доп. соглашение №A-04");
        else if (shipment) assertThat((String) project.get("cashflowSource")).contains("оплаты: база");
    }

    @Test
    void sourceDecisionRefreshesAfterEditAndRespectsModeAndDate() {
        ContractFixture fixture = createFixture("refresh");
        LocalDate effective = LocalDate.of(2026, 2, 10);
        Addendum addendum = createAddendum(fixture.contract, "A-01", effective);
        ShipmentScheduleCorrection empty = dataManager.create(ShipmentScheduleCorrection.class);
        empty.setProject(fixture.project);
        empty.setAddendum(addendum);
        cleanupEntities.add(dataManager.save(empty));
        assertThat(projectRow(fixture, effective, ContractListMode.ACTUAL_WITH_ADDENDUMS).get("cashflowSource")).isEqualTo("База");
        createShipmentCorrectionItem(fixture.project, addendum, effective, 100);
        assertThat(projectRow(fixture, effective, ContractListMode.ACTUAL_WITH_ADDENDUMS).get("cashflowSource"))
                .asString().contains("Отгрузки: доп. соглашение №A-01", "оплаты: база");
        createPaymentCorrectionItem(fixture.project, addendum, effective, 40);
        assertThat((String) projectRow(fixture, effective, ContractListMode.ACTUAL_WITH_ADDENDUMS).get("cashflowSource"))
                .contains("Отгрузки: доп. соглашение №A-01", "оплаты: доп. соглашение №A-01");
        assertThat(projectRow(fixture, effective.minusDays(1), ContractListMode.ACTUAL_WITH_ADDENDUMS).get("cashflowSource")).isEqualTo("База");
        assertThat(projectRow(fixture, effective, ContractListMode.BASE).get("cashflowSource")).isEqualTo("База");
    }

    @Test
    void mixedSourcesAggregateSameDateAndKeepOtherProjectsSeparate() {
        ContractFixture fixture = createFixture("isolation");
        LocalDate date = LocalDate.of(2026, 2, 10);
        Addendum addendum = createAddendum(fixture.contract, "A-01", date);
        createShipmentItem(fixture.shipmentSchedule, date, 500);
        createPaymentItem(fixture.paymentSchedule, date, 200);
        createPaymentItem(fixture.paymentSchedule, date, 50);
        createShipmentCorrectionItem(fixture.project, addendum, date, 70);
        createShipmentCorrectionItem(fixture.project, addendum, date, 30);
        Project other = dataManager.create(Project.class);
        other.setContract(fixture.contract);
        other.setLineOfBusiness(fixture.project.getLineOfBusiness());
        other.setName("Other project");
        other = dataManager.save(other);
        cleanupEntities.add(other);
        createPaymentCorrectionItem(other, addendum, date, 999);
        BandData band = projectBand(projectRow(fixture, date, ContractListMode.ACTUAL_WITH_ADDENDUMS));
        List<Map<String, Object>> rows = listOfContracts.projectCashflowRecordsDataLoader().loadData(null, band, Map.of());
        Map<String, Object> totals = listOfContracts.projectCashflowTotalsDataLoader().loadData(null, band, Map.of()).getFirst();
        assertThat(rows).hasSize(1);
        assertThat((BigDecimal) rows.getFirst().get("shipmentSum")).isEqualByComparingTo("100");
        assertThat((BigDecimal) rows.getFirst().get("paymentSum")).isEqualByComparingTo("250");
        assertThat(totals.get("shipmentTotal")).isEqualTo(rows.getFirst().get("shipmentSum"));
        assertThat(totals.get("paymentTotal")).isEqualTo(rows.getFirst().get("paymentSum"));
    }

    @Test
    void retainsPaymentCorrectionAfterShipmentOnlyAddendum() {
        assertIndependentHistory(true);
    }

    @Test
    void retainsShipmentCorrectionAfterPaymentOnlyAddendum() {
        assertIndependentHistory(false);
    }

    private void assertIndependentHistory(boolean paymentFirst) {
        ContractFixture fixture = createFixture("history");
        LocalDate firstDate = LocalDate.of(2026, 2, 10);
        LocalDate secondDate = firstDate.plusDays(10);
        createPaymentItem(fixture.paymentSchedule, firstDate, 100);
        createShipmentItem(fixture.shipmentSchedule, firstDate, 50);
        Addendum first = createAddendum(fixture.contract, "FIRST", firstDate);
        Addendum second = createAddendum(fixture.contract, "SECOND", secondDate);
        createPaymentCorrectionItem(fixture.project, paymentFirst ? first : second, firstDate, 120);
        createShipmentCorrectionItem(fixture.project, paymentFirst ? second : first, firstDate, 70);
        Addendum empty = createAddendum(fixture.contract, "EMPTY", secondDate.plusDays(1));
        ShipmentScheduleCorrection shipment = dataManager.create(ShipmentScheduleCorrection.class);
        shipment.setProject(fixture.project);
        shipment.setAddendum(empty);
        cleanupEntities.add(dataManager.save(shipment));
        PaymentScheduleCorrection payment = dataManager.create(PaymentScheduleCorrection.class);
        payment.setProject(fixture.project);
        payment.setAddendum(empty);
        cleanupEntities.add(dataManager.save(payment));
        Project other = dataManager.create(Project.class);
        other.setContract(fixture.contract);
        other.setLineOfBusiness(fixture.project.getLineOfBusiness());
        other.setName("Other history project");
        other = dataManager.save(other);
        cleanupEntities.add(other);
        createPaymentCorrectionItem(other, empty, firstDate, 999);
        createShipmentCorrectionItem(other, empty, firstDate, 999);
        Addendum future = createAddendum(fixture.contract, "FUTURE", secondDate.plusDays(5));
        createPaymentCorrectionItem(fixture.project, future, firstDate, 999);
        createShipmentCorrectionItem(fixture.project, future, firstDate, 999);

        assertHistoryRows(fixture, secondDate, ContractListMode.ACTUAL_WITH_ADDENDUMS,
                70, 120, paymentFirst ? "SECOND" : "FIRST", paymentFirst ? "FIRST" : "SECOND");
        assertHistoryRows(fixture, firstDate.minusDays(1), ContractListMode.ACTUAL_WITH_ADDENDUMS, 50, 100, "", "");
        assertHistoryRows(fixture, firstDate, ContractListMode.ACTUAL_WITH_ADDENDUMS,
                paymentFirst ? 50 : 70, paymentFirst ? 120 : 100, paymentFirst ? "" : "FIRST", paymentFirst ? "FIRST" : "");
        assertHistoryRows(fixture, secondDate.minusDays(1), ContractListMode.ACTUAL_WITH_ADDENDUMS,
                paymentFirst ? 50 : 70, paymentFirst ? 120 : 100, paymentFirst ? "" : "FIRST", paymentFirst ? "FIRST" : "");
        assertHistoryRows(fixture, secondDate.plusDays(2), ContractListMode.ACTUAL_WITH_ADDENDUMS,
                70, 120, paymentFirst ? "SECOND" : "FIRST", paymentFirst ? "FIRST" : "SECOND");
        assertHistoryRows(fixture, secondDate.plusDays(2), ContractListMode.BASE, 50, 100, "", "");
    }

    private void assertHistoryRows(ContractFixture fixture, LocalDate reportDate, ContractListMode mode,
                                   int shipment, int payment, String shipmentNumber, String paymentNumber) {
        Map<String, Object> row = projectRow(fixture, reportDate, mode);
        BandData band = projectBand(row);
        List<Map<String, Object>> rows = listOfContracts.projectCashflowRecordsDataLoader().loadData(null, band, Map.of());
        Map<String, Object> totals = listOfContracts.projectCashflowTotalsDataLoader().loadData(null, band, Map.of()).getFirst();
        assertThat(rows).hasSize(1);
        assertThat((BigDecimal) rows.getFirst().get("shipmentSum")).isEqualByComparingTo(String.valueOf(shipment));
        assertThat((BigDecimal) rows.getFirst().get("paymentSum")).isEqualByComparingTo(String.valueOf(payment));
        assertThat((BigDecimal) totals.get("shipmentTotal")).isEqualByComparingTo(String.valueOf(shipment));
        assertThat((BigDecimal) totals.get("paymentTotal")).isEqualByComparingTo(String.valueOf(payment));
        String label = (String) row.get("cashflowSource");
        if (shipmentNumber.isEmpty() && paymentNumber.isEmpty()) assertThat(label).isEqualTo("База");
        else {
            assertThat(label).contains(shipmentNumber.isEmpty() ? "Отгрузки: база" : "Отгрузки: доп. соглашение №" + shipmentNumber);
            assertThat(label).contains(paymentNumber.isEmpty() ? "оплаты: база" : "оплаты: доп. соглашение №" + paymentNumber);
        }
    }

    private Map<String, Object> projectRow(ContractFixture fixture, LocalDate date, ContractListMode mode) {
        BandData customer = new BandData("Customer");
        customer.addData("customerId", fixture.customer.getId());
        Map<String, Object> params = Map.of("contract", fixture.contract, "project", fixture.project,
                "reportDate", date, "contractListMode", mode);
        Map<String, Object> contract = listOfContracts.contractsDataLoader().loadData(null, customer, params).getFirst();
        BandData parent = new BandData("Contract");
        contract.forEach(parent::addData);
        return listOfContracts.projectsDataLoader().loadData(null, parent, params).getFirst();
    }

    private BandData projectBand(Map<String, Object> row) {
        BandData band = new BandData("Project");
        row.forEach(band::addData);
        return band;
    }

    private InputParameterDef findInputParameter(String alias) {
        for (InputParameterDef annotation : ListOfContracts.class.getAnnotationsByType(InputParameterDef.class)) {
            if (alias.equals(annotation.alias())) {
                return annotation;
            }
        }
        throw new IllegalStateException("Input parameter not found: " + alias);
    }

    private ContractFixture createFixture(String suffix) {
        Customer customer = dataManager.create(Customer.class);
        customer.setName("Customer-" + suffix + "-" + UUID.randomUUID());
        customer = dataManager.save(customer);
        cleanupEntities.add(customer);

        LineOfBusiness lineOfBusiness = dataManager.create(LineOfBusiness.class);
        lineOfBusiness.setName("LOB-" + suffix + "-" + UUID.randomUUID());
        lineOfBusiness = dataManager.save(lineOfBusiness);
        cleanupEntities.add(lineOfBusiness);

        Contract contract = dataManager.create(Contract.class);
        contract.setCustomer(customer);
        String shortId = UUID.randomUUID().toString().substring(0, 8);
        contract.setInternalID("CTR-" + suffix + "-" + shortId);
        contract.setStartDate(LocalDate.of(2026, 1, 1));
        contract.setEndDate(LocalDate.of(2026, 12, 31));
        contract.setPaymentType(ContractType.DIRECT_CONSUMER);
        contract.setTotalAmount(BigDecimal.valueOf(1000));
        contract = dataManager.save(contract);
        cleanupEntities.add(contract);

        Project project = dataManager.create(Project.class);
        project.setContract(contract);
        project.setLineOfBusiness(lineOfBusiness);
        project.setName("Project-" + suffix + "-" + UUID.randomUUID());
        project = dataManager.save(project);
        cleanupEntities.add(project);

        ShipmentSchedule shipmentSchedule = dataManager.create(ShipmentSchedule.class);
        shipmentSchedule.setProject(project);
        shipmentSchedule = dataManager.save(shipmentSchedule);
        cleanupEntities.add(shipmentSchedule);

        PaymentSchedule paymentSchedule = dataManager.create(PaymentSchedule.class);
        paymentSchedule.setProject(project);
        paymentSchedule = dataManager.save(paymentSchedule);
        cleanupEntities.add(paymentSchedule);

        return new ContractFixture(customer, contract, project, shipmentSchedule, paymentSchedule);
    }

    private Addendum createAddendum(Contract contract, String number, LocalDate effectiveDate) {
        Addendum addendum = dataManager.create(Addendum.class);
        addendum.setContract(contract);
        addendum.setNumber(number);
        addendum.setEffectiveDate(effectiveDate);
        addendum = dataManager.save(addendum);
        cleanupEntities.add(addendum);
        return addendum;
    }

    private void createShipmentItem(ShipmentSchedule schedule, LocalDate itemDate, int amount) {
        ShipmentScheduleItem item = dataManager.create(ShipmentScheduleItem.class);
        item.setSchedule(schedule);
        item.setItemDate(itemDate);
        item.setAmount(BigDecimal.valueOf(amount));
        item = dataManager.save(item);
        cleanupEntities.add(item);
    }

    private void createPaymentItem(PaymentSchedule schedule, LocalDate itemDate, int amount) {
        PaymentScheduleItem item = dataManager.create(PaymentScheduleItem.class);
        item.setSchedule(schedule);
        item.setItemDate(itemDate);
        item.setAmount(BigDecimal.valueOf(amount));
        item = dataManager.save(item);
        cleanupEntities.add(item);
    }

    private void createShipmentCorrectionItem(Project project, Addendum addendum, LocalDate itemDate, int amount) {
        ShipmentScheduleCorrection correction = dataManager.load(ShipmentScheduleCorrection.class)
                .query("select c from ShipmentScheduleCorrection c where c.project = :project and c.addendum = :addendum")
                .parameter("project", project)
                .parameter("addendum", addendum)
                .optional()
                .orElseGet(() -> {
                    ShipmentScheduleCorrection created = dataManager.create(ShipmentScheduleCorrection.class);
                    created.setProject(project);
                    created.setAddendum(addendum);
                    ShipmentScheduleCorrection saved = dataManager.save(created);
                    cleanupEntities.add(saved);
                    return saved;
                });

        ShipmentScheduleCorrectionItem item = dataManager.create(ShipmentScheduleCorrectionItem.class);
        item.setCorrection(correction);
        item.setItemDate(itemDate);
        item.setAmount(BigDecimal.valueOf(amount));
        item = dataManager.save(item);
        cleanupEntities.add(item);
    }

    private void createPaymentCorrectionItem(Project project, Addendum addendum, LocalDate itemDate, int amount) {
        PaymentScheduleCorrection correction = dataManager.load(PaymentScheduleCorrection.class)
                .query("select c from PaymentScheduleCorrection c where c.project = :project and c.addendum = :addendum")
                .parameter("project", project)
                .parameter("addendum", addendum)
                .optional()
                .orElseGet(() -> {
                    PaymentScheduleCorrection created = dataManager.create(PaymentScheduleCorrection.class);
                    created.setProject(project);
                    created.setAddendum(addendum);
                    PaymentScheduleCorrection saved = dataManager.save(created);
                    cleanupEntities.add(saved);
                    return saved;
                });

        PaymentScheduleCorrectionItem item = dataManager.create(PaymentScheduleCorrectionItem.class);
        item.setCorrection(correction);
        item.setItemDate(itemDate);
        item.setAmount(BigDecimal.valueOf(amount));
        item = dataManager.save(item);
        cleanupEntities.add(item);
    }

    private record ContractFixture(
            Customer customer,
            Contract contract,
            Project project,
            ShipmentSchedule shipmentSchedule,
            PaymentSchedule paymentSchedule
    ) {
    }
}
