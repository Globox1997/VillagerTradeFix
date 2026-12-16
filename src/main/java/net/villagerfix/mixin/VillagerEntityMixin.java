package net.villagerfix.mixin;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerData;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.villagerfix.VillagerFixMain;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Villager.class)
public abstract class VillagerEntityMixin extends AbstractVillager {
    @Unique
    private final Map<String, MerchantOffers> villagerfix$offers = new LinkedHashMap<>();

    protected VillagerEntityMixin(EntityType<? extends AbstractVillager> type, Level level) {
        super(type, level);
    }

    @Unique
    private static String villagerfix$profession(VillagerData data) {
        return data.profession().unwrapKey().orElseThrow().identifier().toString();
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void villagerfix$read(ValueInput input, CallbackInfo ci) {
        villagerfix$offers.clear();
        for (int i = 0; i < input.getIntOr("JobCount", 0); i++) {
            String key = "OldOffer" + i;
            String profession = input.getStringOr(key + "OldWork", "");
            // Older saves used unnamespaced vanilla profession names.
            String professionKey = profession.contains(":") ? profession : "minecraft:" + profession;
            input.read(key, MerchantOffers.CODEC).ifPresent(offers -> villagerfix$offers.put(professionKey, offers));
        }
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void villagerfix$write(ValueOutput output, CallbackInfo ci) {
        int i = 0;
        for (var entry : villagerfix$offers.entrySet()) {
            String key = "OldOffer" + i++;
            output.putString(key + "OldWork", entry.getKey());
            output.store(key, MerchantOffers.CODEC, entry.getValue());
        }
        output.putInt("JobCount", i);
    }

    @Inject(method = "setVillagerData", at = @At("HEAD"))
    private void villagerfix$remember(VillagerData data, CallbackInfo ci) {
        Villager self = (Villager)(Object)this;
        if (level() instanceof ServerLevel && !self.getVillagerData().profession().equals(data.profession())) {
            villagerfix$offers.put(villagerfix$profession(self.getVillagerData()), getOffers());
        }
    }

    @Override
    public MerchantOffers getOffers() {
        if (offers == null && level() instanceof ServerLevel) {
            offers = villagerfix$offers.get(villagerfix$profession(((Villager)(Object)this).getVillagerData()));
        }
        return super.getOffers();
    }

    @Redirect(method = "updateSpecialPrices", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/npc/villager/Villager;getPlayerReputation(Lnet/minecraft/world/entity/player/Player;)I"))
    private int villagerfix$reputation(Villager villager, Player player) {
        return Math.min(villager.getPlayerReputation(player), VillagerFixMain.CONFIG.maxReputation);
    }

    @Redirect(method = "updateSpecialPrices", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/trading/MerchantOffer;addToSpecialPriceDiff(I)V", ordinal = 0))
    private void villagerfix$discount(MerchantOffer offer, int amount) {
        if (offer.getBaseCostA().getCount() * VillagerFixMain.CONFIG.maxReputationDiscount < Mth.abs(amount)) {
            offer.addToSpecialPriceDiff(-Mth.floor((float)VillagerFixMain.CONFIG.maxReputationDiscount * offer.getBaseCostA().getCount()));
        } else {
            offer.addToSpecialPriceDiff(amount);
        }
    }

    @Redirect(method = "updateSpecialPrices", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/trading/MerchantOffer;addToSpecialPriceDiff(I)V", ordinal = 1))
    private void villagerfix$hero(MerchantOffer offer, int amount, Player player) {
        double discount = VillagerFixMain.CONFIG.baseVillagerOfTheHeroDiscount
                + VillagerFixMain.CONFIG.extraVillagerOfTheHeroDiscount * player.getEffect(MobEffects.HERO_OF_THE_VILLAGE).getAmplifier();
        offer.addToSpecialPriceDiff(-Math.max((int)Math.floor(discount * offer.getBaseCostA().getCount()), 0));
    }
}
