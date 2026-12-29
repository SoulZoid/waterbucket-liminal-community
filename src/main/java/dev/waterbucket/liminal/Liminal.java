package dev.waterbucket.liminal;

import dev.waterbucket.liminal.benchmark.Benchmark;
import dev.waterbucket.liminal.audio.LiminalSounds;
import dev.waterbucket.liminal.dimension.LiminalBlocks;
import dev.waterbucket.liminal.network.ExpeditionStatus;
import dev.waterbucket.liminal.network.AcousticSound;
import dev.waterbucket.liminal.network.FieldAppearance;
import dev.waterbucket.liminal.network.RoomView;
import dev.waterbucket.liminal.network.LiftReady;
import dev.waterbucket.liminal.network.SupplyAction;
import dev.waterbucket.liminal.survival.Flashlight;
import dev.waterbucket.liminal.survival.CameraMode;
import dev.waterbucket.liminal.survival.EquipmentSlot;
import dev.waterbucket.liminal.survival.EquipmentModels;
import dev.waterbucket.liminal.server.LiminalServer;
import dev.waterbucket.liminal.server.Stalker;
import net.fabricmc.api.ModInitializer;

public final class Liminal implements ModInitializer {
    @Override
    public void onInitialize() {
        LiminalBlocks.register();
        dev.waterbucket.liminal.dimension.PlantBlocks.register();
        Benchmark.register();
        dev.waterbucket.liminal.foundation.FoundationCatalog.register();
        dev.waterbucket.liminal.foundation.SharedFurniture.register();
        LiminalSounds.register();
        ExpeditionStatus.register();
        AcousticSound.register();
        FieldAppearance.register();
        SupplyAction.register();
        dev.waterbucket.liminal.network.KitMessage.register();
        Flashlight.register();
        CameraMode.register();
        EquipmentSlot.register();
        EquipmentModels.register();
        RoomView.register();
        LiftReady.register();
        dev.waterbucket.liminal.network.LiftRide.register();
        Stalker.register();
        LiminalServer.register();
    }
}
