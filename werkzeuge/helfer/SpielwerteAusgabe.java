import com.google.gson.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.*;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.*;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.npc.villager.VillagerTrades;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.*;
import net.minecraft.world.item.alchemy.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.FuelValues;

/**
 * Schreibt die Spielwerte, die nur im Programmcode von Minecraft stehen (Leben und Schaden der Mobs, Handel,
 * Brennstoffe, Kompost, Tränke …), als JSON für spielwissen.py.
 * Aufruf mit Minecraft 1.21.11 (Mojang-Namen) und seinen Bibliotheken im Klassenpfad: SpielwerteAusgabe code.json
 */
public class SpielwerteAusgabe {
	static Object feld(Object o, String n) throws Exception {
		for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) try { Field f = c.getDeclaredField(n); f.setAccessible(true); return f.get(o); } catch (NoSuchFieldException e) { }
		throw new NoSuchFieldException(n);
	}
	static Object statisch(Class<?> c, String n) throws Exception { Field f = c.getDeclaredField(n); f.setAccessible(true); return f.get(null); }

	static JsonElement js(Object o, int t) throws Exception {
		if (o == null) return JsonNull.INSTANCE;
		if (o instanceof Number n) return new JsonPrimitive(n);
		if (o instanceof String s) return new JsonPrimitive(s);
		if (o instanceof Boolean b) return new JsonPrimitive(b);
		if (o instanceof Item i) return new JsonPrimitive(BuiltInRegistries.ITEM.getKey(i).getPath());
		if (o instanceof ItemStack s) {
			JsonObject x = new JsonObject(); x.add("item", js(s.getItem(), 0)); x.addProperty("n", s.getCount());
			var p = s.get(DataComponents.POTION_CONTENTS); if (p != null && p.potion().isPresent()) x.addProperty("potion", p.potion().get().unwrapKey().get().identifier().getPath());
			return x;
		}
		if (o instanceof ResourceKey<?> k) return new JsonPrimitive(k.identifier().getPath());
		if (o instanceof TagKey<?> k) return new JsonPrimitive("#" + k.location().getPath());
		if (o instanceof Holder<?> h) return h.unwrapKey().isPresent() ? js(h.unwrapKey().get(), t) : js(h.value(), t);
		if (o instanceof Optional<?> p) return p.isPresent() ? js(p.get(), t) : JsonNull.INSTANCE;
		if (o instanceof MobEffectInstance m) { JsonObject x = new JsonObject(); x.add("effect", js(m.getEffect(), t)); x.addProperty("dauer", m.getDuration()); x.addProperty("stufe", m.getAmplifier()); return x; }
		if (o instanceof net.minecraft.world.item.trading.ItemCost c) { JsonObject x = new JsonObject(); x.add("item", js(c.item(), 0)); x.addProperty("n", c.count()); return x; }
		if (o instanceof Object[] a) { JsonArray l = new JsonArray(); for (Object e : a) l.add(js(e, t + 1)); return l; }
		if (o instanceof Collection<?> a) { JsonArray l = new JsonArray(); for (Object e : a) l.add(js(e, t + 1)); return l; }
		if (o instanceof Map<?, ?> m) { JsonObject x = new JsonObject(); for (var e : m.entrySet()) { JsonElement k = js(e.getKey(), t + 1); x.add(k.isJsonPrimitive() ? k.getAsString() : k.toString(), js(e.getValue(), t + 1)); } return x; }
		if (o instanceof VillagerTrades.ItemListing || o.getClass().getName().contains("PotionBrewing$Mix")) {
			JsonObject x = new JsonObject(); x.addProperty("art", o.getClass().getSimpleName());
			for (Field f : o.getClass().getDeclaredFields()) if (!Modifier.isStatic(f.getModifiers())) { f.setAccessible(true); x.add(f.getName(), js(f.get(o), t + 1)); }
			return x;
		}
		if (o instanceof net.minecraft.world.item.crafting.Ingredient i) { JsonArray l = new JsonArray(); i.items().forEach(h -> { try { l.add(js(h, 0)); } catch (Exception e) { throw new RuntimeException(e); } }); return l; }
		return new JsonPrimitive(o.toString());
	}

	public static void main(String[] a) throws Exception {
		SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
		JsonObject r = new JsonObject();
		RegistryAccess reg = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
		var rm = new net.minecraft.server.packs.resources.MultiPackResourceManager(net.minecraft.server.packs.PackType.SERVER_DATA, List.of(net.minecraft.server.packs.repository.ServerPacksSource.createVanillaPackSource()));
		net.minecraft.tags.TagLoader.loadTagsForExistingRegistries(rm, reg).forEach(Registry.PendingTags::apply);

		JsonObject items = new JsonObject();
		for (Item i : BuiltInRegistries.ITEM) {
			JsonObject x = new JsonObject(); var c = i.components();
			x.addProperty("stapel", i.getDefaultMaxStackSize());
			if (c.has(DataComponents.MAX_DAMAGE)) x.addProperty("haltbar", c.get(DataComponents.MAX_DAMAGE));
			var f = c.get(DataComponents.FOOD); if (f != null) { x.addProperty("hunger", f.nutrition()); x.addProperty("saettigung", f.saturation()); x.addProperty("immer", f.canAlwaysEat()); }
			var v = c.get(DataComponents.CONSUMABLE); if (v != null) { x.addProperty("essdauer", v.consumeSeconds()); x.addProperty("esseffekte", v.onConsumeEffects().toString()); }
			if (c.has(DataComponents.ENCHANTABLE)) x.addProperty("zauber", c.get(DataComponents.ENCHANTABLE).value());
			if (c.has(DataComponents.DAMAGE_RESISTANT)) x.addProperty("feuerfest", true);
			var m = c.get(DataComponents.ATTRIBUTE_MODIFIERS); if (m != null) for (var e : m.modifiers()) { String k = e.attribute().unwrapKey().get().identifier().getPath(); x.addProperty(k, (x.has(k) ? x.get(k).getAsDouble() : 0) + e.modifier().amount()); }
			if (c.has(DataComponents.EQUIPPABLE)) x.addProperty("platz", c.get(DataComponents.EQUIPPABLE).slot().getName());
			if (i instanceof BlockItem b) x.addProperty("block", BuiltInRegistries.BLOCK.getKey(b.getBlock()).getPath());
			if (ComposterBlock.COMPOSTABLES.containsKey(i)) x.addProperty("kompost", ComposterBlock.COMPOSTABLES.getFloat(i));
			items.add(BuiltInRegistries.ITEM.getKey(i).getPath(), x);
		}
		r.add("items", items);

		JsonObject bl = new JsonObject(); FireBlock fire = (FireBlock) Blocks.FIRE;
		var ign = (Map<Block, Integer>) feld(fire, "igniteOdds"); var burn = (Map<Block, Integer>) feld(fire, "burnOdds");
		for (Block b : BuiltInRegistries.BLOCK) {
			JsonObject x = new JsonObject(); var s = b.defaultBlockState();
			x.addProperty("haerte", b.defaultDestroyTime()); x.addProperty("spreng", b.getExplosionResistance()); x.addProperty("licht", s.getLightEmission());
			int max = 0; for (var st : b.getStateDefinition().getPossibleStates()) max = Math.max(max, st.getLightEmission()); x.addProperty("lichtMax", max);
			x.addProperty("werkzeug", s.requiresCorrectToolForDrops()); x.addProperty("rutsch", b.getFriction()); x.addProperty("schub", s.getPistonPushReaction().name());
			x.addProperty("tempo", b.getSpeedFactor());
			if (ign.containsKey(b)) { x.addProperty("entzuend", ign.get(b)); x.addProperty("brenn", burn.get(b)); }
			x.add("item", js(b.asItem(), 0));
			bl.add(BuiltInRegistries.BLOCK.getKey(b).getPath(), x);
		}
		r.add("blocks", bl);

		JsonObject mobs = new JsonObject();
		for (EntityType<?> e : BuiltInRegistries.ENTITY_TYPE) {
			JsonObject x = new JsonObject(); x.addProperty("art", e.getCategory().getName()); x.addProperty("breite", e.getWidth()); x.addProperty("hoehe", e.getHeight()); x.addProperty("feuerfest", e.fireImmune());
			if (DefaultAttributes.hasSupplier(e)) { JsonObject at = new JsonObject(); var s = DefaultAttributes.getSupplier((EntityType<? extends LivingEntity>) e);
				for (var k : (Iterable<Holder<Attribute>>) BuiltInRegistries.ATTRIBUTE.listElements().map(h -> (Holder<Attribute>) h)::iterator) if (s.hasAttribute(k)) at.addProperty(k.unwrapKey().get().identifier().getPath(), s.getBaseValue(k));
				x.add("attr", at); }
			mobs.add(BuiltInRegistries.ENTITY_TYPE.getKey(e).getPath(), x);
		}
		r.add("mobs", mobs);

		JsonObject fuel = new JsonObject(); FuelValues fv = FuelValues.vanillaBurnTimes(reg, FeatureFlags.VANILLA_SET);
		JsonObject pot = new JsonObject(); for (Potion p : BuiltInRegistries.POTION) pot.add(BuiltInRegistries.POTION.getKey(p).getPath(), js(p.getEffects(), 0)); r.add("potions", pot);
		PotionBrewing pb = PotionBrewing.bootstrap(FeatureFlags.VANILLA_SET); r.add("brauen", js(feld(pb, "potionMixes"), 0)); r.add("behaelter", js(feld(pb, "containerMixes"), 0));
		r.add("handel", js(VillagerTrades.TRADES, 0));
		JsonArray w = new JsonArray(); for (var p : VillagerTrades.WANDERING_TRADER_TRADES) { JsonObject x = new JsonObject(); x.addProperty("n", (Number) p.getRight()); x.add("l", js(p.getLeft(), 0)); w.add(x); } r.add("wanderer", w);
		for (Item i : fv.fuelItems()) fuel.addProperty(BuiltInRegistries.ITEM.getKey(i).getPath(), fv.burnDuration(new ItemStack(i))); r.add("brennstoff", fuel);
		Files.writeString(Path.of(a[0]), new Gson().toJson(r));
		System.out.println("fertig " + Files.size(Path.of(a[0]))); System.exit(0);
	}
}
