package com.readingshelf.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.readingshelf.integration.TestApp.Resp;
import com.readingshelf.integration.TestApp.Row;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * End-to-end core flows against the real application on port 0 and a temp data file. Closing the
 * app costs about 2 s (JDK stop drain), so each group shares one app and uses unique titles; the
 * one test that needs a pristine shelf starts its own.
 */
class CoreFlowsIntegrationTest {

    /** One app per nested group, on a private temp directory. */
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    abstract static class AppGroup {
        Path dir;
        TestApp app;

        @BeforeAll
        void startApp() throws Exception {
            dir = Files.createTempDirectory("shelf-it");
            app = TestApp.start(dir.resolve("books.dat"));
        }

        @AfterAll
        void stopApp() throws IOException {
            try {
                if (app != null) {
                    app.close();
                }
            } finally {
                if (dir != null) {
                    try (Stream<Path> walk = Files.walk(dir)) {
                        walk.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
                    }
                }
            }
        }

        int rowCount() throws Exception {
            return app.get("/").rows().size();
        }

        /** Adds a book (asserting success) and returns its id. */
        long add(String title, String author, String status) throws Exception {
            Resp r = app.addBook(title, author, status);
            assertEquals(303, r.status());
            Row row = app.get("/").rowByTitle(title);
            assertNotNull(row, "added book not on dashboard: " + title);
            return row.id();
        }
    }

    private static String repeat(char c, int n) {
        return String.valueOf(c).repeat(n);
    }

    @Nested
    class Fr01AddBook extends AppGroup {

        @ParameterizedTest
        @CsvSource({"TO_READ,To Read", "READING,Reading", "FINISHED,Finished"})
        void addWithEachStatus_redirectsAndShowsRow(String token, String label) throws Exception {
            String title = "Add " + token;
            Resp r = app.addBook(title, "Author A", token);
            assertEquals(303, r.status());
            assertEquals("/?msg=added", r.header("Location"));
            Row row = app.get("/").rowByTitle(title);
            assertNotNull(row);
            assertEquals("Author A", row.author());
            assertEquals(label, row.status());
        }

        @Test
        void omittedStatus_defaultsToToRead() throws Exception {
            assertEquals(303, app.addBook("Default status book", "Author B", null).status());
            assertEquals("To Read", app.get("/").rowByTitle("Default status book").status());
        }

        @Test
        void surroundingWhitespace_isTrimmedInStoredRow() throws Exception {
            assertEquals(303, app.addBook("  Trimmed title  ", "  Trimmed author ", "READING").status());
            Row row = app.get("/").rowByTitle("Trimmed title");
            assertNotNull(row);
            assertEquals("Trimmed author", row.author());
        }

        @Test
        void afterAdd_flashConfirmationIsShown() throws Exception {
            Resp redirect = app.addBook("Flash after add", "Author C", "READING");
            Resp page = app.followFlash(redirect);
            assertEquals(200, page.status());
            assertTrue(page.body().contains("<div role=\"status\" data-flash=\"added\">Book added.</div>"));
        }
    }

    @Nested
    class Fr02MandatoryFields extends AppGroup {

        @Test
        void blankTitle_isRejectedNamingTitle() throws Exception {
            int before = rowCount();
            Resp r = app.addBook("", "Some author", "READING");
            assertEquals(400, r.status());
            assertTrue(r.body().contains("<li data-field=\"title\">title: Title is required.</li>"));
            assertFalse(r.body().contains("data-field=\"author\""));
            assertEquals(before, rowCount());
        }

        @Test
        void whitespaceOnlyAuthor_isRejectedNamingAuthor() throws Exception {
            int before = rowCount();
            Resp r = app.addBook("Has title", "   \t ", "READING");
            assertEquals(400, r.status());
            assertTrue(r.body().contains("<li data-field=\"author\">author: Author is required.</li>"));
            assertFalse(r.body().contains("data-field=\"title\""));
            assertEquals(before, rowCount());
        }

        @Test
        void bothBlank_namesBothFieldsTitleFirst() throws Exception {
            Resp r = app.addBook("", "", "TO_READ");
            assertEquals(400, r.status());
            String body = r.body();
            int title = body.indexOf("data-field=\"title\"");
            int author = body.indexOf("data-field=\"author\"");
            assertTrue(title >= 0 && author > title);
        }

        @Test
        void missingFieldsEntirely_isRejectedNamingBoth() throws Exception {
            Resp r = app.postForm("/books", java.util.Map.of("status", "READING"));
            assertEquals(400, r.status());
            assertTrue(r.body().contains("title: Title is required."));
            assertTrue(r.body().contains("author: Author is required."));
        }

        @Test
        void rejectedSubmission_rendersErrorRegionWithGuidance() throws Exception {
            Resp r = app.addBook("", "x", null);
            assertTrue(r.body().contains("<div role=\"alert\" data-error-code=\"VALIDATION_FAILED\">"));
            assertTrue(r.body().contains("Please correct the highlighted fields."));
        }
    }

    @Nested
    class Fr03LengthLimit extends AppGroup {

        @Test
        void title200Characters_isAccepted() throws Exception {
            assertEquals(303, app.addBook(repeat('t', 200), "Len Author", "TO_READ").status());
        }

        @Test
        void title201Characters_isRejectedWithLimitMessage() throws Exception {
            Resp r = app.addBook(repeat('u', 201), "Len Author", "TO_READ");
            assertEquals(400, r.status());
            assertTrue(r.body().contains("title: Title must be at most 200 characters."));
        }

        @Test
        void author200Characters_isAccepted() throws Exception {
            assertEquals(303, app.addBook("Author limit ok", repeat('a', 200), "TO_READ").status());
        }

        @Test
        void author201Characters_isRejectedWithLimitMessage() throws Exception {
            Resp r = app.addBook("Author limit bad", repeat('b', 201), "TO_READ");
            assertEquals(400, r.status());
            assertTrue(r.body().contains("author: Author must be at most 200 characters."));
        }

        @Test
        void limitCountsCodePoints_200SupplementaryCharsAccepted() throws Exception {
            String emoji200 = "📚".repeat(200);
            assertEquals(303, app.addBook(emoji200, "Emoji Author", "TO_READ").status());
        }
    }

    @Nested
    class Fr04StatusValidation extends AppGroup {

        @ParameterizedTest
        @ValueSource(strings = {"Finished2", "reading", "DONE", " READING"})
        void invalidStatusToken_isRejectedAndNothingStored(String bad) throws Exception {
            int before = rowCount();
            Resp r = app.addBook("Bad status " + bad.trim(), "Status Author", bad);
            assertEquals(400, r.status());
            assertTrue(r.body().contains(
                    "<li data-field=\"status\">status: Status must be one of: To Read, Reading, Finished.</li>"));
            assertEquals(before, rowCount());
        }

        @Test
        void emptyStatusValue_defaultsToToRead() throws Exception {
            assertEquals(303, app.addBook("Empty status value", "Status Author", "").status());
            assertEquals("To Read", app.get("/").rowByTitle("Empty status value").status());
        }
    }

    @Nested
    class Fr05Duplicates extends AppGroup {

        @Test
        void exactDuplicate_isRejectedWith409AndListUnchanged() throws Exception {
            add("Dup Book", "Dup Author", "READING");
            int before = rowCount();
            Resp r = app.addBook("Dup Book", "Dup Author", "FINISHED");
            assertEquals(409, r.status());
            assertTrue(r.body().contains("data-error-code=\"DUPLICATE_BOOK\""));
            assertEquals(before, rowCount());
            assertEquals("Reading", app.get("/").rowByTitle("Dup Book").status());
        }

        @Test
        void caseAndWhitespaceVariant_isDuplicate() throws Exception {
            add("Case Book", "Case Author", "TO_READ");
            int before = rowCount();
            assertEquals(409, app.addBook("  CASE book ", "case AUTHOR", "TO_READ").status());
            assertEquals(before, rowCount());
        }

        @Test
        void sameTitleDifferentAuthor_isAccepted() throws Exception {
            add("Shared Title", "First Author", "TO_READ");
            assertEquals(303, app.addBook("Shared Title", "Second Author", "TO_READ").status());
            long sharedTitleRows = app.get("/").rows().stream()
                    .filter(r -> r.title().equals("Shared Title")).count();
            assertEquals(2, sharedTitleRows);
        }
    }

    @Nested
    class Fr06Dashboard extends AppGroup {

        @Test
        void freshApp_showsEmptyStateAndNoTable() throws Exception {
            Path freshDir = Files.createTempDirectory("shelf-it-empty");
            try (TestApp fresh = TestApp.start(freshDir.resolve("books.dat"))) {
                Resp page = fresh.get("/");
                assertEquals(200, page.status());
                assertTrue(page.body().contains(
                        "<p id=\"empty-state\">Your shelf is empty. Add your first book above.</p>"));
                assertFalse(page.body().contains("<table"));
            } finally {
                try (Stream<Path> walk = Files.walk(freshDir)) {
                    walk.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
                }
            }
        }

        @Test
        void books_areListedInInsertionOrder() throws Exception {
            add("Order Zulu", "Z", "TO_READ");
            add("Order Alpha", "A", "FINISHED");
            add("Order Mike", "M", "READING");
            List<String> titles = app.get("/").rows().stream().map(Row::title).toList();
            int zulu = titles.indexOf("Order Zulu");
            int alpha = titles.indexOf("Order Alpha");
            int mike = titles.indexOf("Order Mike");
            assertTrue(zulu >= 0 && zulu < alpha && alpha < mike, titles.toString());
        }

        @Test
        void table_showsTitleAuthorStatusColumnsAndHidesEmptyState() throws Exception {
            add("Columns book", "Columns author", "READING");
            String body = app.get("/").body();
            assertTrue(body.contains("<th>Title</th><th>Author</th><th>Status</th>"));
            assertFalse(body.contains("id=\"empty-state\""));
        }
    }

    @Nested
    class Fr07UpdateStatus extends AppGroup {

        private static final String[] TOKENS = {"TO_READ", "READING", "FINISHED"};
        private static final String[] LABELS = {"To Read", "Reading", "Finished"};

        @ParameterizedTest
        @CsvSource({
            "0,0", "0,1", "0,2",
            "1,0", "1,1", "1,2",
            "2,0", "2,1", "2,2"
        })
        void transition_changesOnlyTargetBook(int from, int to) throws Exception {
            String target = "Target " + from + "to" + to;
            String bystander = "Bystander " + from + "to" + to;
            long targetId = add(target, "T Author", TOKENS[from]);
            add(bystander, "B Author", "READING");

            Resp redirect = app.updateStatus(targetId, TOKENS[to]);
            assertEquals(303, redirect.status());
            assertEquals("/?msg=updated", redirect.header("Location"));

            Resp page = app.followFlash(redirect);
            assertEquals(LABELS[to], page.rowByTitle(target).status());
            assertEquals("Reading", page.rowByTitle(bystander).status());
            assertEquals(targetId, page.rowByTitle(target).id());
        }

        @Test
        void afterUpdate_flashConfirmationIsShown() throws Exception {
            long id = add("Flash update book", "F Author", "TO_READ");
            Resp page = app.followFlash(app.updateStatus(id, "FINISHED"));
            assertTrue(page.body().contains(
                    "<div role=\"status\" data-flash=\"updated\">Reading status updated.</div>"));
        }

        @Test
        void updateKeepsPositionInList() throws Exception {
            long first = add("Position first", "P", "TO_READ");
            add("Position second", "P", "TO_READ");
            assertEquals(303, app.updateStatus(first, "FINISHED").status());
            List<String> titles = app.get("/").rows().stream().map(Row::title).toList();
            assertTrue(titles.indexOf("Position first") < titles.indexOf("Position second"));
        }

        @Test
        void unknownBookId_gives404WithMessage() throws Exception {
            Resp r = app.updateStatus(987654321L, "READING");
            assertEquals(404, r.status());
            assertTrue(r.body().contains("That book was not found."));
        }

        @Test
        void overflowingBookId_gives404() throws Exception {
            Resp r = app.postForm("/books/99999999999999999999/status", java.util.Map.of("status", "READING"));
            assertEquals(404, r.status());
        }

        @Test
        void invalidStatusOnUpdate_isRejectedAndStatusUnchanged() throws Exception {
            long id = add("Invalid update book", "I", "READING");
            Resp r = app.updateStatus(id, "DONE");
            assertEquals(400, r.status());
            assertTrue(r.body().contains("data-field=\"status\""));
            assertEquals("Reading", app.get("/").rowByTitle("Invalid update book").status());
        }
    }

    @Nested
    class Fr10Feedback extends AppGroup {

        @Test
        void validationFailure_repopulatesRawSubmittedValues() throws Exception {
            Resp r = app.addBook("  Kept title ", "", "READING");
            assertEquals(400, r.status());
            assertTrue(r.body().contains("name=\"title\" id=\"title\" maxlength=\"200\" value=\"  Kept title \""));
            assertTrue(r.body().contains("<option value=\"READING\" selected>"));
            assertTrue(r.body().contains("name=\"author\" id=\"author\" maxlength=\"200\" value=\"\" aria-invalid=\"true\""));
        }

        @Test
        void duplicateFailure_repopulatesAndShowsMessage() throws Exception {
            add("Feedback dup", "Feedback author", "TO_READ");
            Resp r = app.addBook("Feedback dup", "Feedback author", "FINISHED");
            assertEquals(409, r.status());
            assertTrue(r.body().contains("value=\"Feedback dup\""));
            assertTrue(r.body().contains("value=\"Feedback author\""));
            assertTrue(r.body().contains("<option value=\"FINISHED\" selected>"));
            assertTrue(r.body().contains("<p class=\"error-message\">"));
        }

        @Test
        void successPage_hasNoErrorRegion() throws Exception {
            Resp page = app.followFlash(app.addBook("Calm success", "Calm", "TO_READ"));
            assertFalse(page.body().contains("role=\"alert\""));
        }

        @Test
        void flash_isAllowListedAndNeverReflectsArbitraryText() throws Exception {
            Resp hostile = app.get("/?msg=%3Cscript%3Ealert(1)%3C/script%3E");
            assertEquals(200, hostile.status());
            assertFalse(hostile.body().contains("role=\"status\""));
            assertFalse(hostile.body().contains("alert(1)"));
            assertTrue(app.get("/?msg=added").body().contains("data-flash=\"added\""));
        }
    }

    @Nested
    class Nfr04MarkupAndEscaping extends AppGroup {

        private static final String HOSTILE = "<script>alert(1)</script>\"'&";
        private static final String HOSTILE_ESCAPED =
                "&lt;script&gt;alert(1)&lt;/script&gt;&quot;&#39;&amp;";

        @Test
        void hostileTitleAndAuthor_areEscapedEndToEnd() throws Exception {
            assertEquals(303, app.addBook(HOSTILE, "<b onmouseover=x>" + HOSTILE, "READING").status());
            Resp page = app.get("/");
            Row row = page.rowByTitle(HOSTILE_ESCAPED);
            assertNotNull(row, "escaped hostile title row missing");
            assertEquals("&lt;b onmouseover=x&gt;" + HOSTILE_ESCAPED, row.author());
            assertFalse(page.body().contains("<script>alert"));
            assertFalse(page.body().contains("<b onmouseover"));
        }

        @Test
        void hostileValuesInRepopulatedForm_areEscaped() throws Exception {
            Resp r = app.addBook("\"><script>alert(2)</script>", "", "TO_READ");
            assertEquals(400, r.status());
            assertFalse(r.body().contains("<script>alert(2)"));
            assertTrue(r.body().contains("value=\"&quot;&gt;&lt;script&gt;alert(2)&lt;/script&gt;\""));
        }

        @Test
        void page_isPlainHtmlWithoutScriptsOrExternalAssets() throws Exception {
            add("Markup check", "Markup", "TO_READ");
            Resp page = app.get("/");
            String lower = page.body().toLowerCase(java.util.Locale.ROOT);
            assertFalse(lower.contains("<script"));
            assertFalse(lower.contains("<link"));
            assertFalse(lower.contains("src="));
            assertFalse(lower.contains("http://"));
            assertFalse(lower.contains("https://"));
            assertTrue(lower.contains("<form id=\"add-form\" method=\"post\" action=\"/books\">"));
        }

        @Test
        void dashboard_isServedAsHtml() throws Exception {
            Resp page = app.get("/");
            assertEquals(200, page.status());
            assertTrue(page.header("Content-Type").startsWith("text/html"));
        }
    }
}
