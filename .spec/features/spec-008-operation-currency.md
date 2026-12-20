# Operation currency — issue #27

Finance users must be able to identify the unit of a monetary amount wherever FinAssist presents one. One currency applies across the installation, including to existing contracts and schedules.

## Settings and permissions

- Use the Jmix **Application Settings** add-on and database persistence. Without an explicit setting the code is `RUB`. An administrator can select another currency code; permission must be enforced on save, independently of access to the settings screen.
- A user who can read a financial record can see its currency without needing permission to administer settings.
- Changing the setting changes the unit displayed on subsequent views, previews and exports. It does not update, convert or round stored amounts. Existing exported files are not regenerated. Exchange rates, per-contract currency and multicurrency accounting are outside scope.

## Presentation and approaches

Use the approved **labels and headings** convention: e.g. `Сумма, RUB` for an input or a column, and `Итого: 125 000,00 RUB` for a standalone total. Repeating the code on every grid row adds noise; a single application-wide banner leaves isolated fields and exported files ambiguous.

Cover contract and addendum amounts, before/after differences, shipment and payment plans and corrections, related-record summaries, AI schedule previews, and both XLSX reports. Each independently readable monetary table or section must identify its unit. Preserve numeric values, sort/filter behavior, spreadsheet cell types and formulas. Do not label dates, percentages or counts as money.

## Acceptance

Verify the default in a fresh database; persist an administrator's change and read it from a new application context; reject an unauthorized save and confirm the stored code is unchanged. With representative pre-existing records, verify identical amounts before and after the change. Open affected views with a non-admin business role and generate both reports with a non-default code. Confirm the currency is visible even on an empty monetary grid and that workbook amounts remain numeric.
