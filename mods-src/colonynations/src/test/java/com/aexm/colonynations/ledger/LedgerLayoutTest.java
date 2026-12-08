package com.aexm.colonynations.ledger;

import com.aexm.colonynations.ledger.book.BookLayout;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Realm Ledger Phase 1 (roadmap "loads every layout file"): both book layouts parse, have the size {@link BookLayout}
 * computes the layout choice with, and hold every pane id {@code ledger/client/WindowLedger} looks up. The CI server
 * has no client, so this is checked here rather than by opening the window in a GameTest. Run from the mod folder.
 */
class LedgerLayoutTest
{
    private static final Path DIR = Path.of("src/main/resources/assets/colonynations/gui/ledger");

    private static Document read(final String file) throws Exception
    {
        final DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        return f.newDocumentBuilder().parse(Files.newInputStream(DIR.resolve(file)));
    }

    private static Set<String> ids(final Document d)
    {
        final Set<String> out = new HashSet<>();
        final NodeList all = d.getElementsByTagName("*");
        for (int i = 0; i < all.getLength(); i++)
        {
            final String id = ((Element) all.item(i)).getAttribute("id");
            if (!id.isEmpty())
            {
                out.add(id);
            }
        }
        return out;
    }

    @Test
    void bothLayoutsHaveTheirSizeAndEveryPaneTheWindowUses() throws Exception
    {
        final Document spread = read("book.xml");
        assertEquals(BookLayout.SPREAD_WIDTH + " " + BookLayout.SPREAD_HEIGHT, spread.getDocumentElement().getAttribute("size"));
        assertTrue(ids(spread).containsAll(List.of("crumb", "title", "rows", "text", "ract", "back", "contents", "fwd", "toc", "toctitle", "tact", "find", "findgo")),
            "spread ids: " + ids(spread));

        final Document single = read("book_single.xml");
        assertEquals(BookLayout.SINGLE_WIDTH + " " + BookLayout.SINGLE_HEIGHT, single.getDocumentElement().getAttribute("size"));
        assertTrue(ids(single).containsAll(List.of("crumb", "title", "rows", "text", "ract", "back", "contents", "fwd", "find", "findgo")),
            "single ids: " + ids(single));
        assertTrue(!ids(single).contains("toc"), "the single page has no contents list of its own");
    }
}
