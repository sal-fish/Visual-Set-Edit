package com.sal_fish.visual_set_edit;

import com.mojang.brigadier.CommandDispatcher;
import com.sal_fish.visual_set_edit.config.CuriosItemMappingManager;
import com.sal_fish.visual_set_edit.config.PresetManager;
import com.sal_fish.visual_set_edit.config.ScoreboardObjectiveManager;
import com.sal_fish.visual_set_edit.config.VseConfig;
import com.sal_fish.visual_set_edit.event.SetEventHandler;
import com.sal_fish.visual_set_edit.integration.CuriosIntegration;
import com.sal_fish.visual_set_edit.integration.IntegrationManager;
import com.sal_fish.visual_set_edit.lang.VseLang;
import com.sal_fish.visual_set_edit.network.ConditionStateSyncServer;
import com.sal_fish.visual_set_edit.network.S2COpenGuiPacket;
import com.sal_fish.visual_set_edit.network.S2CSyncPresetsPacket;
import com.sal_fish.visual_set_edit.network.VsePacketHandler;
import com.sal_fish.visual_set_edit.proxy.ClientProxy;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod(VisualSetEdit.MODID)
public class VisualSetEdit {
    public static final String MODID = "visual_set_edit";
    public static final Logger LOGGER = LogManager.getLogger();

    public static final ClientProxy clientProxy;

    static {
        if (FMLLoader.getDist() == Dist.CLIENT) {
            clientProxy = new com.sal_fish.visual_set_edit.client.ClientProxyImpl();
        } else {
            clientProxy = new com.sal_fish.visual_set_edit.proxy.ServerClientProxy();
        }
    }

    public VisualSetEdit(IEventBus modEventBus, ModContainer modContainer) {
        modContainer.registerConfig(ModConfig.Type.COMMON, VseConfig.SPEC);

        VsePacketHandler.register(modEventBus);
        modEventBus.addListener(this::commonSetup);
        // Curios 未安装时不能引用 CuriosIntegration（其内部实现类继承 Curios 接口，加载即抛 NoClassDefFoundError）
        if (IntegrationManager.isCuriosLoaded()) {
            modEventBus.addListener(CuriosIntegration::registerCapabilities);
        }

        NeoForge.EVENT_BUS.register(this);
        NeoForge.EVENT_BUS.register(new SetEventHandler());
    }

    private void commonSetup(final FMLCommonSetupEvent event) {
        IntegrationManager.initCompat();
        ScoreboardObjectiveManager.load();
        // config/visual_set_edit/lang：本地化编辑器写在这里，缺文件就先建空表
        VseLang.ensureDefaults();

        if (IntegrationManager.isCuriosLoaded()) {
            CuriosItemMappingManager.load();
            IntegrationManager.getCurios().onInitialize();
        }
    }

    @SubscribeEvent
    public void registerCommands(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dis = event.getDispatcher();
        dis.register(Commands.literal("vse")
                .requires(src -> src.hasPermission(2))
                .then(Commands.literal("reload").executes(ctx -> {
                    PresetManager.loadPresets();
                    ScoreboardObjectiveManager.load();
                    if (IntegrationManager.isCuriosLoaded()) {
                        CuriosItemMappingManager.load();
                    }

                    MinecraftServer server = ctx.getSource().getServer();
                    ScoreboardObjectiveManager.registerObjectives(server);
                    SetEventHandler.forceReloadAllEntities(server);

                    PacketDistributor.sendToAllPlayers(new S2CSyncPresetsPacket(PresetManager.getPresets()));
                    ConditionStateSyncServer.invalidateAll();

                    ctx.getSource().sendSuccess(() -> Component.translatable("visual_set_edit.command.reload.success"), true);
                    return 1;
                }))
                .then(Commands.literal("gui").executes(ctx -> {
                    if (!VseConfig.ALLOW_COMMAND_GUI.get()) {
                        ctx.getSource().sendFailure(Component.translatable("visual_set_edit.command.gui.disabled"));
                        return 0;
                    }
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    PacketDistributor.sendToPlayer(player, new S2COpenGuiPacket());
                    return 1;
                }))
        );
    }

    // 预设可能引用其他模组注册的效果类型，需等各模组注册完成后再解析
    @SubscribeEvent
    public void onServerAboutToStart(net.neoforged.neoforge.event.server.ServerAboutToStartEvent event) {
        PresetManager.loadPresets();
    }

    @SubscribeEvent
    public void onServerStarted(net.neoforged.neoforge.event.server.ServerStartedEvent event) {
        ScoreboardObjectiveManager.registerObjectives(event.getServer());
    }
}