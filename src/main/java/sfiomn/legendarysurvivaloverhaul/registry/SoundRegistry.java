package sfiomn.legendarysurvivaloverhaul.registry;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import sfiomn.legendarysurvivaloverhaul.LegendarySurvivalOverhaul;

public class SoundRegistry
{
	public static final DeferredRegister<SoundEvent> SOUND_EVENTS =
			DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, LegendarySurvivalOverhaul.MOD_ID);

	public static final RegistryObject<SoundEvent> HEAT_STROKE_EARLY = registerSoundEvent("heat_stroke_early");
	public static final RegistryObject<SoundEvent> HEAT_STROKE = registerSoundEvent("heat_stroke");
	public static final RegistryObject<SoundEvent> PANTING = registerSoundEvent("panting");
	public static final RegistryObject<SoundEvent> FROSTBITE_EARLY = registerSoundEvent("frostbite_early");
	public static final RegistryObject<SoundEvent> FROSTBITE = registerSoundEvent("frostbite");
	public static final RegistryObject<SoundEvent> SHIVERING = registerSoundEvent("shivering");
	public static final RegistryObject<SoundEvent> SEWING_TABLE = registerSoundEvent("sewing_table");
	public static final RegistryObject<SoundEvent> COOLER_BLOCK = registerSoundEvent("cooler_block");

	public static final RegistryObject<SoundEvent> SELF_WATERING = registerSoundEvent("self_watering");

	public static final RegistryObject<SoundEvent> HEADSHOT = registerSoundEvent("headshot");
	public static final RegistryObject<SoundEvent> HEAL_BODY_PART = registerSoundEvent("heal_body_part");

	// Limb penalties. PLACEHOLDERS: sounds.json points them to existing sounds until the real ones are made
	public static final RegistryObject<SoundEvent> LIMB_EAR_RINGING = registerSoundEvent("limb_ear_ringing");
	public static final RegistryObject<SoundEvent> LIMB_HEARTBEAT_FAST = registerSoundEvent("limb_heartbeat_fast");
	public static final RegistryObject<SoundEvent> LIMB_HEARTBEAT = registerSoundEvent("limb_heartbeat");
	public static final RegistryObject<SoundEvent> LIMB_SHORT_BREATH = registerSoundEvent("limb_short_breath");

	public static final RegistryObject<SoundEvent> HEART_CONTAINER = registerSoundEvent("heart_container");

	private static RegistryObject<SoundEvent> registerSoundEvent(String name) {
		return SOUND_EVENTS.register(name, () -> SoundEvent.createVariableRangeEvent(
				new ResourceLocation(LegendarySurvivalOverhaul.MOD_ID, name)
		));
	}
	public static void register(IEventBus eventBus) {
		SOUND_EVENTS.register(eventBus);
	}
}
