package bookscout.mixin;

import bookscout.LocalBatch;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.trading.MerchantOffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayer.class)
abstract class ServerPlayerMixin {
    @Inject(method = "sendMerchantOffers", at = @At("HEAD"), cancellable = true)
    private void bookscout$deferLocalUpdate(int id, MerchantOffers offers, int level, int xp,
                                           boolean progress, boolean restock, CallbackInfo ci) {
        if (LocalBatch.defer((ServerPlayer)(Object)this, id, offers, level, xp, progress, restock)) ci.cancel();
    }
}
