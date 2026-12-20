# Operation Currency Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Deliver GitHub #27: one administrator-managed currency visible wherever FinAssist presents money.

**Architecture:** Read one database-backed Application Settings value through `OperationCurrencyService`. Pass the current code into presentation logic; calculations and financial entities retain their existing numeric representation.

**Tech Stack:** Java 21, Jmix 3.1.0, Flow UI, PostgreSQL, Liquibase, Jmix Reports, XLSX.

**Spec:** [Approved currency convention and acceptance criteria](../../../.spec/features/spec-008-operation-currency.md)

## Global Constraints

- Work on `dev-ux`. Verify new APIs and add-on integration against Jmix 3.1.0 artifacts.
- Default `RUB`; enforce admin-only writes at save time. No conversion or financial data migration.
- Use Russian field labels and column headings with the currency code; retain numeric inputs and exports.

## Review Focus

1. A fresh database with no settings row still shows `RUB` to a finance user.
2. A non-admin direct save fails, even when bypassing navigation.
3. Changing currency survives a fresh read and leaves existing decimal amounts untouched.
4. An empty grid or a standalone preview still identifies the unit.
5. Both workbooks identify the selected currency without changing numeric cells or formulas.

### Task 1: Persist and secure the global setting

- [ ] In `src/test/java/ru/stnovator/finassist/service/OperationCurrencyServiceTest.java`, test default `RUB`, administrator change to `EUR`, persistence across contexts, unchanged pre-existing contract amount, and denial of a finance user's create/update through the actual settings save path. Verify denial leaves the persisted code unchanged.
- [ ] Run `./gradlew test --tests '*OperationCurrencyServiceTest'`; confirm the new assertions cannot pass before implementation.
- [ ] Verify the add-on starter, changelog requirements, settings view ID and save path in resolved artifacts. Update `build.gradle`, `src/main/resources/ru/stnovator/finassist/liquibase/changelog.xml`, and add the settings entity's migration. Implement `entity/OperationCurrencySettings.java` and `service/OperationCurrencyService.java` under `src/main/java/ru/stnovator/finassist/`; expose `String currentCode()`. Use a valid currency code, with `RUB` as the default. Do not grant general write access to settings.
- [ ] Add the settings entry under Administration in `menu.xml`, localize in `messages_ru.properties`, and test access with admin and business roles. Rerun the focused tests and commit the settings slice.

### Task 2: Label amounts in screens and schedule previews

- [ ] Add UI tests under `src/test/java/ru/stnovator/finassist/` using `EUR` for contract and addendum forms, shipment/payment schedules and corrections, item lists and editors, related-record grids and correction comparisons. Assert an empty grid has the code in its header and a repeated refresh does not duplicate it. Test generated proposal text with a standalone total and a schedule table.
- [ ] Run the new tests and confirm missing codes. Inventory static amount properties and programmatic monetary columns/totals in `view/` and matching XML descriptors, including `view/support/RelatedRecordsPresentation.java` and `view/addendum/CorrectionGridPresentation.java`.
- [ ] Read `currentCode()` once per presentation refresh; use localized label patterns. Update the identified view controllers/descriptors, `ai/ScheduleProposalText.java` and its callers. Apply the code to new proposal text without rewriting stored conversations or altering import payloads.
- [ ] Run the targeted UI and AI tests; check numeric editing, sorting and filtering remain intact. Commit the UI slice.

### Task 3: Include currency in reports and verify the feature

- [ ] Extend `report/ListOfContractsTest.java` and `report/CashflowCalendarTest.java` under `src/test/java/ru/stnovator/finassist/` to generate both workbooks with `EUR`. Inspect visible heading text and verify existing representative amounts and formula cells retain their types and results.
- [ ] Run `./gradlew test --tests '*ListOfContractsTest' --tests '*CashflowCalendarTest'`; confirm missing currency in generated workbooks.
- [ ] Pass `currentCode()` to the applicable report bands in `report/ListOfContracts.java` and `report/CashflowCalendar.java`; update `list-of-contracts.xlsx` and `cashflow-calendar.xlsx` under `src/main/resources/ru/stnovator/finassist/report/`. Check other user-facing export entry points for headings that bypass the UI.
- [ ] Rerun the report tests. Complete Jmix static checks, `./gradlew --no-daemon test`, and role-specific view-opening tests. Walk changed screens if browser tooling is connected. Commit the report slice and report each gate's outcome.
