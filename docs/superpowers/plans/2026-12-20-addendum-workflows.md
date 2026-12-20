# Addendum Workflows Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans or superpowers:subagent-driven-development. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Implement #7, #21 and #22 on `dev-addendum-improvements`.

**Architecture:** Keep `AddendumDetailView` as the shared editor. The opener owns its selection and result refresh. Keep eligibility logic shared between the two correction editors; PostgreSQL remains the final arbiter of concurrent writes.

**Tech Stack:** Java 21, Jmix 3.1.0, Flow UI, PostgreSQL 16, Gradle and Jmix UI test assist.

**Spec:** [Addendum workflows](../../../.spec/features/spec-009-addendum-workflows.md)

## Global constraints

Use the existing currency-aware correction presentation, Russian messages, current permissions and soft-deletion rules. Do not alter unrelated navigation or widen roles merely to display counts. Feature specs live in `.spec/features/`. Use one branch and independently testable commits.

## Review focus

1. Unsaved siblings reserve a slot; editing the same row does not reserve it twice.
2. A concurrent duplicate rejected during the parent save leaves the draft recoverable.
3. Opening or cancelling a child does not commit or discard an unrelated contract edit.
4. An inaccessible plan is not treated as an invitation to create another.
5. Date-filtered matches spanning multiple pages remain visible under the correct contract; group headings are never selectable documents.

## Task 1 — Correction eligibility (#7)

- [ ] Add `CorrectionEligibilityTest` and `CorrectionEligibilityUiTest` under `src/test/java/ru/stnovator/finassist/` in `service/` and `view/addendum/`. Exercise both types with saved and unsaved siblings, editing, pending removal, soft-deleted replacement and the same project in another addendum. Verify the empty-state explanation and permitted path to edit the existing correction.
- [ ] Run `./gradlew test --tests '*CorrectionEligibility*'` and observe the missing behavior. Implement `service/CorrectionEligibilityService.java` under the application Java package. Merge persisted occupancy with draft changes by correction identity, not project name. Apply it in `PaymentScheduleCorrectionDetailView`, `ShipmentScheduleCorrectionDetailView` and the parent `AddendumDetailView`. Use the same rule for dialog and standalone entry.
- [ ] Exercise two independent saves for the same slot. Translate only the specific shipment/payment uniqueness violations; check the user-facing result at child and parent save, a single surviving row and no lost draft. Rerun the focused tests and commit.

## Task 2 — Contract-first workflow (#21)

- [ ] Add `view/contract/ContractAddendumWorkflowUiTest.java`. Cover create/save, edit/cancel, correction-tab shortcuts, visible counts, dirty parent fields, and selected-project shipment-plan actions for zero, one and inaccessible existing plans. Run `./gradlew test --tests '*ContractAddendumWorkflow*'` before implementing.
- [ ] Change `ContractDetailView.java`, `contract-detail-view.xml` and `AddendumDetailView.java`. Open the shared editor from the initiating contract without `returnTo=addendumList`. Reload only the necessary data on save; preserve selection on cancel. Handle an unsaved parent explicitly without committing it as a side effect. Load permission-aware counts for the displayed records in batches.
- [ ] Bind the shipment-plan action to the selected project and its contract. Recheck availability when invoked; after save refresh the selected project’s action. Localize the actions and counts, rerun focused tests, and commit.

## Task 3 — Document-first register (#22)

- [ ] Add `view/addendum/AddendumRegisterUiTest.java`. Use duplicate document numbers under different contracts, a date filter and a page boundary. Verify immediately visible matches, stable grouping, save/cancel return, edits that filter a row out, and document-only lookup selection. Run `./gradlew test --tests '*AddendumRegister*'` before implementing.
- [ ] Update `AddendumListView.java` and `addendum-list-view.xml`. Keep filtering and pagination on actual addenda, order by contract identity with stable tie-breaks and effective date descending inside each group. Present contract headings without feeding synthetic entities into edit/remove/lookup actions. Restore the originating filter, page and row on return.
- [ ] Rerun register and existing column-filter/navigation tests; commit. Run Jmix static and descriptor checks, `./gradlew --no-daemon test`, and the two spec walkthroughs in the connected browser with a finance-manager user before calling the branch complete.
