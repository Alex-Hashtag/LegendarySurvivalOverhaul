package sfiomn.legendarysurvivaloverhaul.common.temperature;

import com.mojang.datafixers.util.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import sfiomn.legendarysurvivaloverhaul.api.data.json.JsonTemperatureBlock;
import sfiomn.legendarysurvivaloverhaul.api.data.manager.TemperatureDataManager;
import sfiomn.legendarysurvivaloverhaul.config.Config;
import sfiomn.legendarysurvivaloverhaul.util.MathUtil;
import sfiomn.legendarysurvivaloverhaul.util.SpreadPoint;

import java.util.*;

/**
 * Legacy block temperature engine, unchanged behavior: the temperature spreads from the player's feet and head like a flood fill,
 * stopped by solid faces, consuming more spread capacity in water, outside and upward, with a sqrt distance falloff.
 * The sources reached are combined by {@link BlockInfluenceShaping}.
 * <p>
 * Every accumulator is local to a query, so the calculator holds no state between queries.
 */
public final class LegacyBlockInfluenceCalculator
{
	/**
	 * Sources reached by one query.
	 */
	private static final class Accumulator
	{
		float coldestValue = 0.0f;
		float hottestValue = 0.0f;
		float hotTotal = 0.0f;
		float coldTotal = 0.0f;

		void add(float temp)
		{
			if (temp == 0.0f)
				return;

			if (temp >= 0.0f)
			{
				hotTotal += temp;
				if (temp > hottestValue)
					hottestValue = temp;
			} else
			{
				coldTotal += temp;
				if (temp < coldestValue)
					coldestValue = temp;
			}
		}
	}

	public static int tempInfluenceMaximumDist()
	{
		return Config.Baked.tempInfluenceMaximumDist - 1;
	}

	public float calculate(Level level, BlockPos pos)
	{
		Accumulator accumulator = new Accumulator();
		visitSpread(level, pos, (spreadPoint, temperature) -> accumulator.add(temperature));
		return BlockInfluenceShaping.shape(accumulator.hottestValue, accumulator.hotTotal, accumulator.coldestValue, accumulator.coldTotal);
	}

	/**
	 * Receives each block reached by the spread, with the temperature it gives (0 if it isn't a source), reduced by the distance.
	 */
	@FunctionalInterface
	public interface SpreadVisitor
	{
		void visit(SpreadPoint spreadPoint, float temperature);
	}

	public void visitSpread(Level level, BlockPos pos, SpreadVisitor visitor)
	{
		HashSet<BlockPos> visitedBlockPos = new HashSet<>();
		ArrayList<SpreadPoint> visitedSpreadPoints = new ArrayList<>();
		ArrayDeque<SpreadPoint> spreadPointsToProcess = new ArrayDeque<>();
		Map<Pair<Integer, Integer>, Map<Boolean, Integer>> cachedCanSeeSky = new HashMap<>();

		SpreadPoint spreadPointFeetPlayer = new SpreadPoint(pos, Direction.DOWN, tempInfluenceMaximumDist(), 0, level);
		SpreadPoint spreadPointHeadPlayer = new SpreadPoint(pos.above(), Direction.UP, tempInfluenceMaximumDist(), 0, level);
		spreadPointsToProcess.add(spreadPointFeetPlayer);
		spreadPointsToProcess.add(spreadPointHeadPlayer);

		visitedBlockPos.add(spreadPointFeetPlayer.position());
		visitedBlockPos.add(spreadPointHeadPlayer.position());
		visitedSpreadPoints.add(spreadPointFeetPlayer);
		visitedSpreadPoints.add(spreadPointHeadPlayer);

		boolean hasCeiling = level.dimensionType().hasCeiling();

		while (!spreadPointsToProcess.isEmpty())
		{
			SpreadPoint spreadPoint = spreadPointsToProcess.poll();
			spreadPoint.setCanSeeSky(!hasCeiling || level.canSeeSky(pos));
			Direction oppositeDirection = spreadPoint.originalDirection().getOpposite();

			for (Direction direction : Direction.values())
			{
				//  Avoid spreading to the direction we are coming from
				if (direction != oppositeDirection)
				{
					if (!spreadPoint.isValidSpreadDirection(direction))
						continue;
					Vec3i newPosVector = direction.getNormal();
					SpreadPoint spreadPoint1 = this.processDirectionTo(spreadPointsToProcess, visitedBlockPos, visitedSpreadPoints, spreadPoint, spreadPoint.position().offset(newPosVector), direction, 1.0f);

					if (spreadPoint1 != null)
					{
						for (Direction direction1 : Direction.values())
						{
							//  Check plan diagonal blocks
							if (direction1.getAxis() != direction.getAxis() && direction1 != oppositeDirection)
							{
								if (!spreadPoint1.isValidSpreadDirection(direction))
									continue;
								newPosVector = newPosVector.relative(direction1, 1);
								SpreadPoint spreadPoint2 = this.processDirectionTo(spreadPointsToProcess, visitedBlockPos, visitedSpreadPoints, spreadPoint, spreadPoint.position().offset(newPosVector), direction1, 1.414f);

								if (spreadPoint2 != null)
								{
									for (Direction direction2 : Direction.values())
									{
										//  Check 3D diagonal blocks
										if (direction2.getAxis() != direction1.getAxis() && direction2.getAxis() != direction.getAxis() && direction2 != oppositeDirection)
										{
											if (!spreadPoint2.isValidSpreadDirection(direction))
												continue;
											newPosVector = newPosVector.relative(direction2, 1);
											this.processDirectionTo(spreadPointsToProcess, visitedBlockPos, visitedSpreadPoints, spreadPoint, spreadPoint.position().offset(newPosVector), direction2, 1.732f);
										}
									}
								}
							}
						}
					}
				}
			}
		}

		Map<ResourceLocation, List<JsonTemperatureBlock>> cachedTemperatureBlocks = new HashMap<>();

		for (SpreadPoint spreadPoint : visitedSpreadPoints)
		{
			visitor.visit(spreadPoint, getTemperatureFromSpreadPoint(spreadPoint, cachedTemperatureBlocks));
		}
	}

	private SpreadPoint processDirectionTo(ArrayDeque<SpreadPoint> spreadPointsToProcess, HashSet<BlockPos> visitedBlockPos, ArrayList<SpreadPoint> visitedSpreadPoints, SpreadPoint parentSpreadPoint, BlockPos newBlockPos, Direction originDirection, float distance)
	{
		//  Check that the new spread location isn't an already processed location
		if (!visitedBlockPos.contains(newBlockPos))
		{
			SpreadPoint newSpreadPoint = parentSpreadPoint.spreadTo(newBlockPos, originDirection, distance);
			visitedBlockPos.add(newSpreadPoint.position());
			visitedSpreadPoints.add(newSpreadPoint);

			//  If it is a valid spreadPoint (= not colliding block), store the spreadPoint as to be processed
			if (newSpreadPoint.isValidSpreadPoint(originDirection))
			{
				spreadPointsToProcess.add(newSpreadPoint);
				return newSpreadPoint;
			}
		}
		return null;
	}

	private float getTemperatureFromSpreadPoint(SpreadPoint spreadPoint, Map<ResourceLocation, List<JsonTemperatureBlock>> cachedTemperatureBlocks)
	{
		//  Reuse the state cached on the SpreadPoint. Re-reading it here was a second blocking
		//  chunk load on the server thread.
		if (!spreadPoint.isLoaded())
			return 0.0f;

		BlockState blockState = spreadPoint.blockState();
		float temperature = 0.0f;
		ResourceLocation registryName = BuiltInRegistries.BLOCK.getKey(blockState.getBlock());

		if (registryName == null || blockState.isAir())
		{
			return 0.0f;
		}

		// List of combination of a temperature and a list of properties a block must have in order to generate this temperature
		List<JsonTemperatureBlock> tempPropertyList;

		if (cachedTemperatureBlocks.containsKey(registryName))
		{
			tempPropertyList = cachedTemperatureBlocks.get(registryName);
		} else
		{
			tempPropertyList = TemperatureDataManager.getBlock(registryName);
			cachedTemperatureBlocks.put(registryName, tempPropertyList);
		}

		if (tempPropertyList == null)
		{
			return 0.0f;
		}

		for (JsonTemperatureBlock tempInfo : tempPropertyList)
		{
			if (tempInfo == null)
				continue;

			if (tempInfo.matchesState(blockState))
			{
				temperature = tempInfo.temperature;
				break;
			}
		}

		return temperature == 0.0f ? temperature : temperatureAfterDistanceInfluence(temperature, spreadPoint);
	}

	private float temperatureAfterDistanceInfluence(float tempIn, SpreadPoint spreadPoint)
	{
		// I use the sqrt(x) graph to convert how much the block temp should be decreased vs the distance to the block
		// [1] max spread - spread capacity = spread consumed to reach the point
		//     divided by max spread capacity to know the % of spread capacity consumed
		float capacityConsumed = MathUtil.round((float) Math.max(tempInfluenceMaximumDist() - spreadPoint.spreadCapacity() - 1.0, 0) / tempInfluenceMaximumDist(), 2);

		// [2] sqrt([1]) = % of temperature the block influence has lost
		// [3] (1 - [2]) * block temp = block influence based on distance of the player
		return MathUtil.round((float) Math.sqrt(1 - capacityConsumed) * tempIn, 2);
	}
}
