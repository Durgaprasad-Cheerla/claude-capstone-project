package com.readingshelf.web;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.readingshelf.domain.AppError;
import com.readingshelf.domain.Book;
import com.readingshelf.domain.ErrorCode;
import com.readingshelf.domain.FieldError;
import com.readingshelf.domain.ReadingStatus;
import com.readingshelf.web.HtmlRenderer.FormValues;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** Traces: FR-02, FR-03, FR-04, FR-06, FR-07, FR-10, NFR-04, NFR-05. */
class HtmlRendererTest {

    private static final List<String> PAYLOADS = List.of(
            "<script>alert(1)</script>",
            "\"><img src=x onerror=alert(1)>",
            "' onmouseover='x",
            "&amp;");

    private static Book book(long id, String title, String author, ReadingStatus status) {
        return new Book(id, title, author, status);
    }

    private static int count(String haystack, String needle) {
        int n = 0;
        int from = 0;
        while ((from = haystack.indexOf(needle, from)) >= 0) {
            n++;
            from += needle.length();
        }
        return n;
    }

    private static String inputTag(String html, String name) {
        Matcher m = Pattern.compile("<input[^>]*name=\"" + name + "\"[^>]*>").matcher(html);
        assertTrue(m.find(), "input " + name + " present");
        return m.group();
    }

    private static String addFormStatusSelect(String html) {
        int start = html.indexOf("<select name=\"status\" id=\"status\">");
        assertTrue(start >= 0);
        return html.substring(start, html.indexOf("</select>", start));
    }

    // FR-06, NFR-04: dynamic values are escaped in text context
    @Test
    void escapesXssPayloadInTitleAndAuthor() {
        List<Book> books = new ArrayList<>();
        long id = 1;
        for (String p : PAYLOADS) {
            books.add(book(id++, p, p, ReadingStatus.READING));
        }
        String html = HtmlRenderer.render(books);

        assertFalse(html.contains("<script"));
        assertFalse(html.contains("<img"));
        assertFalse(html.contains("\"><img"));
        assertFalse(html.contains("' onmouseover='x"));
        assertTrue(html.contains("&lt;script&gt;alert(1)&lt;/script&gt;"));
        assertTrue(html.contains("&quot;&gt;&lt;img src=x onerror=alert(1)&gt;"));
        assertTrue(html.contains("&#39; onmouseover=&#39;x"));
        assertTrue(html.contains("&amp;amp;"));
    }

    // FR-02, NFR-04: repopulated values cannot break out of value="..."
    @ParameterizedTest
    @ValueSource(strings = {
            "<script>alert(1)</script>",
            "\"><img src=x onerror=alert(1)>",
            "' onmouseover='x",
            "&amp;"})
    void escapesRepopulatedFormValues(String payload) {
        String html = HtmlRenderer.render(List.of(), null, null, new FormValues(payload, payload, "READING"));
        String title = inputTag(html, "title");
        String author = inputTag(html, "author");
        for (String tag : List.of(title, author)) {
            // value attribute is the last attribute; its content must contain no raw quote
            int vs = tag.indexOf("value=\"") + 7;
            String value = tag.substring(vs, tag.lastIndexOf('"'));
            assertFalse(value.contains("\""));
            assertFalse(value.contains("<"));
            assertFalse(value.contains(">"));
            assertFalse(value.contains("'"));
        }
        assertFalse(html.contains("<script"));
        assertFalse(html.contains("<img"));
    }

    // FR-10: error message and field errors escaped
    @Test
    void escapesErrorMessageAndFieldErrors() {
        AppError error = new AppError(ErrorCode.VALIDATION_FAILED, "<b>bad</b> & \"worse\"",
                List.of(new FieldError("ti\"tle", "<script>x</script>")));
        String html = HtmlRenderer.render(List.of(), error, null, null);
        assertFalse(html.contains("<script"));
        assertFalse(html.contains("<b>bad"));
        assertTrue(html.contains("&lt;b&gt;bad&lt;/b&gt; &amp; &quot;worse&quot;"));
        assertTrue(html.contains("data-field=\"ti&quot;tle\""));
        assertTrue(html.contains("ti&quot;tle: &lt;script&gt;x&lt;/script&gt;"));
    }

    // FR-06: empty state iff zero books
    @Test
    void emptyStateShownOnlyWhenNoBooks() {
        String empty = HtmlRenderer.render(List.of());
        assertTrue(empty.contains("<p id=\"empty-state\">Your shelf is empty. Add your first book above.</p>"));
        assertFalse(empty.contains("id=\"book-table\""));

        String nullList = HtmlRenderer.render(null);
        assertTrue(nullList.contains("id=\"empty-state\""));
        assertFalse(nullList.contains("id=\"book-table\""));

        String one = HtmlRenderer.render(List.of(book(1, "A", "B", ReadingStatus.TO_READ)));
        assertFalse(one.contains("id=\"empty-state\""));
        assertTrue(one.contains("<table id=\"book-table\">"));
        assertTrue(one.contains("<th>Title</th><th>Author</th><th>Status</th><th>Change status</th>"));
    }

    // FR-06: order preserved
    @Test
    void rowsAppearInInputOrder() {
        String html = HtmlRenderer.render(List.of(
                book(1, "Zebra", "A", ReadingStatus.TO_READ),
                book(2, "Apple", "B", ReadingStatus.READING),
                book(3, "Mango", "C", ReadingStatus.FINISHED)));
        int z = html.indexOf(">Zebra<");
        int a = html.indexOf(">Apple<");
        int m = html.indexOf(">Mango<");
        assertTrue(z > 0 && z < a && a < m);
    }

    // FR-07, FR-04: three options per row, current selected
    @ParameterizedTest
    @EnumSource(ReadingStatus.class)
    void eachRowHasThreeStatusOptionsWithCurrentSelected(ReadingStatus current) {
        String html = HtmlRenderer.render(List.of(book(42, "T", "A", current)));
        int rowStart = html.indexOf("<tr data-book-id=\"42\">");
        assertTrue(rowStart > 0);
        String row = html.substring(rowStart, html.indexOf("</tr>", rowStart));
        assertTrue(row.contains("<form method=\"post\" action=\"/books/42/status\" class=\"status-form\">"));
        assertTrue(row.contains("<td class=\"status\">" + current.label() + "</td>"));
        assertEquals(3, count(row, "<option "));
        assertEquals(1, count(row, " selected"));
        assertTrue(row.contains("<option value=\"" + current.name() + "\" selected>" + current.label() + "</option>"));
        assertTrue(row.contains("<button type=\"submit\">Update</button>"));
    }

    // FR-04: default To Read
    @Test
    void addFormDefaultsToToRead() {
        String html = HtmlRenderer.render(List.of());
        String select = addFormStatusSelect(html);
        assertEquals(3, count(select, "<option "));
        assertEquals(1, count(select, " selected"));
        assertTrue(select.contains("<option value=\"TO_READ\" selected>To Read</option>"));
        assertTrue(inputTag(html, "title").contains("value=\"\""));
        assertTrue(inputTag(html, "author").contains("value=\"\""));
        // null FormValues fields behave as blank
        String html2 = HtmlRenderer.render(List.of(), null, null, new FormValues(null, null, null));
        assertTrue(inputTag(html2, "title").contains("value=\"\""));
        assertTrue(addFormStatusSelect(html2).contains("<option value=\"TO_READ\" selected>"));
    }

    // FR-04: repopulate submitted status; invalid falls back
    @ParameterizedTest
    @ValueSource(strings = {"READING", "FINISHED", "TO_READ", "reading", "BOGUS", "", " READING"})
    void addFormRepopulatesSubmittedStatus(String token) {
        String html = HtmlRenderer.render(List.of(), null, null, new FormValues("t", "a", token));
        String select = addFormStatusSelect(html);
        ReadingStatus expected = ReadingStatus.parse(token).orElse(ReadingStatus.TO_READ);
        assertEquals(1, count(select, " selected"));
        assertTrue(select.contains("<option value=\"" + expected.name() + "\" selected>"));
        assertTrue(inputTag(html, "title").contains("value=\"t\""));
        assertTrue(inputTag(html, "author").contains("value=\"a\""));
    }

    // FR-02, FR-03: maxlength hint, POST to /books, no required attribute
    @Test
    void addFormHasMaxlength200PostsToBooksAndNoRequiredAttribute() {
        String html = HtmlRenderer.render(List.of());
        assertTrue(html.contains("<form id=\"add-form\" method=\"post\" action=\"/books\">"));
        assertTrue(inputTag(html, "title").contains("maxlength=\"200\""));
        assertTrue(inputTag(html, "author").contains("maxlength=\"200\""));
        assertFalse(html.contains("required"));
        assertTrue(html.contains("<label for=\"title\">Title</label>"));
        assertTrue(html.contains("<label for=\"author\">Author</label>"));
        assertTrue(html.contains("<label for=\"status\">Status</label>"));
        assertTrue(html.contains("<button type=\"submit\">Add book</button>"));
    }

    // FR-02, NFR-04: aria-invalid only for named fields
    @Test
    void ariaInvalidOnlyForFieldsNamedInErrors() {
        AppError titleOnly = new AppError(ErrorCode.VALIDATION_FAILED, "m", List.of(new FieldError("title", "x")));
        String html = HtmlRenderer.render(List.of(), titleOnly, null, null);
        assertTrue(inputTag(html, "title").contains("aria-invalid=\"true\""));
        assertFalse(inputTag(html, "author").contains("aria-invalid"));

        AppError authorAndStatus = new AppError(ErrorCode.VALIDATION_FAILED, "m",
                List.of(new FieldError("author", "x"), new FieldError("status", "y")));
        html = HtmlRenderer.render(List.of(), authorAndStatus, null, null);
        assertFalse(inputTag(html, "title").contains("aria-invalid"));
        assertTrue(inputTag(html, "author").contains("aria-invalid=\"true\""));

        AppError none = AppError.of(ErrorCode.DUPLICATE_BOOK, "dup");
        html = HtmlRenderer.render(List.of(), none, null, null);
        assertFalse(html.contains("aria-invalid=\"true\""));
        assertFalse(HtmlRenderer.render(List.of()).contains("aria-invalid=\"true\""));
    }

    // NFR-04: accessible name includes escaped title
    @Test
    void rowSelectAriaLabelIncludesEscapedTitle() {
        String html = HtmlRenderer.render(List.of(book(1, "Tom \"&\" <Jerry>", "A", ReadingStatus.READING)));
        assertTrue(html.contains("aria-label=\"Status for Tom &quot;&amp;&quot; &lt;Jerry&gt;\""));
    }

    // FR-10, FR-02: error region
    @Test
    void errorRegionWithMultipleFieldErrors() {
        AppError error = new AppError(ErrorCode.VALIDATION_FAILED, "Please fix the errors.", List.of(
                new FieldError("title", "Title is required."),
                new FieldError("author", "Author is required."),
                new FieldError("status", "Status is invalid.")));
        String html = HtmlRenderer.render(List.of(), error, null, null);
        assertTrue(html.contains("<div role=\"alert\" data-error-code=\"VALIDATION_FAILED\">"));
        assertTrue(html.contains("<p class=\"error-message\">Please fix the errors.</p>"));
        assertTrue(html.contains("<ul class=\"field-errors\">"));
        assertTrue(html.contains("<li data-field=\"title\">title: Title is required.</li>"));
        assertTrue(html.contains("<li data-field=\"author\">author: Author is required.</li>"));
        assertTrue(html.contains("<li data-field=\"status\">status: Status is invalid.</li>"));
        assertEquals(3, count(html, "<li data-field="));
    }

    @Test
    void errorWithoutFieldErrorsOmitsList() {
        String html = HtmlRenderer.render(List.of(), AppError.of(ErrorCode.DUPLICATE_BOOK, "dup"), null, null);
        assertTrue(html.contains("data-error-code=\"DUPLICATE_BOOK\""));
        assertFalse(html.contains("field-errors\">"));
    }

    // FR-10
    @Test
    void noErrorRegionWhenNoError() {
        String html = HtmlRenderer.render(List.of(), null, null, null);
        assertFalse(html.contains("role=\"alert\""));
        assertFalse(html.contains("data-error-code"));
    }

    // FR-10: allow-list maps to fixed text
    @ParameterizedTest
    @ValueSource(strings = {"added", "updated"})
    void flashAllowListMapsToFixedText(String code) {
        String html = HtmlRenderer.render(List.of(), null, code, null);
        String text = code.equals("added") ? "Book added." : "Reading status updated.";
        assertTrue(html.contains("<div role=\"status\" data-flash=\"" + code + "\">" + text + "</div>"));
        assertEquals(1, count(html, "role=\"status\""));
    }

    // FR-10, NFR-04: hostile flash ignored
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"ADDED", " added", "added ", "<script>", "x\" data-evil=\"1", "Updated"})
    void unknownOrHostileFlashCodesIgnored(String code) {
        String html = HtmlRenderer.render(List.of(), null, code, null);
        assertFalse(html.contains("role=\"status\""));
        assertFalse(html.contains("data-flash"));
        assertFalse(html.contains("data-evil"));
        assertFalse(html.contains("<script"));
    }

    @Test
    void errorAndFlashBothRenderErrorFirst() {
        String html = HtmlRenderer.render(List.of(), AppError.of(ErrorCode.DUPLICATE_BOOK, "dup"), "added", null);
        int alert = html.indexOf("role=\"alert\"");
        int status = html.indexOf("role=\"status\"");
        assertTrue(alert > 0 && status > alert);
    }

    // NFR-04: no scripts, no external references
    @Test
    void outputHasNoScriptNoExternalReferences() {
        AppError error = new AppError(ErrorCode.VALIDATION_FAILED, "Fix it.",
                List.of(new FieldError("title", "Title is required.")));
        List<Book> books = List.of(
                book(1, "Dune", "Herbert", ReadingStatus.READING),
                book(2, "Emma", "Austen", ReadingStatus.FINISHED));
        List<String> variants = List.of(
                HtmlRenderer.render(books),
                HtmlRenderer.render(List.of()),
                HtmlRenderer.render(books, error, "updated", new FormValues("x", "y", "FINISHED")),
                HtmlRenderer.render(List.of(), error, "added", null));
        Pattern onAttr = Pattern.compile("\\son[a-z]+\\s*=", Pattern.CASE_INSENSITIVE);
        for (String html : variants) {
            String lower = html.toLowerCase();
            assertFalse(lower.contains("<script"));
            assertFalse(onAttr.matcher(html).find());
            assertFalse(lower.contains("http://"));
            assertFalse(lower.contains("https://"));
            assertFalse(lower.contains("<link"));
            assertFalse(lower.contains("<img"));
            assertFalse(lower.contains("@import"));
            assertFalse(lower.contains("url("));
            assertFalse(lower.contains("javascript:"));
            assertEquals(1, count(html, "<style>"));
        }
    }

    // NFR-04
    @Test
    void documentStructureIsWellFormedEnough() {
        String html = HtmlRenderer.render(List.of(
                book(1, "A", "B", ReadingStatus.TO_READ), book(2, "C", "D", ReadingStatus.READING)));
        assertTrue(html.startsWith("<!DOCTYPE html><html lang=\"en\"><meta charset=\"utf-8\">"));
        assertTrue(html.contains("<title>Reading Shelf</title>"));
        assertTrue(html.contains("<style>") && html.contains("</style>"));
        assertTrue(html.contains("<header><h1>Reading Shelf</h1></header><main>"));
        assertTrue(html.endsWith("</main>"));
        assertEquals(count(html, "<form"), count(html, "</form>"));
        assertEquals(3, count(html, "<form"));
        assertEquals(count(html, "<select"), count(html, "</select>"));
        assertEquals(count(html, "<tr"), count(html, "</tr>"));
    }

    @Test
    void renderArgumentsMayBeNull() {
        assertDoesNotThrow(() -> HtmlRenderer.render(null));
        assertDoesNotThrow(() -> HtmlRenderer.render(null, null, null, null));
        assertDoesNotThrow(() -> HtmlRenderer.render(List.of(), null, null, new FormValues(null, null, null)));
    }

    // NFR-05
    @Test
    void rendersThousandBooksQuicklyAndCompletely() {
        List<Book> books = new ArrayList<>();
        for (int i = 1; i <= 1000; i++) {
            books.add(book(i, "Title " + i, "Author " + i, ReadingStatus.values()[i % 3]));
        }
        for (int i = 0; i < 20; i++) {
            HtmlRenderer.render(books);
        }
        long start = System.nanoTime();
        String html = HtmlRenderer.render(books);
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        assertEquals(1000, count(html, "data-book-id=\""));
        assertTrue(html.contains("<tr data-book-id=\"1000\">"));
        assertTrue(elapsedMs < 1000, "render took " + elapsedMs + " ms");
    }
}
