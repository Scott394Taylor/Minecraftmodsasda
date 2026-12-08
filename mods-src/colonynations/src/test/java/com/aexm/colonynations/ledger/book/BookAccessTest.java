package com.aexm.colonynations.ledger.book;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/** Realm Ledger Phase 6 part 2 (docs/ledger/design.md section 23): text size, palette, marks, keyboard rows, labels. */
class BookAccessTest
{
    @Test
    void textSizesKeepTheOldNormalAndFitWholeLinesInARow()
    {
        assertEquals(0.7, BookAccess.TextSize.NORMAL.scale());
        // 20-pixel text pane, 9-pixel lines: 3 lines at 0.6 and 0.7 (as before), 2 at 0.85 and 1.0.
        assertEquals(3, BookAccess.TextSize.SMALL.linesPerRow());
        assertEquals(3, BookAccess.TextSize.NORMAL.linesPerRow());
        assertEquals(2, BookAccess.TextSize.LARGE.linesPerRow());
        assertEquals(2, BookAccess.TextSize.LARGEST.linesPerRow());
        for (final BookAccess.TextSize s : BookAccess.TextSize.values())
        {
            assertEquals(true, s.linesPerRow() * BookAccess.FONT_LINE * s.scale() <= BookAccess.ROW_TEXT_HEIGHT, s.name());
        }
        assertEquals(BookAccess.TextSize.SMALL, BookAccess.TextSize.LARGEST.next());
    }

    @Test
    void theColourblindPaletteIsOkabeItoBlueAndVermillionAndEveryStateHasAMark()
    {
        assertEquals(0x0072B2, BookAccess.Palette.COLORBLIND.good());
        assertEquals(0xD55E00, BookAccess.Palette.COLORBLIND.warn());
        assertEquals(0x00AA00, BookAccess.Palette.STANDARD.good());
        assertEquals(0xAA0000, BookAccess.Palette.STANDARD.warn());
        assertEquals("+ ", BookAccess.mark(BookAccess.GOOD));
        assertEquals("! ", BookAccess.mark(BookAccess.WARN));
        assertEquals("", BookAccess.mark(0));
        assertNotEquals(BookAccess.mark(BookAccess.GOOD), BookAccess.mark(BookAccess.WARN));
    }

    @Test
    void upAndDownStepOverRowsWithoutAButtonAndStopAtTheEnds()
    {
        final List<Boolean> rows = List.of(false, true, false, false, true, false);
        assertEquals(1, BookAccess.step(rows, -1, 1));
        assertEquals(4, BookAccess.step(rows, 1, 1));
        assertEquals(4, BookAccess.step(rows, 4, 1));
        assertEquals(1, BookAccess.step(rows, 4, -1));
        assertEquals(1, BookAccess.step(rows, 1, -1));
        assertEquals(4, BookAccess.step(rows, -1, -1));
        assertEquals(-1, BookAccess.step(List.of(false, false), -1, 1));
        assertEquals(-1, BookAccess.step(List.of(), -1, -1));
    }

    @Test
    void theChosenRowIsScrolledIntoView()
    {
        // Rows are 24 high; a list 180 high shows 7.5 rows.
        assertEquals(0.0, BookAccess.scrollTo(0, 180, 48));
        assertEquals(48.0, BookAccess.scrollTo(3, 180, 48));
        assertEquals(24.0 * 10 - 180, BookAccess.scrollTo(9, 180, 0));
        assertEquals(30.0, BookAccess.scrollTo(-1, 180, 30));
    }

    @Test
    void longLabelsShrinkToFitTheirButtonButNotBelowTheFloor()
    {
        // "Open" (about 24 px) on a 36-px button at 0.7 fits as it is.
        assertEquals(0.7, BookAccess.labelScale(24, 36, 0.7));
        assertEquals(32.0 / 60, BookAccess.labelScale(60, 36, 0.7), 1e-9);
        assertEquals(BookAccess.MIN_LABEL_SCALE, BookAccess.labelScale(200, 36, 0.7));
        assertEquals(0.7, BookAccess.labelScale(0, 36, 0.7));
    }
}
