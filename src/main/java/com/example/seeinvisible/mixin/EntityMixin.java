package com.example.seeinvisible.mixin;

import com.example.seeinvisible.SeeInvisibleClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Игра прячет ник игрока, пока для нас он "невидим" (isInvisibleTo == true).
 * Говорим, что игроки никогда не невидимы, и ник показывается как обычно.
 */
@Mixin(Entity.class)
public abstract class EntityMixin {

    @Inject(method = "isInvisibleTo", at = @At("HEAD"), cancellable = true)
    private void seeinvisible$neverInvisible(PlayerEntity viewer, CallbackInfoReturnable<Boolean> cir) {
        if (SeeInvisibleClient.enabled && (Object) this instanceof PlayerEntity) {
            cir.setReturnValue(false);
        }
    }
}
