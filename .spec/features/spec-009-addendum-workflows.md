# Addendum workflows for finance managers (#7, #21, #22)

**Goal:** A manager can start from a known contract or from a document number and effective date, correct the plan, and continue where they left off. Use one addendum editor and the same correction rules from either entry point.

## Contract-first

The contract’s Addenda tab lists each addendum’s number, effective date and separate shipment/payment correction counts. Open the addendum or its corresponding corrections from the row. Create an addendum with its contract already set. Saving selects the saved row; cancelling restores the previous selection and leaves the contract tab active. Opening a child must not silently save or discard unrelated contract edits.

On the Projects tab, act on the selected project: **Создать план отгрузок** when it has no base shipment plan or **Открыть план отгрузок** when it does. Never ask the manager to reselect that project or create a second base schedule. Respect view, entity and row permissions; an inaccessible schedule must not appear to be a missing schedule that can be replaced.

## Document-first

Keep the Addenda menu entry. Filter documents by number, date, contract and customer before grouping the matching rows by contract. No project subgroup and no mandatory expansion to see search hits. Opening and closing an addendum preserves the filters, page and selection when the row still matches. If a change removes the row from the results, retain the filter and show the remaining matches. Lookups continue to select addenda, never a group heading.

## Correction entry

Within one addendum, each project may have one live shipment correction and one live payment correction. New corrections offer only eligible projects; account for database records and pending edits, removals and additions in the open addendum. An existing correction’s own project stays available. A correction under another addendum, or one already soft-deleted, does not consume the slot.

When no project is eligible, explain why next to the action and direct the user to the existing correction where permitted. Do not disclose restricted records. If another user saves first, keep the losing editor and draft intact and explain the conflict in Russian. Retain the existing database uniqueness guarantees.

## Approaches

Embedding all addenda in the Contracts list favors users who know the contract but makes searching by document awkward. A register alone makes contract work unnecessarily indirect. The accepted design keeps the register for search and the contract tab for work on one contract. This change does not add a second editor, an audit trail or report changes.

**Acceptance walkthrough:** Find ДС №3 by effective date, open its payment correction, save, and continue to the next matching document without searching again. Repeat from a contract and verify return to that contract instead of the register.
