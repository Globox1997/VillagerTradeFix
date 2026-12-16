package net.villagerfix.test;

import net.villagerfix.test.mixin.VillagerAccess;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.entity.npc.villager.Villager;

public class VillagerClientTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        try (TestSingleplayerContext sp = context.worldBuilder().create()) {
            sp.getConnection().waitForChunksRender();
            var id = sp.getServer().computeOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                var level = player.level();
                Villager v = VillagerServerTest.villager(level);
                VillagerServerTest.reroll(level, v, player.blockPosition().offset(2, 0, 0));
                v.setCustomName(Component.literal("Retained librarian trades"));
                level.addFreshEntity(v);
                ((VillagerAccess)v).openTrades(player);
                return v.getUUID();
            });
            context.waitForScreen(MerchantScreen.class);
            context.runOnClient(client -> VillagerServerTest.check(!((MerchantMenu)client.player.containerMenu).getOffers().isEmpty(), "Retained offers must reach the client"));
            context.takeScreenshot("retained-trades");
            context.runOnClient(client -> client.player.closeContainer());
            sp.getServer().runOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                Villager v = (Villager)player.level().getEntity(id);
                VillagerServerTest.discount(v, player, "reputation");
                VillagerServerTest.discount(v, player, "percentage");
                VillagerServerTest.discount(v, player, "hero");
                v.getGossips().clear();
                v.getGossips().add(player.getUUID(), GossipType.MAJOR_POSITIVE, 20);
                VillagerServerTest.offer(v, 40, 0.2F);
                ((VillagerAccess)v).openTrades(player);
            });
            context.waitForScreen(MerchantScreen.class);
            context.waitFor(client -> client.player.containerMenu instanceof MerchantMenu menu
                    && !menu.getOffers().isEmpty() && menu.getOffers().getFirst().getCostA().getCount() == 35);
            context.takeScreenshot("capped-reputation-discount");
            context.runOnClient(client -> client.player.closeContainer());
            context.runOnClient(client -> client.gui.setScreen(new net.villagerfix.config.ModMenuIntegration().getModConfigScreenFactory().create(null)));
            context.runOnClient(client -> VillagerServerTest.check(client.gui.screen() != null, "Cloth config screen must open"));
            context.takeScreenshot("configuration");
        }
    }
}
