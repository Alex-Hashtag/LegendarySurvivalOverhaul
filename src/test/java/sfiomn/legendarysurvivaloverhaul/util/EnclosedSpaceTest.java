package sfiomn.legendarysurvivaloverhaul.util;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.material.FluidState;
import net.minecraftforge.fml.loading.LoadingModList;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EnclosedSpaceTest
{
    private static final BlockPos EYES = new BlockPos(0, 1, 0);

    private static final class World implements BlockGetter
    {
        final Map<BlockPos, BlockState> blocks = new HashMap<>();

        /** Air room of the given size starting at 0 0 0, surrounded by stone, in the open air. */
        World(int sizeX, int sizeY, int sizeZ)
        {
            for (BlockPos pos : BlockPos.betweenClosed(-1, -1, -1, sizeX, sizeY, sizeZ))
            {
                boolean inside = pos.getX() >= 0 && pos.getX() < sizeX && pos.getY() >= 0 && pos.getY() < sizeY && pos.getZ() >= 0 && pos.getZ() < sizeZ;
                if (!inside)
                    set(pos, Blocks.STONE.defaultBlockState());
            }
        }

        World set(BlockPos pos, BlockState state)
        {
            blocks.put(pos.immutable(), state);
            return this;
        }

        World set(int x, int y, int z, BlockState state)
        {
            return set(new BlockPos(x, y, z), state);
        }

        int measure()
        {
            return EnclosedSpace.measure(this, EYES, 30, pos -> true);
        }

        @Override
        public BlockState getBlockState(BlockPos pos)
        {
            return blocks.getOrDefault(pos.immutable(), Blocks.AIR.defaultBlockState());
        }

        @Override
        public BlockEntity getBlockEntity(BlockPos pos)
        {
            return null;
        }

        @Override
        public FluidState getFluidState(BlockPos pos)
        {
            return getBlockState(pos).getFluidState();
        }

        @Override
        public int getHeight()
        {
            return 384;
        }

        @Override
        public int getMinBuildHeight()
        {
            return -64;
        }
    }

    @BeforeAll
    static void bootstrap()
    {
        // Vanilla only, Forge needs a mod list to start
        LoadingModList.of(List.of(), List.of(), null);
        SharedConstants.tryDetectVersion();
        try
        {
            Bootstrap.bootStrap();
        } catch (ExceptionInInitializerError e)
        {
            // The last step is the Forge network, which needs the mod loader. The blocks are ready at that point
            if (!e.getStackTrace()[0].getClassName().startsWith("net.minecraftforge.network."))
                throw e;
        }
        // Done by Forge when the mods are loaded: without it, water has no fluid
        BuiltInRegistries.BLOCK.forEach(block -> block.getStateDefinition().getPossibleStates().forEach(BlockBehaviour.BlockStateBase::initCache));
    }

    @Test
    void closedRooms()
    {
        assertEquals(2, new World(1, 2, 1).measure());
        assertEquals(27, new World(3, 3, 3).measure());
        assertEquals(30, new World(5, 2, 3).measure(), "exactly the maximum");
        assertEquals(EnclosedSpace.NOT_ENCLOSED, new World(4, 2, 4).measure(), "too big");
    }

    @Test
    void openings()
    {
        assertEquals(EnclosedSpace.NOT_ENCLOSED, new World(1, 2, 1).set(0, 2, 0, Blocks.AIR.defaultBlockState()).measure());
        assertEquals(EnclosedSpace.NOT_ENCLOSED, new World(1, 2, 1).set(1, 1, 0, Blocks.OAK_FENCE.defaultBlockState()
                .setValue(FenceBlock.NORTH, true).setValue(FenceBlock.SOUTH, true).setValue(FenceBlock.EAST, true).setValue(FenceBlock.WEST, true)).measure());
        assertEquals(2, new World(1, 2, 1).set(1, 1, 0, Blocks.GLASS.defaultBlockState()).measure());
    }

    @Test
    void doors()
    {
        for (Direction facing : Direction.Plane.HORIZONTAL)
        {
            for (boolean open : new boolean[]{false, true})
            {
                World world = new World(1, 2, 1);
                BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, facing).setValue(DoorBlock.OPEN, open);
                BlockPos pos = new BlockPos(0, 0, 0).relative(facing);
                world.set(pos, door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER)).set(pos.above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
                assertEquals(open ? EnclosedSpace.NOT_ENCLOSED : 2, world.measure(), facing + " open=" + open);
            }
        }
    }

    @Test
    void partialBlocks()
    {
        BlockState topSlab = Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP);
        BlockState bottomSlab = topSlab.setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        assertEquals(2, new World(1, 2, 1).set(0, 2, 0, bottomSlab).measure(), "slab roof");
        assertEquals(EnclosedSpace.NOT_ENCLOSED, new World(1, 2, 1).set(1, 1, 0, bottomSlab).measure(), "slab in a wall");

        // A path going under the wall doesn't let the air out
        BlockState path = Blocks.DIRT_PATH.defaultBlockState();
        assertEquals(2, new World(1, 2, 1).set(0, -1, 0, path).set(1, -1, 0, path).set(2, -1, 0, path).measure());
        assertEquals(2, new World(1, 2, 1).set(0, 2, 0, Blocks.OAK_STAIRS.defaultBlockState()).measure());
    }

    @Test
    void water()
    {
        assertEquals(1, new World(1, 2, 1).set(0, 0, 0, Blocks.WATER.defaultBlockState()).measure());
        assertEquals(EnclosedSpace.NOT_ENCLOSED, new World(1, 2, 1).set(0, 1, 0, Blocks.WATER.defaultBlockState()).measure(), "under water");
    }
}
