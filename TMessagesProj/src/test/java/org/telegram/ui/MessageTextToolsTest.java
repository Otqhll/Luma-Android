package org.telegram.ui;

import org.junit.Test;
import java.util.Locale;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertNull;

public class MessageTextToolsTest {
    @Test
    public void extractsOnlyCompleteVisibleUrlEntities() {
        String prefix = "🌟 ";
        String url = "https://example.org/a?q=1#title";
        String message = prefix + url + " end";
        assertEquals(url, MessageTextTools.visibleLink(message, prefix.length(), url.length()));
        assertEquals("t.me/example", MessageTextTools.visibleLink("t.me/example", 0, 12));
        assertNull(MessageTextTools.visibleLink(message, 1, 3));
        assertNull(MessageTextTools.visibleLink(message, 0, 1));
        assertNull(MessageTextTools.visibleLink(message, prefix.length(), Integer.MAX_VALUE));
        assertNull(MessageTextTools.visibleLink("one two", 0, 7));
        assertNull(MessageTextTools.visibleLink("one\u202Etwo", 0, 7));
    }

    @Test
    public void collapseKeepsNormalParagraphsListsAndSingleBlankLinesExactly() {
        String ordinary = "  title  \n\n  - one\n  - two\r\n \t\r\n  text\u2028\u2028next\n";
        assertEquals(ordinary, MessageTextTools.collapseBlankLines(ordinary));
        String marked = "a\n\u200f\n\nq\u2029\n\nr\n\n\u0085s";
        assertEquals(marked, MessageTextTools.collapseBlankLines(marked));
    }

    @Test
    public void collapseHandlesMixedWhitespaceAndWholeLineSeparators() {
        String pasted = "  a  \r\n \t\n\u00a0\r\n   b\n\u2003\n\n\n  c\u2028 \u2028\t\u2028d";
        String expected = "  a  \r\n\r\n   b\n\n  c\u2028\u2028d";
        assertEquals(expected, MessageTextTools.collapseBlankLines(pasted));
        assertEquals(expected, MessageTextTools.collapseBlankLines(expected));
        assertEquals("a\r\rb", MessageTextTools.collapseBlankLines("a\r \n \rb"));
        assertEquals("a\n\nb", MessageTextTools.collapseBlankLines("a" + "\n".repeat(16000) + "b"));
    }

    @Test
    public void collapseOnlyTouchesBreaksInsideCompleteSelection() {
        assertFragment(MessageTextTools.DraftOperation.BLANK_LINES, "head\n\n\n", "a\r\n\r\n\r\nb", "\n\n\ntail", "a\r\n\r\nb");
        assertFragment(MessageTextTools.DraftOperation.BLANK_LINES, "a", "\n\n\n", "b", "\n\n");
        assertEquals(MessageTextTools.ReplacementStatus.UNSAFE_SELECTION, MessageTextTools.DraftOperation.BLANK_LINES
                .inSelection("a\r\n\n\n\nb", new MessageTextTools.TextSelection(2, 6), Locale.ROOT).status());
    }

    @Test
    public void searchCanUseAnExactForwardOrReverseSelectionWithoutTrimming() {
        String fragment = "  слово\n👩🏽‍🚀  ";
        String source = "a" + fragment + "b";
        assertEquals(fragment, MessageTextTools.selectedFragment(source, new MessageTextTools.TextSelection(1, source.length() - 1)));
        assertEquals(fragment, MessageTextTools.selectedFragment(source, new MessageTextTools.TextSelection(source.length() - 1, 1)));
        assertFalse(MessageTextTools.isBlankDraft(fragment));
        assertTrue(MessageTextTools.isBlankDraft(" \u200e\ufe0f\t"));
        String exact = "a".repeat(MessageTextTools.DRAFT_REPLACEMENT_LIMIT - 1);
        assertEquals(exact, MessageTextTools.selectedFragment("x" + exact, new MessageTextTools.TextSelection(1, exact.length() + 1)));
    }

    @Test
    public void searchNeverSeedsWithAnInvalidOrNonPartialSelection() {
        assertNull(MessageTextTools.selectedFragment("abc", new MessageTextTools.TextSelection(1, 1)));
        assertNull(MessageTextTools.selectedFragment("abc", new MessageTextTools.TextSelection(3, 0)));
        assertNull(MessageTextTools.selectedFragment("a👩🏽‍🚀b", new MessageTextTools.TextSelection(1, 3)));
        assertNull(MessageTextTools.selectedFragment("ae\u0301b", new MessageTextTools.TextSelection(1, 2)));
        assertNull(MessageTextTools.selectedFragment("a\ud83dz", new MessageTextTools.TextSelection(0, 1)));
        assertNull(MessageTextTools.selectedFragment("a".repeat(MessageTextTools.DRAFT_REPLACEMENT_LIMIT + 1),
                new MessageTextTools.TextSelection(0, 1)));
    }

    private static void assertFragment(MessageTextTools.DraftOperation operation, String left, String fragment,
                                       String right, String changed) {
        String text = left + fragment + right;
        int from = left.length();
        int to = from + fragment.length();
        int next = from + changed.length();
        for (boolean reverse : new boolean[]{false, true}) {
            MessageTextTools.TextSelection range = new MessageTextTools.TextSelection(reverse ? to : from, reverse ? from : to);
            MessageTextTools.Replacement edit = operation.inSelection(text, range, Locale.ROOT);
            assertEquals(MessageTextTools.ReplacementStatus.READY, edit.status());
            assertEquals(left + changed + right, edit.text());
            assertEquals(new MessageTextTools.TextSelection(reverse ? next : from, reverse ? from : next), edit.selection());
        }
    }

    @Test
    public void directToolsOnlyChangeTheSelectedFragment() {
        assertFragment(MessageTextTools.DraftOperation.UPPER, "von ", "straße", " weiter", "STRASSE");
        assertFragment(MessageTextTools.DraftOperation.LOWER, "СЛЕВА ", "ЁЛКА", " СПРАВА", "ёлка");
        assertFragment(MessageTextTools.DraftOperation.TO_RU, "Ghbdtn ", "Ghbdtn", " 😉 Ghbdtn", "Привет");
        assertFragment(MessageTextTools.DraftOperation.TO_EN, "Руддщ ", "Руддщ", " Руддщ", "Hello");
        assertFragment(MessageTextTools.DraftOperation.JOIN_LINES, "head\n", "a\r\nb\nc", "\ntail", "a b c");
    }

    @Test
    public void selectedCleanupKeepsSeparatorsWithoutChangingOutsideSpaces() {
        assertFragment(MessageTextTools.DraftOperation.SPACES, "a", "     ", "b", " ");
        assertFragment(MessageTextTools.DraftOperation.SPACES, "❤️", "  x  ", "да", " x ");
        assertFragment(MessageTextTools.DraftOperation.SPACES, "one   ", "\tx    y  ", "   two", "x y");
        assertFragment(MessageTextTools.DraftOperation.SPACES, "\u00a0", " \tx  ", "\u00a0", "x");
        assertFragment(MessageTextTools.DraftOperation.SPACES, "one", "  \n\t  ", "two", "\n");
        assertFragment(MessageTextTools.DraftOperation.SPACES, "one ", "    ", " two", "");
    }

    @Test
    public void directScopeAcceptsLocaleSpecificExpansionsAndRejectsBrokenCharactersOrOverflow() {
        MessageTextTools.Replacement tr = MessageTextTools.DraftOperation.LOWER.inSelection(
                "X İZ Y", new MessageTextTools.TextSelection(2, 4), Locale.forLanguageTag("tr"));
        assertEquals("X iz Y", tr.text());
        assertEquals(MessageTextTools.ReplacementStatus.UNSAFE_SELECTION, MessageTextTools.DraftOperation.UPPER
                .inSelection("a👩🏽‍💻b", new MessageTextTools.TextSelection(0, 3), Locale.ROOT).status());
        assertEquals(MessageTextTools.ReplacementStatus.UNSAFE_SELECTION, MessageTextTools.DraftOperation.UPPER
                .inSelection("a🐈b", new MessageTextTools.TextSelection(0, 0), Locale.ROOT).status());
        assertEquals(MessageTextTools.ReplacementStatus.TOO_LONG, MessageTextTools.DraftOperation.UPPER
                .inSelection("ß" + "u".repeat(MessageTextTools.DRAFT_REPLACEMENT_LIMIT - 1),
                        new MessageTextTools.TextSelection(0, 1), Locale.ROOT).status());
    }

    @Test
    public void countsUnicodeCodePointsWithoutSplittingEmoji() {
        assertEquals(4, MessageTextTools.characters("Я🚀\nA"));
        assertEquals(0, MessageTextTools.characters(""));
    }

    @Test
    public void wordsIgnoreWhitespacePunctuationAndStandaloneEmoji() {
        assertEquals(0, MessageTextTools.words("  … 🚀  !!!"));
        assertEquals(4, MessageTextTools.words("Привет, мир!\nLuma 8 🎵"));
        assertEquals(0, MessageTextTools.words(""));
    }

    @Test
    public void fixesKeyboardKeysIncludingCaseWithoutTouchingEmoji() {
        assertEquals("Привет мир! 🚀", MessageTextTools.keyboard("Ghbdtn vbh! 🚀", true));
        assertEquals("Hello", MessageTextTools.keyboard("Руддщ", false));
        String text = "ЁёЯя ЖЭбюЙцХЪ";
        assertEquals(text, MessageTextTools.keyboard(MessageTextTools.keyboard(text, false), true));
    }

    @Test
    public void cleansSpacesWithoutJoiningParagraphs() {
        assertEquals("Это текст\n\nЕщё строка", MessageTextTools.cleanSpaces("  Это \t текст   \n  \n  Ещё  строка  "));
    }

    @Test
    public void joinsSingleBreaksIncludingWindowsAndPastedLineSeparators() {
        assertEquals("Привет 🚀 мир! A B",
                MessageTextTools.joinWrappedLines("Привет \t\r\n  🚀\nмир!\rA\u2028B"));
        assertEquals("a b c d", MessageTextTools.joinWrappedLines("a\nb\nc\nd"));
        assertEquals("42\u00a0км дальше", MessageTextTools.joinWrappedLines("42\u00a0км\u00a0\n\u2003дальше"));
    }

    @Test
    public void joiningLeavesParagraphsAndUnrelatedSpacingIntact() {
        String text = "\n  A  B\nC\r\n \t\r\n  D\nE\u2029F\n\nG\n";
        String expected = "\n  A  B C\r\n \t\r\n  D E\u2029F\n\nG\n";
        assertEquals(expected, MessageTextTools.joinWrappedLines(text));
        assertEquals(expected, MessageTextTools.joinWrappedLines(expected));
        assertEquals("", MessageTextTools.joinWrappedLines(""));
        assertEquals("  \n\t \r\n", MessageTextTools.joinWrappedLines("  \n\t \r\n"));
    }

    @Test
    public void joiningKeepsListMarkersAndIndentationButJoinsWrappedItems() {
        String text = "Задачи:  \r\n  - один\r\n    и ещё 🚀\r\n  - два\r\n"
                + "\t•\u00a0три\u2028  продолжение\n  * четыре\n\n1. пункт\n2) второй\n   пример";
        String expected = "Задачи:  \r\n  - один и ещё 🚀\r\n  - два\r\n"
                + "\t•\u00a0три продолжение\n  * четыре\n\n1. пункт\n2) второй пример";
        assertEquals(expected, MessageTextTools.joinWrappedLines(text));
        assertEquals(expected, MessageTextTools.joinWrappedLines(expected));
        String numbered = "список\n1.\ta\n12)\u2003b\n123. c\n١. واحد\n٢. اثنان";
        assertEquals(numbered, MessageTextTools.joinWrappedLines(numbered));
    }

    @Test
    public void joiningStillCombinesProseDecimalsYearsAndMinusSigns() {
        String text = "цена\n2.75 €, температура\n-12°; год\n2026. Слово\n*курсив*\n-не пункт\n1)слово";
        assertEquals("цена 2.75 €, температура -12°; год 2026. Слово *курсив* -не пункт 1)слово",
                MessageTextTools.joinWrappedLines(text));
    }

    @Test
    public void joiningDoesNotEraseListBreakWhenSelectionStopsInsideMarker() {
        String text = "🧭 до\nперенос\r\n  12. пункт\nвне";
        int start = text.indexOf("до");
        for (int end = text.indexOf("12") + 1; end <= text.indexOf("пункт"); end++) {
            MessageTextTools.Replacement edit = MessageTextTools.DraftOperation.JOIN_LINES.inSelection(text,
                    new MessageTextTools.TextSelection(end, start), Locale.ROOT);
            assertEquals(MessageTextTools.ReplacementStatus.READY, edit.status());
            assertEquals("🧭 до перенос\r\n  12. пункт\nвне", edit.text());
            assertEquals(new MessageTextTools.TextSelection(end, start), edit.selection());
        }
    }

    @Test
    public void joiningPreservesMixedNewlineAndDirectionalMarkOnlyParagraphBreaks() {
        String text = "أول\n\u200f \t\nثان\u0085\nthird\r\nfourth\u2029fifth";
        assertEquals("أول\n\u200f \t\nثان\u0085\nthird fourth\u2029fifth",
                MessageTextTools.joinWrappedLines(text));
        assertEquals("أول \u200f \u200e ثان",
                MessageTextTools.joinWrappedLines("أول \u200f \r\n \u200e ثان"));
        assertEquals("A\n\u200b\nB C\u000b\nD\u000c\nE",
                MessageTextTools.joinWrappedLines("A\n\u200b\nB\nC\u000b\nD\u000c\nE"));
    }

    @Test
    public void acceptsOnlyPositiveServerIds() {
        assertEquals(7, MessageTextTools.messageId("0007"));
        assertEquals(123, MessageTextTools.messageId("١٢٣"));
        assertEquals(7, MessageTextTools.messageId("𝟳"));
        assertEquals(1000000000, MessageTextTools.messageId("𝟭" + "𝟬".repeat(9)));
        assertEquals(0, MessageTextTools.messageId("𝟬".repeat(10) + "𝟳"));
        assertEquals(0, MessageTextTools.messageId("\ud835"));
        assertEquals(Integer.MAX_VALUE, MessageTextTools.messageId("2147483647"));
        for (String id : new String[]{null, "", "0", "-1", "3.5", "1a", "1 2", "2147483648", "00000000001"}) {
            assertEquals(id, 0, MessageTextTools.messageId(id));
        }
    }

    @Test
    public void replacesExactNonOverlappingMatchesWithoutRescanningInsertedText() {
        assertReplacement("Banana banana BANANA", "ana", "anana", "Bananana bananana BANANA", 2);
        assertReplacement("aaaaa", "aa", "X", "XXa", 2);
        assertReplacement("one one", "one", "one one", "one one one one", 2);
        assertReplacement("The abcababcabx end", "abcabx", "XY", "The abcabXY end", 1);
    }

    @Test
    public void replacementHandlesLiteralSyntaxAndMultilineUnicode() {
        assertReplacement(".$1 .? .$1", ".$1", "\\$2", "\\$2 .? \\$2", 2);
        assertReplacement("Строка\r\n🧑‍🔬 café \u0645\u0631\u062d\u0628\u0627 cafe\u0301\n",
                "\r\n🧑‍🔬", "\n🚀", "Строка\n🚀 café \u0645\u0631\u062d\u0628\u0627 cafe\u0301\n", 1);
        assertReplacement("café cafe\u0301 CAFÉ", "café", "чай", "чай cafe\u0301 CAFÉ", 1);
        assertReplacement("Привет 🚀, emoji 🚀", " 🚀", "", "Привет, emoji", 2);
        assertReplacement("x\u00a0x", "\u00a0", " ", "x x", 1);
    }

    @Test
    public void replacementRejectsAnEmptyOrInvalidDraftRatherThanDroppingText() {
        assertRejected("abc", "", "x", MessageTextTools.ReplacementStatus.EMPTY_QUERY);
        assertRejected("Word", "word", "x", MessageTextTools.ReplacementStatus.NO_MATCH);
        assertRejected("x", "x", "x", MessageTextTools.ReplacementStatus.NO_CHANGE);
        assertRejected("x", "x", "", MessageTextTools.ReplacementStatus.EMPTY_RESULT);
        assertRejected("\r\n\u00a0x\u2003\u200f", "x", "", MessageTextTools.ReplacementStatus.EMPTY_RESULT);
        assertRejected("🚀x", "\uD83D", "y", MessageTextTools.ReplacementStatus.INVALID_TEXT);
        assertRejected("🚀x", "x", "\uDE80", MessageTextTools.ReplacementStatus.INVALID_TEXT);
    }

    @Test
    public void previewHighlightsOnlyInsertedTextNotExistingOccurrences() {
        String source = "X tag X tag";
        var all = MessageTextTools.replaceLiteral(source, "tag", "X");
        assertEquals("X X X X", all.text());
        assertEquals(java.util.Arrays.asList(new MessageTextTools.TextSelection(2, 3),
                new MessageTextTools.TextSelection(6, 7)), all.insertedRanges());
        var reversed = new MessageTextTools.TextSelection(source.length(), 8);
        var scoped = MessageTextTools.replaceInSelection(source, "tag", "🚀", reversed, true);
        assertEquals("X tag X 🚀", scoped.text());
        assertEquals(java.util.Collections.singletonList(new MessageTextTools.TextSelection(8, 10)), scoped.insertedRanges());
        assertTrue(MessageTextTools.replaceLiteral(source, "tag", "").insertedRanges().isEmpty());
        assertTrue(MessageTextTools.replaceLiteral(source, "missing", "word").insertedRanges().isEmpty());
    }

    @Test
    public void previewMergesAdjacentRangesAndAvoidsPartialOrUnboundedStyling() {
        var adjacent = MessageTextTools.replaceLiteral("a".repeat(8192), "a", "🎵");
        assertEquals(8192, adjacent.count());
        assertEquals(java.util.Collections.singletonList(new MessageTextTools.TextSelection(0, 16384)), adjacent.insertedRanges());
        assertEquals(64, MessageTextTools.replaceLiteral("a ".repeat(64), "a", "x").insertedRanges().size());
        var dense = MessageTextTools.replaceLiteral("a ".repeat(65), "a", "x");
        assertEquals(65, dense.count());
        assertEquals("x ".repeat(65), dense.text());
        assertTrue(dense.insertedRanges().isEmpty());
        assertTrue(MessageTextTools.replaceLiteral("a\u0301", "a", "e").insertedRanges().isEmpty());
    }

    @Test
    public void selectedRangeOnlyPreservesOutsideTextDirectionAndScope() {
        String source = "tag | tag 🚀 tag | tag";
        int left = source.indexOf('|') + 2, right = source.lastIndexOf('|') - 1;
        var backwards = new MessageTextTools.TextSelection(right, left);
        assertTrue(MessageTextTools.canLimitToSelection(source, backwards));
        var all = MessageTextTools.replaceInSelection(source, "tag", "🍋", backwards, false);
        assertEquals("tag | 🍋 🚀 🍋 | tag", all.text());
        assertEquals(2, all.count());
        assertEquals(new MessageTextTools.TextSelection(right - 2, left), all.selection());
        var forward = new MessageTextTools.TextSelection(left, right);
        var first = MessageTextTools.replaceInSelection(source, "tag", "lime", forward, true);
        assertEquals("tag | lime 🚀 tag | tag", first.text());
        assertEquals(1, first.count());
        assertEquals(new MessageTextTools.TextSelection(left, right + 1), first.selection());
        var deleted = MessageTextTools.replaceInSelection(source, "tag 🚀 tag", "", forward, false);
        assertEquals("tag |  | tag", deleted.text());
        assertEquals(new MessageTextTools.TextSelection(left, left), deleted.selection());
        assertEquals(MessageTextTools.ReplacementStatus.NO_MATCH,
                MessageTextTools.replaceInSelection(source, "| tag", "out", forward, false).status());
    }

    @Test
    public void selectedRangeNeverIncludesHalfAnEmojiOrGrapheme() {
        for (String glyph : new String[]{"🚀", "🧑‍🔬", "👍🏽", "🇪🇪", "1️⃣", "❤️", "e\u0301", "\r\n",
                "🏴\udb40\udc67\udb40\udc62\udb40\udc7f"}) {
            String source = "L" + glyph + "R";
            var full = new MessageTextTools.TextSelection(1, source.length() - 1);
            assertTrue(glyph, MessageTextTools.canLimitToSelection(source, full));
            assertEquals("LxR", MessageTextTools.replaceInSelection(source, glyph, "x", full, false).text());
            for (int i = 1; i < glyph.length(); i++) {
                var split = new MessageTextTools.TextSelection(1, i + 1);
                assertFalse(glyph, MessageTextTools.canLimitToSelection(source, split));
                assertEquals(MessageTextTools.ReplacementStatus.UNSAFE_SELECTION,
                        MessageTextTools.replaceInSelection(source, glyph, "x", split, true).status());
                if (!Character.isLowSurrogate(glyph.charAt(i))) {
                    assertEquals(MessageTextTools.ReplacementStatus.UNSAFE_SELECTION,
                            MessageTextTools.replaceInSelection(source, glyph.substring(0, i), "x", full, false).status());
                }
            }
        }
        var middle = new MessageTextTools.TextSelection(2, 3);
        assertEquals(MessageTextTools.ReplacementStatus.UNSAFE_SELECTION,
                MessageTextTools.replaceInSelection("👨x👩", "x", "\u200d", middle, true).status());
        assertEquals(MessageTextTools.ReplacementStatus.UNSAFE_SELECTION,
                MessageTextTools.replaceInSelection("🇪x🇪", "x", "", middle, false).status());
    }

    @Test
    public void selectedRangeCannotEscapeItsBoundsOrExceedWholeDraftLimit() {
        String source = "AXA";
        for (var invalid : new MessageTextTools.TextSelection[]{new MessageTextTools.TextSelection(0, 0),
                new MessageTextTools.TextSelection(-1, 1), new MessageTextTools.TextSelection(2, 4)}) {
            assertFalse(MessageTextTools.canLimitToSelection(source, invalid));
            assertEquals(MessageTextTools.ReplacementStatus.UNSAFE_SELECTION,
                    MessageTextTools.replaceInSelection(source, "A", "B", invalid, false).status());
        }
        var middle = new MessageTextTools.TextSelection(1, 2);
        assertEquals(MessageTextTools.ReplacementStatus.NO_MATCH,
                MessageTextTools.replaceInSelection(source, "A", "B", middle, false).status());
        int limit = MessageTextTools.DRAFT_REPLACEMENT_LIMIT;
        assertEquals(limit, MessageTextTools.replaceInSelection(source, "X", "b".repeat(limit - 2), middle, false).text().length());
        assertEquals(MessageTextTools.ReplacementStatus.TOO_LONG,
                MessageTextTools.replaceInSelection(source, "X", "b".repeat(limit - 1), middle, true).status());
        assertEquals(MessageTextTools.ReplacementStatus.EMPTY_RESULT,
                MessageTextTools.replaceInSelection(" X ", "X", "", middle, false).status());
    }

    @Test
    public void firstMatchOnlyKeepsLaterTextAndSelectionIntact() {
        String text = "a к 🍋\na 🍋 end";
        int second = text.lastIndexOf("🍋");
        var selection = new MessageTextTools.TextSelection(second + 2, second);
        var first = MessageTextTools.replaceLiteral(text, "🍋", "lime", selection, true);
        assertEquals(MessageTextTools.ReplacementStatus.READY, first.status());
        assertEquals("a к lime\na 🍋 end", first.text());
        assertEquals(1, first.count());
        assertEquals(new MessageTextTools.TextSelection(second + 4, second + 2), first.selection());
        assertEquals("a к lime\na lime end", MessageTextTools.replaceLiteral(text, "🍋", "lime", selection).text());
    }

    @Test
    public void firstMatchOnlyHandlesOverlapsDeletionAndLimits() {
        var caret = new MessageTextTools.TextSelection(1, 1);
        var deletion = MessageTextTools.replaceLiteral("aaaaa", "aa", "", caret, true);
        assertEquals("aaa", deletion.text());
        assertEquals(new MessageTextTools.TextSelection(0, 0), deletion.selection());
        assertEquals(MessageTextTools.ReplacementStatus.EMPTY_RESULT,
                MessageTextTools.replaceLiteral("a", "a", "", caret, true).status());
        assertEquals(MessageTextTools.ReplacementStatus.NO_MATCH,
                MessageTextTools.replaceLiteral("A", "a", "b", caret, true).status());
        int limit = MessageTextTools.DRAFT_REPLACEMENT_LIMIT;
        var exact = MessageTextTools.replaceLiteral("aa", "a", "x".repeat(limit - 1), caret, true);
        assertEquals(limit, exact.text().length());
        assertEquals('a', exact.text().charAt(limit - 1));
        assertEquals(MessageTextTools.ReplacementStatus.TOO_LONG,
                MessageTextTools.replaceLiteral("aa", "a", "x".repeat(limit), caret, true).status());
    }

    @Test
    public void variationSelectorsAloneDoNotMakeADraftOrParagraphVisible() {
        for (String marks : new String[]{"\ufe0f", "\ufe0e", "\u180b", "\u034f", "\udb40\udd00\udb40\uddef"}) {
            assertRejected("❤" + marks, "❤", "", MessageTextTools.ReplacementStatus.EMPTY_RESULT);
            String text = "one\n" + marks + "\ntwo\nthree";
            assertEquals("one\n" + marks + "\ntwo three", MessageTextTools.joinWrappedLines(text));
        }
        assertReplacement("tag ❤️ tag", "tag", "слово", "слово ❤️ слово", 2);
        assertReplacement("tag", "tag", "cafe\u0301", "cafe\u0301", 1);
    }

    @Test
    public void replacementBoundsInputsAndDoesNotProducePartialOversizedResults() {
        int limit = MessageTextTools.DRAFT_REPLACEMENT_LIMIT;
        String full = "x".repeat(limit);
        assertReplacement(full, "x", "y", "y".repeat(limit), limit);
        assertRejected(full, "x", "🚀", MessageTextTools.ReplacementStatus.TOO_LONG);
        assertRejected(full + "x", "x", "y", MessageTextTools.ReplacementStatus.TOO_LONG);
        assertRejected("x", "x", full + "x", MessageTextTools.ReplacementStatus.TOO_LONG);
        assertRejected("x", full + "x", "y", MessageTextTools.ReplacementStatus.TOO_LONG);
        assertRejected(full, "x".repeat(limit / 2) + "y", "z", MessageTextTools.ReplacementStatus.NO_MATCH);
    }

    @Test
    public void replacementMapsRangesAcrossRepeatedChangesAndKeepsSelectionDirection() {
        assertMappedSelection("a KEEP a KEEP a", "a", "🚀", 9, 13, 11, 15);
        assertMappedSelection("a KEEP a KEEP a", "a", "🚀", 13, 9, 15, 11);
        assertMappedSelection("pre 🚀 line\r\nלשמור!", "line\r\n", "جملة\n", 13, 18, 12, 17);
        assertMappedSelection("a keep aa end", "aa", "", 2, 9, 2, 7);
    }

    @Test
    public void replacementMapsCaretAndSelectionFragmentAtMatchBoundaries() {
        assertMappedSelection("xxabcxx", "abc", "😀!", 0, 0, 0, 0);
        assertMappedSelection("xxabcxx", "abc", "😀!", 2, 2, 2, 2);
        assertMappedSelection("xxabcxx", "abc", "😀!", 3, 3, 5, 5);
        assertMappedSelection("xxabcxx", "abc", "😀!", 3, 4, 2, 5);
        assertMappedSelection("xxabcxx", "abc", "😀!", 4, 3, 5, 2);
        assertMappedSelection("xxabcxx", "abc", "", 3, 4, 2, 2);
        assertMappedSelection("aa aa", "a", "xy", 1, 1, 2, 2);
    }

    @Test
    public void selectionCaptureClampsMissingAndMidSurrogateOffsets() {
        String source = "a🚀b";
        assertEquals(new MessageTextTools.TextSelection(1, 1), MessageTextTools.TextSelection.capture(source, 2, 2));
        assertEquals(new MessageTextTools.TextSelection(4, 1), MessageTextTools.TextSelection.capture(source, 99, 2));
        assertEquals(new MessageTextTools.TextSelection(4, 4), MessageTextTools.TextSelection.capture(source, -1, 1));
        assertMappedSelection(source, "b", "!", 2, 2, 1, 1);
    }

    private static void assertMappedSelection(String source, String query, String replacement,
                                               int start, int end, int expectedStart, int expectedEnd) {
        MessageTextTools.TextSelection selection = MessageTextTools.TextSelection.capture(source, start, end);
        MessageTextTools.Replacement result = MessageTextTools.replaceLiteral(source, query, replacement, selection);
        assertEquals(MessageTextTools.ReplacementStatus.READY, result.status());
        assertEquals(new MessageTextTools.TextSelection(expectedStart, expectedEnd), result.selection());
    }

    private static void assertReplacement(String source, String query, String replacement, String expected, int count) {
        MessageTextTools.Replacement result = MessageTextTools.replaceLiteral(source, query, replacement);
        assertEquals(MessageTextTools.ReplacementStatus.READY, result.status());
        assertEquals(expected, result.text());
        assertEquals(count, result.count());
    }

    private static void assertRejected(String source, String query, String replacement, MessageTextTools.ReplacementStatus expected) {
        MessageTextTools.Replacement result = MessageTextTools.replaceLiteral(source, query, replacement);
        assertEquals(expected, result.status());
        assertEquals(null, result.text());
        assertEquals(0, result.count());
    }

    @Test
    public void handlesNullAndEmptyInputsAndFallbackLocaleSafely() {
        assertNull(MessageTextTools.keyboard(null, true));
        assertNull(MessageTextTools.cleanSpaces(null));
        assertNull(MessageTextTools.collapseBlankLines(null));
        assertNull(MessageTextTools.joinWrappedLines(null));
        assertTrue(MessageTextTools.isBlankDraft(null));
        assertEquals(0, MessageTextTools.characters(null));
        assertEquals(0, MessageTextTools.words(null));
        assertEquals(new MessageTextTools.TextSelection(0, 0), MessageTextTools.TextSelection.capture(null, 0, 1));
        assertFalse(MessageTextTools.canLimitToSelection(null, new MessageTextTools.TextSelection(0, 1)));
        assertFalse(MessageTextTools.canLimitToSelection("abc", null));
        assertFalse(MessageTextTools.canLimitToSelection("a\ud83dz", new MessageTextTools.TextSelection(0, 1)));
        assertNull(MessageTextTools.selectedFragment(null, new MessageTextTools.TextSelection(0, 1)));
        assertEquals(MessageTextTools.ReplacementStatus.INVALID_TEXT,
                MessageTextTools.replaceLiteral(null, "a", "b").status());
        assertEquals(MessageTextTools.ReplacementStatus.INVALID_TEXT,
                MessageTextTools.replaceLiteral("abc", null, "b").status());
        assertEquals(MessageTextTools.ReplacementStatus.INVALID_TEXT,
                MessageTextTools.replaceLiteral("abc", "a", null).status());
        assertEquals(MessageTextTools.ReplacementStatus.UNSAFE_SELECTION,
                MessageTextTools.replaceLiteral("abc", "a", "b", null).status());
        assertNull(MessageTextTools.DraftOperation.UPPER.apply(null, Locale.ROOT));
        assertEquals("ABC", MessageTextTools.DraftOperation.UPPER.apply("abc", null));
        assertEquals("abc", MessageTextTools.DraftOperation.LOWER.apply("ABC", null));
    }

    @Test
    public void draftOperationRejectsSplitSurrogatesAsUnsafeSelectionAndMalformedTextAsInvalid() {
        assertEquals(MessageTextTools.ReplacementStatus.UNSAFE_SELECTION,
                MessageTextTools.DraftOperation.UPPER.inSelection("a👩🏽‍💻b",
                        new MessageTextTools.TextSelection(0, 2), Locale.ROOT).status());
        assertEquals(MessageTextTools.ReplacementStatus.UNSAFE_SELECTION,
                MessageTextTools.DraftOperation.SPACES.inSelection("a🚀b",
                        new MessageTextTools.TextSelection(2, 3), Locale.ROOT).status());
        assertEquals(MessageTextTools.ReplacementStatus.INVALID_TEXT,
                MessageTextTools.DraftOperation.UPPER.inSelection("a\uD83Db",
                        new MessageTextTools.TextSelection(0, 1), Locale.ROOT).status());
        assertEquals(MessageTextTools.ReplacementStatus.INVALID_TEXT,
                MessageTextTools.DraftOperation.UPPER.inSelection(null,
                        new MessageTextTools.TextSelection(0, 1), Locale.ROOT).status());
        assertEquals(MessageTextTools.ReplacementStatus.UNSAFE_SELECTION,
                MessageTextTools.DraftOperation.UPPER.inSelection("abc", null, Locale.ROOT).status());
        assertEquals("a\r\nb", MessageTextTools.cleanSpaces("  a  \r\n  b  "));
    }
}
