package com.xiaoliang.simukraft.event;

import com.xiaoliang.simukraft.Simukraft;
import com.xiaoliang.simukraft.init.ModItems;
import com.xiaoliang.simukraft.entity.CustomEntity;
import com.xiaoliang.simukraft.network.NetworkManager;
import com.xiaoliang.simukraft.utils.MessageUtils;
import com.xiaoliang.simukraft.world.CityData;
import com.xiaoliang.simukraft.world.PopulationData;
import com.xiaoliang.simukraft.world.SimukraftWorldData;
import net.minecraft.advancements.Advancement;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.core.BlockPos;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.UUID;

@Mod.EventBusSubscriber(modid = Simukraft.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
@SuppressWarnings("null")
public class PlayerEvents {
    private static final Logger LOGGER = LogManager.getLogger();
    private static final ResourceLocation FIRST_DREAM_ADVANCEMENT_ID =
            new ResourceLocation(Simukraft.MOD_ID, "story/first_dream");

    @SubscribeEvent
    public static void onPlayerRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        Level level = event.getLevel();
        BlockPos clickedPos = event.getPos();
        net.minecraft.core.Direction face = event.getFace();
        if (face == null) return;
        ItemStack itemStack = event.getItemStack();

        if (!level.isClientSide && itemStack.getItem() == net.minecraft.world.item.Items.MILK_BUCKET) {
            BlockPos targetPos = clickedPos;
            if (!level.getBlockState(targetPos).canBeReplaced()) {
                targetPos = clickedPos.relative(face);
            }
            net.minecraft.world.level.block.state.BlockState targetState = level.getBlockState(targetPos);
            if (targetState.canBeReplaced() || targetState.isAir()) {
                level.setBlockAndUpdate(targetPos, com.xiaoliang.simukraft.init.ModBlocks.MILK_BLOCK.get().defaultBlockState());
                net.minecraft.sounds.SoundEvent soundevent = net.minecraft.sounds.SoundEvents.BUCKET_EMPTY;
                level.playSound(null, targetPos, soundevent, net.minecraft.sounds.SoundSource.BLOCKS, 1.0F, 1.0F);
                if (!player.isCreative()) {
                    player.setItemInHand(event.getHand(), new ItemStack(net.minecraft.world.item.Items.BUCKET));
                }
                event.setCanceled(true);
                event.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerFirstJoin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            var server = player.getServer();
            if (server == null) {
                return;
            }
            server.execute(() -> {
                try {
                    // 移除模式选择书发放逻辑，直接跳过模式选择检查
                    MessageUtils.sendModeSelectedMessages(player);
                    
                    // menglannnn: 首次加入给予指南书
                    giveGuideBookToPlayer(player);

                    ServerTickHandler.scheduleDelayedNPCProcessing(player, 100);
                    
                    // 发送HUD数据同步包给新登录的玩家
                    ServerLevel level = player.serverLevel();
                    
                    // 获取当前天数
                    SimukraftWorldData worldData = SimukraftWorldData.get(level);
                    int currentDay = worldData.getCurrentDay();
                    
                    // 获取世界人口
                    PopulationData populationData = PopulationData.get(level);
                    int worldPopulation = populationData.getPopulation();
                    
                    // 获取玩家城市数据
                    String cityName = "";
                    double cityFunds = 0.0;
                    int cityPopulation = 0;

                    CityData cityData = CityData.get(level);
                    // 登录时先修复玩家名 -> 城市映射，避免离线档/部分服务器环境下掉权
                    UUID cityId = cityData.refreshPlayerCityAccess(player);
                    if (cityId != null) {
                        CityData.CityInfo cityInfo = cityData.getCity(cityId);
                        if (cityInfo != null) {
                            cityName = cityInfo.getCityName();
                            cityFunds = cityInfo.getFunds();
                            cityPopulation = cityInfo.getCitizenIds().size();
                        }
                    }
                    
                    // 发送HUD数据同步包
                    NetworkManager.sendHUDDataToPlayer(currentDay, worldPopulation, cityName, cityFunds, cityPopulation, player);
                    
                    // 同步所有城市区块数据（供地图高亮显示）
                    NetworkManager.broadcastAllCityChunks(server);
                    // 同步所有城市核心位置（供地图标记显示）
                    NetworkManager.broadcastAllCityCores(server);
                    grantFirstDreamAdvancement(player);
                } catch (Exception e) {
                    LOGGER.error("Player join error", e);
                    player.sendSystemMessage(Component.translatable("message.simukraft.error.generic", e.getMessage()));
                }
            });
        }
    }


    @SubscribeEvent
    public static void onEntityDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof CustomEntity npc && !event.getEntity().level().isClientSide()) {
            LOGGER.debug("NPC death detected: {} (ID: {})", npc.getFullName(), npc.getNpcId());
            // 实际删除操作已在CustomEntity.die()中处理
        }
    }

    private static void grantFirstDreamAdvancement(ServerPlayer player) {
        Advancement advancement = player.server.getAdvancements().getAdvancement(FIRST_DREAM_ADVANCEMENT_ID);
        if (advancement == null) {
            LOGGER.warn("Missing advancement: {}", FIRST_DREAM_ADVANCEMENT_ID);
            return;
        }
        if (!player.getAdvancements().getOrStartProgress(advancement).isDone()) {
            player.getAdvancements().award(advancement, "first_join");
        }
    }

    /**
     * menglannnn: 给予玩家指南书（首次加入时）
     */
    private static void giveGuideBookToPlayer(ServerPlayer player) {
        // 检查玩家是否已经有指南书
        boolean hasGuideBook = player.getInventory().contains(ModItems.GUIDE_BOOK.get().getDefaultInstance());
        if (hasGuideBook) {
            return;
        }
        
        // 创建指南书物品
        ItemStack guideBook = new ItemStack(ModItems.GUIDE_BOOK.get());
        
        // 尝试添加到背包
        boolean added = player.getInventory().add(guideBook);
        if (added) {
            //LOGGER.info("[PlayerEvents] 已给予玩家 {} 指南书", player.getName().getString());
        } else {
            // 背包满了，掉在玩家位置
            player.drop(guideBook, false);
            //LOGGER.warn("[PlayerEvents] 玩家 {} 背包已满，指南书掉落在地", player.getName().getString());
        }
    }
}
