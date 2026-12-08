package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.faction.FactionRank;
import com.aexm.colonynations.ledger.LedgerService;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.ledger.data.LedgerMemory;
import com.aexm.colonynations.ledger.data.LedgerSavedData;
import com.aexm.colonynations.ledger.item.LedgerItems;
import com.aexm.colonynations.ledger.net.LedgerOpenPayload;
import com.aexm.colonynations.ledger.net.LedgerSavePayload;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * Realm Ledger (spec 09) Phase 1 on the real server (docs/ledger/roadmap.md, Phase 1 tests). The CI server has no
 * client, so the book window itself cannot open here; this checks everything the server does for it:
 * <ol>
 *   <li>The book is given once, the first time the player belongs to a faction (D-L7), and not again.</li>
 *   <li>The place the client sends when the book closes is kept; bad links from the client fall back to the contents.</li>
 *   <li>The world save keeps the place and the "given" mark across a save and load of {@code colonynations_ledger}.</li>
 *   <li>The open and save packets survive their stream codecs.</li>
 * </ol>
 * The test faction lives in its own {@link WorldState}, so the world's factions are untouched; the player's Ledger memory
 * is removed again. Lines starting with {@code [colonynations-test] ledger} in the log tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LedgerGameTests
{
    private LedgerGameTests()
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
        ColonyNations.LOGGER.info("[colonynations-test] ledger: {}", line);
    }

    private static int books(final ServerPlayer player)
    {
        int n = 0;
        for (final ItemStack s : player.getInventory().items)
        {
            if (s.is(LedgerItems.REALM_LEDGER.get()))
            {
                n += s.getCount();
            }
        }
        return n;
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "colonynations_ledger")
    public static void theLedgerIsGivenOnceAndKeepsItsPlace(final GameTestHelper helper)
    {
        final MinecraftServer server = helper.getLevel().getServer();
        final ServerPlayer player = QuietPlayer.create(helper.getLevel(), "CNLedger");
        final String uuid = player.getStringUUID();
        final LedgerSavedData data = LedgerSavedData.get(server);
        data.forget(uuid);
        try
        {
            // 1. No faction yet: no book.
            final WorldState state = new WorldState();
            check(!LedgerService.giveIfDue(server, state, player), "a book was given to a player without a faction");
            check(books(player) == 0, "the player holds a book before having a faction");

            // A player faction with the player as Sovereign.
            final Nation n = new Nation();
            n.id = "cnl_test";
            n.kind = NationKind.PLAYER;
            n.name = "Ledger Test";
            n.ownerUuid = uuid;
            n.members.put(uuid, FactionRank.SOVEREIGN);
            state.nations.put(n.id, n);
            check(LedgerService.giveIfDue(server, state, player), "no book was given on joining a faction");
            check(books(player) == 1, "the player holds " + books(player) + " books, expected 1");
            check(!LedgerService.giveIfDue(server, state, player), "a second book was given");
            check(books(player) == 1, "the player holds " + books(player) + " books after the second check");
            note("book given once");

            // 2. The place sent when the book closes.
            LedgerService.onSave(player, new LedgerSavePayload("war/cover", List.of("war/cover|12", "realm/cover|0")));
            final LedgerMemory m = data.of(uuid);
            check(m.last().equals(LinkId.cover(Chapter.WAR)), "last page is " + m.last());
            check(m.places().get(Chapter.WAR) != null && m.places().get(Chapter.WAR).scroll() == 12, "War's place was not kept: " + m.places());
            check(m.places().containsKey(Chapter.REALM), "Realm's place was not kept: " + m.places());
            LedgerService.onSave(player, new LedgerSavePayload("../../etc", List.of("x|y", "war/cover|-5")));
            check(m.last().equals(LinkId.CONTENTS), "a bad link was kept as the last page: " + m.last());
            check(m.places().size() == 1 && m.places().get(Chapter.WAR).scroll() == 0, "bad places were not dropped or clamped: " + m.places());
            LedgerService.onSave(player, new LedgerSavePayload("diplomacy/cover", List.of("diplomacy/cover|40")));
            note("place kept, bad input refused");

            // 3. Save and load.
            final CompoundTag tag = data.save(new CompoundTag(), server.registryAccess());
            final LedgerMemory loaded = LedgerSavedData.load(tag, server.registryAccess()).of(uuid);
            check(loaded.bookGiven(), "the 'given' mark was lost in the save");
            check(loaded.last().equals(LinkId.cover(Chapter.DIPLOMACY)), "last page after load is " + loaded.last());
            check(loaded.places().get(Chapter.DIPLOMACY) != null && loaded.places().get(Chapter.DIPLOMACY).scroll() == 40,
                "Diplomacy's place after load: " + loaded.places());
            note("save round trip ok");

            // 4. Packets through their codecs.
            final RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), server.registryAccess());
            final LedgerOpenPayload open = new LedgerOpenPayload(true, true, m.last().toString(), m.encodedPlaces());
            LedgerOpenPayload.CODEC.encode(buf, open);
            check(LedgerOpenPayload.CODEC.decode(buf).equals(open), "the open packet changed in its codec");
            final LedgerSavePayload save = new LedgerSavePayload("today/contents", List.of("war/cover|3"));
            LedgerSavePayload.CODEC.encode(buf, save);
            check(LedgerSavePayload.CODEC.decode(buf).equals(save), "the save packet changed in its codec");
            buf.release();
            note("packets ok");
            helper.succeed();
        }
        finally
        {
            data.forget(uuid);
        }
    }
}
