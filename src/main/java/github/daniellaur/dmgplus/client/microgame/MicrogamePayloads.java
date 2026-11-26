package github.daniellaur.dmgplus.client.microgame;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * Super Steve packets added after the first version, kept here so the shared DmgplusClient /
 * Dmgplus classes only need one line each. Registered from {@code Dmgplus.onInitialize}
 * ({@link #registerTypes()}) and {@code DmgplusClient.onInitializeClient} ({@link #registerReceivers()}).
 *
 * microgame:page (server -> client): a menu page (rules, countdown, results). Wire format:
 * VarInt kind, int number, utf title, VarInt line count, then per line: utf prefix, int prefix
 * color, utf text, int text color, boolean bold, utf right, int right color.
 */
public final class MicrogamePayloads {

    public static final CustomPacketPayload.Type<PagePayload> PAGE_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("microgame", "page"));

    private static final int MAX_TEXT = 256;
    private static final int MAX_LINES = 24;

    public record PagePayload(MenuPage page) implements CustomPacketPayload {
        @Override public CustomPacketPayload.Type<PagePayload> type() { return PAGE_ID; }
    }

    private static final StreamCodec<FriendlyByteBuf, PagePayload> PAGE_CODEC = StreamCodec.ofMember(
            (payload, buf) -> {
                MenuPage page = payload.page();
                buf.writeVarInt(page.kind().ordinal());
                buf.writeInt(page.number());
                buf.writeUtf(page.title(), MAX_TEXT);
                buf.writeVarInt(page.lines().size());
                for (MenuPage.Line line : page.lines()) {
                    buf.writeUtf(line.prefix(), MAX_TEXT);
                    buf.writeInt(line.prefixColor());
                    buf.writeUtf(line.text(), MAX_TEXT);
                    buf.writeInt(line.textColor());
                    buf.writeBoolean(line.bold());
                    buf.writeUtf(line.right(), MAX_TEXT);
                    buf.writeInt(line.rightColor());
                }
            },
            buf -> {
                MenuPage.Kind kind = MenuPage.Kind.of(buf.readVarInt());
                int number = buf.readInt();
                String title = buf.readUtf(MAX_TEXT);
                int count = buf.readVarInt();
                if (count < 0 || count > MAX_LINES) {
                    throw new IllegalArgumentException("Too many menu page lines: " + count);
                }
                List<MenuPage.Line> lines = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    String prefix = buf.readUtf(MAX_TEXT);
                    int prefixColor = buf.readInt();
                    String text = buf.readUtf(MAX_TEXT);
                    int textColor = buf.readInt();
                    boolean bold = buf.readBoolean();
                    String right = buf.readUtf(MAX_TEXT);
                    int rightColor = buf.readInt();
                    lines.add(new MenuPage.Line(prefix, prefixColor, text, textColor, bold, right, rightColor));
                }
                return new PagePayload(new MenuPage(kind, number, title, List.copyOf(lines)));
            });

    private MicrogamePayloads() {
    }

    /** Both sides: payload types and codecs. */
    public static void registerTypes() {
        PayloadTypeRegistry.clientboundPlay().register(PAGE_ID, PAGE_CODEC);
    }

    /** Client only: what to do when a page arrives. */
    public static void registerReceivers() {
        ClientPlayNetworking.registerGlobalReceiver(PAGE_ID, (payload, context) -> MicrogameClient.page(payload.page()));
    }
}
