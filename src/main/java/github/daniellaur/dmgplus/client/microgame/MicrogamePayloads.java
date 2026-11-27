package github.daniellaur.dmgplus.client.microgame;

import github.daniellaur.dmgplus.client.screen.EventPage;
import github.daniellaur.dmgplus.client.screen.EventScreenNetwork;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;


/**
 * Super Steve packets added after the first version, kept here so the shared DmgplusClient /
 * Dmgplus classes only need one line each. Registered from {@code Dmgplus.onInitialize}
 * ({@link #registerTypes()}) and {@code DmgplusClient.onInitializeClient} ({@link #registerReceivers()}).
 *
 * microgame:page (server -> client): a menu page (intro, countdown, results), in the
 * {@link EventPage} wire format of {@link EventScreenNetwork}, drawn by the Super Steve screen.
 */
public final class MicrogamePayloads {

    public static final CustomPacketPayload.Type<PagePayload> PAGE_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("microgame", "page"));

    public record PagePayload(EventPage page) implements CustomPacketPayload {
        @Override public CustomPacketPayload.Type<PagePayload> type() { return PAGE_ID; }
    }

    private static final StreamCodec<FriendlyByteBuf, PagePayload> PAGE_CODEC = StreamCodec.ofMember(
            (payload, buf) -> EventScreenNetwork.writePage(buf, payload.page()),
            buf -> new PagePayload(EventScreenNetwork.readPage(buf)));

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
