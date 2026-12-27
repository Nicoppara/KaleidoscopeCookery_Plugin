package com.dirges.kaleidoscope.runtime.effect;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SatiatedShieldTest {
    @Test void effectCapsUseTheLowerLimitAndChargeOnlyBlockedDamage() {
        var shield = SatiatedShield.DEFAULT.capped(.4,6);
        assertEquals(new SatiatedShield.Result(6,8), shield.calculate(10,20,false,false));
        assertEquals(new SatiatedShield.Result(54,12), shield.calculate(60,20,false,false));
        assertEquals(shield, shield.capped(1,64));
    }
    @Test void shippedDefaultsAndThresholds() throws Exception {
        var config=new YamlConfiguration();
        config.load(new java.io.File(System.getProperty("kaleidoscope.projectRoot"),"gameplay/cookery/resources/config.yml"));
        var rules=SatiatedShield.read(config);
        assertEquals(SatiatedShield.DEFAULT,rules);
        assertEquals(new SatiatedShield.Result(0,20),rules.calculate(10,4,false,false));
        assertEquals(new SatiatedShield.Result(6,256),rules.calculate(70,20,false,true));
        assertEquals(10,rules.calculate(10,3,false,false).damage());
        assertEquals(10,rules.calculate(10,4,true,false).damage());
    }

    @Test void excessIsRestoredAfterExhaustionCalculation() {
        var rules=new SatiatedShield(true,false,4,1,64,0,2,2,false);
        assertEquals(new SatiatedShield.Result(12,80),rules.calculate(20,4,true,true));
        assertEquals(new SatiatedShield.Result(4,40),rules.calculate(20,4,false,false));
    }

    @Test void partialConfigAndInvalidValues() {
        var config=new YamlConfiguration();
        assertEquals(SatiatedShield.DEFAULT,SatiatedShield.read(config));
        config.set("satiated_shield.damage_reduction_percent",0.75);
        config.set("satiated_shield.min_damage",4);
        assertEquals(4,SatiatedShield.read(config).calculate(8,20,false,false).damage());
        assertEquals(1,SatiatedShield.read(config).calculate(4,20,false,false).damage());
        config.set("satiated_shield.enabled",false);
        assertEquals(8,SatiatedShield.read(config).calculate(8,20,false,false).damage());
        config.set("satiated_shield.min_food_level",1.5);
        assertThrows(IllegalArgumentException.class,()->SatiatedShield.read(config));
    }
}
