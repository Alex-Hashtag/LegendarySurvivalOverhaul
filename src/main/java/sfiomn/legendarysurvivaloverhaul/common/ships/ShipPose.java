package sfiomn.legendarysurvivaloverhaul.common.ships;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Where a ship is at a given time. A ship is a structure made of blocks, moving and turning freely (Sable, Create Aeronautics).
 * Its blocks are stored far away in the same level, at fixed positions: the ship's own grid. Entities aboard stay at their real
 * position in the world. This converts between both.
 */
public final class ShipPose
{
    // world = toWorld * (ship - pivot) + position, matrices by rows
    private final double[] toWorld;
    private final double[] toShip;
    private final Vec3 pivot;
    private final Vec3 position;
    private final AABB bounds;

    /**
     * @param axisX,axisY,axisZ                      directions in the world of the axes of the ship's grid
     * @param inverseX,inverseY,inverseZ             directions in the ship's grid of the axes of the world
     * @param pivot                                  point of the ship's grid which is at the position in the world
     * @param bounds                                 box around the whole ship in the world
     */
    public ShipPose(Vec3 axisX, Vec3 axisY, Vec3 axisZ, Vec3 inverseX, Vec3 inverseY, Vec3 inverseZ, Vec3 pivot, Vec3 position, AABB bounds)
    {
        this.toWorld = matrix(axisX, axisY, axisZ);
        this.toShip = matrix(inverseX, inverseY, inverseZ);
        this.pivot = pivot;
        this.position = position;
        this.bounds = bounds;
    }

    private static double[] matrix(Vec3 x, Vec3 y, Vec3 z)
    {
        return new double[]{x.x, y.x, z.x, x.y, y.y, z.y, x.z, y.z, z.z};
    }

    private static Vec3 transform(double[] matrix, Vec3 point, Vec3 from, Vec3 to)
    {
        double x = point.x - from.x, y = point.y - from.y, z = point.z - from.z;
        return new Vec3(matrix[0] * x + matrix[1] * y + matrix[2] * z + to.x,
                matrix[3] * x + matrix[4] * y + matrix[5] * z + to.y,
                matrix[6] * x + matrix[7] * y + matrix[8] * z + to.z);
    }

    public Vec3 toWorld(Vec3 shipPoint)
    {
        return transform(toWorld, shipPoint, pivot, position);
    }

    public Vec3 toShip(Vec3 worldPoint)
    {
        return transform(toShip, worldPoint, position, pivot);
    }

    /** @return the rotation and scale of the ship, to draw something attached to it */
    public Matrix4f rotation()
    {
        return new Matrix4f((float) toWorld[0], (float) toWorld[3], (float) toWorld[6], 0.0f,
                (float) toWorld[1], (float) toWorld[4], (float) toWorld[7], 0.0f,
                (float) toWorld[2], (float) toWorld[5], (float) toWorld[8], 0.0f,
                0.0f, 0.0f, 0.0f, 1.0f);
    }

    /** @return the block of the ship's grid at a point of the world */
    public BlockPos blockAt(Vec3 worldPoint)
    {
        return BlockPos.containing(toShip(worldPoint));
    }

    /** @return whether both are the same ship: their grids never overlap */
    public boolean isSameAs(ShipPose other)
    {
        return pivot.equals(other.pivot);
    }

    public AABB bounds()
    {
        return bounds;
    }
}
