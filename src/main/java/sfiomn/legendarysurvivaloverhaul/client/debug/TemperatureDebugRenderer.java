package sfiomn.legendarysurvivaloverhaul.client.debug;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.debug.DebugRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import sfiomn.legendarysurvivaloverhaul.LegendarySurvivalOverhaul;
import sfiomn.legendarysurvivaloverhaul.common.temperature.debug.DebugMarker;
import sfiomn.legendarysurvivaloverhaul.common.temperature.debug.TemperatureDebugMode;
import sfiomn.legendarysurvivaloverhaul.network.packets.TemperatureDebugViewPacket;

import java.util.Locale;
import java.util.OptionalDouble;

/**
 * Draws the views of the "/temperature debug" command in the world. Outlines and labels are visible through the blocks.
 */
@Mod.EventBusSubscriber(modid = LegendarySurvivalOverhaul.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class TemperatureDebugRenderer
{
    // Created when first drawn: this class is loaded with the mod, before the renderer is ready. Extends the class with the protected states
    private static final class Types extends RenderStateShard
    {
        static final RenderType SEE_THROUGH_LINES = RenderType.create(
                LegendarySurvivalOverhaul.MOD_ID + "_debug_lines",
                DefaultVertexFormat.POSITION_COLOR_NORMAL,
                VertexFormat.Mode.LINES,
                1536,
                false,
                false,
                RenderType.CompositeState.builder()
                        .setShaderState(RENDERTYPE_LINES_SHADER)
                        .setLineState(new LineStateShard(OptionalDouble.empty()))
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setDepthTestState(NO_DEPTH_TEST)
                        .setWriteMaskState(COLOR_WRITE)
                        .setCullState(NO_CULL)
                        .createCompositeState(false));

        private Types()
        {
            super("", () -> {}, () -> {});
        }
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

        // The camera rotation is in both the model view matrix and the pose stack at this stage, only keep the one of the pose stack
        PoseStack modelView = RenderSystem.getModelViewStack();
        modelView.pushPose();
        modelView.setIdentity();
        RenderSystem.applyModelViewMatrix();
        renderViews(minecraft, event.getPoseStack(), event.getCamera().getPosition());
        modelView.popPose();
        RenderSystem.applyModelViewMatrix();
    }

    private static void renderViews(Minecraft minecraft, PoseStack poseStack, Vec3 camera)
    {
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        TemperatureDebugViewPacket sources = TemperatureDebugState.getView(TemperatureDebugMode.SOURCES);
        TemperatureDebugViewPacket system = TemperatureDebugState.getView(TemperatureDebugMode.SYSTEM);
        TemperatureDebugViewPacket heatmap = TemperatureDebugState.getView(TemperatureDebugMode.HEATMAP);
        TemperatureDebugViewPacket springs = TemperatureDebugState.getView(TemperatureDebugMode.SPRINGS);

        // One render type at a time, the buffer source draws the previous one when it changes
        if (heatmap != null)
            renderHeatmap(minecraft.level, poseStack, buffers.getBuffer(RenderType.debugQuads()), heatmap, camera);

        VertexConsumer lines = buffers.getBuffer(Types.SEE_THROUGH_LINES);
        if (sources != null)
            renderSources(poseStack, lines, sources, camera, minecraft.hitResult);
        if (system != null)
        {
            if (system.indexed())
                renderSections(poseStack, lines, system, camera);
            else
                renderSpread(poseStack, lines, system, camera);
        }
        if (springs != null)
            renderSprings(poseStack, lines, springs, camera);
        buffers.endBatch(Types.SEE_THROUGH_LINES);

        if (heatmap != null)
            renderTemperatureLabels(minecraft.level, poseStack, buffers, heatmap, camera, HEATMAP_LABEL_DISTANCE, true);
        if (sources != null)
            renderTemperatureLabels(minecraft.level, poseStack, buffers, sources, camera, SOURCE_LABEL_DISTANCE, false);
        if (system != null && system.indexed())
            renderSectionLabels(poseStack, buffers, system);
        if (springs != null)
            renderSpringLabels(poseStack, buffers, springs, camera);
        buffers.endBatch();
    }

    /**
     * Boxes are relative to the first corner of their block.
     */
    private static void push(PoseStack poseStack, BlockPos pos, Vec3 camera)
    {
        poseStack.pushPose();
        poseStack.translate(pos.getX() - camera.x, pos.getY() - camera.y, pos.getZ() - camera.z);
    }

    private static void box(PoseStack poseStack, VertexConsumer lines, BlockPos pos, AABB box, Vec3 camera, float red, float green, float blue, float alpha)
    {
        push(poseStack, pos, camera);
        LevelRenderer.renderLineBox(poseStack, lines, box, red, green, blue, alpha);
        poseStack.popPose();
    }

    private static void renderSources(PoseStack poseStack, VertexConsumer lines, TemperatureDebugViewPacket view, Vec3 camera, HitResult hitResult)
    {
        long lookedAt = hitResult instanceof BlockHitResult blockHit && hitResult.getType() == HitResult.Type.BLOCK ? blockHit.getBlockPos().asLong() : Long.MIN_VALUE;
        for (DebugMarker marker : view.markers())
        {
            boolean hot = marker.value() > 0;
            BlockPos pos = BlockPos.of(marker.pos());
            box(poseStack, lines, pos, BLOCK.deflate(0.02), camera, hot ? 1.0f : 0.3f, hot ? 0.3f : 0.6f, hot ? 0.1f : 1.0f, marker.active() ? 1.0f : 0.3f);
            // Area of the source, only for the one looked at
            if (view.indexed() && marker.pos() == lookedAt)
                box(poseStack, lines, pos, BLOCK.inflate(marker.detail()), camera, 1.0f, 1.0f, 0.3f, 1.0f);
        }
    }

    private static void renderSections(PoseStack poseStack, VertexConsumer lines, TemperatureDebugViewPacket view, Vec3 camera)
    {
        for (DebugMarker marker : view.markers())
        {
            boolean dense = marker.active();
            // Slightly smaller so the sides shared by two sections stay readable
            box(poseStack, lines, BlockPos.of(marker.pos()), SECTION.deflate(0.1), camera, dense ? 1.0f : 0.3f, dense ? 0.6f : 1.0f, dense ? 0.1f : 0.3f, 0.9f);
        }
    }

    private static void renderSpread(PoseStack poseStack, VertexConsumer lines, TemperatureDebugViewPacket view, Vec3 camera)
    {
        for (DebugMarker marker : view.markers())
            box(poseStack, lines, BlockPos.of(marker.pos()), BLOCK.deflate(0.42), camera, 1.0f - marker.value(), marker.value(), 0.1f, 0.8f);
    }

    private static void renderSprings(PoseStack poseStack, VertexConsumer lines, TemperatureDebugViewPacket view, Vec3 camera)
    {
        for (DebugMarker marker : view.markers())
        {
            BlockPos place = BlockPos.of(marker.pos());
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
    private static void renderSpringLabels(PoseStack poseStack, MultiBufferSource buffers, TemperatureDebugViewPacket view, Vec3 camera)
    {
        for (DebugMarker marker : view.markers())
        {
            Vec3 center = BlockPos.of(marker.pos()).getCenter();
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

    private static void renderHeatmap(Level level, PoseStack poseStack, VertexConsumer quads, TemperatureDebugViewPacket view, Vec3 camera)
    {
        for (DebugMarker marker : view.markers())
        {
            BlockPos pos = BlockPos.of(marker.pos());
            float strength = Mth.clamp(Math.abs(marker.value()) / FULL_COLOR_TEMPERATURE, 0.0f, 1.0f);
            float red = marker.value() > 0 ? 1.0f : 1.0f - strength;
            float green = 1.0f - strength;
            float blue = marker.value() < 0 ? 1.0f : 1.0f - strength;

            push(poseStack, pos, camera);
            Matrix4f pose = poseStack.last().pose();
            float y = (float) (groundHeight(level, pos) - pos.getY() + 0.02);
            quads.vertex(pose, 0.05f, y, 0.05f).color(red, green, blue, 0.45f).endVertex();
            quads.vertex(pose, 0.05f, y, 0.95f).color(red, green, blue, 0.45f).endVertex();
            quads.vertex(pose, 0.95f, y, 0.95f).color(red, green, blue, 0.45f).endVertex();
            quads.vertex(pose, 0.95f, y, 0.05f).color(red, green, blue, 0.45f).endVertex();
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

    private static void renderTemperatureLabels(Level level, PoseStack poseStack, MultiBufferSource buffers, TemperatureDebugViewPacket view, Vec3 camera,
                                                double maxDistance, boolean onGround)
    {
        for (DebugMarker marker : view.markers())
        {
            BlockPos pos = BlockPos.of(marker.pos());
            Vec3 center = pos.getCenter();
            if (center.distanceToSqr(camera) > maxDistance * maxDistance)
                continue;
            double y = onGround ? groundHeight(level, pos) + 0.2 : center.y;
            label(poseStack, buffers, String.format(Locale.ROOT, "%+.1f", marker.value()), new Vec3(center.x, y, center.z), 0.015f);
        }
    }

    private static void renderSectionLabels(PoseStack poseStack, MultiBufferSource buffers, TemperatureDebugViewPacket view)
    {
        for (DebugMarker marker : view.markers())
        {
            BlockPos pos = BlockPos.of(marker.pos());
            label(poseStack, buffers, marker.detail() + (marker.detail() == 1 ? " source" : " sources"),
                    Vec3.atLowerCornerOf(pos).add(SECTION.getCenter()), 0.06f);
        }
    }

    private static void label(PoseStack poseStack, MultiBufferSource buffers, String text, Vec3 point, float scale)
    {
        DebugRenderer.renderFloatingText(poseStack, buffers, text, point.x, point.y, point.z, WHITE, scale, true, 0.0f, true);
    }
}
