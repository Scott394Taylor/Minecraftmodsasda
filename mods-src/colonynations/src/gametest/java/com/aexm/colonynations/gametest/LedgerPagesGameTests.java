package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.faction.FactionDirectory;
import com.aexm.colonynations.ledger.LedgerPages;
import com.aexm.colonynations.ledger.api.LedgerApi;
import com.aexm.colonynations.ledger.api.LedgerBlock;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.ledger.config.LedgerConfig;
import com.aexm.colonynations.ledger.net.LedgerPagePayload;
import com.aexm.colonynations.ledger.net.LedgerPageRequestPayload;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.PlayerNations;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Realm Ledger (spec 09) Phase 2 on the real server (docs/ledger/roadmap.md, Phase 2 tests): the page registry and the
 * pages the book gets from the server. Three AI factions are put into the save (abstract settlements, nothing is built)
 * and a player faction for a {@link QuietPlayer}: one faction met, one only heard of, one never met. Then:
 * <ol>
 *   <li>Every registered page builds without an error line and under {@link PageSnapshot#MAX_BYTES}.</li>
 *   <li>Server filtering: no page, for any link the client could send (including the unmet faction's id and every action
 *       the panel knows), carries the unmet faction's name, leader or settlement, also after the page packet is encoded
 *       and decoded (the raw bytes are searched), nor its id unless the client sent that id in the link (the answer
 *       echoes the link). The met faction's name does arrive, so the check is not empty.</li>
 *   <li>Deep links: every link a page offers resolves to a registered page, or to the book's own contents.</li>
 *   <li>Actions: "pin" on a faction page runs the panel's code and answers in the page's status line.</li>
 *   <li>A page larger than 32 KB is trimmed to fit with a line saying so.</li>
 *   <li>The request packet starts and stops the page's updates.</li>
 * </ol>
 * Everything added to the world state is removed again. Lines starting with {@code [colonynations-test] ledger pages}
 * in the log tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LedgerPagesGameTests
{
    private LedgerPagesGameTests()
    {
    }

    private static void check(final boolean ok, final String what)
    {
        if (!ok)
        {
            throw new GameTestAssertException(what);
        }
    }

    private static void note(final String line)
    {
        ColonyNations.LOGGER.info("[colonynations-test] ledger pages: {}", line);
    }

    private static Nation ai(final WorldState state, final String id, final String name, final String leader, final String sid, final int x,
                             final int z)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = name;
        n.leaderName = leader;
        n.government = "polis";
        n.leaderSeed = 0x2345_6789L;
        final Settlement s = new Settlement();
        s.id = sid;
        s.nation = id;
        s.name = name + " Hall";
        s.x = x;
        s.z = z;
        s.population = 31;
        s.state = SettlementState.ABSTRACT;
        n.settlements.add(sid);
        n.capital = sid;
        state.nations.put(id, n);
        state.settlements.put(sid, s);
        return n;
    }

    /** A component with its translation key and arguments spelled out (the server has no language file). */
    private static String describe(final Component c)
    {
        return c.getString() + " " + c;
    }

    /** Everything the client could read from a page packet, after a real encode and decode, plus the raw bytes. */
    private static String wire(final ServerLevel level, final String link, final PageSnapshot page)
    {
        final LedgerPagePayload p = new LedgerPagePayload(link, true, page);
        final RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
        try
        {
            LedgerPagePayload.CODEC.encode(buf, p);
            final byte[] raw = new byte[buf.readableBytes()];
            buf.getBytes(buf.readerIndex(), raw);
            final LedgerPagePayload back = LedgerPagePayload.CODEC.decode(buf);
            check(back.link().equals(link) && back.found() && back.page().blocks().size() == page.blocks().size(),
                "the page packet for " + link + " changed in its codec");
            final StringBuilder text = new StringBuilder(new String(raw, StandardCharsets.UTF_8));
            text.append('|').append(describe(back.page().title())).append('|').append(describe(back.page().status()));
            for (final LedgerBlock b : back.page().blocks())
            {
                text.append('|').append(describe(b.text())).append('|').append(b.action()).append('|').append(b.link()).append('|')
                    .append(describe(b.label()));
            }
            return text.toString();
        }
        finally
        {
            buf.release();
        }
    }

    /** Builds a page as the book would get it and checks its size and that no provider failed. */
    private static PageSnapshot page(final ServerLevel level, final ServerPlayer player, final LinkId link, final String action)
    {
        final PageSnapshot page = LedgerPages.build(player, link, action);
        final int bytes = LedgerPages.bytes(page, level.registryAccess());
        check(bytes <= PageSnapshot.MAX_BYTES, link + " is " + bytes + " bytes");
        check(!describe(page.title()).contains("colonynations.ledger.page.failed"), link + " failed to build");
        for (final LedgerBlock b : page.blocks())
        {
            check(!describe(b.text()).contains("colonynations.ledger.page.failed"), link + " failed to build");
        }
        return page;
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "colonynations_ledger")
    public static void ledgerPagesShowOnlyMetFactions(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final NationsService svc = NationsService.of(level.getServer());
        check(LedgerConfig.enabled(), "the Realm Ledger is off");
        final WorldState state = svc.state();
        final ServerPlayer player = QuietPlayer.create(level, "CNLedgerPages");
        final String uuid = player.getStringUUID();
        final String dim = level.dimension().location().toString();
        final List<String> addedNations = new ArrayList<>();
        final List<String> addedSettlements = new ArrayList<>();
        try
        {
            final Settlement home = PlayerNations.register(state, dim, 990_101, "Ledgerhold", 62_000, 64, 9_000, uuid, true);
            final Nation own = state.nation(home.nation);
            addedNations.add(own.id);
            addedSettlements.add(home.id);
            final Nation met = ai(state, "cnledger_met", "Ostfalia", "Brunhild", "cnledger_s1", 62_610, 9_130);
            final Nation heard = ai(state, "cnledger_heard", "Varnmark", "Ragnhild", "cnledger_s2", 64_000, 9_000);
            final Nation unknown = ai(state, "cnledger_unknown", "Quellstadt", "Siegbert", "cnledger_s3", 63_000, 10_000);
            addedNations.addAll(List.of(met.id, heard.id, unknown.id));
            addedSettlements.addAll(List.of("cnledger_s1", "cnledger_s2", "cnledger_s3"));
            Diplomacy.learn(met, uuid, Diplomacy.MET);
            Diplomacy.learn(heard, own.id, Diplomacy.HEARD);
            final List<String> secrets = List.of("Quellstadt", "Siegbert", unknown.id, "cnledger_s3");

            // 1. Every registered page builds, for the met faction, the heard-of one and the unmet one.
            final List<LedgerApi.PageDef> defs = LedgerApi.pages();
            for (final String must : List.of("today/cover", "realm/cover", "realm/settlements", "diplomacy/cover", "diplomacy/faction", "diplomacy/talks"))
            {
                check(defs.stream().anyMatch(d -> d.key().equals(must)), "page " + must + " is not registered: " + defs.stream().map(LedgerApi.PageDef::key).toList());
            }
            final List<LinkId> links = new ArrayList<>();
            for (final LedgerApi.PageDef d : defs)
            {
                if (d.chapter() == Chapter.DIPLOMACY && !LinkId.COVER.equals(d.page()))
                {
                    for (final Nation n : List.of(met, heard, unknown))
                    {
                        links.add(new LinkId(d.chapter(), d.page(), n.id));
                    }
                }
                else
                {
                    links.add(new LinkId(d.chapter(), d.page(), ""));
                }
            }
            int largest = 0;
            String metText = "";
            int checkedLinks = 0;
            for (final LinkId link : links)
            {
                final PageSnapshot page = page(level, player, link, "");
                largest = Math.max(largest, LedgerPages.bytes(page, level.registryAccess()));
                // 2. Server filtering, after the codec.
                final String w = wire(level, link.toString(), page);
                for (final String secret : secrets)
                {
                    // The link the client asked for comes back in the answer; its own id tells the client nothing new.
                    if (!secret.equals(link.entity()))
                    {
                        check(!w.contains(secret), "page " + link + " carries the unmet faction's '" + secret + "'");
                    }
                }
                if (link.isCover() || "faction".equals(link.page()))
                {
                    // Heard of: the panel shows the approximate capital, never the leader (spec 02 Phase 2).
                    check(!w.contains("Ragnhild"), "page " + link + " carries a heard-of faction's leader");
                }
                if (link.entity().equals(met.id) || link.equals(LinkId.cover(Chapter.DIPLOMACY)))
                {
                    metText += w;
                }
                // 3. Deep links resolve.
                for (final LedgerBlock b : page.blocks())
                {
                    if (b.hasLink())
                    {
                        final LinkId to = LinkId.parse(b.link());
                        check(to != null && (LinkId.CONTENTS.equals(to) || LedgerApi.page(to) != null), "page " + link + " links to " + b.link()
                            + ", which no page serves");
                        check(!secrets.contains(to.entity()), "page " + link + " links to the unmet faction: " + b.link());
                        checkedLinks++;
                    }
                }
            }
            check(metText.contains("Ostfalia"), "the met faction's name never reached the book; the filter check would be empty");
            note(links.size() + " links built, largest page " + largest + " bytes, " + checkedLinks + " deep links resolve, nothing of the unmet faction");

            // Every action the panel knows, sent for the unmet faction, names nothing.
            for (final String action : List.of("overview", "settlements", "statistics", "relations", "diplomacy", "pin", "map:cnledger_s3",
                "audience:greet", "capital:claim"))
            {
                for (final String p : List.of("faction", "talks", "settlements"))
                {
                    final LinkId link = new LinkId(Chapter.DIPLOMACY, p, unknown.id);
                    final String w = wire(level, link.toString(), page(level, player, link, action));
                    for (final String secret : secrets.subList(0, 2))
                    {
                        check(!w.contains(secret), "action " + action + " on " + link + " carries '" + secret + "'");
                    }
                }
            }
            check(!FactionDirectory.pinned(state, uuid, unknown.id), "an unmet faction was pinned through the book");
            note("panel actions for the unmet faction refused without naming it");

            // 4. An action through the book: pin and unpin the met faction.
            final LinkId metPage = new LinkId(Chapter.DIPLOMACY, "faction", met.id);
            final PageSnapshot pinned = page(level, player, metPage, "pin");
            check(FactionDirectory.pinned(state, uuid, met.id), "pin through the book did not stick");
            check(describe(pinned.status()).contains("colonynations.panel.pinned"), "the pin answer is not in the status line: " + describe(pinned.status()));
            page(level, player, metPage, "pin");
            check(!FactionDirectory.pinned(state, uuid, met.id), "unpin through the book did not stick");
            note("pin and unpin through a Diplomacy page");

            // 5. Trimming.
            final List<LedgerBlock> huge = new ArrayList<>();
            for (int i = 0; i < PageSnapshot.MAX_BLOCKS; i++)
            {
                huge.add(LedgerBlock.text(Component.literal("line " + i + " " + "x".repeat(300))));
            }
            final PageSnapshot big = new PageSnapshot(Component.literal("big"), huge);
            check(LedgerPages.bytes(big, level.registryAccess()) > PageSnapshot.MAX_BYTES, "the test page is not over the limit");
            final PageSnapshot fitted = LedgerPages.fit(big, level.registryAccess());
            final int fittedBytes = LedgerPages.bytes(fitted, level.registryAccess());
            final LedgerBlock last = fitted.blocks().get(fitted.blocks().size() - 1);
            check(fittedBytes <= PageSnapshot.MAX_BYTES && fitted.blocks().size() < huge.size(), "trimmed page is " + fittedBytes + " bytes");
            check(describe(last.text()).contains("colonynations.ledger.page.trimmed"), "the trimmed page does not say so: " + describe(last.text()));
            note("a " + huge.size() + "-line page trimmed to " + fitted.blocks().size() + " lines, " + fittedBytes + " bytes");

            // 6. Requests start and stop the page's updates; an unknown page is not watched.
            LedgerPages.onRequest(player, new LedgerPageRequestPayload(metPage.toString(), ""));
            check(LedgerPages.watching(uuid), "the open page is not watched");
            LedgerPages.onRequest(player, new LedgerPageRequestPayload("diplomacy/no_such_page", ""));
            check(!LedgerPages.watching(uuid), "an unknown page is watched");
            LedgerPages.onRequest(player, new LedgerPageRequestPayload(metPage.toString(), ""));
            LedgerPages.onRequest(player, new LedgerPageRequestPayload("", ""));
            check(!LedgerPages.watching(uuid), "the page is still watched after the book showed a page of its own");
            LedgerPages.onRequest(player, new LedgerPageRequestPayload(metPage.toString(), ""));
            LedgerPages.closed(uuid);
            check(!LedgerPages.watching(uuid), "the page is still watched after the book closed");
            final RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
            final LedgerPageRequestPayload req = new LedgerPageRequestPayload(metPage.toString(), "pin");
            LedgerPageRequestPayload.CODEC.encode(buf, req);
            check(LedgerPageRequestPayload.CODEC.decode(buf).equals(req), "the page request packet changed in its codec");
            buf.release();
            note("PASSED");
        }
        finally
        {
            LedgerPages.closed(uuid);
            for (final String id : addedNations)
            {
                state.nations.remove(id);
            }
            for (final String id : addedSettlements)
            {
                state.settlements.remove(id);
            }
            state.factionPins.remove(uuid);
            state.envoys.removeIf(e -> addedNations.contains(e.from) || addedNations.contains(e.to));
            svc.markDirty();
        }
        helper.succeed();
    }
}
