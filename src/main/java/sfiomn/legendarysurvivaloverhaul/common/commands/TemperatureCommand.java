package sfiomn.legendarysurvivaloverhaul.common.commands;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import sfiomn.legendarysurvivaloverhaul.LegendarySurvivalOverhaul;
import sfiomn.legendarysurvivaloverhaul.api.temperature.TemperatureBounds;
import sfiomn.legendarysurvivaloverhaul.api.temperature.TemperatureUtil;
import sfiomn.legendarysurvivaloverhaul.common.attachments.temperature.TemperatureAttachment;
import sfiomn.legendarysurvivaloverhaul.common.temperature.debug.TemperatureDebugManager;
import sfiomn.legendarysurvivaloverhaul.common.temperature.debug.TemperatureDebugMode;
import sfiomn.legendarysurvivaloverhaul.util.AttachmentUtil;
import sfiomn.legendarysurvivaloverhaul.util.MathUtil;

import java.util.Set;

public class TemperatureCommand extends CommandBase
{
    public TemperatureCommand()
    {
        super(Commands.literal("temperature")
                .requires((p_198521_0_) -> p_198521_0_.hasPermission(TemperatureDebugManager.PERMISSION_LEVEL))
                .then(Commands.literal("set").then(Commands.argument("Temperature", IntegerArgumentType.integer((int) TemperatureBounds.MIN_BODY, (int) TemperatureBounds.MAX_BODY)).executes(src -> new TemperatureCommand().set(src.getSource(), IntegerArgumentType.getInteger(src, "Temperature")))))
                .then(Commands.literal("get").executes(src -> new TemperatureCommand().get(src.getSource())))
                .then(debugCommand())
        );
    }

    private static LiteralArgumentBuilder<CommandSourceStack> debugCommand()
    {
        LiteralArgumentBuilder<CommandSourceStack> debug = Commands.literal("debug")
                .executes(src -> listDebugModes(src.getSource()))
                .then(Commands.literal("off").executes(src -> {
                    TemperatureDebugManager.disable(src.getSource().getPlayerOrException());
                    src.getSource().sendSuccess(() -> Component.literal("Temperature debug: off"), false);
                    return Command.SINGLE_SUCCESS;
                }));
        for (TemperatureDebugMode mode : TemperatureDebugMode.values())
        {
            debug.then(Commands.literal(mode.commandName()).executes(src -> {
                boolean enabled = TemperatureDebugManager.toggle(src.getSource().getPlayerOrException(), mode);
                src.getSource().sendSuccess(() -> Component.literal("Temperature debug " + mode.commandName() + ": " + (enabled ? "on" : "off")), false);
                return Command.SINGLE_SUCCESS;
            }));
        }
        return debug;
    }

    private static int listDebugModes(CommandSourceStack source) throws CommandSyntaxException
    {
        Set<TemperatureDebugMode> enabledModes = TemperatureDebugManager.getModes(source.getPlayerOrException());
        StringBuilder reply = new StringBuilder("Temperature debug:");
        for (TemperatureDebugMode mode : TemperatureDebugMode.values())
            reply.append("\n").append(mode.commandName()).append(enabledModes.contains(mode) ? " (on): " : " (off): ").append(mode.description);
        source.sendSuccess(() -> Component.literal(reply.toString()), false);
        return Command.SINGLE_SUCCESS;
    }

    @Override
    public int get(CommandSourceStack source)
    {
        try
        {
            if (source.getEntity() instanceof Player player)
            {
                float targetTemperature = TemperatureUtil.getPlayerTargetTemperature(player);
                TemperatureAttachment cap = AttachmentUtil.getTempAttachment(player);
                float playerTemp = MathUtil.round(cap.getTemperatureLevel(), 2);
                float worldTemp = TemperatureUtil.getWorldTemperature(player.level(), player.blockPosition());

                String reply = "Temp: " + playerTemp + "\nTarget Temp: " + targetTemperature + "\nWorld Temp: " + worldTemp;

                source.sendSuccess(() -> Component.literal(reply), false);
            }
        } catch (Exception e)
        {
            LegendarySurvivalOverhaul.LOGGER.error(e.getMessage());
        }
        return Command.SINGLE_SUCCESS;
    }

    private int set(CommandSourceStack src, int temp) throws CommandSyntaxException
    {
        AttachmentUtil.getTempAttachment(src.getPlayerOrException()).setTemperatureLevel(temp);
        return Command.SINGLE_SUCCESS;
    }
}
