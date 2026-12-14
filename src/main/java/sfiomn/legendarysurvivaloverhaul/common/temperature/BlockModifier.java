package sfiomn.legendarysurvivaloverhaul.common.temperature;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import sfiomn.legendarysurvivaloverhaul.api.temperature.ModifierBase;
import sfiomn.legendarysurvivaloverhaul.common.temperature.index.TemperatureIndexManager;
import sfiomn.legendarysurvivaloverhaul.registry.TemperatureModifierRegistry;
import sfiomn.legendarysurvivaloverhaul.util.AttachmentUtil;

/**
 * Temperature of the heat and cold source blocks around a position. Delegates to the engine selected in the config:
 * {@link LegacyBlockInfluenceCalculator legacy} flood fill, or the indexed sources of {@link TemperatureIndexManager}.
 * Both engines also work on the client, for the thermometers.
 */
public class BlockModifier extends ModifierBase
{
	private final LegacyBlockInfluenceCalculator legacyCalculator = new LegacyBlockInfluenceCalculator();

	public BlockModifier()
	{
		super();
	}

	public int tempInfluenceMaximumDist()
	{
		return LegacyBlockInfluenceCalculator.tempInfluenceMaximumDist();
	}

	@Override
	public float getWorldInfluence(@Nullable Player player, Level level, BlockPos pos)
	{
		// The search around a player is kept for a while, see "Block Temperature Refresh Interval"
		if (player != null && !level.isClientSide)
		{
			float kept = AttachmentUtil.getTempAttachment(player).getBlockInfluence(level);
			if (!Float.isNaN(kept))
				return kept;
		}
		return calculate(level, pos, player == null ? null : player.position());
	}

	/**
	 * Search the source blocks now.
	 *
	 * @param pos   position in the world, or of a block of a ship
	 * @param exact exact position of the player or item if known, more accurate near ships
	 */
	public float calculate(Level level, BlockPos pos, @Nullable Vec3 exact)
	{
		// The legacy engine only knows the blocks of the world: the other one replaces it near ships
		if (TemperatureIndexManager.isEngineSelected() || TemperatureIndexManager.isNearShip(level, pos))
		{
			float indexed = TemperatureIndexManager.query(level, pos, exact);
			if (!Float.isNaN(indexed))
				return indexed;
		}
		return legacyCalculator.calculate(level, pos);
	}

	/** @return the modifier registered for the blocks */
	public static BlockModifier get()
	{
		return (BlockModifier) TemperatureModifierRegistry.BLOCKS.get();
	}
}
