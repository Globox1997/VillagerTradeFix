package net.villagerfix.test;

import net.villagerfix.test.mixin.VillagerAccess;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.behavior.AssignProfessionFromJobSite;
import net.minecraft.world.entity.ai.behavior.ResetProfession;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.villagerfix.VillagerFixMain;
import net.villagerfix.config.VillagerFixConfig;

public class VillagerServerTest {
    static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    static Villager villager(ServerLevel level) {
        Villager v = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);
        v.setNoAi(true);
        v.setVillagerData(v.getVillagerData().withProfession(level.registryAccess(), VillagerProfession.LIBRARIAN));
        return v;
    }

    static MerchantOffer offer(Villager v, int count, float multiplier) {
        v.getOffers().clear();
        MerchantOffer offer = new MerchantOffer(new ItemCost(Items.EMERALD, count), new ItemStack(Items.BOOK), 12, 1, multiplier);
        v.getOffers().add(offer);
        return offer;
    }

    static void reroll(ServerLevel level, Villager v, BlockPos job) {
        level.setBlockAndUpdate(job, Blocks.LECTERN.defaultBlockState());
        v.setPos(job.getX() + 0.5, job.getY(), job.getZ() + 0.5);
        v.getBrain().setMemory(MemoryModuleType.JOB_SITE, GlobalPos.of(level.dimension(), job));
        MerchantOffers original = v.getOffers();
        check(!original.isEmpty(), "Initial librarian trades must exist");
        for (int i = 0; i < 3; i++) {
            level.setBlockAndUpdate(job, Blocks.AIR.defaultBlockState());
            v.getBrain().eraseMemory(MemoryModuleType.JOB_SITE);
            check(ResetProfession.create().tryStart(level, v, level.getGameTime()), "Job loss must reset profession");
            check(v.getVillagerData().profession().is(VillagerProfession.NONE), "Villager must become unemployed");
            level.setBlockAndUpdate(job, Blocks.LECTERN.defaultBlockState());
            v.getBrain().setMemory(MemoryModuleType.POTENTIAL_JOB_SITE, GlobalPos.of(level.dimension(), job));
            check(AssignProfessionFromJobSite.create().tryStart(level, v, level.getGameTime()), "Lectern must assign profession");
            check(v.getVillagerData().profession().is(VillagerProfession.LIBRARIAN), "Lectern must assign librarian");
            check(v.getOffers() == original, "Breaking and replacing lectern must retain the original offer list");
        }
    }

    static void discount(Villager v, Player player, String rule) {
        VillagerFixConfig previous = VillagerFixMain.CONFIG;
        VillagerFixMain.CONFIG = new VillagerFixConfig();
        try {
            player.removeEffect(MobEffects.HERO_OF_THE_VILLAGE);
            v.getGossips().clear();
            MerchantOffer offer = offer(v, 40, 0.2F);
            int expected;
            if (rule.equals("reputation")) {
                v.getGossips().add(player.getUUID(), GossipType.MAJOR_POSITIVE, 20);
                expected = -5;
            } else if (rule.equals("percentage")) {
                VillagerFixMain.CONFIG.maxReputation = 200;
                v.getGossips().add(player.getUUID(), GossipType.MAJOR_POSITIVE, 20);
                expected = -8;
            } else {
                player.addEffect(new MobEffectInstance(MobEffects.HERO_OF_THE_VILLAGE, 1200, 2));
                expected = -12;
            }
            ((VillagerAccess)v).updatePrices(player);
            check(offer.getSpecialPriceDiff() == expected, rule + " expected " + expected + " but got " + offer.getSpecialPriceDiff());
            if (rule.equals("hero")) {
                VillagerFixMain.CONFIG.baseVillagerOfTheHeroDiscount = 0.1;
                VillagerFixMain.CONFIG.extraVillagerOfTheHeroDiscount = 0.025;
                ((VillagerAccess)v).updatePrices(player);
                check(offer.getSpecialPriceDiff() == -6, "Custom hero discount must be applied");
            }
        } finally {
            player.removeEffect(MobEffects.HERO_OF_THE_VILLAGE);
            VillagerFixMain.CONFIG = previous;
        }
    }

    @GameTest
    public void reroll(GameTestHelper h) {
        reroll(h.getLevel(), villager(h.getLevel()), h.absolutePos(new BlockPos(2, 1, 2)));
        h.succeed();
    }

    @GameTest
    public void persistence(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Villager v = villager(level);
        MerchantOffer original = offer(v, 37, 0.2F);
        v.setVillagerData(v.getVillagerData().withProfession(level.registryAccess(), VillagerProfession.NONE));
        TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
        v.saveWithoutId(output);
        Villager loaded = villager(level);
        loaded.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), output.buildResult()));
        loaded.setVillagerData(loaded.getVillagerData().withProfession(level.registryAccess(), VillagerProfession.LIBRARIAN));
        check(loaded.getOffers().getFirst().getBaseCostA().getCount() == original.getBaseCostA().getCount(), "Saved librarian offers must survive reload while unemployed");
        h.succeed();
    }

    @GameTest
    public void reputation(GameTestHelper h) {
        discount(villager(h.getLevel()), h.makeMockPlayer(GameType.SURVIVAL), "reputation");
        h.succeed();
    }

    @GameTest
    public void percentage(GameTestHelper h) {
        discount(villager(h.getLevel()), h.makeMockPlayer(GameType.SURVIVAL), "percentage");
        h.succeed();
    }

    @GameTest
    public void hero(GameTestHelper h) {
        discount(villager(h.getLevel()), h.makeMockPlayer(GameType.SURVIVAL), "hero");
        h.succeed();
    }
}
