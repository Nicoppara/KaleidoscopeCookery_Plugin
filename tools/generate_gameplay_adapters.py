"""Expand explicit native version sources; never inspect server classes at runtime."""
from prepare_nms_dependencies import VERSIONS, ROOT

template=(ROOT / "compat/gameplay/Adapter.java.template").read_text("utf8")
for revision, version in VERSIONS.items():
    old=revision.startswith("v1_21")
    modern=revision in ("v26_2_R1", "v26_3")
    values={"REVISION":revision,"CRAFT_SUFFIX":"."+revision if old else "",
            "VIEW_ROTATION": "absoluteYaw, absolutePitch" if revision in ("v1_21_R2", "v1_21_R3", "v1_21_R4", "v1_21_R5") else "deltaYaw, true, deltaPitch, true",
            "FORTRESS_STARTS":"region.getLevel().structureManager().forWorldGenRegion(region).startsForStructure(chunkX,chunkZ,nativeStructure)" if revision=='v26_3' else "region.getLevel().structureManager().forWorldGenRegion(region).startsForStructure(new net.minecraft.world.level.ChunkPos(chunkX,chunkZ),candidate->candidate==nativeStructure)",
            "CONFIGURED_FEATURE_REGISTRY":"net.minecraft.core.registries.Registries.FEATURE" if revision=='v26_3' else "net.minecraft.core.registries.Registries.CONFIGURED_FEATURE",
            "REGISTRY_GET":"getValue",
            "IDENTIFIER":"net.minecraft.resources.ResourceLocation" if revision in ("v1_21_R2","v1_21_R3","v1_21_R4","v1_21_R5","v1_21_R6") else "net.minecraft.resources.Identifier",
            "REGISTRIES":"" if revision=="v26_3" else "public net.kaleidoscope.lib.api.nativebridge.NativeBridge registries(org.bukkit.plugin.Plugin host){return new LegacyRegistryBridge(host);}",
            "HOLDER_OWNER":"registry",
            "COMPONENT_NORMALIZE":'if(key.equals("minecraft:consumable")&&value instanceof java.util.Map<?,?> data&&"trident".equals(data.get("animation"))){var copy=new java.util.LinkedHashMap<>((java.util.Map<String,Object>)data);copy.put("animation","spear");value=copy;}' if revision in ('v1_21_R2','v1_21_R3','v1_21_R4','v1_21_R5','v1_21_R6') else '',
            "MOVEMENT_FIELDS":"RECEIVED",
            "MOVEMENT_INIT":'RECEIVED=net.minecraft.server.network.ServerGamePacketListenerImpl.class.getDeclaredField("receivedMovementThisTick");RECEIVED.setAccessible(true);',
            "RECEIVED_MOVEMENT":"return RECEIVED.getBoolean(connection);",
            "REMOVED_IDS":"entityIds" if revision=='v26_3' else 'getEntityIds',
            "PACKET_LIST":"GameProtocols.CLIENTBOUND_TEMPLATE.listPackets" if revision in ('v1_21_R2','v1_21_R3') else 'GameProtocols.CLIENTBOUND_TEMPLATE.details().listPackets',
            "CHUNK_X":"x" if revision=='v26_3' else 'getX',
            "CHUNK_Z":"z" if revision=='v26_3' else 'getZ',
            "TEAM_YELLOW":"java.util.Optional.of(net.minecraft.world.scores.TeamColor.YELLOW)" if revision in ('v26_2_R1','v26_3') else 'net.minecraft.ChatFormatting.YELLOW',
            "POS_X":"x" if old else 'x()',
            "POS_Z":"z" if old else 'z()',
            "SONIC_DAMAGE":"return actor.hurtServer((ServerLevel)actor.level(),cause,amount);",
            "POSITION_PACKET":'return new ClientboundEntityPositionSyncPacket(id,net.minecraft.world.entity.PositionPath.of(new net.minecraft.world.phys.Vec3(x,y,z)),0,0,false);' if revision=='v26_3' else 'return new ClientboundEntityPositionSyncPacket(id,new net.minecraft.world.entity.PositionMoveRotation(new net.minecraft.world.phys.Vec3(x,y,z),net.minecraft.world.phys.Vec3.ZERO,0,0),false);',
            "OFFHAND_SWING":"living.getCurrentSwing()!=null&&living.getCurrentSwing().hand()==net.minecraft.world.InteractionHand.OFF_HAND" if revision == 'v26_3' else "living.swingingArm==net.minecraft.world.InteractionHand.OFF_HAND",
            "CAPE":"!(living instanceof net.minecraft.world.entity.player.Player player)||player.isModelPartShown(net.minecraft.world.entity.player.PlayerModelPart.CAPE)",
            "TREE_DEFINITION":"public Object treeDefinition(Object value){return value instanceof net.minecraft.world.level.levelgen.feature.TreeFeature?value:null;}" if revision=="v26_3" else "public Object treeDefinition(Object value){return value instanceof net.minecraft.world.level.levelgen.feature.ConfiguredFeature<?,?> config&&config.feature() instanceof net.minecraft.world.level.levelgen.feature.TreeFeature?config.config():null;}",
            "TREE_FRAME":"public Object treeFrame(Object feature,Object[] args){return feature;}" if revision=="v26_3" else "public Object treeFrame(Object feature,Object[] args){return ((net.minecraft.world.level.levelgen.feature.FeaturePlaceContext<?>)args[0]).config();}",
            "PLACE_FEATURE":"return ((net.minecraft.world.level.levelgen.placement.FeaturePlacer)context).placeWithBiomeCheck((net.minecraft.world.level.levelgen.placement.PlacedFeature)placed,(net.minecraft.util.RandomSource)random,(net.minecraft.core.BlockPos)origin);" if revision=="v26_3" else "var pair=(Object[])context;return ((net.minecraft.world.level.levelgen.placement.PlacedFeature)placed).placeWithBiomeCheck((net.minecraft.world.level.WorldGenLevel)pair[0],(net.minecraft.world.level.chunk.ChunkGenerator)pair[1],(net.minecraft.util.RandomSource)random,(net.minecraft.core.BlockPos)origin);",
            "CRITERIA":"net.minecraft.advancements.triggers.CriteriaTriggers" if revision in ('v26_2_R1','v26_3') else "net.minecraft.advancements.CriteriaTriggers",
            "EVAPORATES":"((Level)a[0]).dimensionType().ultraWarm()" if revision in ('v1_21_R2','v1_21_R3','v1_21_R4','v1_21_R5','v1_21_R6') else "((Level)a[0]).environmentAttributes().getValue(net.minecraft.world.attribute.EnvironmentAttributes.WATER_EVAPORATES,(BlockPos)a[1])",
            "ENTITY_TYPES":"EntityTypes" if modern else "EntityType",
            "MOVE":"moveTo" if revision in ("v1_21_R2","v1_21_R3") else "snapTo",
            "SPELL":"net.minecraft.core.particles.ParticleTypes.EFFECT" if revision in ("v1_21_R2","v1_21_R3","v1_21_R4","v1_21_R5") else "net.minecraft.core.particles.SpellParticleOption.create(net.minecraft.core.particles.ParticleTypes.EFFECT,0xFFFFFFFF,1f)"}
    source=template
    for key,value in values.items():source=source.replace("@"+key+"@",value)
    source=source.replace('var cause=actor.damageSources().sweetBerryBush();return actor.hurt(cause,amount);','var cause=actor.damageSources().sweetBerryBush();return actor.hurt(cause,1f);').replace('var cause=actor.damageSources().sweetBerryBush();return actor.hurtServer((ServerLevel)actor.level(),cause,amount);','var cause=actor.damageSources().sweetBerryBush();return actor.hurtServer((ServerLevel)actor.level(),cause,1f);')
    if revision == 'v26_3':
        source=source.replace('living.getAttackAnim(1)','living.getSwingAnimation(1)')
        source=source.replace('CraftItemStack.asCraftMirror(', 'CraftItemStack.asBukkitMirror(')
    folder=ROOT / "compat/gameplay" / revision / "src/main"
    java=folder / "java/net/kaleidoscope/lib/gameplayadapter/Adapter.java"
    java.parent.mkdir(parents=True,exist_ok=True);java.write_text(source,encoding="utf8")
    legacy=(ROOT / "compat/gameplay/LegacyComponents.java.template").read_text("utf8")
    keys=[]
    if revision == "v1_21_R2":keys+=["custom_model_data"]
    legacy=legacy.replace("@LEGACY_KEYS@","Set.of("+",".join('"minecraft:'+key+'"' for key in keys)+").contains(key)")
    java.with_name("LegacyComponents.java").write_text(legacy,encoding="utf8")
    oil=(ROOT / "compat/gameplay/OilFluid.java.template").read_text('utf8')
    oil=oil.replace('@ENTITY_INSIDE@','' if revision in ('v1_21_R2','v1_21_R3','v1_21_R4') else 'protected void entityInside(Level world,BlockPos pos,net.minecraft.world.entity.Entity entity,net.minecraft.world.entity.InsideBlockEffectApplier effects) { }')
    java.with_name('OilFluid.java').write_text(oil,encoding='utf8')
    water=(ROOT / 'compat/gameplay/WaterOperations.java.template').read_text('utf8')
    for key,value in values.items():water=water.replace('@'+key+'@',value)
    java.with_name('WaterOperations.java').write_text(water,encoding='utf8')
    head=revision not in ('v1_21_R2','v1_21_R3','v1_21_R4','v1_21_R5')
    values['HEAD_SUPPORTED']=str(head).lower()
    values['HEAD_BODY']=(ROOT/'compat/gameplay/TapHead.java.template').read_text('utf8') if head else 'throw new UnsupportedOperationException("Tap uses legacy carrier");'
    packets=(ROOT / 'compat/gameplay/GameplayPackets.java.template').read_text('utf8')
    for key,value in values.items():packets=packets.replace('@'+key+'@',value)
    java.with_name('GameplayPackets.java').write_text(packets,encoding='utf8')
    if revision!='v26_3':
        runtime=(ROOT/'compat/gameplay/LegacyOilRuntime.java.template').read_text('utf8')
        oilvalues=dict(values)
        oilvalues.update(HEIGHT_FIELDS='private static final java.lang.reflect.Field HEIGHTS;' if old else 'private static final java.lang.reflect.Field INTERACTION,TRACKERS;private static final java.lang.reflect.Constructor<?> TRACKER;',
            HEIGHT_INIT='HEIGHTS=Entity.class.getDeclaredField("fluidHeight");HEIGHTS.setAccessible(true);' if old else 'INTERACTION=Entity.class.getDeclaredField("fluidInteraction");INTERACTION.setAccessible(true);TRACKERS=net.minecraft.world.entity.EntityFluidInteraction.class.getDeclaredField("trackerByFluid");TRACKERS.setAccessible(true);TRACKER=Class.forName("net.minecraft.world.entity.EntityFluidInteraction$Tracker").getDeclaredConstructor();TRACKER.setAccessible(true);',
            OIL_SCAN='for(var tag:tags)wet|=actor.updateFluidHeightAndDoFluidPushing(tag,.014d);' if old else 'try{var interaction=(net.minecraft.world.entity.EntityFluidInteraction)INTERACTION.get(actor);for(var tag:tags)if(actor.getFluidHeight(tag)>0){wet=true;interaction.applyCurrentTo(tag,actor,.014d);}}catch(IllegalAccessException error){throw new IllegalStateException(error);}',
            HEIGHT_CLEAR='var heights=(Map<?,?>)HEIGHTS.get(nativeEntity);for(Object tag:tags)heights.remove(tag);' if old else 'var trackers=(Map<?,?>)TRACKERS.get(INTERACTION.get(nativeEntity));for(Object tag:tags)trackers.remove(tag);',
            TRACKER_METHOD='' if old else 'public static Object tracker(Object original,Object fluid,Object interaction){if(!enabled)return original;var tag=oils.get(fluid);if(tag==null)return original;try{var map=(Map<Object,Object>)TRACKERS.get(interaction);Object value=map.get(tag);if(value==null){value=TRACKER.newInstance();map.put(tag,value);}return value;}catch(ReflectiveOperationException error){throw new IllegalStateException(error);}}')
        for key,value in oilvalues.items():runtime=runtime.replace('@'+key+'@',value)
        java.with_name('LegacyOilRuntime.java').write_text(runtime,encoding='utf8')
    if revision!="v26_3":
        extra=dict(values)
        extra['FLUID_CACHE']='((ca.spottedleaf.moonrise.patches.fluid.FluidFluidState)(Object)state).moonrise$initCaches();'
        pack='net.minecraft.SharedConstants.getCurrentVersion().'+('getPackVersion' if revision in ('v1_21_R2','v1_21_R3','v1_21_R4') else 'packVersion')+'(net.minecraft.server.packs.PackType.SERVER_DATA)'
        extra['PACK_FORMAT']=('pack.addProperty("pack_format",'+pack+');' if revision in ('v1_21_R2','v1_21_R3','v1_21_R4','v1_21_R5') else 'var format='+pack+';pack.addProperty("pack_format",format.major());var exact=new JsonArray();exact.add(format.major());exact.add(format.minor());pack.add("min_format",exact);pack.add("max_format",exact.deepCopy());')
        extra.update(COMPONENT_FIELD=',"componentLookup"' if revision.startswith('v26') else '',
                     BIND_COMPONENTS='holder.bindComponents(net.minecraft.core.component.DataComponentMap.EMPTY);' if revision.startswith('v26') else '',
                     PUBLISH_COMPONENTS='write(field(MappedRegistry.class,"componentLookup"),registry,new net.minecraft.core.component.DataComponentLookup<>(ids));' if revision.startswith('v26') else '')
        extra['CONFIGURATION_PACKET_LIST']='ConfigurationProtocols.CLIENTBOUND_TEMPLATE.listPackets' if revision in ('v1_21_R2','v1_21_R3') else 'ConfigurationProtocols.CLIENTBOUND_TEMPLATE.details().listPackets'
        for name in ('NativeRegistries','LegacyVegetation','LegacyRegistryBridge','LegacyRegistrySync','LegacyRegistryHooks','RegistrySyncDispatch','DatapackMetadata'):
            code=(ROOT / ('compat/gameplay/'+name+'.java.template')).read_text('utf8')
            for key,value in extra.items():code=code.replace('@'+key+'@',value)
            java.with_name(name+'.java').write_text(code,encoding='utf8')
    native=dict(values)
    native.update(PACKAGE='net.kaleidoscope.lib.nms.v26_3' if revision=='v26_3' else 'net.kaleidoscope.lib.gameplayadapter',
        HOLDER_BY_KEY='get',
        SNAPSHOT_TAGS='registry.getTags().forEach(tag->before.put(tag.key(),tag.stream().toList()));',
        APPLY_TAGS='((MappedRegistry<T>)registry).prepareTagReload(new TagLoader.LoadResult<>(registry.key(),tags)).apply();',
        NORMALIZE_ICON='if(json.has("display")){var icon=json.getAsJsonObject("display").getAsJsonObject("icon");if(icon!=null&&icon.has("components"))icon.getAsJsonObject("components").remove("minecraft:item_model");}' if revision == 'v1_21_R2' else '')
    code=(ROOT/'compat/gameplay/NativeJsonContent.java.template').read_text('utf8')
    for key,value in native.items():code=code.replace('@'+key+'@',value)
    nativefile=ROOT/'KaleidoscopeLib-Bukkit/nms/v26_3/src/main/java/net/kaleidoscope/lib/nms/v26_3/NativeJsonContent.java' if revision=='v26_3' else java.with_name('NativeJsonContent.java')
    nativefile.write_text(code,encoding='utf8')
    service=folder / "resources/META-INF/services/net.kaleidoscope.lib.api.nativebridge.GameplayNativeBridge"
    service.parent.mkdir(parents=True,exist_ok=True);service.write_text("net.kaleidoscope.lib.gameplayadapter.Adapter\n",encoding="utf8")

    if revision=='v26_3':
        # Reuse the same detached registry snapshot without the legacy fluid adapter.
        snapshot=(ROOT/'compat/gameplay/NativeRegistries.java.template').read_text('utf8').split('    static synchronized')[0]+'}\n'
        snapshot=snapshot.replace('package net.kaleidoscope.lib.gameplayadapter;', 'package '+native['PACKAGE']+';')
        native.update(COMPONENT_FIELD=',"componentLookup"',
                      BIND_COMPONENTS='holder.bindComponents(net.minecraft.core.component.DataComponentMap.EMPTY);',
                      PUBLISH_COMPONENTS='write(field(MappedRegistry.class,"componentLookup"),registry,new net.minecraft.core.component.DataComponentLookup<>(ids));')
        for key,value in native.items():snapshot=snapshot.replace('@'+key+'@',value)
        nativefile.with_name('NativeRegistries.java').write_text(snapshot,encoding='utf8')
