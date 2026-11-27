package github.daniellaur.dmgplus.client.screen;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * Packets of the full-screen event intro / outro (sent by the Intro plugin), and the
 * {@link EventPage} wire format, which Super Steve's microgame:page uses too.
 *
 * dmgplus:screen_page (server -> client): show a page. EventPage (below), then VarInt transition
 * (0 none, 1 the banners drop in, 2 the loading screen plays over it first).
 *
 * dmgplus:screen_close (server -> client): boolean lift; true lifts the screen away like the
 * loading screen's banners, false removes it at once.
 *
 * EventPage: VarInt kind, utf game, utf tag, utf title, int number, VarInt step, VarInt steps,
 * utf timer label, VarInt seconds, VarInt line count, then per line: VarInt style, VarInt rank,
 * int team (-1 none), utf text, int colour (0xRRGGBB), boolean bold, utf value, boolean highlight,
 * VarInt previous rank (0 = none), int previous value (both only used by the standings page).
 * Strings are VarInt-length UTF-8.
 */
public final class EventScreenNetwork {

    public static final CustomPacketPayload.Type<PagePayload> PAGE_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("dmgplus", "screen_page"));
    public static final CustomPacketPayload.Type<ClosePayload> CLOSE_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("dmgplus", "screen_close"));

    private static final int MAX_TEXT = 256;
    private static final int MAX_LINES = 24;

    public record PagePayload(EventPage page, int transition) implements CustomPacketPayload {
        @Override public CustomPacketPayload.Type<PagePayload> type() { return PAGE_ID; }
    }

    public record ClosePayload(boolean lift) implements CustomPacketPayload {
        @Override public CustomPacketPayload.Type<ClosePayload> type() { return CLOSE_ID; }
    }

    private static final StreamCodec<FriendlyByteBuf, PagePayload> PAGE_CODEC = StreamCodec.ofMember(
            (payload, buf) -> {
                writePage(buf, payload.page());
                buf.writeVarInt(payload.transition());
            },
            buf -> new PagePayload(readPage(buf), buf.readVarInt()));

    private static final StreamCodec<FriendlyByteBuf, ClosePayload> CLOSE_CODEC = StreamCodec.ofMember(
            (payload, buf) -> buf.writeBoolean(payload.lift()),
            buf -> new ClosePayload(buf.readBoolean()));

    private EventScreenNetwork() {
    }

    public static void writePage(FriendlyByteBuf buf, EventPage page) {
        buf.writeVarInt(page.kind().ordinal());
        buf.writeUtf(page.game(), MAX_TEXT);
        buf.writeUtf(page.tag(), MAX_TEXT);
        buf.writeUtf(page.title(), MAX_TEXT);
        buf.writeInt(page.number());
        buf.writeVarInt(page.step());
        buf.writeVarInt(page.steps());
        buf.writeUtf(page.timerLabel(), MAX_TEXT);
        buf.writeVarInt(page.seconds());
        buf.writeVarInt(page.lines().size());
        for (EventPage.Line line : page.lines()) {
            buf.writeVarInt(line.style().ordinal());
            buf.writeVarInt(line.rank());
            buf.writeInt(line.team());
            buf.writeUtf(line.text(), MAX_TEXT);
            buf.writeInt(line.color());
            buf.writeBoolean(line.bold());
            buf.writeUtf(line.value(), MAX_TEXT);
            buf.writeBoolean(line.highlight());
            buf.writeVarInt(Math.max(0, line.prevRank()));
            buf.writeInt(line.prevValue());
        }
    }

    public static EventPage readPage(FriendlyByteBuf buf) {
        EventPage.Kind kind = EventPage.Kind.of(buf.readVarInt());
        String game = buf.readUtf(MAX_TEXT);
        String tag = buf.readUtf(MAX_TEXT);
        String title = buf.readUtf(MAX_TEXT);
        int number = buf.readInt();
        int step = buf.readVarInt();
        int steps = buf.readVarInt();
        String timerLabel = buf.readUtf(MAX_TEXT);
        int seconds = buf.readVarInt();
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_LINES) {
            throw new IllegalArgumentException("Too many screen page lines: " + count);
        }
        List<EventPage.Line> lines = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            EventPage.Style style = EventPage.Style.of(buf.readVarInt());
            int rank = buf.readVarInt();
            int team = buf.readInt();
            String text = buf.readUtf(MAX_TEXT);
            int color = buf.readInt();
            boolean bold = buf.readBoolean();
            String value = buf.readUtf(MAX_TEXT);
            boolean highlight = buf.readBoolean();
            int prevRank = buf.readVarInt();
            int prevValue = buf.readInt();
            lines.add(new EventPage.Line(style, rank, team, text, color, bold, value, highlight, prevRank, prevValue));
        }
        return new EventPage(kind, game, tag, title, number, step, steps, timerLabel, seconds, List.copyOf(lines));
    }

    /** Client init: packet types, receivers and the overlay's HUD layer (after the loading screen's). */
    public static void register() {
        PayloadTypeRegistry.clientboundPlay().register(PAGE_ID, PAGE_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(CLOSE_ID, CLOSE_CODEC);
        ClientPlayNetworking.registerGlobalReceiver(PAGE_ID,
                (payload, context) -> EventScreenOverlay.show(payload.page(), payload.transition()));
        ClientPlayNetworking.registerGlobalReceiver(CLOSE_ID,
                (payload, context) -> EventScreenOverlay.close(payload.lift()));
        EventScreenOverlay.register();
    }
}
