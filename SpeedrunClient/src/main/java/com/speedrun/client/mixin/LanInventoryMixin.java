package com.speedrun.client.mixin;

import com.speedrun.client.LanSpeedrun;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Inventory.class)
abstract class LanInventoryMixin {
    @Shadow @Final public Player player;

    @Inject(method = "setChanged", at = @At("TAIL"))
    private void speedrun$recordFinder(CallbackInfo info) {
        if (player instanceof ServerPlayer serverPlayer) LanSpeedrun.inventoryChanged(serverPlayer);
    }
}
