package com.dirges.kaleidoscope.grilling.cookery;

import com.dirges.kaleidoscope.cookery.stations.cut.ChoppingBoardRecipe;
import com.dirges.kaleidoscope.cookery.stations.cut.ChoppingMode;
import com.dirges.kaleidoscope.cookery.stations.cut.ChoppingResult;
import com.dirges.kaleidoscope.runtime.plugin.RetainingSectionParser;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.config.lifecycle.*;
import net.momirealms.craftengine.core.util.Key;
import java.nio.file.Path;
import java.util.*;

/** Apply the source mod's kitchen-namespace override when the kitchen registers a chopping recipe. */
public final class KitchenChoppingOverrides extends RetainingSectionParser {
    public record Profile(Key target,Key input,Key expected,Key result,int count,int stage,int expectedStage){ }
    private static final Key SOURCE_BEEF_RECIPE=Key.of("kaleidoscopecookery:chop_raw_cow_offal_from_beef");
    private static final Profile SOURCE_BEEF_OVERRIDE=new Profile(SOURCE_BEEF_RECIPE,Key.of("minecraft:beef"),
            Key.of("kaleidoscopecookery:raw_cow_offal"),Key.of("kaleidoscope_grilling:beef_chunks"),2,5,5);
    private static final List<String> SOURCE_BEEF_MODELS=java.util.stream.IntStream.range(0,5)
            .mapToObj(stage->"cb:block/custom/cook/block/chopping_board/raw_cow_offal/"+stage).toList();
    private final Map<Key,Profile> pending=new HashMap<>();
    private volatile Map<Key,Profile> profiles=Map.of();
    private boolean failed;
    @Override public Key type(){return Key.of("kaleidoscope_grilling:kitchen_chopping_overrides");}
    @Override public String[] sectionId(){return new String[]{type().asString()};}
    private final LoadingStage stage=new LoadingStage("grilling kitchen chopping rules");
    @Override public LoadingStage loadingStage(){return stage;}
    @Override public List<LoadingStage> dependencies(){return List.of();}
    @Override public int count(){return pending.size();}
    @Override public void preProcess(){pending.clear();clearIdToPath();failed=false;}
    @Override public void setErrorHandler(java.util.function.Consumer<ResourceException> handler){super.setErrorHandler(error->{failed=true;handler.accept(error);});}
    @Override protected void parseSection(Pack pack,Path path,Key id,ConfigSection data){
        int count=data.getInt("count",2),stage=data.getInt("stage",5),expectedStage=data.getInt("expected_stage",5);if(count<1||count>64||stage<1||stage>64||expectedStage<1||expectedStage>64)throw new IllegalArgumentException("Invalid kitchen chopping override bounds");
        var value=new Profile(data.getNonNullIdentifier("target"),data.getNonNullIdentifier("input"),data.getNonNullIdentifier("expected"),data.getNonNullIdentifier("result"),count,stage,expectedStage);if(pending.putIfAbsent(value.target,value)!=null)throw new IllegalArgumentException("Duplicate kitchen chopping target: "+value.target);
    }
    @Override public void postProcess(){if(!failed)profiles=Map.copyOf(pending);}
    public ChoppingBoardRecipe recipe(ChoppingBoardRecipe original) {
        var profile = profiles.get(original.id());
        return profile == null ? original : replace(profile, original);
    }

    static ChoppingBoardRecipe replace(Profile profile, ChoppingBoardRecipe original) {
        if (!profile.target.equals(original.id()) || !profile.input.equals(original.input())
                || profile.expectedStage != original.stage() || original.mode() != ChoppingMode.SINGLE
                || original.results().size() != 1 || !original.extras().isEmpty()) return original;
        var old = original.results().getFirst();
        // Old packs ship two offal. Only the exact upstream beef recipe also accepts three.
        boolean source = old.count() == 3 && SOURCE_BEEF_OVERRIDE.equals(profile)
                && SOURCE_BEEF_MODELS.equals(original.values());
        if (!old.key().equals(profile.expected) || old.weight() != 100 || old.count() != 2 && !source) return original;
        return new ChoppingBoardRecipe(original.id(), original.input(), profile.stage, original.values(),
                original.mode(), List.of(new ChoppingResult(profile.result, profile.count, 100)), original.extras());
    }
}
