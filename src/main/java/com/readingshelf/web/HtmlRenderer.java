package com.readingshelf.web;

import com.readingshelf.domain.AppError;
import com.readingshelf.domain.Book;
import com.readingshelf.domain.FieldError;
import com.readingshelf.domain.ReadingStatus;
import java.util.List;

/**
 * Pure renderer for the single Reading Shelf page. No I/O, no scripts, no external assets.
 * Every dynamic string is escaped by {@link #esc(String)}; flash text comes from a fixed allow-list.
 * Does not decide the HTTP status.
 */
public final class HtmlRenderer {

    /** Submitted form values to repopulate; null fields mean blank. */
    public record FormValues(String title, String author, String status) {}

    private static final String CSS = """
            body{font-family:system-ui,-apple-system,"Segoe UI",Roboto,Helvetica,Arial,sans-serif;\
            background:#f5f7fa;color:#1f2933;margin:0;line-height:1.4}
            header{background:#2b6cb0;color:#fff;padding:16px 0}
            header h1{max-width:900px;margin:0 auto;padding:0 16px;font-size:1.6rem}
            main{max-width:900px;margin:0 auto;padding:16px}
            [role=status]{background:#e6f4ea;border:1px solid #9fd3ae;padding:10px 14px;\
            border-radius:6px;margin-bottom:16px}
            [role=alert]{background:#fdecea;border:1px solid #f1a9a0;padding:10px 14px;\
            border-radius:6px;margin-bottom:16px}
            [role=alert] p{margin:0 0 6px}
            .field-errors{margin:0;padding-left:20px}
            form#add-form{background:#fff;border:1px solid #d9e2ec;border-radius:8px;\
            padding:16px;margin-bottom:24px}
            form#add-form label{display:block;font-weight:600;margin-top:10px}
            input[type=text],select{padding:6px 8px;border:1px solid #9aa5b1;border-radius:4px;\
            font-size:1rem}
            form#add-form input[type=text]{width:100%;box-sizing:border-box}
            input[aria-invalid=true]{border-color:#c53030;background:#fff5f5}
            button{background:#2b6cb0;color:#fff;border:0;border-radius:4px;padding:7px 14px;\
            font-size:1rem;cursor:pointer;margin-top:12px}
            table{width:100%;border-collapse:collapse;background:#fff;border:1px solid #d9e2ec}
            th,td{text-align:left;padding:10px 12px;border-bottom:1px solid #e4e7eb}
            th{background:#edf2f7}
            td.status{font-weight:600;color:#2b6cb0}
            .status-form button{margin-top:0;margin-left:6px;padding:5px 10px}
            #empty-state{background:#fff;border:1px dashed #9aa5b1;border-radius:6px;padding:16px}
            """;

    private HtmlRenderer() {}

    public static String render(List<Book> books) {
        return render(books, null, null, null);
    }

    public static String render(List<Book> books, AppError error, String flashCode, FormValues form) {
        StringBuilder sb = new StringBuilder(2048 + (books == null ? 0 : books.size() * 600));
        sb.append("<!DOCTYPE html><html lang=\"en\"><meta charset=\"utf-8\"><title>Reading Shelf</title>");
        sb.append("<style>").append(CSS).append("</style>");
        sb.append("<header><h1>Reading Shelf</h1></header><main>");
        if (error != null) {
            appendError(sb, error);
        }
        appendFlash(sb, flashCode);
        appendAddForm(sb, error, form);
        if (books == null || books.isEmpty()) {
            sb.append("<p id=\"empty-state\">Your shelf is empty. Add your first book above.</p>");
        } else {
            appendTable(sb, books);
        }
        sb.append("</main>");
        return sb.toString();
    }

    private static void appendFlash(StringBuilder sb, String flashCode) {
        if ("added".equals(flashCode)) {
            sb.append("<div role=\"status\" data-flash=\"added\">Book added.</div>");
        } else if ("updated".equals(flashCode)) {
            sb.append("<div role=\"status\" data-flash=\"updated\">Reading status updated.</div>");
        }
    }

    private static void appendError(StringBuilder sb, AppError error) {
        sb.append("<div role=\"alert\" data-error-code=\"").append(esc(error.code().name())).append("\">");
        sb.append("<p class=\"error-message\">").append(esc(error.message())).append("</p>");
        if (!error.fieldErrors().isEmpty()) {
            sb.append("<ul class=\"field-errors\">");
            for (FieldError fe : error.fieldErrors()) {
                sb.append("<li data-field=\"").append(esc(fe.field())).append("\">")
                        .append(esc(fe.field())).append(": ").append(esc(fe.message())).append("</li>");
            }
            sb.append("</ul>");
        }
        sb.append("</div>");
    }

    private static boolean hasFieldError(AppError error, String field) {
        if (error == null) {
            return false;
        }
        for (FieldError fe : error.fieldErrors()) {
            if (field.equals(fe.field())) {
                return true;
            }
        }
        return false;
    }

    private static void appendAddForm(StringBuilder sb, AppError error, FormValues form) {
        String title = form == null ? null : form.title();
        String author = form == null ? null : form.author();
        ReadingStatus selected = ReadingStatus.TO_READ;
        if (form != null) {
            selected = ReadingStatus.parse(form.status()).orElse(ReadingStatus.TO_READ);
        }
        sb.append("<form id=\"add-form\" method=\"post\" action=\"/books\">");
        appendTextField(sb, "title", "Title", title, hasFieldError(error, "title"));
        appendTextField(sb, "author", "Author", author, hasFieldError(error, "author"));
        sb.append("<label for=\"status\">Status</label>");
        sb.append("<select name=\"status\" id=\"status\">");
        appendOptions(sb, selected);
        sb.append("</select>");
        sb.append("<button type=\"submit\">Add book</button></form>");
    }

    private static void appendTextField(StringBuilder sb, String name, String label, String value, boolean invalid) {
        sb.append("<label for=\"").append(name).append("\">").append(label).append("</label>");
        sb.append("<input type=\"text\" name=\"").append(name).append("\" id=\"").append(name)
                .append("\" maxlength=\"200\" value=\"").append(esc(value)).append('"');
        if (invalid) {
            sb.append(" aria-invalid=\"true\"");
        }
        sb.append('>');
    }

    private static void appendOptions(StringBuilder sb, ReadingStatus selected) {
        for (ReadingStatus s : ReadingStatus.values()) {
            sb.append("<option value=\"").append(s.name()).append('"');
            if (s == selected) {
                sb.append(" selected");
            }
            sb.append('>').append(s.label()).append("</option>");
        }
    }

    private static void appendTable(StringBuilder sb, List<Book> books) {
        sb.append("<table id=\"book-table\"><thead><tr><th>Title</th><th>Author</th><th>Status</th>")
                .append("<th>Change status</th></tr></thead><tbody>");
        for (Book b : books) {
            String id = Long.toString(b.id());
            sb.append("<tr data-book-id=\"").append(id).append("\">");
            sb.append("<td class=\"title\">").append(esc(b.title())).append("</td>");
            sb.append("<td class=\"author\">").append(esc(b.author())).append("</td>");
            sb.append("<td class=\"status\">").append(b.status().label()).append("</td>");
            sb.append("<td><form method=\"post\" action=\"/books/").append(id)
                    .append("/status\" class=\"status-form\"><select name=\"status\" aria-label=\"Status for ")
                    .append(esc(b.title())).append("\">");
            appendOptions(sb, b.status());
            sb.append("</select><button type=\"submit\">Update</button></form></td></tr>");
        }
        sb.append("</tbody></table>");
    }

    private static String esc(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&#39;");
                default -> out.append(c);
            }
        }
        return out.toString();
    }
}
