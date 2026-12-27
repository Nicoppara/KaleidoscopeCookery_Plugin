package com.dirges.kaleidoscope.runtime.effect;

import net.kaleidoscope.lib.api.effect.CustomEffectService;

import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.plugin.config.ConfigConstants;
import net.momirealms.craftengine.core.plugin.context.*;
import net.momirealms.craftengine.core.plugin.context.function.*;
import net.momirealms.craftengine.core.plugin.context.number.NumberProvider;
import net.momirealms.craftengine.core.plugin.context.parameter.DirectContextParameters;
import net.momirealms.craftengine.core.plugin.context.selector.PlayerSelector;
import net.momirealms.craftengine.core.registry.*;
import net.momirealms.craftengine.core.util.*;
import org.bukkit.entity.Player;
import org.bukkit.entity.LivingEntity;
import org.bukkit.Bukkit;
import java.util.*;

/** CE function factories also provide a shared ABI between the independent addon JARs. */
public final class CEEffectFunctions {
    private CEEffectFunctions() { }
    private static CustomEffectService service(String id) {
        var service = Bukkit.getServicesManager().load(CustomEffectService.class);
        return service != null && service.registered(id) ? service : null;
    }

    static boolean dispatchApply(String owner,LivingEntity actor,String id,int ticks,int amplifier) {
        var service = service(id);
        if (service != null) return service.apply(actor, id, ticks, amplifier);
        return net.kaleidoscope.lib.api.runtime.ModulePlugin.find(owner) instanceof com.dirges.kaleidoscope.runtime.plugin.AddonPlugin plugin
                && plugin.applyCustomEffect(actor,id,ticks,amplifier);
    }
    static boolean dispatchHas(String owner,LivingEntity actor,String id) {
        var service = service(id);
        if (service != null) return service.has(actor, id);
        return net.kaleidoscope.lib.api.runtime.ModulePlugin.find(owner) instanceof com.dirges.kaleidoscope.runtime.plugin.AddonPlugin plugin
                && plugin.hasCustomEffect(actor,id);
    }
    public static boolean registered(String id) { return BuiltInRegistries.COMMON_FUNCTION_TYPE.getValue(Key.of(id)) != null; }
    static boolean ownedBy(String id,String owner) {
        var type=BuiltInRegistries.COMMON_FUNCTION_TYPE.getValue(Key.of(id));
        return type!=null && type.factory() instanceof Factory factory && owner.equals(factory.owner);
    }

    @SuppressWarnings("unchecked")
    public static void register(LivingEffects effects) {
        // Registry factories outlive their owner jar; resolve their addon classes while that jar is open.
        String owner=effects.plugin.getName();
        for (String id : effects.supportedIds()) {
            if (registered(id)) continue;
            Key key = Key.of(id);
            CommonFunctionType<Apply> type = new CommonFunctionType<>(key, new Factory(owner, id));
            ((WritableRegistry<CommonFunctionType<? extends Function<Context>>>) BuiltInRegistries.COMMON_FUNCTION_TYPE)
                    .register(ResourceKey.create(Registries.COMMON_FUNCTION_TYPE.location(), key), type);
            CommonConditions.register(key, section -> new Has(owner,id));
        }
    }

    public static boolean active(LivingEntity player, String id) {
        var service = service(id);
        if (service != null) return service.has(player, id);
        CommonConditionType<?> type = BuiltInRegistries.COMMON_CONDITION_TYPE.getValue(Key.of(id));
        return type != null && type.factory().create(ConfigSection.ofRoot(Map.of()))
                .test(context(player));
    }

    public static boolean apply(LivingEntity player, EffectProfiles.Effect effect) {
        var service = service(effect.id());
        if (service != null) {
            service.apply(player, effect.id(), effect.ticks(), effect.amplifier());
            return true;
        }
        CommonFunctionType<?> type = BuiltInRegistries.COMMON_FUNCTION_TYPE.getValue(Key.of(effect.id()));
        if (type == null) return false;
        Function<Context> function = type.factory().create(ConfigSection.ofRoot(Map.of("duration", effect.ticks(), "amplifier", effect.amplifier())));
        function.run(context(player));
        return true;
    }

    private static Context context(LivingEntity entity) {
        return entity instanceof Player player ? PlayerOptionalContext.of(BukkitAdaptor.adapt(player))
                : SimpleContext.of(ContextHolder.builder(DirectContextParameters.ENTITY, BukkitAdaptor.adapt(entity)).build());
    }

    private static final class Apply extends AbstractConditionalFunction<Context> {
        private final String owner;
        private final String id;
        private final NumberProvider duration;
        private final NumberProvider amplifier;
        private final PlayerSelector<Context> selector;
        Apply(List<Condition<Context>> conditions, String owner, String id, NumberProvider duration, NumberProvider amplifier, PlayerSelector<Context> selector) {
            super(conditions);
            this.owner = owner; this.id = id; this.duration = duration; this.amplifier = amplifier; this.selector = selector;
        }
        @Override protected void runInternal(Context context) {
            int ticks = duration.getInt(context), level = amplifier.getInt(context);
            if (selector == null) DirectContextParameters.getOptionalLivingEntity(context).ifPresent(target ->
                    dispatchApply(owner,(LivingEntity) target.platformEntity(), id, ticks, level));
            else for (net.momirealms.craftengine.core.entity.player.Player target : selector.get(context)) {
                dispatchApply(owner,(Player) target.platformPlayer(), id, ticks, level);
            }
        }
    }
    private static final class Has implements Condition<Context>{
        private final String owner,id;
        Has(String owner,String id){this.owner=owner;this.id=id;}
        @Override public boolean test(Context context){return DirectContextParameters.getOptionalLivingEntity(context).map(target->dispatchHas(owner,(LivingEntity)target.platformEntity(),id)).orElse(false);}
    }

    public static final class Factory extends AbstractConditionalFunction.AbstractFactory<Context, Apply> {
        private final String owner;
        private final String id;
        Factory(String owner, String id) { super(CommonConditions::fromConfig); this.owner = owner; this.id = id; }
        public String effectOwner(){return owner;}
        public Apply create(ConfigSection section) {
            return new Apply(getPredicates(section), owner, id, section.getNumber("duration", ConfigConstants.CONSTANT_TWENTY),
                    section.getNumber("amplifier", ConfigConstants.CONSTANT_ZERO), getPlayerSelector(section));
        }
    }
}
