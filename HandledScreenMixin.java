package com.example.seeinvisible.mixin;

import com.example.seeinvisible.AuctionHighlighter;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Set;

@Mixin(HandledScreen.class)
public abstract class HandledScreenMixin {
    @Shadow protected int x;
    @Shadow protected int y;

    @Inject(method = "render", at = @At("TAIL"))
    private void seeinvisible$highlightCheap(DrawContext context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (!AuctionHighlighter.enabled) return;

        HandledScreen<?> self = (HandledScreen<?>) (Object) this;
        ScreenHandler handler = self.getScreenHandler();
        if (handler instanceof PlayerScreenHandler) return;
        Set<Slot> cheap = AuctionHighlighter.findCheapestCached(handler);
        if (cheap.isEmpty()) return;

        context.getMatrices().push();
        context.getMatrices().translate(0f, 0f, 200f);
        for (Slot slot : cheap) {
            int sx = this.x + slot.x;
            int sy = this.y + slot.y;
            context.fill(sx, sy, sx + 16, sy + 16, AuctionHighlighter.FILL_COLOR);
            context.drawBorder(sx - 1, sy - 1, 18, 18, AuctionHighlighter.BORDER_COLOR);
        }
        context.getMatrices().pop();
    }
}
