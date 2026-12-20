package sfiomn.legendarysurvivaloverhaul.client.debug;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.debug.DebugRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import sfiomn.legendarysurvivaloverhaul.LegendarySurvivalOverhaul;
import sfiomn.legendarysurvivaloverhaul.common.ships.ShipPose;
import sfiomn.legendarysurvivaloverhaul.common.ships.Ships;
import sfiomn.legendarysurvivaloverhaul.common.temperature.debug.DebugMarker;
import sfiomn.legendarysurvivaloverhaul.common.temperature.debug.TemperatureDebugMode;
import sfiomn.legendarysurvivaloverhaul.network.payloads.TemperatureDebugViewPayload;

import java.util.Locale;
import java.util.Optional;
import java.util.OptionalDouble;

/**
 * Draws the views of the "/temperature debug" command in the world. Outlines and labels are visible through the blocks.
 */
@EventBusSubscriber(modid = LegendarySurvivalOverhaul.MOD_ID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
public final class TemperatureDebugRenderer
{
    // Created when first drawn: this class is loaded with the mod, before the renderer is ready
    private static final class Types
    {
        static final RenderType SEE_THROUGH_LINES = RenderType.create(
                LegendarySurvivalOverhaul.MOD_ID + "_debug_lines",
                DefaultVertexFormat.POSITION_COLOR_NORMAL,
                VertexFormat.Mode.LINES,
                1536,
                RenderType.CompositeState.builder()
                        .setShaderState(RenderStateShard.RENDERTYPE_LINES_SHADER)
                        .setLineState(new RenderStateShard.LineStateShard(OptionalDouble.empty()))
                        .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                        .setDepthTestState(RenderStateShard.NO_DEPTH_TEST)
                        .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                        .setCullState(RenderStateShard.NO_CULL)
                        .createCompositeState(false));
    }

    // Block temperature drawn with the strongest color
    private static final float FULL_COLOR_TEMPERATURE = 10.0f;
    private static final double SOURCE_LABEL_DISTANCE = 12.0;
    private static final double HEATMAP_LABEL_DISTANCE = 6.0;
    private static final double SPRING_LABEL_DISTANCE = 24.0;
    private static final int WHITE = 0xFFFFFFFF;
    // Relative to the position of the marker
    private static final AABB BLOCK = new AABB(0.0, 0.0, 0.0, 1.0, 1.0, 1.0);
    private static final AABB SPRING_WATER = new AABB(0.08, 0.86, 0.08, 0.92, 0.9, 0.92);
    private static final AABB SECTION = new AABB(0.0, 0.0, 0.0, 16.0, 16.0, 16.0);

    private TemperatureDebugRenderer()
    {
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event)
    {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_WEATHER || !TemperatureDebugState.hasViews())
            return;

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null)
            return;

        Vec3 camera = event.getCamera().getPosition();
        Places places = new Places(minecraft.level, event.getPartialTick().getGameTimeDeltaPartialTick(false));
        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        TemperatureDebugViewPayload sources = TemperatureDebugState.getView(TemperatureDebugMode.SOURCES);
        TemperatureDebugViewPayload system = TemperatureDebugState.getView(TemperatureDebugMode.SYSTEM);
        TemperatureDebugViewPayload heatmap = TemperatureDebugState.getView(TemperatureDebugMode.HEATMAP);
        TemperatureDebugViewPayload springs = TemperatureDebugState.getView(TemperatureDebugMode.SPRINGS);

        // One render type at a time, the buffer source draws the previous one when it changes
        if (heatmap != null)
            renderHeatmap(places, minecraft.level, poseStack, buffers.getBuffer(RenderType.debugQuads()), heatmap, camera);

        VertexConsumer lines = buffers.getBuffer(Types.SEE_THROUGH_LINES);
        if (sources != null)
            renderSources(places, poseStack, lines, sources, camera, minecraft.hitResult);
        if (system != null)
        {
            if (system.indexed())
                renderSections(places, poseStack, lines, system, camera);
            else
                renderSpread(places, poseStack, lines, system, camera);
        }
        if (springs != null)
            renderSprings(places, poseStack, lines, springs, camera);
        buffers.endBatch(Types.SEE_THROUGH_LINES);

        if (heatmap != null)
            renderTemperatureLabels(places, minecraft.level, poseStack, buffers, heatmap, camera, HEATMAP_LABEL_DISTANCE, true);
        if (sources != null)
            renderTemperatureLabels(places, minecraft.level, poseStack, buffers, sources, camera, SOURCE_LABEL_DISTANCE, false);
        if (system != null && system.indexed())
            renderSectionLabels(places, poseStack, buffers, system);
        if (springs != null)
            renderSpringLabels(places, poseStack, buffers, springs, camera);
        buffers.endBatch();
    }

    /**
     * Where a marker is drawn: the world, or the ship its position is a part of. Boxes are relative to the first corner of its block, as
     * the grids of the ships are too far away for the precision of the renderer.
     */
    private record Place(BlockPos pos, @Nullable ShipPose ship)
    {
        Vec3 toWorld(Vec3 point)
        {
            return ship == null ? point : ship.toWorld(point);
        }

        void push(PoseStack poseStack, Vec3 camera)
        {
            Vec3 origin = toWorld(Vec3.atLowerCornerOf(pos)).subtract(camera);
            poseStack.pushPose();
            poseStack.translate(origin.x, origin.y, origin.z);
            if (ship != null)
                poseStack.mulPose(ship.rotation());
        }
    }

    /** The ships are looked for once per chunk and frame. */
    private static final class Places
    {
        private final Level level;
        private final float partialTick;
        private final Long2ObjectOpenHashMap<Optional<ShipPose>> shipByChunk = new Long2ObjectOpenHashMap<>();

        Places(Level level, float partialTick)
        {
            this.level = level;
            this.partialTick = partialTick;
        }

        Place of(DebugMarker marker)
        {
            BlockPos pos = BlockPos.of(marker.pos());
            if (!Ships.isLoaded())
                return new Place(pos, null);
            return new Place(pos, shipByChunk.computeIfAbsent(ChunkPos.asLong(pos), key -> Optional.ofNullable(Ships.renderedOwnerOf(level, pos, partialTick))).orElse(null));
        }
    }

    private static void box(PoseStack poseStack, VertexConsumer lines, Place place, AABB box, Vec3 camera, float red, float green, float blue, float alpha)
    {
        place.push(poseStack, camera);
        LevelRenderer.renderLineBox(poseStack, lines, box, red, green, blue, alpha);
        poseStack.popPose();
    }

    private static void renderSources(Places places, PoseStack poseStack, VertexConsumer lines, TemperatureDebugViewPayload view, Vec3 camera, HitResult hitResult)
    {
        long lookedAt = hitResult instanceof BlockHitResult blockHit && hitResult.getType() == HitResult.Type.BLOCK ? blockHit.getBlockPos().asLong() : Long.MIN_VALUE;
        for (DebugMarker marker : view.markers())
        {
            boolean hot = marker.value() > 0;
            Place place = places.of(marker);
            box(poseStack, lines, place, BLOCK.deflate(0.02), camera, hot ? 1.0f : 0.3f, hot ? 0.3f : 0.6f, hot ? 0.1f : 1.0f, marker.active() ? 1.0f : 0.3f);
            // Area of the source, only for the one looked at
            if (view.indexed() && marker.pos() == lookedAt)
                box(poseStack, lines, place, BLOCK.inflate(marker.detail()), camera, 1.0f, 1.0f, 0.3f, 1.0f);
        }
    }

    private static void renderSections(Places places, PoseStack poseStack, VertexConsumer lines, TemperatureDebugViewPayload view, Vec3 camera)
    {
        for (DebugMarker marker : view.markers())
        {
            boolean dense = marker.active();
            // Slightly smaller so the sides shared by two sections stay readable
            box(poseStack, lines, places.of(marker), SECTION.deflate(0.1), camera, dense ? 1.0f : 0.3f, dense ? 0.6f : 1.0f, dense ? 0.1f : 0.3f, 0.9f);
        }
    }

    private static void renderSpread(Places places, PoseStack poseStack, VertexConsumer lines, TemperatureDebugViewPayload view, Vec3 camera)
    {
        for (DebugMarker marker : view.markers())
            box(poseStack, lines, places.of(marker), BLOCK.deflate(0.42), camera, 1.0f - marker.value(), marker.value(), 0.1f, 0.8f);
    }

    private static void renderSprings(Places places, PoseStack poseStack, VertexConsumer lines, TemperatureDebugViewPayload view, Vec3 camera)
    {
        for (DebugMarker marker : view.markers())
        {
            Place place = places.of(marker);
            if (marker.active())
            {
                // Hot stone, grey while its spring isn't searched
                boolean pending = marker.detail() < 0;
                box(poseStack, lines, place, BLOCK.deflate(0.02), camera, pending ? 0.6f : 1.0f, 0.6f, pending ? 0.6f : 0.1f, 1.0f);
            } else
            {
                // Top of the water: a flat frame, white when it steams
                boolean steams = marker.detail() == 1;
                boolean heated = marker.value() > 0.0f;
                box(poseStack, lines, place, SPRING_WATER, camera, steams || heated ? 1.0f : 0.3f, steams ? 1.0f : heated ? 0.4f : 0.6f, steams || !heated ? 1.0f : 0.3f, 0.7f);
            }
        }
    }

    /** The heat of a spring and its size on its stones, the temperature on the water close to the camera. */
    private static void renderSpringLabels(Places places, PoseStack poseStack, MultiBufferSource buffers, TemperatureDebugViewPayload view, Vec3 camera)
    {
        for (DebugMarker marker : view.markers())
        {
            Place place = places.of(marker);
            Vec3 center = place.toWorld(place.pos().getCenter());
            double distance = center.distanceToSqr(camera);
            if (marker.active())
            {
                if (distance > SPRING_LABEL_DISTANCE * SPRING_LABEL_DISTANCE)
                    continue;
                String text = marker.detail() < 0 ? "not searched yet"
                        : String.format(Locale.ROOT, "%+.1f, %d %s", marker.value(), marker.detail(), marker.detail() == 1 ? "block" : "blocks");
                label(poseStack, buffers, text, center.add(0.0, 0.8, 0.0), 0.02f);
            } else if (distance <= HEATMAP_LABEL_DISTANCE * HEATMAP_LABEL_DISTANCE)
            {
                label(poseStack, buffers, String.format(Locale.ROOT, "%+.1f", marker.value()), center.add(0.0, 0.6, 0.0), 0.015f);
            }
        }
    }

    private static void renderHeatmap(Places places, Level level, PoseStack poseStack, VertexConsumer quads, TemperatureDebugViewPayload view, Vec3 camera)
    {
        for (DebugMarker marker : view.markers())
        {
            Place place = places.of(marker);
            float strength = Mth.clamp(Math.abs(marker.value()) / FULL_COLOR_TEMPERATURE, 0.0f, 1.0f);
            float red = marker.value() > 0 ? 1.0f : 1.0f - strength;
            float green = 1.0f - strength;
            float blue = marker.value() < 0 ? 1.0f : 1.0f - strength;

            place.push(poseStack, camera);
            Matrix4f pose = poseStack.last().pose();
            float y = (float) (groundHeight(level, place.pos()) - place.pos().getY() + 0.02);
            quads.addVertex(pose, 0.05f, y, 0.05f).setColor(red, green, blue, 0.45f);
            quads.addVertex(pose, 0.05f, y, 0.95f).setColor(red, green, blue, 0.45f);
            quads.addVertex(pose, 0.95f, y, 0.95f).setColor(red, green, blue, 0.45f);
            quads.addVertex(pose, 0.95f, y, 0.05f).setColor(red, green, blue, 0.45f);
            poseStack.popPose();
        }
    }

    /**
     * Top of the block below a position, which can be lower (slab) or higher (fence) than the position.
     */
    private static double groundHeight(Level level, BlockPos pos)
    {
        BlockPos below = pos.below();
        VoxelShape shape = level.getBlockState(below).getCollisionShape(level, below);
        return shape.isEmpty() ? pos.getY() : below.getY() + shape.max(Direction.Axis.Y);
    }

    private static void renderTemperatureLabels(Places places, Level level, PoseStack poseStack, MultiBufferSource buffers, TemperatureDebugViewPayload view, Vec3 camera,
                                                double maxDistance, boolean onGround)
    {
        for (DebugMarker marker : view.markers())
        {
            Place place = places.of(marker);
            Vec3 center = place.pos().getCenter();
            if (place.toWorld(center).distanceToSqr(camera) > maxDistance * maxDistance)
                continue;
            double y = onGround ? groundHeight(level, place.pos()) + 0.2 : center.y;
            label(poseStack, buffers, String.format(Locale.ROOT, "%+.1f", marker.value()), place.toWorld(new Vec3(center.x, y, center.z)), 0.015f);
        }
    }

    private static void renderSectionLabels(Places places, PoseStack poseStack, MultiBufferSource buffers, TemperatureDebugViewPayload view)
    {
        for (DebugMarker marker : view.markers())
        {
            Place place = places.of(marker);
            label(poseStack, buffers, marker.detail() + (marker.detail() == 1 ? " source" : " sources"),
                    place.toWorld(Vec3.atLowerCornerOf(place.pos()).add(SECTION.getCenter())), 0.06f);
        }
    }

    private static void label(PoseStack poseStack, MultiBufferSource buffers, String text, Vec3 point, float scale)
    {
        DebugRenderer.renderFloatingText(poseStack, buffers, text, point.x, point.y, point.z, WHITE, scale, true, 0.0f, true);
    }
}
