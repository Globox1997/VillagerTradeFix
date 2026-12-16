package net.villagerfix.test.mixin;

import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Villager.class)
public interface VillagerAccess {
    @Invoker("updateSpecialPrices")
    void updatePrices(Player player);

    @Invoker("startTrading")
    void openTrades(Player player);
}
