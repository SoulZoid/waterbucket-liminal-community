package dev.waterbucket.liminal.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import dev.waterbucket.liminal.anomaly.AnomalyPolicy;
import dev.waterbucket.liminal.corruption.Corruption;
import dev.waterbucket.liminal.generation.Architect;
import dev.waterbucket.liminal.generation.DirectorFixture;
import dev.waterbucket.liminal.generation.OfficeArchitecture;
import io.netty.buffer.Unpooled;
import java.util.UUID;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.junit.jupiter.api.Test;

class RoomViewTest {
    @Test
    void roundTripsDifferentRoomCountsWithoutLeavingUnreadBytes() {
        var fixture = DirectorFixture.plan(42, 1);
        var architect = new Architect(Corruption.DEFAULT, AnomalyPolicy.DEFAULT);
        var office = architect.commercialOffice(719, 0, null, null, OfficeArchitecture.VERSION);
        for (var floor : java.util.List.of(fixture, office)) {
            var view = RoomView.of(1024, 2048, floor, new UUID(0, 1), floor.seed(), OfficeArchitecture.VERSION);
            var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
            try {
                RoomView.CODEC.encode(buffer, view);
                assertEquals(view, RoomView.CODEC.decode(buffer));
                assertFalse(buffer.isReadable());
            } finally {
                buffer.release();
            }
        }
    }
}
