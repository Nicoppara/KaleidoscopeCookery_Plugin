package net.kaleidoscope.lib.integration.advancement;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.nio.file.*;
import java.util.*;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;

class SourceAdvancementsTest {
    private final ItemStack icon=mock(ItemStack.class);
    private ItemStack icon(String ignored){when(icon.clone()).thenReturn(icon);return icon;}
    @Test void recipeDiscoveryAlternativesGrantTheSameTaskAndKeepTheReward() {
        String definition="{\"parent\":\"minecraft:recipes/root\",\"criteria\":{\"inventory\":{},\"has_the_recipe\":{}},\"requirements\":[[\"inventory\",\"has_the_recipe\"]],\"rewards\":{\"recipes\":[\"test:barrel\"],\"experience\":50}}";
        var plan=SourceAdvancements.parse("test",Map.of("test/advancement/recipes/barrel.json",definition),this::icon);
        assertEquals(List.of(0),plan.criteria().get("recipes/barrel").get("inventory"));
        assertEquals(List.of(0),plan.criteria().get("recipes/barrel").get("has_the_recipe"));
        assertEquals(1,plan.nodes().get(1).groups());assertEquals("root",plan.nodes().get(1).parent());
        assertEquals(Set.of("root","recipes/barrel"),plan.invisible());assertFalse(plan.hasDisplay());
        assertEquals(50,plan.rewards().get("recipes/barrel").experience());assertEquals(List.of("test:barrel"),plan.rewards().get("recipes/barrel").recipes());
    }
    @Test void sourceModulesKeepAllAdvancementsAndParentOrdering()throws Exception {
        Path root=Path.of(System.getProperty("kaleidoscope.projectRoot"));
        for(String module:List.of("grilling","tavern")){
            String namespace="kaleidoscope_"+module;Path folder=root.resolve("gameplay").resolve(module).resolve("native-content");var definitions=new LinkedHashMap<String,String>();
            try(var files=Files.walk(folder)){for(Path path:files.filter(p->p.toString().endsWith(".json")&&p.toString().contains("advancement")).toList())definitions.put(folder.relativize(path).toString().replace('\\','/'),Files.readString(path));}
            var plan=SourceAdvancements.parse(namespace,definitions,this::icon);assertEquals(module.equals("grilling")?21:115,plan.nodes().size());
            Set<String> prior=new HashSet<>();for(var node:plan.nodes()){if(node.parent()!=null)assertTrue(prior.contains(node.parent()),node.id());prior.add(node.id());}
            assertEquals(definitions.size()+(module.equals("tavern")?1:0),plan.criteria().size());
            if(module.equals("tavern")){assertFalse(plan.hasDisplay());assertEquals(plan.nodes().size(),plan.invisible().size());}
            else assertTrue(plan.hasDisplay());
        }
    }
    @Test void separateRequirementsRetainAndSemantics(){
        var plan=SourceAdvancements.parse("test",Map.of("test/advancement/root.json","{\"criteria\":{\"a\":{},\"b\":{}}}"),this::icon);
        assertEquals(2,plan.nodes().getFirst().groups());assertEquals(List.of(0),plan.criteria().get("root").get("a"));assertEquals(List.of(1),plan.criteria().get("root").get("b"));
    }
    @Test void invisibleRecipesDoNotDisplaceTheVisibleTreeAndHiddenGoalsMayStillBeRevealed(){
        var docs=new LinkedHashMap<String,String>();
        docs.put("test/advancement/root.json","{\"criteria\":{\"a\":{}},\"display\":{\"title\":\"Root\"}}");
        docs.put("test/advancement/a.json","{\"parent\":\"test:root\",\"criteria\":{\"a\":{}},\"display\":{\"title\":\"A\"}}");
        docs.put("test/advancement/b.json","{\"parent\":\"test:root\",\"criteria\":{\"a\":{}},\"display\":{\"title\":\"B\",\"hidden\":true}}");
        docs.put("test/advancement/recipes/test.json","{\"parent\":\"test:root\",\"criteria\":{\"a\":{}}}");
        var plan=SourceAdvancements.parse("test",docs,this::icon);
        var byId=new HashMap<String,net.kaleidoscope.lib.api.advancement.AdvancementService.Node>();plan.nodes().forEach(node->byId.put(node.id(),node));
        assertTrue(plan.hasDisplay());assertEquals(Set.of("recipes/test"),plan.invisible());
        assertEquals(.5f,byId.get("root").y());assertEquals(0f,byId.get("a").y());assertEquals(1f,byId.get("b").y());
        assertEquals(1f,byId.get("b").x());assertTrue(byId.get("b").hidden());
    }
}
