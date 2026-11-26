package github.daniellaur.dmgplus.client.hud;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * The three HUD channels the server's HUD bridge (CustomTablist plugin, HudBridge.java) sends.
 * The byte layout must match HudBridge exactly.
 *
 * <pre>
 * dmghud:state   bool active; if active:
 *                utf game, varint gameNo, varint gameTotal,
 *                bool timerShown, utf timerLabel, utf timerText, int timerSeconds (-1 = no clock),
 *                varint n x (utf label, utf value, int rgb)        - map, round, other sidebar lines
 *                bool tracksAlive, byte viewerTeam (-1 = spectator),
 *                varint n x (byte team, int points, byte place, byte alive, byte total, bool out),
 *                varint n x (utf label, utf value)                 - the viewer's hof stats
 *                bool duel; if duel: byte myTeam, byte oppTeam,
 *                  2 x (varint n x (utf name, bool alive))         - team-vs-team games
 * dmghud:tab     utf title,
 *                varint n x (byte team, byte place, int points, varint m x (utf name, byte state, int points)),
 *                varint n x utf spectator
 * dmghud:points  int amount, utf label
 * </pre>
 */
public final class HudNetwork {

    private static final int MAX_STR = 256;
    private static final int MAX_LIST = 64;

    public static final CustomPacketPayload.Type<StatePayload> STATE_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("dmghud", "state"));
    public static final CustomPacketPayload.Type<TabPayload> TAB_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("dmghud", "tab"));
    public static final CustomPacketPayload.Type<PointsPayload> POINTS_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("dmghud", "points"));

    public record Info(String label, String value, int rgb) {}

    public record Stat(String label, String value) {}

    public record TeamRow(int team, int points, int place, int alive, int total, boolean out) {}

    public record DuelPlayer(String name, boolean alive) {}

    /** Team-vs-team games (Cow Strike, Gold Rush): your team and the team you face. */
    public record Duel(int myTeam, int oppTeam, List<DuelPlayer> mine, List<DuelPlayer> theirs) {}

    /** {@code active == false}: the server has no sidebar for this player, show vanilla. */
    public record StatePayload(boolean active, String game, int gameNo, int gameTotal,
                               boolean timerShown, String timerLabel, String timerText, int timerSeconds,
                               List<Info> info, boolean tracksAlive, int viewerTeam,
                               List<TeamRow> teams, List<Stat> stats, Duel duel) implements CustomPacketPayload {
        static StatePayload inactive() {
            return new StatePayload(false, "", 0, 0, false, "", "", -1, List.of(), false, -1, List.of(), List.of(), null);
        }

        @Override
        public Type<StatePayload> type() {
            return STATE_ID;
        }
    }

    /** {@code state}: 0 = alive, 1 = spectating / out, 2 = offline. {@code points}: this game's, or the event total in the lobby. */
    public record TabPlayer(String name, int state, int points) {}

    public record TabTeam(int team, int place, int points, List<TabPlayer> players) {}

    public record TabPayload(String title, List<TabTeam> teams,
                             List<String> spectators) implements CustomPacketPayload {
        @Override
        public Type<TabPayload> type() {
            return TAB_ID;
        }
    }

    public record PointsPayload(int amount, String label) implements CustomPacketPayload {
        @Override
        public Type<PointsPayload> type() {
            return POINTS_ID;
        }
    }

    // ---- codecs (server -> client only; encode is there for completeness) ----

    private static final StreamCodec<FriendlyByteBuf, StatePayload> STATE_CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeBoolean(p.active());
                if (!p.active()) return;
                buf.writeUtf(p.game(), MAX_STR);
                buf.writeVarInt(p.gameNo());
                buf.writeVarInt(p.gameTotal());
                buf.writeBoolean(p.timerShown());
                buf.writeUtf(p.timerLabel(), MAX_STR);
                buf.writeUtf(p.timerText(), MAX_STR);
                buf.writeInt(p.timerSeconds());
                buf.writeVarInt(p.info().size());
                for (Info i : p.info()) {
                    buf.writeUtf(i.label(), MAX_STR);
                    buf.writeUtf(i.value(), MAX_STR);
                    buf.writeInt(i.rgb());
                }
                buf.writeBoolean(p.tracksAlive());
                buf.writeByte(p.viewerTeam());
                buf.writeVarInt(p.teams().size());
                for (TeamRow t : p.teams()) {
                    buf.writeByte(t.team());
                    buf.writeInt(t.points());
                    buf.writeByte(t.place());
                    buf.writeByte(t.alive());
                    buf.writeByte(t.total());
                    buf.writeBoolean(t.out());
                }
                writeStats(buf, p.stats());
                buf.writeBoolean(p.duel() != null);
                if (p.duel() != null) {
                    buf.writeByte(p.duel().myTeam());
                    buf.writeByte(p.duel().oppTeam());
                    for (List<DuelPlayer> side : List.of(p.duel().mine(), p.duel().theirs())) {
                        buf.writeVarInt(side.size());
                        for (DuelPlayer d : side) {
                            buf.writeUtf(d.name(), MAX_STR);
                            buf.writeBoolean(d.alive());
                        }
                    }
                }
            },
            buf -> {
                if (!buf.readBoolean()) return StatePayload.inactive();
                String game = buf.readUtf(MAX_STR);
                int gameNo = buf.readVarInt();
                int gameTotal = buf.readVarInt();
                boolean timerShown = buf.readBoolean();
                String timerLabel = buf.readUtf(MAX_STR);
                String timerText = buf.readUtf(MAX_STR);
                int timerSeconds = buf.readInt();
                int n = count(buf);
                List<Info> info = new ArrayList<>(n);
                for (int i = 0; i < n; i++) info.add(new Info(buf.readUtf(MAX_STR), buf.readUtf(MAX_STR), buf.readInt()));
                boolean tracksAlive = buf.readBoolean();
                int viewerTeam = buf.readByte();
                n = count(buf);
                List<TeamRow> teams = new ArrayList<>(n);
                for (int i = 0; i < n; i++) {
                    int team = buf.readByte();
                    int points = buf.readInt();
                    int place = buf.readByte();
                    int alive = buf.readByte();
                    int total = buf.readByte();
                    boolean out = buf.readBoolean();
                    if (team >= 0 && team < 8) teams.add(new TeamRow(team, points, place, alive, total, out));
                }
                List<Stat> stats = readStats(buf);
                Duel duel = null;
                if (buf.readBoolean()) {
                    int myTeam = buf.readByte(), oppTeam = buf.readByte();
                    List<DuelPlayer> mine = readDuelSide(buf), theirs = readDuelSide(buf);
                    // oppTeam -1: the opponent isn't known yet (only your team is shown)
                    if (myTeam >= 0 && myTeam < 8 && oppTeam >= -1 && oppTeam < 8) {
                        duel = new Duel(myTeam, oppTeam, mine, oppTeam < 0 ? List.of() : theirs);
                    }
                }
                return new StatePayload(true, game, gameNo, gameTotal, timerShown, timerLabel, timerText, timerSeconds,
                        info, tracksAlive, viewerTeam >= 0 && viewerTeam < 8 ? viewerTeam : -1, teams, stats, duel);
            });

    private static final StreamCodec<FriendlyByteBuf, TabPayload> TAB_CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeUtf(p.title(), MAX_STR);
                buf.writeVarInt(p.teams().size());
                for (TabTeam t : p.teams()) {
                    buf.writeByte(t.team());
                    buf.writeByte(t.place());
                    buf.writeInt(t.points());
                    buf.writeVarInt(t.players().size());
                    for (TabPlayer pl : t.players()) {
                        buf.writeUtf(pl.name(), MAX_STR);
                        buf.writeByte(pl.state());
                        buf.writeInt(pl.points());
                    }
                }
                buf.writeVarInt(p.spectators().size());
                for (String s : p.spectators()) buf.writeUtf(s, MAX_STR);
            },
            buf -> {
                String title = buf.readUtf(MAX_STR);
                int n = count(buf);
                List<TabTeam> teams = new ArrayList<>(n);
                for (int i = 0; i < n; i++) {
                    int team = buf.readByte();
                    int place = buf.readByte();
                    int points = buf.readInt();
                    int m = count(buf);
                    List<TabPlayer> players = new ArrayList<>(m);
                    for (int j = 0; j < m; j++) {
                        players.add(new TabPlayer(buf.readUtf(MAX_STR), buf.readByte(), buf.readInt()));
                    }
                    if (team >= 0 && team < 8) teams.add(new TabTeam(team, place, points, players));
                }
                n = count(buf);
                List<String> spectators = new ArrayList<>(n);
                for (int i = 0; i < n; i++) spectators.add(buf.readUtf(MAX_STR));
                return new TabPayload(title, teams, spectators);
            });

    private static final StreamCodec<FriendlyByteBuf, PointsPayload> POINTS_CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeInt(p.amount());
                buf.writeUtf(p.label(), MAX_STR);
            },
            buf -> new PointsPayload(buf.readInt(), buf.readUtf(MAX_STR)));

    private static void writeStats(FriendlyByteBuf buf, List<Stat> stats) {
        buf.writeVarInt(stats.size());
        for (Stat s : stats) {
            buf.writeUtf(s.label(), MAX_STR);
            buf.writeUtf(s.value(), MAX_STR);
        }
    }

    private static List<Stat> readStats(FriendlyByteBuf buf) {
        int n = count(buf);
        List<Stat> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(new Stat(buf.readUtf(MAX_STR), buf.readUtf(MAX_STR)));
        return out;
    }

    private static List<DuelPlayer> readDuelSide(FriendlyByteBuf buf) {
        int n = count(buf);
        List<DuelPlayer> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(new DuelPlayer(buf.readUtf(MAX_STR), buf.readBoolean()));
        return out;
    }

    private static int count(FriendlyByteBuf buf) {
        int n = buf.readVarInt();
        if (n < 0 || n > MAX_LIST) throw new IllegalArgumentException("HUD list too long: " + n);
        return n;
    }

    private HudNetwork() {
    }

    /** Called once from the client entrypoint. */
    public static void register() {
        PayloadTypeRegistry.clientboundPlay().register(STATE_ID, STATE_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(TAB_ID, TAB_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(POINTS_ID, POINTS_CODEC);
        ClientPlayNetworking.registerGlobalReceiver(STATE_ID, (p, ctx) -> HudState.onState(p));
        ClientPlayNetworking.registerGlobalReceiver(TAB_ID, (p, ctx) -> HudState.onTab(p));
        ClientPlayNetworking.registerGlobalReceiver(POINTS_ID, (p, ctx) -> HudPills.add(p.amount(), p.label()));
    }
}
