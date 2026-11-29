package com.example.seeinvisible.mixin;

import com.example.seeinvisible.SeeInvisibleClient;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {

    @Inject(method = "updateRenderState(Lnet/minecraft/entity/LivingEntity;Lnet/minecraft/client/render/entity/state/LivingEntityRenderState;F)V",
            at = @At("RETURN"))
    private void seeinvisible$showPlayers(LivingEntity entity, LivingEntityRenderState state, float tickDelta, CallbackInfo ci) {
        if (SeeInvisibleClient.enabled && entity instanceof PlayerEntity) {
            state.invisible = false;
            state.invisibleToPlayer = false;
        }
    }
}
