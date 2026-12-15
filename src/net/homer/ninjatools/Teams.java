package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.List;

/**
 * Teams (NinjaToolsClient's TeamsScreen, from the Ninja Tools menu), for anyone, no op needed: create a team (the next
 * free COLOR, "Red Team"), join any team, leave yours. They're plain scoreboard teams, so ShinobiCraft's Team Scroll
 * teams show up and work too, and everything that checks isAlliedTo (lock-on, area hits, team Ultimates) knows them.
 * Teams made here: no friendly fire, invisible teammates seen, names in the team colour; emptied, they're removed.
 * With friendly fire off, a teammate's jutsu or hit on you is cancelled here too (onAttacked), whatever it is.
 * Logged as "[ninjatools/teams]".
 *
 * SRG names: m_6188_ getScoreboard, m_83491_ getPlayerTeams, m_83489_ getPlayerTeam, m_83492_ addPlayerTeam,
 * m_6546_ addPlayerToTeam, m_83495_ removePlayerFromTeam, m_83475_ removePlayerTeam, m_83500_ getPlayersTeam,
 * m_5758_ getName, m_83364_ getDisplayName, m_83353_ setDisplayName, m_6809_ getPlayers, m_83355_ setAllowFriendlyFire,
 * m_83362_ setSeeFriendlyInvisibles, m_83351_ setColor, m_7414_ getColor, m_126665_ ChatFormatting.getColor,
 * m_6260_ isAllowFriendlyFire, m_5446_ getScoreboardName, m_240416_ broadcastSystemMessage.
 */
final class Teams {
    static final byte LIST = 0;
    static final byte CREATE = 1;
    static final byte JOIN = 2;
    static final byte LEAVE = 3;
    private static final String PREFIX = "nt_";
    private static final ChatFormatting[] COLORS = {ChatFormatting.RED, ChatFormatting.BLUE, ChatFormatting.GREEN,
            ChatFormatting.YELLOW, ChatFormatting.LIGHT_PURPLE, ChatFormatting.AQUA, ChatFormatting.GOLD,
            ChatFormatting.DARK_GREEN, ChatFormatting.DARK_PURPLE, ChatFormatting.WHITE};
    private static final Logger LOG = LogManager.getLogger("ninjatools/teams");

    /** One team as the menu shows it. */
    record Entry(String name, String display, int color, List<String> members) {
    }

    private Teams() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGH, false, LivingAttackEvent.class, Teams::onAttacked);
    }

    /** No friendly fire: a teammate's hit or jutsu does nothing. */
    private static void onAttacked(LivingAttackEvent event) {
        if (event.getEntity() instanceof Player victim && event.getSource().m_7639_() instanceof Player by && by != victim
                && victim.m_5647_() instanceof PlayerTeam team && team == by.m_5647_() && !team.m_6260_()) {
            event.setCanceled(true);
        }
    }

    private static String nameOf(ServerPlayer p) {
        return p.m_6302_();
    }

    /** From the menu. */
    static void action(ServerPlayer p, byte op, String team) {
        Scoreboard board = p.m_9236_().m_6188_();
        String me = nameOf(p);
        if (op == CREATE) {
            leave(p, board, false);
            PlayerTeam made = create(board);
            if (made == null) {
                p.m_5661_(Component.m_237113_("No free team colour left").m_130940_(ChatFormatting.GRAY), true);
            } else {
                board.m_6546_(me, made);
                announce(p, made, " made ");
                LOG.info("Teams: {} made {}", me, made.m_5758_());
            }
        } else if (op == JOIN) {
            PlayerTeam t = board.m_83489_(team);
            if (t != null && board.m_83500_(me) != t) {
                PlayerTeam old = board.m_83500_(me);
                board.m_6546_(me, t);
                removeIfEmpty(board, old);
                announce(p, t, " joined ");
                LOG.info("Teams: {} joined {}", me, t.m_5758_());
            }
        } else if (op == LEAVE) {
            leave(p, board, true);
        }
        NinjaNet.teams(p, list(board), board.m_83500_(me) == null ? "" : board.m_83500_(me).m_5758_());
    }

    private static void leave(ServerPlayer p, Scoreboard board, boolean tell) {
        PlayerTeam old = board.m_83500_(nameOf(p));
        if (old == null) {
            return;
        }
        board.m_83495_(nameOf(p));
        if (tell) {
            announce(p, old, " left ");
        }
        removeIfEmpty(board, old);
        LOG.info("Teams: {} left {}", nameOf(p), old.m_5758_());
    }

    /** Our own teams go once nobody's in them. */
    private static void removeIfEmpty(Scoreboard board, PlayerTeam t) {
        if (t != null && t.m_5758_().startsWith(PREFIX) && t.m_6809_().isEmpty()) {
            board.m_83475_(t);
        }
    }

    /**
     * Edo Tensei: puts `p` on the caster's team (making one for the caster if they have none) and returns the name of
     * the team `p` was on ("" for none), for restoreTeam.
     */
    static String joinTeamOf(ServerPlayer caster, ServerPlayer p) {
        Scoreboard board = caster.m_9236_().m_6188_();
        PlayerTeam team = board.m_83500_(nameOf(caster));
        if (team == null) {
            team = create(board);
            if (team == null) {
                return "";
            }
            board.m_6546_(nameOf(caster), team);
        }
        PlayerTeam old = board.m_83500_(nameOf(p));
        board.m_6546_(nameOf(p), team);
        return old == null || old == team ? "" : old.m_5758_();
    }

    /** Back on their old team (if it's still there), or none. */
    static void restoreTeam(ServerPlayer p, String old) {
        Scoreboard board = p.m_9236_().m_6188_();
        PlayerTeam now = board.m_83500_(nameOf(p));
        if (now != null) {
            board.m_83495_(nameOf(p));
            removeIfEmpty(board, now);
        }
        PlayerTeam back = old == null || old.isEmpty() ? null : board.m_83489_(old);
        if (back != null) {
            board.m_6546_(nameOf(p), back);
        }
    }

    /** A new team in the first colour nobody's using. */
    private static PlayerTeam create(Scoreboard board) {
        for (ChatFormatting c : COLORS) {
            String name = PREFIX + c.m_126666_();
            if (board.m_83489_(name) != null) {
                continue;
            }
            PlayerTeam t = board.m_83492_(name);
            String pretty = c.m_126666_().replace('_', ' ');
            pretty = Character.toUpperCase(pretty.charAt(0)) + pretty.substring(1) + " Team";
            t.m_83353_(Component.m_237113_(pretty));
            t.m_83351_(c);
            t.m_83355_(false);
            t.m_83362_(true);
            return t;
        }
        return null;
    }

    private static void announce(ServerPlayer p, PlayerTeam t, String verb) {
        Component msg = Component.m_237113_(p.m_7755_().getString() + verb).m_7220_(t.m_83364_().m_6881_().m_130940_(t.m_7414_()));
        p.m_9236_().m_7654_().m_6846_().m_240416_(msg, false);
    }

    static List<Entry> list(Scoreboard board) {
        List<Entry> out = new ArrayList<>();
        for (PlayerTeam t : board.m_83491_()) {
            Integer rgb = t.m_7414_().m_126665_();
            out.add(new Entry(t.m_5758_(), t.m_83364_().getString(), rgb == null ? 0xFFFFFF : rgb, new ArrayList<>(t.m_6809_())));
        }
        return out;
    }
}
