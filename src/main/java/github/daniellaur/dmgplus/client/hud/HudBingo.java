package github.daniellaur.dmgplus.client.hud;

import github.daniellaur.dmgplus.client.ShapeMesh;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

import static github.daniellaur.dmgplus.client.hud.HudStyle.*;

/**
 * The bingo card, drawn like the sidebar: the same see-through panel with outline and gold rod,
 * gold title, rule lines and fonts. The BingoCard plugin sends the card's contents on
 * "bingocard:card" (list number + the 6 items); without that data the old map card is shown.
 *
 * Rows: [item icon] name ..... place. Done items get a soft green highlight and a check; the
 * place is the one your team got (done) or the one still up for grabs (open), in the sidebar's
 * place colours (gold / silver / bronze / lavender).
 */
public final class HudBingo {

    public static final CustomPacketPayload.Type<CardPayload> CARD_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("bingocard", "card"));

    /** One row; id/name are empty when the item isn't revealed yet. */
    public record Entry(boolean known, String id, String name, boolean done, int place) {}

    public record CardPayload(int list, boolean spectator, List<Entry> items) implements CustomPacketPayload {
        @Override
        public CustomPacketPayload.Type<CardPayload> type() {
            return CARD_ID;
        }
    }

    private static final int MAX_STR = 256;

    private static final StreamCodec<FriendlyByteBuf, CardPayload> CARD_CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeByte(p.list());
                buf.writeBoolean(p.spectator());
                buf.writeByte(p.items().size());
                for (Entry e : p.items()) {
                    buf.writeBoolean(e.known());
                    if (!e.known()) continue;
                    buf.writeUtf(e.id(), MAX_STR);
                    buf.writeUtf(e.name(), MAX_STR);
                    buf.writeBoolean(e.done());
                    buf.writeByte(e.place());
                }
            },
            buf -> {
                int list = buf.readByte();
                boolean spectator = buf.readBoolean();
                int n = Math.min(buf.readByte(), 12);
                List<Entry> items = new ArrayList<>(n);
                for (int i = 0; i < n; i++) {
                    if (!buf.readBoolean()) {
                        items.add(new Entry(false, "", "", false, 0));
                        continue;
                    }
                    items.add(new Entry(true, buf.readUtf(MAX_STR), buf.readUtf(MAX_STR), buf.readBoolean(), buf.readByte()));
                }
                return new CardPayload(list, spectator, items);
            });

    private static volatile CardPayload card;

    private static final int MARGIN = 4;
    private static final int ROW_H = 18;          // a full 16 px item icon per row
    private static final int LINE_H = 6;
    private static final int RULE_H = 7;
    private static final int MIN_CONTENT = 110;
    private static final int DONE = 0x2E7FD02A;   // soft green row highlight (like the sidebar's gold one)
    private static final String CHECK = ""; // the pack's check icon

    private HudBingo() {
    }

    public static void register() {
        PayloadTypeRegistry.clientboundPlay().register(CARD_ID, CARD_CODEC);
        ClientPlayNetworking.registerGlobalReceiver(CARD_ID, (p, ctx) -> card = p);
    }

    /** True once the plugin sent the card's contents (newer BingoCard): draw it natively. */
    public static boolean hasCard() {
        return card != null;
    }

    public static void clear() {
        card = null;
    }

    public static void render(GuiGraphicsExtractor g) {
        CardPayload c = card;
        if (c == null) return;
        String title = c.list() >= 1 ? "List " + c.list() : "Bingo";
        int done = 0;
        for (Entry e : c.items()) if (e.known() && e.done()) done++;

        // measure: icon + name ... check + place
        int content = Math.max(MIN_CONTENT, width(title));
        for (Entry e : c.items()) {
            String name = e.known() ? e.name() : "???";
            content = Math.max(content, 16 + 4 + width(name) + 8 + width(CHECK) + 2 + width("4TH"));
        }
        int rows = c.items().size();
        int bodyH = LINE_H + RULE_H + rows * ROW_H;
        int w = content + 8 + 2;
        int h = 17 + bodyH + 3 + 1;
        int x = MARGIN, y = MARGIN;

        ShapeMesh mesh = new ShapeMesh(g.guiWidth(), g.guiHeight());
        List<Runnable> items = new ArrayList<>();
        List<Runnable> texts = new ArrayList<>();
        panel(mesh, x, y, w, h, PANEL);
        int tx = x + (w - width(title)) / 2;
        texts.add(() -> text(g, title, tx, y + 7, GOLD));

        int cx = x + 1 + 4, cy = y + 17;
        // progress: 6 segments, gold for each item your team has
        int segs = Math.max(1, rows), gap = 2;
        float segW = (content - gap * (segs - 1)) / (float) segs;
        for (int i = 0; i < segs; i++) {
            float sx = cx + i * (segW + gap);
            boolean on = !c.spectator() && i < done;
            mesh.rect(sx, cy + 1, sx + segW, cy + 3, on ? GOLD : LINE_TRACK);
            if (on) mesh.rect(sx, cy + 3, sx + segW, cy + 4, LINE_SHADOW);
        }
        cy += LINE_H;
        mesh.rect(cx, cy + 3, cx + content, cy + 4, RULE);
        cy += RULE_H;

        for (Entry e : c.items()) {
            final int ry = cy;
            boolean isDone = e.known() && e.done() && !c.spectator();
            if (isDone) mesh.roundRect(cx - 2, ry, cx + content + 2, ry + ROW_H - 1, 2f, DONE);
            if (e.known()) {
                ItemStack stack = stackOf(e.id());
                if (!stack.isEmpty()) {
                    items.add(() -> g.fakeItem(stack, cx, ry));
                } else {
                    texts.add(() -> text(g, "?", cx + 6, ry + 5, MUTED));
                }
                texts.add(() -> text(g, e.name(), cx + 20, ry + 5, WHITE));
                String place = ordinal(e.place());
                int px = cx + content - width(place);
                texts.add(() -> text(g, place, px, ry + 5, rankColor(e.place())));
                if (isDone) {
                    int chx = px - 2 - width(CHECK);
                    texts.add(() -> text(g, CHECK, chx, ry + 5, WHITE));
                }
            } else {
                mesh.roundRect(cx + 1, ry + 1, cx + 15, ry + 15, 2f, LINE_TRACK);
                texts.add(() -> text(g, "?", cx + 6, ry + 5, MUTED));
                texts.add(() -> text(g, "???", cx + 20, ry + 5, GREYED));
                int px = cx + content - width("-");
                texts.add(() -> text(g, "-", px, ry + 5, GREYED));
            }
            cy += ROW_H;
        }

        g.nextStratum();
        g.guiRenderState.addGuiElement(mesh);
        items.forEach(Runnable::run);
        texts.forEach(Runnable::run);
    }

    private static ItemStack stackOf(String id) {
        Identifier key = id == null || id.isEmpty() ? null : Identifier.tryParse(id);
        if (key == null) return ItemStack.EMPTY;
        Item item = BuiltInRegistries.ITEM.getValue(key);
        return item == null || item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
    }

    private static String ordinal(int n) {
        return switch (n) {
            case 1 -> "1ST";
            case 2 -> "2ND";
            case 3 -> "3RD";
            default -> n + "TH";
        };
    }
}
