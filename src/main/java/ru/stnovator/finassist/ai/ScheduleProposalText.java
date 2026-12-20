package ru.stnovator.finassist.ai;

import ru.stnovator.finassist.ai.schedule.ScheduleImportPreview;
import ru.stnovator.finassist.ai.schedule.ScheduleImportStore;
import ru.stnovator.finassist.ai.schedule.ScheduleImportTypes;

import java.math.BigDecimal;
import java.util.Objects;
import io.jmix.core.Messages;
import ru.stnovator.finassist.service.OperationCurrencyService;
import org.springframework.stereotype.Component;

/** Authoritative native assistant content, including every normalized row and date-bucket difference. */
@Component
public class ScheduleProposalText {
    private final Messages messages;
    private final OperationCurrencyService currency;

    ScheduleProposalText(Messages messages, OperationCurrencyService currency) {
        this.messages = messages;
        this.currency = currency;
    }

    String label(String key) {
        return messages.getMessage("ru.stnovator.finassist.ai.view/scheduleImport." + key);
    }

    String afterHistoryChange(String response) {
        return label("historyChanged") + "\n\n" + response;
    }

    String action(ScheduleImportTypes.Mode mode) {
        return label("proposed" + mode);
    }

    public String receipt(ScheduleImportTypes.Mode mode, int rowCount, BigDecimal total) {
        return label("saved") + ". " + action(mode) + ". "
                + label("rowCount") + ": " + rowCount + ". "
                + label("total") + ": " + total.toPlainString() + " " + currency.currentCode() + ".";
    }

    public String receipt(ScheduleImportStore.DraftContent content) {
        return receipt(content.mode(), content.rows().size(),
                content.rows().stream().map(ScheduleImportTypes.Row::amount).reduce(BigDecimal.ZERO, BigDecimal::add),
                content.kind(), content.addendumNumber(), content.effectiveDate(), content.existingAddendumId());
    }

    public String receipt(ScheduleImportStore.ReceiptSnapshot receipt) {
        return receipt(receipt.mode(), receipt.rowCount(), receipt.total(), receipt.kind(), receipt.number(),
                receipt.effectiveDate(), receipt.existingAddendumId());
    }

    private String receipt(ScheduleImportTypes.Mode mode, int count, BigDecimal total, ScheduleImportTypes.Kind kind,
                           String number, java.time.LocalDate date, java.util.UUID existingId) {
        if (existingId == null) return receipt(mode, count, total);
        return label("saved") + ". " + label("correction" + kind) + ". " + label("addendum") + ": №"
                + literal(number) + " · " + date + ". " + label("rowCount") + ": " + count + ". "
                + label("total") + ": " + total.toPlainString() + " " + currency.currentCode() + ".";
    }

    String render(ScheduleImportPreview preview, String source) {
        var text = new StringBuilder(preview.existingAddendumId() == null
                ? action(preview.mode()) + ". " + label("kind" + preview.kind())
                : label("correction" + preview.kind()));
        if (preview.mode() == ScheduleImportTypes.Mode.ADDENDUM)
            text.append("\n\n").append(label("fullSnapshot"));
        field(text, "contract", literal(preview.contractCaption()));
        field(text, "project", literal(preview.projectCaption()));
        field(text, "source", literal(source));
        if (preview.number() != null)
            field(text, "addendum", literal(preview.number()) + " · " + preview.effectiveDate());
        field(text, "rowCount", String.valueOf(preview.rows().size()));
        String code = currency.currentCode();
        field(text, "total", preview.total().toPlainString() + " " + code);
        beginTable(text, "previewSchedule");
        text.append("| ").append(label("date")).append(" | ").append(label("amount")).append(", ").append(code).append(" |\n| --- | ---: |\n");
        for (var row : preview.rows())
            text.append("| ").append(row.date()).append(" | ").append(row.amount().toPlainString()).append(" |\n");
        text.append("\n</div>");
        beginTable(text, "changes", code);
        text.append("| ").append(label("date")).append(" | ").append(label("before")).append(" | ")
                .append(label("after")).append(" | ").append(label("difference")).append(" |\n| --- | ---: | ---: | ---: |\n");
        for (var row : preview.comparison().rows())
            text.append("| ").append(row.date()).append(" | ").append(Objects.toString(row.before(), "—"))
                    .append(" | ").append(Objects.toString(row.after(), "—")).append(" | ").append(row.delta().toPlainString()).append(" |\n");
        return text.append("\n</div>\n\n").append(label("applyQuestion")).toString();
    }

    private void beginTable(StringBuilder text, String key) {
        beginTable(text, key, null);
    }

    private void beginTable(StringBuilder text, String key, String code) {
        String title = literal(label(key)) + (code == null ? "" : ", " + code);
        text.append("\n\n### ").append(title)
                .append("\n\n<div class=\"schedule-proposal-table\" role=\"region\" tabindex=\"0\" aria-label=\"")
                .append(title).append("\">\n\n");
    }

    private void field(StringBuilder text, String key, String value) {
        text.append("\n\n").append(label(key)).append(": ").append(value);
    }

    private static String literal(String input) {
        // Only fixed server text introduces Markdown structure.
        var text = new StringBuilder();
        input.codePoints().forEach(c -> {
            if (Character.isISOControl(c) || Character.isWhitespace(c)) text.append(' ');
            else if (c < 128 && !Character.isLetterOrDigit(c)) text.append("&#").append(c).append(';');
            else text.appendCodePoint(c);
        });
        return text.toString();
    }
}
